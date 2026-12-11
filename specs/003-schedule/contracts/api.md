# API Contract: 003-schedule

- 오류 형식은 기존 `ErrorResponse(code, message, status, requestId, fieldErrors)`.
- 인증은 기존 모임 API 와 같다: 회원은 세션 쿠키(+ 변경 요청에 `X-XSRF-TOKEN`), 비회원 참여자 · 예전 방식 주최자는 `Authorization: Bearer`.
- 날짜는 `"YYYY-MM-DD"`, 시각은 `"HH:mm"`(30분 단위, 끝은 `"24:00"` 허용). 모두 한국 시간 기준 벽시계 값(research R3).
- 쓰기 요청은 `SCHEDULE_WRITE` IP당 시간당 120회 [가설] (research R9). 넘으면 429 `TOO_MANY_REQUESTS`.

## 1. 모임 만들기 (기존 요청에 칸 추가)

`POST /api/meetings` — `CreateMeetingRequest` 에 `schedule`(선택)을 더한다. 없으면 방식 없음(예전 흐름, research R8).

```json
// 참여자와 함께 정하기
{ "subpurposeCode": "MEAL_GENERAL", "title": "토요일 저녁",
  "schedule": { "mode": "POLL", "candidateDates": ["2026-12-13", "2026-12-14"] } }

// 방장이 정하기
{ "subpurposeCode": "MEAL_GENERAL",
  "schedule": { "mode": "HOST", "time": { "date": "2026-12-13", "start": "18:00", "end": "20:00" } } }
```

| 검증 실패 | 응답 |
| --- | --- |
| 지난 날짜 · 60일 [가설] 넘음 · 후보 0개 또는 15개 이상 · 중복 날짜 | 400 `INVALID_INPUT` (fieldErrors 에 칸) |
| 30분 단위 아님 · 시작 ≥ 끝 · 끝 > 24:00 | 400 `INVALID_INPUT` |

## 2. 일정 보기

`GET /api/meetings/{shareToken}/schedule` — 모임에 들어온 사람 누구나(공유 토큰). 방식이 없는 모임은 `mode: null` 만.

```json
// ScheduleView (POLL)
{
  "mode": "POLL",
  "candidateDates": ["2026-12-13", "2026-12-14"],
  "confirmedTime": null,                         // 확정되면 { "date", "start", "end", "confirmedAt" }
  "editable": true,                              // 지금 응답을 바꿀 수 있는가 (미확정 · 지나지 않은 후보 있음)
  "participants": [ { "id": 31, "nickname": "A", "responded": true }, { "id": 32, "nickname": "C", "responded": false } ],
  "myParticipantId": 31,
  "myAvailability": { "2026-12-13": { "type": "RANGES", "ranges": [ { "start": "18:00", "end": "22:00" } ] },
                      "2026-12-14": { "type": "NONE" } },
  "grid": {
    "start": "18:00", "end": "22:00", "slotMinutes": 30,
    "days": [
      { "date": "2026-12-13",
        "slots": [ { "start": "18:00", "available": [31, 33], "unavailable": [], "noResponse": [32] } ] }
    ]
  },
  "allAvailable": [ { "date": "2026-12-13", "start": "18:00", "end": "20:00", "availableCount": 3 } ],
  "best": [],                                    // allAvailable 이 비면 상위 3개 묶음 (research R5)
  "allDayCount": { "2026-12-13": 0, "2026-12-14": 1 },
  "attendance": null
}

// ScheduleView (HOST) — grid · allAvailable · best · myAvailability 는 null
{
  "mode": "HOST",
  "confirmedTime": { "date": "2026-12-13", "start": "18:00", "end": "20:00", "confirmedAt": "…" },
  "attendance": { "yes": [ { "id": 31, "nickname": "A" } ], "no": [ { "id": 33, "nickname": "B" } ],
                  "noResponse": [ { "id": 32, "nickname": "C" } ], "mine": "YES" }
}
```

- 닉네임 외 개인정보(출발지 · 좌표)는 넣지 않는다(FR-018).
- `grid` 의 참여자는 id 로 내려주고 이름은 `participants` 에서 찾는다(응답 크기).

