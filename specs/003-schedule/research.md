# Research: 모임 시간 조율 (W-5)

spec 의 결정을 구현 방법으로 옮길 때 고른 것과 이유. 각 항목은 결정 · 이유 · 검토한 대안 순서다.

## R1. 패키지 — 새 `schedule` 패키지, 권한은 `MeetingService` 를 통해

- **결정**: `com.example.meetpoint.schedule` 에 `ScheduleController` · `ScheduleService` · `ScheduleRepository` · `ScheduleDtos` · `ScheduleCalculator`(순수 계산)를 둔다. 방장 · 본인 · "주최자가 넣은 참여자" 판단은 `MeetingService` 의 기존 규칙을 public 메서드(`meetingFor`, `requireHost`, `requireEditable`, `myParticipant`, `isHost`)로 열어 재사용한다. W-7 의 `ConditionService` 가 `requireSelf` 를 쓰는 것과 같은 방식이다.
- **이유**: `MeetingService` 가 이미 760줄이고, 기술스택 확정안의 패키지 구성(`schedule ★`)과 맞다. 권한 규칙을 두 곳에 쓰면 어긋나기 쉽다(001-member R5).
- **대안**: `MeetingService` 안에 추가 — 파일이 1,000줄을 넘고 W-7 · W-8 과 같은 파일을 계속 고치게 된다.

## R2. 저장 — 테이블을 새로 만들지 않고 `meeting` · `participant` 에 칸을 더한다

- **결정**: Flyway `V16__meeting_schedule.sql`(MR 직전 master 마지막 번호 다음으로 맞춤).
  - `meeting`: `schedule_mode`(NULL · `POLL` · `HOST`), `candidate_dates DATE[]`, `time_date DATE`, `time_start_min SMALLINT`, `time_end_min SMALLINT`, `time_confirmed_at TIMESTAMPTZ`
  - `participant`: `availability JSONB`(날짜별 응답), `availability_at TIMESTAMPTZ`, `attendance VARCHAR(3)`(`YES` · `NO`), `attendance_at TIMESTAMPTZ`
- **이유**: 응답 · 표시는 참여자 하나에 하나, 후보 · 확정 시간은 모임 하나에 하나라 1:1 칸으로 충분하다. 참여자 · 모임을 지우면 함께 사라져 FR-034 를 따로 구현할 필요가 없다. 겹침 계산은 어차피 Java 에서 한다(R4). 헌법 VII(단순하게).
- **대안**: `meeting_candidate_date` · `availability_day` · `availability_range` 정규화 테이블 3개 — 질의로 겹침을 셀 일이 없어 조인만 늘어난다. 날짜를 지울 때 응답 정리도 JSON 쪽이 한 번의 갱신으로 끝난다.
- **주의**: `participant.version` 은 추천 입력(출발지 · 이동 조건)이 바뀔 때만 올린다(14.3 stale 판정). 가능 시간 · 참석 표시는 추천 입력이 아니므로 올리지 않는다.

## R3. 시각 표현 — 날짜(DATE) + 자정부터의 분(0 ~ 1440)

- **결정**: 저장은 `DATE` + 분 정수(30의 배수, 끝은 1440 = 24:00 허용). API 는 `"2026-12-13"` 과 `"18:00"` / `"24:00"` 문자열. "오늘" 판단만 `Asia/Seoul` 시계로 한다.
- **이유**: 약속은 한국 안의 벽시계 시각이라 시간대 변환이 필요 없다. 24:00 을 `LocalTime` 으로 표현할 수 없는 문제를 피한다. 30분 칸 계산이 정수 나눗셈으로 끝난다.
- **대안**: `TIMESTAMPTZ` 시작 · 끝 — 자정 끝(24:00)과 날짜 경계 처리가 번거롭고, 같은 날 안 규칙(FR-009)을 따로 검사해야 한다.

## R4. 가능 시간 JSON 모양과 검증

