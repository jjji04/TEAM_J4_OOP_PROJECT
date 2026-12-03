package com.cinema.app;

import com.cinema.member.GradeDiscountPolicy;
import com.cinema.member.Member;
import com.cinema.member.MembershipGrade;
import com.cinema.movie.Movie;
import com.cinema.movie.Screening;
import com.cinema.pricing.AdultTicket;
import com.cinema.pricing.NoDiscountPolicy;
import com.cinema.pricing.PriceService;
import com.cinema.pricing.StudentDiscountPolicy;
import com.cinema.pricing.Ticket;
import com.cinema.pricing.YouthTicket;
import com.cinema.repository.CinemaStorage;
import com.cinema.repository.MembershipReservationService;
import com.cinema.repository.MembershipReservationService.PaymentRecord;
import com.cinema.reservation.Reservation;
import com.cinema.reservation.ReservationManager;
import com.cinema.reservation.ReservationStatus;
import com.cinema.reservation.Seat;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static com.cinema.app.WebUi.esc;
import static com.cinema.app.WebUi.pts;
import static com.cinema.app.WebUi.won;

/**
 * 영화 목록(홈) → 좌석 선택 → 결제(포인트 사용) → 예매 완료 화면 (D 담당, 웹 예매 흐름).
 *
 * 요금 규칙
 *  - 본인 좌석: 생년월일로 만 19세 미만이면 청소년(12,000원), 아니면 성인(15,000원) 자동 적용
 *  - 동반 좌석: 성인/청소년 직접 선택, 좌석마다 학생 할인(10%, C의 StudentDiscountPolicy) 선택
 *  - 등급 할인: 학생 할인 뒤 금액에 등급 할인율 적용 (GradeDiscountPolicy, C의 DiscountPolicy 구현)
 *  - 포인트: 결제 화면에서 보유 1,000P 이상일 때 100P 단위로, 결제 금액까지 사용 (1P = 1원)
 *  - 적립: 할인 전 정가 합계 × 등급 적립률
 * 좌석은 결제 화면에 들어가는 순간 B의 결제 대기(PENDING)로 10분간 잡힌다.
 */
final class BookingPages {
    static final int MAX_SEATS = 8;
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("M월 d일(E) HH:mm", Locale.KOREAN);
    private static final DateTimeFormatter SHORT = DateTimeFormatter.ofPattern("M/d(E) HH:mm", Locale.KOREAN);

    /** 결제 화면에서 좌석별 할인 내역을 보여주기 위한 예약 당시 정보 (화면 표시용, 저장 안 함) */
    private static final class Draft {
        final List<Boolean> student;
        final MembershipGrade gradeAtBooking;

        Draft(List<Boolean> student, MembershipGrade grade) {
            this.student = student;
            this.gradeAtBooking = grade;
        }
    }

    private final CinemaApplication app;
    private final CinemaStorage storage;
    private final Map<Integer, Draft> drafts = new HashMap<>();

    BookingPages(CinemaApplication app, CinemaStorage storage) {
        this.app = app;
        this.storage = storage;
    }

    private MembershipReservationService service() {
        return storage.membershipService();
    }

    private ReservationManager manager() {
        return storage.reservationManager();
    }

    // ===================== 포스터 =====================

    void poster(HttpExchange x, int movieId) throws IOException {
        Movie movie = app.movies.findMovie(movieId);
        if (movie == null) {
            WebUi.html(x, 404, WebUi.page("없음", null, "<h1>포스터가 없습니다</h1>"));
            return;
        }
        Path image = Posters.findImage(storage.dataDir().resolve("posters"), movie);
        if (image != null) {
            WebUi.bytes(x, Posters.contentType(image), Posters.read(image));
        } else {
            WebUi.bytes(x, "image/svg+xml; charset=utf-8", Posters.svgBytes(movie));
        }
    }

    static String posterImg(Movie m, String cls) {
        return "<img class='poster " + cls + "' src='/poster/" + m.getMovieId() + "' alt='" + esc(m.getTitle()) + " 포스터' loading='lazy'>";
    }

    // ===================== 홈 =====================

