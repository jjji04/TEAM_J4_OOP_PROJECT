package com.cinema.member;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.Period;
import java.util.HexFormat;

/**
 * 회원. [캡슐화] 필드는 전부 private, 상태 변경은 메서드로만.
 * - id는 생성 후 바뀌지 않으므로 final
 * - 포인트는 외부에서 setPoints()로 마음대로 못 바꾸고, recordPayment/usePoints 로만 변경 → 음수 포인트 같은 잘못된 상태 방지
 * - 비밀번호는 원문을 저장하지 않고 SHA-256 해시만 보관, getter도 없음 → 외부에선 matchesPassword()로 확인만 가능
 */
public class Member {
    private static final int MIN_PASSWORD_LENGTH = 4;
    public static final int MIN_USABLE_POINTS = 1_000; // 이만큼 모여야 포인트 사용 가능
    public static final int POINT_USE_UNIT = 100;      // 100P 단위로만 사용
    public static final int ADULT_AGE = 19;            // 만 19세 미만은 청소년 요금

    private final String id;        // 예: U001
    private String name;
    private String phone;
    private String passwordHash;    // 비밀번호 해시 (원문 X)
    private int points;             // 현재 사용 가능 포인트
    private long totalPaidAmount;   // 누적 결제금액 (등급 판정용)
    private MembershipGrade grade;
    private LocalDate birthDate;    // 생년월일 (청소년 요금 판단용). 예전 가입자는 없을 수 있음(null)

    public Member(String id, String name, String phone, String password) {
        this(id, name, phone, password, null);
    }

    /** 생년월일까지 받는 가입용 생성자 */
    public Member(String id, String name, String phone, String password, LocalDate birthDate) {
        this.id = requireText(id, "회원 ID");
        this.name = requireText(name, "이름");
        this.phone = requirePhone(phone);
        this.passwordHash = hash(requirePassword(password));
        this.birthDate = birthDate == null ? null : requireBirthDate(birthDate);
        this.points = 0;
        this.totalPaidAmount = 0;
        this.grade = MembershipGrade.BASIC;
    }

    /** 파일에서 불러올 때 전용 생성자 (이미 해시된 비밀번호를 그대로 받음) */
    private Member(String id, String name, String phone, String passwordHash,
                   int points, long totalPaidAmount, LocalDate birthDate) {
        this.id = requireText(id, "회원 ID");
        this.name = requireText(name, "이름");
        this.phone = requirePhone(phone);
        this.birthDate = birthDate == null ? null : requireBirthDate(birthDate);
        if (passwordHash == null || !passwordHash.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("저장된 비밀번호 값이 올바르지 않습니다.");
        }
        if (points < 0 || totalPaidAmount < 0) {
            throw new IllegalArgumentException("포인트·누적 결제금액은 0 이상이어야 합니다.");
        }
        this.passwordHash = passwordHash;
        this.points = points;
        this.totalPaidAmount = totalPaidAmount;
        this.grade = MembershipGrade.of(totalPaidAmount); // 등급은 저장하지 않고 다시 계산
    }

    /**
     * 저장 파일 → Member 복원. 같은 패키지(DataManager)에서만 호출 가능.
     * 외부에서 포인트·결제금액을 마음대로 넣은 회원을 만들지 못하게 package-private
     */
    static Member restore(String id, String name, String phone, String passwordHash,
                          int points, long totalPaidAmount) {
        return restore(id, name, phone, passwordHash, points, totalPaidAmount, null);
    }

    static Member restore(String id, String name, String phone, String passwordHash,
                          int points, long totalPaidAmount, LocalDate birthDate) {
        return new Member(id, name, phone, passwordHash, points, totalPaidAmount, birthDate);
    }

    // ===== 결제·포인트·등급 =====

    /**
     * 결제 기록: 포인트 적립 + 누적 결제금액 증가 + 등급 갱신.
     * 결제 담당(C)이 결제 완료 후 호출. 적립된 포인트를 반환
     */
    public int recordPayment(int paidAmount) {
        if (paidAmount <= 0) {
            throw new IllegalArgumentException("결제 금액은 0보다 커야 합니다: " + paidAmount);
        }
        int earned = grade.calculatePoints(paidAmount); // 결제 시점 등급의 적립률로 계산
        points += earned;
        totalPaidAmount += paidAmount;
        updateGrade();                                  // 결제 후 등급 다시 판정
        return earned;
    }

