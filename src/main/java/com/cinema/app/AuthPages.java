package com.cinema.app;

import com.cinema.member.Member;
import com.cinema.member.MemberManager;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

import static com.cinema.app.WebUi.esc;

/**
 * 로그인·회원가입·아이디 찾기·비밀번호 찾기 화면 (D 담당).
 * 실제 사이트처럼 로그인 창 아래에 아이디/비밀번호 찾기와 회원가입을 둔다.
 * 로그인은 아이디 또는 전화번호로 가능하고, 가입하면 바로 로그인된 상태로 원래 가려던 화면(예: 좌석 선택)으로 이어진다.
 */
final class AuthPages {
    private final CinemaApplication app;

    AuthPages(CinemaApplication app) {
        this.app = app;
    }

    // ===================== 로그인 =====================

    void login(HttpExchange x) throws IOException {
        WebUi.Params p = WebUi.params(x);
        String next = WebUi.safeNext(p.get("next"));
        String error = "";
        if (WebUi.isPost(x)) {
            try {
                Member m = app.members.login(p.get("id"), p.get("password"));
                WebUi.startSession(x, app, m);
                WebUi.redirect(x, next);
                return;
            } catch (RuntimeException e) {
                error = e.getMessage();
            }
        }
        String notice = next.startsWith("/seats") ? WebUi.alert("info", "예매하려면 로그인이 필요해요. 로그인하면 고르던 영화로 바로 이어집니다.") : "";
        String body = "<div class='auth'><div class='card'><h1>로그인</h1><p class='sub'>J4 CINEMA에 오신 것을 환영합니다</p>"
                + notice + WebUi.alert("err", error)
                + "<form method='post' action='/login'><input type='hidden' name='next' value='" + esc(next) + "'>"
                + "<label class='field'>아이디 또는 전화번호<input name='id' required autofocus autocomplete='username' value='" + esc(p.get("id"))
                + "' placeholder='예: movielover01 또는 010-1234-5678'></label>"
                + "<label class='field'>비밀번호<input name='password' type='password' required autocomplete='current-password' placeholder='비밀번호'></label>"
                + "<button class='btn btn-block'>로그인</button></form>"
                + "<div class='links'><a href='/find-id'>아이디 찾기</a><span>|</span><a href='/find-password'>비밀번호 찾기</a></div>"
                + "<div class='divider'>아직 회원이 아니신가요?</div>"
                + "<a class='btn btn-ghost btn-block' href='/register?next=" + WebUi.url(next) + "'>회원가입</a>"
                + "</div></div>";
        WebUi.html(x, error.isEmpty() ? 200 : 400, WebUi.page("로그인", null, body));
    }

    void logout(HttpExchange x) throws IOException {
        if (WebUi.isPost(x)) {
            WebUi.endSession(x, app);
        }
        WebUi.redirect(x, "/");
    }

    // ===================== 회원가입 =====================

    void register(HttpExchange x) throws IOException {
        WebUi.Params p = WebUi.params(x);
        String next = WebUi.safeNext(p.get("next"));
        String error = "";
        if (WebUi.isPost(x)) {
            try {
                if (!p.get("password").equals(p.get("password2"))) {
                    throw new IllegalArgumentException("비밀번호 확인이 일치하지 않습니다.");
                }
                LocalDate birth = parseDate(p.get("birth"));
                Member m = app.members.register(p.get("loginId"), p.get("name"), p.get("phone"), p.get("password"), birth);
                WebUi.startSession(x, app, m); // 가입하면 바로 로그인
                WebUi.html(x, 200, WebUi.page("가입 완료", m, welcome(m, next)));
                return;
            } catch (RuntimeException e) {
                error = e.getMessage();
            }
        }
        String body = "<div class='auth'><div class='card'><h1>회원가입</h1><p class='sub'>가입하면 등급별 할인과 포인트 적립 혜택을 받아요</p>"
                + WebUi.alert("err", error)
                + "<form method='post' action='/register' id='reg'><input type='hidden' name='next' value='" + esc(next) + "'>"
                + "<label class='field'>아이디<input name='loginId' id='loginId' required maxlength='16' autocomplete='username' value='" + esc(p.get("loginId"))
                + "' placeholder='영문으로 시작, 영문·숫자 4~16자'><span class='hint' id='idHint'>로그인할 때 쓰는 이름이에요. 예: movielover01</span></label>"
                + "<label class='field'>비밀번호<input name='password' id='pw' type='password' required minlength='4' autocomplete='new-password' placeholder='4자 이상'></label>"
                + "<label class='field'>비밀번호 확인<input name='password2' id='pw2' type='password' required autocomplete='new-password'><span class='hint' id='pwHint'></span></label>"
                + "<label class='field'>이름<input name='name' required value='" + esc(p.get("name")) + "' placeholder='홍길동'></label>"
                + "<label class='field'>생년월일<input name='birth' id='birth' type='date' required max='" + LocalDate.now() + "' value='" + esc(p.get("birth"))
                + "'><span class='hint' id='ageHint'>만 " + Member.ADULT_AGE + "세 미만은 청소년 요금(12,000원)이 자동 적용돼요</span></label>"
                + "<label class='field'>전화번호<input name='phone' required value='" + esc(p.get("phone"))
                + "' placeholder='010-1234-5678' pattern='010-\\d{4}-\\d{4}'><span class='hint'>아이디 대신 전화번호로도 로그인할 수 있어요</span></label>"
                + "<button class='btn btn-block'>가입하기</button></form>"
                + "<div class='divider'>이미 회원이신가요?</div><a class='btn btn-ghost btn-block' href='/login?next=" + WebUi.url(next) + "'>로그인</a>"
                + "</div></div>" + REGISTER_JS;
        WebUi.html(x, error.isEmpty() ? 200 : 400, WebUi.page("회원가입", null, body));
    }