    void home(HttpExchange x) throws IOException {
        Member me = WebUi.currentMember(x, app);
        List<Movie> movies = app.movies.getMovies();
        StringBuilder b = new StringBuilder();

        Movie featured = null;
        for (Movie m : movies) {
            if (!upcoming(m).isEmpty()) {
                featured = m;
                break;
            }
        }
        if (featured != null) {
            b.append("<section class='hero'><div><small>NOW SHOWING · 지금 예매 가능</small><h1>").append(esc(featured.getTitle())).append("</h1>")
             .append("<p class='meta'>").append(esc(featured.getGenre())).append(" · ").append(featured.getRunningTime()).append("분</p>")
             .append("<p style='color:#c9cfdb;max-width:460px'>좌석을 고르고, 등급 할인과 포인트로 더 저렴하게. 예매 정가의 최대 5%가 포인트로 쌓여요.</p>");
            for (Screening s : upcoming(featured)) b.append(showtime(s));
            b.append("</div>").append(posterImg(featured, "")).append("</section>");
        }
        if (me != null) {
            MembershipGrade g = me.getGrade();
            b.append("<div class='card' style='margin-top:18px;display:flex;gap:14px;align-items:center;flex-wrap:wrap'>")
             .append(WebUi.gradeBadge(me)).append("<span><b>").append(esc(me.getName())).append("</b> 님은 <b>").append(esc(g.getLabel()))
             .append("</b> 등급 · 예매 <b class='accent'>").append(g.getDiscountPercent()).append("% 할인</b> · 정가의 <b class='ok'>")
             .append(g.getPointPercent()).append("% 적립</b> · 보유 <b class='gold'>").append(pts(me.getPoints())).append("</b></span>")
             .append("<a class='btn btn-ghost btn-sm' style='margin-left:auto' href='/mypage'>예매내역</a></div>");
        }

        b.append("<div class='section-title'><h2>현재 상영작</h2><span class='muted'>").append(movies.size()).append("편</span></div><div class='movies'>");
        for (Movie m : movies) {
            b.append("<article class='movie'>").append(posterImg(m, "")).append("<div class='info'><h3>").append(esc(m.getTitle())).append("</h3>")
             .append("<div class='meta'>").append(esc(m.getGenre())).append(" · ").append(m.getRunningTime()).append("분</div>");
            List<Screening> list = upcoming(m);
            if (list.isEmpty()) b.append("<p class='muted' style='font-size:13px'>예정된 상영이 없어요</p>");
            for (Screening s : list) b.append(showtime(s));
            b.append("</div></article>");
        }
        b.append("</div>");
        if (movies.isEmpty()) b.append("<p class='muted'>등록된 영화가 없습니다. 관리자 화면에서 영화를 등록하세요.</p>");

        b.append("<div class='section-title'><h2>멤버십 혜택</h2><a class='muted' href='/account'>내 등급 보기 →</a></div><div class='perks'>");
        for (MembershipGrade g : MembershipGrade.values()) {
            b.append("<div class='perk'><span class='badge grade-").append(g.name().toLowerCase()).append("'>").append(esc(g.getLabel())).append("</span>")
             .append("<p class='muted' style='margin:10px 0 4px'>누적 결제 ").append(won(g.getRequiredAmount())).append(" 이상</p>")
             .append("<b class='accent'>").append(g.getDiscountPercent()).append("%</b> <span class='muted'>예매 할인</span> &nbsp; ")
             .append("<b class='ok'>").append(g.getPointPercent()).append("%</b> <span class='muted'>정가 적립</span></div>");
        }
        b.append("</div><p class='muted' style='font-size:13px;margin-top:12px'>포인트는 ").append(pts(Member.MIN_USABLE_POINTS))
         .append(" 이상 모이면 결제 화면에서 ").append(Member.POINT_USE_UNIT).append("P 단위로 사용할 수 있어요 (1P = 1원). 만 ")
         .append(Member.ADULT_AGE).append("세 미만은 청소년 요금이 자동 적용됩니다.</p>");
        WebUi.html(x, 200, WebUi.page("영화", me, b.toString()));
    }

    private List<Screening> upcoming(Movie m) {
        List<Screening> list = new ArrayList<>();
        for (Screening s : app.movies.getScreenings(m.getMovieId())) {
            if (s.getStartTime().isAfter(LocalDateTime.now())) list.add(s);
        }
        list.sort((a, b) -> a.getStartTime().compareTo(b.getStartTime()));
        return list;
    }

    private static String showtime(Screening s) {
        return "<a class='chip' href='/seats?id=" + s.getScreeningId() + "'>" + esc(s.getStartTime().format(SHORT)) + " · "
                + esc(s.getTheater().getName()) + "</a>";
    }

    // ===================== 좌석 선택 =====================