    /**
     * 결제 기록 (포인트 사용·할인이 있는 결제용).
     * - 적립: pointBaseAmount(할인 전 정가)에 결제 시점 등급 적립률을 곱한다
     * - 누적 결제금액(등급 기준): 실제로 낸 돈(paidAmount)만 더한다. 포인트로 전액 결제하면 0원일 수 있다
     * @return 적립된 포인트
     */
    public int recordPayment(int paidAmount, int pointBaseAmount) {
        if (paidAmount < 0 || pointBaseAmount < 0) {
            throw new IllegalArgumentException("결제 금액은 0 이상이어야 합니다.");
        }
        int earned = grade.calculatePoints(pointBaseAmount);
        points += earned;
        totalPaidAmount += paidAmount;
        updateGrade();
        return earned;
    }

    /**
     * 결제 취소: 그 결제로 쌓인 포인트를 회수하고, 결제에 쓴 포인트는 돌려주고, 누적 결제금액을 되돌린다.
     * 적립된 포인트를 이미 다른 데 써 버려서 회수할 수 없으면 취소를 거부한다(아무것도 바꾸지 않음).
     */
    public void cancelPayment(int paidAmount, int earnedPoints, int usedPoints) {
        if (paidAmount < 0 || earnedPoints < 0 || usedPoints < 0 || paidAmount > totalPaidAmount) {
            throw new IllegalArgumentException("결제 취소 정보가 올바르지 않습니다.");
        }
        long after = (long) points + usedPoints - earnedPoints;
        if (after < 0) {
            throw new IllegalStateException("이 예매로 적립된 포인트를 이미 사용해서 취소할 수 없습니다.");
        }
        points = (int) after;
        totalPaidAmount -= paidAmount;
        updateGrade();
    }

    /** 환불 시 결제 당시 적립된 포인트와 누적 결제금액을 되돌린다. */
    public void recordRefund(int paidAmount, int earnedPoints) {
        if (paidAmount <= 0 || paidAmount > totalPaidAmount || earnedPoints < 0) {
            throw new IllegalArgumentException("환불 정보 오류");
        }
        if (earnedPoints > points) {
            throw new IllegalStateException("적립 포인트가 이미 사용되어 환불할 수 없습니다.");
        }
        points -= earnedPoints;
        totalPaidAmount -= paidAmount;
        updateGrade();
    }

    /**
     * 포인트 사용 (결제 시 차감). 써도 누적 결제금액은 그대로라 등급 유지.
     * 규칙: 보유 1,000P 이상일 때만, 100P 단위로, 보유량 이내에서
     */
    public void usePoints(int amount) {
        checkPointUse(amount);
        points -= amount;
    }

    /**
     * 포인트를 쓸 수 있는지 미리 검사만 한다 (바꾸지 않음). 안 되면 이유를 담은 예외.
     * 결제 화면에서 결제를 확정하기 전에 먼저 확인하는 용도.
     */
    public void checkPointUse(int amount) {
        if (amount <= 0) {
            throw new IllegalArgumentException("사용할 포인트는 0보다 커야 합니다: " + amount);
        }
        if (points < MIN_USABLE_POINTS) {
            throw new IllegalArgumentException("포인트는 " + MIN_USABLE_POINTS + "P 이상 모여야 사용할 수 있습니다. (보유 " + points + "P)");
        }
        if (amount % POINT_USE_UNIT != 0) {
            throw new IllegalArgumentException("포인트는 " + POINT_USE_UNIT + "P 단위로 사용할 수 있습니다: " + amount);
        }
        if (amount > points) {
            throw new IllegalArgumentException("포인트가 부족합니다. (보유 " + points + "P, 요청 " + amount + "P)");
        }
    }

    /** 지금 포인트를 쓸 수 있는 상태인지 (화면에서 "포인트 사용" 메뉴 보여줄지 판단용) */
    public boolean canUsePoints() {
        return points >= MIN_USABLE_POINTS;
    }

    /** 지금 한 번에 쓸 수 있는 최대 포인트 (100P 단위로 내림). 사용 조건이 안 되면 0 */
    public int getUsablePoints() {
        return canUsePoints() ? points / POINT_USE_UNIT * POINT_USE_UNIT : 0;
    }

    /** 다음 등급. 이미 최고 등급이면 null */
    public MembershipGrade getNextGrade() {
        return grade.next();
    }

    /** 다음 등급까지 더 결제해야 하는 금액. 최고 등급이면 0 */
    public long getAmountToNextGrade() {
        MembershipGrade next = grade.next();
        return next == null ? 0 : Math.max(0, next.getRequiredAmount() - totalPaidAmount);
    }

