package com.cinema.app;

import com.cinema.member.Member;
import com.cinema.pricing.AdultTicket;
import com.cinema.pricing.Ticket;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * "내 정보" 화면 처리 테스트 (D). 화면이 Member·MemberManager 규칙을 그대로 따르는지 확인.
 * 실행: 전체 소스를 컴파일한 뒤 java com.cinema.app.AccountPageTest
 */
public class AccountPageTest {
    private static int passed = 0;

    public static void main(String[] args) throws IOException {
        Path dir = Files.createTempDirectory("cinema-account-test");
        try {
            run(dir);
        } finally {
            try (Stream<Path> paths = Files.walk(dir)) {
                for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
            }
        }
        System.out.println("통과 " + passed + "건, 실패 없음");
    }

    private static void run(Path dir) {
        // 실제 data 폴더는 건드리지 않고 임시 폴더 사용
        CinemaServer fresh = new CinemaServer(dir.toString());
        check("빈 저장 폴더 → 샘플 데이터", fresh.app.movies.getMovies().size() == 3 && fresh.app.nextMovie == 4);

        Member hong = fresh.app.members.register("hongfan1", "홍길동", "010-1111-1111", "pw1234", LocalDate.of(2000, 1, 1));
        fresh.app.members.register("김철수", "010-2222-2222", "pw1234");
        AccountPage page = new AccountPage(fresh.app);

        check("이름 변경", page.apply(hong, Map.of("op", "name", "name", "홍길순")).contains("이름")
                && hong.getName().equals("홍길순"));
        page.apply(hong, Map.of("op", "phone", "phone", "010-3333-3333"));
        check("전화번호 변경", hong.getPhone().equals("010-3333-3333"));
        expectThrows("다른 회원 번호로 변경 거부", () -> page.apply(hong, Map.of("op", "phone", "phone", "010-2222-2222")));
        expectThrows("확인 불일치 거부", () -> page.apply(hong, Map.of("op", "password", "current", "pw1234", "next", "abcd", "confirm", "abce")));
        expectThrows("현재 비밀번호 틀림 거부", () -> page.apply(hong, Map.of("op", "password", "current", "xxxx", "next", "abcd", "confirm", "abcd")));
        page.apply(hong, Map.of("op", "password", "current", "pw1234", "next", "abcd", "confirm", "abcd"));
        check("비밀번호 변경", fresh.app.members.login(hong.getId(), "abcd") == hong);
        expectThrows("알 수 없는 요청 거부", () -> page.apply(hong, Map.of("op", "delete")));
        expectThrows("이미 있는 생년월일 다시 등록 거부", () -> page.apply(hong, Map.of("op", "birth", "birth", "2010-01-01")));
        Member kim = fresh.app.members.login("010-2222-2222", "pw1234");
        page.apply(kim, Map.of("op", "birth", "birth", "2012-06-01"));
        check("예전 회원 생년월일 등록", kim.getBirthDate().equals(LocalDate.of(2012, 6, 1)));
        expectThrows("날짜 형식 오류 거부", () -> page.apply(kim, Map.of("op", "birth", "birth", "2012/06/01")));

        // 관리자 화면: 예약 이력이 있는 상영은 바꾸거나 지울 수 없음 (CinemaStorage의 예약 기준)
        SiteHandler site = new SiteHandler(fresh.app, fresh.storage);
        check("예약 없는 상영 삭제는 통과", site.blockedAdminReason("unschedule", 1) == null);
        fresh.storage.membershipService().reserve(hong.getId(), 1, List.of("A1"), List.<Ticket>of(new AdultTicket()));
        check("예약 있는 상영 삭제 막음", site.blockedAdminReason("unschedule", 1) != null);
        check("예약 있는 상영 시간 변경 막음", site.blockedAdminReason("reschedule", 1) != null);
        int movieOfScreening1 = fresh.app.movies.findScreening(1).getMovie().getMovieId();
        check("예약 있는 영화 수정 막음", site.blockedAdminReason("edit", movieOfScreening1) != null);
        check("다른 상영은 그대로 허용", site.blockedAdminReason("unschedule", 2) == null);

        // 저장 후 다시 켜면 변경 내용 유지
        fresh.storage.save();
        CinemaServer again = new CinemaServer(dir.toString());
        check("다시 켜면 저장된 영화 불러옴 (샘플 중복 없음)", again.app.movies.getMovies().size() == 3
                && again.app.movies.getTheaters().size() == 3 && again.app.movies.getAllScreenings().size() == 3);
        Member hong2 = again.app.members.login("HONGFAN1", "abcd");
        check("다시 켜도 이름·전화번호 유지", hong2.getName().equals("홍길순") && hong2.getPhone().equals("010-3333-3333"));
        check("다음 영화 번호 이어짐", again.app.nextMovie == 4 && again.app.nextScreen == 4);
        check("다시 켜도 예약 유지 → 관리자 삭제 계속 막음", new SiteHandler(again.app, again.storage).blockedAdminReason("unschedule", 1) != null);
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