    void seats(HttpExchange x) throws IOException {
        WebUi.Params p = WebUi.params(x);
        int id = p.getInt("id", -1);
        Member me = WebUi.currentMember(x, app);
        if (me == null) { // 예매는 로그인부터
            WebUi.redirect(x, "/login?next=" + WebUi.url("/seats?id=" + id));
            return;
        }
        Screening s = app.movies.findScreening(id);
        if (s == null) {
            message(x, me, 404, "상영 정보를 찾을 수 없어요", "다른 상영 시간을 골라 주세요.");
            return;
        }
        if (!s.getStartTime().isAfter(LocalDateTime.now())) {
            message(x, me, 400, "이미 시작한 상영이에요", "다른 상영 시간을 골라 주세요.");
            return;
        }
        Set<String> taken = new HashSet<>();
        for (Seat seat : manager().getReservedSeats(s)) taken.add(seat.getSeatId());
        List<String> all = s.getTheater().getSeatIds();

        StringBuilder map = new StringBuilder("<div class='seatmap'>");
        for (Map.Entry<String, List<String>> row : rows(all).entrySet()) {
            map.append("<div class='seatrow'><span class='rowlabel'>").append(esc(row.getKey())).append("</span>");
            for (String seat : row.getValue()) {
                map.append("<label class='seat'><input type='checkbox' value='").append(esc(seat)).append("'")
                   .append(taken.contains(seat) ? " disabled" : "").append("><span>").append(esc(seat)).append("</span></label>");
            }
            map.append("<span class='rowlabel'>").append(esc(row.getKey())).append("</span></div>");
        }
        map.append("</div>");

        MembershipGrade g = me.getGrade();
        LocalDate today = LocalDate.now();
        String selfType = me.getBirthDate() == null ? "" : me.isYouth(today) ? "youth" : "adult";
        String selfNote = me.getBirthDate() == null
                ? "생년월일이 없어 직접 선택 · <a class='accent' href='/account'>내 정보에서 등록</a>"
                : "만 " + me.getAge(today) + "세 → " + (me.isYouth(today) ? "청소년" : "성인") + " 요금 자동 적용";

        String body = "<h1>좌석 선택</h1><div class='booking'><div class='card'>"
                + "<div class='screen'>SCREEN</div>" + map
                + "<div class='legend'><span><i style='background:#2a3142'></i>선택 가능</span><span><i style='background:linear-gradient(135deg,#ff4f5a,#ff7a59)'></i>선택</span>"
                + "<span><i style='background:#1a1e27;border:1px solid #2a3040'></i>예매 완료</span></div>"
                + "<p class='muted' style='text-align:center;font-size:13px;margin-top:14px'>남은 좌석 " + (all.size() - taken.size()) + " / " + all.size()
                + " · 한 번에 최대 " + MAX_SEATS + "석 · 처음 고른 좌석이 본인 좌석이에요</p></div>"
                + "<aside class='side'><div class='card'><div class='mini'>" + posterImg(s.getMovie(), "") + "<div><h3>" + esc(s.getMovie().getTitle()) + "</h3>"
                + "<div class='meta'>" + esc(s.getStartTime().format(WHEN)) + "<br>" + esc(s.getTheater().getName()) + " · " + s.getMovie().getRunningTime() + "분</div></div></div></div>"
                + "<form class='card' method='post' action='/checkout' id='bookForm'><input type='hidden' name='id' value='" + s.getScreeningId() + "'>"
                + "<h3>선택한 좌석 <span class='muted' id='cnt'></span></h3><div id='rows'><p class='muted' id='empty'>좌석을 눌러 선택하세요</p></div>"
                + "<div style='margin-top:12px'><div class='sum'><span>정가 합계</span><b id='list'>0원</b></div>"
                + "<div class='sum'><span>학생 할인</span><b id='stu'>0원</b></div>"
                + "<div class='sum'><span>" + esc(g.getLabel()) + " 등급 할인 (" + g.getDiscountPercent() + "%)</span><b id='grd'>0원</b></div>"
                + "<div class='sum total'><span>예상 결제 금액</span><b id='tot'>0원</b></div>"
                + "<p class='hint'>포인트는 다음 결제 화면에서 쓸 수 있어요 · 적립 예정 <b class='ok' id='earn'>0P</b> (정가의 " + g.getPointPercent() + "%)</p></div>"
                + "<button class='btn btn-block' id='go' disabled>결제하기</button></form></aside></div>"
                + SEATS_JS.replace("{{ADULT}}", String.valueOf(new AdultTicket().getBasePrice()))
                          .replace("{{YOUTH}}", String.valueOf(new YouthTicket().getBasePrice()))
                          .replace("{{GRADE}}", String.valueOf(g.getDiscountPercent()))
                          .replace("{{RATE}}", String.valueOf(g.getPointPercent()))
                          .replace("{{MAX}}", String.valueOf(MAX_SEATS))
                          .replace("{{SELF_TYPE}}", selfType)
                          .replace("{{SELF_NOTE}}", selfNote.replace("'", "\\'"));
        WebUi.html(x, 200, WebUi.page("좌석 선택", me, body));
    }

