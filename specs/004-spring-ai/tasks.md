# Tasks: 목적 해석을 Spring AI 로 (W-6)

**Input**: [spec.md](spec.md), [plan.md](plan.md) · 경로 약어 `BE/` = `backend/src/main/java/com/example/meetpoint/`, `BT/` = `backend/src/test/java/com/example/meetpoint/`

## Phase 1: Setup

- [x] T001 `backend/build.gradle` 에 `spring-ai-bom:2.0.2`(platform) · `spring-ai-starter-model-openai` 추가
- [x] T002 `backend/src/main/resources/application.yml` 에 `spring.ai.openai.*`(base-url · api-key 기본값 · model · temperature 0), 임베딩 · 이미지 · 음성 끄기 (plan R1)

## Phase 2: User Story 2 - Tool 로 목록 확인 (P1)

- [x] T003 [P] [US2] `BT/ai/PurposeCatalogToolTest.java`: 모든 목적 코드 · 사전 테마 코드를 돌려주는지
- [x] T004 [US2] `BE/ai/PurposeCatalogTool.java`: `@Tool listPurposes()` → 목적(code · label) · 테마(code · label · base)
- [x] T005 [US2] `BE/ai/AiRunLog.java`: 원문 없는 실행 기록 한 줄 (plan R5)

## Phase 3: User Story 1 + 3 - Spring AI 로 해석, 프롬프트 파일 (P1 · P2)

- [x] T006 [P] [US1] `BT/ai/SpringAiPurposeLlmTest.java`: 가짜 ChatModel 로 (a) 정상 JSON → 답, (b) 형식 오류 → 빈 값, (c) 키 없음 → 호출 안 함, (d) 하루 상한, (e) 시간 초과 → 빈 값
- [x] T007 [US3] `backend/src/main/resources/prompts/purpose-classify.st`: 기존 지시문을 옮기되 목록 대신 `listPurposes` Tool 을 쓰라고 지시, 중괄호 없이 (plan R6)
- [x] T008 [US1] `BE/ai/AiConfig.java`: `ChatClient` 빈
- [x] T009 [US1] `BE/ai/SpringAiPurposeLlm.java`: `PurposeLlm` 구현 — 상한 · 사용 여부(GmsProperties), 프롬프트 파일, `.tools(catalog)`, `.entity(PurposeAnswer)`, 시간 제한 (plan R3 · R4)
- [x] T010 [US1] `BE/purpose/GmsPurposeLlm.java` 삭제, `BT/purpose/PurposeInterpreterTest.java` 의 `GmsPurposeLlm.parse` 테스트를 새 테스트로 대체 (GmsProperties 테스트는 유지)

## Phase 4: Polish

- [x] T011 전체 테스트 `--rerun` (실패 0 · 건너뜀 0, SC-001)
- [x] T012 실제 GMS 로 사전에 없는 말 3개 해석, 로그에서 `listPurposes` 호출 확인 (SC-002 · SC-004)
- [x] T013 키 없이 기동 · 기본 결과 확인 (SC-003)
- [x] T014 `docs/AI.md` 시작: Spring AI 구조 · Tool · 프롬프트 파일 · 실행 예시 (W-9.2 의 바탕)
- [ ] T015 WBS W-6 ✅ + 커밋 기록, PROGRESS · WORKLOG, 결정 D-76

## 구현 메모 (2026-12-11)

- T008: 별도 `AiConfig` 빈 대신 `SpringAiPurposeLlm` 이 자동 설정된 `ChatClient.Builder` 로 직접 만든다 (설정할 옵션이 없어 더 단순).
- T003 · T006: `BT/ai/SpringAiPurposeLlmTest.java` 하나로 묶음(7개). 백엔드 178 통과, 건너뜀 0.
- T012: 실제 GMS 로 사전에 없는 말 3개 모두 AI 해석 + `listPurposes` 호출 확인, 명령 끼워 넣기 문장은 서버 검증으로 기본값. 로그에 원문 0건. 결과는 `docs/AI.md` 1-4.
- T013: `GMS_API_KEY` 를 비우고 nodb 로 기동 → 200.
