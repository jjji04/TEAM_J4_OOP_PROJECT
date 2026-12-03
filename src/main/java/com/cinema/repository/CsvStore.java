package com.cinema.repository;

import java.io.IOException;
import java.nio.file.Path;

/**
 * CSV로 저장·불러오기 할 수 있는 데이터 묶음 (D 담당).
 *
 * DataManager는 이 인터페이스만 알고, 실제로 무엇을 저장하는지(영화, 예약 ...)는 모른다.
 * → 저장할 대상이 늘어나도 DataManager는 고치지 않고 구현 클래스만 추가해서 addStore()로 꽂으면 된다 (OCP).
 */
public interface CsvStore {
    /** 로그에 보여줄 이름 (예: "영화", "예약") */
    String name();

    /** dir 폴더에 자기 파일들을 저장한다. */
    void save(Path dir) throws IOException;

    /** dir 폴더의 자기 파일들을 불러온다. 파일이 없으면(첫 실행) 아무것도 하지 않는다. */
    void load(Path dir) throws IOException;
}
