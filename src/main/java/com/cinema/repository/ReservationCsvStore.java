package com.cinema.repository;

import com.cinema.member.Member;
import com.cinema.member.MemberManager;
import com.cinema.member.MembershipGrade;
import com.cinema.movie.MovieService;
import com.cinema.movie.Screening;
import com.cinema.pricing.AdultTicket;
import com.cinema.pricing.Ticket;
import com.cinema.pricing.YouthTicket;
import com.cinema.reservation.Reservation;
import com.cinema.reservation.ReservationManager;
import com.cinema.reservation.ReservationStatus;
import com.cinema.reservation.Seat;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 예약 저장 (B 파트 데이터를 D가 저장).
 *
 * [B 코드를 고치지 않는 복원 방식: 재생(replay)]
 * 저장된 예약을 번호 순서(= 시간 순서)대로 B의 공개 메서드로 "다시 한 번" 실행한다.
 *   1. ReplayClock을 원래 예약 시각에 멈춘 채 ReservationManager.reserve() → 예약 번호·예약 시각 그대로
 *   2. 상태가 RESERVED면 completePayment(성공) → 확정 + 적립 기록(취소 시 환수용)
 *      상태가 CANCELLED면 ReservationManager.cancel()
 * 재생 중 회원 포인트가 늘어나지만, DataManager가 마지막에 회원 값을 파일에 저장된 값으로 되돌린다.
 *
 * 예약은 회원·상영을 참조하므로 회원과 영화를 먼저 불러온 뒤에 불러와야 한다
 * (DataManager는 회원 → addStore 순서대로 불러온다).
 */
public class ReservationCsvStore implements CsvStore {
    static final String RESERVATION_FILE = "reservations.csv";
    private static final String HEADER =
            "id,memberId,screeningId,status,reservedAt,totalPrice,earnedPoints,seatIds,ticketTypes";

    private final MemberManager memberManager;
    private final MovieService movieService;
    private final ReservationManager reservationManager;
    private final PointTrackingReservationService reservationService;
    private final ReplayClock clock;

    /**
     * @param reservationService 웹·콘솔이 실제로 쓰는 것과 같은 객체 (적립 기록을 저장하기 위해)
     * @param clock reservationManager를 만들 때 넣은 것과 같은 시계여야 예약 시각이 복원된다
     */
    public ReservationCsvStore(MemberManager memberManager, MovieService movieService,
                               ReservationManager reservationManager, PointTrackingReservationService reservationService,
                               ReplayClock clock) {
        if (memberManager == null || movieService == null || reservationManager == null
                || reservationService == null || clock == null) {
            throw new IllegalArgumentException("필요한 구성 요소가 없습니다.");
        }
        this.memberManager = memberManager;
        this.movieService = movieService;
        this.reservationManager = reservationManager;
        this.reservationService = reservationService;
        this.clock = clock;
    }

    @Override
    public String name() {
        return "예약";
    }

    @Override
    public void save(Path dir) throws IOException {
        List<String> rows = new ArrayList<>();
        for (Reservation r : reservationManager.getAllReservations()) {
            List<String> seatIds = new ArrayList<>();
            for (Seat seat : r.getSeats()) seatIds.add(seat.getSeatId());
            List<String> ticketTypes = new ArrayList<>();
            for (Ticket ticket : r.getTickets()) ticketTypes.add(ticket.getType());
            rows.add(CsvUtil.toLine(
                    String.valueOf(r.getReservationId()),
                    r.getMember().getId(),
                    String.valueOf(r.getScreening().getScreeningId()),
                    r.getStatus().name(),
                    r.getReservedAt().toString(),
                    String.valueOf(r.getTotalPrice()),
                    String.valueOf(reservationService.getEarnedPoints(r.getReservationId())),
                    CsvUtil.joinList(seatIds),
                    CsvUtil.joinList(ticketTypes)));
        }
        CsvUtil.writeSafely(dir.resolve(RESERVATION_FILE), HEADER, rows);
    }

