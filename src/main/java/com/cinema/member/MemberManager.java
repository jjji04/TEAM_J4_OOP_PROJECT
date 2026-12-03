package com.cinema.member;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 회원 가입·로그인·조회·수정·아이디/비밀번호 찾기 담당 (D). [SRP] 회원 '관리'만 하고, 파일 저장은 하지 않는다.
 *
 * 아이디는 두 가지 방식이 있다.
 *  - 직접 정하는 아이디: register(아이디, 이름, 전화번호, 비밀번호, 생년월일) — 웹 회원가입
 *  - 자동 발급 아이디(U001, U002 ...): register(이름, 전화번호, 비밀번호) — 테스트·시연 코드용
 * 로그인은 아이디 또는 전화번호로 할 수 있다.
 */
public class MemberManager {
    private static final String LOGIN_FAILED = "아이디(또는 전화번호) 또는 비밀번호가 올바르지 않습니다.";
    private static final String NOT_FOUND = "입력한 정보와 일치하는 회원이 없습니다.";

    private final Map<String, Member> members = new LinkedHashMap<>(); // id → Member, 가입 순서 유지
    private int nextNumber = 1;

    /** 회원 가입 (아이디 자동 발급: U001, U002 ...). 같은 전화번호로는 중복 가입 불가 */
    public Member register(String name, String phone, String password) {
        checkPhoneFree(phone);
        String id = String.format("U%03d", nextNumber);
        while (findIgnoreCase(id) != null) { // 누군가 직접 U003 같은 아이디를 쓰고 있으면 건너뜀
            nextNumber++;
            id = String.format("U%03d", nextNumber);
        }
        Member member = new Member(id, name, phone, password); // 형식이 잘못되면 여기서 예외 → 번호는 소모 안 됨
        nextNumber++;
        members.put(id, member);
        return member;
    }

    /**
     * 회원 가입 (아이디 직접 입력, 웹용).
     * 아이디 규칙: 영문으로 시작, 영문·숫자 4~16자, 대소문자 구분 없이 중복 불가.
     */
    public Member register(String loginId, String name, String phone, String password, LocalDate birthDate) {
        String id = requireLoginId(loginId);
        if (findIgnoreCase(id) != null) {
            throw new IllegalArgumentException("이미 사용 중인 아이디입니다: " + id);
        }
        checkPhoneFree(phone);
        if (birthDate == null) {
            throw new IllegalArgumentException("생년월일을 입력해 주세요.");
        }
        Member member = new Member(id, name, phone, password, birthDate);
        members.put(id, member);
        return member;
    }

    /** 아이디 형식 검사 (가입 화면에서 미리 확인할 때도 사용) */
    public static String requireLoginId(String loginId) {
        String id = loginId == null ? "" : loginId.trim();
        if (!id.matches("[A-Za-z][A-Za-z0-9]{3,15}")) {
            throw new IllegalArgumentException("아이디는 영문으로 시작하는 영문·숫자 4~16자여야 합니다.");
        }
        return id;
    }

    /** 이 아이디를 쓸 수 있는지 (형식이 맞고 중복이 아니면 true) */
    public boolean isLoginIdAvailable(String loginId) {
        try {
            return findIgnoreCase(requireLoginId(loginId)) == null;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** ID로 회원 찾기. 없으면 MemberNotFoundException */
    public Member findById(String id) {
        Member member = members.get(id);
        if (member == null) {
            throw new MemberNotFoundException(id);
        }
        return member;
    }

    /**
     * 로그인: 아이디(대소문자 무시) 또는 전화번호 + 비밀번호가 맞으면 회원 반환, 틀리면 예외.
     * 보안상 "없는 회원 / 비밀번호 틀림"을 구분하지 않고 같은 메시지.
     */
    public Member login(String idOrPhone, String password) {
        String key = idOrPhone == null ? "" : idOrPhone.trim();
        Member member = members.get(key);
        if (member == null) member = findIgnoreCase(key);
        if (member == null) member = findByPhone(key);
        if (member == null || !member.matchesPassword(password)) {
            throw new IllegalArgumentException(LOGIN_FAILED);
        }
        return member;
    }

    /** 아이디 찾기: 이름 + 전화번호가 일치하는 회원. 없으면 예외 */
    public Member findMemberForIdRecovery(String name, String phone) {
        Member member = findByPhone(phone == null ? "" : phone.trim());
        if (member == null || name == null || !member.getName().equals(name.trim())) {
            throw new IllegalArgumentException(NOT_FOUND);
        }
        return member;
    }

    /**
     * 비밀번호 찾기(재설정): 아이디 + 이름 + 전화번호가 모두 맞아야 새 비밀번호로 바꾼다.
     * 비밀번호는 해시로만 저장되므로 "원래 비밀번호를 알려주기"는 불가능 → 재설정 방식.
     */
    public void resetPassword(String loginId, String name, String phone, String newPassword) {
        Member member = loginId == null ? null : findIgnoreCase(loginId.trim());
        if (member == null || name == null || phone == null
                || !member.getName().equals(name.trim()) || !member.matchesPhone(phone.trim())) {
            throw new IllegalArgumentException(NOT_FOUND);
        }
        member.resetPassword(newPassword);
    }

    /** 화면 표시용으로 아이디 일부를 가린다. 예: jonghyun01 → jo******01 */
    public static String maskId(String id) {
        if (id == null || id.length() <= 4) return id == null ? "" : id.charAt(0) + "***";
        return id.substring(0, 2) + "*".repeat(id.length() - 4) + id.substring(id.length() - 2);
    }

    public List<Member> findAll() {
        return new ArrayList<>(members.values()); // 내부 Map을 그대로 노출하지 않고 복사본 반환 (캡슐화)
    }

    public void updatePhone(String id, String newPhone) {
        Member member = findById(id);
        Member owner = findByPhone(newPhone);
        if (owner != null && owner != member) {
            throw new IllegalArgumentException("이미 다른 회원이 사용하는 전화번호입니다: " + newPhone);
        }
        member.changePhone(newPhone);
    }

    /**
     * 파일에서 불러온 회원 등록 (DataManager 전용, package-private).
     * 다음 자동 발급 번호가 겹치지 않도록 nextNumber를 U번호 중 가장 큰 번호 + 1로 맞춘다
     */
    void restore(Member member) {
        if (members.containsKey(member.getId()) || findIgnoreCase(member.getId()) != null) {
            throw new IllegalArgumentException("중복된 회원 ID: " + member.getId());
        }
        if (findByPhone(member.getPhone()) != null) {
            throw new IllegalArgumentException("중복된 전화번호: " + member.getPhone());
        }
        members.put(member.getId(), member);
        if (member.getId().matches("U\\d{1,9}")) {
            nextNumber = Math.max(nextNumber, Integer.parseInt(member.getId().substring(1)) + 1);
        }
    }

    /** 불러오기 전에 기존 데이터 비우기 (DataManager 전용) */
    void clear() {
        members.clear();
        nextNumber = 1;
    }

    private void checkPhoneFree(String phone) {
        if (findByPhone(phone) != null) {
            throw new IllegalArgumentException("이미 가입된 전화번호입니다: " + phone);
        }
    }

    private Member findIgnoreCase(String id) {
        for (Member m : members.values()) {
            if (m.getId().equalsIgnoreCase(id)) {
                return m;
            }
        }
        return null;
    }

    /** 전화번호로 회원 찾기. 없으면 null */
    private Member findByPhone(String phone) {
        for (Member m : members.values()) {
            if (m.matchesPhone(phone)) {
                return m;
            }
        }
        return null;
    }
}
