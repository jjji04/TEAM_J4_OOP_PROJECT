# 최종 UML 클래스 다이어그램

최종 소스 코드를 기준으로 그린 파트별 클래스 다이어그램이다. 그림에 쓴 클래스의 종류·패키지·필드·메서드와 상속·구현 관계 209개 항목은 소스 코드와 자동으로 대조했고 모두 일치한다.

| 파일 | 중심 클래스 (그림에는 관계를 보여 주기 위해 다른 파트 클래스도 함께 나온다) |
|---|---|
| `uml_A.png` | A — `Movie`, `Theater`, `Screening`, `MovieService` |
| `uml_A2.png` | A — 웹과 예약 연결: `CinemaApplication`, `WebReservationAdapter` |
| `uml_B1a.png` | B — 예약 데이터: `Reservation`, `Seat`, `ReservationStatus` |
| `uml_B1b.png` | B — 예약 규칙과 저장소: `ReservationManager`, `SeatManager`, `InMemoryReservationRepository` |
| `uml_B2.png` | B — 서비스 계층: `ReservationService` |
| `uml_C.png` | C — 요금과 결제: `AdultTicket`, `YouthTicket`, `NoDiscountPolicy`, `PriceService`, `PaymentService` |
| `uml_D1.png` | D — 회원·등급·할인: `Member`, `MembershipGrade`, `MemberManager`, `GradeDiscountPolicy` |
| `uml_D2a.png` | D — 저장·복원: `DataManager`, `MovieCsvStore`, `ReservationCsvStore`, `ReplayClock` |
| `uml_D2b.png` | D — 포인트 결제: `MembershipReservationService` |
| `uml_D3.png` | D — 웹 연결: `CinemaServer`, `SavingHandler`, `SiteHandler` |

`.dot` 파일은 그림의 원본이다. Graphviz로 `dot -Tpng uml_C.dot -o uml_C.png`처럼 다시 그릴 수 있고, 글꼴은 `Malgun Gothic`으로 지정되어 있어 없는 환경에서는 `.dot`의 `fontname`을 바꿔서 그린다.
