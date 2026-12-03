package com.cinema.app;

import com.cinema.member.Member;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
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
        System.setProperty("cinema.data", dir.toString()); // 실제 data 폴더는 건드리지 않고 임시 폴더 사용
        CinemaApplication fresh = new CinemaApplication();
        check("빈 저장 폴더 → 샘플 데이터", fresh.movies.getMovies().size() == 3 && fresh.nextMovie == 4);

        Member hong = fresh.members.register("홍길동", "010-1111-1111", "pw1234");
        fresh.members.register("김철수", "010-2222-2222", "pw1234");
        AccountPage page = new AccountPage(fresh);

        check("이름 변경", page.apply(hong, Map.of("op", "name", "name", "홍길순")).contains("이름")
                && hong.getName().equals("홍길순"));
        page.apply(hong, Map.of("op", "phone", "phone", "010-3333-3333"));
        check("전화번호 변경", hong.getPhone().equals("010-3333-3333"));
        expectThrows("다른 회원 번호로 변경 거부", () -> page.apply(hong, Map.of("op", "phone", "phone", "010-2222-2222")));
        expectThrows("확인 불일치 거부", () -> page.apply(hong, Map.of("op", "password", "current", "pw1234", "next", "abcd", "confirm", "abce")));
        expectThrows("현재 비밀번호 틀림 거부", () -> page.apply(hong, Map.of("op", "password", "current", "xxxx", "next", "abcd", "confirm", "abcd")));
        page.apply(hong, Map.of("op", "password", "current", "pw1234", "next", "abcd", "confirm", "abcd"));
        check("비밀번호 변경", fresh.members.login(hong.getId(), "abcd") == hong);
        expectThrows("알 수 없는 요청 거부", () -> page.apply(hong, Map.of("op", "delete")));

        // 저장 후 다시 켜면 변경 내용 유지
        fresh.storage.save();
        CinemaApplication again = new CinemaApplication();
        check("다시 켜면 저장된 영화 불러옴 (샘플 중복 없음)", again.movies.getMovies().size() == 3);
        Member hong2 = again.members.login(hong.getId(), "abcd");
        check("다시 켜도 이름·전화번호 유지", hong2.getName().equals("홍길순") && hong2.getPhone().equals("010-3333-3333"));
        check("다음 영화 번호 이어짐", again.nextMovie == 4 && again.nextScreen == 4);
        System.clearProperty("cinema.data");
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
