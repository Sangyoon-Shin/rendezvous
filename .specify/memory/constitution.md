# 랑데부(Rendezvous) Constitution

> 상태: **초안 — 팀 합의 전** (박천익 · 신상윤). 합의하면 Ratified 날짜를 적고 1.0.0으로 올린다.
> 근거: [docs/ARCHITECTURE.md](../../docs/ARCHITECTURE.md) 1장 설계 원칙, [AGENTS.md](../../AGENTS.md), [docs/planning/기술스택_아키텍처_확정안.md](../../docs/planning/기술스택_아키텍처_확정안.md)

## Core Principles

### I. 비싼 외부 호출은 마지막에, 적게

카카오 경로 API는 하루 한도가 있고 넘으면 과금된다. 후보 전체는 지하철 그래프로 먼저 추정하고, 줄인 후보만 실제 경로로 확인한다. 새 기능도 외부 호출 수를 명세에 적고, 작업당 예산(`common.kakao` 한도)을 넘지 않아야 한다. LLM 호출도 같은 원칙으로 일일 한도를 둔다.

### II. 무거운 데이터 가공은 요청 밖에서

공공데이터 가공(지하철 그래프, 상권 지표)은 오프라인 Python 파이프라인이 하고, 서버는 읽기만 한다. 요청 처리 중에 원천 데이터를 내려받거나 가공하지 않는다. 가공 결과(`data/build/*.json`)에는 출처와 기준 연월을 남긴다.

### III. 개인정보는 최소로, 한곳에, 기한을 정해서

원본 출발 좌표는 `participant_location` 한 곳에만 두고 14일 뒤 삭제한다. 응답 · 로그 · 추천 기록에는 "○○역 근처" 같은 요약만 남긴다. 참여자가 남긴 자유 문장 원문도 같은 삭제 대상이며 로그에 쓰지 않는다. 회원 비밀번호는 BCrypt 해시로만 저장한다.

### IV. 외부 결과는 저장하지 않고, 우리 계산값만 기록한다

카카오 경로 · 장소 응답은 메모리에서만 쓴다(약관 확인 전). DB에는 우리가 계산한 순위 · 점수 · 제외 사유 · 추정 시간만 남긴다.

### V. LLM은 해석만 한다 (NON-NEGOTIABLE)

- LLM은 사용자 입력(직접 입력 목적, "더 하고 싶은 말")을 **정해진 구조로 바꾸는 일만** 한다. 후보 선정 · 순위 · 점수는 계산식이 정하고 LLM은 바꾸지 않는다.
- 모임의 실제 정보(후보 날짜, 역 이름, 현재 조건)는 짐작하지 않고 Spring AI Tool로 확인한다.
- LLM 출력은 서버가 스키마와 값의 범위로 다시 검증하고, 모르는 값은 버린다.
- 사용자 조건을 바꾸는 해석은 **사용자가 확인한 뒤에** 저장한다. 본인 조건만 바꾸고, 모임 전체에 해당하는 요청은 방장에게 제안만 한다.
- LLM이 없거나 실패해도 기능은 막히지 않는다(직접 입력으로 대체).

### VI. 키 없이도 전체 흐름이 돈다

추정 모드(`TRANSIT_PROVIDER=estimate`)와 LLM 미설정 상태에서도 모임 · 추천 · 투표 전체 흐름이 동작해야 한다. 자동 테스트는 외부 호출 없이 돈다.

### VII. 단순하게 시작한다

기능에 꼭 필요하지 않은 기술 · 계층 · 추상화는 들이지 않는다. 확정 스택(Spring Boot 4.1 · Spring AI 2.0 · Spring Security · JdbcTemplate · Flyway · PostgreSQL/PostGIS · Vue 3 · Python 파이프라인) 밖의 기술은 plan에 이유를 적고 팀 합의를 받는다.

## 개발 규칙

- **명세 먼저:** 새 기능은 `specs/NNN-기능명/`에서 specify → (clarify) → plan → tasks → (analyze) → implement 순서로 진행한다. 구현 중 명세 누락을 발견하면 spec을 먼저 고친다. MeetPoint에서 이미 있던 기능은 [명세서 v2.5](../../docs/MeetPoint_spec_v2.5.md)와 결정 기록(D-번호)이 기준이다.
- **인수 조건마다 테스트:** spec의 인수 조건(Given/When/Then)마다 자동 테스트를 하나 이상 둔다. 백엔드 JUnit, 파이프라인 unittest, 프론트 node:test.
- **DB 변경은 Flyway로만:** 이미 적용된 마이그레이션 파일은 고치지 않고 새 번호를 추가한다.
- **비밀값:** 키는 `.env` 파일에만 두고, PC 사이에는 `secrets.enc`로만 옮긴다. 커밋 전 비밀값 검사 훅을 켠다.
- **기록:** 작업 단위가 끝나면 `docs/PROGRESS.md`와 `docs/WORKLOG.md`를 고친다. 새 규칙이나 가설 값은 `docs/stage1-decisions.md`에 D-번호로 남긴다.
- **언어:** 문서와 코드 주석은 한국어, 커밋 메시지는 영어.
- **AI 구현 자료:** 프롬프트는 `backend/src/main/resources/prompts/`에 파일로 두고, Tool · 프롬프트 · 실행 예시는 `docs/AI.md`에 모은다 (SSAFY 발표 · 제출용).

## 협업 규칙

- `master`에 직접 push하지 않는다. 기능 브랜치 → MR → 상대 리뷰 · 승인 1명 → 병합.
- 브랜치 이름: spec 기능은 `NNN-기능명`, 그 밖에는 `feat/…`, `fix/…`, `docs/…`, `chore/…`.
- MR 설명에는 관련 spec, 바꾼 것, 확인한 테스트, 확인하지 못한 것을 적는다.
- 다른 사람의 커밋하지 않은 변경은 건드리지 않는다.

## Governance

- 이 헌법은 다른 작업 관례보다 우선한다. plan 단계의 Constitution Check에서 위 원칙을 하나씩 확인하고, 어기는 부분은 plan의 Complexity Tracking에 이유를 적는다.
- 헌법을 고치려면 MR로 올리고 두 사람 모두 승인해야 한다. 버전은 원칙을 빼거나 뜻을 바꾸면 MAJOR, 원칙을 추가하면 MINOR, 문구만 고치면 PATCH를 올린다.

**Version**: 0.1.0 (초안) | **Ratified**: 팀 합의 전 | **Last Amended**: 2026-12-10
