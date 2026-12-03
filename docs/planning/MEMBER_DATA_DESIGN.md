# D 파트 설계: 회원·등급 혜택·데이터 저장·웹 회원 화면 (`com.cinema.member`, `com.cinema.repository`)

담당: D 종현 | 브랜치: `feature/member`

## 1. 한눈에 보기

회원(가입·로그인·등급·포인트), 등급 할인·포인트 사용 결제, 프로그램 데이터 저장, 그리고 웹의 회원·예매 화면을 맡는다. 핵심 원칙은 세 가지다.

- **다른 파트 코드를 고치지 않는다.** 저장·복원은 A·B·C 클래스의 공개 메서드만 써서 한다. (팀원 코드와 git 충돌이 나지 않게)
- **캡슐화를 지킨다.** 포인트·누적 결제금액·비밀번호 해시는 외부에서 마음대로 바꿀 수 없다. 저장·복원도 같은 패키지(package-private)로만 한다.
- **껐다 켜도 그대로.** 웹에서 데이터가 바뀔 때마다 CSV로 저장하고, 시작할 때 불러온다. 강제 종료돼도 마지막 상태가 남는다.

```
CinemaServer(실행) ──> CinemaApplication(진영, 그대로) + CinemaStorage ──> DataManager ──> 회원 저장 (members.csv)
                                │                │
                                │                └──> CsvStore (인터페이스)
                                │                       ├── MovieCsvStore       (theaters/movies/screenings.csv)
                                │                       └── ReservationCsvStore (reservations.csv)
                                │
                                ├──> ReservationManager (B) ← ReplayClock 주입
                                └──> MembershipReservationService extends ReservationService (B)
                                        (포인트 사용 결제 checkout, 정가 기준 적립, 취소 시 반환·회수)

SavingHandler ──감싼다──> SiteHandler ──> AuthPages / BookingPages / MyPage / AccountPage / Posters
                                      └──> 그 밖의 주소(/admin 등)는 CinemaApplication.handle   (POST 끝나면 저장)

PriceService (C) <── GradeDiscountPolicy implements DiscountPolicy ──감싼다──> StudentDiscountPolicy / NoDiscountPolicy (C)
```

## 2. 클래스별 역할

