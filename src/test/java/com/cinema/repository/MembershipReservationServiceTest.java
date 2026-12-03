package com.cinema.repository;

import com.cinema.member.GradeDiscountPolicy;
import com.cinema.member.Member;
import com.cinema.member.MemberManager;
import com.cinema.member.MembershipGrade;
import com.cinema.movie.Movie;
import com.cinema.movie.MovieService;
import com.cinema.movie.Screening;
import com.cinema.movie.Theater;
import com.cinema.pricing.AdultTicket;
import com.cinema.pricing.NoDiscountPolicy;
import com.cinema.pricing.PaymentService;
import com.cinema.pricing.PriceService;
import com.cinema.pricing.StudentDiscountPolicy;
import com.cinema.pricing.Ticket;
import com.cinema.pricing.YouthTicket;
import com.cinema.repository.MembershipReservationService.PaymentRecord;
import com.cinema.reservation.Reservation;
import com.cinema.reservation.ReservationManager;
import com.cinema.reservation.ReservationService;
import com.cinema.reservation.ReservationStatus;
import com.cinema.reservation.SeatManager;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * 회원 혜택 예약 서비스 테스트 (D): 등급 할인, 포인트 사용 규칙, 정가 기준 적립, 취소 시 포인트 반환·회수, 저장·복원.
 * 실행: 전체 소스를 컴파일한 뒤 java com.cinema.repository.MembershipReservationServiceTest
 */
public class MembershipReservationServiceTest {
    private static int passed = 0;

    /** 결제 횟수와 금액을 기록하는 가짜 결제 (C의 PaymentService를 상속) */
    static class RecordingPayment extends PaymentService {
        final List<Integer> paid = new ArrayList<>();
        boolean fail = false;

        @Override
        public void pay(int amount) {
            if (fail) throw new IllegalStateException("카드 결제 실패");
            super.pay(amount);
            paid.add(amount);
        }
    }

    public static void main(String[] args) throws IOException {
        gradeDiscountPolicy();
        checkoutAndCancel();
        expiry();
        persistence();
        System.out.println("통과 " + passed + "건, 실패 없음");
    }

    private static void gradeDiscountPolicy() {
        check("BASIC 할인 0%", new GradeDiscountPolicy(MembershipGrade.BASIC).discount(15_000) == 0);
        check("SILVER 할인 5%", new GradeDiscountPolicy(MembershipGrade.SILVER).discount(15_000) == 750);
        check("GOLD 할인 10%", new GradeDiscountPolicy(MembershipGrade.GOLD).discount(12_000) == 1_200);
        GradeDiscountPolicy both = new GradeDiscountPolicy(MembershipGrade.GOLD, new StudentDiscountPolicy());
        check("학생 먼저, 남은 금액에 등급 할인", both.innerDiscount(15_000) == 1_500 && both.gradeDiscount(15_000) == 1_350);
        check("합계 할인", both.discount(15_000) == 2_850);
        check("C의 PriceService에 그대로 사용", new PriceService(both).calculatePrice(new AdultTicket()) == 12_150);
        check("학생 없음 = NoDiscount", new GradeDiscountPolicy(MembershipGrade.SILVER, new NoDiscountPolicy()).discount(12_000) == 600);
        expectThrows("null 등급 거부", () -> new GradeDiscountPolicy(null));
    }

    static class World {
        final MemberManager members = new MemberManager();
        final MovieService movies = new MovieService();
        final ReservationManager manager;
        final RecordingPayment payment = new RecordingPayment();
        final MembershipReservationService service;
        final Screening screening;

        World(Clock clock) {
            manager = new ReservationManager(new SeatManager(), clock, ReservationManager.DEFAULT_PAYMENT_HOLD);
            service = new MembershipReservationService(members, movies, manager, new PriceService(), payment);
            Theater t = new Theater(1, "1관", List.of("A1", "A2", "A3", "A4", "A5", "A6", "A7", "A8", "B1", "B2", "B3", "B4"));
            movies.addTheater(t);
            Movie m = new Movie(1, "테스트", 100, "SF");
            movies.addMovie(m);
            screening = new Screening(1, m, t, LocalDateTime.now().plusDays(3));
            movies.addScreening(screening);
        }

