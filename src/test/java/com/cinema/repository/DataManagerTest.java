package com.cinema.repository;

import com.cinema.member.Member;
import com.cinema.member.MemberManager;
import com.cinema.member.MembershipGrade;
import com.cinema.movie.Movie;
import com.cinema.movie.MovieService;
import com.cinema.movie.Screening;
import com.cinema.movie.Theater;
import com.cinema.pricing.AdultTicket;
import com.cinema.pricing.Ticket;
import com.cinema.pricing.YouthTicket;
import com.cinema.reservation.Reservation;
import com.cinema.reservation.ReservationManager;
import com.cinema.reservation.ReservationService;
import com.cinema.reservation.ReservationStatus;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * 저장 기능 테스트 (D). 회원·영화·상영·예약을 저장한 뒤, 새 객체들에 다시 불러와서
 * "껐다 켠 것처럼" 똑같이 동작하는지 확인한다.
 * 실행: 전체 소스를 컴파일한 뒤 java com.cinema.repository.DataManagerTest
 */
public class DataManagerTest {
    private static int passed = 0;

    /** 프로그램 한 번 실행에 해당하는 객체 묶음 (웹 앱과 같은 방식으로 조립) */
    static class Program {
        final MemberManager members = new MemberManager();
        final MovieService movies = new MovieService();
        final CinemaStorage storage;
        final ReservationManager manager;
        final ReservationService service;

        Program(Path dir) {
            storage = new CinemaStorage(dir.toString(), members, movies);
            manager = storage.reservationManager();
            service = storage.reservationService();
        }
    }

    public static void main(String[] args) throws IOException {
        Path dir = Files.createTempDirectory("cinema-data-test");
        Path dir2 = Files.createTempDirectory("cinema-data-test2");
        try {
            basicRoundTrip(dir);
            gradeBoundary(dir2);
            replayClock();
            csvUtil();
        } finally {
            deleteAll(dir);
            deleteAll(dir2);
        }
        System.out.println("통과 " + passed + "건, 실패 없음");
    }

