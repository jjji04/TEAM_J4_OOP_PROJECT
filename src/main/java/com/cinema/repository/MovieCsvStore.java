package com.cinema.repository;

import com.cinema.movie.Movie;
import com.cinema.movie.MovieService;
import com.cinema.movie.Screening;
import com.cinema.movie.Theater;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 상영관·영화·상영 일정 저장 (A 파트 데이터를 D가 저장).
 * MovieService의 공개 메서드만 사용하므로 A 파트 코드는 고치지 않는다.
 *
 * 불러오는 순서가 중요하다: 상영관 → 영화 → 상영 (상영이 영화와 상영관을 참조하므로).
 * 빈 MovieService에 불러오는 것을 전제로 한다 (이미 같은 ID가 있으면 그 줄은 건너뜀).
 */
public class MovieCsvStore implements CsvStore {
    static final String THEATER_FILE = "theaters.csv";
    static final String MOVIE_FILE = "movies.csv";
    static final String SCREENING_FILE = "screenings.csv";
    private static final String THEATER_HEADER = "id,name,seatIds";
    private static final String MOVIE_HEADER = "id,title,runningTime,genre";
    private static final String SCREENING_HEADER = "id,movieId,theaterId,startTime";

    private final MovieService movieService;

    public MovieCsvStore(MovieService movieService) {
        if (movieService == null) {
            throw new IllegalArgumentException("MovieService가 필요합니다.");
        }
        this.movieService = movieService;
    }

    @Override
    public String name() {
        return "영화";
    }

    @Override
    public void save(Path dir) throws IOException {
        List<String> theaters = new ArrayList<>();
        for (Theater t : movieService.getTheaters()) {
            theaters.add(CsvUtil.toLine(String.valueOf(t.getTheaterId()), t.getName(), CsvUtil.joinList(t.getSeatIds())));
        }
        CsvUtil.writeSafely(dir.resolve(THEATER_FILE), THEATER_HEADER, theaters);

        List<String> movies = new ArrayList<>();
        for (Movie m : movieService.getMovies()) {
            movies.add(CsvUtil.toLine(String.valueOf(m.getMovieId()), m.getTitle(),
                    String.valueOf(m.getRunningTime()), m.getGenre()));
        }
        CsvUtil.writeSafely(dir.resolve(MOVIE_FILE), MOVIE_HEADER, movies);

        List<String> screenings = new ArrayList<>();
        for (Screening s : movieService.getAllScreenings()) {
            screenings.add(CsvUtil.toLine(String.valueOf(s.getScreeningId()),
                    String.valueOf(s.getMovie().getMovieId()),
                    String.valueOf(s.getTheater().getTheaterId()),
                    s.getStartTime().toString()));
        }
        CsvUtil.writeSafely(dir.resolve(SCREENING_FILE), SCREENING_HEADER, screenings);
    }

    @Override
    public void load(Path dir) throws IOException {
        int theaters = CsvUtil.forEachRow(dir.resolve(THEATER_FILE), 3, f ->
                movieService.addTheater(new Theater(Integer.parseInt(f.get(0)), f.get(1), CsvUtil.splitList(f.get(2)))));

        int movies = CsvUtil.forEachRow(dir.resolve(MOVIE_FILE), 4, f ->
                movieService.addMovie(new Movie(Integer.parseInt(f.get(0)), f.get(1), Integer.parseInt(f.get(2)), f.get(3))));

        int screenings = CsvUtil.forEachRow(dir.resolve(SCREENING_FILE), 4, f -> {
            Movie movie = movieService.findMovie(Integer.parseInt(f.get(1)));
            Theater theater = movieService.findTheater(Integer.parseInt(f.get(2)));
            if (movie == null || theater == null) {
                throw new IllegalArgumentException("영화 또는 상영관이 없습니다.");
            }
            movieService.addScreening(new Screening(Integer.parseInt(f.get(0)), movie, theater, LocalDateTime.parse(f.get(3))));
        });
        System.out.println("상영관 " + theaters + "개, 영화 " + movies + "편, 상영 " + screenings + "건 불러옴");
    }
}
