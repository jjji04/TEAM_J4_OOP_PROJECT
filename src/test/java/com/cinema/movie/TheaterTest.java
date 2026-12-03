package com.cinema.movie;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class TheaterTest {
    private static int passed;
    public static void main(String[] args) {
        List<String> seats = new ArrayList<>(List.of("A1", "A2"));
        Theater theater = new Theater(1,"1관",seats);
        check("좌석 조회", theater.hasSeat("A1") && !theater.hasSeat("B1"));
        check("좌석 수", theater.getCapacity()==2);
        seats.clear();
        check("입력 목록 복사", theater.getCapacity()==2);
        expect("중복 좌석", IllegalArgumentException.class, () -> new Theater(1,"1관",List.of("A1","A1")));
        expect("빈 좌석 ID", IllegalArgumentException.class, () -> new Theater(1,"1관",List.of("")));
        expect("공백 좌석 ID", IllegalArgumentException.class, () -> new Theater(1,"1관",List.of("  ")));
        expect("null 좌석 ID", IllegalArgumentException.class, () -> new Theater(1,"1관",Arrays.asList("A1",null)));
        expect("외부 목록 수정 차단", UnsupportedOperationException.class, () -> theater.getSeatIds().clear());
        System.out.println("통과 " + passed + "건, 실패 없음");
    }
    private static void check(String name, boolean ok) {
        if (!ok) throw new AssertionError(name);
        passed++;
    }
    private static void expect(String name, Class<? extends RuntimeException> type, Runnable action) {
        try { action.run(); } catch (RuntimeException ex) { check(name,type.isInstance(ex)); return; }
        throw new AssertionError(name + ": 예외 없음");
    }
}
