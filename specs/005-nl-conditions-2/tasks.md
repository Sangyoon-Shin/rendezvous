# Tasks: "더 하고 싶은 말" Agent — 2단계 (W-7.2)

`BE/` = `backend/src/main/java/com/example/meetpoint/`, `BT/` = `backend/src/test/java/com/example/meetpoint/`, `FE/` = `frontend/src/`

## Phase 1: Agent 문맥 · 출력 (R1 · R2)

- [ ] T001 `BE/ai/ConditionTools.java` `ScheduleContext` · `context()` 시간 블록
- [ ] T002 `BE/ai/ConditionAgent.java` `ConditionPatch` 에 availability · homeBy · clearHomeBy
- [ ] T003 `prompts/conditions.st` 가능 시간 · 귀가 마감 규칙 (오후 해석 · 30분 · 후보 날짜만)
- [ ] T004 [P] `BT/ai/ConditionAgentTest.java` 시간 문맥 · 새 칸 구조화 출력

## Phase 2: 검증 · 미리보기 (R3 · R4)

- [ ] T005 `BE/meeting/ConditionDtos.java` Patch · ApplyResult 칸
- [ ] T006 `BE/meeting/ConditionService.java` 가능 시간 검증 · 30분 맞춤 · 합치기 · 변경 줄
- [ ] T007 `BE/meeting/ConditionService.java` 귀가 마감 검증 · 변경 줄
- [ ] T008 [P] `BT/meeting/ConditionServiceTest.java` 후보 밖 · 방식 · 확정 · 30분 맞춤 · 합치기 · 귀가 범위

## Phase 3: 저장 (R5)

- [ ] T009 `ConditionService.apply` → `saveAvailability` · `saveHomeBy`
- [ ] T010 [P] `BT/member/ConditionFlowTest.java` AI 끈 상태 apply → 시간 조율 표 · 귀가 반영, 남은 못 씀

## Phase 4: 화면 (R6)

- [ ] T011 `FE/components/meeting/ConditionChat.vue` 예문 · 저장 문구, `FE/views/MeetingView.vue` 저장 뒤 시간 · 출발 다시 읽기

## Phase 5: 평가 · 마무리

- [ ] T012 `tools/ai-eval` 후보 날짜 모임 · 2단계 사례 · 채점
- [ ] T013 전체 테스트 `--rerun`, 평가 세트 2회 (SC-001 · SC-002 · SC-003)
- [ ] T014 `docs/AI.md`, D-83, WBS · PROGRESS · WORKLOG
