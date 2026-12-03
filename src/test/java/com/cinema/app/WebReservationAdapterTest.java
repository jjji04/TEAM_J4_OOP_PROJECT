package com.cinema.app;

import com.cinema.member.Member;
import com.cinema.member.MemberManager;
import com.cinema.movie.Movie;
import com.cinema.movie.MovieService;
import com.cinema.movie.Screening;
import com.cinema.movie.Theater;
import com.cinema.reservation.Reservation;
import com.cinema.reservation.ReservationStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/**
 * 웹 어댑터 테스트. 웹 화면이 쓰는 예약 흐름(좌석 선택 -> 가상 결제 -> 확정 -> 취소)이
 * B 파트의 ReservationService/ReservationManager를 거쳐 동작하는지 확인한다.
 * 실행: 전체 소스를 컴파일한 뒤 java com.cinema.app.WebReservationAdapterTest
 */
public class WebReservationAdapterTest {
    private static int passed = 0;

    public static void main(String[] args) {
        MemberManager members = new MemberManager();
        Member hong = members.register("홍길동", "010-1111-2222", "pw1234");
        Member kim = members.register("김철수", "010-3333-4444", "pw1234");
        MovieService movies = new MovieService();
        Movie movie = new Movie(1, "테스트 영화", 100, "드라마");
        movies.addMovie(movie);
        Theater theater = new Theater(1, "1관", List.of("A1", "A2", "A3", "B1"));
        movies.addTheater(theater);
        Screening screening = new Screening(1, movie, theater, LocalDateTime.now().plusDays(1));
        movies.addScreening(screening);
        WebReservationAdapter web = new WebReservationAdapter(members, movies);

        check("처음엔 점유 좌석 없음", web.occupied(1).isEmpty());
        check("예약 내역 없는 상영", !web.hasHistory(1));

        Reservation r = web.book(hong, screening, List.of("A1", "A2"), List.of("adult", "youth"), List.of("yes", "no"));
        check("성인(학생할인 13500) + 청소년 12000 = 25500", r.getTotalPrice() == 25500);
        check("웹 예약은 결제까지 끝나 RESERVED", r.getStatus() == ReservationStatus.RESERVED);
        check("결제 성공으로 포인트 적립", hong.getPoints() > 0);
        check("점유 좌석 조회", web.occupied(1).equals(Set.of("A1", "A2")));
        check("내 예약 조회", web.history(hong).size() == 1 && web.history(kim).isEmpty());
        check("예약 내역 있는 상영", web.hasHistory(1));

        expect("점유된 좌석 중복 예약 거부", IllegalStateException.class,
                () -> web.book(kim, screening, List.of("A2"), List.of("adult"), List.of("no")));
        check("거부된 예약으로 점유 좌석이 늘지 않음", web.occupied(1).size() == 2);
        expect("남의 예약 취소 거부", IllegalArgumentException.class, () -> web.cancel(kim, r.getReservationId()));
        expect("잘못된 티켓 종류 거부", IllegalArgumentException.class,
                () -> web.book(kim, screening, List.of("A3"), List.of("senior"), List.of("no")));
        expect("잘못된 할인 값 거부", IllegalArgumentException.class,
                () -> web.book(kim, screening, List.of("A3"), List.of("adult"), List.of("maybe")));
        expect("좌석/티켓/할인 개수 불일치 거부", IllegalArgumentException.class,
                () -> web.book(kim, screening, List.of("A3", "B1"), List.of("adult"), List.of("no")));
        check("검증 실패한 요청은 좌석을 잡지 않음", web.occupied(1).size() == 2);

        web.cancel(hong, r.getReservationId());
        check("취소 후 좌석 해제", web.occupied(1).isEmpty());
        check("취소 후 포인트 환수", hong.getPoints() == 0 && hong.getTotalPaidAmount() == 0);
        check("취소된 예약도 내역에는 남음", web.history(hong).size() == 1
                && web.history(hong).get(0).getStatus() == ReservationStatus.CANCELLED);
        Reservation again = web.book(kim, screening, List.of("A2"), List.of("adult"), List.of("no"));
        check("취소된 좌석 재예약 성공", again.getTotalPrice() == 15000 && web.occupied(1).equals(Set.of("A2")));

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
}
