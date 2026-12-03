package com.cinema.app;

import com.cinema.member.Member;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 웹 화면 공통 도구 (D 담당): 레이아웃(헤더·푸터), 디자인(CSS), 요청 값 읽기, 응답 보내기, 로그인 세션.
 * 로그인 세션은 CinemaApplication과 같은 쿠키(sid)·같은 sessions 맵을 써서, 관리자 화면 등 기존 화면과 로그인이 공유된다.
 */
final class WebUi {
    private WebUi() { }

    // ===================== 요청 값 =====================

    /** 쿼리 문자열 + 폼 본문 값. 같은 이름이 여러 번 오면(좌석 여러 개) 순서대로 모두 보관 */
    static final class Params {
        private final Map<String, List<String>> values = new HashMap<>();

        String get(String name) {
            List<String> list = values.get(name);
            return list == null || list.isEmpty() ? "" : list.get(0).trim();
        }

        List<String> all(String name) {
            return values.getOrDefault(name, new ArrayList<>());
        }

        int getInt(String name, int fallback) {
            try {
                return Integer.parseInt(get(name));
            } catch (NumberFormatException e) {
                return fallback;
            }
        }

        void add(String raw) {
            if (raw == null || raw.isEmpty()) return;
            for (String pair : raw.split("&")) {
                String[] kv = pair.split("=", 2);
                if (kv[0].isEmpty()) continue;
                String key = URLDecoder.decode(kv[0], StandardCharsets.UTF_8);
                String value = kv.length > 1 ? URLDecoder.decode(kv[1], StandardCharsets.UTF_8) : "";
                values.computeIfAbsent(key, k -> new ArrayList<>()).add(value);
            }
        }
    }

    static Params params(HttpExchange x) throws IOException {
        Params p = new Params();
        p.add(x.getRequestURI().getRawQuery());
        if (isPost(x)) {
            p.add(new String(x.getRequestBody().readNBytes(65536), StandardCharsets.UTF_8));
        }
        return p;
    }

    static boolean isPost(HttpExchange x) {
        return "POST".equalsIgnoreCase(x.getRequestMethod());
    }

    // ===================== 로그인 세션 =====================

    static String sessionToken(HttpExchange x) {
        String cookie = x.getRequestHeaders().getFirst("Cookie");
        if (cookie == null) return "";
        for (String part : cookie.split(";")) {
            String s = part.trim();
            if (s.startsWith("sid=")) return s.substring(4);
        }
        return "";
    }

    static Member currentMember(HttpExchange x, CinemaApplication app) {
        return app.sessions.get(sessionToken(x));
    }

    static void startSession(HttpExchange x, CinemaApplication app, Member member) {
        String token = java.util.UUID.randomUUID().toString();
        app.sessions.put(token, member);
        x.getResponseHeaders().add("Set-Cookie", "sid=" + token + "; Path=/; HttpOnly; SameSite=Strict");
    }

    static void endSession(HttpExchange x, CinemaApplication app) {
        app.sessions.remove(sessionToken(x));
        x.getResponseHeaders().add("Set-Cookie", "sid=; Path=/; Max-Age=0; HttpOnly; SameSite=Strict");
    }

    /** 로그인 후 돌아갈 주소. 다른 사이트로 튀지 않게 이 사이트 안의 경로만 허용 */
    static String safeNext(String next) {
        if (next == null || !next.startsWith("/") || next.startsWith("//") || next.contains("\\")) return "/";
        return next;
    }

