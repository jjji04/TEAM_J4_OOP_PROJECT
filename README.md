# J4 CINEMA — 영화관 좌석 예약 및 요금 관리 시스템

객체지향프로그래밍(B) 팀 프로젝트 (4조) | Java | 콘솔 로직 + 웹 시연 화면

## 1. 프로젝트 개요

- **프로젝트명**: J4 CINEMA
- **개발 목적**: 영화 선택, 좌석 예약, 요금 계산, 결제, 취소까지 영화관 예매 과정을 객체지향 원리(은닉성, 상속성, 다형성, 추상성)로 설계하고 구현한다.
- **주요 기능**
  - 회원 가입, 로그인, 등급과 포인트 적립
  - 영화, 상영관, 상영 회차 등록과 관리 (관리자 화면)
  - 좌석 선택과 예약, 같은 회차·같은 좌석 중복 예약 방지
  - 좌석마다 티켓 종류(성인/청소년)와 학생 할인을 다르게 적용한 요금 계산
  - 예약 후 결제 흐름(결제 대기 → 확정), 결제 대기 10분 자동 만료
  - 예약 취소와 적립 포인트 환수
  - 웹 화면으로 위 기능을 시연

## 2. 팀 구성

| 담당 | 이름 | 패키지 | 실제 담당 기능 |
|---|---|---|---|
| A | 진영 | `movie` | 영화, 상영관, 상영 회차 관리 (원래 담당), 영화·상영관 테스트 |
| | | `app`, `pricing`, `member` | 담당 외 추가 작업: 웹 시연 화면(`CinemaApplication`, `WebReservationAdapter`), 결제 시뮬레이션(`PaymentService`), 포인트 환수(`Member.recordRefund`), 예약 서비스에 좌석별 할인과 환수 반영 |
| B | 정재 | `reservation` | 좌석, 예약, 취소, 결제 흐름, 결제 대기 만료, 예약 서비스(`ReservationService`), 관련 테스트, `run_tests.sh` |
| C | 재민 | `pricing` | 티켓 종류, 요금 계산, 할인 정책 |
| | | 통합 | 영화 코드를 `develop`에 통합하고 컴파일 오류(`Ticket` import)를 수정 |
| D | 종현 | `member` | 회원, 로그인, 등급, 포인트, CSV 저장(`DataManager`) |

> 위 표는 GitHub 커밋 이력을 보고 정리한 것이다. 담당자가 각자 확인해서 실제 구현 범위를 수정한다. 특히 진영의 추가 작업 범위는 본인이 확인한다.

## 3. 개발 환경

- **언어**: Java (JDK 17 이상, `--release 17`로 컴파일. 개발과 확인은 JDK 21 이상에서 진행)
- **개발 도구**: VS Code, Git, GitHub
- **라이브러리**: 없음. 웹 서버는 JDK에 포함된 `com.sun.net.httpserver`를 사용하고, 테스트는 JUnit 없이 `main` 메서드로 직접 실행한다.

## 4. 프로젝트 폴더 구조

```
.
├── run.sh                     웹 시연 실행 스크립트
├── run_tests.sh               전체 컴파일 후 모든 테스트 실행
├── src/main/java/com/cinema/
│   ├── app/                   웹 서버와 화면 (CinemaApplication, WebReservationAdapter)
│   ├── movie/                 Movie, Theater, Screening, MovieService
│   ├── pricing/               Ticket, AdultTicket, YouthTicket, DiscountPolicy, PriceService, PaymentService
│   ├── member/                Member, MembershipGrade, MemberManager, DataManager, CsvUtil
│   └── reservation/           Seat, Reservation, ReservationStatus, SeatManager, ReservationManager, ReservationService, ReservationRepository, InMemoryReservationRepository
├── src/test/java/com/cinema/  테스트와 시연 코드
├── docs/
│   ├── uml/                   초기 UML 설계안
│   ├── planning/              클래스 계획, 협업 규칙, B 파트 설계 문서(RESERVATION_DESIGN.md)
│   └── testing/               테스트 계획과 결과
└── WEB_RUN.md, INTEGRATION.md 웹 실행과 통합 메모
```

