package com.cinema.member;

import com.cinema.repository.CsvStore;
import com.cinema.repository.CsvUtil;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 프로그램 데이터를 CSV 파일로 저장·불러오기 (D 담당).
 *
 * 팀 규칙: "시작할 때 불러오고, 바뀔 때·끝날 때 저장" → 다른 파트 코드는 저장을 신경 쓰지 않는다.
 * Main(app)에서는 아래처럼 쓰면 된다.
 *
 *   DataManager data = new DataManager("data", memberManager);
 *   data.addStore(new MovieCsvStore(movieService));            // 영화도 저장
 *   data.addStore(new ReservationCsvStore(...));                // 예약도 저장 (영화 다음에 추가)
 *   data.loadAll();           // 시작할 때
 *   data.enableAutoSave();    // 창을 닫거나 Ctrl+C로 꺼도 저장
 *   ...
 *   data.saveAll();           // 데이터가 바뀔 때 / 정상 종료 시
 *
 * 회원은 이 클래스가 직접 저장한다. 왜 member 패키지에 있나: 비밀번호 해시처럼 public으로 열면 안 되는 값을
 * package-private으로 꺼내 저장하기 위해 (캡슐화 유지).
 * 다른 데이터(영화·예약)는 CsvStore 인터페이스 구현체에 맡긴다. DataManager는 그게 무엇인지 몰라도 된다 (다형성).
 */
public class DataManager {
    private static final String MEMBER_FILE = "members.csv";
    private static final String MEMBER_HEADER = "id,name,phone,passwordHash,points,totalPaidAmount,birthDate";

    private final Path dataDir;
    private final MemberManager memberManager;
    private final List<CsvStore> stores = new ArrayList<>(); // 추가한 순서대로 저장·불러오기
    private boolean autoSaveEnabled = false;

    public DataManager(String dataDir, MemberManager memberManager) {
        if (memberManager == null) {
            throw new IllegalArgumentException("MemberManager가 필요합니다.");
        }
        this.dataDir = Path.of(dataDir);
        this.memberManager = memberManager;
    }

    /**
     * 함께 저장할 데이터 묶음 추가. 불러올 때 회원 → 추가한 순서대로 불러오므로,
     * 다른 데이터를 참조하는 것(예약)은 참조되는 것(영화)보다 뒤에 추가해야 한다.
     */
    public void addStore(CsvStore store) {
        if (store == null) {
            throw new IllegalArgumentException("저장 대상이 null입니다.");
        }
        stores.add(store);
    }

    /** 저장된 데이터가 있는지 (첫 실행이면 false → 샘플 데이터를 넣을지 판단용) */
    public boolean hasSavedData() {
        return Files.exists(dataDir.resolve(MEMBER_FILE));
    }

    // ===================== 전체 =====================

    /** 모든 데이터 저장. 실패해도 프로그램은 죽지 않고 메시지만 출력 */
    public synchronized boolean saveAll() {
        try {
            Files.createDirectories(dataDir);
            saveMembers();
            for (CsvStore store : stores) {
                store.save(dataDir);
            }
            return true;
        } catch (IOException e) {
            System.out.println("[저장 실패] " + e.getMessage());
            return false;
        }
    }

    /**
     * 모든 데이터 불러오기. 파일이 없으면(첫 실행) 그냥 빈 상태로 시작. 한 종류가 실패해도 나머지는 계속.
     * 예약을 되살리는 과정(결제 재생)에서 회원 포인트가 바뀔 수 있으므로,
     * 마지막에 회원 포인트·누적 결제금액을 파일에 저장된 값으로 다시 맞춘다 (파일이 최종 기준).
     */
    public synchronized void loadAll() {
        Map<Member, long[]> saved = new LinkedHashMap<>();
        try {
            saved = loadMembers();
        } catch (IOException e) {
            System.out.println("[불러오기 실패] 회원: " + e.getMessage());
        }
        for (CsvStore store : stores) {
            try {
                store.load(dataDir);
            } catch (IOException | RuntimeException e) {
                System.out.println("[불러오기 실패] " + store.name() + ": " + e.getMessage());
            }
        }
        for (Map.Entry<Member, long[]> entry : saved.entrySet()) {
            entry.getKey().restoreState((int) entry.getValue()[0], entry.getValue()[1]);
        }
    }

    /** 창을 그냥 닫거나 Ctrl+C로 꺼도 저장되게 (JVM 종료 직전에 saveAll 실행) */
    public void enableAutoSave() {
        if (autoSaveEnabled) return;
        Runtime.getRuntime().addShutdownHook(new Thread(this::saveAll));
        autoSaveEnabled = true;
    }

    // ===================== 회원 =====================

    private void saveMembers() throws IOException {
        List<String> rows = new ArrayList<>();
        for (Member m : memberManager.findAll()) {
            rows.add(CsvUtil.toLine(
                    m.getId(),
                    m.getName(),
                    m.getPhone(),
                    m.getPasswordHash(),
                    String.valueOf(m.getPoints()),
                    String.valueOf(m.getTotalPaidAmount()),
                    m.getBirthDate() == null ? "" : m.getBirthDate().toString()));
        }
        CsvUtil.writeSafely(dataDir.resolve(MEMBER_FILE), MEMBER_HEADER, rows);
    }

    /** @return 불러온 회원별 저장값 {포인트, 누적 결제금액} (loadAll 마지막에 다시 맞추는 용도) */
    private Map<Member, long[]> loadMembers() throws IOException {
        Map<Member, long[]> saved = new LinkedHashMap<>();
        Path file = dataDir.resolve(MEMBER_FILE);
        if (!Files.exists(file)) {
            return saved; // 첫 실행
        }
        memberManager.clear();
        int loaded = CsvUtil.forEachRow(file, 6, 7, f -> { // 6칸: 생년월일 추가 전 형식
            int points = Integer.parseInt(f.get(4));
            long totalPaid = Long.parseLong(f.get(5));
            LocalDate birth = f.size() > 6 && !f.get(6).isEmpty() ? LocalDate.parse(f.get(6)) : null;
            Member member = Member.restore(f.get(0), f.get(1), f.get(2), f.get(3), points, totalPaid, birth);
            memberManager.restore(member);
            saved.put(member, new long[] { points, totalPaid });
        });
        System.out.println("회원 " + loaded + "명 불러옴");
        return saved;
    }
}