    /** 아이디 중복 확인 (가입 화면에서 입력할 때마다 호출). ok / taken / invalid */
    void checkId(HttpExchange x) throws IOException {
        String id = WebUi.params(x).get("id");
        String result;
        try {
            MemberManager.requireLoginId(id);
            result = app.members.isLoginIdAvailable(id) ? "ok" : "taken";
        } catch (IllegalArgumentException e) {
            result = "invalid";
        }
        WebUi.bytes(x, "text/plain; charset=utf-8", result.getBytes(StandardCharsets.UTF_8));
    }

    private static String welcome(Member m, String next) {
        String go = next.equals("/") ? "<a class='btn btn-block' href='/'>영화 보러 가기</a>"
                : "<a class='btn btn-block' href='" + esc(next) + "'>하던 예매 계속하기</a>";
        int age = m.getAge(LocalDate.now());
        return "<div class='auth'><div class='card'><h1>가입을 환영합니다!</h1><p class='sub'>" + esc(m.getName()) + " 님, 지금 바로 로그인된 상태예요</p>"
                + "<p class='muted' style='text-align:center;margin:0 0 8px'>내 아이디</p><div class='big-id'>" + esc(m.getId()) + "</div>"
                + "<p class='hint' style='text-align:center'>다음부터는 이 아이디 또는 전화번호(" + esc(m.getPhone()) + ")로 로그인하세요</p>"
                + "<div class='card' style='margin:18px 0;background:var(--panel2)'>"
                + "<div class='sum'><span>나이</span><b>만 " + age + "세 · " + (m.isYouth(LocalDate.now()) ? "청소년 요금" : "일반(성인) 요금") + "</b></div>"
                + "<div class='sum'><span>등급</span><b>" + esc(m.getGrade().getLabel()) + " · 적립 " + m.getGrade().getPointPercent() + "%</b></div>"
                + "<div class='sum'><span>포인트</span><b>" + Member.MIN_USABLE_POINTS + "P 모이면 " + Member.POINT_USE_UNIT + "P 단위로 사용</b></div></div>"
                + go + "</div></div>";
    }

    // ===================== 아이디 찾기 =====================

    void findId(HttpExchange x) throws IOException {
        WebUi.Params p = WebUi.params(x);
        String result = "";
        String error = "";
        if (WebUi.isPost(x)) {
            try {
                Member m = app.members.findMemberForIdRecovery(p.get("name"), p.get("phone"));
                result = "<p class='muted' style='text-align:center;margin:0 0 8px'>" + esc(m.getName()) + " 님의 아이디</p>"
                        + "<div class='big-id'>" + esc(MemberManager.maskId(m.getId())) + "</div>"
                        + "<p class='hint' style='text-align:center'>개인정보 보호를 위해 일부를 가렸어요. 아이디가 기억나지 않으면 <b>전화번호로 로그인</b>할 수 있어요.</p>"
                        + "<div class='grid2' style='margin-top:16px'><a class='btn' href='/login'>로그인</a><a class='btn btn-ghost' href='/find-password'>비밀번호 찾기</a></div>";
            } catch (RuntimeException e) {
                error = e.getMessage();
            }
        }
        String form = "<form method='post' action='/find-id'>"
                + "<label class='field'>이름<input name='name' required value='" + esc(p.get("name")) + "'></label>"
                + "<label class='field'>가입한 전화번호<input name='phone' required placeholder='010-1234-5678' value='" + esc(p.get("phone")) + "'></label>"
                + "<button class='btn btn-block'>아이디 찾기</button></form>";
        String body = "<div class='auth'><div class='card'><h1>아이디 찾기</h1><p class='sub'>가입할 때 입력한 이름과 전화번호를 알려주세요</p>"
                + WebUi.alert("err", error) + (result.isEmpty() ? form : result)
                + "<div class='links'><a href='/login'>로그인</a><span>|</span><a href='/find-password'>비밀번호 찾기</a><span>|</span><a href='/register'>회원가입</a></div>"
                + "</div></div>";
        WebUi.html(x, error.isEmpty() ? 200 : 400, WebUi.page("아이디 찾기", null, body));
    }