## 5. 실행 방법

JDK 17 이상이 설치되어 있어야 하고 `java -version`으로 확인한다.

**웹 시연**

```bash
bash run.sh
```

브라우저에서 http://localhost:8080 에 접속한다. 포트가 겹치면 `PORT=8081 bash run.sh`로 실행하고 http://localhost:8081 에 접속한다.

- 회원가입(전화번호 예: `010-1234-5678`, 비밀번호 4자 이상) 후 발급된 ID(`U001` 등)로 로그인한다.
- 영화와 상영 시간 선택, 좌석 선택, 좌석별 티켓과 학생 여부 선택, 가상 결제, 마이페이지에서 취소 순서로 시연한다.
- 관리자 화면은 `/admin`이고 기본 암호는 시연 전용 `admin1234`다. 환경변수 `CINEMA_ADMIN_PASSWORD`로 바꿀 수 있다.
- 서버는 `localhost`에서만 접속된다. 데이터는 메모리에 저장되어 서버를 다시 켜면 초기화된다.

**테스트**

```bash
bash run_tests.sh
```

전체를 컴파일한 뒤 모든 `*Test`를 실행하고, 하나라도 실패하면 종료 코드 1을 반환한다. 시연용 코드는 컴파일 후 `java -cp <출력폴더> com.cinema.reservation.ReservationDemo`로 실행한다.

## 6. OOP 적용 내용

| 원리 | 적용 클래스와 메서드 | 적용 이유 |
|---|---|---|
| 은닉성 | `Member`: 필드 전부 `private`, `recordPayment()`, `usePoints()`, `recordRefund()`, `matchesPassword()` | 포인트와 누적 결제금액을 메서드로만 바꿀 수 있어 음수 포인트 같은 잘못된 상태를 막는다. 비밀번호는 해시만 보관하고 getter를 두지 않아 `matchesPassword()`로 확인만 가능하다. |
| | `Reservation`: `private final` 필드, 생성자의 리스트 복사, `getSeats()`·`getTickets()`의 `unmodifiableList`, `confirm()`, `cancel()`, `isActive()` | 바깥에서 좌석과 티켓 목록을 바꿔 예약 내용을 몰래 바꾸지 못하게 한다. `setStatus()`가 없어서 상태는 `confirm()`, `cancel()`로만 정해진 순서대로 바뀐다. |
| | `Seat`: `private final` 필드, 불변 객체 | 좌석의 위치 정보가 만들어진 뒤 바뀌지 않게 한다. |
| 상속성 | `Ticket` ← `AdultTicket`, `YouthTicket` (`getBasePrice()`, `getType()` 오버라이딩) | 티켓 종류마다 기본 요금과 이름만 다르고 사용 방식은 같다. 새 티켓 종류는 `Ticket`을 상속해 추가한다. |
| 다형성 | `Reservation.getTickets()`의 `List<Ticket>`, `PriceService.calculatePrice(Ticket)`, `DiscountPolicy.discount(int)` 호출 | 예약과 요금 계산은 어떤 티켓, 어떤 할인 정책이 오든 부모 타입으로 같은 코드를 쓴다. 성인과 청소년 티켓을 섞어 한 번에 예약할 수 있다. |
| 추상성 | `Ticket`(추상 클래스, 추상 메서드 `getBasePrice()`, `getType()`), `DiscountPolicy`(인터페이스, `discount()`), `ReservationRepository`(인터페이스, `save()`, `findById()`, `findAll()`, `nextId()`) | 하위 클래스가 구현할 규약만 정해 두고, 할인 정책과 예약 저장소를 바꿔 끼울 수 있게 한다. `ReservationManager`는 저장소가 메모리인지 파일인지 모르고 인터페이스만 사용한다(`InMemoryReservationRepository`가 구현). |
| 그 외 | `MembershipGrade.calculatePoints()`, `MembershipGrade.of()`, `ReservationStatus` (enum) | 등급별 적립률과 판정 규칙을 enum이 갖고, 예약 상태는 enum으로 한정한다. 회원 유형을 상속 대신 enum으로 처리한 이유는 `Member`의 설계 메모에 적혀 있다. |