## 3. 방식 · 후보 · 방장 시간 바꾸기 (방장)

`PUT /api/meetings/{shareToken}/schedule`

```json
{ "mode": "POLL", "candidateDates": ["2026-12-13", "2026-12-15"], "confirm": false }
{ "mode": "HOST", "time": { "date": "2026-12-13", "start": "19:00", "end": "21:00" }, "confirm": false }
```

| 경우 | 응답 |
| --- | --- |
| 저장됨 | 200 `{ "applied": true, "schedule": ScheduleView }` |
| 응답이 지워지거나 버려짐 · `confirm` 없음 | 200 `{ "applied": false, "confirmation": { "kind": "DROP_RESPONSES", "droppedResponses": 3 } }` (저장 안 함, research R7) |
| `POLL` 이 확정 상태 | 409 `CONFLICT` "확정을 먼저 취소해 주세요" |
| 방장 아님 | 401 `LOGIN_REQUIRED` · 403 `FORBIDDEN` (기존 `requireHost`) |

## 4. 가능 시간 응답 (POLL)

`PUT /api/participants/{id}/availability` — 본인, 또는 주최자가 넣은 참여자면 방장(D-56).

```json
{ "days": {
    "2026-12-13": { "type": "RANGES", "ranges": [ { "start": "12:00", "end": "14:00" }, { "start": "18:00", "end": "22:00" } ] },
    "2026-12-14": { "type": "ALL_DAY" },
    "2026-12-15": { "type": "NONE" } } }
```

| 경우 | 응답 |
| --- | --- |
| 저장됨(통째로 교체, 구간 합침) | 200 `ScheduleView` |
| 후보 아닌 날짜 · 구간 4개 이상 · 30분 단위 아님 · 시작 ≥ 끝 | 400 `INVALID_INPUT` |
| `POLL` 아님 · 시간 확정됨 · 후보 날짜 모두 지남 | 409 `CONFLICT` (각각 안내 문구) |
| 본인 아님 | 403 `FORBIDDEN` |

## 5. 시간 확정 · 취소 (방장, POLL)

`POST /api/meetings/{shareToken}/schedule/confirmation`

```json
{ "date": "2026-12-13", "start": "18:00", "end": "20:00", "confirm": false }
```

| 경우 | 응답 |
| --- | --- |
| 확정됨 | 200 `{ "applied": true, "schedule": ScheduleView }` |
| 안 되는 참여자가 있음 · `confirm` 없음 | 200 `{ "applied": false, "confirmation": { "kind": "UNAVAILABLE", "unavailableNicknames": ["B", "C"] } }` |
| 후보 날짜 아님 · 30분 단위 아님 · 시작 ≥ 끝 | 400 `INVALID_INPUT` |
| `POLL` 아님 · 이미 확정 | 409 `CONFLICT` |

`DELETE /api/meetings/{shareToken}/schedule/confirmation` — 200 `ScheduleView`. 장소 추천 · 투표 · 장소 확정은 그대로.

## 6. 참석 표시 (HOST)

`PUT /api/participants/{id}/attendance` `{ "answer": "YES" }` (`YES` · `NO`) — 권한은 4와 같다. 200 `ScheduleView` / `HOST` 모임이 아니면 409.

## 7. 기존 응답에 더하는 칸

- `MeetingView.schedule`: `{ "mode": "POLL" | "HOST" | null, "confirmedTime": { "date", "start", "end" } | null }` — 맨 위 약속 요약(FR-030)과 추천 버튼 상태.
- `POST /api/meetings/{shareToken}/recommendations`: 방식이 있고 시간이 확정 전이면 409 `CONFLICT` "먼저 시간을 정해 주세요"(FR-025).
- `MyMeetingView`(`GET /api/me/meetings`): `timeDate`, `timeStart` (확정 전이면 null, FR-031).

## 8. W-7.2 가 쓸 서비스 메서드 (HTTP 아님)

`ScheduleService` 의 `scheduleFor(meetingId)`(후보 날짜 · 확정 시간), `availabilityOf(participantId)`, `saveAvailability(participantId, days, actor)` — 위 4와 같은 검증을 거친다. W-7.2 의 `getMeetingSchedule` Tool 이 이 메서드를 부른다.
