package com.cinema.app;

import com.cinema.repository.CinemaStorage;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;

/**
 * 웹 요청 처리기를 감싸서, 데이터를 바꾸는 요청(POST)이 끝날 때마다 저장한다 (D 담당).
 * 원래 처리기(CinemaApplication.handle 등)는 저장을 전혀 몰라도 된다 → 데코레이터 패턴.
 * 매 요청마다 저장하므로 서버가 강제 종료돼도(IDE 정지 버튼 등) 마지막 상태가 남는다.
 */
final class SavingHandler implements HttpHandler {
    private final HttpHandler inner;
    private final CinemaStorage storage;

    SavingHandler(HttpHandler inner, CinemaStorage storage) {
        if (inner == null || storage == null) {
            throw new IllegalArgumentException("처리기와 저장소가 필요합니다.");
        }
        this.inner = inner;
        this.storage = storage;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        try {
            inner.handle(exchange);
        } finally {
            if ("POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                storage.save();
            }
        }
    }
}