    // ===================== 비밀번호 찾기(재설정) =====================

    void findPassword(HttpExchange x) throws IOException {
        WebUi.Params p = WebUi.params(x);
        String error = "";
        if (WebUi.isPost(x)) {
            try {
                if (!p.get("password").equals(p.get("password2"))) {
                    throw new IllegalArgumentException("새 비밀번호 확인이 일치하지 않습니다.");
                }
                app.members.resetPassword(p.get("loginId"), p.get("name"), p.get("phone"), p.get("password"));
                String done = "<div class='auth'><div class='card'><h1>비밀번호를 바꿨어요</h1>"
                        + "<p class='sub'>새 비밀번호로 로그인해 주세요</p><a class='btn btn-block' href='/login'>로그인하러 가기</a></div></div>";
                WebUi.html(x, 200, WebUi.page("비밀번호 재설정", null, done));
                return;
            } catch (RuntimeException e) {
                error = e.getMessage();
            }
        }
        String body = "<div class='auth'><div class='card'><h1>비밀번호 찾기</h1>"
                + "<p class='sub'>비밀번호는 암호화되어 저장돼 알려드릴 수 없어요.<br>본인 확인 후 새 비밀번호로 바꿀 수 있습니다.</p>"
                + WebUi.alert("err", error)
                + "<form method='post' action='/find-password'>"
                + "<label class='field'>아이디<input name='loginId' required value='" + esc(p.get("loginId")) + "'></label>"
                + "<label class='field'>이름<input name='name' required value='" + esc(p.get("name")) + "'></label>"
                + "<label class='field'>가입한 전화번호<input name='phone' required placeholder='010-1234-5678' value='" + esc(p.get("phone")) + "'></label>"
                + "<label class='field'>새 비밀번호<input name='password' type='password' required minlength='4' autocomplete='new-password'></label>"
                + "<label class='field'>새 비밀번호 확인<input name='password2' type='password' required autocomplete='new-password'></label>"
                + "<button class='btn btn-block'>비밀번호 재설정</button></form>"
                + "<div class='links'><a href='/login'>로그인</a><span>|</span><a href='/find-id'>아이디 찾기</a></div>"
                + "</div></div>";
        WebUi.html(x, error.isEmpty() ? 200 : 400, WebUi.page("비밀번호 찾기", null, body));
    }

    static LocalDate parseDate(String text) {
        try {
            return LocalDate.parse(text);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("생년월일을 정확히 입력해 주세요. (예: 2005-03-21)");
        }
    }

    private static final String REGISTER_JS = """
        <script>
        (function(){
          const id=document.getElementById('loginId'), hint=document.getElementById('idHint');
          let t;
          id.addEventListener('input',()=>{clearTimeout(t);t=setTimeout(async()=>{
            if(!id.value){hint.textContent='로그인할 때 쓰는 이름이에요. 예: movielover01';hint.style.color='';return;}
            const r=await (await fetch('/register/check-id?id='+encodeURIComponent(id.value))).text();
            const m={ok:['사용할 수 있는 아이디예요','#4cd290'],taken:['이미 사용 중인 아이디예요','#ff7a80'],invalid:['영문으로 시작하는 영문·숫자 4~16자로 입력해 주세요','#ffb547']}[r];
            hint.textContent=m[0];hint.style.color=m[1];},250);});
          const pw=document.getElementById('pw'),pw2=document.getElementById('pw2'),ph=document.getElementById('pwHint');
          function cp(){if(!pw2.value){ph.textContent='';return;}const ok=pw.value===pw2.value;ph.textContent=ok?'비밀번호가 일치해요':'비밀번호가 달라요';ph.style.color=ok?'#4cd290':'#ff7a80';}
          pw.addEventListener('input',cp);pw2.addEventListener('input',cp);
          const b=document.getElementById('birth'),ah=document.getElementById('ageHint');
          b.addEventListener('change',()=>{if(!b.value)return;const d=new Date(b.value),n=new Date();let a=n.getFullYear()-d.getFullYear();
            if(n.getMonth()<d.getMonth()||(n.getMonth()===d.getMonth()&&n.getDate()<d.getDate()))a--;
            ah.textContent='만 '+a+'세 · '+(a<19?'청소년 요금(12,000원)이 자동 적용돼요':'일반(성인) 요금(15,000원)이 적용돼요');ah.style.color='#f6c453';});
        })();
        </script>
        """;
}
