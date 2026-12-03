package com.cinema.app;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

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
 */
final class SiteHandler implements HttpHandler {
    private final CinemaApplication app;
    private final AuthPages auth;
    private final BookingPages booking;
    private final MyPage myPage;
    private final AccountPage account;

    SiteHandler(CinemaApplication app) {
        this.app = app;
        this.auth = new AuthPages(app);
        this.booking = new BookingPages(app);
        this.myPage = new MyPage(app);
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
                default: app.handle(x); // 관리자 화면 등 기존 화면
            }
        } catch (RuntimeException e) {
            WebUi.html(x, 500, WebUi.page("오류", WebUi.currentMember(x, app), "<div class='auth'><div class='card'><h1>요청을 처리하지 못했어요</h1><p class='muted'>"
                    + WebUi.esc(e.getMessage()) + "</p><a class='btn' href='/'>홈으로</a></div></div>"));
        }
    }

    private static int parseId(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