    private static void basicRoundTrip(Path dir) throws IOException {
        // ===== 1회차 실행: 데이터 만들고 저장 =====
        Program first = new Program(dir);
        check("처음엔 불러올 데이터 없음", !first.storage.load());

        Member hong = first.members.register("홍,길동", "010-1111-2222", "pw1234"); // 이름에 쉼표
        Member kim = first.members.register("김철수", "010-3333-4444", "pw5678");
        Theater theater = new Theater(1, "1관", List.of("A1", "A2", "A3", "B1"));
        first.movies.addTheater(theater);
        Movie movie = new Movie(7, "제목에 \"따옴표\", 쉼표", 120, "SF");
        first.movies.addMovie(movie);
        LocalDateTime start = LocalDateTime.now().plusDays(1).withNano(0);
        first.movies.addScreening(new Screening(3, movie, theater, start));

        // 결제 완료 예약(성인+청소년), 결제 대기 예약, 결제 후 취소된 예약
        Reservation paid = first.service.reserve(hong.getId(), 3, List.of("A1", "A2"),
                List.<Ticket>of(new AdultTicket(), new YouthTicket()));
        first.service.completePayment(hong.getId(), paid.getReservationId(), true);
        Reservation pending = first.service.reserve(kim.getId(), 3, List.of("B1"), List.<Ticket>of(new AdultTicket()));
        Reservation cancelled = first.service.reserve(kim.getId(), 3, List.of("A3"), List.<Ticket>of(new AdultTicket()));
        first.service.completePayment(kim.getId(), cancelled.getReservationId(), true);
        first.service.cancel(kim.getId(), cancelled.getReservationId());
        int hongPoints = hong.getPoints();
        long hongPaid = hong.getTotalPaidAmount();
        check("결제하면 포인트 적립됨", hongPoints == 270); // 27,000원 × 1%
        check("저장소가 만든 서비스는 적립 기록을 남김",
                ((PointTrackingReservationService) first.service).getEarnedPoints(paid.getReservationId()) == 270);
        check("취소한 예약은 적립 기록 삭제",
                ((PointTrackingReservationService) first.service).getEarnedPoints(cancelled.getReservationId()) == 0);

        check("저장 성공", first.storage.save());
        for (String f : List.of("members.csv", "theaters.csv", "movies.csv", "screenings.csv", "reservations.csv")) {
            check("파일 생성: " + f, Files.exists(dir.resolve(f)));
        }
        check("비밀번호 원문은 파일에 없음", !Files.readString(dir.resolve("members.csv")).contains("pw1234"));

        // ===== 2회차 실행: 새 객체에 불러오기 =====
        Program second = new Program(dir);
        check("저장된 데이터 불러옴", second.storage.load());

        // 회원
        check("회원 수 유지", second.members.findAll().size() == 2);
        Member hong2 = second.members.login(hong.getId(), "pw1234");
        check("쉼표 들어간 이름 유지", hong2.getName().equals("홍,길동"));
        check("포인트 유지 (재생 중 바뀐 값이 아니라 저장값)", hong2.getPoints() == hongPoints);
        check("누적 결제액 유지", hong2.getTotalPaidAmount() == hongPaid);
        check("등급 유지", hong2.getGrade() == hong.getGrade());
        check("kim 포인트 유지(환수 반영)", second.members.findById(kim.getId()).getPoints() == kim.getPoints());
        expectThrows("틀린 비밀번호는 여전히 거부", () -> second.members.login(hong.getId(), "wrong"));
        Member newMember = second.members.register("새회원", "010-5555-6666", "pw0000");
        check("새 회원 ID가 이어짐", newMember.getId().equals("U003"));

        // 영화·상영
        Movie movie2 = second.movies.findMovie(7);
        check("영화 불러옴", movie2 != null);
        check("따옴표·쉼표 들어간 제목 유지", movie2.getTitle().equals("제목에 \"따옴표\", 쉼표"));
        check("러닝타임 유지", movie2.getRunningTime() == 120);
        Screening screening2 = second.movies.findScreening(3);
        check("상영 불러옴", screening2 != null && screening2.getMovie() == movie2);
        check("상영 시각 유지", screening2.getStartTime().equals(start));
        check("상영관 좌석 유지", screening2.getTheater().getSeatIds().equals(List.of("A1", "A2", "A3", "B1")));

        // 예약
        check("예약 수 유지", second.manager.getAllReservations().size() == 3);
        Reservation paid2 = second.manager.findById(paid.getReservationId());
        check("결제 완료 예약 상태 유지", paid2.getStatus() == ReservationStatus.RESERVED);
        check("예약 회원 연결", paid2.getMember() == hong2);
        check("예약 상영 연결", paid2.getScreening() == screening2);
        check("총액 유지", paid2.getTotalPrice() == paid.getTotalPrice());
        check("예약 시각 유지", paid2.getReservedAt().equals(paid.getReservedAt()));
        check("티켓 종류 유지", paid2.getTickets().get(0).getType().equals("성인")
                && paid2.getTickets().get(1).getType().equals("청소년"));
        check("결제 대기 상태 유지", second.manager.findById(pending.getReservationId()).getStatus() == ReservationStatus.PENDING);
        check("결제 대기 예약 시각 유지", second.manager.findById(pending.getReservationId()).getReservedAt().equals(pending.getReservedAt()));
        check("취소 상태 유지", second.manager.findById(cancelled.getReservationId()).getStatus() == ReservationStatus.CANCELLED);
        check("예약된 좌석 그대로 막힘", !second.manager.isAvailable(screening2, "A1")
                && !second.manager.isAvailable(screening2, "B1"));
        check("취소된 좌석은 비어 있음", second.manager.isAvailable(screening2, "A3"));
        expectThrows("불러온 뒤에도 중복 예약 거부",
                () -> second.service.reserve(newMember.getId(), 3, List.of("A1"), List.<Ticket>of(new AdultTicket())));
        Reservation next = second.service.reserve(newMember.getId(), 3, List.of("A3"), List.<Ticket>of(new AdultTicket()));
        check("새 예약 번호가 이어짐", next.getReservationId() == 4);
        check("새 예약은 실제 현재 시각 (시계 복귀)", next.getReservedAt().isAfter(LocalDateTime.now().minusMinutes(1)));

        // 다시 켠 뒤 취소해도 적립 포인트 환수
        second.service.cancel(hong.getId(), paid.getReservationId());
        check("불러온 예약 취소 시 포인트 환수", hong2.getPoints() == 0);
        check("불러온 예약 취소 시 누적 결제액 환원", hong2.getTotalPaidAmount() == 0);
        check("취소 후 좌석 해제", second.manager.isAvailable(screening2, "A1"));

        // ===== 3회차: 2회차 변경까지 저장 → 다시 불러와도 유지 =====
        check("2회차 저장", second.storage.save());
        Program third = new Program(dir);
        third.storage.load();
        check("3회차 예약 4건", third.manager.getAllReservations().size() == 4);
        check("3회차 취소 반영", third.manager.findById(1).getStatus() == ReservationStatus.CANCELLED);
        check("3회차 회원 3명", third.members.findAll().size() == 3);

        // ===== 깨진 줄은 건너뛰고 나머지는 불러옴 =====
        Files.writeString(dir.resolve("reservations.csv"), "99,U999,3,RESERVED,2026-01-01T00:00,1000,10,A2,성인\n깨진줄\n",
                StandardCharsets.UTF_8, StandardOpenOption.APPEND);
        Files.writeString(dir.resolve("members.csv"), "U050,이상한,전화번호,abc,1,1\n",
                StandardCharsets.UTF_8, StandardOpenOption.APPEND);
        Program fourth = new Program(dir);
        fourth.storage.load();
        check("깨진 예약 줄 있어도 정상 예약은 불러옴", fourth.manager.getAllReservations().size() == 4);
        check("깨진 회원 줄 있어도 정상 회원은 불러옴", fourth.members.findAll().size() == 3);

        // ===== 결제 대기는 원래 예약 시각 기준으로 만료 =====
        List<String> lines = new ArrayList<>(Files.readAllLines(dir.resolve("reservations.csv")));
        lines.add("5,U002,3,PENDING," + LocalDateTime.now().minusMinutes(30).withNano(0) + ",15000,0,A2,성인");
        Files.write(dir.resolve("reservations.csv"), lines);
        Program fifth = new Program(dir);
        fifth.storage.load();
        Screening s5 = fifth.movies.findScreening(3);
        check("30분 전 결제 대기는 좌석 해제", fifth.manager.isAvailable(s5, "A2"));
        check("30분 전 결제 대기는 만료 처리", fifth.manager.findById(5).getStatus() == ReservationStatus.CANCELLED);
    }

