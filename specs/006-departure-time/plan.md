# Implementation Plan: 귀가 마감 · 늦어도 출발 시각 · 일정 보기

**Branch**: `006-departure-time` | **Date**: 2026-12-15 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/006-departure-time/spec.md`

## Summary

참여자가 모임마다 **귀가 마감**(선택)을 넣고, 약속 시간(W-5)과 장소(V11)가 확정되면 모임 화면에 사람별 **늦어도 출발할 시각 · 집 도착 예상 · 마감 판정**을, 시간이 확정된 모임의 추천 카드에도 같은 값을 보인다. 내 모임은 **다가오는 약속 / 정하는 중 / 지난 약속**으로 나눈다.

기술 접근: 계산은 순수 함수(`DepartureCalculator`)로 볼 때마다 한다(저장 안 함). 이동 시간은 추천 카드는 결과에 이미 있는 값, 모임 화면은 메모리의 확정 추천 결과 → 없으면 사람마다 경로 1회 조회 + 메모리 캐시 30분(저장 안 함, 명세서 17.4). 새 DB 칸은 `participant.home_by_min` 하나(V17).

## Technical Context

**Language/Version**: Java 21 · Spring Boot 4.1.2 (백엔드), Vue 3 + Vite (프론트)

**Primary Dependencies**: 추가 없음. 경로는 기존 `TransitRouteClient`(카카오 · 키 없으면 가짜), 캐시는 `ConcurrentHashMap` + 만료 시각(새 라이브러리 없음)

**Storage**: PostgreSQL — Flyway V17 (`participant.home_by_min`, `home_by_at`, [data-model.md](data-model.md)). 이동 시간 · 계산 값은 저장하지 않음

**Testing**: JUnit 5 — `DepartureCalculatorTest`(순수 계산: 기본 · LATE · 자정 넘김 · 마감 다음 날 · 마감이 약속보다 이름 · 반올림, SC-002), `DepartureFlowTest`(로컬 DB · 실제 HTTP · 개발용 로그인 · 가짜 경로 클라이언트: 귀가 마감 저장 권한 SC-005, 시간 · 장소 확정 전후 `ready`, 캐시로 두 번째 조회 호출 0, 방문자 403, 추천 카드 값 · `homeLateCount`). 프론트 `node --test tests/departure.test.js`(나눔 · 정렬, "전날 / 다음 날" 표시). 기존 208개 그대로 통과(SC-006)

**Target Platform**: 기존 웹(데스크톱 · 휴대폰 브라우저)

**Project Type**: web application (backend + frontend)

**Performance Goals**: 모임 화면 출발 · 귀가 조회 — 캐시 적중이면 수 ms, 처음이면 경로 조회 최대 8회 병렬(기존 추천 동시 조회 수 설정을 따름) 수 초 안

**Constraints**: 외부 경로 결과 저장 안 함(헌법 IV, 17.4) · 그래프 추정 표시 안 함(8.5) · 귀가 마감 값은 로그 안 남김(헌법 III) · 키 없이 동작(헌법 VI) · `MeetingService` · `MeetingView.vue` 는 끼워 넣기 수준으로만 고침(WBS 3-4)

**Scale/Scope**: 모임당 참여자 최대 8명. 경로 조회는 (모임 · 참여자 · 출발지 version · 확정 장소)마다 30분에 최대 1회

## Constitution Check

| 원칙 | 판정 | 근거 |
| --- | --- | --- |
| I. 외부 호출 적게 | ✅ (주의) | 추천 카드는 호출 0. 모임 화면은 메모리의 확정 추천 결과를 먼저 쓰고, 없을 때만 사람당 1회 · 30분 캐시 · IP 요청 제한 `DEPARTURE_ROUTE`. 자동 갱신(5초)은 이 API 를 부르지 않는다(R5) |
| II. 가공은 요청 밖 | ✅ | 원천 데이터 가공 없음. 계산은 사칙연산 |
| III. 개인정보 최소 | ✅ | 귀가 마감은 참여자 행에 붙어 참여자 · 모임 삭제 때 함께 지워진다. 공개 범위는 참여자 · 방장(사용자 결정 Q3), 방문자 제외. 원본 좌표 · 경로 구간은 응답에 없음. 로그는 id · 개수만 |
| IV. 외부 결과 비저장 | ✅ | 경로 분(min)은 메모리 캐시 30분만(추천 작업 보관 30분과 같은 수준). DB · 로그에 남기지 않음 |
| V. LLM 은 해석만 | ✅ | LLM 안 씀. W-7.2 가 부를 `saveHomeBy` 는 화면과 같은 검증 |
| VI. 키 없이 동작 | ✅ | 키가 없으면 기존 가짜 경로 클라이언트. 자동 테스트도 가짜 |
| VII. 단순하게 | ✅ | 새 테이블 · 라이브러리 없음. 계산 값 저장 · 알림 · 막차 없음 |

설계 뒤 다시 점검: 위와 같음. 위반 없음. Complexity Tracking 없음.

## 설계 결정 (요약, 자세한 것은 [research.md](research.md))

- **R1** 확정 장소 이동 시간 = 메모리의 확정 추천 결과 → 없으면 사람마다 경로 1회, 메모리 캐시 30분, 저장 안 함
- **R2** 추천 카드는 결과를 내보낼 때(`MeetingService.recommendation`) 붙임. 닉네임으로 참여자 맞춤(모임 안 고유). 순위 그대로
- **R3** `participant.home_by_min` (V17), `version` 은 올리지 않음, 저장 API 따로 `PUT /api/participants/{id}/home-by`
- **R4** `DepartureCalculator`: 출발 = 시작 − 이동 − 10 (5분 내림), 도착 = 끝 + 이동 (5분 올림), 마감 ≤ 시작이면 다음 날
- **R5** `GET /api/meetings/{share}/departures`, 자동 갱신과 분리, 바뀌었을 때만 호출
- **R6** 참여자 · 방장 모두 마감 시각까지 봄, 방문자 403
- **R7** 내 모임 나눔 · 정렬은 화면에서, 서버는 `timeEnd` 만 더함
- **R8** `components/departure/*` + 추천 카드 · 내 모임에 끼워 넣기
- **R9** 결정 기록 D-81(계산 규칙 · [가설] 값) · D-82(이동 시간 출처)

## Project Structure

### Documentation (this feature)

```text
specs/006-departure-time/
├── spec.md
├── plan.md              # 이 파일
├── research.md          # R1 ~ R9
├── data-model.md        # V17, 계산 결과 · 일정 항목 형태
├── quickstart.md        # 손 확인 순서
├── contracts/
│   └── api.md           # home-by 저장, departures 조회, 추천 카드 · 내 모임 응답 추가 칸
└── checklists/requirements.md
```

### Source Code

```text
backend/src/main/resources/db/migration/
└── V17__participant_home_by.sql                     # home_by_min · home_by_at

backend/src/main/java/com/example/meetpoint/
├── departure/                                       # 새 패키지
│   ├── DepartureCalculator.java                     # 순수 계산 (R4)
│   ├── TravelTimes.java                             # 이동 시간 얻기: 확정 추천 결과 → 경로 조회 + 캐시 (R1)
│   ├── DepartureRepository.java                     # home_by 읽기 · 쓰기
│   ├── DepartureService.java                        # 권한 · 조립, saveHomeBy (W-7.2 용 공개)
│   ├── DepartureController.java                     # PUT home-by, GET departures
│   └── DepartureDtos.java
├── meeting/MeetingService.java                      # recommendation(): 카드에 출발 · 귀가 붙이기 (끼워 넣기)
├── meeting/MeetingDtos.java                         # ParticipantView 에 homeBy (참여자 · 방장에게만)
├── recommendation/dto/RecommendationResult.java     # ParticipantTravel.timing, Card.homeLateCount (null 이면 안 나감)
├── recommendation/RecommendationJobService.java     # 확정 추천 결과 메모리 조회 메서드 공개 (읽기만)
├── common/security/RateLimiter.java                 # DEPARTURE_ROUTE, HOME_BY_WRITE
└── member/{MemberRepository,MemberDtos,MemberService}.java  # timeEnd

backend/src/test/java/com/example/meetpoint/
├── departure/DepartureCalculatorTest.java
└── member/DepartureFlowTest.java

frontend/src/
├── api/departureApi.js                              # saveHomeBy, fetchDepartures
├── utils/departure.js                               # 시각 표시(전날 · 다음 날), 내 모임 나눔 · 정렬
├── components/departure/HomeByField.vue             # 귀가 마감 입력
├── components/departure/DeparturePanel.vue          # 모임 화면 사람별 줄
├── components/.../ParticipantTravel 표시 부분        # 추천 카드 이동 줄에 출발 · 도착 (끼워 넣기)
├── views/MeetingView.vue                            # HomeByField · DeparturePanel 끼워 넣기
└── views/MyMeetingsView.vue                         # 세 묶음
frontend/tests/departure.test.js
```

**Structure Decision**: 기존 web application 구조 그대로. 서버는 기능 패키지 `departure` 를 더하고, 화면은 `components/departure` 를 더한다. 추천 코어(`PrototypeRecommendationService`)는 건드리지 않는다.

## 구현 순서 (tasks 의 큰 틀)

1. V17 + `DepartureCalculator` + 단위 테스트 (가장 먼저, 다른 것과 독립)
2. 귀가 마감 저장 API + 화면 입력 (US1)
3. `TravelTimes`(확정 추천 결과 → 경로 + 캐시) + departures API + `DeparturePanel` (US2)
4. 추천 카드에 붙이기 (US3)
5. 내 모임 세 묶음 (US4)
6. 흐름 테스트, 기록(D-81 · D-82, WBS · PROGRESS · WORKLOG), 브라우저 확인

## 열린 점

- 추천 카드의 참여자 이동 표시 컴포넌트 위치는 tasks 단계에서 화면 코드를 보고 정한다(결과 화면이 모임 화면 안 · 따로 두 곳일 수 있음).
- 경로 조회 동시 수는 기존 `route-concurrency` 설정을 그대로 쓴다.
- D-번호 · Flyway 번호는 MR 직전에 master 에 맞춘다(상윤 W-7 브랜치가 먼저 머지될 수 있음).

## Complexity Tracking

위반 없음.