    /** 좌석 ID를 행(앞 글자)별로 묶는다. A1~A8 → A행 */
    static Map<String, List<String>> rows(List<String> seatIds) {
        Map<String, List<String>> rows = new LinkedHashMap<>();
        for (String id : seatIds) {
            String row = id.isEmpty() ? "?" : id.substring(0, 1);
            rows.computeIfAbsent(row, k -> new ArrayList<>()).add(id);
        }
        return rows;
    }

    // ===================== 결제 =====================

    /** 좌석 선택 제출 → 좌석을 결제 대기로 잡고 결제 화면으로 */
    void createCheckout(HttpExchange x) throws IOException {
        Member me = WebUi.currentMember(x, app);
        WebUi.Params p = WebUi.params(x);
        int screeningId = p.getInt("id", -1);
        if (me == null) {
            WebUi.redirect(x, "/login?next=" + WebUi.url("/seats?id=" + screeningId));
            return;
        }
        try {
            List<String> seats = p.all("tseat");
            List<String> types = p.all("ttype");
            List<String> students = p.all("tstudent");
            if (seats.isEmpty()) throw new IllegalArgumentException("좌석을 한 개 이상 골라 주세요.");
            if (seats.size() > MAX_SEATS) throw new IllegalArgumentException("한 번에 최대 " + MAX_SEATS + "석까지 예매할 수 있어요.");
            if (types.size() != seats.size() || students.size() != seats.size()) throw new IllegalArgumentException("좌석 정보가 올바르지 않아요.");
            List<Ticket> tickets = new ArrayList<>();
            List<PriceService> prices = new ArrayList<>();
            List<Boolean> student = new ArrayList<>();
            for (int i = 0; i < seats.size(); i++) {
                boolean youth = i == 0 && me.getBirthDate() != null
                        ? me.isYouth(LocalDate.now())          // 본인 좌석은 나이로 결정 (화면 값을 믿지 않음)
                        : "youth".equals(types.get(i));
                tickets.add(youth ? new YouthTicket() : new AdultTicket());
                boolean isStudent = "yes".equals(students.get(i));
                student.add(isStudent);
                prices.add(new PriceService(policy(me.getGrade(), isStudent)));
            }
            Reservation r = service().reserve(me.getId(), screeningId, seats, tickets, prices);
            drafts.put(r.getReservationId(), new Draft(student, me.getGrade()));
            WebUi.redirect(x, "/checkout?r=" + r.getReservationId());
        } catch (RuntimeException e) {
            message(x, me, 400, "좌석을 잡지 못했어요", e.getMessage() + " 좌석 화면에서 다시 선택해 주세요.",
                    "<a class='btn' href='/seats?id=" + screeningId + "'>좌석 다시 선택</a>");
        }
    }

    static GradeDiscountPolicy policy(MembershipGrade grade, boolean student) {
        return new GradeDiscountPolicy(grade, student ? new StudentDiscountPolicy() : new NoDiscountPolicy());
    }

    /** 결제 화면 (포인트 사용 UI) */
    void showCheckout(HttpExchange x) throws IOException {
        checkoutPage(x, WebUi.params(x).getInt("r", -1), "");
    }