| 클래스 | 패키지 | 역할 |
|---|---|---|
| `Member` | member | 회원 한 명. 비밀번호는 SHA-256 해시만 보관, 포인트는 메서드로만 변경 |
| `MembershipGrade` | member | 등급 enum (일반/실버/골드). 승급 기준 금액·할인율·적립률·다음 등급 |
| `GradeDiscountPolicy` | member | C의 `DiscountPolicy` 구현. 학생 할인 뒤 남은 금액에 등급 할인 |
| `MemberManager` | member | 가입(아이디 직접 입력 / 예전 방식 U### 자동 발급)·로그인(아이디 또는 전화번호)·아이디 찾기·비밀번호 재설정·전화번호 변경 |
| `MemberNotFoundException` | member | 없는 회원 조회 시 |
| `DataManager` | member | 저장·불러오기 총괄. 회원은 직접 저장, 나머지는 `CsvStore`에 맡김 |
| `CsvStore` | repository | "CSV로 저장·불러오기 할 수 있는 것" 인터페이스 |
| `MovieCsvStore` | repository | 상영관·영화·상영 일정 저장 (A 데이터) |
| `ReservationCsvStore` | repository | 예약 저장 (B 데이터). 재생(replay) 방식으로 복원 |
| `MembershipReservationService` | repository | B의 `ReservationService`를 상속. 포인트 사용 결제(`checkout`), 정가 기준 적립, 취소 시 사용 포인트 반환·적립 회수, 결제 기록(`PaymentRecord`) |
| `ReplayClock` | repository | 복원 중에는 원래 예약 시각에 멈추는 시계 |
| `CinemaStorage` | repository | 앱이 저장 기능을 쓰는 창구 (위 객체들을 조립) |
| `CsvUtil` | repository | CSV 한 줄 변환, 안전한 파일 쓰기, 깨진 줄 건너뛰며 읽기 |
| `SavingHandler` | app | 웹 요청 처리기를 감싸 POST 후 자동 저장 |
| `SiteHandler` | app | 주소별로 화면 클래스에 연결, 나머지는 기존 `CinemaApplication.handle`로 |
| `AuthPages` | app | 로그인·회원가입·아이디 찾기·비밀번호 찾기·로그아웃 |
| `BookingPages` | app | 홈(포스터)·좌석 선택·결제(포인트 사용)·예매 완료 |
| `MyPage` | app | 예매내역(결제액·사용/적립 포인트)·취소 |
| `AccountPage` | app | 웹 "내 정보" 화면 (`/account`): 등급표, 생년월일 등록, 이름·전화번호·비밀번호 변경 |
| `WebUi` | app | 공통 레이아웃·디자인(CSS)·세션·입력 처리 |
| `Posters` | app | 장르별 SVG 포스터, `data/posters/` 이미지가 있으면 그 이미지 |

### 회원 규칙
- 아이디: 가입할 때 직접 입력. 영문으로 시작하는 영문·숫자 4~16자, 대소문자만 다른 아이디도 중복으로 본다. 가입 화면에서 입력하는 대로 중복 확인.
- 로그인: 아이디 또는 전화번호 + 비밀번호. 예전 방식(`U001` 자동 발급) 회원도 그대로 로그인된다.
- 생년월일: 가입 때 입력. 만 19세 미만이면 청소년. 요금 기준이라 한 번 등록하면 바꿀 수 없다(예전 회원은 내 정보에서 한 번 등록).
- 아이디 찾기: 이름 + 전화번호 → 일부 가린 아이디(`mo********01`). 비밀번호 찾기: 아이디 + 이름 + 전화번호 확인 후 새 비밀번호로 재설정(해시만 저장하므로 원래 비밀번호는 알려줄 수 없음).
- 전화번호: `010-0000-0000` 형식만, 회원끼리 중복 불가.
- 비밀번호: 4자 이상. 원문은 어디에도 저장하지 않는다(해시만). 변경 시 현재 비밀번호 확인.
- 로그인 실패 메시지는 "ID가 없음"과 "비밀번호 틀림"을 구분하지 않는다(계정 존재 여부 노출 방지).

### 등급·포인트 규칙

| 등급 | 조건 (누적 결제) | 예매 할인 | 적립률 |
|---|---|---:|---:|
| 일반 BASIC | 0원 이상 | 0% | 1% |
| 실버 SILVER | 100,000원 이상 | 5% | 3% |
| 골드 GOLD | 300,000원 이상 | 10% | 5% |

- 요금 = 티켓 정가(성인 15,000 / 청소년 12,000) − 학생 할인(10%, 좌석별 선택) − 등급 할인(학생 할인 뒤 금액 × 할인율).
- 본인 좌석(처음 고른 좌석)은 생년월일로 청소년/성인이 정해지고 서버에서 다시 확인한다. 동반 좌석은 직접 고른다. 한 번에 최대 8석.
- 포인트 사용: 보유 1,000P 이상일 때 100P 단위로, 결제 금액까지 (1P = 1원). 포인트로 전액 내면 결제 호출 없이 확정.
- 적립: **할인 전 정가 합계 × 결제 시점 등급의 적립률**. 누적 결제금액(등급 기준)에는 실제로 낸 돈만 더한다. 결제 후 등급을 다시 판정한다.
- 예매 취소: 사용한 포인트는 돌려주고, 그 예매로 적립된 포인트와 낸 돈은 되돌린다. 적립 포인트를 이미 써 버려 되돌릴 수 없으면 취소를 거부한다(아무것도 바뀌지 않음).
- 결제 실패·결제 시간(10분) 초과: 포인트는 그대로, 좌석은 풀린다.

## 3. 설계 결정

1. **등급은 상속이 아니라 enum.** 등급마다 동작이 아니라 숫자(기준·비율)만 다르다. 승급해도 객체를 바꿀 필요가 없다.
2. **저장 대상은 인터페이스로 꽂는다 (OCP·다형성).** `DataManager`는 `CsvStore`만 알고, 영화인지 예약인지 모른다. 저장할 게 늘어나면 구현 클래스만 추가해 `addStore()` 한다.
3. **예약 복원은 재생(replay).** 저장된 예약을 번호(=시간) 순서로 B의 공개 메서드 `reserve()` → `completePayment()`/`cancel()`로 다시 실행한다. B 코드에 "복원용 메서드"를 추가하지 않아도 되고, 좌석 중복 검사 같은 B의 규칙도 그대로 지켜진다.
4. **예약 시각은 시계를 멈춰서 복원.** `ReservationManager`는 생성자로 `Clock`을 받는다. 복원하는 동안 `ReplayClock`을 원래 예약 시각에 멈춰 두면 예약 시각(= 결제 대기 10분 제한의 기준)이 그대로 돌아온다.
5. **회원 혜택 결제는 상속 + 오버라이딩.** `MembershipReservationService extends ReservationService`가 포인트 사용 결제(`checkout`)를 추가하고 `completePayment()`·`cancel()`을 오버라이딩한다. B 코드는 그대로이고, 부모 타입(`ReservationService`)으로 써도 같은 규칙이 적용된다(동적 바인딩). 결제 기록(낸 돈·사용·적립 포인트)은 불변 객체 `PaymentRecord`로 남겨 저장·취소에 쓴다.
6. **복원은 결제를 다시 하지 않는다.** 저장된 예약을 재생할 때 결제 확정은 B의 `confirm()`만 부르고, 결제 기록은 `restorePayment()`로 넣는다. 그래서 포인트가 두 번 쌓이지 않고, 회원의 포인트·누적 결제는 `DataManager`가 마지막에 `Member.restoreState()`(package-private)로 파일 값 그대로 맞춘다.
7. **저장은 POST마다 (데코레이터).** `SavingHandler`가 기존 처리기를 감싸서, 처리가 끝나면 저장한다. 웹 코드는 저장을 몰라도 된다. 종료 훅(`enableAutoSave`)도 같이 건다.
8. **안전한 파일 쓰기.** 임시 파일에 다 쓴 뒤 교체하므로 저장 도중 꺼져도 파일이 반쯤 지워지지 않는다. 읽을 때 깨진 줄은 경고만 하고 건너뛴다.
9. **개인정보.** `data/` 폴더는 `data/.gitignore`로 GitHub에 올라가지 않는다. 비밀번호는 해시만 저장한다.
10. **등급 할인은 C의 할인 정책으로 꽂는다.** `GradeDiscountPolicy implements DiscountPolicy`가 다른 할인 정책(학생/없음)을 감싸서(데코레이터) 합친다. C의 `PriceService`·B의 `reserve(…, List<PriceService>)`를 그대로 쓰므로 C·B 코드 수정이 없다.
11. **팀원 웹 코드는 고치지 않고 감싼다.** 실행 클래스 `CinemaServer`가 진영의 `CinemaApplication`을 그대로 만들고, 그 영화·회원 객체에 `CinemaStorage`를 연결한 뒤 `SiteHandler`를 웹 주소에 등록한다. `SiteHandler`는 회원·예매 주소를 새 화면 클래스로 보내고 그 밖(관리자 등)은 기존 `CinemaApplication.handle`로 넘긴다. 관리자 화면의 "예약 이력 있는 상영 변경·삭제 금지"는 예약이 이제 `CinemaStorage` 쪽에 있으므로 `SiteHandler`가 넘기기 전에 확인한다. 그래서 `CinemaApplication`·`WebReservationAdapter`는 한 줄도 바뀌지 않는다(진영이 같은 파일을 크게 고쳐도 충돌 없음). 바뀐 팀 파일은 `run.sh`의 실행 클래스 이름 하나뿐이다.

## 4. 저장 파일 (`data/`)

| 파일 | 칸 |
|---|---|
| `members.csv` | id, name, phone, passwordHash, points, totalPaidAmount, birthDate (빈칸 가능) |
| `theaters.csv` | id, name, seatIds(`A1;A2;…`) |
| `movies.csv` | id, title, runningTime, genre |
| `screenings.csv` | id, movieId, theaterId, startTime |
| `reservations.csv` | id, memberId, screeningId, status, reservedAt, totalPrice, earnedPoints, seatIds, ticketTypes, usedPoints |

- 예전 형식(birthDate·usedPoints 없는 파일)도 그대로 읽는다.

- 이름·제목에 쉼표나 따옴표가 있어도 표준 CSV 규칙(따옴표로 감쌈)으로 저장된다.
- 포스터 이미지는 `data/posters/영화번호.jpg` 또는 `영화제목.png`(jpg/jpeg/png/webp)로 넣으면 쓰이고, 없으면 장르별 포스터를 그린다.
- 처음 실행(파일 없음)이면 샘플 영화 3편으로 시작한다. 처음부터 다시 하려면 `data/` 안의 csv를 지우면 된다.
- 다른 폴더를 쓰려면 `java -Dcinema.data=폴더 ...`.

## 5. 다른 파트와의 연결

| 파트 | 연결 지점 | 그 파트 코드 수정 |
|---|---|---|
| A (movie) | `MovieService`의 add/find/get 메서드로 저장·복원 | 없음 |
| B (reservation) | `ReservationManager(SeatManager, Clock, Duration)` 생성자, `reserve`/`cancel`, `ReservationService` 상속 | 없음 |
| C (pricing) | 티켓 종류 이름(`getType()`)으로 저장, `AdultTicket`/`YouthTicket`으로 복원, `DiscountPolicy` 구현(`GradeDiscountPolicy`), `PriceService`·`PaymentService` 사용 | 없음 (티켓 종류가 늘면 `ReservationCsvStore.ticketOf`에 추가) |
| 웹 (app) | `CinemaApplication`의 `members`·`movies`·`sessions`·`nextMovie`·`nextScreen`·`handle()`을 사용. 실행은 `CinemaServer`(`run.sh`의 실행 클래스만 변경) | 없음 |

## 6. 웹 화면 (D가 만든 화면)

| 주소 | 화면 |
|---|---|
| `/` | 홈: 대표 영화 포스터, 상영작 포스터 목록과 상영 시간, 멤버십 혜택(등급별 할인·적립, 포인트 규칙) |
| `/login` | 로그인(아이디 또는 전화번호). 아래에 아이디 찾기 · 비밀번호 찾기 · 회원가입. 예매하다 들어오면 로그인 후 그 영화로 돌아감 |
| `/register` | 회원가입: 아이디(실시간 중복 확인), 비밀번호+확인, 이름, 생년월일(나이·요금 미리 보기), 전화번호. 가입하면 바로 로그인되고 아이디를 크게 보여 줌 |
| `/find-id`, `/find-password` | 아이디 찾기(일부 가림), 비밀번호 재설정 |
| `/seats?id=` | 좌석 선택(로그인 필수). 좌석 지도, 좌석별 성인/청소년·학생 선택, 예상 금액·등급 할인·적립 예정 실시간 계산 |
| `/checkout?r=` | 결제: 10분 타이머, 좌석별 정가/할인/금액, **포인트 사용**(입력·+100·+1,000·최대·초기화, 규칙 안내), 최종 금액, 정가 기준 적립 예정 |
| `/done?r=` | 예매 완료 티켓(결제 금액·사용/적립 포인트), 등급이 오르면 축하 안내 |
| `/mypage` | 등급·포인트 요약, 예매내역(포스터·상태·결제액·포인트), 결제 이어하기, 취소(반환·회수 안내) |
| `/account` | 내 정보: 등급표(할인·적립), 생년월일 등록, 이름·전화번호·비밀번호 변경 |

## 7. 테스트

모두 JUnit 없이 `main`으로 실행. `bash run_tests.sh`에 자동 포함된다.

| 테스트 | 건수 | 내용 |
|---|---:|---|
| `MembershipReservationServiceTest` | 47 | 등급 할인 정책, 포인트 사용 규칙(1,000P·100P 단위·보유 초과·음수), 결제 실패 시 그대로, 정가 기준 적립, 취소 시 반환·회수, 적립분 써 버린 예약 취소 거부, 결제 시간 초과, 부모 타입 사용, 저장 후 다시 켜서 취소 |
| `MemberTest` | 61 | 생성 검증, 비밀번호 해시·변경, 등급 경계(99,999/100,000/300,000), 적립률, 포인트 사용 규칙, 환불·환불 거부, 다음 등급, 복원 |
| `MemberManagerTest` | 22 | ID 발급, 중복 전화번호, 로그인 실패 메시지 동일, 목록 복사본, 전화번호 변경, 복원 시 다음 번호 |
| `DataManagerTest` | 68 | 저장→새 객체로 불러오기(회원·영화·상영·예약 전부), 쉼표·따옴표, 예약 상태·시각·티켓 유지, 재시작 후 취소 시 포인트 환수, 등급 경계 적립 복원, 깨진 줄 건너뛰기, 결제 대기 만료, 다시 저장·불러오기 |
| `AccountPageTest` | 11 | 이름·전화번호·비밀번호 변경과 거부, 재시작 후 유지, 샘플 데이터 중복 없음 |

추가로 실제 서버를 띄워 확인: 가입 → 7건 예매(실버 승급) → 내 정보 화면 → 비밀번호 변경 → **강제 종료(kill -9)** → 재시작 → 새 비밀번호로 로그인, 예약 7건·포인트·등급 유지 → 취소 시 포인트 환수·등급 하락 → 관리자 영화 추가 번호 이어짐.

화면 확인(브라우저): 로그인 안 한 채 좌석 선택 → 로그인 화면 → 회원가입(아이디 중복 안내, 2010년생 → 청소년 요금 안내) → 가입 즉시 로그인·아이디 크게 표시 → 고르던 좌석 화면으로 복귀 → 본인 좌석 청소년 자동 → 결제 화면에서 포인트 1,000P 미만이면 사용 거부 → 실버·3,250P 회원으로 최대 사용(3,200P) → 22,450원 결제, 810P 적립 → 마이페이지 표시 → 서버 재시작 후 취소 시 포인트·누적 결제 원상복구. 아이디 찾기(가린 아이디), 비밀번호 재설정 후 로그인, 전화번호·대문자 아이디 로그인, `/admin`은 기존 화면 그대로.

## 8. 한계 / 앞으로

- 결제 화면의 좌석별 학생 할인 내역은 서버 메모리에만 있다. 결제 중에 서버를 다시 켜면 합계만 보인다(금액은 그대로 정확).
- 회원 탈퇴는 없다 (예약 기록이 회원을 참조하므로 삭제 대신 비활성화 방식이 필요).
- 같은 시각에 여러 프로그램이 같은 `data/` 폴더를 쓰는 경우는 고려하지 않는다 (시연용 단일 서버 기준).
- 비밀번호 찾기는 실제 서비스처럼 문자 인증을 하지 않고 이름·전화번호로 본인 확인한다(시연용).

## 9. README에 넣을 D 파트 내용

> README는 진영(feature/web-integration)·정재(feature/reservation-repository) 브랜치가 크게 고치는 중이라, 충돌을 피하려고 D 내용은 여기에 모아 둔다. 두 브랜치가 develop에 합쳐진 뒤 README의 해당 위치로 옮긴다.

**실행 방법 (5절)**

- IntelliJ에서는 `com.cinema.app.CinemaServer`의 `main`을 실행한다(`run.sh`도 이 클래스를 실행). 데이터는 프로젝트의 `data/` 폴더에 저장된다.
- 영화의 상영 시간을 누르면 먼저 로그인 화면이 나온다. 아래 "회원가입"에서 아이디(영문으로 시작, 영문·숫자 4~16자)·비밀번호·이름·생년월일·전화번호를 입력하면 바로 로그인되고, 다음부터는 **아이디 또는 전화번호**로 로그인한다. 아이디 찾기·비밀번호 찾기도 로그인 화면에 있다.
- 좌석 선택(최대 8석, 처음 고른 좌석이 본인 좌석이며 생년월일로 청소년/성인 요금 자동 적용) → 결제 화면에서 등급 할인 확인·포인트 사용 → 예매 완료 → 마이페이지에서 취소 순서로 시연한다. 포스터는 장르별로 자동으로 그려지고, `data/posters/영화번호.jpg`(또는 `영화제목.png`)를 넣으면 그 이미지를 쓴다.
- 서버는 `localhost`에서만 접속된다. 회원·영화·상영·예약은 `data/` 폴더에 CSV로 저장되어 서버를 다시 켜도 유지된다(처음 실행이면 샘플 영화로 시작, 초기화하려면 `data/` 안의 csv 삭제).
- 마이페이지의 "내 정보 · 등급 · 포인트"(`/account`)에서 등급 진행 상황, 사용 가능 포인트를 보고 이름·전화번호·비밀번호를 바꿀 수 있다.

**객체지향 설계 개선 — D 파트 (7절)**

| 초기 설계 | 최종 구현 | 변경 이유 |
|---|---|---|
| `DataManager`가 모든 데이터를 직접 저장 | 회원만 직접 저장하고, 나머지는 `CsvStore` 인터페이스 구현체(`MovieCsvStore`, `ReservationCsvStore`)를 `addStore()`로 꽂음 | 저장할 대상이 늘어나도 `DataManager`를 고치지 않는다(OCP). `DataManager`는 무엇을 저장하는지 몰라도 된다(다형성). |
| 예약 복원용 메서드를 B 클래스에 추가 | 저장된 예약을 B의 공개 메서드(`reserve` → `completePayment`/`cancel`)로 시간 순서대로 재생 | 다른 파트 코드를 고치지 않아 충돌이 없고, 좌석 중복 검사 같은 B의 규칙도 복원 때 그대로 지켜진다. |
| 예약 시각은 복원하면 현재 시각이 됨 | `ReservationManager`에 주입하는 `Clock`을 `ReplayClock`으로 두고 복원 중에는 원래 예약 시각에 멈춤 | 결제 대기 10분 제한이 원래 예약 시각 기준으로 계속 적용된다. |
| 적립 포인트 기록이 `ReservationService` 안에만 있어 저장 불가 | `MembershipReservationService extends ReservationService`가 `completePayment()`·`cancel()`을 오버라이딩하고 `checkout()`(포인트 사용 결제)을 추가 | 상속·오버라이딩으로 B 코드를 고치지 않고 포인트 사용·정가 기준 적립·취소 시 반환/회수를 덧붙였다. 부모 타입으로 써도 같은 규칙이 적용된다(동적 바인딩). |
| 종료할 때 한 번 저장 | `SavingHandler`가 웹 처리기를 감싸 POST마다 저장 + 종료 훅 | IDE 정지 버튼처럼 강제 종료돼도 마지막 상태가 남는다. 웹 코드는 저장을 몰라도 된다(데코레이터). |
| 등급은 적립률만 다름 | 등급별 예매 할인(일반 0%·실버 5%·골드 10%)을 `GradeDiscountPolicy implements DiscountPolicy`로 추가 | C의 `PriceService`에 그대로 꽂힌다. 학생 할인 정책을 안에 감싸(데코레이터) 학생 할인 후 남은 금액에 등급 할인을 적용한다. |
| ID 자동 발급(`U001`) | 아이디 직접 입력(중복 확인, 대소문자 무시) + 전화번호 로그인, 아이디 찾기·비밀번호 재설정 | 가입 후 무엇으로 로그인할지 헷갈리는 문제를 없앴다. 기존 `U001` 회원도 그대로 로그인된다. |
| 티켓 종류를 사용자가 고름 | 가입 때 생년월일을 받아 본인 좌석은 만 19세 기준으로 청소년/성인 자동 결정(서버에서 강제) | 화면 값을 고쳐 보내도 본인 요금을 바꿀 수 없다. |

**기능 테스트 결과 — D 파트 (8절)**

| 기능 | 예상 결과 | 실제 결과 | 근거 |
|---|---|---|---|
| 등급·포인트 규칙 | 누적 10만 원 실버(3%), 30만 원 골드(5%), 적립은 결제 시점 등급 기준, 포인트는 1,000P 이상 100P 단위로 사용 | 예상과 같음 | `MemberTest` |
| 회원 관리 | ID 자동 발급(실패한 가입은 번호 미사용), 중복 전화번호 거부, 로그인 실패 메시지가 ID·비밀번호를 구분하지 않음 | 예상과 같음 | `MemberManagerTest` |
| 데이터 저장 | 서버를 강제 종료(kill -9)했다 켜도 회원·영화·상영·예약(상태·예약 시각)·포인트·등급이 유지되고, 다시 켠 뒤 취소해도 포인트가 정확히 환수된다 | 예상과 같음 | `DataManagerTest`, 웹 확인 |
| 내 정보 화면 | 등급 진행, 사용 가능 포인트 표시, 이름·전화번호·비밀번호 변경(중복 번호·확인 불일치·현재 비밀번호 오류 거부) | 예상과 같음 | `AccountPageTest`, 웹 확인 |
| 로그인 먼저 | 로그인 안 한 상태로 좌석 선택을 누르면 로그인 화면으로 가고, 로그인·가입 후 고르던 영화로 돌아온다. 외부 주소로 돌려보내기는 막힌다 | 예상과 같음 | 웹 확인 |
| 등급 할인·나이 요금 | 실버 회원 청소년(본인)+성인 = 11,400 + 14,250 = 25,650원, 생년월일 2010년생은 청소년 요금 자동 | 예상과 같음 | `MembershipReservationServiceTest`, 웹 확인 |
| 포인트 사용 결제 | 1,000P 미만·100P 단위 아님·보유 초과는 거부, 3,200P 사용 시 22,450원 결제, 적립은 정가 27,000원 × 3% = 810P, 결제 실패 시 포인트 그대로 | 예상과 같음 | `MembershipReservationServiceTest`, 웹 확인 |
| 포인트 사용 후 취소 | 사용한 포인트는 돌려받고 적립 포인트·누적 결제는 회수, 다시 켠 뒤 취소해도 같다 | 예상과 같음 | `MembershipReservationServiceTest`, 웹 확인 |

D 파트 자동 테스트: `MemberTest` 61건, `MemberManagerTest` 22건, `DataManagerTest` 68건, `MembershipReservationServiceTest` 47건, `AccountPageTest` 11건, 모두 통과.

**프로젝트 구조**: `app/`에 실행 클래스 `CinemaServer`와 회원·예매 화면(`SiteHandler`, `AuthPages`, `BookingPages`, `MyPage`, `AccountPage`, `WebUi`, `Posters`), `repository/`에 `MembershipReservationService`·CSV 저장(`CinemaStorage`, `CsvStore`, `MovieCsvStore`, `ReservationCsvStore`, `CsvUtil`).
