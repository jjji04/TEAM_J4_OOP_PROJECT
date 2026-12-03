package com.cinema.app;

import com.cinema.member.Member;
import com.cinema.repository.CinemaStorage;
import com.cinema.repository.MembershipReservationService;
import com.cinema.repository.MembershipReservationService.PaymentRecord;
import com.cinema.reservation.Reservation;
import com.cinema.reservation.ReservationStatus;
import com.cinema.reservation.Seat;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static com.cinema.app.WebUi.esc;
import static com.cinema.app.WebUi.pts;
import static com.cinema.app.WebUi.won;

/**
 * 마이페이지: 등급·포인트 요약 + 예매내역(결제 금액·사용/적립 포인트) + 취소 (D 담당).
 * 취소하면 쓴 포인트는 돌려받고 적립 포인트는 회수된다 (MembershipReservationService.cancel).
 */
final class MyPage {
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("M월 d일(E) HH:mm", Locale.KOREAN);
    private final CinemaApplication app;
    private final CinemaStorage storage;

    MyPage(CinemaApplication app, CinemaStorage storage) {
        this.app = app;
        this.storage = storage;
    }

    void show(HttpExchange x) throws IOException {
        Member me = WebUi.currentMember(x, app);
        if (me == null) {
            WebUi.redirect(x, "/login?next=" + WebUi.url("/mypage"));
            return;
        }
        WebUi.Params p = WebUi.params(x);
        MembershipReservationService service = storage.membershipService();
        storage.reservationManager().releaseExpired();
        List<Reservation> list = new ArrayList<>(service.getMyReservations(me.getId()));
        list.sort((a, b) -> Integer.compare(b.getReservationId(), a.getReservationId())); // 최신 예매 먼저

        StringBuilder b = new StringBuilder("<h1>마이페이지</h1>");
        b.append(WebUi.alert("ok", p.get("ok"))).append(WebUi.alert("err", p.get("err")));
        b.append(AccountPage.summaryCard(me));
        b.append("<div class='section-title'><h2>예매내역</h2><span class='muted'>").append(list.size()).append("건</span></div>");
        if (list.isEmpty()) {
            b.append("<div class='card' style='text-align:center'><p class='muted'>아직 예매한 영화가 없어요</p><a class='btn' href='/'>영화 보러 가기</a></div>");
        }
        for (Reservation r : list) {
            List<String> seats = new ArrayList<>();
            for (Seat s : r.getSeats()) seats.add(s.getSeatId());
            PaymentRecord pay = service.getPayment(r.getReservationId());
            b.append("<div class='history'>").append(BookingPages.posterImg(r.getScreening().getMovie(), ""))
             .append("<div><span class='badge st-").append(r.getStatus().name()).append("'>").append(statusLabel(r.getStatus())).append("</span> ")
             .append("<b style='font-size:17px'>").append(esc(r.getScreening().getMovie().getTitle())).append("</b>")
             .append("<div class='meta'>예매번호 ").append(r.getReservationId()).append(" · ").append(esc(r.getScreening().getStartTime().format(WHEN)))
             .append(" · ").append(esc(r.getScreening().getTheater().getName())).append(" · ").append(esc(String.join(", ", seats))).append("</div>")
             .append("<div style='font-size:14px;margin-top:4px'>");
            if (pay != null) {
                b.append("결제 <b>").append(won(pay.getPaidAmount())).append("</b>");
                if (pay.getUsedPoints() > 0) b.append(" · 포인트 사용 <b class='gold'>").append(pts(pay.getUsedPoints())).append("</b>");
                b.append(" · 적립 <b class='ok'>").append(pts(pay.getEarnedPoints())).append("</b>");
            } else {
                b.append("금액 <b>").append(won(r.getTotalPrice())).append("</b>");
            }
            b.append("</div></div><div style='display:flex;flex-direction:column;gap:6px'>");
            if (r.getStatus() == ReservationStatus.PENDING) {
                b.append("<a class='btn btn-sm' href='/checkout?r=").append(r.getReservationId()).append("'>결제 이어하기</a>");
            }
            if (r.isActive()) {
                String warn = pay == null ? "예매를 취소할까요?"
                        : "예매를 취소할까요? 사용한 " + pay.getUsedPoints() + "P는 돌려받고, 적립된 " + pay.getEarnedPoints() + "P는 회수돼요.";
                b.append("<form method='post' action='/cancel' onsubmit=\"return confirm('").append(esc(warn)).append("')\">")
                 .append("<input type='hidden' name='id' value='").append(r.getReservationId()).append("'><button class='btn btn-ghost btn-sm'>예매 취소</button></form>");
            }
            b.append("</div></div>");
        }
        WebUi.html(x, 200, WebUi.page("마이페이지", me, b.toString()));
    }

    void cancel(HttpExchange x) throws IOException {
        Member me = WebUi.currentMember(x, app);
        if (me == null || !WebUi.isPost(x)) {
            WebUi.redirect(x, "/login?next=" + WebUi.url("/mypage"));
            return;
        }
        int id = WebUi.params(x).getInt("id", -1);
        try {
            storage.membershipService().cancel(me.getId(), id);
            WebUi.redirect(x, "/mypage?ok=" + WebUi.url("예매번호 " + id + " 취소 완료. 좌석이 다시 열렸어요."));
        } catch (RuntimeException e) {
            WebUi.redirect(x, "/mypage?err=" + WebUi.url(e.getMessage()));
        }
    }

    static String statusLabel(ReservationStatus s) {
        switch (s) {
            case RESERVED: return "예매 완료";
            case PENDING: return "결제 대기";
            default: return "취소됨";
        }
    }
}
