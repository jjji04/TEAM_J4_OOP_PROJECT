package com.cinema.pricing;

import com.cinema.member.GradeDiscountPolicy;
import com.cinema.member.MembershipGrade;

public class PriceServiceTest {

    private static int passed = 0;

    public static void main(String[] args) {

        Ticket adult = new AdultTicket();
        Ticket youth = new YouthTicket();

        // 1. 티켓 기본 요금 및 유형 확인
        check("성인 기본 요금", adult.getBasePrice() == 15000);
        check("청소년 기본 요금", youth.getBasePrice() == 12000);
        check("성인 티켓 유형", adult.getType().equals("성인"));
        check("청소년 티켓 유형", youth.getType().equals("청소년"));

        // 2. 할인 없는 기본 요금 확인
        PriceService normal = new PriceService();

        check("성인 할인 없음", normal.calculatePrice(adult) == 15000);
        check("청소년 할인 없음", normal.calculatePrice(youth) == 12000);

        // 3. 일반 회원 할인 확인
        PriceService basic = new PriceService(
                new GradeDiscountPolicy(MembershipGrade.BASIC));

        check("일반 회원 성인", basic.calculatePrice(adult) == 15000);
        check("일반 회원 청소년", basic.calculatePrice(youth) == 12000);

        // 4. 실버 회원 5% 할인 확인
        PriceService silver = new PriceService(
                new GradeDiscountPolicy(MembershipGrade.SILVER));

        check("실버 회원 성인", silver.calculatePrice(adult) == 14250);
        check("실버 회원 청소년", silver.calculatePrice(youth) == 11400);

        // 5. 골드 회원 10% 할인 확인
        PriceService gold = new PriceService(
                new GradeDiscountPolicy(MembershipGrade.GOLD));

        check("골드 회원 성인", gold.calculatePrice(adult) == 13500);
        check("골드 회원 청소년", gold.calculatePrice(youth) == 10800);

        // 6. 잘못된 입력 및 할인 정책 검증
        expect("null 티켓 거부", NullPointerException.class,
                () -> normal.calculatePrice(null));

        expect("null 할인 정책 거부", NullPointerException.class,
                () -> new PriceService(null));

        expect("음수 할인 금액 거부", IllegalArgumentException.class,
                () -> new PriceService(price -> -100).calculatePrice(adult));

        expect("기본 요금 초과 할인 거부", IllegalArgumentException.class,
                () -> new PriceService(price -> price + 1).calculatePrice(adult));

        // 최종 테스트 결과
        System.out.println("------------------------------");
        System.out.println("PriceServiceTest: " + passed + "개 테스트 통과");
    }

    private static void check(String name, boolean condition) {
        if (!condition) {
            throw new AssertionError("[FAIL] " + name);
        }

        passed++;
        System.out.println("[PASS] " + name);
    }

    private static void expect(String name,
                               Class<? extends Throwable> type,
                               Runnable action) {
        try {
            action.run();
        } catch (Throwable e) {
            if (type.isInstance(e)) {
                passed++;
                System.out.println("[PASS] " + name);
                return;
            }

            throw new AssertionError("[FAIL] " + name, e);
        }

        throw new AssertionError("[FAIL] " + name);
    }
}