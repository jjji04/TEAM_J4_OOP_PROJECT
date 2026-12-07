package com.cinema.reservation;

import com.cinema.member.Member;
import com.cinema.member.MemberManager;
import com.cinema.member.MemberNotFoundException;
import com.cinema.movie.Movie;
import com.cinema.movie.MovieService;
import com.cinema.movie.Screening;
import com.cinema.movie.Theater;
import com.cinema.pricing.AdultTicket;
import com.cinema.pricing.NoDiscountPolicy;
import com.cinema.pricing.PriceService;
import com.cinema.member.GradeDiscountPolicy;
import com.cinema.member.MembershipGrade;
import com.cinema.pricing.Ticket;
import com.cinema.pricing.YouthTicket;

import java.time.LocalDateTime;
import java.util.List;

/**
 * ReservationService 통합 테스트. 회원(D), 상영(A), 요금(C), 예약(B)이 이어지는지 확인한다.
 * 실행: 전체 소스를 컴파일한 뒤 java com.cinema.reservation.ReservationServiceTest
 */
public class ReservationServiceTest {
    private static int passed = 0;

    private static MemberManager members;
    private static MovieService movies;
    private static ReservationService service;
    private static ReservationManager manager;
    private static PriceService priceService;
    private static Member hong;
    private static Member kim;

    /** 매번 새 환경: 회원 2명, 영화 1편, 상영관 1개, 미래 상영 1회(id 1), 지난 상영 1회(id 2) */
    private static void setUp(PriceService price) {
        members = new MemberManager();
        hong = members.register("홍길동", "010-1111-2222", "pw1234");
        kim = members.register("김철수", "010-3333-4444", "pw1234");
        movies = new MovieService();
        Movie movie = new Movie(1, "테스트 영화", 100, "드라마");
        movies.addMovie(movie);
        Theater theater = new Theater(1, "1관", List.of("A1", "A2", "A3", "B1"));
        movies.addTheater(theater);
        movies.addScreening(new Screening(1, movie, theater, LocalDateTime.now().plusDays(1)));
        movies.addScreening(new Screening(2, movie, theater, LocalDateTime.now().minusDays(1)));
        priceService = price;
        manager = new ReservationManager(new SeatManager());
        service = new ReservationService(members, movies, manager, price);
    }

    private static List<Ticket> adultYouth() {
        return List.of(new AdultTicket(), new YouthTicket());
    }

