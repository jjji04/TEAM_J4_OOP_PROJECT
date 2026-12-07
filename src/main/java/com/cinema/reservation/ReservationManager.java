package com.cinema.reservation;

import com.cinema.member.Member;
import com.cinema.movie.Screening;
import com.cinema.pricing.Ticket;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 예약 생성·취소·조회와 좌석 가용 여부 판단을 맡는다.
 * 좌석 예약 여부는 Seat에 두지 않고, 유효한(PENDING 또는 RESERVED) 예약들을 조회해서 계산한다.
 * 그래서 예약을 취소하면(CANCELLED) 그 좌석은 자동으로 다시 예약 가능해진다.
 * 요금 계산은 C(PriceService) 책임이라 총 금액은 호출하는 쪽에서 계산해서 넘긴다.
 * 예약은 ReservationRepository에 저장한다. 어디에 저장하는지(메모리, 파일 등)는 모르고, 상태가 바뀔 때마다 save()로 알려 준다.
 *
 * 결제 대기(PENDING) 예약은 결제 제한 시간(기본 10분) 안에 결제되지 않으면 자동으로 취소(CANCELLED)되어
 * 잡아 둔 좌석이 풀린다. 별도 타이머 없이, 좌석을 조회하거나 예약·결제할 때마다 만료된 예약을 먼저 정리한다.
 */
public class ReservationManager {
    /** 결제 대기 예약이 좌석을 잡아 둘 수 있는 기본 시간 */
    public static final Duration DEFAULT_PAYMENT_HOLD = Duration.ofMinutes(10);

    private final SeatManager seatManager;
    private final Clock clock;               // 테스트에서 시간을 조작할 수 있도록 주입
    private final Duration paymentHold;
    private final ReservationRepository repository;

    /** 예약을 메모리에 저장하는 기본 구성 */
    public ReservationManager(SeatManager seatManager) {
        this(seatManager, new InMemoryReservationRepository(), Clock.systemDefaultZone(), DEFAULT_PAYMENT_HOLD);
    }

    public ReservationManager(SeatManager seatManager, Clock clock, Duration paymentHold) {
        this(seatManager, new InMemoryReservationRepository(), clock, paymentHold);
    }

    /** 저장소를 직접 지정한다. (메모리 대신 파일 등 다른 저장 방식을 쓸 때) */
    public ReservationManager(SeatManager seatManager, ReservationRepository repository) {
        this(seatManager, repository, Clock.systemDefaultZone(), DEFAULT_PAYMENT_HOLD);
    }

    public ReservationManager(SeatManager seatManager, ReservationRepository repository,
                              Clock clock, Duration paymentHold) {
        if (seatManager == null) {
            throw new IllegalArgumentException("SeatManager가 필요합니다.");
        }
        if (repository == null) {
            throw new IllegalArgumentException("ReservationRepository가 필요합니다.");
        }
        if (clock == null || paymentHold == null || paymentHold.isZero() || paymentHold.isNegative()) {
            throw new IllegalArgumentException("시계와 결제 제한 시간(양수)이 필요합니다.");
        }
        this.seatManager = seatManager;
        this.repository = repository;
        this.clock = clock;
        this.paymentHold = paymentHold;
    }

    /**
     * 예약 생성. 좌석을 먼저 잡고 결제 대기(PENDING) 상태로 저장한다.
     * 결제가 끝나면 confirm(), 결제에 실패하면 failPayment()를 호출한다.
     * @param seatIds 예약할 좌석 번호들 (예: "A1", "A2"). tickets와 같은 순서·같은 개수
     * @throws IllegalArgumentException 상영관에 없는 좌석, 좌석 중복 입력, 인자 오류
     * @throws IllegalStateException    이미 예약된 좌석이 포함된 경우 (아무것도 저장하지 않음)
     */
    public Reservation reserve(Member member, Screening screening, List<String> seatIds,
                               List<Ticket> tickets, int totalPrice) {
        if (member == null || screening == null) {
            throw new IllegalArgumentException("회원과 상영 정보는 필수입니다.");
        }
        if (seatIds == null || seatIds.isEmpty()) {
            throw new IllegalArgumentException("예약할 좌석이 한 개 이상 필요합니다.");
        }
        releaseExpired();
        List<Seat> seats = new ArrayList<>();
        Set<Seat> requested = new HashSet<>();
        for (String seatId : seatIds) {
            Seat seat = seatManager.findSeat(screening.getTheater(), seatId);
            if (!requested.add(seat)) {
                throw new IllegalArgumentException("같은 좌석을 두 번 선택했습니다: " + seat);
            }
            seats.add(seat);
        }
        // 전부 확인한 뒤에 저장 (일부만 예약되는 상황 방지)
        for (Seat seat : seats) {
            if (isReserved(screening, seat)) {
                throw new IllegalStateException("이미 예약된 좌석입니다: " + seat);
            }
        }
        Reservation reservation = new Reservation(repository.nextId(), member, screening, seats, tickets, totalPrice,
                LocalDateTime.now(clock));
        repository.save(reservation);
        return reservation;
    }

