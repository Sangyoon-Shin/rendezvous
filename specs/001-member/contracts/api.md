# API Contract: 001-member

- 모든 응답 오류 형식은 기존 `ErrorResponse(code, message, status, requestId, fieldErrors)`를 따른다.
- 회원 인증은 세션 쿠키. 상태 변경 요청은 `X-XSRF-TOKEN` 헤더가 필요하다(axios 자동).
- 비회원 토큰 인증(`Authorization: Bearer`)은 기존과 같다.

## 1. 로그인 · 로그아웃

| 메서드 · 경로 | 설명 | 응답 |
| --- | --- | --- |
| `GET /oauth2/authorization/kakao?redirect=/m/abc` | 카카오 로그인 시작 (Spring Security 제공). `redirect`는 랑데부 내부 경로만 허용, 세션에 보관 | 302 → 카카오 동의 화면 |
| `GET /login/oauth2/code/kakao?code&state` | 카카오가 돌려보내는 주소 (Spring Security 제공). state 검증 → 회원 찾기/만들기 → 세션 재발급 | 302 → 보관한 `redirect` (없으면 `/`) |
| (실패 · 취소) | 위 콜백에서 오류 | 302 → `/?login=cancelled` 또는 `/?login=failed` |
| `POST /api/auth/logout` | 로그아웃. 세션 무효화 | 204 |
| `POST /api/auth/dev-login` `{ "nickname": "상윤" }` | **개발 전용** (`app.auth.dev-login-enabled=true`일 때만 존재) | 200 `MeView` / 기본 설정에서는 404 |

## 2. 내 정보

| 메서드 · 경로 | 설명 | 응답 |
| --- | --- | --- |
| `GET /api/me` | 로그인 상태 확인 | 200 `MeView` / 비로그인 401 `UNAUTHORIZED` |
| `PATCH /api/me` `{ "nickname": "새이름" }` | 닉네임 변경 (1~20자) | 200 `MeView` / 400 `INVALID_INPUT` |
| `DELETE /api/me` | 탈퇴. 확정 전 주최 모임이 있으면 거부 | 204 / 409 `HOSTING_ACTIVE_MEETINGS` |

```json
// MeView — 카카오 회원번호는 내려주지 않는다
{ "id": 12, "nickname": "상윤", "createdAt": "2026-12-10T08:00:00Z" }
```

## 3. 내 장소

| 메서드 · 경로 | 설명 | 응답 |
| --- | --- | --- |
| `GET /api/me/places` | 내 장소 목록 (본인만) | 200 `SavedPlaceView[]` |
| `POST /api/me/places` | 장소 추가 | 201 `SavedPlaceView` / 409 `SAVED_PLACE_LIMIT` (10개 초과) |
| `PATCH /api/me/places/{id}` | 이름 · 위치 수정 | 200 / 404 (남의 장소도 404) |
| `DELETE /api/me/places/{id}` | 삭제 | 204 / 404 |

```json
// 요청 (POST, PATCH)
{ "label": "집", "displayName": "합정역 2호선", "lat": 37.5495, "lng": 126.9139 }
// SavedPlaceView
{ "id": 3, "label": "집", "displayName": "합정역 2호선", "lat": 37.5495, "lng": 126.9139 }
```

## 4. 내 모임

| 메서드 · 경로 | 설명 | 응답 |
| --- | --- | --- |
| `GET /api/me/meetings` | 내가 주최 · 참여한 모임, 최신순 | 200 `MyMeetingView[]` |
| `POST /api/me/participations/claim` `{ "shareToken", "participantToken" }` | 이 브라우저의 비회원 참여를 내 계정에 연결 | 200 / 409 `ALREADY_JOINED_AS_MEMBER` |

```json
// MyMeetingView
{
  "shareToken": "…",            // 모임을 여는 데 필요 (본인 목록에만, member_meeting_link — research R11)
  "title": "금요 저녁",
  "purposeLabel": "식사",
  "role": "HOST",               // HOST | PARTICIPANT
  "status": "CONFIRMED",        // OPEN | CONFIRMED
  "confirmedStationName": "종각",
  "createdAt": "2026-12-10T08:00:00Z"
}
```

## 5. 기존 모임 API 변경

| 경로 | 변경 |
| --- | --- |
| `POST /api/meetings` | **로그인 필수** (비로그인 401). 방장 = 로그인 회원. 응답의 `hostToken`은 `null` (R5) |
| `GET /api/meetings/{shareToken}` | 응답 `viewer`에 `isHost`(회원 방장 포함), `isMemberParticipant` 추가 |
| `POST /api/meetings/{shareToken}/participants` | 로그인 상태면 참여자를 회원에 연결. 이미 회원 참여자가 있으면 409 `ALREADY_JOINED_AS_MEMBER` (화면은 기존 참여자로 이동) |
| 방장 전용 (`PATCH`, `DELETE /api/meetings/{s}`, `participants/by-host`, `recommendations`, `confirmation`) | 방장 판단을 `Actor` 규칙(R5)으로 바꿈. 응답 형식은 같음 |
| 참여자 본인 (`PATCH/DELETE /api/participants/{id}`, `vote`) | 본인 판단을 `Actor` 규칙(R5)으로 바꿈 |
| `/api/prototype/**` (빠른 추천) | 변경 없음 (로그인 불필요, FR-016) |

## 6. 새 오류 코드

| 코드 | HTTP | 언제 |
| --- | --- | --- |
| `LOGIN_REQUIRED` | 401 | 회원 전용 동작을 비로그인으로 요청 (`UNAUTHORIZED`와 구분해 화면이 로그인 안내를 띄움) |
| `HOSTING_ACTIVE_MEETINGS` | 409 | 확정 전 주최 모임이 있는데 탈퇴 |
| `SAVED_PLACE_LIMIT` | 409 | 내 장소 10개 초과 |
| `ALREADY_JOINED_AS_MEMBER` | 409 | 같은 모임에 이미 회원 참여자가 있음 |