    public static void main(String[] args) {
        // 1. 총액은 서비스가 PriceService로 계산
        setUp(new PriceService(new NoDiscountPolicy()));
        Reservation r = service.reserve(hong.getId(), 1, List.of("A1", "A2"), adultYouth());
        check("할인 없음: 성인15000 + 청소년12000 = 27000", r.getTotalPrice() == 27000);
        check("예약 직후 결제 대기(PENDING)", r.getStatus() == ReservationStatus.PENDING);
        check("결제 전에는 포인트 적립 없음", hong.getPoints() == 0);
        check("결제 대기 중 좌석 점유", service.getAvailableSeats(1).size() == 2);

        setUp(new PriceService(new GradeDiscountPolicy(MembershipGrade.GOLD)));
        Reservation d = service.reserve(hong.getId(), 1, List.of("A1", "A2"), adultYouth());
        check("골드 등급 할인 10%: 13500 + 10800 = 24300", d.getTotalPrice() == 24300);

        // 2. 결제 성공: 확정 + 포인트 적립
        service.completePayment(hong.getId(), d.getReservationId(), true);
        check("결제 성공 후 RESERVED", d.getStatus() == ReservationStatus.RESERVED);
        check("결제 성공 후 포인트 적립", hong.getPoints() > 0);
        check("결제 금액만큼 누적 결제금액 반영", hong.getTotalPaidAmount() == 24300);
        int points = hong.getPoints();
        expect("같은 예약 결제 두 번 불가", IllegalStateException.class,
                () -> service.completePayment(hong.getId(), d.getReservationId(), true));
        check("결제 두 번 시도해도 포인트 중복 적립 없음", hong.getPoints() == points);

        // 3. 결제 실패: 좌석 해제, 포인트 없음
        Reservation f = service.reserve(hong.getId(), 1, List.of("A3"), List.of(new AdultTicket()));
        check("A3 잡아 둠", service.getAvailableSeats(1).size() == 1);
        service.completePayment(hong.getId(), f.getReservationId(), false);
        check("결제 실패 시 CANCELLED", f.getStatus() == ReservationStatus.CANCELLED);
        check("결제 실패 시 좌석 해제", service.getAvailableSeats(1).size() == 2);
        check("결제 실패 시 포인트 그대로", hong.getPoints() == points);

        // 4. 입력 검증
        expect("없는 회원", MemberNotFoundException.class,
                () -> service.reserve("U999", 1, List.of("B1"), List.of(new AdultTicket())));
        expect("없는 상영", IllegalArgumentException.class,
                () -> service.reserve(hong.getId(), 99, List.of("B1"), List.of(new AdultTicket())));
        expect("이미 시작한 상영 예약", IllegalStateException.class,
                () -> service.reserve(hong.getId(), 2, List.of("B1"), List.of(new AdultTicket())));
        expect("좌석 수와 티켓 수 불일치", IllegalArgumentException.class,
                () -> service.reserve(hong.getId(), 1, List.of("B1"), adultYouth()));
        expect("티켓 없음", IllegalArgumentException.class,
                () -> service.reserve(hong.getId(), 1, List.of("B1"), List.of()));
        expect("확정된 좌석 중복 예약", IllegalStateException.class,
                () -> service.reserve(kim.getId(), 1, List.of("A1"), List.of(new AdultTicket())));

        // 5. 본인 예약만 처리
        Reservation k = service.reserve(kim.getId(), 1, List.of("B1"), List.of(new AdultTicket()));
        expect("남의 예약 결제 불가", IllegalArgumentException.class,
                () -> service.completePayment(hong.getId(), k.getReservationId(), true));
        expect("남의 예약 취소 불가", IllegalArgumentException.class,
                () -> service.cancel(hong.getId(), k.getReservationId()));
        check("거부 후 예약 상태 유지", k.getStatus() == ReservationStatus.PENDING);
        expect("없는 예약 취소", IllegalArgumentException.class, () -> service.cancel(kim.getId(), 999));

        // 6. 상영 삭제 보호
        expect("예약이 있는 상영 삭제 불가", IllegalStateException.class, () -> service.removeScreening(1));
        check("삭제 거부 후 상영 유지", movies.findScreening(1) != null);

        // 7. 취소와 조회
        service.cancel(kim.getId(), k.getReservationId());
        check("본인 취소 성공", k.getStatus() == ReservationStatus.CANCELLED);
        check("내 예약 조회(취소 포함 1건)", service.getMyReservations(kim.getId()).size() == 1);
        check("홍길동 예약 조회(확정 1 + 결제 실패 1 = 2건)", service.getMyReservations(hong.getId()).size() == 2);
        service.cancel(hong.getId(), d.getReservationId());
        check("모든 예약 취소 후 좌석 전부 비어 있음", service.getAvailableSeats(1).size() == 4);
        service.removeScreening(1);
        check("예약이 없으면 상영 삭제 가능", movies.findScreening(1) == null);

        // 8. 좌석별 할인 (티켓마다 다른 PriceService)
        setUp(new PriceService(new NoDiscountPolicy()));
        List<PriceService> perTicket = List.of(new PriceService(new GradeDiscountPolicy(MembershipGrade.GOLD)), new PriceService(new NoDiscountPolicy()));
        Reservation pt = service.reserve(hong.getId(), 1, List.of("A1", "A2"), adultYouth(), perTicket);
        check("좌석별 할인: 성인(골드 등급 13500) + 청소년(할인 없음 12000) = 25500", pt.getTotalPrice() == 25500);
        expect("할인 정보 개수가 티켓 수와 다르면 거부", IllegalArgumentException.class,
                () -> service.reserve(hong.getId(), 1, List.of("A3"), List.of(new AdultTicket()), perTicket));
        expect("할인 정보 없음(null) 거부", IllegalArgumentException.class,
                () -> service.reserve(hong.getId(), 1, List.of("A3"), List.of(new AdultTicket()), null));
        check("거부된 예약은 좌석을 잡지 않음", service.getAvailableSeats(1).size() == 2);

        // 9. 취소 시 포인트 환수
        setUp(new PriceService(new NoDiscountPolicy()));
        Reservation rf = service.reserve(hong.getId(), 1, List.of("A1", "A2"), adultYouth());
        service.completePayment(hong.getId(), rf.getReservationId(), true);
        check("결제 후 포인트 적립", hong.getPoints() > 0 && hong.getTotalPaidAmount() == 27000);
        service.cancel(hong.getId(), rf.getReservationId());
        check("확정 예약 취소 시 포인트 환수", hong.getPoints() == 0);
        check("확정 예약 취소 시 누적 결제금액 환수", hong.getTotalPaidAmount() == 0);
        check("환수 후 예약 CANCELLED, 좌석 해제", rf.getStatus() == ReservationStatus.CANCELLED
                && service.getAvailableSeats(1).size() == 4);
        expect("이미 취소된 예약 재취소 거부", IllegalStateException.class,
                () -> service.cancel(hong.getId(), rf.getReservationId()));
        check("재취소 시도해도 포인트가 이중 환수되지 않음", hong.getPoints() == 0 && hong.getTotalPaidAmount() == 0);

        Reservation pending = service.reserve(hong.getId(), 1, List.of("A1"), List.of(new AdultTicket()));
        service.cancel(hong.getId(), pending.getReservationId());
        check("결제 전(PENDING) 취소는 환수 없이 성공", pending.getStatus() == ReservationStatus.CANCELLED
                && hong.getPoints() == 0 && hong.getTotalPaidAmount() == 0);

        // 10. 포인트를 이미 쓴 예약은 취소(환수) 불가
        setUp(new PriceService(new NoDiscountPolicy()));
        Movie big = new Movie(2, "큰 영화", 100, "드라마");
        movies.addMovie(big);
        List<String> ids = new java.util.ArrayList<>();
        List<Ticket> many = new java.util.ArrayList<>();
        for (int i = 1; i <= 8; i++) {
            ids.add("C" + i);
            many.add(new AdultTicket());
        }
        Theater bigTheater = new Theater(2, "2관", ids);
        movies.addTheater(bigTheater);
        movies.addScreening(new Screening(3, big, bigTheater, LocalDateTime.now().plusDays(2)));
        Reservation spent = service.reserve(hong.getId(), 3, ids, many);
        service.completePayment(hong.getId(), spent.getReservationId(), true);
        check("8석 결제 후 사용 가능 포인트 보유(1000P 이상)", hong.canUsePoints());
        hong.usePoints(100);
        expect("적립 포인트를 이미 쓴 예약은 취소 거부", IllegalStateException.class,
                () -> service.cancel(hong.getId(), spent.getReservationId()));
        check("취소 거부 시 예약과 좌석 유지", spent.getStatus() == ReservationStatus.RESERVED
                && service.getAvailableSeats(3).isEmpty());

        // 11. 적립 포인트는 예약에 같이 기록된다 (프로그램을 껐다 켜도 취소 시 환수할 수 있도록)
        setUp(new PriceService(new NoDiscountPolicy()));
        Reservation ep = service.reserve(hong.getId(), 1, List.of("A1", "A2"), adultYouth());
        check("결제 전에는 적립 포인트 기록 없음", ep.getEarnedPoints() == 0);
        service.completePayment(hong.getId(), ep.getReservationId(), true);
        check("결제 후 예약에 적립 포인트가 기록됨", ep.getEarnedPoints() > 0 && ep.getEarnedPoints() == hong.getPoints());
        ReservationService restarted = new ReservationService(members, movies, manager, priceService);
        restarted.cancel(hong.getId(), ep.getReservationId());
        check("서비스를 새로 만들어도(재시작 흉내) 취소 시 포인트 환수", hong.getPoints() == 0 && hong.getTotalPaidAmount() == 0);
        check("재시작 흉내 후 취소된 예약 상태와 좌석 해제", ep.getStatus() == ReservationStatus.CANCELLED
                && service.getAvailableSeats(1).size() == 4);

        SnapshotRepository snapshots = new SnapshotRepository();
        ReservationService snapService = new ReservationService(members, movies,
                new ReservationManager(new SeatManager(), snapshots), priceService);
        Reservation sp = snapService.reserve(hong.getId(), 1, List.of("A3"), List.of(new AdultTicket()));
        snapService.completePayment(hong.getId(), sp.getReservationId(), true);
        check("적립 포인트가 기록된 뒤 저장소에 다시 저장됨", snapshots.lastSavedEarned.get(sp.getReservationId()) == sp.getEarnedPoints()
                && sp.getEarnedPoints() > 0);

        System.out.println("\n통과 " + passed + "건, 실패 없음");
    }

