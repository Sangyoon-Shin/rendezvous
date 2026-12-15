# Data Model: 모임 시간 조율 (W-5)

Flyway `V16__meeting_schedule.sql` (번호는 MR 직전 master 의 마지막 번호 다음으로 맞춘다. 지금 master 마지막: V15). 새 테이블 없이 기존 두 테이블에 칸을 더한다(research R2).

## meeting (추가 칸)

| 칸 | 형 | 뜻 · 규칙 |
| --- | --- | --- |
| `schedule_mode` | `VARCHAR(8)` NULL | `POLL`(참여자와 함께 정하기) · `HOST`(방장이 정하기). NULL = 이 기능 전 모임 · 방식 없음(시간 없이 장소 추천, FR-003) |
| `candidate_dates` | `DATE[]` NULL | `POLL` 의 후보 날짜. 오름차순 · 중복 없음 · 1 ~ 14개 [가설] · 만들 때 기준 오늘 ~ 60일 [가설] (FR-005) |
| `time_date` | `DATE` NULL | 확정된 약속 날짜. NULL = 아직 확정 전 |
| `time_start_min` | `SMALLINT` NULL | 약속 시작(자정부터 분, 30의 배수, 0 ~ 1410) |
| `time_end_min` | `SMALLINT` NULL | 약속 끝(30의 배수, 시작 < 끝 ≤ 1440) |
| `time_confirmed_at` | `TIMESTAMPTZ` NULL | 확정(방장이 정하기는 시간 저장) 시각 |

제약: `CHECK (schedule_mode IN ('POLL','HOST'))`, `CHECK ((time_date IS NULL) = (time_start_min IS NULL) AND (time_date IS NULL) = (time_end_min IS NULL))`, `CHECK (time_start_min IS NULL OR (time_start_min % 30 = 0 AND time_end_min % 30 = 0 AND time_start_min < time_end_min AND time_end_min <= 1440))`. 날짜 범위 · 개수는 서비스에서 검사(만들 때 기준이라 DB 제약으로 못 씀).

## participant (추가 칸)

| 칸 | 형 | 뜻 · 규칙 |
| --- | --- | --- |
| `availability` | `JSONB` NULL | `POLL` 가능 시간 응답(아래 모양). NULL = 아직 응답 안 함 |
| `availability_at` | `TIMESTAMPTZ` NULL | 마지막 응답 저장 시각 |
| `attendance` | `VARCHAR(3)` NULL | `HOST` 모임 참석 표시 `YES` · `NO`. NULL = 응답 안 함 |
| `attendance_at` | `TIMESTAMPTZ` NULL | 표시 저장 시각 |

`CHECK (attendance IN ('YES','NO'))`. 이 칸들을 바꿔도 `participant.version` 은 올리지 않는다(추천 입력이 아님, R2).

### availability 모양 (research R4)

```json
{
  "2026-12-13": { "type": "RANGES", "ranges": [[720, 840], [1080, 1320]] },
  "2026-12-14": { "type": "ALL_DAY" },
  "2026-12-15": { "type": "NONE" }
}
```

- 키: 후보 날짜(`YYYY-MM-DD`). 후보가 아닌 날짜는 저장 거부(FR-014).
- `RANGES`: (합친 뒤) 구간 1 ~ 6개 [가설], 각 `[시작분, 끝분]`, 30의 배수, `0 ≤ 시작 < 끝 ≤ 1440`. 저장 전 정렬하고 겹치거나 맞닿은 구간을 합친다(FR-010).
- 키 없는 후보 날짜 = 그 날짜 "응답 안 함".
- 로그에는 참여자 id 와 구간 개수만(FR-034).

## 상태와 전이

```
                 만들 때 schedule 없음
   (방식 없음) ───────────────────────────────▶ 지금 흐름(바로 장소 추천)

   POLL · 미확정 ──방장 확정(R7 확인)──▶ POLL · 확정 ──방장 취소──▶ POLL · 미확정
        │  ▲                                    │
        │  └──── 방식 변경(HOST→POLL, 확정 풀림) ─┘(확정 상태에선 먼저 취소)
        ▼
   HOST · 확정(시간 저장 즉시) ──방장이 시간 변경──▶ HOST · 확정(attendance 모두 NULL)
```

| 동작 | 누가 | 조건 | 결과 |
| --- | --- | --- | --- |
| 방식 · 후보 저장 (`POLL`) | 방장 | 미확정 | 지운 날짜 키를 모든 참여자 `availability` 에서 제거(있으면 R7 확인) |
| 방식 · 시간 저장 (`HOST`) | 방장 | `POLL` 에서 오면 미확정이어야 함 | `time_*` 저장 · 확정, 모든 `attendance` NULL. `POLL` 응답이 있으면 R7 확인 후 `availability` 모두 NULL |
| `HOST → POLL` | 방장 | — | `time_*` NULL, 첫 후보 = 기존 `time_date`, `attendance` 모두 NULL |
| 가능 시간 저장 | 본인 · (주최자가 넣은 참여자면) 방장 | `POLL` · 미확정 · 후보 날짜 중 오늘 이후가 하나 이상 | `availability` 통째로 교체 |
| 시간 확정 | 방장 | `POLL` · 미확정 · 같은 날짜 연속 칸 · 후보 날짜 안 | `time_*` 저장(안 되는 사람 있으면 R7 확인) |
| 확정 취소 | 방장 | `POLL` · 확정 | `time_*` NULL. 장소 추천 · 투표 · 장소 확정은 그대로(FR-024) |
| 참석 표시 | 본인 · (주최자가 넣은 참여자면) 방장 | `HOST` | `attendance` 저장 |
| 장소 추천 시작 | 방장 | 방식 NULL 이거나 `time_date` 있음 | 아니면 409 `TIME_NOT_CONFIRMED` (FR-025) |

## 계산 결과 (저장하지 않음, research R5)

- **Grid**: 날짜 목록 × `[rangeStart, rangeEnd)` 30분 칸. 칸마다 `available`, `unavailable`, `noResponse` 참여자 id.
- **Block**: 같은 날짜 연속 칸 묶음 `{date, start, end, availableCount, availableIds}`.
- **allAvailable**: 가능 인원 == 전체 참여자 수인 칸의 묶음 목록.
- **best**: `allAvailable` 이 비었을 때 상위 3개 묶음(인원 → 길이 → 이른 시각).

## 기존과의 관계

- 참여자 삭제 · 모임 삭제 · 탈퇴: 칸이 행에 붙어 있어 함께 지워진다(FR-034, Edge Cases).
- 장소 확정(`confirmed_station_*`, D-54)과 약속 시간(`time_*`)은 독립이다.
- 내 모임 목록 질의(`member_meeting_link`, D-75)에 `time_date` · `time_start_min` 을 더해 읽는다(FR-031).