- **결정**: `participant.availability` =
  ```json
  { "2026-12-13": { "type": "RANGES", "ranges": [[1080, 1320]] },
    "2026-12-14": { "type": "ALL_DAY" },
    "2026-12-15": { "type": "NONE" } }
  ```
  키가 없는 후보 날짜 = "응답 안 함". `availability` 자체가 NULL = 이 참여자는 아직 응답 안 함. 서버가 저장 전에: 후보 날짜인지, 30분 배수 · 0 ≤ 시작 < 끝 ≤ 1440 인지, 구간 (합친 뒤) 1 ~ 6개 [가설]인지 확인하고, 겹치거나 맞닿은 구간을 합친다(FR-010).
- **이유**: W-7.2 Agent 가 "토요일 6시 이후" → `{"type":"RANGES","ranges":[[1080,1440]]}` 로 바로 만들 수 있는 모양이다. 서버 검증이 하나의 함수로 끝난다.
- **대안**: 30분 칸 비트맵 — 화면 입력(구간)과 모양이 달라 변환이 양쪽에 생긴다.

## R5. 겹침 계산 — `ScheduleCalculator` 순수 함수

- **결정**: 입력(후보 날짜, 참여자별 응답, 전체 참여자 목록) → 출력(표 세로 범위, 날짜 × 칸별 가능 · 불가 · 미응답 참여자 id, "모두 가능" 묶음, 상위 3개 묶음).
  - 칸 가능 = 그 칸 30분 전체가 참여자 구간 안(FR-015). `ALL_DAY` 는 모든 칸 가능, `NONE` 은 모두 불가, 날짜 키 없음 · 응답 없음은 미응답.
  - 표 범위 = `RANGES` 구간의 최소 시작 ~ 최대 끝, 없으면 600 ~ 1320(10:00 ~ 22:00 [가설]) (FR-017).
  - "모두 가능" = 가능 인원 == 전체 참여자 수(응답 인원이 아님, FR-019). 같은 날짜 연속 칸을 묶는다.
  - 상위 묶음 = 같은 가능 인원(≥ 1)의 같은 날짜 연속 칸을 묶고, 인원 많은 순 → 길이 긴 순 → 이른 날짜 · 시각 순, 3개(FR-020).
- **이유**: DB · 웹 없이 단위 테스트로 SC-002(화면 숫자 = 저장된 응답)를 여러 응답 조합으로 검증할 수 있다. W-7.2 Tool 도 같은 함수를 쓴다.
- **확인할 것**: 상윤 원본 `domain/meeting.py` 의 규칙(칸 크기, 전원 기준이 "응답자 전원"인지 "참여자 전원"인지, 순위 규칙)과 다르면 MR 리뷰에서 맞춘다. 원본은 이 PC 에 없다.

## R6. 화면 숫자 갱신 — 기존 모임 화면의 자동 갱신을 그대로

- **결정**: 일정 정보는 `GET /api/meetings/{share}/schedule` 한 번으로 받고, 모임 화면이 이미 하는 주기적 갱신(D-57 "자동 갱신") 때 같이 다시 받는다. 저장 응답은 새 일정 보기 전체를 돌려줘 저장 직후 화면이 바로 맞는다.
- **이유**: 실시간 push(WebSocket · SSE)는 확정 스택 밖이고(헌법 VII), 몇 명짜리 모임이라 몇 초 늦어도 된다.
- **대안**: SSE — 배포(W-9.1) 프록시 설정까지 늘어난다.

## R7. 되돌리기 어려운 변경의 확인 — 저장하지 않고 "확인 필요"를 돌려준다

