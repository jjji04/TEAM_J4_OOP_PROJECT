package com.cinema.reservation;

import com.cinema.member.Member;
import com.cinema.movie.Screening;
import com.cinema.pricing.Ticket;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 한 번의 예약 정보. 어떤 회원이, 어느 상영의, 어떤 좌석을, 어떤 티켓으로 예약했는지 담는다.
 * 좌석별 가용 여부는 이 예약들을 조회해서 계산한다(Seat에는 예약 여부를 두지 않는다).
 * 처음에는 결제 대기(PENDING)로 만들어지고, 결제가 성공하면 confirm()으로 확정(RESERVED)된다.
 */
public class Reservation {
    private final int reservationId;
    private final Member member;
    private final Screening screening;
    private final List<Seat> seats;
    private final List<Ticket> tickets;
    private final int totalPrice;
    private final LocalDateTime reservedAt;
    private ReservationStatus status;
    private int earnedPoints;   // 결제로 회원에게 적립된 포인트. 취소할 때 되돌리기 위해 예약에 같이 기록한다.

    public Reservation(int reservationId, Member member, Screening screening,
                       List<Seat> seats, List<Ticket> tickets, int totalPrice) {
        this(reservationId, member, screening, seats, tickets, totalPrice, LocalDateTime.now());
    }

    /** 예약 시각을 직접 받는다. 결제 제한 시간 계산에 쓰는 시계를 ReservationManager와 맞추기 위함. */
    public Reservation(int reservationId, Member member, Screening screening,
                       List<Seat> seats, List<Ticket> tickets, int totalPrice, LocalDateTime reservedAt) {
        if (reservedAt == null) {
            throw new IllegalArgumentException("예약 시각이 필요합니다.");
        }
        if (member == null || screening == null) {
            throw new IllegalArgumentException("회원과 상영 정보는 필수입니다.");
        }
        if (seats == null || seats.isEmpty()) {
            throw new IllegalArgumentException("예약할 좌석이 한 개 이상 필요합니다.");
        }
        if (tickets == null || tickets.size() != seats.size()) {
            throw new IllegalArgumentException("좌석 수와 티켓 수가 같아야 합니다.");
        }
        if (totalPrice < 0) {
            throw new IllegalArgumentException("총 금액은 0 이상이어야 합니다: " + totalPrice);
        }
        this.reservationId = reservationId;
        this.member = member;
        this.screening = screening;
        // 바깥 리스트가 나중에 바뀌어도 예약 내용이 흔들리지 않도록 복사해서 보관
        this.seats = new ArrayList<>(seats);
        this.tickets = new ArrayList<>(tickets);
        this.totalPrice = totalPrice;
        this.reservedAt = reservedAt;
        this.status = ReservationStatus.PENDING;
    }

    public int getReservationId() {
        return reservationId;
    }

    public Member getMember() {
        return member;
    }

    public Screening getScreening() {
        return screening;
    }

    public List<Seat> getSeats() {
        return Collections.unmodifiableList(seats);
    }

    public List<Ticket> getTickets() {
        return Collections.unmodifiableList(tickets);
    }

    public int getTotalPrice() {
        return totalPrice;
    }

    public LocalDateTime getReservedAt() {
        return reservedAt;
    }

    public ReservationStatus getStatus() {
        return status;
    }

    /** 이 예약의 결제로 적립된 포인트 (결제 전에는 0) */
    public int getEarnedPoints() {
        return earnedPoints;
    }

    /**
     * 결제로 적립된 포인트를 기록한다. 결제가 확정(RESERVED)된 예약에만 기록할 수 있다.
     * 같은 패키지(ReservationManager, ReservationService)에서만 호출한다.
     */
    void recordEarnedPoints(int points) {
        if (points < 0) {
            throw new IllegalArgumentException("적립 포인트는 0 이상이어야 합니다: " + points);
        }
        if (status != ReservationStatus.RESERVED) {
            throw new IllegalStateException("결제가 확정된 예약에만 적립 포인트를 기록할 수 있습니다: " + reservationId + " (" + status + ")");
        }
        earnedPoints = points;
    }

    /** 결제가 성공했을 때 호출한다. 결제 대기(PENDING)인 예약만 확정할 수 있다. */
    public void confirm() {
        if (status != ReservationStatus.PENDING) {
            throw new IllegalStateException("결제 대기 상태의 예약만 확정할 수 있습니다: " + reservationId + " (" + status + ")");
        }
        status = ReservationStatus.RESERVED;
    }

    /** 예약을 취소한다. 삭제하지 않고 상태만 CANCELLED로 바꾼다. 결제 실패 처리에도 쓴다. */
    public void cancel() {
        if (status == ReservationStatus.CANCELLED) {
            throw new IllegalStateException("이미 취소된 예약입니다: " + reservationId);
        }
        status = ReservationStatus.CANCELLED;
    }

    /** 좌석을 점유하고 있는 예약인지 (결제 대기 또는 확정). 취소된 예약은 점유하지 않는다. */
    public boolean isActive() {
        return status != ReservationStatus.CANCELLED;
    }

    /** 결제까지 끝나 확정된 예약인지 */
    public boolean isConfirmed() {
        return status == ReservationStatus.RESERVED;
    }
}
