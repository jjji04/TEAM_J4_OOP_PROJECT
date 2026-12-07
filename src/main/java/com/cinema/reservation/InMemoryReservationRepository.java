package com.cinema.reservation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 예약을 메모리에만 저장하는 ReservationRepository 구현. 프로그램을 끄면 사라진다.
 * ReservationManager의 기본 저장소로 쓰인다.
 */
public class InMemoryReservationRepository implements ReservationRepository {
    private final Map<Integer, Reservation> reservations = new LinkedHashMap<>();   // 저장 순서 유지

    @Override
    public int nextId() {
        int max = 0;
        for (int id : reservations.keySet()) {
            if (id > max) {
                max = id;
            }
        }
        return max + 1;
    }

    @Override
    public void save(Reservation reservation) {
        if (reservation == null) {
            throw new IllegalArgumentException("저장할 예약이 없습니다.");
        }
        reservations.put(reservation.getReservationId(), reservation);
    }

    @Override
    public Reservation findById(int reservationId) {
        return reservations.get(reservationId);
    }

    @Override
    public List<Reservation> findAll() {
        return Collections.unmodifiableList(new ArrayList<>(reservations.values()));
    }
}
