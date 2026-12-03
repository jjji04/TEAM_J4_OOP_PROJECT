package com.cinema.movie;

import java.time.LocalDateTime;
import java.util.List;

public class MovieServiceTest {
    private static int passed;
    public static void main(String[] args) {
        MovieService service = new MovieService();
        Movie movie = new Movie(1, "영화", 100, "드라마");
        Theater theater = new Theater(1, "1관", List.of("A1"));
        LocalDateTime start = LocalDateTime.of(2030, 1, 1, 10, 0);
        service.addMovie(movie);
        check("영화 등록", service.findMovie(1) == movie);
        expect("중복 ID", IllegalArgumentException.class, () -> service.addMovie(new Movie(1,"다른 영화",90,"SF")));
        service.addTheater(theater);
        Screening first = new Screening(1,movie,theater,start);
        Screening second = new Screening(2,movie,theater,start.plusMinutes(100));
        service.addScreening(first);
        service.addScreening(second);
        check("종료 시각", first.getEndTime().equals(start.plusMinutes(100)));
        expect("러닝타임 충돌", IllegalArgumentException.class, () -> service.updateMovie(1,"변경",120,"SF"));
        check("영화 수정 실패 후 유지", movie.getRunningTime()==100 && movie.getTitle().equals("영화") && movie.getGenre().equals("드라마"));
        expect("영화 삭제 보호", IllegalStateException.class, () -> service.removeMovie(1));
        expect("상영관 삭제 보호", IllegalStateException.class, () -> service.removeTheater(1));
        expect("상영 충돌", IllegalArgumentException.class, () -> service.addScreening(new Screening(3,movie,theater,start.plusMinutes(30))));
        check("실패한 상영 미등록", service.findScreening(3)==null);
        expect("시간 변경 충돌", IllegalArgumentException.class, () -> service.updateScreeningTime(2,start.plusMinutes(50)));
        check("원래 시간 복구", second.getStartTime().equals(start.plusMinutes(100)));
        service.updateScreeningTime(2,start.plusMinutes(120));
        check("정상 시간 변경", second.getStartTime().equals(start.plusMinutes(120)));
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