    /** 등급이 바뀌는 경계에서도 적립 기록이 정확히 복원되는지 (실버 승급 직전 결제 → 일반 1%로 적립) */
    private static void gradeBoundary(Path dir) throws IOException {
        Program first = new Program(dir);
        Member vip = first.members.register("단골", "010-7777-8888", "pw1234");
        Theater theater = new Theater(1, "1관", List.of("A1", "A2", "A3", "A4", "A5", "A6", "A7", "A8"));
        first.movies.addTheater(theater);
        Movie movie = new Movie(1, "영화", 100, "SF");
        first.movies.addMovie(movie);
        first.movies.addScreening(new Screening(1, movie, theater, LocalDateTime.now().plusDays(2)));

        List<Integer> ids = new ArrayList<>();
        for (int i = 1; i <= 8; i++) { // 15,000원 × 8번 = 120,000원 → 7번째 결제부터 실버
            Reservation r = first.service.reserve(vip.getId(), 1, List.of("A" + i), List.<Ticket>of(new AdultTicket()));
            first.service.completePayment(vip.getId(), r.getReservationId(), true);
            ids.add(r.getReservationId());
        }
        check("실버 승급", vip.getGrade() == MembershipGrade.SILVER);
        int pointsBefore = vip.getPoints();
        first.storage.save();

        Program second = new Program(dir);
        second.storage.load();
        Member vip2 = second.members.findById(vip.getId());
        check("불러온 뒤 실버 유지", vip2.getGrade() == MembershipGrade.SILVER);
        check("불러온 뒤 포인트 유지", vip2.getPoints() == pointsBefore);
        PointTrackingReservationService s2 = (PointTrackingReservationService) second.service;
        check("일반 등급 때 결제는 150P로 복원", s2.getEarnedPoints(ids.get(0)) == 150);
        check("실버 등급 때 결제는 450P로 복원", s2.getEarnedPoints(ids.get(7)) == 450);
        second.service.cancel(vip.getId(), ids.get(7));
        check("실버 때 결제 취소 → 450P 환수", vip2.getPoints() == pointsBefore - 450);
        check("취소 후 누적 결제액 감소", vip2.getTotalPaidAmount() == 105_000);
    }

    private static void replayClock() {
        ReplayClock clock = new ReplayClock();
        LocalDateTime past = LocalDateTime.of(2026, 1, 2, 3, 4, 5);
        clock.freezeAt(past);
        check("멈춘 시계는 그 시각", LocalDateTime.now(clock).equals(past) && clock.isFrozen());
        clock.resume();
        check("복귀 후 실제 시간", !clock.isFrozen() && LocalDateTime.now(clock).isAfter(past));
        expectThrows("null 시각 거부", () -> clock.freezeAt(null));
    }

    private static void csvUtil() {
        check("CSV 왕복", CsvUtil.parseLine(CsvUtil.toLine("a,b", "c\"d", "", "e")).equals(List.of("a,b", "c\"d", "", "e")));
        check("목록 왕복", CsvUtil.splitList(CsvUtil.joinList(List.of("A1", "B2"))).equals(List.of("A1", "B2")));
        check("빈 목록", CsvUtil.splitList("").isEmpty());
        expectThrows("닫히지 않은 따옴표 거부", () -> CsvUtil.parseLine("\"abc"));
        expectThrows("알 수 없는 티켓 종류 거부", () -> ReservationCsvStore.ticketOf("VIP"));
        check("티켓 종류 복원", ReservationCsvStore.ticketOf("청소년") instanceof YouthTicket);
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

    private static void deleteAll(Path dir) throws IOException {
        try (Stream<Path> paths = Files.walk(dir)) {
            for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
        }
    }
}