    private void checkoutPage(HttpExchange x, int rid, String error) throws IOException {
        Member me = WebUi.currentMember(x, app);
        if (me == null) {
            WebUi.redirect(x, "/login?next=" + WebUi.url("/checkout?r=" + rid));
            return;
        }
        manager().releaseExpired();
        Reservation r = manager().findById(rid);
        if (r == null || !r.getMember().getId().equals(me.getId())) {
            message(x, me, 404, "예약을 찾을 수 없어요", "예매내역에서 확인해 주세요.");
            return;
        }
        if (r.getStatus() == ReservationStatus.RESERVED) {
            WebUi.redirect(x, "/done?r=" + rid);
            return;
        }
        if (r.getStatus() == ReservationStatus.CANCELLED) {
            message(x, me, 410, "결제 시간이 지나 좌석이 풀렸어요", "결제는 좌석을 고른 뒤 10분 안에 해야 해요. 좌석을 다시 골라 주세요.",
                    "<a class='btn' href='/seats?id=" + r.getScreening().getScreeningId() + "'>좌석 다시 선택</a>");
            return;
        }
        Draft d = drafts.get(rid);
        MembershipGrade g = d != null ? d.gradeAtBooking : me.getGrade();
        int list = MembershipReservationService.listPrice(r);
        int total = r.getTotalPrice();

        StringBuilder rows = new StringBuilder("<table class='t'><tr><th>좌석</th><th>티켓</th><th class='num'>정가</th><th class='num'>할인</th><th class='num'>금액</th></tr>");
        int stuSum = 0, grdSum = 0;
        for (int i = 0; i < r.getSeats().size(); i++) {
            Ticket t = r.getTickets().get(i);
            int base = t.getBasePrice();
            String disc;
            int price;
            if (d != null) {
                GradeDiscountPolicy pol = policy(g, d.student.get(i));
                int stu = pol.innerDiscount(base), grd = pol.gradeDiscount(base);
                stuSum += stu;
                grdSum += grd;
                price = base - stu - grd;
                disc = (stu > 0 ? "학생 -" + won(stu) + "<br>" : "") + (grd > 0 ? g.getLabel() + " -" + won(grd) : stu > 0 ? "" : "-");
            } else {
                price = -1;
                disc = "";
            }
            rows.append("<tr><td><b>").append(esc(r.getSeats().get(i).getSeatId())).append("</b>").append(i == 0 ? " <span class='badge'>본인</span>" : "")
                .append("</td><td>").append(esc(t.getType())).append("</td><td class='num'>").append(won(base)).append("</td><td class='num muted' style='font-size:13px'>")
                .append(disc).append("</td><td class='num'>").append(price >= 0 ? won(price) : "").append("</td></tr>");
        }
        rows.append("</table>");
        if (d == null) grdSum = list - total; // 서버 재시작으로 내역이 없으면 합계만

        long left = Math.max(0, Duration.between(LocalDateTime.now(), r.getReservedAt().plus(ReservationManager.DEFAULT_PAYMENT_HOLD)).getSeconds());
        boolean canUse = me.canUsePoints();
        int maxUse = canUse ? Math.min(me.getUsablePoints(), total / Member.POINT_USE_UNIT * Member.POINT_USE_UNIT) : 0;
        int earn = me.getGrade().calculatePoints(list); // 결제 시점 등급 × 정가 (Member.recordPayment와 같은 계산)

        String pointBox = "<div class='card points'><h2>포인트 사용 <span class='gold' style='float:right'>보유 " + pts(me.getPoints()) + "</span></h2>"
                + (canUse
                    ? "<div class='row'><input type='number' id='use' min='0' max='" + maxUse + "' step='" + Member.POINT_USE_UNIT + "' value='0'><b class='gold'>P</b>"
                      + "<button type='button' class='btn btn-ghost btn-sm' data-add='100'>+100</button><button type='button' class='btn btn-ghost btn-sm' data-add='1000'>+1,000</button>"
                      + "<button type='button' class='btn btn-gold btn-sm' id='useMax'>최대 사용</button><button type='button' class='btn btn-ghost btn-sm' id='useReset'>초기화</button></div>"
                      + "<p class='hint'>이번에 최대 <b class='gold'>" + pts(maxUse) + "</b>까지 쓸 수 있어요</p>"
                    : "<p class='muted'>포인트가 <b class='gold'>" + pts(Member.MIN_USABLE_POINTS) + "</b> 이상 모이면 사용할 수 있어요. 앞으로 <b class='gold'>"
                      + pts(Member.MIN_USABLE_POINTS - me.getPoints()) + "</b> 더 모으면 돼요.</p><input type='hidden' id='use' value='0'>")
                + "<ul class='rules'><li>보유 포인트가 <b>" + pts(Member.MIN_USABLE_POINTS) + " 이상</b>일 때 사용할 수 있어요</li>"
                + "<li><b>" + Member.POINT_USE_UNIT + "P 단위</b>로 사용해요 (1P = 1원 할인)</li><li>결제 금액까지만 쓸 수 있어요</li>"
                + "<li>예매를 취소하면 쓴 포인트는 돌려받고, 이 예매로 적립된 포인트는 회수돼요</li></ul></div>";

        String body = "<h1>결제하기</h1>" + WebUi.alert("err", error)
                + "<div class='alert info'>좌석을 <b>10분</b> 동안 잡아 두었어요. 남은 시간 <span class='timer' id='timer' data-left='" + left + "'></span></div>"
                + "<div class='booking'><div><div class='card'><div class='mini'>" + posterImg(r.getScreening().getMovie(), "") + "<div><h2>" + esc(r.getScreening().getMovie().getTitle())
                + "</h2><div class='meta'>" + esc(r.getScreening().getStartTime().format(WHEN)) + " · " + esc(r.getScreening().getTheater().getName()) + "</div></div></div></div>"
                + "<div class='card'><h2>좌석·요금 내역</h2>" + rows + "</div>" + pointBox + "</div>"
                + "<aside class='side'><form class='card' method='post' action='/pay'><input type='hidden' name='r' value='" + rid + "'><input type='hidden' name='points' id='pointsField' value='0'>"
                + "<h2>결제 금액</h2>"
                + "<div class='sum'><span>정가 합계</span><b>" + won(list) + "</b></div>"
                + (stuSum > 0 ? "<div class='sum'><span>학생 할인</span><b>-" + won(stuSum) + "</b></div>" : "")
                + "<div class='sum'><span>" + esc(g.getLabel()) + " 등급 할인 (" + g.getDiscountPercent() + "%)</span><b>-" + won(grdSum) + "</b></div>"
                + "<div class='sum'><span>포인트 사용</span><b class='gold' id='usedView'>-0원</b></div>"
                + "<div class='sum total'><span>최종 결제 금액</span><b id='finalView'>" + won(total) + "</b></div>"
                + "<div class='earn'><span>적립 예정</span><b>+" + pts(earn) + "</b><span class='muted' style='font-size:12px'>정가 " + won(list) + " × "
                + esc(me.getGrade().getLabel()) + " " + me.getGrade().getPointPercent() + "%<br>(할인·포인트 사용과 관계없이 정가 기준)</span></div>"
                + "<button class='btn btn-block' style='margin-top:16px' id='payBtn'>" + won(total) + " 결제하기</button>"
                + "<p class='hint' style='text-align:center'>가상 결제입니다. 실제로 돈이 나가지 않아요.</p></form>"
                + "<form method='post' action='/checkout/cancel' style='margin-top:10px'><input type='hidden' name='r' value='" + rid + "'>"
                + "<button class='btn btn-ghost btn-block'>취소하고 좌석 다시 고르기</button></form></aside></div>"
                + CHECKOUT_JS.replace("{{TOTAL}}", String.valueOf(total)).replace("{{MAX}}", String.valueOf(maxUse))
                             .replace("{{UNIT}}", String.valueOf(Member.POINT_USE_UNIT)).replace("{{SID}}", String.valueOf(r.getScreening().getScreeningId()));
        WebUi.html(x, error.isEmpty() ? 200 : 400, WebUi.page("결제", me, body));
    }

