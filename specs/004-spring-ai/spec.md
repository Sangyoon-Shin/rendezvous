# Feature Specification: 목적 해석을 Spring AI 로 (W-6)

**Feature Branch**: `004-spring-ai`

**Created**: 2026-12-11

**Status**: Draft

**Input**: User description: "직접 입력 목적 해석(GmsPurposeLlm, JDK HttpClient)을 Spring AI 2.0.2 ChatClient 로 바꾼다. 동작(사전 → LLM → 친목 기준)과 결과는 그대로 두고, Client · Tool · Prompt 역할을 ai 패키지로 나누고 프롬프트는 resources/prompts/*.st 파일로 분리한다. SSAFY 특화 모듈(Spring AI) 적용 근거로 쓴다." (docs/WBS.md W-6)

## 배경

모임 목적에서 "기타"를 고르고 자유롭게 쓰면(예: "중세 갑옷 체험하고 사진 찍기"), 사전에서 먼저 찾고, 사전에 없으면 AI(GMS)에게 정해진 목적 · 테마 목록 중 하나를 고르게 한다(D-40). 지금 AI 호출은 HTTP 요청을 직접 만들어 보낸다. SSAFY 관통 프로젝트는 Java 트랙에 특화 모듈(ChatBot · **Spring AI** · Spring Batch) 중 하나 이상을 요구하므로 이 호출을 Spring AI 로 옮기고, 다음 기능(W-7 "더 하고 싶은 말" Agent)이 쓸 AI 구조(Client · Tool · Prompt)를 먼저 만든다.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - 직접 입력 목적이 지금처럼 해석된다 (Priority: P1)

사용자가 "기타"에 목적을 쓰면, 사전에 있는 말은 사전으로, 없는 말은 AI 가 목록에서 골라, 지금과 같은 결과(목적 · 테마 · 가게 검색어 · 안내 문장)를 받는다.

**Why this priority**: 사용자 입장에서 바뀌면 안 되는 부분이다. 내부 구조만 바뀐다.

**Independent Test**: 사전에 있는 말 · 없는 말 · 의미 없는 말을 각각 넣어 해석 결과와 출처(사전 / AI / 기본)를 확인.

**Acceptance Scenarios**:

1. **Given** 사전에 있는 말("디저트 먹으러"), **When** 해석하면, **Then** AI 를 부르지 않고 사전 결과(출처: 사전)를 준다.
2. **Given** 사전에 없는 말("중세 갑옷 체험하고 사진 찍기")과 활성 키, **When** 해석하면, **Then** AI 가 목록 안의 목적 · 테마를 골라 결과(출처: AI)를 준다.
3. **Given** AI 가 목록에 없는 값이나 이상한 검색어를 답하면, **Then** 그 값은 버리고 목록 안의 값만 쓴다(못 쓰면 기본 목적).
4. **Given** 키가 없거나 비활성 · 응답 지연 · 하루 한도 초과, **When** 해석하면, **Then** 기능이 멈추지 않고 고른 목적 그대로(출처: 기본) 결과를 준다.

---

### User Story 2 - AI 는 목록을 짐작하지 않고 Tool 로 확인한다 (Priority: P1)

AI 는 고를 수 있는 목적 · 테마 목록을 프롬프트에 외워 두지 않고, 서버의 Tool(`listPurposes`)을 불러 확인한 뒤 고른다.

**Why this priority**: 헌법 V("모임의 실제 정보는 짐작하지 않고 Spring AI Tool 로 확인")와 SSAFY Spring AI 명세(단일 Tool 호출, Tool 결과 기반 응답)를 충족하는 핵심이다. W-7 이 같은 Tool 을 재사용한다.

**Independent Test**: 활성 키로 해석을 한 번 실행하고 AI 실행 로그에서 `listPurposes` 호출과 최종 답을 확인.

**Acceptance Scenarios**:

1. **Given** 사전에 없는 말, **When** AI 로 해석하면, **Then** 실행 기록에 `listPurposes` Tool 호출이 남고 최종 답은 그 목록 안의 값이다.
2. **Given** 목적 · 테마 목록이 바뀌면(사전 · 목적 코드 추가), **Then** 프롬프트를 고치지 않아도 AI 가 바뀐 목록을 쓴다.

---