    static String url(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    // ===================== 응답 =====================

    static void html(HttpExchange x, int status, String html) throws IOException {
        byte[] data = html.getBytes(StandardCharsets.UTF_8);
        x.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
        x.getResponseHeaders().set("Cache-Control", "no-store");
        x.sendResponseHeaders(status, data.length);
        try (OutputStream out = x.getResponseBody()) {
            out.write(data);
        }
    }

    static void bytes(HttpExchange x, String contentType, byte[] data) throws IOException {
        x.getResponseHeaders().set("Content-Type", contentType);
        x.getResponseHeaders().set("Cache-Control", "max-age=60");
        x.sendResponseHeaders(200, data.length);
        try (OutputStream out = x.getResponseBody()) {
            out.write(data);
        }
    }

    /** POST 처리 후 다른 화면으로 보내기 (새로고침해도 다시 제출되지 않게: PRG 패턴) */
    static void redirect(HttpExchange x, String location) throws IOException {
        x.getResponseHeaders().set("Location", location);
        x.sendResponseHeaders(303, -1);
        x.close();
    }

    // ===================== 표시 =====================

    static String esc(Object o) {
        return String.valueOf(o).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }

    static String won(long amount) {
        return String.format("%,d원", amount);
    }

    static String pts(long points) {
        return String.format("%,dP", points);
    }

    static String gradeBadge(Member m) {
        return "<span class='badge grade-" + m.getGrade().name().toLowerCase() + "'>" + esc(m.getGrade().getLabel()) + "</span>";
    }

    static String alert(String kind, String message) {
        return message == null || message.isEmpty() ? "" : "<div class='alert " + kind + "'>" + esc(message) + "</div>";
    }

    /** 전체 페이지 틀: 헤더(로그인 상태에 따라 다름) + 본문 + 푸터 */
    static String page(String title, Member m, String body) {
        String user = m == null
                ? "<a class='nav-link' href='/login'>로그인</a><a class='btn btn-sm' href='/register'>회원가입</a>"
                : "<a class='user-chip' href='/mypage'>" + gradeBadge(m) + "<b>" + esc(m.getName()) + "</b> 님 · <span class='gold'>"
                  + pts(m.getPoints()) + "</span></a>"
                  + "<form method='post' action='/logout' class='inline'><button class='btn btn-ghost btn-sm'>로그아웃</button></form>";
        return "<!doctype html><html lang='ko'><head><meta charset='utf-8'>"
                + "<meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<title>" + esc(title) + " · J4 CINEMA</title><style>" + CSS + "</style></head><body>"
                + "<header class='top'><div class='wrap top-in'>"
                + "<a class='logo' href='/'><span class='logo-mark'>J4</span>CINEMA</a>"
                + "<nav class='menu'><a class='nav-link' href='/'>영화</a><a class='nav-link' href='/mypage'>예매내역</a>"
                + "<a class='nav-link' href='/account'>내 정보</a><a class='nav-link' href='/admin'>관리자</a></nav>"
                + "<div class='user'>" + user + "</div></div></header>"
                + "<main class='wrap'>" + body + "</main>"
                + "<footer class='foot'><div class='wrap'>J4 CINEMA · 객체지향프로그래밍 팀 프로젝트 · 결제는 가상 결제입니다</div></footer>"
                + "</body></html>";
    }

    static final String CSS = """
        :root{--bg:#0b0d12;--panel:#141821;--panel2:#1b202b;--line:#272d3a;--text:#eef0f5;--muted:#8d95a6;
          --accent:#ff4f5a;--accent2:#ff7a59;--gold:#f6c453;--ok:#4cd290;--warn:#ffb547;--radius:16px}
        *{box-sizing:border-box}
        body{margin:0;background:radial-gradient(1200px 600px at 80% -10%,#2a1630 0%,transparent 60%),var(--bg);
          color:var(--text);font:15px/1.6 "Pretendard","Apple SD Gothic Neo","Malgun Gothic",system-ui,sans-serif}
        a{color:inherit;text-decoration:none}
        .wrap{max-width:1160px;margin:0 auto;padding:0 22px}
        main.wrap{padding-top:28px;padding-bottom:60px;min-height:76vh}
        .top{position:sticky;top:0;z-index:10;background:rgba(11,13,18,.82);backdrop-filter:blur(12px);border-bottom:1px solid var(--line)}
        .top-in{display:flex;align-items:center;gap:26px;height:66px}
        .logo{font-weight:900;letter-spacing:3px;font-size:20px;display:flex;align-items:center;gap:8px}
        .logo-mark{background:linear-gradient(135deg,var(--accent),var(--accent2));color:#fff;border-radius:8px;padding:2px 7px;letter-spacing:0;font-size:16px}
        .menu{display:flex;gap:4px;flex:1}
        .nav-link{padding:8px 12px;border-radius:10px;color:var(--muted)}
        .nav-link:hover{color:var(--text);background:var(--panel2)}
        .user{display:flex;align-items:center;gap:10px}
        .user-chip{display:flex;align-items:center;gap:7px;background:var(--panel);border:1px solid var(--line);padding:6px 12px;border-radius:999px;font-size:14px}
        .inline{display:inline;margin:0}
        .gold{color:var(--gold)} .muted{color:var(--muted)} .ok{color:var(--ok)} .accent{color:var(--accent)}
        .btn{display:inline-flex;align-items:center;justify-content:center;gap:6px;border:0;cursor:pointer;font:inherit;font-weight:700;
          color:#fff;background:linear-gradient(135deg,var(--accent),var(--accent2));padding:12px 20px;border-radius:12px;transition:.15s}
        .btn:hover{filter:brightness(1.08);transform:translateY(-1px)}
        .btn:disabled{opacity:.4;cursor:not-allowed;transform:none}
        .btn-sm{padding:7px 13px;font-size:14px;border-radius:10px}
        .btn-ghost{background:transparent;border:1px solid var(--line);color:var(--text)}
        .btn-ghost:hover{background:var(--panel2)}
        .btn-block{width:100%}
        .btn-gold{background:linear-gradient(135deg,#f6c453,#ff9f43);color:#1a1205}
        .chip{display:inline-block;padding:7px 12px;border-radius:10px;background:var(--panel2);border:1px solid var(--line);font-size:14px;margin:4px 6px 0 0}
        .chip:hover{border-color:var(--accent);color:#fff}
        .badge{display:inline-block;font-size:12px;font-weight:800;padding:2px 8px;border-radius:999px;background:#3a4152}
        .grade-basic{background:#3a4152;color:#cfd5e2} .grade-silver{background:#cfd6e4;color:#1c2230} .grade-gold{background:linear-gradient(135deg,#f6c453,#ffb347);color:#2a1a00}
        .st-RESERVED{background:rgba(76,210,144,.15);color:var(--ok)} .st-PENDING{background:rgba(255,181,71,.15);color:var(--warn)} .st-CANCELLED{background:#2b303c;color:var(--muted)}
        .card{background:var(--panel);border:1px solid var(--line);border-radius:var(--radius);padding:22px}
        .card + .card{margin-top:16px}
        h1{font-size:30px;margin:6px 0 18px;letter-spacing:-.5px} h2{font-size:20px;margin:0 0 12px} h3{margin:0 0 8px}
        .section-title{display:flex;align-items:end;justify-content:space-between;margin:40px 0 16px}
        .alert{padding:12px 16px;border-radius:12px;margin:0 0 16px;font-weight:600}
        .alert.err{background:rgba(255,79,90,.12);border:1px solid rgba(255,79,90,.4);color:#ff9aa1}
        .alert.ok{background:rgba(76,210,144,.12);border:1px solid rgba(76,210,144,.35);color:#9ff0c6}
        .alert.info{background:rgba(246,196,83,.1);border:1px solid rgba(246,196,83,.3);color:#ffe3a3}
        label.field{display:block;margin:0 0 14px;font-size:14px;color:var(--muted)}
        label.field input,label.field select{display:block;width:100%;margin-top:6px;padding:13px 14px;font:inherit;color:var(--text);
          background:var(--bg);border:1px solid var(--line);border-radius:12px;outline:none}
        label.field input:focus{border-color:var(--accent)}
        .hint{font-size:13px;color:var(--muted);margin-top:5px;display:block}
        table.t{width:100%;border-collapse:collapse}
        table.t th,table.t td{padding:11px 10px;border-bottom:1px solid var(--line);text-align:left}
        table.t th{color:var(--muted);font-weight:600;font-size:13px}
        table.t td.num,table.t th.num{text-align:right}
        .foot{border-top:1px solid var(--line);color:var(--muted);font-size:13px;padding:24px 0}
        /* 홈 */
        .hero{position:relative;display:grid;grid-template-columns:1.2fr .8fr;gap:30px;align-items:center;padding:42px;border-radius:24px;overflow:hidden;
          background:linear-gradient(120deg,#1a1020 0%,#14182a 60%,#101521 100%);border:1px solid var(--line)}
        .hero small{letter-spacing:3px;color:var(--accent2);font-weight:800}
        .hero h1{font-size:46px;margin:10px 0}
        .hero .poster{max-width:280px;justify-self:center;box-shadow:0 30px 60px rgba(0,0,0,.55);transform:rotate(2deg)}
        .meta{color:var(--muted);font-size:14px}
        .movies{display:grid;grid-template-columns:repeat(auto-fill,minmax(220px,1fr));gap:22px}
        .movie{background:var(--panel);border:1px solid var(--line);border-radius:var(--radius);overflow:hidden;transition:.2s}
        .movie:hover{transform:translateY(-4px);border-color:#3a4256;box-shadow:0 16px 40px rgba(0,0,0,.4)}
        .movie .info{padding:14px 16px 18px}
        .poster{display:block;width:100%;aspect-ratio:2/3;object-fit:cover;border-radius:12px;background:#222}
        .movie .poster{border-radius:0}
        .perks{display:grid;grid-template-columns:repeat(3,1fr);gap:16px}
        .perk{padding:20px;border-radius:var(--radius);border:1px solid var(--line);background:var(--panel)}
        .perk b{font-size:26px}
        /* 로그인·가입 */
        .auth{max-width:440px;margin:30px auto}
        .auth .card{padding:30px}
        .auth h1{text-align:center;margin-bottom:6px}
        .auth .sub{text-align:center;color:var(--muted);margin:0 0 24px}
        .links{display:flex;justify-content:center;gap:14px;margin-top:16px;font-size:14px;color:var(--muted)}
        .links a:hover{color:var(--text)}
        .divider{display:flex;align-items:center;gap:12px;color:var(--muted);font-size:13px;margin:22px 0}
        .divider:before,.divider:after{content:"";flex:1;height:1px;background:var(--line)}
        .big-id{font-size:30px;font-weight:900;letter-spacing:1px;color:var(--gold);text-align:center;padding:16px;border:1px dashed #5b4a1e;border-radius:14px;background:rgba(246,196,83,.06)}
        /* 좌석 */
        .booking{display:grid;grid-template-columns:1fr 360px;gap:22px;align-items:start}
        .screen{margin:6px auto 26px;max-width:520px;text-align:center;font-size:12px;letter-spacing:6px;color:#aab3c5;padding-top:14px;
          border-top:4px solid #8fa3c8;border-radius:50%/18px;box-shadow:0 -12px 30px -10px rgba(143,163,200,.6)}
        .seatmap{display:grid;gap:8px;justify-content:center}
        .seatrow{display:flex;gap:8px;align-items:center}
        .rowlabel{width:20px;color:var(--muted);font-size:12px;text-align:center}
        .seat input{position:absolute;opacity:0;pointer-events:none}
        .seat span{display:flex;align-items:center;justify-content:center;width:42px;height:38px;border-radius:10px 10px 6px 6px;
          background:#2a3142;border:1px solid #39415a;font-size:12px;cursor:pointer;transition:.12s}
        .seat span:hover{border-color:var(--accent)}
        .seat input:checked+span{background:linear-gradient(135deg,var(--accent),var(--accent2));border-color:transparent;color:#fff;font-weight:800}
        .seat input:disabled+span{background:#1a1e27;border-color:#232836;color:#4a5163;cursor:not-allowed;text-decoration:line-through}
        .legend{display:flex;gap:16px;justify-content:center;margin-top:20px;font-size:13px;color:var(--muted)}
        .legend i{display:inline-block;width:14px;height:12px;border-radius:4px;margin-right:6px;vertical-align:-1px}
        .side{position:sticky;top:86px}
        .mini{display:flex;gap:14px;align-items:center}
        .mini .poster{width:74px;border-radius:8px}
        .ticket-row{display:grid;grid-template-columns:52px 1fr;gap:8px 10px;align-items:center;padding:12px 0;border-bottom:1px solid var(--line)}
        .ticket-row .sid{font-weight:900;font-size:18px}
        .ticket-row select{width:100%;padding:8px;border-radius:9px;background:var(--bg);color:var(--text);border:1px solid var(--line);font:inherit;font-size:13px}
        .ticket-row .who{grid-column:2;font-size:12px;color:var(--muted)}
        .sum{display:flex;justify-content:space-between;padding:6px 0;color:var(--muted)}
        .sum b{color:var(--text)}
        .sum.total{font-size:20px;color:var(--text);border-top:1px solid var(--line);margin-top:8px;padding-top:12px}
        .sum.total b{color:var(--accent)}
        /* 결제 */
        .timer{font-variant-numeric:tabular-nums;font-weight:800;color:var(--warn)}
        .points{border:1px solid #4d3f1a;background:linear-gradient(180deg,rgba(246,196,83,.08),rgba(246,196,83,.02))}
        .points .row{display:flex;gap:8px;flex-wrap:wrap;align-items:center}
        .points input{width:150px;padding:11px;border-radius:10px;border:1px solid #5b4a1e;background:var(--bg);color:var(--gold);font:inherit;font-weight:800;text-align:right}
        .rules{margin:12px 0 0;padding-left:18px;color:var(--muted);font-size:13px}
        .earn{display:flex;gap:12px;align-items:center;padding:14px 16px;border-radius:12px;background:rgba(76,210,144,.08);border:1px solid rgba(76,210,144,.25);margin-top:14px}
        .earn b{color:var(--ok);font-size:20px}
        .bar{height:10px;background:#2a3142;border-radius:99px;overflow:hidden}
        .bar span{display:block;height:100%;background:linear-gradient(90deg,var(--gold),#ff9f43)}
        /* 티켓·내역 */
        .ticket{display:grid;grid-template-columns:150px 1fr 190px;gap:24px;background:linear-gradient(135deg,#1b1f2b,#151924);border:1px solid var(--line);border-radius:22px;padding:24px;position:relative}
        .ticket:after{content:"";position:absolute;right:226px;top:-1px;bottom:-1px;border-left:2px dashed #2f3546}
        .kv{display:grid;grid-template-columns:110px 1fr;gap:6px 12px}
        .kv dt{color:var(--muted)} .kv dd{margin:0;font-weight:600}
        .history{display:grid;grid-template-columns:70px 1fr auto;gap:16px;align-items:center;padding:16px;border:1px solid var(--line);border-radius:14px;background:var(--panel);margin-bottom:12px}
        .history .poster{width:70px;border-radius:8px}
        .grid2{display:grid;grid-template-columns:1fr 1fr;gap:16px}
        .stub{display:flex;flex-direction:column;align-items:center;justify-content:center;text-align:center;gap:6px;padding-left:12px}
        .stub small{color:var(--muted);letter-spacing:3px;font-size:11px}
        .stub .seats{font-size:30px;font-weight:900;line-height:1.2}
        .stub .no{font-family:ui-monospace,Consolas,monospace;color:var(--gold);font-size:13px;letter-spacing:2px}
        @media (max-width:900px){.booking,.hero,.grid2,.perks{grid-template-columns:1fr}.ticket{grid-template-columns:1fr}.ticket:after{display:none}
          .menu{display:none}.side{position:static}.seat span{width:34px;height:32px}}
        """;
}
