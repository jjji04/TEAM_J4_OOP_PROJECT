package com.cinema.member;

/**
 * 회원·등급·포인트 규칙 테스트 (D). JUnit 없이 main으로 실행.
 * 실행: 전체 소스를 컴파일한 뒤 java com.cinema.member.MemberTest
 */
public class MemberTest {
    private static int passed = 0;

    public static void main(String[] args) {
        creation();
        password();
        gradeAndPoints();
        usePoints();
        refund();
        nextGrade();
        restore();
        System.out.println("통과 " + passed + "건, 실패 없음");
    }

    private static void creation() {
        Member m = new Member("U001", "  홍길동 ", "010-1234-5678", "pw1234");
        check("이름 앞뒤 공백 제거", m.getName().equals("홍길동"));
        check("가입 시 BASIC", m.getGrade() == MembershipGrade.BASIC);
        check("가입 시 포인트 0", m.getPoints() == 0 && m.getTotalPaidAmount() == 0);
        expectThrows("빈 이름 거부", () -> new Member("U001", " ", "010-1234-5678", "pw1234"));
        expectThrows("null ID 거부", () -> new Member(null, "홍", "010-1234-5678", "pw1234"));
        expectThrows("전화번호 형식 거부 (하이픈 없음)", () -> new Member("U001", "홍", "01012345678", "pw1234"));
        expectThrows("전화번호 형식 거부 (011)", () -> new Member("U001", "홍", "011-1234-5678", "pw1234"));
        expectThrows("짧은 비밀번호 거부", () -> new Member("U001", "홍", "010-1234-5678", "abc"));
        check("toString에 비밀번호 없음", !m.toString().contains("pw1234"));
        m.changeName("김철수");
        check("이름 변경", m.getName().equals("김철수"));
        m.changePhone("010-9999-0000");
        check("전화번호 변경", m.matchesPhone("010-9999-0000"));
        expectThrows("잘못된 전화번호로 변경 거부", () -> m.changePhone("123"));
    }

    private static void password() {
        Member m = new Member("U001", "홍", "010-1234-5678", "pw1234");
        check("비밀번호 일치", m.matchesPassword("pw1234"));
        check("비밀번호 불일치", !m.matchesPassword("pw12345"));
        check("null 비밀번호 불일치", !m.matchesPassword(null));
        check("해시는 64자리 16진수", m.getPasswordHash().matches("[0-9a-f]{64}"));
        check("해시에 원문 없음", !m.getPasswordHash().contains("pw1234"));
        expectThrows("현재 비밀번호 틀리면 변경 거부", () -> m.changePassword("wrong", "newpw"));
        expectThrows("새 비밀번호 짧으면 거부", () -> m.changePassword("pw1234", "ab"));
        check("거부된 뒤 기존 비밀번호 유지", m.matchesPassword("pw1234"));
        m.changePassword("pw1234", "newpw");
        check("변경 후 새 비밀번호로 일치", m.matchesPassword("newpw") && !m.matchesPassword("pw1234"));
    }

    private static void gradeAndPoints() {
        Member m = new Member("U001", "홍", "010-1234-5678", "pw1234");
        check("BASIC 1% 적립", m.recordPayment(15_000) == 150);
        check("누적 결제 반영", m.getTotalPaidAmount() == 15_000);
        expectThrows("0원 결제 거부", () -> m.recordPayment(0));
        expectThrows("음수 결제 거부", () -> m.recordPayment(-1));
        m.recordPayment(85_000); // 누적 100,000 → SILVER (이 결제는 BASIC 적립률)
        check("10만 원에서 SILVER", m.getGrade() == MembershipGrade.SILVER);
        check("승급 전 등급 적립률로 계산", m.getPoints() == 150 + 850);
        check("SILVER 3% 적립", m.recordPayment(10_000) == 300);
        m.recordPayment(190_000);
        check("30만 원에서 GOLD", m.getGrade() == MembershipGrade.GOLD);
        check("GOLD 5% 적립", m.recordPayment(10_000) == 500);
        check("등급 판정 경계 (99,999 → BASIC)", MembershipGrade.of(99_999) == MembershipGrade.BASIC);
        check("등급 판정 경계 (299,999 → SILVER)", MembershipGrade.of(299_999) == MembershipGrade.SILVER);
        check("음수 금액은 BASIC", MembershipGrade.of(-5) == MembershipGrade.BASIC);
        check("등급 이름", MembershipGrade.GOLD.getLabel().equals("골드") && MembershipGrade.SILVER.getPointPercent() == 3);
    }

