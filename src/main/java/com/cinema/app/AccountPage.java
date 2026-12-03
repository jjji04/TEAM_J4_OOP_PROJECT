package com.cinema.app;

import com.cinema.member.Member;
import com.cinema.member.MembershipGrade;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * 웹 "내 정보" 화면 (/account) — D 파트(회원) 전용 페이지.
 * 등급·다음 등급까지 남은 금액·포인트 사용 조건을 보여 주고, 이름·전화번호·비밀번호를 바꿀 수 있다.
 *
 * CinemaApplication과 같은 로그인 세션·화면 디자인(CSS)을 그대로 쓰지만, 별도 파일이라
 * 웹 담당 코드와 겹치지 않는다. 비밀번호는 Member가 해시로만 보관하므로 여기서도 원문을 저장하지 않는다.
 */
final class AccountPage implements HttpHandler {
    private final CinemaApplication app;

    AccountPage(CinemaApplication app) {
        if (app == null) {
            throw new IllegalArgumentException("앱이 필요합니다.");
        }
        this.app = app;
    }

    @Override
    public void handle(HttpExchange x) throws IOException {
        Member member = app.sessions.get(sessionToken(x));
        boolean post = "POST".equalsIgnoreCase(x.getRequestMethod());
        StringBuilder body = new StringBuilder();
        int status = 200;
        if (member == null) {
            status = 401;
            body.append("<h1>내 정보</h1><p>로그인이 필요합니다.</p><a class='btn' href='/login'>로그인</a>");
        } else {
            String notice = "";
            if (post) {
                try {
                    Map<String, String> p = CinemaApplication.parse(
                            new String(x.getRequestBody().readNBytes(65536), StandardCharsets.UTF_8));
                    notice = "<p class='ok'>" + CinemaApplication.e(apply(member, p)) + "</p>";
                } catch (RuntimeException ex) {
                    status = 400;
                    notice = "<p class='err'>" + CinemaApplication.e(ex.getMessage()) + "</p>";
                }
            }
            body.append(render(member, notice));
        }
        send(x, status, page(member, body.toString()));
    }

    /** 변경 요청 처리. 성공 메시지를 돌려주고, 잘못된 입력이면 예외 (Member·MemberManager 규칙 그대로 사용) */
    String apply(Member m, Map<String, String> p) {
        String op = p.getOrDefault("op", "");
        switch (op) {
            case "name":
                m.changeName(p.get("name"));
                return "이름을 바꿨습니다.";
            case "phone":
                app.members.updatePhone(m.getId(), p.get("phone")); // 다른 회원과 중복 검사 포함
                return "전화번호를 바꿨습니다.";
            case "password":
                if (p.get("next") == null || !p.get("next").equals(p.get("confirm"))) {
                    throw new IllegalArgumentException("새 비밀번호 확인이 일치하지 않습니다.");
                }
                m.changePassword(p.get("current"), p.get("next"));
                return "비밀번호를 바꿨습니다.";
            default:
                throw new IllegalArgumentException("알 수 없는 요청입니다.");
        }
    }

