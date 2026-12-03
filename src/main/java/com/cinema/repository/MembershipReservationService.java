package com.cinema.repository;

import com.cinema.member.Member;
import com.cinema.member.MemberManager;
import com.cinema.movie.MovieService;
import com.cinema.pricing.PaymentService;
import com.cinema.pricing.PriceService;
import com.cinema.pricing.Ticket;
import com.cinema.reservation.Reservation;
import com.cinema.reservation.ReservationManager;
import com.cinema.reservation.ReservationService;
import com.cinema.reservation.ReservationStatus;

import java.util.HashMap;
import java.util.Map;

/**
 * 회원 혜택(포인트 사용·정가 기준 적립)을 반영한 예약 서비스 (D 담당).
 *
 * B의 ReservationService를 상속해서 결제와 취소만 오버라이딩한다. 예약(좌석 잡기)·조회·상영 삭제는 부모 그대로.
 *   - 결제(checkout): 포인트 사용 검사 → 결제(C의 PaymentService) → 확정 → 포인트 차감 → 정가 기준 적립
 *   - 취소(cancel): 쓴 포인트는 돌려주고, 적립된 포인트는 회수하고, 누적 결제금액을 되돌린다
 * 웹 어댑터·B 테스트처럼 부모 타입(ReservationService)으로 써도 이 동작이 적용된다 (동적 바인딩).
 * B 코드는 한 줄도 고치지 않는다.
 */
public class MembershipReservationService extends ReservationService {

    /** 한 예약의 결제 기록: 실제 낸 돈, 사용한 포인트, 적립된 포인트 */
    public static final class PaymentRecord {
        private final int paidAmount;
        private final int usedPoints;
        private final int earnedPoints;

        public PaymentRecord(int paidAmount, int usedPoints, int earnedPoints) {
            if (paidAmount < 0 || usedPoints < 0 || earnedPoints < 0) {
                throw new IllegalArgumentException("결제 기록 값은 0 이상이어야 합니다.");
            }
            this.paidAmount = paidAmount;
            this.usedPoints = usedPoints;
            this.earnedPoints = earnedPoints;
        }

        public int getPaidAmount() { return paidAmount; }
        public int getUsedPoints() { return usedPoints; }
        public int getEarnedPoints() { return earnedPoints; }
    }

    private final ReservationManager reservationManager;
    private final PaymentService paymentService;
    private final Map<Integer, PaymentRecord> payments = new HashMap<>();

    public MembershipReservationService(MemberManager memberManager, MovieService movieService,
                                        ReservationManager reservationManager, PriceService priceService) {
        this(memberManager, movieService, reservationManager, priceService, new PaymentService());
    }

    public MembershipReservationService(MemberManager memberManager, MovieService movieService,
                                        ReservationManager reservationManager, PriceService priceService,
                                        PaymentService paymentService) {
        super(memberManager, movieService, reservationManager, priceService);
        if (paymentService == null) {
            throw new IllegalArgumentException("결제 서비스가 필요합니다.");
        }
        this.reservationManager = reservationManager;
        this.paymentService = paymentService;
    }