        Reservation reserve(Member who, List<String> seats, List<Ticket> tickets, PriceService price) {
            List<PriceService> prices = new ArrayList<>();
            for (int i = 0; i < tickets.size(); i++) prices.add(price);
            return service.reserve(who.getId(), 1, seats, tickets, prices);
        }
    }

    private static void checkoutAndCancel() {
        World w = new World(Clock.systemDefaultZone());
        Member kim = w.members.register("kimfan01", "김영화", "010-1000-2000", "pw1234", LocalDate.of(2000, 1, 1));

        // 1) 포인트 없이 결제: 정가 15,000 × 1% = 150P
        Reservation r1 = w.reserve(kim, List.of("A1"), List.<Ticket>of(new AdultTicket()), new PriceService());
        PaymentRecord p1 = w.service.checkout(kim.getId(), r1.getReservationId(), 0);
        check("결제 완료 상태", r1.getStatus() == ReservationStatus.RESERVED);
        check("낸 돈 15,000", p1.getPaidAmount() == 15_000 && w.payment.paid.get(0) == 15_000);
        check("정가 기준 1% 적립", p1.getEarnedPoints() == 150 && kim.getPoints() == 150);
        expectThrows("같은 예약 두 번 결제 거부", () -> w.service.checkout(kim.getId(), r1.getReservationId(), 0));
        check("두 번 결제 시도해도 포인트 그대로", kim.getPoints() == 150);

        // 2) 포인트 규칙: 1,000P 미만이면 사용 불가 → 아무것도 안 바뀜
        Reservation r2 = w.reserve(kim, List.of("A2"), List.<Ticket>of(new AdultTicket()), new PriceService());
        expectThrows("1,000P 미만 사용 거부", () -> w.service.checkout(kim.getId(), r2.getReservationId(), 100));
        check("거부되면 결제 대기 유지", r2.getStatus() == ReservationStatus.PENDING && kim.getPoints() == 150);

        // 포인트 모으기: 실버 승급까지 결제 (85,000원 더) → 등급 변화 확인
        Reservation big = w.reserve(kim, List.of("A3", "A4", "A5", "A6", "A7", "A8"),
                List.<Ticket>of(new AdultTicket(), new AdultTicket(), new AdultTicket(), new AdultTicket(), new AdultTicket(), new AdultTicket()),
                new PriceService());
        w.service.checkout(kim.getId(), big.getReservationId(), 0);
        w.service.checkout(kim.getId(), r2.getReservationId(), 0);
        check("누적 120,000 → 실버", kim.getGrade() == MembershipGrade.SILVER && kim.getTotalPaidAmount() == 120_000);
        check("포인트 1,500 (실버 된 뒤 결제는 3%)", kim.getPoints() == 150 + 900 + 450);

        // 3) 실버: 등급 할인 5% + 포인트 사용 + 정가 기준 3% 적립
        PriceService silver = new PriceService(new GradeDiscountPolicy(kim.getGrade()));
        Reservation r3 = w.reserve(kim, List.of("B1", "B2"), List.<Ticket>of(new AdultTicket(), new YouthTicket()), silver);
        check("등급 할인 반영 총액 (14,250 + 11,400)", r3.getTotalPrice() == 25_650);
        expectThrows("100P 단위 아니면 거부", () -> w.service.checkout(kim.getId(), r3.getReservationId(), 150));
        expectThrows("보유보다 많이 쓰면 거부", () -> w.service.checkout(kim.getId(), r3.getReservationId(), 1_600));
        expectThrows("음수 포인트 거부", () -> w.service.checkout(kim.getId(), r3.getReservationId(), -100));
        int paymentsBefore = w.payment.paid.size();
        w.payment.fail = true;
        expectThrows("결제 실패하면 예외", () -> w.service.checkout(kim.getId(), r3.getReservationId(), 1_000));
        check("결제 실패 시 포인트·상태 그대로", kim.getPoints() == 1_500 && r3.getStatus() == ReservationStatus.PENDING
                && w.payment.paid.size() == paymentsBefore);
        w.payment.fail = false;
        PaymentRecord p3 = w.service.checkout(kim.getId(), r3.getReservationId(), 1_000);
        check("포인트 1,000 사용 → 24,650원 결제", p3.getUsedPoints() == 1_000 && p3.getPaidAmount() == 24_650);
        check("적립은 정가 27,000 × 3% = 810", p3.getEarnedPoints() == 810);
        check("포인트 = 1,500 - 1,000 + 810", kim.getPoints() == 1_310);
        check("누적 결제는 낸 돈만", kim.getTotalPaidAmount() == 120_000 + 24_650);

        // 4) 취소: 쓴 1,000P 돌려받고 810P 회수, 누적 결제 감소
        w.service.cancel(kim.getId(), r3.getReservationId());
        check("취소 후 포인트 1,500으로 복귀", kim.getPoints() == 1_500);
        check("취소 후 누적 결제 복귀", kim.getTotalPaidAmount() == 120_000);
        check("취소 후 결제 기록 삭제", w.service.getPayment(r3.getReservationId()) == null);
        check("취소 후 좌석 해제", w.manager.isAvailable(w.screening, "B1"));

        // 5) 적립 포인트를 이미 써 버린 예약은 취소 거부 (상태 그대로)
        Member lee = w.members.register("leefan02", "이영화", "010-3000-4000", "pw1234", LocalDate.of(2001, 2, 2));
        Reservation l1 = w.reserve(lee, List.of("B3", "B4"), List.<Ticket>of(new AdultTicket(), new AdultTicket()), new PriceService());
        for (int i = 0; i < 4; i++) { // 30,000원씩 결제한 이력 → 포인트 1,200 + 실버
            lee.recordPayment(30_000);
        }
        check("lee 포인트 1,200", lee.getPoints() == 1_200);
        w.service.checkout(lee.getId(), l1.getReservationId(), 0); // 실버: +900P (정가 30,000 × 3%) → 2,100
        lee.usePoints(2_000); // 적립분까지 써 버림 → 100P
        expectThrows("적립 포인트 써 버린 예약 취소 거부", () -> w.service.cancel(lee.getId(), l1.getReservationId()));
        check("거부되면 예약·포인트 그대로", l1.getStatus() == ReservationStatus.RESERVED && lee.getPoints() == 100);

        // 6) 이미 예약된 좌석은 다른 회원이 못 잡음
        Member park = w.members.register("parkfan3", "박영화", "010-5000-6000", "pw1234", LocalDate.of(2010, 5, 5));
        expectThrows("예약된 좌석 중복 거부", () -> w.reserve(park, List.of("A1"), List.<Ticket>of(new YouthTicket()), new PriceService()));
        check("아이디 중복(대소문자 무시) 거부", !w.members.isLoginIdAvailable("PARKFAN3"));
    }

