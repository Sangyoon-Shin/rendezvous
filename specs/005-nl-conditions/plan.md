# Implementation Plan: "더 하고 싶은 말" Agent — 1단계 (W-7)

**Branch**: `005-nl-conditions` | **Date**: 2026-12-11 | **Spec**: [spec.md](spec.md)

## Summary

W-6 의 Spring AI 구조 위에 조건 Agent 를 만든다. 요청마다 그 참여자에 묶인 Tool 객체(`getMyConditions` · `searchStation`)와 W-6 의 `listPurposes` 를 ChatClient 에 넘기고, `gpt-6.1-sol` 로 구조화 출력(`ConditionPatch`)을 받는다. 서버가 검증해 미리보기를 돌려주고, 확인 저장 때 다시 검증해 본인 조건은 기존 참여자 수정 경로로, 제외 역 · 목적은 새 `participant_suggestion` 테이블로 저장한다.

## Technical Context

- **추가 의존성 없음** (W-6 의 Spring AI 2.0.2)
- **DB**: Flyway V15 `participant_suggestion` (W-5 와 번호가 겹치면 MR 직전에 맞춘다 — 헌법)
- **모델**: `app.ai.conditions.model`(기본 `gpt-6-luna` + reasoning none — sol 은 GMS chat/completions 에서 Tool 불가, D-77), 요청 옵션으로 바꾼다. 시간 20초, 하루 100문장.
- **테스트**: 가짜 ChatModel(Agent 단위), 검증 단위 테스트, HTTP 흐름 테스트(AI 끈 상태로 저장 · 제안 · 권한), 실제 sol 로 예문 10개는 수동(SC-002)

## Constitution Check

| 원칙 | 판정 | 근거 |
| --- | --- | --- |
| I. 외부 호출 적게 | ✅ | 사용자가 누를 때만, 하루 100문장 상한, IP 당 제한 |
| III. 개인정보 | ✅ | 원문 미저장 · 미기록 · 미공개 (상윤 결정). 제안은 구조화 값만 |
| V. LLM 은 해석만 | ✅ | Tool 로 사실 확인, 서버 재검증, 확인 후 저장, 모임 전체는 방장 제안 |
| VI. 키 없이 동작 | ✅ | AI 없으면 안내만, 설문 · 저장 흐름은 그대로 |
| VII. 단순하게 | ✅ | 새 기술 없음. Planner 없이 Spring AI 기본 Tool 반복 |

## 설계

- **R1 참여자별 Tool 객체**: `ConditionTools(participant, stationData)` 를 요청마다 만든다. Tool 이 "누구의" 조건인지 인자로 받지 않으므로 남의 조건을 볼 수 없다.
- **R2 역 검색**: 역 이름(“역” 떼고 공백 무시) 일치 → 앞부분 일치 순으로 최대 3개. 수도권 638역 메모리 데이터.
- **R3 검증**: 범위는 `UpdateParticipantRequest` 와 같다(이동 10~180, 환승 0~5, 도보 0~60, 선호 enum). 역 id 는 StationData 에 있어야 하고, 목적은 Subpurpose 여야 한다. 못 쓰는 값은 notApplied 로.
- **R4 저장**: 본인 조건은 `MeetingService.updateParticipant`(기존 본인 판단 · version 증가 · stale 판정 그대로). 제안은 (참여자, 종류, 값) 유일.
- **R5 방장 화면**: `MeetingView.suggestions` 를 방장에게만 채운다. 닫기는 방장 전용 DELETE.
- **R6 모델 옵션**: 전역 기본 temperature 0 이 추론형 모델에서 거부되면 조건 Agent 요청에서만 temperature 를 빼는 옵션으로 덮는다(실측 후 결정).

## API (contracts)

| 메서드 · 경로 | 설명 |
| --- | --- |
| `POST /api/participants/{id}/conditions/preview` `{text}` | 본인만. → `{source: AI|UNAVAILABLE, changes[], suggestions[], notApplied[], patch}` |
| `POST /api/participants/{id}/conditions/apply` `{patch}` | 본인만. 재검증 후 저장 → 갱신된 참여자 |
| `GET /api/meetings/{share}` | 방장이면 `suggestions[{id, nickname, kind, value, label}]` 추가 |
| `DELETE /api/meetings/{share}/suggestions/{id}` | 방장만. 제안 닫기 |

## Project Structure

```text
backend/src/main/java/com/example/meetpoint/
├── ai/
│   ├── ConditionAgent.java          # ChatClient + Tool + 프롬프트 + 시간 · 상한 → ConditionPatch
│   ├── ConditionTools.java          # @Tool getMyConditions, searchStation (참여자별 객체)
│   └── ConditionsProperties.java    # app.ai.conditions.*
├── meeting/
│   ├── ConditionService.java        # 검증 · 미리보기 · 저장 · 제안
│   ├── ConditionController.java     # preview · apply · 제안 닫기
│   └── MeetingRepository/Service/Dtos   # suggestions
└── resources/
    ├── prompts/conditions.st
    └── db/migration/V15__participant_suggestion.sql
frontend/src/views/MeetingView.vue   # "더 하고 싶은 말" 칸 · 미리보기 · 방장 제안
frontend/src/api/meetingApi.js
```