    /**
     * 결제 대기 예약을 결제한다. usedPoints만큼 포인트로 할인하고 나머지를 결제한다.
     * 모든 검사를 먼저 끝낸 뒤에 바꾸므로, 실패하면 포인트·예약 상태가 그대로다.
     * @throws IllegalStateException 결제 대기가 아님(이미 결제, 취소, 10분 지나 만료)
     * @throws IllegalArgumentException 포인트 규칙 위반, 결제 금액보다 많은 포인트, 남의 예약
     */
    public PaymentRecord checkout(String memberId, int reservationId, int usedPoints) {
        Reservation reservation = findOwnedReservation(memberId, reservationId);
        reservationManager.releaseExpired(); // 10분 지났으면 여기서 만료 처리됨
        if (reservation.getStatus() != ReservationStatus.PENDING) {
            throw new IllegalStateException(reservation.getStatus() == ReservationStatus.CANCELLED
                    ? "결제 시간(10분)이 지나 좌석이 풀렸거나 취소된 예약입니다. 좌석을 다시 선택해 주세요."
                    : "이미 결제가 끝난 예약입니다.");
        }
        Member member = reservation.getMember();
        int total = reservation.getTotalPrice();
        if (usedPoints < 0) {
            throw new IllegalArgumentException("사용할 포인트는 0 이상이어야 합니다.");
        }
        if (usedPoints > total) {
            throw new IllegalArgumentException("결제 금액(" + total + "원)보다 많은 포인트는 쓸 수 없습니다.");
        }
        if (usedPoints > 0) {
            member.checkPointUse(usedPoints); // 1,000P 이상 보유, 100P 단위, 보유량 이내
        }
        int paid = total - usedPoints;
        if (paid > 0) {
            paymentService.pay(paid);           // C: 결제 (실패하면 예외 → 아무것도 안 바뀜)
        }
        reservationManager.confirm(reservationId);
        if (usedPoints > 0) {
            member.usePoints(usedPoints);
        }
        int earned = member.recordPayment(paid, listPrice(reservation));
        PaymentRecord record = new PaymentRecord(paid, usedPoints, earned);
        payments.put(reservationId, record);
        return record;
    }

    /** 부모의 결제 처리 재정의: 성공이면 포인트 없이 checkout, 실패면 부모처럼 좌석 해제 */
    @Override
    public Reservation completePayment(String memberId, int reservationId, boolean paymentSucceeded) {
        if (!paymentSucceeded) {
            return super.completePayment(memberId, reservationId, false);
        }
        checkout(memberId, reservationId, 0);
        return reservationManager.findById(reservationId);
    }

    /** 부모의 취소 재정의: 포인트(사용분 반환·적립분 회수)와 누적 결제금액까지 되돌린다 */
    @Override
    public void cancel(String memberId, int reservationId) {
        Reservation reservation = findOwnedReservation(memberId, reservationId);
        PaymentRecord record = payments.get(reservationId);
        if (reservation.getStatus() == ReservationStatus.RESERVED && record != null) {
            // 적립 포인트를 이미 써서 회수할 수 없으면 여기서 예외 → 예약은 그대로 유지
            reservation.getMember().cancelPayment(record.getPaidAmount(), record.getEarnedPoints(), record.getUsedPoints());
        }
        reservationManager.cancel(reservationId);
        payments.remove(reservationId);
    }

    /** 결제 기록 (결제 전·취소 후면 null) */
    public PaymentRecord getPayment(int reservationId) {
        return payments.get(reservationId);
    }

    /** 결제 확정 때 적립된 포인트. 기록이 없으면 0 */
    public int getEarnedPoints(int reservationId) {
        PaymentRecord record = payments.get(reservationId);
        return record == null ? 0 : record.getEarnedPoints();
    }

    /** 저장 파일에서 불러온 결제 기록을 되살린다 (저장 기능 전용) */
    public void restorePayment(int reservationId, PaymentRecord record) {
        Reservation reservation = reservationManager.findById(reservationId);
        if (reservation == null || reservation.getStatus() != ReservationStatus.RESERVED || record == null) {
            throw new IllegalArgumentException("결제 기록을 복원할 수 없는 예약입니다: " + reservationId);
        }
        payments.put(reservationId, record);
    }

    /** 할인 전 정가 합계 (포인트 적립 기준) */
    public static int listPrice(Reservation reservation) {
        int sum = 0;
        for (Ticket ticket : reservation.getTickets()) {
            sum += ticket.getBasePrice();
        }
        return sum;
    }

    private Reservation findOwnedReservation(String memberId, int reservationId) {
        Reservation reservation = reservationManager.findById(reservationId);
        if (reservation == null) {
            throw new IllegalArgumentException("예약을 찾을 수 없습니다: " + reservationId);
        }
        if (!reservation.getMember().getId().equals(memberId)) {
            throw new IllegalArgumentException("본인의 예약만 처리할 수 있습니다.");
        }
        return reservation;
    }
}