    private static void expiry() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-01T10:00:00Z"));
        World w = new World(clock);
        Member m = w.members.register("timeuser", "시간", "010-7000-8000", "pw1234", LocalDate.of(1999, 9, 9));
        m.recordPayment(150_000);
        Reservation r = w.reserve(m, List.of("A1"), List.<Ticket>of(new AdultTicket()), new PriceService());
        clock.add(Duration.ofMinutes(11));
        int points = m.getPoints();
        expectThrows("10분 지나면 결제 거부", () -> w.service.checkout(m.getId(), r.getReservationId(), 1_000));
        check("만료로 좌석 해제·포인트 그대로", r.getStatus() == ReservationStatus.CANCELLED && m.getPoints() == points);

        // 부모 타입으로 써도 재정의된 결제가 동작 (동적 바인딩)
        ReservationService asParent = w.service;
        Reservation r2 = asParent.reserve(m.getId(), 1, List.of("A2"), List.<Ticket>of(new AdultTicket()));
        asParent.completePayment(m.getId(), r2.getReservationId(), true);
        check("부모 타입 completePayment → 결제 기록 남음", w.service.getPayment(r2.getReservationId()) != null);
        Reservation r3 = asParent.reserve(m.getId(), 1, List.of("A3"), List.<Ticket>of(new AdultTicket()));
        asParent.completePayment(m.getId(), r3.getReservationId(), false);
        check("결제 실패 → 좌석 해제", r3.getStatus() == ReservationStatus.CANCELLED && w.manager.isAvailable(w.screening, "A3"));
        expectThrows("남의 예약 결제 거부", () -> w.service.checkout("someoneElse", r2.getReservationId(), 0));
    }

    private static void persistence() throws IOException {
        Path dir = Files.createTempDirectory("cinema-points-test");
        try {
            MemberManager members = new MemberManager();
            MovieService movies = new MovieService();
            CinemaStorage storage = new CinemaStorage(dir.toString(), members, movies);
            Theater t = new Theater(1, "1관", List.of("A1", "A2"));
            movies.addTheater(t);
            Movie mv = new Movie(1, "저장", 100, "드라마");
            movies.addMovie(mv);
            movies.addScreening(new Screening(1, mv, t, LocalDateTime.now().plusDays(1)));
            Member m = members.register("saveuser", "저장왕", "010-1212-3434", "pw1234", LocalDate.of(2009, 3, 3));
            m.recordPayment(150_000); // 실버, 1,500P
            MembershipReservationService svc = storage.membershipService();
            Reservation r = svc.reserve(m.getId(), 1, List.of("A1"), List.<Ticket>of(new YouthTicket()),
                    List.of(new PriceService(new GradeDiscountPolicy(m.getGrade()))));
            PaymentRecord pay = svc.checkout(m.getId(), r.getReservationId(), 1_000);
            int points = m.getPoints();
            storage.save();
            check("저장 파일에 생년월일", Files.readString(dir.resolve("members.csv")).contains("2009-03-03"));

            MemberManager members2 = new MemberManager();
            MovieService movies2 = new MovieService();
            CinemaStorage storage2 = new CinemaStorage(dir.toString(), members2, movies2);
            storage2.load();
            Member m2 = members2.login("SAVEUSER", "pw1234"); // 대소문자 무시
            check("생년월일 복원 → 청소년", m2.getBirthDate().equals(LocalDate.of(2009, 3, 3)) && m2.isYouth(LocalDate.of(2026, 12, 3)));
            check("포인트 복원", m2.getPoints() == points);
            PaymentRecord pay2 = storage2.membershipService().getPayment(r.getReservationId());
            check("결제 기록 복원 (사용·적립·낸 돈)", pay2 != null && pay2.getUsedPoints() == 1_000
                    && pay2.getEarnedPoints() == pay.getEarnedPoints() && pay2.getPaidAmount() == pay.getPaidAmount());
            storage2.membershipService().cancel(m2.getId(), r.getReservationId());
            check("다시 켠 뒤 취소 → 사용 포인트 반환·적립 회수", m2.getPoints() == points + 1_000 - pay.getEarnedPoints());
            check("다시 켠 뒤 취소 → 누적 결제 복귀", m2.getTotalPaidAmount() == 150_000);
        } finally {
            try (Stream<Path> paths = Files.walk(dir)) {
                for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
            }
        }
    }

    /** 테스트에서 시간을 앞으로 돌릴 수 있는 시계 */
    static class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant start) { now = start; }
        void add(Duration d) { now = now.plus(d); }
        @Override public Instant instant() { return now; }
        @Override public ZoneId getZone() { return ZoneId.of("Asia/Seoul"); }
        @Override public Clock withZone(ZoneId zone) { return this; }
    }

    private static void check(String name, boolean ok) {
        if (!ok) throw new AssertionError("실패: " + name);
        passed++;
    }

    private static void expectThrows(String name, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            passed++;
            return;
        }
        throw new AssertionError("예외가 나야 함: " + name);
    }
}