**책임 분리(SRP)**: 좌석 ID를 `Seat`으로 바꾸는 일은 `SeatManager`, 좌석 점유와 예약 규칙은 `ReservationManager`, 회원·상영·요금·예약을 이어 주는 일은 `ReservationService`, 웹 요청 처리는 `app` 패키지가 맡는다.

## 7. 객체지향 설계 개선 내용

초기 설계안은 `docs/planning/CLASS_PLAN.md`와 `docs/uml/`에 있다. 구현하면서 바뀐 부분은 다음과 같다. 자세한 근거는 `docs/planning/RESERVATION_DESIGN.md`에 있다.

| 초기 설계 | 최종 구현 | 변경 이유 |
|---|---|---|
| 좌석 객체가 예약 여부를 가질 수 있는 구조 | `Seat`에는 예약 여부를 두지 않고, 유효한 예약을 조회해서 회차별 가용 여부를 계산 | 좌석은 상영관 소속이라 모든 회차가 공유한다. 좌석에 예약 여부를 두면 한 회차의 예약이 다른 회차에도 반영된다. |
| 예약 상태 `RESERVED`, `CANCELLED` | 결제 대기 `PENDING`을 추가해 `PENDING → RESERVED` 또는 `CANCELLED` | 결제 전에 다른 사람이 같은 좌석을 가져가는 문제를 막으려고 실제 예매처럼 좌석을 먼저 잡고 결제로 확정한다. |
| 결제 대기 예약이 좌석을 계속 점유 | 10분 안에 결제하지 않으면 자동 `CANCELLED` | 좌석이 영원히 잠기는 문제를 막는다. 타이머 대신 좌석을 확인할 때 만료된 예약을 먼저 정리한다. |
| `SeatReservation`(좌석-예약 연결 클래스) | 만들지 않고 `Reservation`이 좌석 목록을 직접 보유 | 예약 한 건이 좌석 여러 개를 갖는 것으로 충분하고 중간 클래스는 책임이 없었다. |
| 예약 로직과 연계 로직이 한 곳 | `ReservationManager`(규칙)와 `ReservationService`(파트 연결)로 분리 | 총액 계산, 본인 확인, 포인트 적립, 상영 삭제 보호 같은 파트 간 규칙을 한 곳에 모아 각 클래스의 책임을 줄였다. |
| 호출한 쪽이 총액을 넘김 | `ReservationService`가 `PriceService`로 직접 계산 | 넘겨받은 금액을 믿으면 15,000원 티켓을 1원에 예약할 수 있다. |
| 취소해도 포인트 유지 | 확정된 예약을 취소하면 적립 포인트 환수(`Member.recordRefund`) | 취소한 결제로 포인트가 남는 문제를 막는다. 이미 포인트를 쓴 예약은 취소를 거부한다. |
| 예약 목록을 `ReservationManager`가 직접 보관 | `ReservationRepository` 인터페이스로 분리하고 메모리 구현(`InMemoryReservationRepository`)을 기본으로 사용 | 저장 방식을 바꿀 때(파일, DB) 구현체만 추가하면 되고 `ReservationManager`는 바뀌지 않는다(의존 역전). 기존 생성자는 그대로라 다른 파트 코드는 수정하지 않았다. |
| 환수할 적립 포인트를 `ReservationService`가 메모리 맵에 보관 | 적립 포인트를 `Reservation`에 기록(`getEarnedPoints()`)하고 저장소에 함께 저장 | 서비스 메모리에만 있으면 프로그램을 껐다 켠 뒤 확정된 예약을 취소할 때 환수 기록이 없어 취소가 실패한다. 예약과 함께 저장되는 값으로 옮겼다. |
| 웹이 자체 예약 목록을 관리 | `WebReservationAdapter`가 `ReservationService`, `ReservationManager`를 호출 | 좌석 중복 방지와 상태 관리가 한 곳에서만 이뤄지게 했다. |

