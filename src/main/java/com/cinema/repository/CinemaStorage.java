package com.cinema.repository;

import com.cinema.member.DataManager;
import com.cinema.member.MemberManager;
import com.cinema.movie.MovieService;
import com.cinema.pricing.PriceService;
import com.cinema.reservation.ReservationManager;
import com.cinema.reservation.ReservationService;
import com.cinema.reservation.SeatManager;

import java.nio.file.Path;

/**
 * 앱(웹·콘솔)에 저장 기능과 회원 혜택(포인트·등급)을 붙이는 창구 (D 담당). 앱은 이 클래스 하나만 알면 된다.
 *
 *   CinemaStorage storage = new CinemaStorage("data", members, movies);
 *   // 예약 객체는 storage가 만든 것을 쓴다 (그래야 저장·복원 대상과 같은 객체가 됨)
 *   new WebReservationAdapter(movies, storage.reservationManager(), storage.reservationService());
 *   if (!storage.load()) { ...첫 실행: 샘플 데이터... }
 *   storage.enableAutoSave();
 *   storage.save();   // 데이터가 바뀔 때마다
 *
 * 저장 파일: data/members.csv, theaters.csv, movies.csv, screenings.csv, reservations.csv
 */
public class CinemaStorage {
    private final ReplayClock clock = new ReplayClock();
    private final ReservationManager reservationManager;
    private final MembershipReservationService reservationService;
    private final DataManager dataManager;
    private final Path dataDir;

    public CinemaStorage(String dataDir, MemberManager memberManager, MovieService movieService) {
        this(dataDir, memberManager, movieService, new PriceService());
    }

    public CinemaStorage(String dataDir, MemberManager memberManager, MovieService movieService,
                         PriceService priceService) {
        if (memberManager == null || movieService == null || priceService == null) {
            throw new IllegalArgumentException("필요한 구성 요소가 없습니다.");
        }
        reservationManager = new ReservationManager(new SeatManager(), clock, ReservationManager.DEFAULT_PAYMENT_HOLD);
        reservationService = new MembershipReservationService(memberManager, movieService, reservationManager, priceService);
        this.dataDir = Path.of(dataDir);
        dataManager = new DataManager(dataDir, memberManager);
        dataManager.addStore(new MovieCsvStore(movieService));     // 영화 먼저
        dataManager.addStore(new ReservationCsvStore(memberManager, movieService,
                reservationManager, reservationService, clock));   // 예약은 회원·영화 다음
    }

    /** 저장 폴더 (포스터 이미지 폴더 data/posters 위치 계산용) */
    public Path dataDir() {
        return dataDir;
    }

    /** 앱이 써야 하는 예약 관리자 (저장 대상과 같은 객체) */
    public ReservationManager reservationManager() {
        return reservationManager;
    }

    /** 앱이 써야 하는 예약 서비스 (저장 대상과 같은 객체). 부모 타입으로 돌려준다 */
    public ReservationService reservationService() {
        return reservationService;
    }

    /** 포인트 사용 결제·결제 기록 조회까지 되는 예약 서비스 (내 파트 화면용) */
    public MembershipReservationService membershipService() {
        return reservationService;
    }

    /** 저장된 데이터를 불러온다. 첫 실행이라 저장된 게 없으면 false (→ 샘플 데이터를 넣으면 됨) */
    /** 저장된 데이터(members.csv)가 있는지 */
    public boolean hasSavedData() {
        return dataManager.hasSavedData();
    }

    public boolean load() {
        if (!dataManager.hasSavedData()) {
            return false;
        }
        dataManager.loadAll();
        return true;
    }

    /** 전부 저장. 실패해도 프로그램은 계속 돈다 (false 반환) */
    public boolean save() {
        return dataManager.saveAll();
    }

    /** 창을 닫거나 Ctrl+C로 꺼도 저장 */
    public void enableAutoSave() {
        dataManager.enableAutoSave();
    }
}
