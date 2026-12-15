# Implementation Plan: 모임 시간 조율 (W-5)

**Branch**: `003-schedule` | **Date**: 2026-12-11 | **Spec**: [spec.md](spec.md)

## Summary

모임에 **시간 정하는 방식**(참여자와 함께 정하기 · 방장이 정하기)을 더한다. 함께 정하기는 방장이 후보 날짜를 열고, 참여자가 날짜별 가능 시간(종일 · 안 됨 · 30분 단위 구간)을 넣고, 30분 칸 히트맵으로 겹침을 보고, 방장이 시작 ~ 끝을 확정한다. 방장이 정하기는 방장이 넣은 시간이 곧 확정이고, 참여자는 괜찮아요 · 안 돼요를 표시한다. 방식이 있는 모임은 시간 확정 뒤에만 장소 추천을 시작한다.

새 `schedule` 패키지(서비스 · 저장 · 순수 계산)를 두고 권한은 `MeetingService` 규칙을 재사용한다. 저장은 새 테이블 없이 `meeting` · `participant` 에 칸을 더한다(V16). 화면은 `components/schedule/` 컴포넌트로 만들어 `MeetingCreateView` · `MeetingView` 에 끼운다.

## Technical Context

**Language/Version**: Java 21 · Spring Boot 4.1.2 (백엔드), Vue 3 + Vite (프론트)

**Primary Dependencies**: 추가 없음. JdbcTemplate · Flyway · Jackson(JSONB 읽기 · 쓰기)은 기존 그대로

**Storage**: PostgreSQL — Flyway V16 (`meeting` 6칸, `participant` 4칸, research R2 · [data-model.md](data-model.md))

**Testing**: JUnit 5 — `ScheduleCalculatorTest`(순수 계산, 여러 응답 조합으로 SC-002), `ScheduleServiceTest`(검증 · 상태 전이 · 확인 필요 응답, 가짜 저장소), `ScheduleFlowTest`(로컬 DB · 개발용 로그인으로 방장 · 회원 · 비회원 흐름, 추천 막힘 SC-003). 프론트 `node --test tests/schedule.test.js`(`utils/schedule.js`: 시각 변환 · 구간 합치기 · 칸 범위). 기존 192개 그대로 통과(SC-007)

**Target Platform**: 기존 웹(데스크톱 · 휴대폰 브라우저). 휴대폰 390 × 844 에서 응답 1분 안(SC-005)

**Project Type**: web application (backend + frontend)

**Performance Goals**: 일정 보기 한 번에 참여자 8명 × 후보 14일 × 48칸 계산 — 수 ms. 별도 목표 없음

**Constraints**: 외부 호출 없음(헌법 I), 가능 시간 내용은 로그에 남기지 않음(헌법 III), 키 없이 동작(헌법 VI), 새 기술 없음(헌법 VII), W-7.1 과 같은 파일(`MeetingService` · `MeetingView.vue` · `MeetingDtos`)은 끼워 넣기 수준으로만 고침(WBS 3-4)

**Scale/Scope**: 모임당 참여자 최대 8명(기존), 후보 날짜 14개 [가설], 하루 구간 3개 [가설]

## Constitution Check

| 원칙 | 판정 | 근거 |
| --- | --- | --- |
| I. 외부 호출 적게 | ✅ | 시간 조율은 외부 호출이 없다. 장소 추천 호출 수는 그대로 |
| II. 가공은 요청 밖 | ✅ | 원천 데이터 가공 없음. 겹침은 요청마다 메모리 계산(작음) |
| III. 개인정보 최소 | ✅ | 가능 시간 · 참석 표시는 참여자 행에 붙어 모임 · 참여자 삭제 때 함께 지워진다. 화면에는 닉네임만, 로그에는 id 와 구간 개수만 |
| IV. 외부 결과 비저장 | ✅ | 외부 결과 없음 |
| V. LLM 은 해석만 | ✅ | 이번 기능은 LLM 을 쓰지 않는다. W-7.2 가 쓸 저장 메서드는 화면과 같은 검증을 거친다(contracts 8) |
| VI. 키 없이 동작 | ✅ | 키와 무관. 자동 테스트는 개발용 로그인 · 가짜 저장소 |
| VII. 단순하게 | ✅ | 새 테이블 · 라이브러리 · 실시간 통신 없음. 기존 자동 갱신으로 숫자 갱신(research R6) |

설계 뒤 다시 점검: 위와 같음. 위반 없음.

## 설계 결정 (요약, 자세한 것은 [research.md](research.md))

- **R1** `schedule` 패키지 + `MeetingService` 권한 메서드 공개 재사용
- **R2** 새 테이블 없이 칸 추가, 가능 시간은 `participant.availability JSONB`, `participant.version` 은 올리지 않음
- **R3** 날짜(DATE) + 자정부터 분(0 ~ 1440), "오늘"만 `Asia/Seoul`
- **R4** 날짜별 `RANGES` · `ALL_DAY` · `NONE`, 저장 전 검증 · 합치기
- **R5** `ScheduleCalculator` 순수 함수: 칸 가능 = 30분 전체가 구간 안, "모두 가능" = 참여자 전원, 없으면 상위 3개
- **R6** 실시간 push 없이 기존 자동 갱신
- **R7** 응답이 사라지는 변경 · 안 되는 사람 있는 확정은 `applied: false` + 확인 내용 → `confirm: true` 로 재요청
- **R8** 방식 없으면 예전 흐름, 방식 있고 미확정이면 추천 409
- **R9** `SCHEDULE_WRITE` 120/시간 [가설]
- **R10** `MeetingView.schedule` 요약 · `MyMeetingView.timeDate/timeStart`
- **R11** `components/schedule/*` + `utils/schedule.js`
- **R12** 결정 기록 D-79(방식 · 날짜별 구간) · D-80([가설] 값)