    void pay(HttpExchange x) throws IOException {
        Member me = WebUi.currentMember(x, app);
        WebUi.Params p = WebUi.params(x);
        int rid = p.getInt("r", -1);
        if (me == null) {
            WebUi.redirect(x, "/login?next=" + WebUi.url("/checkout?r=" + rid));
            return;
        }
        try {
            int points = p.getInt("points", -1);
            if (points < 0) throw new IllegalArgumentException("사용할 포인트를 숫자로 입력해 주세요.");
            MembershipGrade before = me.getGrade();
            service().checkout(me.getId(), rid, points);
            Draft d = drafts.get(rid);
            drafts.put(rid, new Draft(d == null ? List.of() : d.student, before)); // 완료 화면에서 등급 상승 안내용
            WebUi.redirect(x, "/done?r=" + rid);
        } catch (RuntimeException e) {
            checkoutPage(x, rid, e.getMessage());
        }
    }

    void cancelCheckout(HttpExchange x) throws IOException {
        Member me = WebUi.currentMember(x, app);
        int rid = WebUi.params(x).getInt("r", -1);
        Reservation r = manager().findById(rid);
        if (me != null && r != null && r.getMember().getId().equals(me.getId()) && r.getStatus() == ReservationStatus.PENDING) {
            service().completePayment(me.getId(), rid, false); // B: 결제 실패 처리 → 좌석 해제
            drafts.remove(rid);
        }
        WebUi.redirect(x, r == null ? "/" : "/seats?id=" + r.getScreening().getScreeningId());
    }

    // ===================== 예매 완료 =====================