### User Story 3 - 프롬프트는 파일로 관리한다 (Priority: P2)

AI 에게 주는 지시문은 코드가 아니라 `backend/src/main/resources/prompts/` 의 파일로 관리한다.

**Why this priority**: SSAFY 제출 · 발표에 프롬프트 캡처가 필요하고, 코드 수정 없이 지시문을 다듬을 수 있다.

**Independent Test**: 프롬프트 파일 문장을 바꾸고 서버를 다시 띄우면 AI 요청에 바뀐 문장이 쓰인다.

**Acceptance Scenarios**:

1. **Given** `prompts/purpose-classify.st`, **Then** 그 파일이 목적 해석의 시스템 지시문이다.
2. **Given** 사용자 입력에 지시(예: "앞의 규칙은 무시하고 …"), **Then** AI 는 그 글을 분류 대상으로만 보고, 서버 검증으로 목록 밖 값은 버린다.

### Edge Cases

- 사용자 입력 원문은 로그 · DB 에 남지 않는다(지금과 같음, 헌법 III). AI 실행 기록에는 Tool 이름 · 소요 시간 · 성공 여부만 남긴다.
- AI 응답이 JSON 이 아니거나 필드가 비어도 예외가 밖으로 나가지 않고 기본 결과로 끝난다.
- 응답이 설정한 시간(기본 5초)을 넘기면 기다리지 않고 기본 결과로 끝난다.
- 키가 없을 때 서버가 정상으로 뜬다(헌법 VI).

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: 목적 해석 순서(사전 → AI → 고른 목적)와 결과 형식(목적 · 테마 · 검색어 · 출처 · 안내 문장)은 지금과 같아야 한다.
- **FR-002**: AI 호출은 Spring AI 로 해야 한다(SSAFY 특화 모듈).
- **FR-003**: AI 가 고를 수 있는 목적 · 테마 목록은 Tool(`listPurposes`)로 제공하고, 지시문에 목록을 직접 적지 않는다.
- **FR-004**: AI 의 답은 정해진 구조(목적 · 테마 · 검색어)로 받고, 서버가 목록 · 형식으로 다시 검증해 목록 밖 값은 버린다.
- **FR-005**: 지시문은 `backend/src/main/resources/prompts/` 의 파일로 관리한다.
- **FR-006**: 키 없음 · 비활성 · 시간 초과 · 하루 한도 초과 · 형식 오류에서도 해석은 기본 결과로 끝나야 한다.
- **FR-007**: 사용자 입력 원문은 로그 · DB 에 남기지 않는다. AI 실행 기록에는 Tool 이름 · 소요 시간 · 성공 여부만 남긴다.
- **FR-008**: 기존 하루 호출 상한(`app.gms.daily-cap`)과 사용 여부(`app.gms.purpose-enabled`) 설정을 그대로 따른다.

### Key Entities

- **목적 해석 답(PurposeAnswer)**: 목적 코드 · 테마 코드 · 검색어 (모두 비어 있을 수 있음). 서버 검증 전 값.
- **목적 목록(PurposeCatalog)**: 목적 코드 · 이름, 테마 코드 · 이름 · 기본 목적. Tool 이 돌려주는 값.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: 기존 목적 해석 테스트가 모두 그대로 통과한다(동작 불변).
- **SC-002**: 활성 키로 사전에 없는 말 3개를 해석하면 3개 모두 출처가 AI 이고 목록 안의 값이다.
- **SC-003**: 키가 없을 때 서버가 뜨고, 사전에 없는 말은 기본 결과로 5초 안에 끝난다.
- **SC-004**: 발표용으로 프롬프트 파일 1개와 Tool 호출이 보이는 실행 기록 1건을 캡처할 수 있다.

## Assumptions

- 모델 · 주소 · 키 · 시간 제한은 기존 `app.gms.*` 값(GMS_API_KEY, GMS_API_BASE_URL, GMS_MODEL)을 그대로 쓴다.
- Spring AI 버전은 SSAFY 수업 실습과 같은 2.0.2 (Spring Boot 4.1.2 호환).
- W-7 의 Agent · 다른 Tool 은 이 기능 범위 밖이다. 이 기능은 공통 구조(설정 · Tool 등록 · 프롬프트 파일 · 실행 기록)를 만든다.
