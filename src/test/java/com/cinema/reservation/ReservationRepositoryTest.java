package com.cinema.reservation;

import com.cinema.member.Member;
import com.cinema.movie.Movie;
import com.cinema.movie.Screening;
import com.cinema.movie.Theater;
import com.cinema.pricing.AdultTicket;
import com.cinema.pricing.Ticket;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * ReservationRepository 테스트. 메모리 저장소 자체의 동작과,
 * ReservationManager가 저장소를 바꿔 끼워도 그대로 동작하는지(의존 역전)를 확인한다.
 * 실행: 전체 소스를 컴파일한 뒤 java com.cinema.reservation.ReservationRepositoryTest
 */
public class ReservationRepositoryTest {
    private static int passed = 0;

    public static void main(String[] args) {
        Theater theater = new Theater(1, "1관", List.of("A1", "A2", "A3", "B1"));
        Movie movie = new Movie(1, "테스트 영화", 100, "드라마");
        Screening s1 = new Screening(1, movie, theater, LocalDateTime.now().plusDays(1));
        Member member = new Member("U001", "홍길동", "010-1234-5678", "pw1234");
        List<Ticket> one = List.of(new AdultTicket());

        // 1. 메모리 저장소
        InMemoryReservationRepository repo = new InMemoryReservationRepository();
        check("비어 있으면 다음 번호는 1", repo.nextId() == 1);
        check("비어 있는 목록", repo.findAll().isEmpty());
        check("없는 예약은 null", repo.findById(1) == null);
        Reservation r1 = new Reservation(1, member, s1, List.of(new Seat("A1", 1, 1)), one, 15000);
        repo.save(r1);
        check("저장 후 번호로 조회", repo.findById(1) == r1);
        check("저장 후 다음 번호는 2", repo.nextId() == 2);
        repo.save(r1);
        check("같은 번호를 다시 저장해도 중복되지 않음", repo.findAll().size() == 1);
        Reservation r5 = new Reservation(5, member, s1, List.of(new Seat("A2", 1, 2)), one, 15000);
        repo.save(r5);
        check("다음 번호는 가장 큰 번호 + 1", repo.nextId() == 6);
        check("저장 순서대로 조회", repo.findAll().get(0) == r1 && repo.findAll().get(1) == r5);
        expect("돌려받은 목록은 수정 불가", UnsupportedOperationException.class, () -> repo.findAll().clear());
        expect("null 저장 거부", IllegalArgumentException.class, () -> repo.save(null));

        // 2. 저장소를 지정한 ReservationManager
        expect("저장소 없이 만들 수 없음", IllegalArgumentException.class,
                () -> new ReservationManager(new SeatManager(), (ReservationRepository) null));
        RecordingRepository recording = new RecordingRepository();
        ReservationManager rm = new ReservationManager(new SeatManager(), recording);
        Reservation a = rm.reserve(member, s1, List.of("A1"), one, 15000);
        check("예약하면 저장소에 저장됨", recording.findById(a.getReservationId()) == a && recording.saves == 1);
        rm.confirm(a.getReservationId());
        check("결제 확정 후 다시 저장 요청(상태 변경 알림)", recording.saves == 2);
        rm.cancel(a.getReservationId());
        check("취소 후 다시 저장 요청", recording.saves == 3);
        Reservation b = rm.reserve(member, s1, List.of("A2"), one, 15000);
        rm.failPayment(b.getReservationId());
        check("결제 실패 처리 후 저장 요청", recording.saves == 5);
        check("매니저 조회 결과가 저장소 내용과 같음", rm.getAllReservations().size() == recording.findAll().size()
                && rm.findById(a.getReservationId()) == a);

        // 3. 결제 대기 만료도 저장소에 반영
        MutableClock clock = new MutableClock();
        RecordingRepository exp = new RecordingRepository();
        ReservationManager em = new ReservationManager(new SeatManager(), exp, clock, Duration.ofMinutes(10));
        em.reserve(member, s1, List.of("B1"), one, 15000);
        int before = exp.saves;
        clock.plusMinutes(11);
        check("만료 처리된 예약이 저장소에 다시 저장됨", em.releaseExpired() == 1 && exp.saves == before + 1);

        // 4. 같은 저장소를 쓰는 새 매니저(프로그램을 다시 켠 상황을 흉내)
        InMemoryReservationRepository shared = new InMemoryReservationRepository();
        ReservationManager first = new ReservationManager(new SeatManager(), shared);
        Reservation kept = first.reserve(member, s1, List.of("A3"), one, 15000);
        ReservationManager second = new ReservationManager(new SeatManager(), shared);
        check("새 매니저도 기존 예약을 그대로 봄", second.findById(kept.getReservationId()) == kept);
        check("새 매니저에서도 점유 좌석이 유지됨", !second.isAvailable(s1, "A3"));
        expect("새 매니저에서도 중복 예약 거부", IllegalStateException.class,
                () -> second.reserve(member, s1, List.of("A3"), one, 15000));
        Reservation next = second.reserve(member, s1, List.of("A1"), one, 15000);
        check("예약 번호가 이어서 부여됨", next.getReservationId() == kept.getReservationId() + 1);

        // 5. 기존 생성자는 그대로 동작
        ReservationManager basic = new ReservationManager(new SeatManager());
        check("기본 생성자(메모리 저장소)로도 예약됨", basic.reserve(member, s1, List.of("A1"), one, 15000)
                .getReservationId() == 1);

        System.out.println("\n통과 " + passed + "건, 실패 없음");
    }

    /** 저장 요청 횟수를 세는 저장소. 메모리 저장소에 위임한다. (저장소를 바꿔 끼울 수 있다는 것을 보여 주는 용도) */
    private static class RecordingRepository implements ReservationRepository {
        private final InMemoryReservationRepository inner = new InMemoryReservationRepository();
        int saves = 0;

        @Override
        public int nextId() {
            return inner.nextId();
        }

        @Override
        public void save(Reservation reservation) {
            saves++;
            inner.save(reservation);
        }

        @Override
        public Reservation findById(int reservationId) {
            return inner.findById(reservationId);
        }

        @Override
        public List<Reservation> findAll() {
            return new ArrayList<>(inner.findAll());
        }
    }

    /** 테스트용 시계. 실제 시각에서 출발해 원하는 만큼 앞으로 보낸다. */
    private static class MutableClock extends Clock {
        private Instant now = Instant.now();

        void plusMinutes(long minutes) {
            now = now.plus(Duration.ofMinutes(minutes));
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.systemDefault();
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private static void check(String name, boolean condition) {
        if (!condition) {
            throw new AssertionError("실패: " + name);
        }
        passed++;
        System.out.println("PASS  " + name);
    }

    private static void expect(String name, Class<? extends Exception> type, Runnable action) {
        try {
            action.run();
        } catch (Exception e) {
            if (type.isInstance(e)) {
                passed++;
                System.out.println("PASS  " + name);
                return;
            }
            throw new AssertionError("실패: " + name + " (다른 예외 " + e.getClass().getSimpleName() + ": " + e.getMessage() + ")");
        }
        throw new AssertionError("실패: " + name + " (예외가 안 났음)");
    }
}