    void done(HttpExchange x) throws IOException {
        Member me = WebUi.currentMember(x, app);
        int rid = WebUi.params(x).getInt("r", -1);
        if (me == null) {
            WebUi.redirect(x, "/login?next=" + WebUi.url("/done?r=" + rid));
            return;
        }
        Reservation r = manager().findById(rid);
        PaymentRecord pay = service().getPayment(rid);
        if (r == null || !r.getMember().getId().equals(me.getId()) || r.getStatus() != ReservationStatus.RESERVED || pay == null) {
            WebUi.redirect(x, "/mypage");
            return;
        }
        Draft d = drafts.get(rid);
        String upgrade = d != null && d.gradeAtBooking != me.getGrade()
                ? WebUi.alert("ok", "축하해요! " + me.getGrade().getLabel() + " 등급으로 올라갔어요. 다음 예매부터 " + me.getGrade().getDiscountPercent()
                    + "% 할인, 정가의 " + me.getGrade().getPointPercent() + "% 적립!") : "";
        List<String> seatIds = new ArrayList<>();
        for (Seat s : r.getSeats()) seatIds.add(s.getSeatId());
        List<String> types = new ArrayList<>();
        for (Ticket t : r.getTickets()) types.add(t.getType());
        int list = MembershipReservationService.listPrice(r);
        String body = "<h1>예매가 완료됐어요 🎬</h1>" + upgrade
                + "<div class='ticket'>" + posterImg(r.getScreening().getMovie(), "") + "<div><h2 style='font-size:26px'>" + esc(r.getScreening().getMovie().getTitle()) + "</h2>"
                + "<dl class='kv'><dt>예매번호</dt><dd>" + rid + "</dd><dt>일시</dt><dd>" + esc(r.getScreening().getStartTime().format(WHEN)) + "</dd>"
                + "<dt>상영관</dt><dd>" + esc(r.getScreening().getTheater().getName()) + "</dd><dt>좌석</dt><dd>" + esc(String.join(", ", seatIds)) + "</dd>"
                + "<dt>티켓</dt><dd>" + esc(String.join(", ", types)) + "</dd>"
                + "<dt>정가</dt><dd>" + won(list) + "</dd><dt>할인</dt><dd>-" + won(list - r.getTotalPrice()) + "</dd>"
                + "<dt>포인트 사용</dt><dd class='gold'>-" + pts(pay.getUsedPoints()) + "</dd>"
                + "<dt>결제 금액</dt><dd class='accent' style='font-size:20px'>" + won(pay.getPaidAmount()) + "</dd>"
                + "<dt>적립</dt><dd class='ok'>+" + pts(pay.getEarnedPoints()) + "</dd></dl></div>"
                + "<div class='stub'><small>ADMIT " + seatIds.size() + "</small><div class='seats'>" + esc(String.join(" ", seatIds)) + "</div>"
                + "<small>" + esc(r.getScreening().getTheater().getName()) + " · " + esc(r.getScreening().getStartTime().format(SHORT)) + "</small>"
                + "<div class='no'>NO. " + String.format("%06d", rid) + "</div><small>상영 10분 전 입장</small></div></div>"
                + "<div class='card' style='margin-top:16px;display:flex;gap:12px;align-items:center;flex-wrap:wrap'>" + WebUi.gradeBadge(me)
                + "<span>현재 보유 <b class='gold'>" + pts(me.getPoints()) + "</b>"
                + (me.getNextGrade() == null ? " · 최고 등급이에요" : " · " + esc(me.getNextGrade().getLabel()) + "까지 " + won(me.getAmountToNextGrade())) + "</span>"
                + "<a class='btn btn-ghost btn-sm' style='margin-left:auto' href='/mypage'>예매내역</a><a class='btn btn-sm' href='/'>다른 영화 보기</a></div>";
        WebUi.html(x, 200, WebUi.page("예매 완료", me, body));
    }

    // ===================== 공통 =====================

    void message(HttpExchange x, Member me, int status, String title, String text) throws IOException {
        message(x, me, status, title, text, "<a class='btn' href='/'>영화 목록으로</a>");
    }

    void message(HttpExchange x, Member me, int status, String title, String text, String actions) throws IOException {
        WebUi.html(x, status, WebUi.page(title, me, "<div class='auth'><div class='card' style='text-align:center'><h1>" + esc(title) + "</h1><p class='muted'>"
                + esc(text) + "</p>" + actions + "</div></div>"));
    }

