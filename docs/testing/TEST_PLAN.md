# 테스트 계획 (아직 미실행)

| 항목 | 예상 결과 | 상태 |
|---|---|---|
| 영화 등록 및 조회 | 등록한 영화가 목록에 표시됨 | 미실행 |
| 상영회차 선택 | 선택한 영화의 상영 정보 표시 | 미실행 |
| 좌석 예약 | 예약 가능한 좌석 선택 및 저장 | 통과 (ReservationManagerTest) |
| 중복 예약 | 같은 회차·좌석의 중복 예약 방지 | 통과 (ReservationManagerTest) |
| 예약 취소 | 취소한 좌석이 다시 예약 가능 | 통과 (ReservationManagerTest) |
| 결제 실패 | 결제 실패 시 잡아 둔 좌석이 풀리고, 결제 성공 시 확정 | 통과 (ReservationManagerTest) |
| 결제 대기 만료 | 결제 제한 시간(10분)이 지난 예약은 자동 취소되어 좌석이 풀림 | 통과 (ReservationManagerTest) |
| 여러 좌석·여러 티켓 | 성인·청소년 티켓을 섞어 여러 좌석을 한 번에 예약 | 통과 (ReservationManagerTest) |
| 예약-요금-결제-포인트 연계 | 티켓별 요금 합산, 결제 성공 시 포인트 적립, 남의 예약 처리·예약 있는 상영 삭제 거부 | 통과 (ReservationServiceTest) |
| 좌석별 할인·취소 시 포인트 환수 | 좌석마다 다른 할인 적용, 확정 예약 취소 시 적립 포인트 환수, 포인트를 이미 쓴 예약은 취소 거부 | 통과 (ReservationServiceTest) |
| 웹 예약 흐름 | 웹 어댑터로 예약·결제·취소가 B 파트 서비스를 거쳐 동작 | 통과 (WebReservationAdapterTest) |
| 할인 계산 | 정책에 따라 최종 요금 계산 | 미실행 |
| 회원 로그인 | 올바른 계정으로 로그인 | 통과 (MemberManagerTest) |
| 데이터 저장 | 프로그램 재실행 후 저장된 데이터 유지 | 통과 (DataManagerTest, 웹 강제 종료 후 재시작 확인) |
