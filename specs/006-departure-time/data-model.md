# Data Model: 귀가 마감 · 늦어도 출발 시각 · 일정 보기

**Spec**: [spec.md](spec.md) | **Research**: [research.md](research.md)

## 1. 저장하는 것 — Flyway V17 `participant_home_by`

`participant` 에 칸 2개를 더한다. 새 테이블 없음.

| 칸 | 형 | 규칙 |
| --- | --- | --- |
| `home_by_min` | `SMALLINT NULL` | 귀가 마감, 자정부터 분. `0 ≤ 값 ≤ 1410`, 30의 배수 [가설]. NULL = 마감 없음 |
| `home_by_at` | `TIMESTAMPTZ NULL` | 마지막으로 넣거나 바꾼 때. `home_by_min` 이 NULL 이면 NULL |

- CHECK: `home_by_min IS NULL OR (home_by_min BETWEEN 0 AND 1410 AND home_by_min % 30 = 0)`.
- CHECK: `(home_by_min IS NULL) = (home_by_at IS NULL)`.
- 참여자 행에 붙어 있으므로 참여자 삭제 · 모임 삭제 때 함께 지워진다.
- 저장해도 `participant.version` 은 그대로(research R3).
- 날짜는 저장하지 않는다. 약속 날짜 기준으로 해석한다(마감 ≤ 약속 시작이면 다음 날).

## 2. 저장하지 않는 것 — 메모리

### 2-1. 이동 시간 캐시 (`TravelTimes`)

| 키 | 값 | 만료 |
| --- | --- | --- |
| (모임 id, 참여자 id, 참여자 version, 확정 장소 id) | 이동 분(min) 또는 실패 사유 | 30분 [가설] |

- 서버 재시작 시 사라진다. 다시 조회하면 된다.
- 실패(경로 없음 · 제공자 오류)도 5분 [가설] 캐시해 반복 호출을 막는다.

### 2-2. 출발 · 귀가 계산 결과 (`DepartureCalculator.Result`)

입력: 약속 시작 · 끝(분), 이동 분, 귀가 마감(분 또는 없음).

| 값 | 설명 |
| --- | --- |
| `travelMinutes` | 이동 분 |
| `leaveBy` | 늦어도 출발, 약속 날짜 00:00 기준 분(음수 = 전날) |
| `homeArrival` | 집 도착 예상, 기준 분(1440 이상 = 다음 날) |
| `deadline` | 해석한 귀가 마감(기준 분) 또는 null |
| `homeStatus` | `NONE` · `OK` · `LATE` |
| `lateMinutes` | `LATE` 일 때 늦는 분 |
| `leaveVenueBy` | `LATE` 일 때 약속 장소에서 일어나야 할 시각(기준 분) |
| `deadlineBeforeEnd` | 마감이 약속 끝보다 이른가 |

규칙은 [research.md R4](research.md#r4-계산-규칙-순수-함수-departurecalculator).

## 3. 화면에 나가는 형태 (요약, 자세한 것은 [contracts/api.md](contracts/api.md))

- **시각 표시 형식**: `{ "time": "17:10", "dayOffset": 0 }` — `dayOffset` −1 = 전날, +1 = 다음 날.
- **사람별 줄 `DepartureRow`**: 참여자 id · 이름 · 본인 여부 · 귀가 마감 · 출발 · 도착 · 판정 · 상태(`OK` · `NO_ORIGIN` · `ROUTE_FAILED`) · 참석 표시(방장이 정하기 모드의 "안 돼요").
- **추천 카드 참여자 이동에 붙는 `timing`**: 출발 · 도착 · 판정 · 귀가 마감. 약속 시간이 없는 모임 · 빠른 추천은 붙지 않음(null → JSON 에 안 나감).
- **카드 요약 `homeLateCount`**: 마감을 못 지키는 사람 수. 시간이 없으면 null.
- **내 모임 `MyMeetingView`**: 기존 `timeDate` · `timeStart` · `confirmedStationName` 에 `timeEnd` 를 더한다.

## 4. 상태에 따른 표시

| 확정 시간 | 확정 장소 | 모임 화면 | 추천 카드 |
| --- | --- | --- | --- |
| 없음 | 없음 / 있음 | 출발 · 귀가 칸 없음 | 지금과 같음 |
| 있음 | 없음 | "장소가 정해지면 출발 시각을 알려 드려요" | 출발 · 귀가 붙음 |
| 있음 | 있음 | 사람별 줄 | 출발 · 귀가 붙음 |
