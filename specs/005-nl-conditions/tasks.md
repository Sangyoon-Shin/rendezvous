# Tasks: "더 하고 싶은 말" Agent — 1단계 (W-7)

`BE/` = `backend/src/main/java/com/example/meetpoint/`, `BT/` = `backend/src/test/java/com/example/meetpoint/`, `FE/` = `frontend/src/`

## Phase 1: Setup

- [x] T001 `application.yml` `app.ai.conditions.*`(model gpt-6-luna(D-77) · timeout 20000 · daily-cap 100 · enabled), `BE/ai/ConditionsProperties.java`, `backend/.env.example` 설명
- [x] T002 `BR/db/migration/V15__participant_suggestion.sql`
- [x] T003 `BE/common/security/RateLimiter.java` `NL_CONDITIONS`(시간당 30)

## Phase 2: US1 · US2 Agent (P1)

- [x] T004 [P] `BT/ai/ConditionAgentTest.java`: 가짜 모델로 구조화 답 · 형식 오류 · 키 없음 · 상한 · 시간 초과, Tool 결과(getMyConditions · searchStation)
- [x] T005 `BE/ai/ConditionTools.java` (R1 · R2)
- [x] T006 `backend/src/main/resources/prompts/conditions.st`
- [x] T007 `BE/ai/ConditionAgent.java` (R6 모델 옵션)
- [x] T008 [P] `BT/meeting/ConditionServiceTest.java`: 검증(범위 · 없는 역 · 없는 목적 → notApplied), 변경 목록 만들기
- [x] T009 `BE/meeting/ConditionService.java` · `ConditionController.java` (preview · apply, 본인 판단, R3 · R4)

## Phase 3: US2 방장 제안

- [x] T010 `MeetingRepository` 제안 저장 · 조회 · 삭제, `MeetingView.suggestions`(방장만), DELETE 제안 (R5)
- [x] T011 [P] `BT/member/ConditionFlowTest.java`: AI 끈 상태로 apply → 본인 조건 변경 · 제안 저장 · 방장만 보임 · 남은 못 씀 · 원문 없음

## Phase 4: 화면

- [x] T012 `FE/api/meetingApi.js` preview · apply · dismiss
- [x] T013 `FE/views/MeetingView.vue`: "더 하고 싶은 말" 칸(참여 후), 처리 중 표시, 미리보기 목록 · 저장 · 취소, 방장 제안 목록(빼고 다시 추천 · 목적 바꾸기 · 닫기)

## Phase 5: Polish

- [x] T014 전체 테스트 `--rerun` (실패 0 · 건너뜀 0)
- [x] T015 실제 GMS(luna)로 예문 10개 정확도 (SC-002), Tool 연쇄 호출 로그 (SC-001)
- [x] T016 `docs/AI.md` 2절, WBS · PROGRESS · WORKLOG · D-77