    /**
     * 저장 파일에 기록된 포인트·누적 결제금액으로 되돌린다 (DataManager 전용, package-private).
     * 예약을 되살리는 과정에서 값이 바뀌어도 마지막에 저장된 값이 기준이 되도록.
     */
    void restoreState(int points, long totalPaidAmount) {
        if (points < 0 || totalPaidAmount < 0) {
            throw new IllegalArgumentException("포인트·누적 결제금액은 0 이상이어야 합니다.");
        }
        this.points = points;
        this.totalPaidAmount = totalPaidAmount;
        updateGrade();
    }

    private void updateGrade() {
        grade = MembershipGrade.of(totalPaidAmount);
    }

    // ===== 정보 수정·확인 =====

    public void changeName(String newName) {
        this.name = requireText(newName, "이름");
    }

    public void changePhone(String newPhone) {
        this.phone = requirePhone(newPhone);
    }

    /** 현재 비밀번호를 맞혀야 변경 가능 */
    public void changePassword(String currentPassword, String newPassword) {
        if (!matchesPassword(currentPassword)) {
            throw new IllegalArgumentException("현재 비밀번호가 올바르지 않습니다.");
        }
        this.passwordHash = hash(requirePassword(newPassword));
    }

    /** 비밀번호 찾기(재설정) 전용 — 본인 확인은 MemberManager가 한 뒤 호출 (package-private) */
    void resetPassword(String newPassword) {
        this.passwordHash = hash(requirePassword(newPassword));
    }

    /** 생년월일 등록. 요금 기준이라 한 번 등록하면 바꿀 수 없다 (예전 가입자 보완용) */
    public void registerBirthDate(LocalDate date) {
        if (birthDate != null) {
            throw new IllegalStateException("생년월일은 이미 등록되어 있어 바꿀 수 없습니다.");
        }
        this.birthDate = requireBirthDate(date);
    }

    public LocalDate getBirthDate() { return birthDate; }

    /** 만 나이. 생년월일이 없으면 -1 */
    public int getAge(LocalDate today) {
        return birthDate == null ? -1 : Period.between(birthDate, today).getYears();
    }

    /** 청소년(만 19세 미만)인지. 생년월일이 없으면 판단할 수 없어 false */
    public boolean isYouth(LocalDate today) {
        int age = getAge(today);
        return age >= 0 && age < ADULT_AGE;
    }

    public boolean matchesPassword(String password) {
        return password != null && passwordHash.equals(hash(password));
    }

    public boolean matchesPhone(String phone) {
        return this.phone.equals(phone);
    }

    // ===== 입력값 검사·해시 (내부 전용) =====

    private static String requireText(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + "을(를) 입력해 주세요.");
        }
        return value.trim();
    }

    /** 010-1234-5678 형식만 허용 */
    private static String requirePhone(String phone) {
        String value = requireText(phone, "전화번호");
        if (!value.matches("010-\\d{4}-\\d{4}")) {
            throw new IllegalArgumentException("전화번호는 010-0000-0000 형식이어야 합니다: " + value);
        }
        return value;
    }

    private static LocalDate requireBirthDate(LocalDate date) {
        if (date == null) {
            throw new IllegalArgumentException("생년월일을 입력해 주세요.");
        }
        if (date.isAfter(LocalDate.now()) || date.isBefore(LocalDate.of(1900, 1, 1))) {
            throw new IllegalArgumentException("생년월일이 올바르지 않습니다: " + date);
        }
        return date;
    }

    private static String requirePassword(String password) {
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalArgumentException("비밀번호는 " + MIN_PASSWORD_LENGTH + "자 이상이어야 합니다.");
        }
        return password;
    }

    private static String hash(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256을 사용할 수 없습니다.", e); // 표준 JDK엔 항상 있음
        }
    }

    // ===== getter (setter·비밀번호 getter는 일부러 안 만듦) =====

    public String getId() { return id; }
    public String getName() { return name; }
    public String getPhone() { return phone; }
    public int getPoints() { return points; }
    public long getTotalPaidAmount() { return totalPaidAmount; }
    public MembershipGrade getGrade() { return grade; }

    /** 저장용. public이 아니라 같은 패키지(DataManager)만 접근 가능 */
    String getPasswordHash() { return passwordHash; }

    @Override
    public String toString() {
        return String.format("[%s] %s (%s) %s / %,dP", id, name, phone, grade, points);
    }
}
