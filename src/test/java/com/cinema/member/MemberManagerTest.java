package com.cinema.member;

import java.util.List;

/**
 * 회원 가입·로그인·조회·수정 테스트 (D). JUnit 없이 main으로 실행.
 * 실행: 전체 소스를 컴파일한 뒤 java com.cinema.member.MemberManagerTest
 */
public class MemberManagerTest {
    private static int passed = 0;

    public static void main(String[] args) {
        MemberManager mm = new MemberManager();
        Member a = mm.register("홍길동", "010-1111-1111", "pw1234");
        Member b = mm.register("김철수", "010-2222-2222", "pw1234");
        check("ID 자동 발급 U001", a.getId().equals("U001"));
        check("ID 자동 발급 U002", b.getId().equals("U002"));
        expectThrows("같은 전화번호 중복 가입 거부", () -> mm.register("다른사람", "010-1111-1111", "pw1234"));
        expectThrows("형식 오류 가입 거부", () -> mm.register("이영희", "010-3333", "pw1234"));
        Member c = mm.register("이영희", "010-3333-3333", "pw1234");
        check("실패한 가입은 번호를 쓰지 않음", c.getId().equals("U003"));

        check("ID로 조회", mm.findById("U002") == b);
        expectThrows("없는 ID 조회 시 MemberNotFoundException", () -> mm.findById("U999"));
        try {
            mm.findById("U999");
        } catch (MemberNotFoundException e) {
            check("예외 메시지에 ID 포함", e.getMessage().contains("U999"));
        }

        check("로그인 성공", mm.login("U001", "pw1234") == a);
        String wrongPw = messageOf(() -> mm.login("U001", "nope"));
        String wrongId = messageOf(() -> mm.login("U404", "pw1234"));
        check("로그인 실패 메시지는 ID/비번 구분 안 함", wrongPw.equals(wrongId));

        List<Member> all = mm.findAll();
        check("전체 목록 가입 순서", all.size() == 3 && all.get(0) == a && all.get(2) == c);
        all.clear();
        check("목록 복사본이라 원본 안전", mm.findAll().size() == 3);

        mm.updatePhone("U001", "010-9999-9999");
        check("전화번호 변경", a.getPhone().equals("010-9999-9999"));
        expectThrows("다른 회원 번호로 변경 거부", () -> mm.updatePhone("U001", "010-2222-2222"));
        mm.updatePhone("U001", "010-9999-9999");
        check("자기 번호로 다시 변경은 허용", a.getPhone().equals("010-9999-9999"));
        mm.register("새회원", "010-1111-1111", "pw1234");
        check("바꾸기 전 번호는 다시 가입 가능", mm.findAll().size() == 4);

        // DataManager 전용 복원
        MemberManager restored = new MemberManager();
        restored.restore(Member.restore("U007", "복원", "010-7777-7777", a.getPasswordHash(), 0, 0));
        check("복원 후 다음 번호는 최대+1", restored.register("다음", "010-8888-8888", "pw1234").getId().equals("U008"));
        expectThrows("같은 ID 복원 거부", () -> restored.restore(Member.restore("U007", "또", "010-6666-6666", a.getPasswordHash(), 0, 0)));
        expectThrows("같은 전화번호 복원 거부", () -> restored.restore(Member.restore("U009", "또", "010-7777-7777", a.getPasswordHash(), 0, 0)));
        restored.clear();
        check("clear 후 비고 번호 처음부터", restored.findAll().isEmpty()
                && restored.register("첫", "010-1212-1212", "pw1234").getId().equals("U001"));

        System.out.println("통과 " + passed + "건, 실패 없음");
    }

    private static String messageOf(Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            passed++;
            return e.getMessage();
        }
        throw new AssertionError("예외가 나야 함");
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