    private static void check(String name, boolean condition) {
        if (!condition) {
            throw new AssertionError("실패: " + name);
        }
        passed++;
        System.out.println("PASS  " + name);
    }

    private static void expect(String name, Class<? extends Exception> type, Runnable action) {
        try {
            action.run();
        } catch (Exception e) {
            if (type.isInstance(e)) {
                passed++;
                System.out.println("PASS  " + name);
                return;
            }
            throw new AssertionError("실패: " + name + " (다른 예외 " + e.getClass().getSimpleName() + ": " + e.getMessage() + ")");
        }
        throw new AssertionError("실패: " + name + " (예외가 안 났음)");
    }

    /** 저장할 때마다 그 시점의 적립 포인트를 기억하는 저장소. 파일 저장 구현체가 무엇을 저장하게 되는지 확인하는 용도. */
    private static class SnapshotRepository implements ReservationRepository {
        private final InMemoryReservationRepository inner = new InMemoryReservationRepository();
        final java.util.Map<Integer, Integer> lastSavedEarned = new java.util.HashMap<>();

        @Override
        public int nextId() {
            return inner.nextId();
        }

        @Override
        public void save(Reservation reservation) {
            lastSavedEarned.put(reservation.getReservationId(), reservation.getEarnedPoints());
            inner.save(reservation);
        }

        @Override
        public Reservation findById(int reservationId) {
            return inner.findById(reservationId);
        }

        @Override
        public List<Reservation> findAll() {
            return inner.findAll();
        }
    }
}
