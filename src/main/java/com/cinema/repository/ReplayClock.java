package com.cinema.repository;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * 평소에는 실제 시계, 저장된 예약을 되살리는 동안에는 "그 예약을 했던 시각"에 멈춰 있는 시계 (D 담당).
 *
 * 왜 필요한가: ReservationManager(B)는 예약 시각을 주입받은 Clock으로 기록한다.
 * 예약을 되살릴 때 시계를 원래 예약 시각에 멈춰 두고 reserve()를 다시 호출하면,
 * B 코드를 한 줄도 고치지 않고도 예약 시각(= 결제 대기 10분 제한의 기준)이 그대로 복원된다.
 */
public final class ReplayClock extends Clock {
    private final Clock base;
    private Instant frozen; // null이면 실제 시간

    public ReplayClock() {
        this(Clock.systemDefaultZone());
    }

    public ReplayClock(Clock base) {
        if (base == null) {
            throw new IllegalArgumentException("기준 시계가 필요합니다.");
        }
        this.base = base;
    }

    /** 이 시각에 시계를 멈춘다 (예약 되살리기용) */
    public synchronized void freezeAt(LocalDateTime time) {
        if (time == null) {
            throw new IllegalArgumentException("시각이 필요합니다.");
        }
        frozen = time.atZone(getZone()).toInstant();
    }

    /** 다시 실제 시간으로 돌아간다 */
    public synchronized void resume() {
        frozen = null;
    }

    public synchronized boolean isFrozen() {
        return frozen != null;
    }

    @Override
    public synchronized Instant instant() {
        return frozen != null ? frozen : base.instant();
    }

    @Override
    public ZoneId getZone() {
        return base.getZone();
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return base.getZone().equals(zone) ? this : new ReplayClock(base.withZone(zone));
    }
}