    /** 결제 성공: 결제 대기 중인 예약을 확정(RESERVED)한다. */
    public void confirm(int reservationId) {
        Reservation reservation = getExisting(reservationId);
        releaseExpired();
        if (reservation.getStatus() == ReservationStatus.CANCELLED) {
            throw new IllegalStateException("결제 제한 시간이 지났거나 취소된 예약입니다: " + reservationId);
        }
        reservation.confirm();
        repository.save(reservation);
    }

    /** 결제로 적립된 포인트를 예약에 기록하고 저장한다. 취소할 때 이 값으로 포인트를 되돌린다. */
    public void recordEarnedPoints(int reservationId, int points) {
        Reservation reservation = getExisting(reservationId);
        reservation.recordEarnedPoints(points);
        repository.save(reservation);
    }

    /**
     * 결제 실패: 결제 대기 중인 예약을 취소(CANCELLED)해서 잡아 둔 좌석을 풀어 준다.
     * 이미 결제가 끝난 예약에는 쓸 수 없다(그 경우는 cancel()로 취소).
     */
    public void failPayment(int reservationId) {
        Reservation reservation = getExisting(reservationId);
        releaseExpired();
        if (reservation.getStatus() != ReservationStatus.PENDING) {
            throw new IllegalStateException("결제 대기 상태의 예약만 결제 실패 처리할 수 있습니다: "
                    + reservationId + " (" + reservation.getStatus() + ")");
        }
        reservation.cancel();
        repository.save(reservation);
    }

    private Reservation getExisting(int reservationId) {
        Reservation reservation = findById(reservationId);
        if (reservation == null) {
            throw new IllegalArgumentException("예약을 찾을 수 없습니다: " + reservationId);
        }
        return reservation;
    }

    /** 예약 취소. 삭제하지 않고 상태만 CANCELLED로 바뀐다. */
    public void cancel(int reservationId) {
        Reservation reservation = findById(reservationId);
        if (reservation == null) {
            throw new IllegalArgumentException("예약을 찾을 수 없습니다: " + reservationId);
        }
        reservation.cancel();
        repository.save(reservation);
    }

    public Reservation findById(int reservationId) {
        return repository.findById(reservationId);
    }

    /** 해당 상영 회차에서 이 좌석이 예약 가능한지 */
    public boolean isAvailable(Screening screening, String seatId) {
        releaseExpired();
        Seat seat = seatManager.findSeat(screening.getTheater(), seatId);
        return !isReserved(screening, seat);
    }

    /** 해당 상영 회차에서 아직 비어 있는 좌석들 */
    public List<Seat> getAvailableSeats(Screening screening) {
        releaseExpired();
        List<Seat> available = new ArrayList<>();
        for (Seat seat : seatManager.getSeats(screening.getTheater())) {
            if (!isReserved(screening, seat)) {
                available.add(seat);
            }
        }
        return available;
    }

    /** 해당 상영 회차에서 이미 예약된 좌석들 */
    public List<Seat> getReservedSeats(Screening screening) {
        releaseExpired();
        List<Seat> reserved = new ArrayList<>();
        for (Seat seat : seatManager.getSeats(screening.getTheater())) {
            if (isReserved(screening, seat)) {
                reserved.add(seat);
            }
        }
        return reserved;
    }

    /** 상영 일정 삭제 전 확인용: 유효한 예약이 하나라도 있는지 */
    public boolean hasActiveReservation(Screening screening) {
        releaseExpired();
        for (Reservation reservation : repository.findAll()) {
            if (reservation.isActive() && sameScreening(reservation.getScreening(), screening)) {
                return true;
            }
        }
        return false;
    }

    public List<Reservation> getReservationsByMember(Member member) {
        List<Reservation> result = new ArrayList<>();
        for (Reservation reservation : repository.findAll()) {
            if (reservation.getMember().getId().equals(member.getId())) {
                result.add(reservation);
            }
        }
        return result;
    }

    public List<Reservation> getAllReservations() {
        return repository.findAll();
    }

    /**
     * 결제 제한 시간이 지난 결제 대기(PENDING) 예약을 취소(CANCELLED)해서 좌석을 푼다.
     * 별도 스레드나 타이머를 쓰지 않고, 좌석 상태를 확인하기 전에 호출한다.
     * @return 이번에 만료 처리한 예약 수
     */
    public int releaseExpired() {
        LocalDateTime now = LocalDateTime.now(clock);
        int released = 0;
        for (Reservation reservation : repository.findAll()) {
            if (reservation.getStatus() == ReservationStatus.PENDING
                    && reservation.getReservedAt().plus(paymentHold).isBefore(now)) {
                reservation.cancel();
                repository.save(reservation);
                released++;
            }
        }
        return released;
    }

    private boolean isReserved(Screening screening, Seat seat) {
        for (Reservation reservation : repository.findAll()) {
            if (reservation.isActive()
                    && sameScreening(reservation.getScreening(), screening)
                    && reservation.getSeats().contains(seat)) {
                return true;
            }
        }
        return false;
    }

    private boolean sameScreening(Screening a, Screening b) {
        return a.getScreeningId() == b.getScreeningId();
    }
}