    private static String render(Member m, String notice) {
        StringBuilder b = new StringBuilder();
        b.append("<h1>내 정보</h1>").append(notice);

        // 회원 정보
        b.append("<article><h2>").append(CinemaApplication.e(m.getName())).append(" 님</h2>")
                .append("<p>회원 ID <strong>").append(CinemaApplication.e(m.getId())).append("</strong> · ")
                .append(CinemaApplication.e(m.getPhone())).append("</p></article>");

        // 등급
        MembershipGrade grade = m.getGrade();
        MembershipGrade next = m.getNextGrade();
        b.append("<article><h2>등급: ").append(grade.getLabel()).append(" (").append(grade).append(")</h2>")
                .append("<p>결제 금액의 <strong>").append(grade.getPointPercent()).append("%</strong>를 포인트로 적립 · 누적 결제 ")
                .append(won(m.getTotalPaidAmount())).append("</p>");
        if (next == null) {
            b.append("<p>최고 등급입니다.</p>");
        } else {
            long from = grade.getRequiredAmount();
            int percent = (int) Math.min(100, (m.getTotalPaidAmount() - from) * 100 / (next.getRequiredAmount() - from));
            b.append("<div class='bar'><span style='width:").append(percent).append("%'></span></div>")
                    .append("<p>").append(next.getLabel()).append(" 등급까지 <strong>").append(won(m.getAmountToNextGrade()))
                    .append("</strong> 남음 (적립률 ").append(next.getPointPercent()).append("%로 상승)</p>");
        }
        b.append("<table><tr><th>등급</th><th>조건 (누적 결제)</th><th>적립률</th></tr>");
        for (MembershipGrade g : MembershipGrade.values()) {
            b.append(g == grade ? "<tr class='me'>" : "<tr>")
                    .append("<td>").append(g.getLabel()).append(g == grade ? " ◀ 현재" : "").append("</td>")
                    .append("<td>").append(won(g.getRequiredAmount())).append(" 이상</td>")
                    .append("<td>").append(g.getPointPercent()).append("%</td></tr>");
        }
        b.append("</table></article>");

        // 포인트
        b.append("<article><h2>포인트 ").append(String.format("%,d", m.getPoints())).append("P</h2>");
        if (m.canUsePoints()) {
            b.append("<p>지금 최대 <strong>").append(String.format("%,d", m.getUsablePoints())).append("P</strong>까지 사용할 수 있습니다.</p>");
        } else {
            b.append("<p>").append(String.format("%,d", Member.MIN_USABLE_POINTS - m.getPoints()))
                    .append("P 더 모으면 사용할 수 있습니다.</p>");
        }
        b.append("<p class='hint'>").append(String.format("%,d", Member.MIN_USABLE_POINTS)).append("P 이상 모이면 ")
                .append(Member.POINT_USE_UNIT).append("P 단위로 사용 · 예매를 취소하면 그 예매로 적립된 포인트는 회수됩니다.</p></article>");

        // 정보 변경
        b.append("<article><h2>정보 변경</h2>")
                .append(CinemaApplication.form("account", CinemaApplication.hidden("op", "name")
                        + CinemaApplication.input("name", "새 이름", "text"), "이름 변경"))
                .append(CinemaApplication.form("account", CinemaApplication.hidden("op", "phone")
                        + CinemaApplication.input("phone", "새 전화번호 (010-0000-0000)", "tel"), "전화번호 변경"))
                .append(CinemaApplication.form("account", CinemaApplication.hidden("op", "password")
                        + CinemaApplication.input("current", "현재 비밀번호", "password")
                        + CinemaApplication.input("next", "새 비밀번호 (4자 이상)", "password")
                        + CinemaApplication.input("confirm", "새 비밀번호 확인", "password"), "비밀번호 변경"))
                .append("</article>");
        return b.toString();
    }

    private static String won(long amount) {
        return String.format("%,d원", amount);
    }

    /** CinemaApplication과 같은 쿠키(sid)로 로그인 세션을 찾는다 */
    private static String sessionToken(HttpExchange x) {
        String cookie = x.getRequestHeaders().getFirst("Cookie");
        if (cookie == null) return "";
        for (String part : cookie.split(";")) {
            String s = part.trim();
            if (s.startsWith("sid=")) return URLDecoder.decode(s.substring(4), StandardCharsets.UTF_8);
        }
        return "";
    }

    private static String page(Member m, String body) {
        String nav = "<a href='/'>영화</a><a href='/admin'>관리자</a>"
                + (m == null ? "<a href='/login'>로그인</a><a href='/register'>회원가입</a>"
                             : "<a href='/mypage'>마이페이지</a><a href='/account'>내 정보</a>" + CinemaApplication.form("logout", "", "로그아웃"));
        return "<!doctype html><html lang='ko'><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<title>J4 CINEMA · 내 정보</title><style>" + CinemaApplication.CSS + EXTRA_CSS + "</style>"
                + "<header><a class='logo' href='/'>J4 CINEMA</a><nav>" + nav + "</nav></header>"
                + "<main>" + body + "</main><footer>J4 CINEMA · 객체지향프로그래밍 팀 프로젝트 · 가상 결제</footer></html>";
    }

    private static void send(HttpExchange x, int status, String html) throws IOException {
        byte[] data = html.getBytes(StandardCharsets.UTF_8);
        x.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
        x.sendResponseHeaders(status, data.length);
        try (OutputStream out = x.getResponseBody()) {
            out.write(data);
        }
    }

    private static final String EXTRA_CSS =
            ".bar{height:12px;background:#343e56;border-radius:6px;overflow:hidden;max-width:500px}"
            + ".bar span{display:block;height:100%;background:#f5ca70}"
            + "table{border-collapse:collapse;margin-top:12px}th,td{padding:8px 14px;border-bottom:1px solid #363b48;text-align:left}"
            + "tr.me td{color:#f5ca70;font-weight:700}.ok{color:#8fd694}.err{color:#ff8a80}.hint{color:#aaa;font-size:14px}"
            + "article form{margin:14px 0;padding-bottom:10px;border-bottom:1px solid #2a2f3d}";
}
