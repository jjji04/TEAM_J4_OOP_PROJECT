# D 파트 설계: 회원·데이터 저장 (`com.cinema.member`, `com.cinema.repository`)

담당: D 종현 | 브랜치: `feature/member`

## 1. 한눈에 보기

회원(가입·로그인·등급·포인트)과 프로그램 데이터 저장을 맡는다. 핵심 원칙은 세 가지다.

- **다른 파트 코드를 고치지 않는다.** 저장·복원은 A·B·C 클래스의 공개 메서드만 써서 한다. (팀원 코드와 git 충돌이 나지 않게)
- **캡슐화를 지킨다.** 포인트·누적 결제금액·비밀번호 해시는 외부에서 마음대로 바꿀 수 없다. 저장·복원도 같은 패키지(package-private)로만 한다.
- **껐다 켜도 그대로.** 웹에서 데이터가 바뀔 때마다 CSV로 저장하고, 시작할 때 불러온다. 강제 종료돼도 마지막 상태가 남는다.

```
CinemaApplication(웹) ──> CinemaStorage ──> DataManager ──> 회원 저장 (members.csv)
                                │                │
                                │                └──> CsvStore (인터페이스)
                                │                       ├── MovieCsvStore       (theaters/movies/screenings.csv)
                                │                       └── ReservationCsvStore (reservations.csv)
                                │
                                ├──> ReservationManager (B) ← ReplayClock 주입
                                └──> PointTrackingReservationService extends ReservationService (B)

SavingHandler ──감싼다──> CinemaApplication.handle / AccountPage   (POST 끝나면 저장)
```

## 2. 클래스별 역할

| 클래스 | 패키지 | 역할 |
|---|---|---|
| `Member` | member | 회원 한 명. 비밀번호는 SHA-256 해시만 보관, 포인트는 메서드로만 변경 |
| `MembershipGrade` | member | 등급 enum (일반/실버/골드). 승급 기준 금액·적립률·다음 등급 |
| `MemberManager` | member | 가입(ID 자동 발급)·로그인·조회·전화번호 변경 |
| `MemberNotFoundException` | member | 없는 회원 조회 시 |
| `DataManager` | member | 저장·불러오기 총괄. 회원은 직접 저장, 나머지는 `CsvStore`에 맡김 |
| `CsvStore` | repository | "CSV로 저장·불러오기 할 수 있는 것" 인터페이스 |
| `MovieCsvStore` | repository | 상영관·영화·상영 일정 저장 (A 데이터) |
| `ReservationCsvStore` | repository | 예약 저장 (B 데이터). 재생(replay) 방식으로 복원 |
| `PointTrackingReservationService` | repository | B의 `ReservationService`를 상속해 예약별 적립 포인트를 기록 |
| `ReplayClock` | repository | 복원 중에는 원래 예약 시각에 멈추는 시계 |
| `CinemaStorage` | repository | 앱이 저장 기능을 쓰는 창구 (위 객체들을 조립) |
| `CsvUtil` | repository | CSV 한 줄 변환, 안전한 파일 쓰기, 깨진 줄 건너뛰며 읽기 |
| `SavingHandler` | app | 웹 요청 처리기를 감싸 POST 후 자동 저장 |
| `AccountPage` | app | 웹 "내 정보" 화면 (`/account`) |

### 회원 규칙
- ID: `U001`, `U002` … 자동 발급. 가입이 실패하면 번호를 쓰지 않는다.
- 전화번호: `010-0000-0000` 형식만, 회원끼리 중복 불가.
- 비밀번호: 4자 이상. 원문은 어디에도 저장하지 않는다(해시만). 변경 시 현재 비밀번호 확인.
- 로그인 실패 메시지는 "ID가 없음"과 "비밀번호 틀림"을 구분하지 않는다(계정 존재 여부 노출 방지).

### 등급·포인트 규칙

| 등급 | 조건 (누적 결제) | 적립률 |
|---|---|---|
| 일반 BASIC | 0원 이상 | 1% |
| 실버 SILVER | 100,000원 이상 | 3% |
| 골드 GOLD | 300,000원 이상 | 5% |

- 적립은 **결제 시점의 등급** 적립률로 계산하고, 결제 후 등급을 다시 판정한다.
- 포인트 사용: 보유 1,000P 이상일 때 100P 단위로. 써도 누적 결제금액은 그대로라 등급 유지.
- 예매 취소 시 그 예매로 적립된 포인트와 결제금액을 되돌린다(`recordRefund`). 이미 써 버린 경우 취소 거부.

## 3. 설계 결정