    @Override
    public void load(Path dir) throws IOException {
        // 1) 파일을 먼저 전부 읽어서 검사 (깨진 줄은 경고 후 제외)
        List<Row> rows = new ArrayList<>();
        CsvUtil.forEachRow(dir.resolve(RESERVATION_FILE), 9, f -> rows.add(parse(f)));
        rows.sort(Comparator.comparingInt(r -> r.id));

        // 2) 번호 순서대로 재생
        int loaded = 0;
        try {
            for (Row row : rows) {
                try {
                    replay(row);
                    loaded++;
                } catch (RuntimeException e) {
                    System.out.println("[경고] " + RESERVATION_FILE + " 예약 " + row.id + " 건너뜀: " + e.getMessage());
                }
            }
        } finally {
            clock.resume(); // 무슨 일이 있어도 실제 시간으로 복귀
        }
        System.out.println("예약 " + loaded + "건 불러옴");
    }

    /** 저장된 한 줄 (검사를 통과한 값) */
    private static final class Row {
        int id;
        Member member;
        Screening screening;
        ReservationStatus status;
        LocalDateTime reservedAt;
        int totalPrice;
        int earnedPoints;
        List<String> seatIds;
        List<Ticket> tickets;
    }

    private Row parse(List<String> f) {
        Row row = new Row();
        row.id = Integer.parseInt(f.get(0));
        row.member = memberManager.findById(f.get(1)); // 없으면 예외 → 그 줄 건너뜀
        row.screening = movieService.findScreening(Integer.parseInt(f.get(2)));
        if (row.screening == null) {
            throw new IllegalArgumentException("상영 정보가 없습니다: " + f.get(2));
        }
        row.status = ReservationStatus.valueOf(f.get(3));
        row.reservedAt = LocalDateTime.parse(f.get(4));
        row.totalPrice = Integer.parseInt(f.get(5));
        row.earnedPoints = Integer.parseInt(f.get(6));
        if (row.totalPrice < 0 || row.earnedPoints < 0) {
            throw new IllegalArgumentException("금액·포인트는 0 이상이어야 합니다.");
        }
        row.seatIds = CsvUtil.splitList(f.get(7));
        row.tickets = new ArrayList<>();
        for (String type : CsvUtil.splitList(f.get(8))) row.tickets.add(ticketOf(type));
        return row;
    }

    private void replay(Row row) {
        clock.freezeAt(row.reservedAt);
        Reservation r = reservationManager.reserve(row.member, row.screening, row.seatIds, row.tickets, row.totalPrice);
        if (r.getReservationId() != row.id) {
            System.out.println("[경고] 예약 번호가 " + row.id + " → " + r.getReservationId()
                    + " 로 바뀜 (앞의 깨진 줄이 건너뛰어짐)");
        }
        if (row.status == ReservationStatus.RESERVED) {
            if (row.totalPrice > 0) {
                matchGradeForEarnedPoints(row.member, row.totalPrice, row.earnedPoints);
            }
            reservationService.completePayment(row.member.getId(), r.getReservationId(), true);
        } else if (row.status == ReservationStatus.CANCELLED) {
            reservationManager.cancel(r.getReservationId());
        }
    }

    /**
     * 결제를 재생할 때 원래와 똑같은 포인트가 적립 기록에 남도록, 그 적립률의 등급으로 잠깐 맞춘다.
     * (적립 기록은 나중에 취소할 때 환수하는 양이라 정확해야 함)
     * Member의 공개 메서드만 사용하며, 회원의 최종 값은 DataManager가 파일 값으로 되돌린다.
     */
    private static void matchGradeForEarnedPoints(Member member, int paidAmount, int earnedPoints) {
        for (MembershipGrade grade : MembershipGrade.values()) {
            if (grade.calculatePoints(paidAmount) == earnedPoints) {
                long diff = grade.getRequiredAmount() - member.getTotalPaidAmount();
                if (diff > 0) {
                    member.recordPayment(Math.toIntExact(diff));
                } else if (diff < 0) {
                    member.recordRefund(Math.toIntExact(-diff), 0);
                }
                return;
            }
        }
        // 어떤 등급의 적립률과도 안 맞으면 현재 등급 그대로 진행 (적립 기록이 조금 다를 수 있음)
        System.out.println("[경고] 적립 포인트 " + earnedPoints + "P를 재현할 수 있는 등급이 없음");
    }

    /** 저장된 티켓 종류 이름 → 티켓 객체. (C 파트에 티켓 종류가 늘어나면 여기에도 추가) */
    static Ticket ticketOf(String type) {
        Ticket[] known = { new AdultTicket(), new YouthTicket() };
        for (Ticket ticket : known) {
            if (ticket.getType().equals(type)) return ticket;
        }
        throw new IllegalArgumentException("알 수 없는 티켓 종류: " + type);
    }
}