| A: 초기 `MovieManager` 후보 | `MovieService`가 영화·상영관·회차 등록 및 충돌 검사 담당 | 객체 자체의 정보와 전체 목록 관리 책임을 분리한다. |
| A: `Theater — Seat` 관계 검토 | `Theater`는 좌석 ID 목록을 보호하고 B의 `SeatManager`와 연계 | 상영관 정보와 예약 처리 책임을 분리한다. |
| A: 웹 요청 처리 한 메서드에 집중 | 요청 경로별 처리 메서드로 분리 | 수정 위치를 쉽게 찾고 기존 서비스에 업무 규칙을 위임한다. |

> C, D 파트는 각 담당자가 추가한다.

## 8. 기능 테스트 결과

`bash run_tests.sh`로 자동 실행한 결과이고, 웹 화면은 서버를 띄워 직접 요청해서 확인했다. (A, C, D 브랜치와 웹을 합친 상태 기준)

| 기능 | 예상 결과 | 실제 결과 | 근거 |
|---|---|---|---|
| 좌석 예약 | 선택한 좌석이 결제 대기(`PENDING`)로 잡히고 다른 회차 좌석은 영향이 없다 | 예상과 같음 | `ReservationManagerTest` |
| 중복 예약 방지 | 같은 회차, 같은 좌석은 거부된다. 일부만 겹쳐도 전체가 거부되고 아무것도 저장되지 않는다 | 예상과 같음. 동시에 두 요청을 보내도 한 명만 성공 | `ReservationManagerTest`, 웹 확인 |
| 다른 회차의 같은 좌석 | 예약된다 | 예상과 같음 | `ReservationManagerTest` |
| 입력 검증 | 없는 좌석, 같은 좌석 두 번 선택, 좌석 수와 티켓 수 불일치, 좌석 없음이 거부된다 | 예상과 같음 | `ReservationManagerTest`, 웹 확인 |
| 여러 좌석·여러 티켓 | 성인과 청소년을 섞어 한 번에 예약되고 좌석 순서대로 티켓이 대응된다 | 예상과 같음 | `ReservationManagerTest` |
| 결제 성공 | `PENDING`이 `RESERVED`가 되고 포인트가 적립된다. 같은 예약을 두 번 결제해도 포인트는 한 번만 쌓인다 | 예상과 같음 | `ReservationServiceTest` |
| 결제 실패 | 예약이 `CANCELLED`가 되고 잡아 둔 좌석이 풀리며 포인트는 늘지 않는다 | 예상과 같음 | `ReservationServiceTest` |
| 결제 대기 만료 | 10분 안에는 좌석이 유지되고, 지나면 자동 취소되어 좌석이 풀린다. 만료된 예약은 결제 확정이 거부되고 확정된 예약은 유지된다 | 예상과 같음 (시계를 조작해서 확인) | `ReservationManagerTest` |
| 예약 저장소 교체 | 저장소 구현을 바꿔도 예약, 취소, 결제, 만료가 동작하고 상태가 바뀔 때마다 저장소에 반영된다. 같은 저장소를 쓰는 새 매니저에서도 점유 좌석과 예약 번호가 유지된다 | 예상과 같음 | `ReservationRepositoryTest` |
| 예약 취소 | 상태만 `CANCELLED`로 바뀌고 기록은 남으며, 좌석이 다시 예약 가능하다. 재취소와 없는 예약 취소는 거부된다 | 예상과 같음 | `ReservationManagerTest`, 웹 확인 |
| 취소 시 포인트 환수 | 확정된 예약을 취소하면 적립 포인트와 누적 결제금액이 되돌아가고, 포인트를 이미 썼다면 취소가 거부된다. 적립 포인트는 예약에 기록되어 서비스를 새로 만들어도(재시작 흉내) 환수된다 | 예상과 같음 | `ReservationServiceTest`, 웹 확인 |
| 요금 계산 | 성인 15,000원, 청소년 12,000원, 학생 할인 10%가 좌석마다 적용된다 (성인 학생 13,500 + 청소년 12,000 = 25,500) | 예상과 같음 | `ReservationServiceTest`, 웹 확인 |
| 본인 예약만 처리 | 다른 회원이 남의 예약을 취소하거나 결제할 수 없다 | 예상과 같음 | `ReservationServiceTest`, 웹 확인 |
| 지난 상영 예약 | 이미 시작한 상영은 거부된다 | 예상과 같음 | `ReservationServiceTest`, 웹 확인 |
| 예약 있는 상영 삭제 | 예약이 남은 상영은 삭제가 거부된다 | 예상과 같음 | `ReservationServiceTest`, 웹 확인 |
| 웹 예약 흐름 | 예약, 결제, 확정, 취소가 B 파트 서비스를 거쳐 동작하고 마이페이지에 `RESERVED`로 표시된다 | 예상과 같음 (수정 전에는 `PENDING`으로 표시되었음, 아래 참고) | `WebReservationAdapterTest`, 웹 확인 |
| 회원 가입·로그인 | 중복 전화번호와 틀린 비밀번호는 거부된다 | 예상과 같음 | 웹 확인 |
| 관리자 기능 | 영화와 상영 등록이 되고, 같은 상영관의 시간 겹침과 틀린 암호는 거부된다 | 예상과 같음 | 웹 확인 |

