package com.cinema.member;

import com.cinema.pricing.DiscountPolicy;
import com.cinema.pricing.NoDiscountPolicy;

/**
 * 회원 등급 할인 (D). C 파트의 DiscountPolicy 인터페이스를 구현해서 PriceService에 그대로 넣을 수 있다.
 *
 * [데코레이터] 다른 할인 정책(예: 학생 할인)을 안에 감싸서, 그 할인을 먼저 적용한 금액에 등급 할인을 더한다.
 *   15,000원, 학생 10% + 골드 10%  →  학생 1,500원 → 남은 13,500원의 10% = 1,350원 → 총 할인 2,850원
 * C 파트 코드는 고치지 않고 할인 종류만 늘어난다 (OCP).
 */
public class GradeDiscountPolicy implements DiscountPolicy {
    private final MembershipGrade grade;
    private final DiscountPolicy inner;

    public GradeDiscountPolicy(MembershipGrade grade) {
        this(grade, new NoDiscountPolicy());
    }

    public GradeDiscountPolicy(MembershipGrade grade, DiscountPolicy inner) {
        if (grade == null || inner == null) {
            throw new IllegalArgumentException("등급과 기본 할인 정책이 필요합니다.");
        }
        this.grade = grade;
        this.inner = inner;
    }

    @Override
    public int discount(int basePrice) {
        int first = inner.discount(basePrice);
        return first + gradeDiscount(basePrice);
    }

    /** 이 중 등급 할인만의 금액 (안쪽 할인을 먼저 뺀 금액 기준) */
    public int gradeDiscount(int basePrice) {
        return grade.calculateDiscount(basePrice - inner.discount(basePrice));
    }

    /** 안쪽 할인(학생 할인 등)만의 금액 */
    public int innerDiscount(int basePrice) {
        return inner.discount(basePrice);
    }

    public MembershipGrade getGrade() {
        return grade;
    }
}
