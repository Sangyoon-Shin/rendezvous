# Tasks: 모임 시간 조율 (W-5)

`BE/` = `backend/src/main/java/com/example/meetpoint/`, `BT/` = `backend/src/test/java/com/example/meetpoint/`, `BR/` = `backend/src/main/resources/`, `FE/` = `frontend/src/`

## Phase 1: Setup

- [x] T001 `BR/db/migration/V16__meeting_schedule.sql` — data-model.md `meeting.schedule_mode` · `candidate_dates` · `time_date` · `time_start_min` · `time_end_min` · `time_confirmed_at`, `participant.availability` · `availability_at` · `attendance` · `attendance_at` 와 CHECK 제약 (MR 직전 번호 다시 확인)
- [x] T002 `BE/common/security/RateLimiter.java` `SCHEDULE_WRITE`(시간당 120 [가설], R9)

## Phase 2: Foundational (모든 이야기 공통)

- [x] T003 [P] `BE/schedule/Availability.java` — 날짜별 `RANGES` · `ALL_DAY` · `NONE` 값 객체, 검증(후보 날짜 · 30분 · 0 ≤ 시작 < 끝 ≤ 1440 · 합친 뒤 구간 1 ~ 6), 겹침 · 맞닿음 합치기, JSON ↔ 객체 (R4, data-model `participant.availability`)
- [x] T004 [P] `BE/schedule/ScheduleCalculator.java` — grid · allAvailable · best · 표 범위 (R5, FR-015 ~ FR-020)
- [x] T005 [P] `BT/schedule/ScheduleCalculatorTest.java`(검증 · 합치기 · JSON 포함) — 합치기, 잘못된 값, 칸 경계(19:15 ~ 21:00 은 19:00 칸 불가), 종일은 범위를 넓히지 않음, 전원 = 참여자 전원, 상위 3개 순서
- [x] T006 `BE/meeting/MeetingRepository.java` — `Meeting` 레코드에 일정 칸, 읽기 질의에 칸 추가
- [x] T007 `BE/meeting/MeetingService.java` — 권한 메서드 공개(`meetingFor`, `requireHost`, `isHost`, `requireEditable`, `myParticipant`) (R1)
- [x] T008 `BE/schedule/ScheduleRepository.java` — 일정 칸 읽기 · 쓰기, 참여자 응답 · 참석 일괄 읽기, 날짜 키 일괄 제거, 응답 · 참석 일괄 비우기
- [x] T009 `BE/schedule/ScheduleDtos.java` — 요청(`ScheduleRequest`, `AvailabilityRequest`, `ConfirmTimeRequest`, `AttendanceRequest`), `ScheduleView`, `ApplyResult`(applied · confirmation) (contracts 2 ~ 6)

## Phase 3: US1 방식 · 후보 (P1)

- [x] T010 `BE/meeting/MeetingDtos.java` `CreateMeetingRequest.schedule`(선택), `MeetingService.create` 가 검증 후 저장 (contracts 1, R8)
- [x] T011 `BE/schedule/ScheduleService.java` — `view`, `update`(방식 · 후보 · 방장 시간, 날짜 지울 때 응답 정리, 방식 바꿀 때 정리, R7 확인) + `ScheduleController` GET · PUT `/api/meetings/{share}/schedule`
- [x] T012 날짜 범위 · 지운 날짜 응답 정리 · 확인 필요 응답 · HOST → POLL 첫 후보 — 별도 단위 테스트 대신 `BT/member/ScheduleFlowTest.java`(실제 HTTP)에서 확인. 검증 규칙은 `BE/schedule/ScheduleRules.java` 로 분리

## Phase 4: US2 · US3 가능 시간 · 히트맵 (P1) — MVP

- [x] T013 `ScheduleService.saveAvailability` + PUT `/api/participants/{id}/availability` (본인 · 주최자가 넣은 참여자, 확정 뒤 · 지난 날짜 거부, 로그는 id · 구간 개수만 FR-034)
- [x] T014 [P] `FE/utils/schedule.js` + `frontend/tests/schedule.test.js` — 분 ↔ "HH:mm", 구간 합치기, 날짜 표시("12/13(토)")
- [x] T015 `FE/api/scheduleApi.js`
- [x] T016 `FE/components/schedule/ScheduleSetup.vue` + `FE/views/MeetingCreateView.vue` 끼우기 (기본 함께 정하기, 날짜 고르기, 방장 시간)
- [x] T017 `FE/components/schedule/AvailabilityForm.vue` (날짜 × 30분 칸 드래그로 칠하기, 날짜별 종일 · 안 됨 — 12-15 드롭다운에서 변경)
- [x] T018 `FE/components/schedule/AvailabilityHeatmap.vue` (칸 진하기, 칸 누르면 이름, 모두 가능 · 상위 3, 응답 현황)
- [x] T019 `FE/views/MeetingView.vue` — 일정 패널 끼우기(조건 아래 · 장소 추천 위), 자동 갱신에 일정 다시 받기 (R6)

## Phase 5: US4 시간 확정 (P1)

- [x] T020 `ScheduleService.confirmTime` · `unconfirmTime` + POST · DELETE `/schedule/confirmation` (같은 날짜 연속 칸, 안 되는 사람 확인 R7)
- [x] T021 `MeetingService.recommend` 앞 확인(방식 있음 · 미확정 → 409, FR-025), `MeetingView.schedule` 요약 (R10)
- [x] T022 (`FE/components/schedule/SchedulePanel.vue` 안에 둠) `TimeConfirm` (히트맵에서 범위 고르기 · 확인 대화상자 · 취소), 추천 버튼 막힘 안내

## Phase 6: US5 참석 표시 (P2)

- [x] T023 `ScheduleService.saveAttendance` + PUT `/api/participants/{id}/attendance`, HOST 시간 바꾸면 참석 초기화
- [x] T024 (`SchedulePanel.vue` 안에 둠) 참석 표시 버튼 · 인원

## Phase 7: US6 약속 보기 (P2)

- [x] T025 `FE/components/schedule/AppointmentSummary.vue` 맨 위 요약
- [x] T026 `BE/member/MemberRepository.java` · `MemberDtos.MyMeetingView` `timeDate` · `timeStart`, `FE/views/MyMeetingsView.vue` 표시 (FR-031)

## Phase 8: Polish

- [x] T027 `BT/member/ScheduleFlowTest.java`(member 패키지의 ApiClient · LocalDb 재사용) (로컬 DB, 개발용 로그인): 함께 정하기 전체 흐름 · 비회원 응답 · 추천 막힘 · 방장이 정하기 · 예전 모임 그대로 (SC-001 · SC-003 · SC-007)
- [x] T028 전체 테스트 `--rerun` (실패 0 · 건너뜀 0), 프론트 빌드 · `node --test`
- [x] T029 브라우저 확인 — 결과는 WORKLOG 12-15 항목 (2절 통과, 3절 · 휴대폰 1분 시연 미확인)
- [x] T030 `docs/stage1-decisions.md` D-79 · D-80, WBS · PROGRESS · WORKLOG, ARCHITECTURE 한 줄

## 의존 순서

Setup → Foundational → US1 → US2 · US3(MVP) → US4 → US5 · US6 → Polish. US5 · US6 은 서로 독립. W-8 은 US4(확정 시간)에 기대므로 Phase 5 가 끝나면 시작할 수 있다.