| A 영화 관리 | 등록·중복 ID·상영 충돌·삭제 보호·시간 복구·종료 시각 | 12건, 통합 후 재검증 예정 | MovieServiceTest || A 상영관 | 좌석 ID 검증 및 목록 보호 | 8건, 통합 후 재검증 예정 | TheaterTest |최신 develop의 기존 자동 테스트 결과: ReservationManagerTest 59건, ReservationRepositoryTest 22건, ReservationServiceTest 50건, WebReservationAdapterTest 19건, 모두 통과. A파트 신규 테스트 20건을 포함하여 최종 통합 후 전체 테스트를 다시 실행한다. 회원 저장(DataManager)은 별도로 포인트 환수를 거친 회원을 저장하고 다시 불러와 포인트, 누적 결제금액, 등급, 로그인, 다음 가입 ID가 그대로 복원되는 것을 확인했다.

**발견하고 수정한 오류**
- `Reservation`이 `com.cinema.ticket.Ticket`을 import했으나 실제 패키지는 `com.cinema.pricing`이라 통합 시 컴파일되지 않았다. import를 수정했다.
- 웹에서 결제를 마친 예약이 `PENDING`으로 표시되었다. 웹이 예약을 자체 관리하고 있었기 때문이며, 웹 어댑터가 `ReservationService`를 거치도록 바꿔 `RESERVED`로 표시된다.
- `run_tests.sh`가 테스트 실패에도 통과로 보고하는 오류가 있었다. 테스트 로직을 일부러 망가뜨려 발견하고 고쳤다.
- 취소해도 적립 포인트가 남던 문제를 `recordRefund`로 해결했다.

