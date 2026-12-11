# Implementation Plan: 목적 해석을 Spring AI 로 (W-6)

**Branch**: `004-spring-ai` | **Date**: 2026-12-11 | **Spec**: [spec.md](spec.md)

## Summary

`GmsPurposeLlm`(JDK HttpClient 로 GMS chat/completions 직접 호출)을 Spring AI 2.0.2 `ChatClient` 기반 `SpringAiPurposeLlm` 으로 바꾼다. `PurposeLlm` 인터페이스와 `PurposeInterpreter`(사전 → AI → 기본, 결과 검증)는 그대로 둔다. 새 `ai` 패키지에 설정(ChatClient), Tool(`listPurposes`), 실행 기록을 두고, 지시문은 `prompts/purpose-classify.st` 파일로 뺀다.

## Technical Context

**Language/Version**: Java 21, Spring Boot 4.1.2

**Primary Dependencies**: **추가** `org.springframework.ai:spring-ai-bom:2.0.2` + `spring-ai-starter-model-openai` (SSAFY 실습 `09_ai_proj_sol` 과 같은 조합)

**Storage**: 변경 없음

**Testing**: JUnit 5 — 가짜 `ChatModel`(고정 응답)로 `SpringAiPurposeLlm` 단위 테스트, `listPurposes` Tool 테스트, 기존 `PurposeInterpreterTest`. 실제 GMS 호출은 자동 테스트에 넣지 않고(헌법 VI) quickstart 수동 확인으로.

**Constraints**: 키 없이 서버 기동(헌법 VI), 원문 로그 금지(헌법 III), LLM 은 해석만(헌법 V), 5초 시간 제한 · 하루 상한(헌법 I)

## Constitution Check

| 원칙 | 판정 | 근거 |
| --- | --- | --- |
| I. 외부 호출 적게 | ✅ | 사전에 없을 때만 호출, 하루 상한 유지. Tool 왕복으로 호출이 1 → 2회가 되지만 사전 적중 시 0회 그대로 |
| III. 개인정보 | ✅ | 입력 원문 로그 금지. 실행 기록은 Tool 이름 · 시간 · 성공 여부만 |
| V. LLM 은 해석만 | ✅ | 목록은 Tool 로 확인, 답은 서버가 재검증 (`PurposeInterpreter.validate` 그대로) |
| VI. 키 없이 동작 | ✅ | api-key 기본값으로 기동, `available()` 이 false 면 호출 안 함 |
| VII. 단순하게 | ✅ | 확정 스택의 Spring AI 만 추가. Advisor · Planner · 메모리 등은 넣지 않음 |

## 설계 결정 (research)

- **R1 설정**: `spring.ai.openai.base-url = ${app.gms.base-url}`, `api-key = ${GMS_API_KEY:not-configured}`(빈 값이면 자동 설정이 실패하므로 기본값), `chat.options.model = ${GMS_MODEL}`, `temperature = 0`. 임베딩 · 이미지 · 음성 자동 설정은 끈다(`spring.ai.model.embedding=none` 등). 실습과 같이 base-url 에 `/v1` 까지 넣는다. — 대안: 직접 `OpenAiApi` 빈 구성(설정이 더 길어짐).
- **R2 Tool 로 목록 제공**: 지시문에 목록을 넣는 대신 `@Tool listPurposes()` 가 목적 · 테마 목록을 돌려준다. 호출이 한 번 늘지만, 목록이 바뀌어도 지시문을 안 고치고, "Tool 결과 기반 응답"을 보여 줄 수 있고, W-7 이 재사용한다. — 대안: 지시문에 목록(지금 방식, 1회 호출).
- **R3 구조화 출력**: `.call().entity(PurposeAnswer.class)` 로 받고, 값 검증은 기존 `PurposeInterpreter.validate` 가 한다.
- **R4 시간 제한**: 호출을 가상 스레드에서 실행하고 `app.gms.timeout-ms` 를 넘기면 버린다(SDK 시간 제한 설정에 기대지 않음).
- **R5 실행 기록**: 원문 없이 `ai run kind=purpose tools=[listPurposes] ms=… ok=…` 한 줄. Tool 호출은 Tool 안에서 기록한다. 발표용 캡처는 이 로그로.
- **R6 프롬프트 파일**: StringTemplate 문법(`{}`)과 JSON 중괄호가 겹치므로 지시문에는 중괄호를 쓰지 않는다. 출력 형식은 `entity()` 가 붙이는 형식 안내를 쓴다.

## Project Structure

```text
backend/
├── build.gradle                                  # + spring-ai-bom 2.0.2, spring-ai-starter-model-openai
└── src/main/
    ├── java/com/example/meetpoint/
    │   ├── ai/
    │   │   ├── AiConfig.java                     # ChatClient 빈
    │   │   ├── AiRunLog.java                     # 실행 기록 (원문 없음)
    │   │   ├── PurposeCatalogTool.java           # @Tool listPurposes
    │   │   └── SpringAiPurposeLlm.java           # PurposeLlm 구현 (ChatClient + Tool + 프롬프트 파일)
    │   └── purpose/
    │       ├── GmsPurposeLlm.java                # 삭제
    │       └── GmsProperties.java                # 유지 (키 · 모델 · 시간 · 상한 · 사용 여부)
    └── resources/
        ├── application.yml                       # spring.ai.* 추가
        └── prompts/purpose-classify.st           # 시스템 지시문
backend/src/test/java/com/example/meetpoint/ai/   # SpringAiPurposeLlmTest, PurposeCatalogToolTest
```

## Complexity Tracking

> 헌법 위반 없음.
