# Tasks: 귀가 마감 · 늦어도 출발 시각 · 일정 보기 (006-departure-time)

**Input**: [plan.md](plan.md), [research.md](research.md), [data-model.md](data-model.md), [contracts/api.md](contracts/api.md)

`BE` = `backend/src/main/java/com/example/meetpoint`, `FE` = `frontend/src`. [P] = 다른 파일이라 같이 해도 됨.

## Phase 1: 기반

- [x] T001 `V17__participant_home_by.sql` — `participant.home_by_min` · `home_by_at` + CHECK 2개
- [x] T002 [P] `BE/departure/DepartureCalculator.java` — 순수 계산(research R4), 시각 표시 `Clock(time, dayOffset)`, 추천 결과에 `timing` 붙이기
- [x] T003 [P] `BE/departure/DepartureCalculatorTest.java` — 기본 · LATE · 자정 넘김 · 마감 다음 날 · 마감이 약속보다 이름 · 반올림 · 카드 붙이기(SC-002)
- [x] T004 `BE/recommendation/dto/RecommendationResult.java` — `ParticipantTravel.timing`, `Card.homeLateCount` (기존 생성자 유지, null 이면 안 나감)

## Phase 2: US1 귀가 마감 (P1)

- [x] T005 `BE/departure/DepartureRepository.java` — 귀가 마감 읽기(참여자 · 모임) · 쓰기
- [x] T006 `BE/departure/DepartureService.saveHomeBy` + `DepartureController PUT /api/participants/{id}/home-by` — `MeetingService.editable` 권한, `RateLimiter.HOME_BY_WRITE`, 30분 단위 검증
- [x] T007 [P] `FE/api/departureApi.js`, `FE/components/departure/HomeByField.vue` — 참여자 칸에서 본인 · 방장이 추가한 사람의 귀가 마감 입력

## Phase 3: US2 모임 화면 (P1)

- [x] T008 `BE/departure/TravelTimes.java` — 메모리의 확정 추천 결과 → 카카오 경로 1회 + 메모리 캐시 30분 → (추정 모드) 추천 기록 추정값. 저장 안 함(R1)
- [x] T009 `DepartureService.departures` + `GET /api/meetings/{share}/departures` — 참여자 · 방장만, `ready` · `reason`, 본인 줄 먼저, 경로 조회 때만 `DEPARTURE_ROUTE`
- [x] T010 [P] `FE/utils/departure.js` + `FE/components/departure/DeparturePanel.vue` — 사람별 줄, LATE 강조, "평소 이동 시간 기준"
- [x] T011 `FE/views/MeetingView.vue` — 약속 요약 아래 `DeparturePanel`, 참여자 목록에 `HomeByField` (끼워 넣기)

## Phase 4: US3 추천 카드 (P2)

- [x] T012 `BE/meeting/MeetingService.recommendation` — 확정 시간이 있고 조회자가 구성원이면 카드에 `timing` · `homeLateCount` (순위 그대로)
- [x] T013 [P] `FE/components/prototype/ResultCard.vue` — 카드 요약 "귀가 마감 못 지키는 사람 N명", 각자 이동 줄에 출발 · 도착

## Phase 5: US4 내 모임 (P2)

- [x] T014 `BE/member/*` — `MyMeetingView.timeEnd`
- [x] T015 [P] `FE/views/MyMeetingsView.vue` + `utils/departure.js` — 다가오는 / 정하는 중 / 지난(접힘), 정렬

## Phase 6: 마무리

- [x] T016 `member/DepartureFlowTest.java` — 귀가 마감 권한(SC-005) · 검증, departures `NO_TIME` · `NO_PLACE` · ready, 방문자 403, `TravelTimes` 캐시(두 번째 조회 호출 0), 추천 카드 붙이기
- [x] T017 [P] `FE tests/departure.test.js` — 시각 표시 · 내 모임 나눔 · 정렬
- [x] T018 전체 테스트(`--rerun`, 실패 0 · 건너뜀 0) · 빌드
- [x] T019 브라우저 확인(quickstart 2 ~ 5)
- [x] T020 기록 — D-81 · D-82, WBS · PROGRESS · WORKLOG

## 추가 (12-15, 사용자 요청)

- [x] T021 장소 확정 뒤 참여자가 바뀌면 알림 — 서버가 확정한 추천의 입력 스냅샷(참여자 id · version)과 지금 참여자를 비교해 `decision.confirmed.changedSince {joined, changed, left}` 를 준다(이름만). 모임 화면 "만날 곳" 아래 경고, 방장에게는 "다시 추천받기" 버튼. 확정 장소는 자동으로 풀지 않는다. `MeetingDbTest` 1개 추가

## 구현 메모 (12-15)

- T007 귀가 마감 입력은 참여자 목록이 아니라 `DeparturePanel` 안에 두었다(입력과 결과를 한곳에). 모임 응답(`ParticipantView`)에 칸을 더하지 않고 departures 응답의 `homeBys` 로 채운다(contracts 4 변경).
- T008 경로 조회는 사람 순서대로 차례로 한다(최대 8명, 캐시 뒤에는 0회). 병렬은 필요할 때.
- T013 카드 요약은 기존 "이동 주의점" 줄에 "귀가 마감 못 지키는 사람 N명: 이름(N분 늦음)"으로 붙였다.
- T016 추천 카드에 붙이는 부분은 HTTP 흐름 대신 `DepartureCalculatorTest`(카드 붙이기)로 확인했다. 실제 추천을 돌리면 카카오 호출이 많아서다.

## 의존

T001 → T005 → T006 → T009. T002 → T004 → T012. T008 → T009 → T011. 화면 작업(T007 · T010 · T013 · T015)은 해당 API 뒤.