**한계**
- 회원 저장(`DataManager`)은 구현되어 있으나 웹과 연결되어 있지 않아, 서버를 끄면 회원과 예약이 사라진다. 예약 저장은 구현하지 않았다.
- 결제는 시뮬레이션이다(`PaymentService`는 금액 검증만 한다).
- 회원 등급은 포인트 적립률에만 쓰이고 요금에는 반영되지 않는다.
- 한 번에 예약할 수 있는 좌석 수에 제한이 없다.
- C, D 파트의 단독 테스트는 아직 없다.


## 9. 생성형 AI 활용

> 이 항목은 팀원별로 작성한다. 아래는 B(정재) 및 A(진영) 파트다.

**B 파트 (정재)**

- **사용 도구**: Claude (Anthropic)
- **활용 수준**: 4단계 (바이브코딩 중심으로 프로그램 대부분을 구현)
- **주요 활용 내용**
  - 설계: 좌석에 예약 여부를 두지 않는 구조, 예약 후 결제 흐름, 서비스 계층 분리에 대한 논의
  - 코드 생성: `SeatManager`, `ReservationManager`, `ReservationService`, 결제 대기 만료
  - 테스트: 테스트 코드와 시연 코드 작성, 실제 컴파일과 실행으로 결과 확인
  - 통합 점검: 팀원 브랜치를 합쳐 컴파일과 웹 실행을 확인
- **주요 프롬프트**
  - "좌석 예약, 중복 예약 방지, 취소를 구현해 줘"
  - "결제 실패 시 좌석 상태 유지, 여러 좌석 여러 티켓 동시 예약이 되는지 확인해 줘"
  - "티켓팅은 결제 후 예약인지 예약 후 결제인지" → 예약 후 결제로 결정
  - "ReservationService를 내 파트로 볼 수 있지 않을까" → 서비스 계층 추가
  - "다 합쳐서 웹으로 구현되는지 확인해 줘"
- **AI가 생성한 코드 중 직접 검토하고 결정한 부분**
  - 결제 순서(예약 후 결제), 취소 방식(삭제 대신 상태 변경), 파트 간 연결 위치(서비스 계층)를 직접 결정했다.
  - 팀원 브랜치와 충돌하는 부분은 이름과 담당 범위를 확인하고 진영의 수정을 받아 `ReservationService` 하나로 맞췄다.
  - 생성된 테스트는 로직을 일부러 망가뜨려 실제로 실패하는지 확인했다.

**A 파트 (진영)**

- 사용 도구: ChatGPT
- 활용 수준: 4단계(바이브코딩 중심, 담당자 확인 후 확정)
- 주요 활용: 영화 관리 설계·코드 생성, 웹 구현, 예약 모듈 통합, 오류 수정 및 테스트.
- 프롬프트 요약: 좌석별 성인·청소년 요금과 학생 할인 적용, 취소 시 포인트 환수, 최신 팀원 코드와 테스트를 보존한 웹 통합, 영화·상영관 테스트 추가 및 웹 요청 처리 분리.
- 검토 및 수정: 기존 예약 서비스를 재사용하도록 웹 어댑터를 연결하고, 최신 팀원 코드를 유지했다. 영화 관리 테스트 12건과 상영관 테스트 8건을 추가하고 숫자가 아닌 ID 오류 메시지를 개선했다.
- 설계 결정: 영화 정보와 상영 회차를 분리하고, 상영관은 좌석 ID를 관리하며, 웹은 기존 서비스에 예약 규칙을 위임하는 구조를 채택했다.

**C, D 파트**

> 각 담당자가 사용 도구, 활용 수준(0~4단계), 주요 프롬프트, 수정 내용을 작성한다.

## 10. 참고 문서

- `docs/planning/RESERVATION_DESIGN.md`: B 파트 설계 문서
- `docs/planning/CLASS_PLAN.md`: 초기 클래스 계획
- `docs/planning/TEAM_WORKFLOW.md`: 브랜치와 PR 규칙
- `docs/testing/TEST_PLAN.md`: 테스트 계획과 결과
- `WEB_RUN.md`, `INTEGRATION.md`: 웹 실행과 통합 메모