    private static void usePoints() {
        Member m = new Member("U001", "홍", "010-1234-5678", "pw1234");
        m.recordPayment(90_000); // 900P
        check("1,000P 미만이면 사용 불가", !m.canUsePoints() && m.getUsablePoints() == 0);
        expectThrows("1,000P 미만 사용 거부", () -> m.usePoints(100));
        m.recordPayment(15_000); // 900 + 150(BASIC→SILVER 승급 전 결제) = 1,050P
        check("1,000P 이상이면 사용 가능", m.canUsePoints());
        check("최대 사용 가능은 100P 단위 내림", m.getUsablePoints() == 1_000);
        expectThrows("100P 단위 아니면 거부", () -> m.usePoints(150));
        expectThrows("보유량 초과 거부", () -> m.usePoints(1_100));
        expectThrows("0P 사용 거부", () -> m.usePoints(0));
        long paidBefore = m.getTotalPaidAmount();
        MembershipGrade gradeBefore = m.getGrade();
        m.usePoints(1_000);
        check("사용 후 차감", m.getPoints() == 50);
        check("포인트 써도 누적 결제·등급 유지", m.getTotalPaidAmount() == paidBefore && m.getGrade() == gradeBefore);
    }

    private static void refund() {
        Member m = new Member("U001", "홍", "010-1234-5678", "pw1234");
        int earned = m.recordPayment(100_000); // SILVER 승급
        check("승급", m.getGrade() == MembershipGrade.SILVER);
        m.recordRefund(100_000, earned);
        check("환불하면 포인트 회수", m.getPoints() == 0);
        check("환불하면 누적 결제 감소 → 등급 하락", m.getTotalPaidAmount() == 0 && m.getGrade() == MembershipGrade.BASIC);
        expectThrows("누적보다 큰 환불 거부", () -> m.recordRefund(1, 0));
        Member n = new Member("U002", "김", "010-1111-2222", "pw1234");
        n.recordPayment(120_000); // 1,200P
        n.usePoints(1_000);       // 200P 남음
        expectThrows("적립 포인트를 이미 썼으면 환불 거부", () -> n.recordRefund(120_000, 1_200));
        check("거부되면 값 그대로", n.getPoints() == 200 && n.getTotalPaidAmount() == 120_000);
    }

    private static void nextGrade() {
        Member m = new Member("U001", "홍", "010-1234-5678", "pw1234");
        check("BASIC 다음은 SILVER", m.getNextGrade() == MembershipGrade.SILVER);
        check("SILVER까지 10만 원", m.getAmountToNextGrade() == 100_000);
        m.recordPayment(30_000);
        check("SILVER까지 7만 원", m.getAmountToNextGrade() == 70_000);
        m.recordPayment(270_000);
        check("GOLD는 최고 등급", m.getGrade() == MembershipGrade.GOLD && m.getNextGrade() == null);
        check("최고 등급이면 남은 금액 0", m.getAmountToNextGrade() == 0);
        check("enum next()", MembershipGrade.BASIC.next() == MembershipGrade.SILVER && MembershipGrade.GOLD.next() == null);
    }

    private static void restore() {
        Member m = new Member("U001", "홍", "010-1234-5678", "pw1234");
        Member r = Member.restore("U001", "홍", "010-1234-5678", m.getPasswordHash(), 777, 310_000);
        check("복원 회원 비밀번호 유지", r.matchesPassword("pw1234"));
        check("복원 시 등급 다시 계산", r.getGrade() == MembershipGrade.GOLD && r.getPoints() == 777);
        expectThrows("잘못된 해시 복원 거부", () -> Member.restore("U001", "홍", "010-1234-5678", "pw1234", 0, 0));
        expectThrows("음수 포인트 복원 거부", () -> Member.restore("U001", "홍", "010-1234-5678", m.getPasswordHash(), -1, 0));
        r.restoreState(10, 50_000);
        check("저장값으로 되돌리기", r.getPoints() == 10 && r.getGrade() == MembershipGrade.BASIC);
        expectThrows("음수로 되돌리기 거부", () -> r.restoreState(-1, 0));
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
