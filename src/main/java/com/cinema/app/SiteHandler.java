package com.cinema.app;

import com.cinema.movie.Screening;
import com.cinema.repository.CinemaStorage;
import com.cinema.reservation.Reservation;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.ByteArrayInputStream;
import java.io.IOException;

/**
 * 웹 주소 → 화면 연결 (D 담당).
 * 회원·예매 화면은 새로 만든 화면 클래스로 보내고, 그 밖의 주소(관리자 화면 등)는 기존 CinemaApplication.handle로 넘긴다.
 * 기존 웹 코드(CinemaApplication)는 고치지 않고 앞에서 길만 나눠 주는 방식이라 팀원 코드와 충돌하지 않는다.
 *
 *   /                      홈 (포스터, 상영 시간, 멤버십 혜택)
 *   /login /logout         로그인(아이디 또는 전화번호) / 로그아웃
 *   /register              회원가입 (아이디 직접 입력, 생년월일) · /register/check-id 아이디 중복 확인
 *   /find-id /find-password 아이디 찾기 / 비밀번호 재설정
 *   /seats                 좌석 선택 (로그인 안 했으면 로그인 화면으로)
 *   /checkout /pay         결제 화면(포인트 사용) / 결제 · /checkout/cancel 결제 취소(좌석 해제)
 *   /done                  예매 완료
 *   /mypage /cancel        예매내역 / 예매 취소
 *   /account               내 정보
 *   /poster/{영화번호}      포스터 이미지
 *   /admin                 기존 관리자 화면. 단, 예약이 있는 상영·영화를 바꾸거나 지우는 요청은 여기서 먼저 막는다
 */
final class SiteHandler implements HttpHandler {
    private final CinemaApplication app;
    private final CinemaStorage storage;
    private final AuthPages auth;
    private final BookingPages booking;
    private final MyPage myPage;
    private final AccountPage account;

    SiteHandler(CinemaApplication app, CinemaStorage storage) {
        this.app = app;
        this.storage = storage;
        this.auth = new AuthPages(app);
        this.booking = new BookingPages(app, storage);
        this.myPage = new MyPage(app, storage);
        this.account = new AccountPage(app);
    }

    @Override
    public void handle(HttpExchange x) throws IOException {
        String path = x.getRequestURI().getPath();
        try {
            if (path.startsWith("/poster/")) {
                booking.poster(x, parseId(path.substring("/poster/".length())));
                return;
            }
            switch (path) {
                case "/": booking.home(x); break;
                case "/login": auth.login(x); break;
                case "/logout": auth.logout(x); break;
                case "/register": auth.register(x); break;
                case "/register/check-id": auth.checkId(x); break;
                case "/find-id": auth.findId(x); break;
                case "/find-password": auth.findPassword(x); break;
                case "/seats": booking.seats(x); break;
                case "/checkout":
                    if (WebUi.isPost(x)) booking.createCheckout(x); else booking.showCheckout(x);
                    break;
                case "/checkout/cancel": booking.cancelCheckout(x); break;
                case "/pay": booking.pay(x); break;
                case "/done": booking.done(x); break;
                case "/mypage": myPage.show(x); break;
                case "/cancel": myPage.cancel(x); break;
                case "/account": account.handle(x); break;
                case "/admin": admin(x); break;
                default: app.handle(x); // 그 밖의 기존 화면
            }
        } catch (RuntimeException e) {
            WebUi.html(x, 500, WebUi.page("오류", WebUi.currentMember(x, app), "<div class='auth'><div class='card'><h1>요청을 처리하지 못했어요</h1><p class='muted'>"
                    + WebUi.esc(e.getMessage()) + "</p><a class='btn' href='/'>홈으로</a></div></div>"));
        }
    }

    /**
     * 관리자 화면은 CinemaApplication에 그대로 맡긴다. 다만 예약은 이제 CinemaStorage의 예약 관리자에 있으므로,
     * 예약 이력이 있는 상영을 바꾸거나 지우는 요청(edit·unschedule·reschedule)은 넘기기 전에 여기서 확인해 막는다.
     */
    private void admin(HttpExchange x) throws IOException {
        if (WebUi.isPost(x)) {
            byte[] body = x.getRequestBody().readNBytes(65536);
            x.setStreams(new ByteArrayInputStream(body), null); // CinemaApplication이 같은 요청 내용을 다시 읽을 수 있게
            WebUi.Params p = new WebUi.Params();
            p.add(new String(body, java.nio.charset.StandardCharsets.UTF_8));
            String blocked = blockedAdminReason(p.get("op"), p.getInt("id", -1));
            if (blocked != null && app.admin.equals(p.get("key"))) {
                WebUi.html(x, 400, WebUi.page("관리자", WebUi.currentMember(x, app), "<div class='auth'><div class='card'><h1>처리할 수 없어요</h1><p class='muted'>"
                        + WebUi.esc(blocked) + "</p><a class='btn' href='/admin'>관리자 화면으로</a></div></div>"));
                return;
            }
        }
        app.handle(x);
    }

    /** 막아야 하면 이유, 괜찮으면 null */
    String blockedAdminReason(String op, int id) {
        if ("edit".equals(op)) {
            for (Screening s : app.movies.getScreenings(id)) {
                if (hasHistory(s.getScreeningId())) return "예약 이력이 있는 영화는 수정할 수 없습니다.";
            }
        } else if ("unschedule".equals(op) && hasHistory(id)) {
            return "예약 이력이 있는 상영은 삭제할 수 없습니다.";
        } else if ("reschedule".equals(op) && hasHistory(id)) {
            return "예약 이력이 있는 상영은 시간을 바꿀 수 없습니다.";
        }
        return null;
    }

    private boolean hasHistory(int screeningId) {
        for (Reservation r : storage.reservationManager().getAllReservations()) {
            if (r.getScreening().getScreeningId() == screeningId) return true;
        }
        return false;
    }

    private static int parseId(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