1. **등급은 상속이 아니라 enum.** 등급마다 동작이 아니라 숫자(기준·비율)만 다르다. 승급해도 객체를 바꿀 필요가 없다.
2. **저장 대상은 인터페이스로 꽂는다 (OCP·다형성).** `DataManager`는 `CsvStore`만 알고, 영화인지 예약인지 모른다. 저장할 게 늘어나면 구현 클래스만 추가해 `addStore()` 한다.
3. **예약 복원은 재생(replay).** 저장된 예약을 번호(=시간) 순서로 B의 공개 메서드 `reserve()` → `completePayment()`/`cancel()`로 다시 실행한다. B 코드에 "복원용 메서드"를 추가하지 않아도 되고, 좌석 중복 검사 같은 B의 규칙도 그대로 지켜진다.
4. **예약 시각은 시계를 멈춰서 복원.** `ReservationManager`는 생성자로 `Clock`을 받는다. 복원하는 동안 `ReplayClock`을 원래 예약 시각에 멈춰 두면 예약 시각(= 결제 대기 10분 제한의 기준)이 그대로 돌아온다.
5. **적립 포인트 기록은 상속 + 오버라이딩.** B의 `ReservationService`는 적립 기록을 공개하지 않는다. `PointTrackingReservationService`가 `completePayment()`를 오버라이딩해 `super` 호출 전후의 포인트 차이를 기록한다. 동작은 부모와 같고, 부모 타입으로 그대로 쓴다.
6. **재생 중 바뀐 회원 값은 마지막에 파일 값으로.** 재생하면 결제가 다시 일어나 포인트가 늘어난다. `DataManager`가 마지막에 `Member.restoreState()`(package-private)로 저장값을 되돌린다. 등급 경계에서도 적립 기록이 정확하도록, 재생 전 그 적립률의 등급으로 잠깐 맞춘다.
7. **저장은 POST마다 (데코레이터).** `SavingHandler`가 기존 처리기를 감싸서, 처리가 끝나면 저장한다. 웹 코드는 저장을 몰라도 된다. 종료 훅(`enableAutoSave`)도 같이 건다.
8. **안전한 파일 쓰기.** 임시 파일에 다 쓴 뒤 교체하므로 저장 도중 꺼져도 파일이 반쯤 지워지지 않는다. 읽을 때 깨진 줄은 경고만 하고 건너뛴다.
9. **개인정보.** `data/` 폴더는 `data/.gitignore`로 GitHub에 올라가지 않는다. 비밀번호는 해시만 저장한다.

## 4. 저장 파일 (`data/`)

| 파일 | 칸 |
|---|---|
| `members.csv` | id, name, phone, passwordHash, points, totalPaidAmount |
| `theaters.csv` | id, name, seatIds(`A1;A2;…`) |
| `movies.csv` | id, title, runningTime, genre |
| `screenings.csv` | id, movieId, theaterId, startTime |
| `reservations.csv` | id, memberId, screeningId, status, reservedAt, totalPrice, earnedPoints, seatIds, ticketTypes |

- 이름·제목에 쉼표나 따옴표가 있어도 표준 CSV 규칙(따옴표로 감쌈)으로 저장된다.
- 처음 실행(파일 없음)이면 샘플 영화 3편으로 시작한다. 처음부터 다시 하려면 `data/` 안의 csv를 지우면 된다.
- 다른 폴더를 쓰려면 `java -Dcinema.data=폴더 ...`.

## 5. 다른 파트와의 연결

| 파트 | 연결 지점 | 그 파트 코드 수정 |
|---|---|---|
| A (movie) | `MovieService`의 add/find/get 메서드로 저장·복원 | 없음 |
| B (reservation) | `ReservationManager(SeatManager, Clock, Duration)` 생성자, `reserve`/`cancel`, `ReservationService` 상속 | 없음 |
| C (pricing) | 티켓 종류 이름(`getType()`)으로 저장, `AdultTicket`/`YouthTicket`으로 복원 | 없음 (티켓 종류가 늘면 `ReservationCsvStore.ticketOf`에 추가) |
| 웹 (app) | `CinemaApplication` 4줄(객체 생성·불러오기·main 등록·마이페이지 링크), `WebReservationAdapter` 생성자 1개 추가 | 최소 |

## 6. 웹 "내 정보" 화면 (`/account`)

마이페이지의 "내 정보 · 등급 · 포인트" 버튼으로 들어간다.
- 현재 등급·적립률·누적 결제, 다음 등급까지 남은 금액(진행 막대), 등급표
- 보유 포인트, 지금 쓸 수 있는 최대 포인트(또는 몇 P 더 모아야 하는지)
- 이름 / 전화번호(중복 검사) / 비밀번호(현재 비밀번호 + 새 비밀번호 확인) 변경

## 7. 테스트

모두 JUnit 없이 `main`으로 실행. `bash run_tests.sh`에 자동 포함된다.

| 테스트 | 건수 | 내용 |
|---|---:|---|
| `MemberTest` | 61 | 생성 검증, 비밀번호 해시·변경, 등급 경계(99,999/100,000/300,000), 적립률, 포인트 사용 규칙, 환불·환불 거부, 다음 등급, 복원 |
| `MemberManagerTest` | 22 | ID 발급, 중복 전화번호, 로그인 실패 메시지 동일, 목록 복사본, 전화번호 변경, 복원 시 다음 번호 |
| `DataManagerTest` | 68 | 저장→새 객체로 불러오기(회원·영화·상영·예약 전부), 쉼표·따옴표, 예약 상태·시각·티켓 유지, 재시작 후 취소 시 포인트 환수, 등급 경계 적립 복원, 깨진 줄 건너뛰기, 결제 대기 만료, 다시 저장·불러오기 |
| `AccountPageTest` | 11 | 이름·전화번호·비밀번호 변경과 거부, 재시작 후 유지, 샘플 데이터 중복 없음 |

추가로 실제 서버를 띄워 확인: 가입 → 7건 예매(실버 승급) → 내 정보 화면 → 비밀번호 변경 → **강제 종료(kill -9)** → 재시작 → 새 비밀번호로 로그인, 예약 7건·포인트·등급 유지 → 취소 시 포인트 환수·등급 하락 → 관리자 영화 추가 번호 이어짐.

## 8. 한계 / 앞으로

- 결제 화면에서 포인트 사용(`usePoints`)은 아직 연결하지 않았다. 예매 화면(웹)과 결제 흐름(B·C)을 고쳐야 해서, 해당 파트와 같이 작업하는 게 맞다.
- 회원 탈퇴는 없다 (예약 기록이 회원을 참조하므로 삭제 대신 비활성화 방식이 필요).
- 같은 시각에 여러 프로그램이 같은 `data/` 폴더를 쓰는 경우는 고려하지 않는다 (시연용 단일 서버 기준).