- **결정**: 응답이 지워지는 후보 날짜 변경, 응답을 버리는 방식 변경, 안 되는 사람이 있는 시간 확정은 `confirm: true` 없이 오면 **저장하지 않고** `200 { "applied": false, "confirmation": { "kind", "droppedResponses", "unavailableNicknames" } }` 를 돌려준다. 화면이 내용을 보여 확인받은 뒤 같은 요청을 `confirm: true` 로 다시 보낸다.
- **이유**: 서버가 실제 개수 · 이름을 계산하므로 화면과 어긋나지 않고, API 만 쓰는 쪽(W-7.2)도 같은 안전장치를 거친다. 기존 `ErrorResponse` 에는 추가 정보 칸이 없어서 오류(409)로 보내면 형식을 바꿔야 한다.
- **대안**: 409 + 오류 형식에 `details` 추가 — 모든 오류 응답 형식이 바뀐다. 화면에서만 확인 — 서버가 모르는 사이 응답이 지워질 수 있다.

## R8. 장소 추천 막기 · 기존 모임 호환

- **결정**: `MeetingService.recommend` 앞에서 `schedule_mode != NULL && time_date == NULL` 이면 `409 TIME_NOT_CONFIRMED` "먼저 시간을 정해 주세요"(FR-025). `CreateMeetingRequest.schedule` 이 없으면 방식 NULL(예전 흐름)로 만든다. 화면은 새 모임을 만들 때 항상 방식을 보낸다(기본 `POLL`).
- **이유**: 기존 테스트 192개와 예전 모임이 그대로 동작한다(SC-001 · SC-007). 빠른 추천은 이 경로를 타지 않는다.

## R9. 요청 제한

- **결정**: `RateLimiter.Action.SCHEDULE_WRITE` 시간당 120회 [가설] — 방식 · 후보 저장, 가능 시간 · 참석 저장, 확정 · 취소에 공통. 읽기는 제한하지 않는다(모임 조회와 같음).
- **이유**: 칸을 여러 번 고쳐 저장하는 사용 패턴을 막지 않으면서 자동화 남용은 막는다(D-63 과 같은 방식).

## R10. 약속 요약 · 내 모임

- **결정**: `MeetingView` 에 `schedule` 요약(`mode`, `confirmedTime`)을 더해 맨 위 약속 요약(FR-030)과 추천 버튼 상태를 그린다. 자세한 히트맵은 R6 의 별도 조회. `MyMeetingView` 에 `timeDate` · `timeStart` 를 더한다(FR-031).
- **이유**: 모임 화면 첫 그리기에 필요한 것만 기존 응답에 싣고, 큰 히트맵은 "함께 정하기" 모임에서만 받는다.

## R11. 화면 구성

- **결정**: `frontend/src/components/schedule/` 에 `ScheduleSetup`(방식 · 후보 날짜 · 방장 시간, 모임 만들기와 모임 화면 공용), `AvailabilityForm`(날짜별 종일 · 안 됨 · 구간), `AvailabilityHeatmap`(표 · 칸 누르면 이름 · 방장 범위 고르기), `SchedulePanel`(모임 화면 칸: 모두 가능 · 상위 3개 · 확정 · 취소 · 참석 표시 · 방식 바꾸기 — 구현 때 확정 · 참석 컴포넌트를 여기로 합침), `AppointmentSummary`(맨 위 요약). 시각 문자열 변환 · 구간 합치기 · 칸 범위 계산은 `src/utils/schedule.js` 에 두고 `node --test` 로 시험한다. 새 UI 라이브러리는 쓰지 않는다(D-12 · D-26, `components/base`).
- **이유**: `MeetingView.vue` 가 이미 838줄이고 W-7 도 이 파일을 고친다. 컴포넌트로 빼서 `MeetingView.vue` 변경을 끼워 넣기 몇 줄로 줄이면 충돌이 적다(WBS 3-4).

## R12. 결정 기록

- **결정**: 구현 MR 에서 `docs/stage1-decisions.md` 에 D-79(시간 정하는 방식 두 가지 · 날짜별 구간 입력, 사용자 결정 12-11), D-80([가설] 값: 후보 14개 · 60일 · 구간 6개 · 기본 표 10:00 ~ 22:00 · 요청 120/시간)을 추가한다. D-77 은 W-7.1 이 썼다.
