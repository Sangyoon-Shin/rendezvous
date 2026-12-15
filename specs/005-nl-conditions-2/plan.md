# Implementation Plan: "더 하고 싶은 말" Agent — 2단계 (W-7.2)

**Branch**: `005-nl-conditions-2` | **Date**: 2026-12-15 | **Spec**: [spec.md](spec.md)

## Summary

1단계 조건 Agent 에 시간 문맥과 출력 칸 두 개(가능 시간 · 귀가 마감)를 더한다. 문맥은 Tool 이 아니라 프롬프트에 넣어 모델 호출을 늘리지 않는다(D-78 측정 근거). 서버가 검증 · 합치기 · 30분 맞춤을 하고, 저장은 W-5 · W-8 이 W-7.2 용으로 공개한 서비스 메서드로 한다.

## Technical Context

- **추가 의존성 · DB 변경 없음** (V16 `participant.availability`, V17 `participant.home_by_min` 사용)
- **모델**: 1단계와 같음 (`gpt-6-luna`, reasoning none, temperature 0)
- **테스트**: 가짜 ChatModel(문맥 · 칸), 검증 단위 테스트(후보 밖 · 단위 · 방식 · 합치기), HTTP 흐름(AI 끈 상태로 apply → 시간 조율 · 귀가 반영), 평가 세트(실제 GMS)

## Constitution Check

| 원칙 | 판정 | 근거 |
| --- | --- | --- |
| I. 외부 호출 적게 | ✅ | 시간 문맥을 프롬프트에 넣어 Tool 왕복을 늘리지 않는다 (SC-003) |
| III. 개인정보 | ✅ | 원문 미저장. 문맥에는 본인 값만, 다른 참여자 응답은 넣지 않는다. 시간 값은 로그에 안 남긴다 |
| V. LLM 은 해석만 | ✅ | 날짜는 후보 목록에서만, 서버 재검증, 저장은 W-5 · W-8 메서드(화면과 같은 검증) |
| VI. 키 없이 동작 | ✅ | AI 없으면 1단계처럼 안내만. 시간 조율 · 귀가 화면은 그대로 |
| VII. 단순하게 | ✅ | 새 Tool · 새 테이블 없음 |

## 설계

- **R1 시간 문맥 (D-83)**: `ConditionTools` 가 `ScheduleContext`(오늘 · 방식 · 후보 · 확정 · 내 응답 · 귀가)를 받아 `context()` 에 `[오늘]` · `[모임 시간]` · `[내 가능 시간]` · `[귀가 마감]` 블록을 더한다. ai 패키지가 schedule 패키지 타입에 묶이지 않게 문자열 · 날짜만 받는다.
  - *Tool(`getMeetingSchedule`)로 두지 않은 이유*: 시간 문장은 문맥이 있어야만 풀 수 있고(“토요일” → 날짜), Tool 이면 시간 문장마다 왕복 1회(+약 1초 · 크레딧)가 는다. 1단계 평가에서 같은 이유로 `getMyConditions` 를 문맥으로 옮겨 모델 호출 -44% 를 확인했다.
- **R2 출력 칸**: `ConditionPatch` 에 `availability: List<DayPatch(date, type, ranges[RangePatch(start, end)])>`, `homeBy`, `clearHomeBy`.
- **R3 가능 시간 검증 · 합치기** (`ConditionService`): 방식이 POLL 이고 미확정 · 열린 후보가 있을 때만. 날짜는 후보 안, 시각 "HH:mm", 시작은 30분 올림 · 끝은 30분 내림(말한 시간 안쪽), 구간 합친 뒤 6개 이하는 `Availability.normalize` 로. 지금 응답에 말한 날짜만 덮어쓴다. 지금과 같으면 변경에서 뺀다.
- **R4 귀가 마감 검증**: "HH:mm" → 분, 30분 내림(더 이르게), 0 ~ 1410. 지우기는 `clearHomeBy`.
- **R5 저장 순서**: 모두 검증한 뒤 ① 이동 조건(`updateParticipant`) ② 가능 시간(`saveAvailability`, 합친 전체) ③ 귀가 마감(`saveHomeBy`) ④ 방장 제안. 검증을 먼저 끝내 중간 실패를 줄인다(한 트랜잭션은 아님 — 각 메서드가 자기 검증 · 제한을 가진다).
- **R6 화면**: `ConditionChat` 예문 · 저장 문구 갱신, `applied` 뒤 MeetingView 가 시간 조율 · 출발 패널을 다시 읽는다.

## API (contracts — 경로는 1단계와 같음)

| 메서드 · 경로 | 바뀌는 것 |
| --- | --- |
| `POST /api/participants/{id}/conditions/preview` | `patch` 에 `availability[]` · `homeBy` · `clearHomeBy`, `changes` 에 `availability:<date>` · `homeBy` 줄 |
| `POST /api/participants/{id}/conditions/apply` | 같은 칸을 받아 재검증 후 W-5 · W-8 메서드로 저장. 응답에 `availabilityDays` · `homeBy` 저장 여부 |

## Project Structure

```text
backend/src/main/java/com/example/meetpoint/
├── ai/ConditionTools.java        # ScheduleContext, context() 시간 블록
├── ai/ConditionAgent.java        # ConditionPatch 칸 추가
├── meeting/ConditionService.java # R3 · R4 · R5
├── meeting/ConditionDtos.java    # Patch 칸 추가
└── resources/prompts/conditions.st
frontend/src/components/meeting/ConditionChat.vue, views/MeetingView.vue
tools/ai-eval/ (2단계 사례, 후보 날짜가 있는 평가 모임)
```
