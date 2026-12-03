package com.cinema.app;

import com.cinema.movie.Movie;
import com.cinema.movie.MovieService;
import com.cinema.movie.Screening;
import com.cinema.movie.Theater;
import com.cinema.repository.CinemaStorage;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.ArrayList;

/**
 * 웹 시연 실행 클래스 (D 담당). `bash run.sh` 또는 IntelliJ에서 이 클래스의 main을 실행한다.
 *
 * 진영의 CinemaApplication(영화·회원 객체, 관리자 화면)을 그대로 만들어 쓰고, 그 위에
 *  - CSV 저장·불러오기(CinemaStorage)
 *  - 회원·예매 화면(SiteHandler: 로그인, 회원가입, 좌석 선택, 포인트 결제, 마이페이지, 내 정보)
 * 을 붙인다. CinemaApplication 코드는 한 줄도 고치지 않는다(팀원 코드와 충돌 방지).
 */
public final class CinemaServer {
    final CinemaApplication app;
    final CinemaStorage storage;

    /** dataDir에 저장된 데이터가 있으면 불러오고, 없으면 CinemaApplication의 샘플 영화로 시작한다. */
    CinemaServer(String dataDir) {
        app = new CinemaApplication();
        storage = new CinemaStorage(dataDir, app.members, app.movies);
        if (storage.hasSavedData()) {
            removeSamples(app.movies);
            storage.load();
            app.nextMovie = app.movies.getMovies().stream().mapToInt(Movie::getMovieId).max().orElse(0) + 1;
            app.nextScreen = app.movies.getAllScreenings().stream().mapToInt(Screening::getScreeningId).max().orElse(0) + 1;
        }
    }

    /** 저장된 데이터로 바꾸기 전에 CinemaApplication이 넣어 둔 샘플 영화·상영관을 비운다 (A의 공개 메서드만 사용) */
    private static void removeSamples(MovieService movies) {
        for (Screening s : new ArrayList<>(movies.getAllScreenings())) movies.removeScreening(s.getScreeningId());
        for (Movie m : new ArrayList<>(movies.getMovies())) movies.removeMovie(m.getMovieId());
        for (Theater t : new ArrayList<>(movies.getTheaters())) movies.removeTheater(t.getTheaterId());
    }

    public static void main(String[] args) throws IOException {
        CinemaServer cinema = new CinemaServer(System.getProperty("cinema.data", "data"));
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", Integer.getInteger("cinema.port", 8080)), 0);
        server.createContext("/", new SavingHandler(new SiteHandler(cinema.app, cinema.storage), cinema.storage));
        cinema.storage.enableAutoSave();
        server.start();
        System.out.println("J4 CINEMA: http://localhost:" + server.getAddress().getPort());
    }
}
