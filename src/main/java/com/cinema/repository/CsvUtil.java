package com.cinema.repository;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

/**
 * CSV 파일 읽기·쓰기 도구 (D 담당). 회원·영화·예약 저장이 모두 이 클래스를 같이 쓴다.
 * 이름에 쉼표(,)나 따옴표(")가 들어가도 깨지지 않도록 따옴표로 감싸는 표준 CSV 규칙을 따른다.
 *   예) 홍길동,"김,철수"  →  [홍길동, 김,철수]
 */
public final class CsvUtil {
    /** 한 칸 안에 여러 값(좌석 목록 등)을 넣을 때 쓰는 구분자 */
    public static final String LIST_SEPARATOR = ";";

    private CsvUtil() { } // 객체 생성 금지 (static 메서드만 쓰는 도구 클래스)

    /** 값 목록 → CSV 한 줄 */
    public static String toLine(String... values) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < values.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(escape(values[i]));
        }
        return sb.toString();
    }

    private static String escape(String value) {
        if (value == null) return "";
        if (value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }

    /** CSV 한 줄 → 값 목록 */
    public static List<String> parseLine(String line) {
        List<String> fields = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') { // "" → "
                        cur.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    cur.append(c);
                }
            } else if (c == '"') {
                inQuotes = true;
            } else if (c == ',') {
                fields.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        if (inQuotes) {
            throw new IllegalArgumentException("따옴표가 닫히지 않았습니다.");
        }
        fields.add(cur.toString());
        return fields;
    }

    /** 목록 → 한 칸 문자열 (예: [A1, A2] → "A1;A2") */
    public static String joinList(List<String> values) {
        return String.join(LIST_SEPARATOR, values);
    }

    /** 한 칸 문자열 → 목록 (예: "A1;A2" → [A1, A2]) */
    public static List<String> splitList(String value) {
        if (value == null || value.isEmpty()) return new ArrayList<>();
        return new ArrayList<>(Arrays.asList(value.split(LIST_SEPARATOR, -1)));
    }

    /**
     * 제목 줄 + 데이터 줄을 파일에 쓴다.
     * 임시 파일에 먼저 다 쓴 뒤 원래 파일과 교체하므로, 저장 도중 꺼져도 기존 파일이 반쯤 지워진 상태로 남지 않는다.
     */
    public static void writeSafely(Path target, String header, List<String> rows) throws IOException {
        List<String> lines = new ArrayList<>();
        lines.add(header);
        lines.addAll(rows);
        Path temp = target.resolveSibling(target.getFileName() + ".tmp");
        Files.write(temp, lines, StandardCharsets.UTF_8);
        try {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING); // 원자적 교체 미지원 시
        }
    }

    /**
     * 파일의 데이터 줄(0번 제목 줄 제외)을 하나씩 handler에 넘긴다. 파일이 없으면(첫 실행) 아무것도 안 한다.
     * 칸 수가 다르거나 handler에서 예외가 난 줄은 건너뛰고 경고만 출력한다
     * (깨진 줄 하나 때문에 전체가 안 열리면 안 되므로).
     * @return 정상적으로 읽은 줄 수
     */
    public static int forEachRow(Path file, int columns, Consumer<List<String>> handler) throws IOException {
        return forEachRow(file, columns, columns, handler);
    }

    /**
     * 칸 수가 minColumns~maxColumns인 줄을 읽는다. 예전 형식 파일(칸이 더 적음)도 계속 읽기 위한 용도.
     */
    public static int forEachRow(Path file, int minColumns, int maxColumns, Consumer<List<String>> handler)
            throws IOException {
        if (!Files.exists(file)) {
            return 0;
        }
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        int loaded = 0;
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isBlank()) continue;
            try {
                List<String> fields = parseLine(line);
                if (fields.size() < minColumns || fields.size() > maxColumns) {
                    throw new IllegalArgumentException("칸 수가 맞지 않습니다 (" + fields.size() + "개)");
                }
                handler.accept(fields);
                loaded++;
            } catch (RuntimeException e) {
                System.out.println("[경고] " + file.getFileName() + " " + (i + 1) + "번째 줄 건너뜀: " + e.getMessage());
            }
        }
        return loaded;
    }
}