## Project Structure

### Documentation (this feature)

```text
specs/003-schedule/
├── spec.md
├── plan.md              # 이 문서
├── research.md
├── data-model.md
├── quickstart.md
├── contracts/api.md
├── checklists/requirements.md
└── tasks.md             # /speckit-tasks 에서
```

### Source Code

```text
backend/src/main/
├── java/com/example/meetpoint/
│   ├── schedule/                                  # 새 패키지
│   │   ├── ScheduleController.java                # GET·PUT schedule, PUT availability·attendance, POST·DELETE confirmation
│   │   ├── ScheduleService.java                   # 검증 · 상태 전이 · 확인 필요 응답 · W-7.2 용 메서드
│   │   ├── ScheduleRepository.java                # JdbcTemplate: meeting·participant 칸 읽기·쓰기, 날짜 키 일괄 제거
│   │   ├── ScheduleCalculator.java                # 순수 계산 (grid · allAvailable · best)
│   │   ├── Availability.java                      # 날짜별 응답 값 객체 + 검증 · 합치기 · JSON 변환
│   │   └── ScheduleDtos.java                      # 요청 · ScheduleView · ConfirmationNeeded
│   ├── meeting/
│   │   ├── MeetingService.java                    # 권한 메서드 public, create 에 schedule, recommend 앞 확인, view 에 schedule 요약
│   │   ├── MeetingRepository.java                 # Meeting 레코드에 schedule 칸, createMeeting 에 schedule 저장
│   │   └── MeetingDtos.java                       # CreateMeetingRequest.schedule, MeetingView.schedule
│   ├── member/MemberRepository.java · MemberDtos.java   # 내 모임에 timeDate · timeStart
│   └── common/security/RateLimiter.java           # SCHEDULE_WRITE
└── resources/db/migration/V16__meeting_schedule.sql
backend/src/test/java/com/example/meetpoint/schedule/
├── ScheduleCalculatorTest.java
├── ScheduleServiceTest.java
└── ScheduleFlowTest.java                          # 로컬 DB (member/ApiClient · LocalDb 재사용)

frontend/src/
├── api/scheduleApi.js
├── utils/schedule.js                              # 시각 ↔ 분, 구간 합치기, 칸 범위, 묶음 표시 문구
├── components/schedule/
│   ├── ScheduleSetup.vue                          # 방식 · 후보 날짜 · 방장 시간 (만들기 · 모임 화면 공용)
│   ├── AvailabilityForm.vue                       # 날짜별 종일 · 안 됨 · 구간 1~3
│   ├── AvailabilityHeatmap.vue                    # 표 · 칸 누르면 이름 · 모두 가능 · 상위 3
│   ├── TimeConfirm.vue                            # 방장 범위 선택 · 확정 · 취소 · 확인 대화상자
│   ├── AttendanceBar.vue                          # 괜찮아요 · 안 돼요 · 인원
│   └── AppointmentSummary.vue                     # 맨 위 약속 요약
├── views/MeetingCreateView.vue                    # ScheduleSetup 끼우기
├── views/MeetingView.vue                          # 요약 · 일정 패널 끼우기, 추천 버튼 막힘 안내
└── views/MyMeetingsView.vue                       # 확정 날짜 · 시각
frontend/tests/schedule.test.js
```

**Structure Decision**: 기존 web application 구조(backend · frontend) 그대로. 서버는 기능 패키지(`schedule`)를 하나 더하고, 화면은 기능 컴포넌트 폴더(`components/schedule`)를 하나 더한다.

## 구현 순서 (tasks 의 큰 틀)

1. **기반**: V16, `Meeting` 레코드 · 저장소 칸, `MeetingService` 권한 메서드 공개, `RateLimiter.SCHEDULE_WRITE`, `Availability` · `ScheduleCalculator` + 테스트
2. **US1 + US2 + US3 (MVP)**: 만들기 때 방식 · 후보, 일정 보기, 가능 시간 저장, 히트맵 화면
3. **US4**: 확정 · 취소, 추천 막기, 확인 필요 흐름
4. **US5 · US6**: 참석 표시, 약속 요약, 내 모임
5. **마무리**: 결정 기록 D-79 · D-80, ARCHITECTURE · README 한 줄, 전체 테스트, 휴대폰 화면 확인, PROGRESS · WORKLOG · WBS

## 열린 점

- 상윤 원본 `domain/meeting.py` 겹침 규칙 확인(research R5) — spec MR !9 리뷰에서 답을 받는다.
- W-7.1 이 `MeetingView.vue` 에 "더 하고 싶은 말"을 넣었다. 일정 패널 위치는 그 아래 · 장소 추천 위로 둔다(흐름 순서: 시간 → 조건 → 장소).

## Complexity Tracking

> 헌법 위반 없음.
