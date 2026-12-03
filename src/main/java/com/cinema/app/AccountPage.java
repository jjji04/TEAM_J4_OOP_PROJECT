package com.cinema.app;

import com.cinema.member.Member;
import com.cinema.member.MembershipGrade;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.time.LocalDate;
import java.util.Map;

import static com.cinema.app.WebUi.esc;
import static com.cinema.app.WebUi.pts;
import static com.cinema.app.WebUi.won;

/**
 * 웹 "내 정보" 화면 (/account) — D 파트(회원) 전용 페이지.
 * 등급(할인율·적립률)·다음 등급까지 남은 금액·포인트 사용 조건을 보여 주고,
 * 이름·전화번호·비밀번호를 바꾸거나 생년월일(예전 가입자)을 등록할 수 있다.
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
        Member me = WebUi.currentMember(x, app);
        if (me == null) {
            WebUi.redirect(x, "/login?next=" + WebUi.url("/account"));
            return;
        }
        String notice = "";
        int status = 200;
        if (WebUi.isPost(x)) {
            WebUi.Params p = WebUi.params(x);
            try {
                notice = WebUi.alert("ok", apply(me, Map.of(
                        "op", p.get("op"), "name", p.get("name"), "phone", p.get("phone"), "current", p.get("current"),
                        "next", p.get("next"), "confirm", p.get("confirm"), "birth", p.get("birth"))));
            } catch (RuntimeException ex) {
                status = 400;
                notice = WebUi.alert("err", ex.getMessage());
            }
        }
        WebUi.html(x, status, WebUi.page("내 정보", me, render(me, notice)));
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
            case "birth":
                m.registerBirthDate(AuthPages.parseDate(p.get("birth")));
                return "생년월일을 등록했어요. 이제 본인 좌석에 나이에 맞는 요금이 자동 적용돼요.";
            default:
                throw new IllegalArgumentException("알 수 없는 요청입니다.");
        }
    }

    /** 등급·포인트 요약 카드 (마이페이지와 같이 씀) */
    static String summaryCard(Member m) {
        MembershipGrade grade = m.getGrade();
        MembershipGrade next = m.getNextGrade();
        StringBuilder b = new StringBuilder("<div class='grid2'><div class='card'>");
        b.append("<div style='display:flex;align-items:center;gap:10px'>").append(WebUi.gradeBadge(m)).append("<h2 style='margin:0'>")
         .append(esc(m.getName())).append(" 님</h2></div><p class='meta'>아이디 ").append(esc(m.getId())).append(" · ").append(esc(m.getPhone())).append("</p>")
         .append("<p>예매 <b class='accent'>").append(grade.getDiscountPercent()).append("% 할인</b> · 정가의 <b class='ok'>").append(grade.getPointPercent())
         .append("% 적립</b> · 누적 결제 ").append(won(m.getTotalPaidAmount())).append("</p>");
        if (next == null) {
            b.append("<p class='gold'>최고 등급이에요!</p>");
        } else {
            long from = grade.getRequiredAmount();
            int percent = (int) Math.min(100, (m.getTotalPaidAmount() - from) * 100 / (next.getRequiredAmount() - from));
            b.append("<div class='bar'><span style='width:").append(percent).append("%'></span></div><p class='hint'>")
             .append(esc(next.getLabel())).append(" 등급까지 <b class='gold'>").append(won(m.getAmountToNextGrade())).append("</b> 남음 → 할인 ")
             .append(next.getDiscountPercent()).append("%, 적립 ").append(next.getPointPercent()).append("%</p>");
        }
        b.append("</div><div class='card points'><h2>포인트 <span class='gold'>").append(pts(m.getPoints())).append("</span></h2>");
        if (m.canUsePoints()) {
            b.append("<p>다음 결제 때 최대 <b class='gold'>").append(pts(m.getUsablePoints())).append("</b>까지 쓸 수 있어요.</p>");
        } else {
            b.append("<p><b class='gold'>").append(pts(Member.MIN_USABLE_POINTS - m.getPoints())).append("</b> 더 모으면 쓸 수 있어요.</p>");
        }
        b.append("<ul class='rules'><li>").append(pts(Member.MIN_USABLE_POINTS)).append(" 이상 모이면 결제 화면에서 사용</li><li>")
         .append(Member.POINT_USE_UNIT).append("P 단위 · 1P = 1원</li><li>예매 정가의 ").append(grade.getPointPercent())
         .append("% 적립 (등급이 오르면 적립률도 올라가요)</li></ul></div></div>");
        return b.toString();
    }

    private static String render(Member m, String notice) {
        StringBuilder b = new StringBuilder("<h1>내 정보</h1>").append(notice).append(summaryCard(m));
        MembershipGrade grade = m.getGrade();
        b.append("<div class='card' style='margin-top:16px'><h2>등급 혜택</h2><table class='t'><tr><th>등급</th><th>조건 (누적 결제)</th><th class='num'>예매 할인</th><th class='num'>정가 적립</th></tr>");
        for (MembershipGrade g : MembershipGrade.values()) {
            b.append(g == grade ? "<tr style='color:var(--gold);font-weight:700'>" : "<tr>")
             .append("<td>").append(esc(g.getLabel())).append(g == grade ? " ◀ 현재" : "").append("</td><td>").append(won(g.getRequiredAmount())).append(" 이상</td>")
             .append("<td class='num'>").append(g.getDiscountPercent()).append("%</td><td class='num'>").append(g.getPointPercent()).append("%</td></tr>");
        }
        b.append("</table></div>");

        LocalDate today = LocalDate.now();
        b.append("<div class='grid2' style='margin-top:16px'><div class='card'><h2>요금 기준 나이</h2>");
        if (m.getBirthDate() != null) {
            b.append("<p>").append(esc(m.getBirthDate())).append(" · 만 ").append(m.getAge(today)).append("세 → <b>")
             .append(m.isYouth(today) ? "청소년 요금" : "성인 요금").append("</b>이 본인 좌석에 자동 적용돼요.</p>")
             .append("<p class='hint'>요금 기준이라 생년월일은 바꿀 수 없어요.</p>");
        } else {
            b.append("<p class='muted'>생년월일이 없어서 예매할 때 직접 골라야 해요. 등록하면 자동 적용돼요 (한 번 등록하면 변경 불가).</p>")
             .append("<form method='post' action='/account'><input type='hidden' name='op' value='birth'>")
             .append("<label class='field'>생년월일<input type='date' name='birth' required max='").append(today).append("'></label>")
             .append("<button class='btn btn-sm'>등록</button></form>");
        }
        b.append("</div><div class='card'><h2>이름 · 전화번호</h2>")
         .append("<form method='post' action='/account'><input type='hidden' name='op' value='name'><label class='field'>새 이름<input name='name' required value='")
         .append(esc(m.getName())).append("'></label><button class='btn btn-ghost btn-sm'>이름 변경</button></form><br>")
         .append("<form method='post' action='/account'><input type='hidden' name='op' value='phone'><label class='field'>새 전화번호<input name='phone' required placeholder='010-0000-0000' value='")
         .append(esc(m.getPhone())).append("'></label><button class='btn btn-ghost btn-sm'>전화번호 변경</button></form></div></div>");

        b.append("<div class='card' style='margin-top:16px;max-width:560px'><h2>비밀번호 변경</h2><form method='post' action='/account'><input type='hidden' name='op' value='password'>")
         .append("<label class='field'>현재 비밀번호<input type='password' name='current' required autocomplete='current-password'></label>")
         .append("<label class='field'>새 비밀번호 (4자 이상)<input type='password' name='next' required minlength='4' autocomplete='new-password'></label>")
         .append("<label class='field'>새 비밀번호 확인<input type='password' name='confirm' required autocomplete='new-password'></label>")
         .append("<button class='btn btn-sm'>비밀번호 변경</button></form></div>");
        return b.toString();
    }
}
