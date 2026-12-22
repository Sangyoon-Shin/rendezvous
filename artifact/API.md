# 랑데부 API 설계서

[목차와 검색이 있는 HTML 열람본](index.html#API)

- 대상: 랑데부 백엔드 REST API (Spring Boot). 엔드포인트 **67개**
- 기준: 기본 실행 시 OpenAPI 63개, Spring Security 인증 경로 3개, 개발용 로그인 1개. 실제 컨트롤러 코드와 springdoc 이 만든 OpenAPI 문서 (`/v3/api-docs`). 요청·응답 필드 표는 OpenAPI 에서 자동으로 뽑았다.
- Swagger UI: 백엔드 실행 뒤 `http://localhost:8080/swagger-ui/index.html`

## 1. 공통 규칙

### 1-1. 기본

| 항목 | 내용 |
|---|---|
| Base URL | `http://localhost:8080` (프론트는 Vite 프록시로 같은 출처에서 호출) |
| 형식 | 요청·응답 모두 `application/json; charset=UTF-8` |
| 날짜·시간 | 일시 `2026-12-21T09:30:00Z`(ISO-8601), 날짜 `2026-12-24`, 시각 `19:30` (30분 단위) |
| 캐시 | 토큰·개인정보가 들어간 응답은 `Cache-Control: no-store` |

### 1-2. 인증과 권한

랑데부는 **계정 없이도 모임에 참여**할 수 있게 두 가지 방식을 함께 쓴다.

| 권한 표기 | 확인 방법 |
|---|---|
| 공개 | 인증 없음 (요청 수 제한만 적용) |
| 로그인 | 카카오 로그인 세션 쿠키. `/api/me/**` 는 Spring Security 가 막는다. 세션 쿠키로 상태를 바꾸는 요청(POST·PUT·PATCH·DELETE)은 CSRF 토큰(`XSRF-TOKEN` 쿠키 → `X-XSRF-TOKEN` 헤더) 필요 |
| 링크 소유자 | 경로의 `shareToken`(참여 링크)을 아는 사람 |
| 참여자 / 본인 | `Authorization: Bearer <participantToken>` 또는 그 참여자에 연결된 회원 세션. 본인은 자기 참여자 id 만 |
| 방장 | 모임을 만든 회원의 로그인 세션 |

토큰은 서버에 SHA-256 해시로만 저장한다. 참여자 토큰은 모임 참여 응답에서 한 번만 받는다.

### 1-3. 상태 코드

| 코드 | 의미 |
|---|---|
| 200 OK | 조회·수정 성공 |
| 201 Created | 생성 성공 (모임, 참여, 내 장소, 그룹) |
| 202 Accepted | 비동기 추천 작업 접수. 결과는 조회 API 로 받는다 |
| 204 No Content | 삭제 성공, 본문 없음 |
| 400 / 401 / 403 / 404 / 409 / 429 / 500 / 503 | 1-4 오류 코드 참고 |

### 1-4. 오류 응답

모든 오류는 같은 형식이다 (`GlobalExceptionHandler` → `ErrorResponse`).

```json
{
  "code": "INVALID_INPUT",
  "message": "요청 값이 올바르지 않습니다.",
  "status": 400,
  "path": "/api/meetings",
  "requestId": "3f2a…",
  "timestamp": "2026-12-21T12:00:00+09:00",
  "fieldErrors": [ { "field": "nickname", "reason": "크기가 0에서 20 사이여야 합니다" } ]
}
```

| code | HTTP | 언제 |
|---|---|---|
| `INVALID_INPUT` | 400 | 검증 실패 (`fieldErrors` 에 필드별 사유) |
| `MALFORMED_REQUEST` | 400 | JSON 을 해석할 수 없음 |
| `UNAUTHORIZED` | 401 | 토큰이 없거나 틀림 |
| `LOGIN_REQUIRED` | 401 | 로그인이 필요한 기능 |
| `FORBIDDEN` | 403 | 권한 없음 (방장 전용 등) |
| `RESOURCE_NOT_FOUND` | 404 | 모임·참여자·추천이 없음 |
| `METHOD_NOT_ALLOWED` | 405 | 지원하지 않는 메서드 |
| `CONFLICT` | 409 | 상태 충돌 (같은 닉네임, 진행 중인 추천 등) |
| `HOSTING_ACTIVE_MEETINGS` | 409 | 주최 중인 모임이 있어 탈퇴 불가 |
| `SAVED_PLACE_LIMIT` | 409 | 내 장소 개수 초과 |
| `ALREADY_JOINED_AS_MEMBER` | 409 | 이미 이 모임에 참여한 회원 |
| `TOO_MANY_REQUESTS` | 429 | IP 당 요청 제한 |
| `QUOTA_EXCEEDED` | 429 | 카카오 API 일일 한도 도달 |
| `INTERNAL_ERROR` | 500 | 서버 오류 |
| `SERVICE_UNAVAILABLE` | 503 | DB·외부 API 연결 불가 |

## 2. API 목록

| 기능 영역 | API 번호 | 기능 영역 | API 번호 |
|---|---|---|---|
| 인증 | API-01 ~ 04 | 일정 | API-39 ~ 44 |
| 회원 | API-05 ~ 13 | 출발 시각 | API-45 ~ 46 |
| 친구 | API-14 ~ 24 | AI | API-47 ~ 51 |
| 모임 | API-25 ~ 28 | 빠른 추천 | API-52 ~ 58 |
| 참여자 | API-29 ~ 32 | 장소 | API-59 ~ 61 |
| 추천 | API-33 ~ 34 | 운영 | API-62 |
| 투표 · 확정 | API-35 ~ 38 | 프로필 사진 | API-63 ~ 67 |

요구사항 열은 요구사항 정의서의 기능 번호다. API-30, 45, 47~49는 현재 화면에서 직접 호출하지 않는 서버 기능이다.

| No | 분류 | 메서드 | URI | 기능 | 권한 | 성공 | 요구사항 |
|---|---|---|---|---|---|---|---|
| API-01 | 인증 | `GET` | `/oauth2/authorization/kakao` | 카카오 로그인 시작 | 공개 | 302 | F1305, F1309 |
| API-02 | 인증 | `GET` | `/login/oauth2/code/kakao` | 카카오 로그인 콜백 | 공개 | 302 | F1305, F1309 |
| API-03 | 인증 | `POST` | `/api/auth/logout` | 로그아웃 | 로그인 | 204 | F1309 |
| API-04 | 인증 | `POST` | `/api/auth/dev-login` | 개발용 로그인 | 공개(개발) | 200 | - |
| API-05 | 회원 | `GET` | `/api/me` | 내 정보 조회 | 로그인 | 200 | F1306 |
| API-06 | 회원 | `PATCH` | `/api/me` | 내 정보 수정 | 로그인 | 200 | F1307 |
| API-07 | 회원 | `DELETE` | `/api/me` | 회원 탈퇴 | 로그인 | 204 | F1308 |
| API-08 | 회원 | `GET` | `/api/me/meetings` | 내 모임 목록 | 로그인 | 200 | F1302 |
| API-09 | 회원 | `GET` | `/api/me/places` | 내 장소 목록 | 로그인 | 200 | F1321 |
| API-10 | 회원 | `POST` | `/api/me/places` | 내 장소 추가 | 로그인 | 201 | F1321 |
| API-11 | 회원 | `PATCH` | `/api/me/places/{id}` | 내 장소 수정 | 로그인 | 200 | F1321 |
| API-12 | 회원 | `DELETE` | `/api/me/places/{id}` | 내 장소 삭제 | 로그인 | 204 | F1321 |
| API-13 | 회원 | `POST` | `/api/me/participations/claim` | 비회원 참여를 내 계정에 연결 | 로그인 | 200 | F1322 |
| API-14 | 친구 | `GET` | `/api/me/friends` | 친구 화면 조회 | 로그인 | 200 | F1323 |
| API-15 | 친구 | `POST` | `/api/me/friends/requests` | 친구 요청 | 로그인 | 200 | F1323 |
| API-16 | 친구 | `POST` | `/api/me/friends/requests/{code}/accept` | 친구 요청 수락 | 로그인 | 200 | F1323 |
| API-17 | 친구 | `DELETE` | `/api/me/friends/requests/{code}` | 친구 요청 취소·거절 | 로그인 | 204 | F1323 |
| API-18 | 친구 | `DELETE` | `/api/me/friends/{code}` | 친구 끊기 | 로그인 | 204 | F1323 |
| API-19 | 친구 | `PUT` | `/api/me/friends/{code}/favorite` | 즐겨찾기 설정 | 로그인 | 204 | F1324 |
| API-20 | 친구 | `PUT` | `/api/me/friends/{code}/groups` | 친구의 그룹 지정 | 로그인 | 204 | F1324 |
| API-21 | 친구 | `POST` | `/api/me/friends/groups` | 그룹 만들기 | 로그인 | 201 | F1324 |
| API-22 | 친구 | `PATCH` | `/api/me/friends/groups/{id}` | 그룹 이름 바꾸기 | 로그인 | 204 | F1324 |
| API-23 | 친구 | `DELETE` | `/api/me/friends/groups/{id}` | 그룹 삭제 | 로그인 | 204 | F1324 |
| API-24 | 친구 | `POST` | `/api/meetings/{shareToken}/invites` | 친구를 모임에 초대 | 방장 | 200 | F1325 |
| API-25 | 모임 | `POST` | `/api/meetings` | 모임 만들기 | 로그인 | 201 | F1301 |
| API-26 | 모임 | `GET` | `/api/meetings/{shareToken}` | 모임 조회 | 링크 소유자 | 200 | F1302 |
| API-27 | 모임 | `PATCH` | `/api/meetings/{shareToken}` | 모임 수정 | 방장 | 200 | F1303 |
| API-28 | 모임 | `DELETE` | `/api/meetings/{shareToken}` | 모임 삭제 | 방장 | 204 | F1304 |
| API-29 | 참여자 | `POST` | `/api/meetings/{shareToken}/participants` | 모임 참여 | 링크 소유자 | 201 | F1311 |
| API-30 | 참여자 | `POST` | `/api/meetings/{shareToken}/participants/by-host` | 방장이 참여자 대신 추가 | 방장 | 201 | F1313 |
| API-31 | 참여자 | `PATCH` | `/api/participants/{id}` | 참여자 조건 수정 | 본인 또는 대리 등록한 방장 | 200 | F1312 |
| API-32 | 참여자 | `DELETE` | `/api/participants/{id}` | 참여자 빼기 | 본인·방장 | 204 | F1312 |
| API-33 | 추천 | `POST` | `/api/meetings/{shareToken}/recommendations` | 모임 추천 시작 | 방장 | 202 | F1331, F1333 |
| API-34 | 추천 | `GET` | `/api/recommendations/{id}` | 모임 추천 조회 | 링크 소유자 | 200 | F1331, F1332, F1333 |
| API-35 | 투표·확정 | `POST` | `/api/meetings/{shareToken}/vote` | 장소 투표 | 참여자 | 200 | F1315 |
| API-36 | 투표·확정 | `DELETE` | `/api/meetings/{shareToken}/vote` | 투표 취소 | 참여자 | 200 | F1315 |
| API-37 | 투표·확정 | `POST` | `/api/meetings/{shareToken}/confirmation` | 장소 확정 | 방장 | 200 | F1316 |
| API-38 | 투표·확정 | `DELETE` | `/api/meetings/{shareToken}/confirmation` | 장소 확정 취소 | 방장 | 200 | F1316 |
| API-39 | 일정 | `GET` | `/api/meetings/{shareToken}/schedule` | 일정 조회 | 링크 소유자 | 200 | F1317, F1318 |
| API-40 | 일정 | `PUT` | `/api/meetings/{shareToken}/schedule` | 일정 방식 변경 | 방장 | 200 | F1317 |
| API-41 | 일정 | `PUT` | `/api/participants/{id}/availability` | 가능 시간 입력 | 본인 또는 대리 등록한 방장 | 200 | F1318 |
| API-42 | 일정 | `POST` | `/api/meetings/{shareToken}/schedule/confirmation` | 시간 확정 | 방장 | 200 | F1317 |
| API-43 | 일정 | `DELETE` | `/api/meetings/{shareToken}/schedule/confirmation` | 시간 확정 취소 | 방장 | 200 | F1317 |
| API-44 | 일정 | `PUT` | `/api/participants/{id}/attendance` | 참석 여부 | 본인 또는 대리 등록한 방장 | 200 | F1319 |
| API-45 | 출발 시각 | `PUT` | `/api/participants/{id}/home-by` | 귀가 마감 입력 | 본인 또는 대리 등록한 방장 | 200 | F1320 |
| API-46 | 출발 시각 | `GET` | `/api/meetings/{shareToken}/departures` | 사람별 출발 시각 | 참여자·방장 | 200 | F1338 |
| API-47 | AI | `POST` | `/api/participants/{id}/conditions/preview` | 자연어 조건 미리보기 | 본인 | 200 | F1310, F1342 |
| API-48 | AI | `POST` | `/api/participants/{id}/conditions/apply` | 자연어 조건 적용 | 본인 | 200 | F1310, F1342 |
| API-49 | AI | `DELETE` | `/api/meetings/{shareToken}/suggestions/{id}` | 참여자 제안 지우기 | 방장 | 204 | F1342 |
| API-50 | AI | `POST` | `/api/prototype/purposes/interpret` | 직접 입력 목적 해석 | 공개 | 200 | F1310, F1341 |
| API-51 | AI | `GET` | `/api/areas/{areaId}/story` | 상권 소개글 | 공개 | 200 / 204 | F1343 |
| API-52 | 빠른 추천 | `GET` | `/api/prototype/stations` | 역 목록 | 공개 | 200 | F1337 |
| API-53 | 빠른 추천 | `GET` | `/api/prototype/purposes` | 모임 목적 목록 | 공개 | 200 | F1301, F1337 |
| API-54 | 빠른 추천 | `POST` | `/api/prototype/recommendation-jobs` | 빠른 추천 시작 | 공개 | 202 | F1333, F1337 |
| API-55 | 빠른 추천 | `GET` | `/api/prototype/recommendation-jobs/{jobId}` | 빠른 추천 조회 | 공개 | 200 | F1333, F1337 |
| API-56 | 빠른 추천 | `POST` | `/api/prototype/recommendations` | 추천 (동기) | 공개 | 200 | F1337 |
| API-57 | 빠른 추천 | `POST` | `/api/prototype/recommendations/midpoint` | 중간 지점 추천 (동기) | 공개 | 200 | F1337 |
| API-58 | 빠른 추천 | `GET` | `/api/prototype/quota` | 외부 API 사용량 | 공개 | 200 | F1337 |
| API-59 | 장소 | `GET` | `/api/locations/search` | 출발지 검색 | 공개 | 200 | F1334 |
| API-60 | 장소 | `GET` | `/api/locations/nearby` | 주변 가게 검색 | 공개 | 200 | F1335 |
| API-61 | 장소 | `GET` | `/api/locations/place-photo` | 가게 사진 | 공개 | 200 | F1335 |
| API-62 | 운영 | `GET` | `/api/health` | 상태 확인 | 공개 | 200 / 503 | - |
| API-63 | 프로필 사진 | `GET` | `/api/me/avatar/info` | 내 사진 버전 | 로그인 | 200 | F1326 |
| API-64 | 프로필 사진 | `GET` | `/api/me/avatar` | 내 사진 보기 | 로그인 | 200 | F1326 |
| API-65 | 프로필 사진 | `PUT` | `/api/me/avatar` | 내 사진 올리기 | 로그인 | 204 | F1326 |
| API-66 | 프로필 사진 | `DELETE` | `/api/me/avatar` | 내 사진 지우기 | 로그인 | 204 | F1326 |
| API-67 | 프로필 사진 | `GET` | `/api/me/friends/{code}/avatar` | 친구 사진 보기 | 로그인 | 200 | F1326 |

## 3. API 상세

### 인증

#### API-01 카카오 로그인 시작

`GET /oauth2/authorization/kakao` · 권한: 공개 · 성공: 302 · 요구사항: F1305, F1309

카카오 로그인 화면으로 보낸다. 처음 로그인하면 회원으로 가입된다.

Spring Security 가 처리하는 주소라 OpenAPI 문서에는 없다.

#### API-02 카카오 로그인 콜백

`GET /login/oauth2/code/kakao` · 권한: 공개 · 성공: 302 · 요구사항: F1305, F1309

카카오가 돌려보내는 주소. 회원을 만들거나 찾은 뒤 세션을 만들고 원래 화면으로 보낸다.

Spring Security 가 처리하는 주소라 OpenAPI 문서에는 없다.

#### API-03 로그아웃

`POST /api/auth/logout` · 권한: 로그인 · 성공: 204 · 요구사항: F1309

세션을 끊는다.

Spring Security 가 처리하는 주소라 OpenAPI 문서에는 없다.

#### API-04 개발용 로그인

`POST /api/auth/dev-login` · 권한: 공개(개발) · 성공: 200

카카오 키 없이 시험할 때만 켠다 (`DEV_LOGIN_ENABLED=true`). 배포에서는 꺼진다.

**Request Body** `DevLoginRequest`

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `nickname` | string | O | 최대 20자 |

**Response** `MeView` — 필드는 4절

### 회원

#### API-05 내 정보 조회

`GET /api/me` · 권한: 로그인 · 성공: 200 · 요구사항: F1306

로그인한 회원의 기본 정보.

**Response** `MeView` — 필드는 4절

#### API-06 내 정보 수정

`PATCH /api/me` · 권한: 로그인 · 성공: 200 · 요구사항: F1307

닉네임만 바꿀 수 있다 (카카오 회원번호·가입일은 수정 불가).

**Request Body** `UpdateMeRequest`

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `nickname` | string | O | 최대 20자 |

**Response** `MeView` — 필드는 4절

#### API-07 회원 탈퇴

`DELETE /api/me` · 권한: 로그인 · 성공: 204 · 요구사항: F1308

카카오 연결을 끊고 회원을 지운다. 주최 중인 모임이 남아 있으면 409.

**Response** 본문 없음

#### API-08 내 모임 목록

`GET /api/me/meetings` · 권한: 로그인 · 성공: 200 · 요구사항: F1302

내가 만들었거나 참여·초대받은 모임.

**Response** `MyMeetingView[]` — 필드는 4절

#### API-09 내 장소 목록

`GET /api/me/places` · 권한: 로그인 · 성공: 200 · 요구사항: F1321

자주 쓰는 출발지(집, 회사 등).

**Response** `SavedPlaceView[]` — 필드는 4절

#### API-10 내 장소 추가

`POST /api/me/places` · 권한: 로그인 · 성공: 201 · 요구사항: F1321

개수 상한을 넘으면 409.

**Request Body** `SavedPlaceRequest`

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `label` | string | O | 최대 20자 |
| `displayName` | string | O | 최대 100자 |
| `lat` | double | O | 33.0 ~ 39.0 |
| `lng` | double | O | 124.0 ~ 132.0 |

**Response** `SavedPlaceView` — 필드는 4절

#### API-11 내 장소 수정

`PATCH /api/me/places/{id}` · 권한: 로그인 · 성공: 200 · 요구사항: F1321

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `id` | Path | long | O | 대상 id (참여자 · 장소 · 그룹 · 추천) |

**Request Body** `SavedPlaceRequest`

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `label` | string | O | 최대 20자 |
| `displayName` | string | O | 최대 100자 |
| `lat` | double | O | 33.0 ~ 39.0 |
| `lng` | double | O | 124.0 ~ 132.0 |

**Response** `SavedPlaceView` — 필드는 4절

#### API-12 내 장소 삭제

`DELETE /api/me/places/{id}` · 권한: 로그인 · 성공: 204 · 요구사항: F1321

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `id` | Path | long | O | 대상 id (참여자 · 장소 · 그룹 · 추천) |

**Response** 본문 없음

#### API-13 비회원 참여를 내 계정에 연결

`POST /api/me/participations/claim` · 권한: 로그인 · 성공: 200 · 요구사항: F1322

로그인 전에 참여자 토큰으로 참여한 기록을 회원에 붙인다.

**Request Body** `ClaimRequest`

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `shareToken` | string | O | 최대 100자 |
| `participantToken` | string | O | 최대 100자 |

**Response** `ParticipantView` — 필드는 4절

### 친구

#### API-14 친구 화면 조회

`GET /api/me/friends` · 권한: 로그인 · 성공: 200 · 요구사항: F1323

내 친구 코드, 친구, 받은·보낸 요청, 그룹.

**Response** `FriendsView` — 필드는 4절

#### API-15 친구 요청

`POST /api/me/friends/requests` · 권한: 로그인 · 성공: 200 · 요구사항: F1323

상대 친구 코드로 요청한다. 상대도 나에게 요청했으면 바로 친구가 된다.

**Request Body** `CodeRequest`

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `code` | string | O | 최대 12자 |

**Response** `RequestResult` — 필드는 4절

#### API-16 친구 요청 수락

`POST /api/me/friends/requests/{code}/accept` · 권한: 로그인 · 성공: 200 · 요구사항: F1323

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `code` | Path | string | O | 상대의 친구 코드 |

**Response** `PersonView` — 필드는 4절

#### API-17 친구 요청 취소·거절

`DELETE /api/me/friends/requests/{code}` · 권한: 로그인 · 성공: 204 · 요구사항: F1323

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `code` | Path | string | O | 상대의 친구 코드 |

**Response** 본문 없음

#### API-18 친구 끊기

`DELETE /api/me/friends/{code}` · 권한: 로그인 · 성공: 204 · 요구사항: F1323

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `code` | Path | string | O | 상대의 친구 코드 |

**Response** 본문 없음

#### API-19 즐겨찾기 설정

`PUT /api/me/friends/{code}/favorite` · 권한: 로그인 · 성공: 204 · 요구사항: F1324

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `code` | Path | string | O | 상대의 친구 코드 |

**Request Body** `FavoriteRequest`

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `favorite` | boolean | O |  |

**Response** 본문 없음

#### API-20 친구의 그룹 지정

`PUT /api/me/friends/{code}/groups` · 권한: 로그인 · 성공: 204 · 요구사항: F1324

보낸 그룹 목록으로 통째로 바꾼다.

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `code` | Path | string | O | 상대의 친구 코드 |

**Request Body** `GroupsRequest`

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `groupIds` | long[] | O |  |

**Response** 본문 없음

#### API-21 그룹 만들기

`POST /api/me/friends/groups` · 권한: 로그인 · 성공: 201 · 요구사항: F1324

**Request Body** `GroupRequest`

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `name` | string | O | 최대 12자 |

**Response** `GroupView` — 필드는 4절

#### API-22 그룹 이름 바꾸기

`PATCH /api/me/friends/groups/{id}` · 권한: 로그인 · 성공: 204 · 요구사항: F1324

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `id` | Path | long | O | 대상 id (참여자 · 장소 · 그룹 · 추천) |

**Request Body** `GroupRequest`

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `name` | string | O | 최대 12자 |

**Response** 본문 없음

#### API-23 그룹 삭제

`DELETE /api/me/friends/groups/{id}` · 권한: 로그인 · 성공: 204 · 요구사항: F1324

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `id` | Path | long | O | 대상 id (참여자 · 장소 · 그룹 · 추천) |

**Response** 본문 없음

#### API-24 친구를 모임에 초대

`POST /api/meetings/{shareToken}/invites` · 권한: 방장 · 성공: 200 · 요구사항: F1325

초대받은 친구의 "내 모임"에 표시된다.

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | Path | string | O | 모임 참여 링크 토큰 |
| `Authorization` | Header | string |  | `Bearer <participantToken>` (회원은 세션으로 대신) |

**Request Body** `InviteRequest`

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `codes` | string[] | O | 항목당 최대 12자 |

**Response** `InviteResult` — 필드는 4절

### 모임

#### API-25 모임 만들기

`POST /api/meetings` · 권한: 로그인 · 성공: 201 · 요구사항: F1301

목적·제목·일정 방식을 정해 만든다. 응답의 `shareToken` 이 참여 링크가 된다.

**Request Body** `CreateMeetingRequest`

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `subpurposeCode` | string | O | SOCIAL_GENERAL \| DINING_MEAL \| DRINKING_GENERAL \| CAFE_TALK \| HOBBY_KARAOKE \| STUDY_GROUP \| SPORTS_INDOOR \| HOBBY_BOARDGAME |
| `title` | string |  | 최대 40자 |
| `customPurpose` | CustomPurpose |  |  |
| `schedule` | ScheduleInput |  |  |

**Response** `CreateMeetingResponse` — 필드는 4절

#### API-26 모임 조회

`GET /api/meetings/{shareToken}` · 권한: 링크 소유자 · 성공: 200 · 요구사항: F1302

참여자, 최근 추천, 투표·확정, 일정 요약. 참여자 토큰을 보내면 `me` 표시.

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | Path | string | O | 모임 참여 링크 토큰 |
| `Authorization` | Header | string |  | `Bearer <participantToken>` (회원은 세션으로 대신) |

**Response** `MeetingView` — 필드는 4절

#### API-27 모임 수정

`PATCH /api/meetings/{shareToken}` · 권한: 방장 · 성공: 200 · 요구사항: F1303

목적·제목·직접 입력 목적.

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | Path | string | O | 모임 참여 링크 토큰 |
| `Authorization` | Header | string |  | `Bearer <participantToken>` (회원은 세션으로 대신) |

**Request Body** `UpdateMeetingRequest`

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `subpurposeCode` | string |  | SOCIAL_GENERAL \| DINING_MEAL \| DRINKING_GENERAL \| CAFE_TALK \| HOBBY_KARAOKE \| STUDY_GROUP \| SPORTS_INDOOR \| HOBBY_BOARDGAME |
| `title` | string |  | 최대 40자 |
| `customPurpose` | CustomPurpose |  |  |

**Response** `MeetingView` — 필드는 4절

#### API-28 모임 삭제

`DELETE /api/meetings/{shareToken}` · 권한: 방장 · 성공: 204 · 요구사항: F1304

참여자·추천·투표까지 함께 지운다.

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | Path | string | O | 모임 참여 링크 토큰 |
| `Authorization` | Header | string |  | `Bearer <participantToken>` (회원은 세션으로 대신) |

**Response** 본문 없음

### 참여자

#### API-29 모임 참여

`POST /api/meetings/{shareToken}/participants` · 권한: 링크 소유자 · 성공: 201 · 요구사항: F1311

닉네임·출발지·이동 조건을 넣는다. 비회원도 가능하며, 응답의 `participantToken` 으로 이후 본인을 확인한다.

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | Path | string | O | 모임 참여 링크 토큰 |

**Request Body** `JoinRequest`

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `nickname` | string | O | 최대 20자 |
| `origin` | Origin |  |  |
| `originStationId` | string |  | 최대 16자 |
| `maxTravelMinutes` | int |  | 10 ~ 180 |
| `maxTransfers` | int |  | 0 ~ 5 |
| `maxWalkingMinutes` | int |  | 0 ~ 60 |
| `preference` | string |  | OPTIMAL \| SUBWAY_FIRST \| BUS_FIRST \| MIN_TRANSFER |
| `shareRoute` | boolean |  |  |

**Response** `JoinResponse` — 필드는 4절

#### API-30 방장이 참여자 대신 추가

`POST /api/meetings/{shareToken}/participants/by-host` · 권한: 방장 · 성공: 201 · 요구사항: F1313

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | Path | string | O | 모임 참여 링크 토큰 |
| `Authorization` | Header | string |  | `Bearer <participantToken>` (회원은 세션으로 대신) |

**Request Body** `JoinRequest`

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `nickname` | string | O | 최대 20자 |
| `origin` | Origin |  |  |
| `originStationId` | string |  | 최대 16자 |
| `maxTravelMinutes` | int |  | 10 ~ 180 |
| `maxTransfers` | int |  | 0 ~ 5 |
| `maxWalkingMinutes` | int |  | 0 ~ 60 |
| `preference` | string |  | OPTIMAL \| SUBWAY_FIRST \| BUS_FIRST \| MIN_TRANSFER |
| `shareRoute` | boolean |  |  |

**Response** `ParticipantView` — 필드는 4절

#### API-31 참여자 조건 수정

`PATCH /api/participants/{id}` · 권한: 본인 또는 대리 등록한 방장 · 성공: 200 · 요구사항: F1312

보낸 항목만 바꾼다. `clear…` 로 제한 해제.

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `id` | Path | long | O | 대상 id (참여자 · 장소 · 그룹 · 추천) |
| `Authorization` | Header | string |  | `Bearer <participantToken>` (회원은 세션으로 대신) |

**Request Body** `UpdateParticipantRequest`

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `nickname` | string |  | 최소 1자, 최대 20자 |
| `origin` | Origin |  |  |
| `originStationId` | string |  | 최대 16자 |
| `maxTravelMinutes` | int |  | 10 ~ 180 |
| `maxTransfers` | int |  | 0 ~ 5 |
| `clearMaxTransfers` | boolean |  |  |
| `maxWalkingMinutes` | int |  | 0 ~ 60 |
| `clearMaxWalkingMinutes` | boolean |  |  |
| `preference` | string |  | OPTIMAL \| SUBWAY_FIRST \| BUS_FIRST \| MIN_TRANSFER |
| `shareRoute` | boolean |  |  |

**Response** `ParticipantView` — 필드는 4절

#### API-32 참여자 빼기

`DELETE /api/participants/{id}` · 권한: 본인·방장 · 성공: 204 · 요구사항: F1312

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `id` | Path | long | O | 대상 id (참여자 · 장소 · 그룹 · 추천) |
| `Authorization` | Header | string |  | `Bearer <participantToken>` (회원은 세션으로 대신) |

**Response** 본문 없음

### 추천

#### API-33 모임 추천 시작

`POST /api/meetings/{shareToken}/recommendations` · 권한: 방장 · 성공: 202 · 요구사항: F1331, F1333

비동기 작업을 만들고 바로 돌려준다. 진행 상황은 추천 조회로 확인.

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | Path | string | O | 모임 참여 링크 토큰 |
| `Authorization` | Header | string |  | `Bearer <participantToken>` (회원은 세션으로 대신) |
| `method` | Query | string |  | `PURPOSE_FIT`(기본, 목적 맞춤) \| `MIDPOINT`(중간 지점) |

**Request Body** `RecommendRequest`

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `excludeStationIds` | string[] |  | 항목당 최대 16자 |

**Response** `JobView` — 필드는 4절

#### API-34 모임 추천 조회

`GET /api/recommendations/{id}` · 권한: 링크 소유자 · 성공: 200 · 요구사항: F1331, F1332, F1333

진행 단계·결과 카드. `X-Share-Token` 필수.

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `id` | Path | string | O | 대상 id (참여자 · 장소 · 그룹 · 추천) |
| `X-Share-Token` | Header | string |  | 모임 참여 링크 토큰 |
| `Authorization` | Header | string |  | `Bearer <participantToken>` (회원은 세션으로 대신) |
| `X-Host-Token` | Header | string |  | (옛 비회원 방장용) |

**Response** `JobView` — 필드는 4절

### 투표·확정

#### API-35 장소 투표

`POST /api/meetings/{shareToken}/vote` · 권한: 참여자 · 성공: 200 · 요구사항: F1315

가장 최근 추천의 후보 중 하나에 한 표. 다시 보내면 바뀐다.

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | Path | string | O | 모임 참여 링크 토큰 |
| `Authorization` | Header | string |  | `Bearer <participantToken>` (회원은 세션으로 대신) |

**Request Body** `PickRequest`

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `recommendationId` | string | O | 최대 32자 |
| `stationGroupId` | string | O | 최대 16자 |

**Response** `MeetingView` — 필드는 4절

#### API-36 투표 취소

`DELETE /api/meetings/{shareToken}/vote` · 권한: 참여자 · 성공: 200 · 요구사항: F1315

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | Path | string | O | 모임 참여 링크 토큰 |
| `Authorization` | Header | string |  | `Bearer <participantToken>` (회원은 세션으로 대신) |

**Response** `MeetingView` — 필드는 4절

#### API-37 장소 확정

`POST /api/meetings/{shareToken}/confirmation` · 권한: 방장 · 성공: 200 · 요구사항: F1316

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | Path | string | O | 모임 참여 링크 토큰 |
| `Authorization` | Header | string |  | `Bearer <participantToken>` (회원은 세션으로 대신) |

**Request Body** `PickRequest`

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `recommendationId` | string | O | 최대 32자 |
| `stationGroupId` | string | O | 최대 16자 |

**Response** `MeetingView` — 필드는 4절

#### API-38 장소 확정 취소

`DELETE /api/meetings/{shareToken}/confirmation` · 권한: 방장 · 성공: 200 · 요구사항: F1316

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | Path | string | O | 모임 참여 링크 토큰 |
| `Authorization` | Header | string |  | `Bearer <participantToken>` (회원은 세션으로 대신) |

**Response** `MeetingView` — 필드는 4절

### 일정

#### API-39 일정 조회

`GET /api/meetings/{shareToken}/schedule` · 권한: 링크 소유자 · 성공: 200 · 요구사항: F1317, F1318

후보 날짜, 30분 단위 가능 시간 표, 모두 되는 시간, 참석 여부.

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | Path | string | O | 모임 참여 링크 토큰 |
| `Authorization` | Header | string |  | `Bearer <participantToken>` (회원은 세션으로 대신) |

**Response** `ScheduleView` — 필드는 4절

#### API-40 일정 방식 변경

`PUT /api/meetings/{shareToken}/schedule` · 권한: 방장 · 성공: 200 · 요구사항: F1317

날짜 투표(POLL) 또는 방장 지정(HOST).

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | Path | string | O | 모임 참여 링크 토큰 |
| `Authorization` | Header | string |  | `Bearer <participantToken>` (회원은 세션으로 대신) |

**Request Body** `UpdateScheduleRequest`

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `mode` | string | O | POLL \| HOST |
| `candidateDates` | string[] |  |  |
| `time` | TimeInput |  |  |
| `confirm` | boolean |  |  |

**Response** `ApplyResult` — 필드는 4절

#### API-41 가능 시간 입력

`PUT /api/participants/{id}/availability` · 권한: 본인 또는 대리 등록한 방장 · 성공: 200 · 요구사항: F1318

날짜별로 시간대·종일·불가를 넣는다.

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `id` | Path | long | O | 대상 id (참여자 · 장소 · 그룹 · 추천) |
| `Authorization` | Header | string |  | `Bearer <participantToken>` (회원은 세션으로 대신) |

**Request Body** `AvailabilityRequest`

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `days` | object | O |  |

**Response** `ScheduleView` — 필드는 4절

#### API-42 시간 확정

`POST /api/meetings/{shareToken}/schedule/confirmation` · 권한: 방장 · 성공: 200 · 요구사항: F1317

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | Path | string | O | 모임 참여 링크 토큰 |
| `Authorization` | Header | string |  | `Bearer <participantToken>` (회원은 세션으로 대신) |

**Request Body** `ConfirmTimeRequest`

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `date` | string | O |  |
| `start` | string | O |  |
| `end` | string | O |  |
| `confirm` | boolean |  |  |

**Response** `ApplyResult` — 필드는 4절

#### API-43 시간 확정 취소

`DELETE /api/meetings/{shareToken}/schedule/confirmation` · 권한: 방장 · 성공: 200 · 요구사항: F1317

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | Path | string | O | 모임 참여 링크 토큰 |
| `Authorization` | Header | string |  | `Bearer <participantToken>` (회원은 세션으로 대신) |

**Response** `ScheduleView` — 필드는 4절

#### API-44 참석 여부

`PUT /api/participants/{id}/attendance` · 권한: 본인 또는 대리 등록한 방장 · 성공: 200 · 요구사항: F1319

방장이 처음부터 시간을 지정한 모임(HOST)에서 참석 여부를 기록한다.

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `id` | Path | long | O | 대상 id (참여자 · 장소 · 그룹 · 추천) |
| `Authorization` | Header | string |  | `Bearer <participantToken>` (회원은 세션으로 대신) |

**Request Body** `AttendanceRequest`

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `answer` | string | O | YES \| NO |

**Response** `ScheduleView` — 필드는 4절

### 출발 시각

#### API-45 귀가 마감 입력

`PUT /api/participants/{id}/home-by` · 권한: 본인 또는 대리 등록한 방장 · 성공: 200 · 요구사항: F1320

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `id` | Path | long | O | 대상 id (참여자 · 장소 · 그룹 · 추천) |
| `Authorization` | Header | string |  | `Bearer <participantToken>` (회원은 세션으로 대신) |

**Request Body** `HomeByRequest`

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `homeBy` | string |  | 형식 `^\d{2}:\d{2}$` |

**Response** `HomeByView` — 필드는 4절

#### API-46 사람별 출발 시각

`GET /api/meetings/{shareToken}/departures` · 권한: 참여자·방장 · 성공: 200 · 요구사항: F1338

확정 장소·시간 기준으로 늦어도 출발할 시각과 귀가 예상 시각.

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | Path | string | O | 모임 참여 링크 토큰 |
| `Authorization` | Header | string |  | `Bearer <participantToken>` (회원은 세션으로 대신) |

**Response** `DeparturesView` — 필드는 4절

### AI

#### API-47 자연어 조건 미리보기

`POST /api/participants/{id}/conditions/preview` · 권한: 본인 · 성공: 200 · 요구사항: F1310, F1342

한 문장을 AI(Spring AI + Tool)가 출발역·이동 조건·가능 시간으로 바꿔 보여 준다. 저장은 하지 않는다.

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `id` | Path | long | O | 대상 id (참여자 · 장소 · 그룹 · 추천) |
| `Authorization` | Header | string |  | `Bearer <participantToken>` (회원은 세션으로 대신) |

**Request Body** `PreviewRequest`

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `text` | string | O | 최대 200자 |

**Response** `Preview` — 필드는 4절

#### API-48 자연어 조건 적용

`POST /api/participants/{id}/conditions/apply` · 권한: 본인 · 성공: 200 · 요구사항: F1310, F1342

미리보기에서 사용자가 확인한 `patch` 를 저장한다.

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `id` | Path | long | O | 대상 id (참여자 · 장소 · 그룹 · 추천) |
| `Authorization` | Header | string |  | `Bearer <participantToken>` (회원은 세션으로 대신) |

**Request Body** `Patch`

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `maxTravelMinutes` | int |  | 10 ~ 180 |
| `maxTransfers` | int |  | 0 ~ 5 |
| `clearMaxTransfers` | boolean |  |  |
| `maxWalkingMinutes` | int |  | 0 ~ 60 |
| `clearMaxWalkingMinutes` | boolean |  |  |
| `preference` | string |  | 최대 16자 |
| `excludeStationIds` | string[] |  | 항목당 최대 16자 |
| `purposeHint` | string |  | 최대 40자 |
| `availability` | DayPatch[] |  |  |
| `homeBy` | string |  | 최대 5자 |
| `clearHomeBy` | boolean |  |  |

**Response** `ApplyResult` — 필드는 4절

#### API-49 참여자 제안 지우기

`DELETE /api/meetings/{shareToken}/suggestions/{id}` · 권한: 방장 · 성공: 204 · 요구사항: F1342

AI 해석 중 생긴 목적·장소 제안을 방장이 지운다.

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | Path | string | O | 모임 참여 링크 토큰 |
| `id` | Path | long | O | 대상 id (참여자 · 장소 · 그룹 · 추천) |
| `Authorization` | Header | string |  | `Bearer <participantToken>` (회원은 세션으로 대신) |

**Response** 본문 없음

#### API-50 직접 입력 목적 해석

`POST /api/prototype/purposes/interpret` · 권한: 공개 · 성공: 200 · 요구사항: F1310, F1341

"보드게임 카페" 같은 말을 사전 → 없으면 LLM 순서로 테마·검색어로 바꾼다.

**Request Body** `InterpretRequest`

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `text` | string | O | 최대 40자 |
| `selected` | string |  | SOCIAL_GENERAL \| DINING_MEAL \| DRINKING_GENERAL \| CAFE_TALK \| HOBBY_KARAOKE \| STUDY_GROUP \| SPORTS_INDOOR \| HOBBY_BOARDGAME |

**Response** `InterpretView` — 필드는 4절

#### API-51 상권 소개글

`GET /api/areas/{areaId}/story` · 권한: 공개 · 성공: 200 / 204 · 요구사항: F1343

우리 DB 의 상권 설명을 LLM 이 친구에게 소개하듯 다시 쓰고 태그를 붙인다. AI 를 못 쓰면 204.

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `areaId` | Path | string | O | 역 묶음 id |
| `purpose` | Query | string |  | 모임 목적 코드 |

**Response** `AreaStory` — 필드는 4절

### 빠른 추천

#### API-52 역 목록

`GET /api/prototype/stations` · 권한: 공개 · 성공: 200 · 요구사항: F1337

출발역 선택용 (수도권 638곳).

**Response** `StationOption[]` — 필드는 4절

#### API-53 모임 목적 목록

`GET /api/prototype/purposes` · 권한: 공개 · 성공: 200 · 요구사항: F1301, F1337

**Response** `PurposeOption[]` — 필드는 4절

#### API-54 빠른 추천 시작

`POST /api/prototype/recommendation-jobs` · 권한: 공개 · 성공: 202 · 요구사항: F1333, F1337

모임 없이 출발지만으로 추천. 비동기.

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `method` | Query | string |  | `PURPOSE_FIT`(기본, 목적 맞춤) \| `MIDPOINT`(중간 지점) |

**Request Body** `PrototypeRecommendationRequest`

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `subpurposeCode` | string | O | SOCIAL_GENERAL \| DINING_MEAL \| DRINKING_GENERAL \| CAFE_TALK \| HOBBY_KARAOKE \| STUDY_GROUP \| SPORTS_INDOOR \| HOBBY_BOARDGAME |
| `participants` | Participant[] | O |  |
| `customPurpose` | CustomPurpose |  |  |
| `excludeStationIds` | string[] |  | 항목당 최대 16자 |

**Response** `JobView` — 필드는 4절

#### API-55 빠른 추천 조회

`GET /api/prototype/recommendation-jobs/{jobId}` · 권한: 공개 · 성공: 200 · 요구사항: F1333, F1337

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `jobId` | Path | string | O | 추천 작업 id |

**Response** `JobView` — 필드는 4절

#### API-56 추천 (동기)

`POST /api/prototype/recommendations` · 권한: 공개 · 성공: 200 · 요구사항: F1337

결과가 나올 때까지 기다린다. 시험·평가용.

**Request Body** `PrototypeRecommendationRequest`

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `subpurposeCode` | string | O | SOCIAL_GENERAL \| DINING_MEAL \| DRINKING_GENERAL \| CAFE_TALK \| HOBBY_KARAOKE \| STUDY_GROUP \| SPORTS_INDOOR \| HOBBY_BOARDGAME |
| `participants` | Participant[] | O |  |
| `customPurpose` | CustomPurpose |  |  |
| `excludeStationIds` | string[] |  | 항목당 최대 16자 |

**Response** `RecommendationResult` — 필드는 4절

#### API-57 중간 지점 추천 (동기)

`POST /api/prototype/recommendations/midpoint` · 권한: 공개 · 성공: 200 · 요구사항: F1337

목적 없이 이동시간만 보는 비교용.

**Request Body** `PrototypeRecommendationRequest`

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `subpurposeCode` | string | O | SOCIAL_GENERAL \| DINING_MEAL \| DRINKING_GENERAL \| CAFE_TALK \| HOBBY_KARAOKE \| STUDY_GROUP \| SPORTS_INDOOR \| HOBBY_BOARDGAME |
| `participants` | Participant[] | O |  |
| `customPurpose` | CustomPurpose |  |  |
| `excludeStationIds` | string[] |  | 항목당 최대 16자 |

**Response** `RecommendationResult` — 필드는 4절

#### API-58 외부 API 사용량

`GET /api/prototype/quota` · 권한: 공개 · 성공: 200 · 요구사항: F1337

카카오 API 오늘 호출 수·한도.

**Response** `Usage[]` — 필드는 4절

### 장소

#### API-59 출발지 검색

`GET /api/locations/search` · 권한: 공개 · 성공: 200 · 요구사항: F1334

역 이름 → 우리 역 데이터, 그 밖의 장소·주소 → 카카오 검색.

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `query` | Query | string | O | 검색어 |

**Response** `LocationOption[]` — 필드는 4절

#### API-60 주변 가게 검색

`GET /api/locations/nearby` · 권한: 공개 · 성공: 200 · 요구사항: F1335

추천된 역 근처에서 검색어로 가게를 찾는다 (카카오 장소 API).

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `areaId` | Query | string | O | 역 묶음 id |
| `query` | Query | string | O | 검색어 |

**Response** `NearbyPlaces` — 필드는 4절

#### API-61 가게 사진

`GET /api/locations/place-photo` · 권한: 공개 · 성공: 200 · 요구사항: F1335

카카오 이미지 검색 결과 한 장 (저장하지 않음).

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `name` | Query | string | O | 가게 이름 |
| `address` | Query | string |  | 가게 주소 (같은 이름 구분용) |

**Response** `PlacePhoto` — 필드는 4절

### 운영

#### API-62 상태 확인

`GET /api/health` · 권한: 공개 · 성공: 200 / 503

서비스·DB 연결 상태.

**Response** `HealthResponse` — 필드는 4절

### 프로필 사진

#### API-63 내 사진 버전

`GET /api/me/avatar/info` · 권한: 로그인 · 성공: 200 · 요구사항: F1326

사진이 없으면 `version` 이 null. 화면이 이미지 주소 뒤에 붙여 바뀐 사진을 다시 받는다.

**Response** `object`

#### API-64 내 사진 보기

`GET /api/me/avatar` · 권한: 로그인 · 성공: 200 · 요구사항: F1326

이미지 바이트를 그대로 돌려준다. 사진이 없으면 404.

**Response** `string`

#### API-65 내 사진 올리기

`PUT /api/me/avatar` · 권한: 로그인 · 성공: 204 · 요구사항: F1326

본문 = 이미지 바이트 (화면이 256px 정사각형으로 줄여 보냄). 300KB 이하, 파일 앞부분으로 PNG · JPEG · WebP 만 받는다 (SVG 등은 400).

**Request Body** `string`

**Response** 본문 없음

#### API-66 내 사진 지우기

`DELETE /api/me/avatar` · 권한: 로그인 · 성공: 204 · 요구사항: F1326

기본 캐릭터로 돌아간다.

**Response** 본문 없음

#### API-67 친구 사진 보기

`GET /api/me/friends/{code}/avatar` · 권한: 로그인 · 성공: 200 · 요구사항: F1326

친구 사이일 때만. 친구가 아니거나 없는 코드면 404.

| 파라미터 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `code` | Path | string | O | 상대의 친구 코드 |

**Response** `string`

## 4. 데이터 모델 (요청·응답 스키마)

3절에서 이름으로 가리킨 객체와 그 안에 들어가는 객체. 알파벳 순.

#### ApplyResult

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `applied` | boolean |  |  |
| `schedule` | ScheduleView |  |  |
| `confirmation` | Confirmation |  |  |

#### AreaStory

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `name` | string |  |  |
| `story` | string |  |  |
| `tags` | string[] |  |  |
| `source` | string |  |  |

#### ArrivalPoint

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `lat` | double |  |  |
| `lng` | double |  |  |
| `kind` | string |  |  |
| `estimated` | boolean |  |  |
| `walkFromStationMinutes` | double |  |  |
| `walkCourse` | WalkCourse |  |  |

#### AttendanceView

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `yes` | Named[] |  |  |
| `no` | Named[] |  |  |
| `noResponse` | Named[] |  |  |
| `mine` | string |  | YES \| NO |

#### Basis

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `metric` | string |  |  |
| `value` | double |  |  |
| `unit` | string |  |  |
| `comparedTo` | double |  |  |
| `quality` | string |  |  |

#### Benefit

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `code` | string |  |  |
| `text` | string |  |  |
| `detail` | string |  |  |
| `basis` | Basis |  |  |
| `evidencePlaceIds` | string[] |  |  |

#### BlockView

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `date` | string |  |  |
| `start` | string |  |  |
| `end` | string |  |  |
| `availableCount` | int |  |  |
| `available` | long[] |  |  |

#### Card

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `candidateAreaId` | string |  |  |
| `displayName` | string |  |  |
| `lines` | string[] |  |  |
| `arrivalPoint` | ArrivalPoint |  |  |
| `rank` | int |  |  |
| `selectionBenefits` | Benefit[] |  |  |
| `travel` | Travel |  |  |
| `visitCandidates` | VisitCandidate[] |  |  |
| `finalScore` | double |  |  |
| `scores` | Scores |  |  |
| `metrics` | Metric[] |  |  |
| `participants` | ParticipantTravel[] |  |  |
| `district` | District |  |  |
| `purposeFit` | PurposeFitView |  |  |
| `homeLateCount` | int |  |  |

#### Change

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `field` | string |  |  |
| `label` | string |  |  |
| `before` | string |  |  |
| `after` | string |  |  |

#### ChangedSince

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `joined` | string[] |  |  |
| `changed` | string[] |  |  |
| `left` | int |  |  |

#### ClockTime

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `time` | string |  |  |
| `dayOffset` | int |  |  |

#### Confirmation

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `kind` | string |  |  |
| `droppedResponses` | int |  |  |
| `unavailableNicknames` | string[] |  |  |

#### ConfirmedView

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `stationGroupId` | string |  |  |
| `stationName` | string |  |  |
| `confirmedAt` | string |  |  |
| `fromLatestRecommendation` | boolean |  |  |
| `arrivalPoint` | ArrivalPoint |  |  |
| `changedSince` | ChangedSince |  |  |

#### CreateMeetingResponse

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `shareToken` | string |  |  |
| `hostToken` | string |  |  |
| `meeting` | MeetingView |  |  |

#### CustomPurpose

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `themeCode` | string |  | 최대 24자, 형식 `[a-z]+` |
| `keyword` | string |  | 최대 20자, 형식 `[가-힣a-zA-Z0-9 ]{1,20}` |
| `source` | string |  | 형식 `DICTIONARY\|LLM\|FALLBACK` |

#### CustomPurposeView

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `themeCode` | string |  |  |
| `themeLabel` | string |  |  |
| `keyword` | string |  |  |
| `source` | string |  |  |
| `storeBasis` | boolean |  |  |
| `message` | string |  |  |

#### DayPatch

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `date` | string | O | 최대 10자 |
| `type` | string | O | 최대 8자 |
| `ranges` | RangePatch[] |  |  |

#### Decision

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `recommendationId` | string |  |  |
| `tallies` | Tally[] |  |  |
| `myVote` | string |  |  |
| `confirmed` | ConfirmedView |  |  |

#### DepartureRow

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `participantId` | long |  |  |
| `nickname` | string |  |  |
| `me` | boolean |  |  |
| `status` | string |  |  |
| `travelMinutes` | int |  |  |
| `estimated` | boolean |  |  |
| `leaveBy` | ClockTime |  |  |
| `homeArrival` | ClockTime |  |  |
| `homeBy` | string |  |  |
| `homeStatus` | string |  |  |
| `lateMinutes` | int |  |  |
| `leaveVenueBy` | ClockTime |  |  |
| `deadlineBeforeEnd` | boolean |  |  |
| `attendance` | string |  |  |

#### DeparturesView

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `ready` | boolean |  |  |
| `reason` | string |  |  |
| `homeBys` | object |  |  |
| `date` | string |  |  |
| `start` | string |  |  |
| `end` | string |  |  |
| `placeName` | string |  |  |
| `source` | string |  |  |
| `rows` | DepartureRow[] |  |  |

#### District

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `name` | string |  |  |
| `description` | string |  |  |
| `purposes` | string[] |  |  |

#### FriendView

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `code` | string |  |  |
| `nickname` | string |  |  |
| `groups` | long[] |  |  |
| `met` | int |  |  |
| `favorite` | boolean |  |  |

#### FriendsView

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `code` | string |  |  |
| `friends` | FriendView[] |  |  |
| `received` | PersonView[] |  |  |
| `sent` | PersonView[] |  |  |
| `groups` | GroupView[] |  |  |

#### GridDay

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `date` | string |  |  |
| `slots` | SlotView[] |  |  |

#### GridView

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `start` | string |  |  |
| `end` | string |  |  |
| `slotMinutes` | int |  |  |
| `days` | GridDay[] |  |  |

#### GroupView

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `id` | long |  |  |
| `name` | string |  |  |
| `count` | int |  |  |

#### HealthResponse

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `status` | string |  |  |
| `service` | string |  |  |
| `version` | string |  |  |
| `activeProfiles` | string[] |  |  |
| `components` | object |  |  |
| `timestamp` | string |  |  |

#### HomeByView

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `participantId` | long |  |  |
| `homeBy` | string |  |  |

#### InterpretView

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `purpose` | string |  |  |
| `purposeLabel` | string |  |  |
| `themeCode` | string |  |  |
| `themeLabel` | string |  |  |
| `keyword` | string |  |  |
| `source` | string |  |  |
| `storeBasis` | boolean |  |  |
| `message` | string |  |  |

#### InviteResult

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `invited` | int |  |  |

#### JobError

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `code` | string |  |  |
| `message` | string |  |  |

#### JobView

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `jobId` | string |  |  |
| `status` | string |  |  |
| `method` | string |  | PURPOSE_FIT \| MIDPOINT |
| `progress` | Progress |  |  |
| `result` | RecommendationResult |  |  |
| `error` | JobError |  |  |
| `createdAt` | string |  |  |
| `finishedAt` | string |  |  |
| `history` | StoredRecommendation |  |  |
| `notice` | string |  |  |
| `stale` | boolean |  |  |

#### JoinResponse

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `participantToken` | string |  |  |
| `participant` | ParticipantView |  |  |

#### LocationOption

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `kind` | string |  |  |
| `label` | string |  |  |
| `detail` | string |  |  |
| `lat` | double |  |  |
| `lng` | double |  |  |
| `stationId` | string |  |  |
| `nearStation` | string |  |  |

#### MeView

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `id` | long |  |  |
| `nickname` | string |  |  |
| `createdAt` | string |  |  |

#### MeetingView

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `title` | string |  |  |
| `subpurposeCode` | string |  |  |
| `purposeLabel` | string |  |  |
| `createdAt` | string |  |  |
| `locationsDeleteAt` | string |  |  |
| `participants` | ParticipantView[] |  |  |
| `latestRecommendationId` | string |  |  |
| `host` | boolean |  |  |
| `myParticipantId` | long |  |  |
| `customPurpose` | CustomPurposeView |  |  |
| `decision` | Decision |  |  |
| `hostIsMember` | boolean |  |  |
| `memberParticipant` | boolean |  |  |
| `suggestions` | SuggestionView[] |  |  |
| `schedule` | ScheduleSummary |  |  |

#### Metric

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `code` | string |  |  |
| `label` | string |  |  |
| `group` | string |  |  |
| `rawValue` | double |  |  |
| `unit` | string |  |  |
| `score` | double |  |  |
| `status` | string |  |  |
| `quality` | string |  |  |

#### Midpoint

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `stationId` | string |  |  |
| `stationName` | string |  |  |
| `distanceMeters` | int |  |  |

#### MyMeetingView

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `shareToken` | string |  |  |
| `title` | string |  |  |
| `purposeLabel` | string |  |  |
| `role` | string |  |  |
| `status` | string |  |  |
| `confirmedStationName` | string |  |  |
| `createdAt` | string |  |  |
| `timeDate` | string |  |  |
| `timeStart` | string |  |  |
| `timeEnd` | string |  |  |

#### Named

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `id` | long |  |  |
| `nickname` | string |  |  |

#### NearPoint

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `lat` | double |  |  |
| `lng` | double |  |  |

#### NearbyPlace

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `placeId` | string |  |  |
| `name` | string |  |  |
| `category` | string |  |  |
| `address` | string |  |  |
| `walkMinutes` | int |  |  |
| `placeUrl` | string |  |  |
| `phone` | string |  |  |
| `lat` | double |  |  |
| `lng` | double |  |  |

#### NearbyPlaces

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `areaId` | string |  |  |
| `areaName` | string |  |  |
| `status` | string |  |  |
| `radiusMeters` | int |  |  |
| `places` | NearbyPlace[] |  |  |

#### NoCandidate

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `blockingParticipants` | string[] |  |  |
| `nearestMaxMinutes` | int |  |  |
| `message` | string |  |  |

#### Origin

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `label` | string |  | 최대 100자 |
| `lat` | double | O | 33.0 ~ 39.0 |
| `lng` | double | O | 124.0 ~ 132.0 |

#### Participant

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `nickname` | string | O | 최대 20자 |
| `origin` | Origin |  |  |
| `originStationId` | string |  | 최대 16자 |
| `maxTravelMinutes` | int |  | 10 ~ 180 |
| `maxTransfers` | int |  | 0 ~ 5 |
| `maxWalkingMinutes` | int |  | 0 ~ 60 |
| `preference` | string |  | OPTIMAL \| SUBWAY_FIRST \| BUS_FIRST \| MIN_TRANSFER |

#### ParticipantTravel

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `nickname` | string |  |  |
| `durationMinutes` | int |  |  |
| `transferCount` | int |  |  |
| `walkingMinutes` | int |  |  |
| `limitMinutes` | int |  |  |
| `withinLimit` | boolean |  |  |
| `legs` | RouteLeg[] |  |  |
| `walkingEstimated` | boolean |  |  |
| `walkNote` | string |  |  |
| `originNear` | string |  |  |
| `preference` | string |  |  |
| `preferenceScore` | double |  |  |
| `nearPoint` | NearPoint |  |  |
| `routeScope` | string |  |  |
| `timing` | Timing |  |  |

#### ParticipantView

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `id` | long |  |  |
| `nickname` | string |  |  |
| `displayLocation` | string |  |  |
| `hasLocation` | boolean |  |  |
| `preference` | string |  |  |
| `maxTravelMinutes` | int |  |  |
| `maxTransfers` | int |  |  |
| `maxWalkingMinutes` | int |  |  |
| `me` | boolean |  |  |
| `shareRoute` | boolean |  |  |
| `addedByHost` | boolean |  |  |

#### Patch

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `maxTravelMinutes` | int |  | 10 ~ 180 |
| `maxTransfers` | int |  | 0 ~ 5 |
| `clearMaxTransfers` | boolean |  |  |
| `maxWalkingMinutes` | int |  | 0 ~ 60 |
| `clearMaxWalkingMinutes` | boolean |  |  |
| `preference` | string |  | 최대 16자 |
| `excludeStationIds` | string[] |  | 항목당 최대 16자 |
| `purposeHint` | string |  | 최대 40자 |
| `availability` | DayPatch[] |  |  |
| `homeBy` | string |  | 최대 5자 |
| `clearHomeBy` | boolean |  |  |

#### PersonView

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `id` | long |  |  |
| `nickname` | string |  |  |
| `responded` | boolean |  |  |

#### PlacePhoto

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `url` | string |  |  |
| `source` | string |  |  |

#### Preview

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `source` | string |  |  |
| `changes` | Change[] |  |  |
| `suggestions` | Suggestion[] |  |  |
| `notApplied` | string[] |  |  |
| `patch` | Patch |  |  |
| `tools` | string[] |  |  |

#### Progress

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `stage` | string |  | QUEUED \| ESTIMATING \| ROUTING \| PLACES \| DONE |
| `routesDone` | int |  |  |
| `routesTotal` | int |  |  |

#### PurposeFitView

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `level` | string |  |  |
| `headline` | string |  |  |
| `reasons` | string[] |  |  |
| `topPercent` | int |  |  |

#### PurposeOption

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `code` | string |  |  |
| `label` | string |  |  |

#### RangePatch

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `start` | string | O | 최대 5자 |
| `end` | string | O | 최대 5자 |

#### RecommendationResult

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `status` | string |  |  |
| `subpurposeCode` | string |  |  |
| `versions` | Versions |  |  |
| `recommendations` | Card[] |  |  |
| `commonSummary` | string |  |  |
| `noCandidateWithinLimits` | NoCandidate |  |  |
| `warnings` | Warning[] |  |  |
| `usage` | Usage |  |  |
| `midpoint` | Midpoint |  |  |
| `nearbyRecommendations` | Card[] |  |  |
| `customPurpose` | CustomPurposeView |  |  |
| `balancedRecommendations` | Card[] |  |  |

#### RequestResult

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `status` | string |  |  |
| `person` | PersonView |  |  |

#### RouteLeg

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `mode` | string |  | BUS \| SUBWAY \| WALKING \| BUS_AND_SUBWAY \| UNKNOWN |
| `durationSeconds` | int |  |  |
| `points` | RoutePoint[] |  |  |
| `lineNames` | string[] |  |  |
| `boardingStop` | string |  |  |
| `alightingStop` | string |  |  |

#### RoutePoint

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `lat` | double |  |  |
| `lng` | double |  |  |

#### SavedPlaceView

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `id` | long |  |  |
| `label` | string |  |  |
| `displayName` | string |  |  |
| `lat` | double |  |  |
| `lng` | double |  |  |

#### ScheduleInput

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `mode` | string | O | POLL \| HOST |
| `candidateDates` | string[] |  |  |
| `time` | TimeInput |  |  |

#### ScheduleSummary

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `mode` | string |  | POLL \| HOST |
| `confirmedTime` | TimeView |  |  |

#### ScheduleView

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `mode` | string |  | POLL \| HOST |
| `candidateDates` | string[] |  |  |
| `confirmedTime` | TimeView |  |  |
| `editable` | boolean |  |  |
| `participants` | PersonView[] |  |  |
| `myParticipantId` | long |  |  |
| `myAvailability` | object |  |  |
| `grid` | GridView |  |  |
| `allAvailable` | BlockView[] |  |  |
| `best` | BlockView[] |  |  |
| `attendance` | AttendanceView |  |  |

#### Scores

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `activity` | double |  |  |

#### SlotView

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `start` | string |  |  |
| `available` | long[] |  |  |
| `unavailable` | long[] |  |  |
| `noResponse` | long[] |  |  |

#### StationOption

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `id` | string |  |  |
| `name` | string |  |  |
| `lines` | string[] |  |  |
| `lat` | double |  |  |
| `lng` | double |  |  |

#### StoredCandidate

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `stationGroupId` | string |  |  |
| `name` | string |  |  |
| `rank` | int |  |  |
| `scoreA` | double |  |  |
| `benefitCodes` | string[] |  |  |
| `excludedReason` | string |  |  |
| `balancedRank` | int |  |  |
| `nearbyRank` | int |  |  |

#### StoredRecommendation

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `id` | string |  |  |
| `method` | string |  |  |
| `status` | string |  |  |
| `stage` | string |  |  |
| `errorCode` | string |  |  |
| `errorMessage` | string |  |  |
| `subpurposeCode` | string |  |  |
| `inputSnapshot` | object |  |  |
| `policyVersion` | string |  |  |
| `scoringVersion` | string |  |  |
| `graphVersion` | string |  |  |
| `routeCalls` | int |  |  |
| `placeCalls` | int |  |  |
| `createdAt` | string |  |  |
| `finishedAt` | string |  |  |
| `candidates` | StoredCandidate[] |  |  |

#### Suggestion

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `kind` | string |  |  |
| `value` | string |  |  |
| `label` | string |  |  |

#### SuggestionView

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `id` | long |  |  |
| `nickname` | string |  |  |
| `kind` | string |  |  |
| `value` | string |  |  |
| `label` | string |  |  |

#### Tally

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `stationGroupId` | string |  |  |
| `count` | int |  |  |
| `voters` | string[] |  |  |

#### TimeInput

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `date` | string | O |  |
| `start` | string | O |  |
| `end` | string | O |  |

#### TimeView

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `date` | string |  |  |
| `start` | string |  |  |
| `end` | string |  |  |
| `confirmedAt` | string |  |  |

#### Timing

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `leaveBy` | ClockTime |  |  |
| `homeArrival` | ClockTime |  |  |
| `homeBy` | string |  |  |
| `homeStatus` | string |  |  |
| `lateMinutes` | int |  |  |
| `leaveVenueBy` | ClockTime |  |  |

#### Travel

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `maxMinutes` | int |  |  |
| `spreadMinutes` | int |  |  |
| `spreadNote` | string |  |  |
| `allWithinLimits` | boolean |  |  |
| `blockedBy` | string[] |  |  |
| `estimated` | boolean |  |  |

#### Usage

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `transitProvider` | string |  |  |
| `routeCalls` | int |  |  |
| `routeBudget` | int |  |  |
| `placeSearchCalls` | int |  |  |

#### Versions

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `policyVersion` | string |  |  |
| `scoringVersion` | string |  |  |
| `graphVersion` | string |  |  |
| `analysisVersion` | string |  |  |
| `dataAsOf` | string |  |  |

#### VisitCandidate

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `placeId` | string |  |  |
| `name` | string |  |  |
| `category` | string |  |  |
| `address` | string |  |  |
| `walkMinutes` | int |  |  |
| `walkEstimated` | boolean |  |  |
| `placeUrl` | string |  |  |
| `unverified` | string[] |  |  |
| `detailCategory` | string |  |  |
| `phone` | string |  |  |

#### WalkCourse

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `name` | string |  |  |
| `meetingPoint` | string |  |  |
| `distanceMeters` | int |  |  |
| `minutes` | int |  |  |
| `shape` | string |  |  |
| `connectedPath` | boolean |  |  |
| `guideUrl` | string |  |  |

#### Warning

| 필드 | 타입 | 필수 | 규칙 |
|---|---|---|---|
| `code` | string |  |  |
| `message` | string |  |  |
| `candidateAreaId` | string |  |  |

