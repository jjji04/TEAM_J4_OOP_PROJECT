package com.cinema.reservation;

import java.util.List;

/**
 * 예약을 저장하고 꺼내는 규약. ReservationManager는 예약을 어디에 저장하는지 모른 채 이 인터페이스만 사용한다.
 * (의존 역전) 메모리 대신 파일이나 DB에 저장하려면 이 인터페이스를 구현한 클래스를 하나 추가하면 되고,
 * ReservationManager는 바뀌지 않는다.
 *
 * 구현체가 지켜야 할 약속
 *  - save()는 처음 저장하는 예약과, 이미 저장된 예약의 상태가 바뀐 뒤 다시 저장하는 경우를 모두 처리한다.
 *    (같은 예약 번호면 새로 추가하지 않고 갱신한다)
 *  - findAll()은 저장 순서대로 돌려주고, 돌려받은 목록으로 저장소 내용을 바꿀 수 없어야 한다.
 */
public interface ReservationRepository {

    /** 새 예약에 붙일 번호. 저장된 예약 번호 중 가장 큰 값 + 1 (저장된 예약이 없으면 1) */
    int nextId();

    /** 예약을 저장한다. 같은 예약 번호가 이미 있으면 그 예약을 갱신한다. */
    void save(Reservation reservation);

    /** 예약 번호로 찾는다. 없으면 null */
    Reservation findById(int reservationId);

    /** 저장된 모든 예약 (수정 불가 목록) */
    List<Reservation> findAll();
}
