# API Contracts: 006-departure-time

모든 응답은 `Cache-Control: no-store`. 오류 형식 · 인증(회원 세션 / 참여자 토큰 `Authorization: Bearer` / 방장 토큰 `X-Host-Token`) · CSRF 는 기존과 같다.

## 1. 귀가 마감 저장 — `PUT /api/participants/{id}/home-by`

요청:

```json
{ "homeBy": "23:00" }
```

- `homeBy`: `"HH:mm"`, 30분 단위, `00:00` ~ `23:30`. `null` 이면 지운다.
- 권한: 본인, 또는 방장이 직접 추가한 참여자에 한해 방장(`MeetingService.editable`). 아니면 403.
- 요청 제한: `HOME_BY_WRITE` 60/시간 [가설].
- 검증 실패: 400 `INVALID_INPUT` "귀가 마감은 30분 단위로 골라 주세요."

응답 200:

```json
{ "participantId": 293, "homeBy": "23:00" }
```

## 2. 모임 출발 · 귀가 — `GET /api/meetings/{share}/departures`

- 권한: 모임 참여자 · 방장. 초대 링크만 연 방문자 403.
- 경로 조회가 필요한 경우에만 `DEPARTURE_ROUTE` 60/시간 [가설]을 잰다.

준비 전 200:

```json
{ "ready": false, "reason": "NO_PLACE" }
```

`reason`: `NO_TIME`(시간 미확정, 예전 모임 포함) · `NO_PLACE`(장소 미확정).

준비됨 200:

```json
{
  "ready": true,
  "date": "2026-12-19", "start": "18:00", "end": "21:00",
  "placeName": "홍대입구",
  "source": "RECOMMENDATION",
  "rows": [
    {
      "participantId": 293, "nickname": "가영", "me": true,
      "status": "OK",
      "travelMinutes": 40,
      "leaveBy": { "time": "17:10", "dayOffset": 0 },
      "homeArrival": { "time": "21:40", "dayOffset": 0 },
      "homeBy": "23:00",
      "homeStatus": "OK",
      "attendance": null
    },
    {
      "participantId": 294, "nickname": "나영", "me": false,
      "status": "OK",
      "travelMinutes": 50,
      "leaveBy": { "time": "17:00", "dayOffset": 0 },
      "homeArrival": { "time": "21:50", "dayOffset": 0 },
      "homeBy": "21:30",
      "homeStatus": "LATE", "lateMinutes": 20,
      "leaveVenueBy": { "time": "20:40", "dayOffset": 0 },
      "attendance": "NO"
    },
    { "participantId": 295, "nickname": "다영", "me": false, "status": "NO_ORIGIN" }
  ]
}
```

- `source`: `RECOMMENDATION`(메모리의 확정 추천 결과) · `ROUTE`(경로 조회 · 캐시) — 화면 표시용 아님, 확인용.
- `status`: `OK` · `NO_ORIGIN`(출발지 없음 / 보관 기한 지남) · `ROUTE_FAILED`. `OK` 가 아니면 시각 칸이 없다.
- `homeStatus`: `NONE`(마감 없음) · `OK` · `LATE`. `deadlineBeforeEnd: true` 가 붙을 수 있다.
- 본인 줄이 먼저, 나머지는 참여 순.
- 원본 좌표 · 경로 구간 · 출발역 이름은 넣지 않는다.

## 3. 추천 결과 — `GET /api/recommendations/{id}` (기존, 칸 추가)

모임에 확정 시간이 있을 때만 붙는다. 없으면 기존 응답과 완전히 같다.

```json
{
  "cards": [{
    "homeLateCount": 1,
    "participants": [{
      "nickname": "나영", "durationMinutes": 50,
      "timing": {
        "leaveBy": { "time": "17:00", "dayOffset": 0 },
        "homeArrival": { "time": "21:50", "dayOffset": 0 },
        "homeBy": "21:30", "homeStatus": "LATE", "lateMinutes": 20
      }
    }]
  }]
}
```

- 값은 조회할 때마다 지금의 확정 시간 · 귀가 마감으로 다시 계산한다.
- 실행 뒤 이름이 바뀌었거나 빠진 참여자는 `timing` 이 없다.
- 방문자(참여 전)에게는 `timing` · `homeLateCount` 를 붙이지 않는다.

## 4. 모임 화면 — `GET /api/meetings/{share}` (바꾸지 않음)

구현 때 바꿈(12-15): 모임 응답에 귀가 마감을 더하지 않는다. 입력 칸은 2번 응답의 `homeBys`(참여자 id → "HH:mm" 또는 null, `ready` 와 무관하게 항상)로 채운다. 모임 응답은 5초마다 오가고 방문자도 받으므로 칸을 늘리지 않는다.

## 5. 내 모임 — `GET /api/me/meetings` (기존, 칸 추가)

`timeEnd`: `"21:00"` 또는 null. 나눔 · 정렬은 화면에서 한다.

## 6. 서버 안 공개 메서드 (W-7.2 용)

`DepartureService.saveHomeBy(long participantId, Actor actor, Integer minutes, String clientIp)` — 1번과 같은 검증 · 권한 · 요청 제한.
