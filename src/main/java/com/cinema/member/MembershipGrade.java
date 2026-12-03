package com.cinema.member;

/**
 * 회원 등급. 등급마다 "승급 기준 누적 결제금액", "포인트 적립률", "예매 할인율"을 가진다.
 *
 * 설계 메모: 회원 유형을 상속(VipMember extends Member)으로 나누지 않고 enum으로 처리.
 * 등급별로 '동작'이 달라지는 게 아니라 '숫자(기준·비율)'만 다르기 때문.
 * → 등급이 바뀌어도 객체를 새로 만들 필요가 없음 (상속이었다면 VIP 승급 시 객체 교체 필요)
 */
public enum MembershipGrade {
    BASIC("일반", 0, 0.01, 0),          // 가입 시
    SILVER("실버", 100_000, 0.03, 5),   // 누적 결제 10만 원 이상
    GOLD("골드", 300_000, 0.05, 10);    // 누적 결제 30만 원 이상

    private final String label;         // 화면 표시용 이름

    private final int requiredAmount;   // 이 등급이 되기 위한 최소 누적 결제금액(원)
    private final double pointRate;     // 결제 금액 대비 포인트 적립률
    private final int discountPercent;  // 예매 요금 할인율(%)

    MembershipGrade(String label, int requiredAmount, double pointRate, int discountPercent) {
        this.label = label;
        this.discountPercent = discountPercent;
        this.requiredAmount = requiredAmount;
        this.pointRate = pointRate;
    }

    public String getLabel() { return label; }
    public int getRequiredAmount() { return requiredAmount; }
    public double getPointRate() { return pointRate; }

    /** 예매 할인율 (%) 예: GOLD → 10 */
    public int getDiscountPercent() { return discountPercent; }

    /** 요금에 대한 등급 할인 금액 (원 단위 버림) */
    public int calculateDiscount(int price) {
        return price * discountPercent / 100;
    }

    /** 화면 표시용 적립률 (%) 예: SILVER → 3 */
    public int getPointPercent() { return (int) Math.round(pointRate * 100); }

    /** 바로 위 등급. 최고 등급이면 null */
    public MembershipGrade next() {
        MembershipGrade[] grades = values();
        return ordinal() + 1 < grades.length ? grades[ordinal() + 1] : null;
    }

    /** 결제 금액에 대한 적립 포인트 계산 */
    public int calculatePoints(int paidAmount) {
        return (int) (paidAmount * pointRate);
    }

    /** 누적 결제금액으로 등급 판정 (높은 등급부터 확인) */
    public static MembershipGrade of(long totalPaidAmount) {
        MembershipGrade[] grades = values();          // [BASIC, SILVER, GOLD] (선언 순서)
        for (int i = grades.length - 1; i >= 0; i--) { // GOLD → SILVER → BASIC
            if (totalPaidAmount >= grades[i].requiredAmount) {
                return grades[i];
            }
        }
        return BASIC; // 음수 등 예외 상황 대비
    }
}