    private static final String SEATS_JS = """
        <script>
        (function(){
          const ADULT={{ADULT}},YOUTH={{YOUTH}},GRADE={{GRADE}},RATE={{RATE}},MAX={{MAX}},SELF='{{SELF_TYPE}}';
          const order=[],saved={};
          const rows=document.getElementById('rows'),form=document.getElementById('bookForm');
          const won=n=>n.toLocaleString('ko-KR')+'원';
          document.querySelectorAll('.seat input').forEach(cb=>cb.addEventListener('change',()=>{
            if(cb.checked){ if(order.length>=MAX){cb.checked=false;alert('한 번에 최대 '+MAX+'석까지 예매할 수 있어요.');return;} order.push(cb.value);}
            else order.splice(order.indexOf(cb.value),1);
            render();}));
          function remember(){rows.querySelectorAll('.ticket-row').forEach(r=>{saved[r.dataset.seat]=[r.querySelector('.ty').value,r.querySelector('.st').value];});}
          function render(){
            remember(); rows.innerHTML='';
            if(!order.length) rows.innerHTML="<p class='muted'>좌석을 눌러 선택하세요</p>";
            order.forEach((seat,i)=>{
              const self=i===0, s=saved[seat]||[self&&SELF?SELF:'adult','no'];
              const lock=self&&SELF;
              const d=document.createElement('div'); d.className='ticket-row'; d.dataset.seat=seat;
              d.innerHTML="<span class='sid'></span><div style='display:grid;grid-template-columns:1fr 1fr;gap:6px'>"
                +"<select class='ty'"+(lock?" disabled":"")+"><option value='adult'>성인 "+won(ADULT)+"</option><option value='youth'>청소년 "+won(YOUTH)+"</option></select>"
                +"<select class='st'><option value='no'>일반</option><option value='yes'>학생 10% 할인</option></select></div>"
                +"<span class='who'></span>"
                +"<input type='hidden' name='tseat'><input type='hidden' name='ttype'><input type='hidden' name='tstudent'>";
              d.querySelector('.sid').textContent=seat;
              d.querySelector('.who').innerHTML=self?'본인 좌석 · {{SELF_NOTE}}':'동반 좌석';
              d.querySelector('.ty').value=lock?SELF:s[0]; d.querySelector('.st').value=s[1];
              d.querySelectorAll('select').forEach(x=>x.addEventListener('change',calc));
              rows.appendChild(d);
            });
            calc();
          }
          function calc(){
            let list=0,stu=0,grd=0;
            rows.querySelectorAll('.ticket-row').forEach(r=>{
              const ty=r.querySelector('.ty').value, st=r.querySelector('.st').value;
              const base=ty==='youth'?YOUTH:ADULT, sd=st==='yes'?Math.floor(base/10):0, gd=Math.floor((base-sd)*GRADE/100);
              list+=base;stu+=sd;grd+=gd;
              r.querySelector('[name=tseat]').value=r.dataset.seat; r.querySelector('[name=ttype]').value=ty; r.querySelector('[name=tstudent]').value=st;
            });
            document.getElementById('list').textContent=won(list);
            document.getElementById('stu').textContent='-'+won(stu);
            document.getElementById('grd').textContent='-'+won(grd);
            document.getElementById('tot').textContent=won(list-stu-grd);
            document.getElementById('earn').textContent=Math.floor(list*RATE/100).toLocaleString('ko-KR')+'P';
            document.getElementById('cnt').textContent=order.length?order.length+'석':'';
            document.getElementById('go').disabled=!order.length;
          }
          render();
        })();
        </script>
        """;

    private static final String CHECKOUT_JS = """
        <script>
        (function(){
          const TOTAL={{TOTAL}},MAX={{MAX}},UNIT={{UNIT}};
          const use=document.getElementById('use'),won=n=>n.toLocaleString('ko-KR')+'원';
          function clamp(v){v=Math.floor((parseInt(v,10)||0)/UNIT)*UNIT;return Math.max(0,Math.min(MAX,v));}
          function upd(fix){const v=clamp(use.value); if(fix)use.value=v;
            document.getElementById('pointsField').value=v;
            document.getElementById('usedView').textContent='-'+won(v);
            document.getElementById('finalView').textContent=won(TOTAL-v);
            document.getElementById('payBtn').textContent=(TOTAL-v===0?'포인트로 전액 ':won(TOTAL-v)+' ')+'결제하기';}
          if(use.type==='number'){
            use.addEventListener('input',()=>upd(false)); use.addEventListener('change',()=>upd(true));
            document.querySelectorAll('[data-add]').forEach(b=>b.addEventListener('click',()=>{use.value=clamp((+use.value||0)+(+b.dataset.add));upd(true);}));
            document.getElementById('useMax').addEventListener('click',()=>{use.value=MAX;upd(true);});
            document.getElementById('useReset').addEventListener('click',()=>{use.value=0;upd(true);});
          }
          upd(true);
          const t=document.getElementById('timer');let left=+t.dataset.left;
          function tick(){const m=Math.floor(left/60),s=left%60;t.textContent=m+':'+String(s).padStart(2,'0');
            if(left<=0){alert('결제 시간(10분)이 지나 좌석이 풀렸어요. 좌석을 다시 골라 주세요.');location.href='/seats?id={{SID}}';return;}left--;setTimeout(tick,1000);}
          tick();
        })();
        </script>
        """;
}
