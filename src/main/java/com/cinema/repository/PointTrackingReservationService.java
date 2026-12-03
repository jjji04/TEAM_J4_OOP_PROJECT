package com.cinema.repository;

import com.cinema.member.Member;
import com.cinema.member.MemberManager;
import com.cinema.movie.MovieService;
import com.cinema.pricing.PriceService;
import com.cinema.reservation.Reservation;
import com.cinema.reservation.ReservationManager;
import com.cinema.reservation.ReservationService;
import com.cinema.reservation.ReservationStatus;

import java.util.HashMap;
import java.util.Map;

/**
 * ReservationService(B)에 "예약별 적립 포인트 기록"을 덧붙인 버전 (D 담당, 저장용).
 *
 * B의 ReservationService는 적립 포인트를 내부에만 기록하고 밖으로 공개하지 않는다.
 * 그런데 껐다 켠 뒤 취소할 때 환수하려면 그 값을 파일에 저장해야 한다.
 * → B 코드를 고치지 않고 상속 + 오버라이딩으로 결제 전후 회원 포인트 차이를 기록한다.
 * 동작은 부모와 완전히 같고(super 호출), 기록만 추가된다. 부모 타입으로 그대로 쓸 수 있다 (다형성).
 */
public class PointTrackingReservationService extends ReservationService {
    private final ReservationManager reservationManager;
    private final Map<Integer, Integer> earnedPoints = new HashMap<>();

    public PointTrackingReservationService(MemberManager memberManager, MovieService movieService,
                                           ReservationManager reservationManager, PriceService priceService) {
        super(memberManager, movieService, reservationManager, priceService);
        this.reservationManager = reservationManager;
    }

    @Override
    public Reservation completePayment(String memberId, int reservationId, boolean paymentSucceeded) {
        Reservation target = reservationManager.findById(reservationId);
        Member member = target == null ? null : target.getMember();
        int before = member == null ? 0 : member.getPoints();
        Reservation result = super.completePayment(memberId, reservationId, paymentSucceeded);
        if (result.getStatus() == ReservationStatus.RESERVED) {
            earnedPoints.put(reservationId, result.getMember().getPoints() - before);
        }
        return result;
    }

    @Override
    public void cancel(String memberId, int reservationId) {
        super.cancel(memberId, reservationId);
        earnedPoints.remove(reservationId); // 취소되면 환수 끝 → 기록 삭제
    }

    /** 결제 확정 때 적립된 포인트. 기록이 없으면 0 */
    public int getEarnedPoints(int reservationId) {
        return earnedPoints.getOrDefault(reservationId, 0);
    }
}
