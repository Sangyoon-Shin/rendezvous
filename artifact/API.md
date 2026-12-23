# 랑데부 API 명세서

| 항목 | 내용 |
|---|---|
| Base URL | `http://localhost:8080` |
| 형식 | REST, JSON (UTF-8) |
| API 수 | 70개 |
| 인증 | 카카오 로그인 세션 또는 참여자 토큰 |
| Swagger UI | `http://localhost:8080/swagger-ui/index.html` |
| 기준 | 2026-12-24, 컨트롤러 코드와 로컬 OpenAPI |

메서드와 경로를 한 쌍으로 센다. 로컬 OpenAPI의 52개 경로에 66개 작업이 있다. 여기에 Spring Security가 처리하는 카카오 로그인 시작·콜백·로그아웃과 설정으로 켜는 개발용 로그인(API-01~04)을 포함했다.

[공통 규칙](#1-공통-규칙) | [API 목록](#2-api-목록) | [API 상세](#3-api-상세) | [공통 객체](#4-공통-객체)

## 1. 공통 규칙

### 1-1. 권한

| 권한 | 확인 방법 | 확인되지 않으면 |
|---|---|---|
| 공개 | 없음 | - |
| 로그인 | 카카오 로그인 세션 | 401 `LOGIN_REQUIRED` |
| 링크 | 모임 참여 링크의 `shareToken` | 404 `RESOURCE_NOT_FOUND` |
| 참여자 | 회원 세션 또는 참여자 토큰 | 401 `UNAUTHORIZED`, 403 `FORBIDDEN` |
| 본인 | 해당 참여자의 회원 세션 또는 참여자 토큰 | 401 `UNAUTHORIZED`, 403 `FORBIDDEN` |
| 추가한 방장 | 방장이 직접 추가한 참여자일 때 그 모임의 방장 | 401 `UNAUTHORIZED`, 403 `FORBIDDEN` |
| 방장 | 모임을 만든 회원의 세션 | 401 `LOGIN_REQUIRED`, 403 `FORBIDDEN` |

### 1-2. 요청 헤더

| 헤더 | 언제 | 값 |
|---|---|---|
| `Authorization` | 비회원 참여자가 본인을 확인할 때 | `Bearer {participantToken}` |
| `X-XSRF-TOKEN` | 세션이 있는 상태에서 POST, PUT, PATCH, DELETE를 보낼 때 | `XSRF-TOKEN` 쿠키 값 |
| `Content-Type` | 본문을 보낼 때 | `application/json` |

위 헤더는 각 API의 파라미터 표에서 생략한다. `participantToken`은 모임에 참여할 때 한 번만 받는다.

본문 표에서 `schedule.mode`는 `schedule` 객체 안의 `mode` 필드다. 하위 필드의 필수는 그 객체를 보낼 때 적용된다.

### 1-3. 날짜와 시간

| 종류 | 형식 | 예시 |
|---|---|---|
| 일시 | ISO 8601 | `2026-12-21T09:30:00Z` |
| 날짜 | `YYYY-MM-DD` | `2026-12-26` |
| 시각 | `HH:mm`, 30분 단위로 입력 | `18:30` |

### 1-4. 상태 코드

| 코드 | 의미 |
|---|---|
| 200 OK | 조회, 수정 성공 |
| 201 Created | 생성 성공 |
| 202 Accepted | 추천 작업 접수 |
| 204 No Content | 성공, 본문 없음 |
| 302 Found | 로그인 화면 이동 |
| 4xx | 요청 오류 |
| 5xx | 서버 오류 |

### 1-5. 오류

모든 오류는 같은 형식으로 응답한다.

```json
{
  "code": "INVALID_INPUT",
  "message": "요청 값이 올바르지 않습니다.",
  "status": 400,
  "path": "/api/meetings",
  "requestId": "3f2a...",
  "timestamp": "2026-12-21T12:00:00+09:00",
  "fieldErrors": [{ "field": "nickname", "reason": "크기가 0에서 20 사이여야 합니다" }]
}
```

| 코드 | HTTP | 상황 |
|---|---|---|
| `INVALID_INPUT` | 400 | 입력값이 규칙에 맞지 않음. `fieldErrors`에 필드별 이유 표시 |
| `MALFORMED_REQUEST` | 400 | JSON 형식 오류 |
| `UNAUTHORIZED` | 401 | 본인 확인 정보가 없음 |
| `LOGIN_REQUIRED` | 401 | 로그인 필요 |
| `FORBIDDEN` | 403 | 권한 없음 |
| `RESOURCE_NOT_FOUND` | 404 | 대상이 없음 |
| `METHOD_NOT_ALLOWED` | 405 | 지원하지 않는 메서드 |
| `CONFLICT` | 409 | 현재 상태에서 할 수 없음 |
| `HOSTING_ACTIVE_MEETINGS` | 409 | 주최 중인 모임이 있어 탈퇴 불가 |
| `SAVED_PLACE_LIMIT` | 409 | 내 장소 개수 초과 |
| `ALREADY_JOINED_AS_MEMBER` | 409 | 이미 참여한 모임 |
| `TOO_MANY_REQUESTS` | 429 | 시간당 요청 제한 초과 |
| `QUOTA_EXCEEDED` | 429 | 장소 검색 한도 부족. 추천 중 경로 한도가 부족하면 예상 시간으로 전환 |
| `INTERNAL_ERROR` | 500 | 서버 오류 |
| `SERVICE_UNAVAILABLE` | 503 | DB 또는 외부 서비스 연결 불가 |

입력값 검증, 권한, 요청 제한 오류는 모든 API에 똑같이 적용된다. API 상세에는 그 API에서만 확인할 오류를 적는다.

### 1-6. 코드 값

| 구분 | 코드 |
|---|---|
| 모임 목적 | `SOCIAL_GENERAL` 친목<br>`DINING_MEAL` 식사<br>`DRINKING_GENERAL` 술자리<br>`CAFE_TALK` 카페, 대화<br>`HOBBY_KARAOKE` 노래방, 놀거리<br>`STUDY_GROUP` 스터디, 회의<br>`SPORTS_INDOOR` 실내 스포츠<br>`HOBBY_BOARDGAME` 보드게임, 방탈출 |
| 교통수단 선호 | `OPTIMAL` 최적<br>`SUBWAY_FIRST` 지하철 우선<br>`BUS_FIRST` 버스 우선<br>`MIN_TRANSFER` 최소 환승 |
| 추천 작업 상태 | `QUEUED` 대기<br>`RUNNING` 진행<br>`DONE` 완료<br>`PARTIAL` 일부 완료<br>`FAILED` 실패 |
| 추천 진행 단계 | `QUEUED` 대기<br>`ESTIMATING` 후보 계산<br>`ROUTING` 경로 조회<br>`PLACES` 가게 검색<br>`DONE` 완료 |
| 목적 해석 방법 | `DICTIONARY` 사전<br>`LLM` AI<br>`FALLBACK` 기본 목적 사용 |

## 2. API 목록

| 영역 | 기능 | API 수 |
|---|---|---|
| [인증](#2-1-인증) | 카카오 로그인, 로그아웃 | 4 |
| [회원](#2-2-회원) | 내 정보, 내 모임, 내 장소 | 9 |
| [프로필 사진](#2-3-프로필-사진) | 내 사진, 친구 사진 | 5 |
| [친구](#2-4-친구) | 친구 요청, 즐겨찾기, 그룹, 초대 | 13 |
| [모임](#2-5-모임) | 만들기, 조회, 수정, 삭제 | 4 |
| [참여자](#2-6-참여자) | 참여, 조건 수정, 빼기 | 4 |
| [추천](#2-7-추천) | 모임 장소 추천 | 2 |
| [투표, 확정](#2-8-투표-확정) | 장소 투표, 장소 확정 | 4 |
| [일정](#2-9-일정) | 가능 시간, 시간 확정, 참석 여부 | 6 |
| [출발, 경로](#2-10-출발-경로) | 귀가 마감, 출발 시각, 확정 장소 경로 | 3 |
| [AI](#2-11-ai) | 목적 해석, 자연어 조건, 상권 소개글 | 5 |
| [빠른 추천](#2-12-빠른-추천) | 모임 없이 바로 추천 | 7 |
| [장소](#2-13-장소) | 출발지 검색, 주변 가게 | 3 |
| [운영](#2-14-운영) | 서버 상태 | 1 |

기능 이름을 누르면 상세로 이동한다. 번호는 API를 추가한 순서다.

API-30, 45, 47 ~ 49, 58은 서버에만 있고 화면에서는 호출하지 않는다.

### 2-1. 인증

| 번호 | 메서드 | 경로 | 기능 | 권한 |
|---|---|---|---|---|
| API-01 | **GET** | `/oauth2/authorization/kakao` | [카카오 로그인 시작](#api-01-카카오-로그인-시작) | 공개 |
| API-02 | **GET** | `/login/oauth2/code/kakao` | [카카오 로그인 콜백](#api-02-카카오-로그인-콜백) | 공개 |
| API-03 | **POST** | `/api/auth/logout` | [로그아웃](#api-03-로그아웃) | 로그인 |
| API-04 | **POST** | `/api/auth/dev-login` | [개발용 로그인](#api-04-개발용-로그인) | 공개 |

### 2-2. 회원

| 번호 | 메서드 | 경로 | 기능 | 권한 |
|---|---|---|---|---|
| API-05 | **GET** | `/api/me` | [내 정보 조회](#api-05-내-정보-조회) | 로그인 |
| API-06 | **PATCH** | `/api/me` | [내 정보 수정](#api-06-내-정보-수정) | 로그인 |
| API-07 | **DELETE** | `/api/me` | [회원 탈퇴](#api-07-회원-탈퇴) | 로그인 |
| API-08 | **GET** | `/api/me/meetings` | [내 모임 목록](#api-08-내-모임-목록) | 로그인 |
| API-09 | **GET** | `/api/me/places` | [내 장소 목록](#api-09-내-장소-목록) | 로그인 |
| API-10 | **POST** | `/api/me/places` | [내 장소 추가](#api-10-내-장소-추가) | 로그인 |
| API-11 | **PATCH** | `/api/me/places/{id}` | [내 장소 수정](#api-11-내-장소-수정) | 로그인 |
| API-12 | **DELETE** | `/api/me/places/{id}` | [내 장소 삭제](#api-12-내-장소-삭제) | 로그인 |
| API-13 | **POST** | `/api/me/participations/claim` | [비회원 참여 연결](#api-13-비회원-참여-연결) | 로그인 |

### 2-3. 프로필 사진

| 번호 | 메서드 | 경로 | 기능 | 권한 |
|---|---|---|---|---|
| API-63 | **GET** | `/api/me/avatar/info` | [내 사진 버전 조회](#api-63-내-사진-버전-조회) | 로그인 |
| API-64 | **GET** | `/api/me/avatar` | [내 사진 조회](#api-64-내-사진-조회) | 로그인 |
| API-65 | **PUT** | `/api/me/avatar` | [내 사진 등록](#api-65-내-사진-등록) | 로그인 |
| API-66 | **DELETE** | `/api/me/avatar` | [내 사진 삭제](#api-66-내-사진-삭제) | 로그인 |
| API-67 | **GET** | `/api/me/friends/{code}/avatar` | [친구 사진 조회](#api-67-친구-사진-조회) | 로그인 |

### 2-4. 친구

| 번호 | 메서드 | 경로 | 기능 | 권한 |
|---|---|---|---|---|
| API-14 | **GET** | `/api/me/friends` | [친구 화면 조회](#api-14-친구-화면-조회) | 로그인 |
| API-68 | **GET** | `/api/me/friends/{code}/meetings` | [친구와 함께한 모임](#api-68-친구와-함께한-모임) | 로그인 |
| API-15 | **POST** | `/api/me/friends/requests` | [친구 요청](#api-15-친구-요청) | 로그인 |
| API-16 | **POST** | `/api/me/friends/requests/{code}/accept` | [친구 요청 수락](#api-16-친구-요청-수락) | 로그인 |
| API-17 | **DELETE** | `/api/me/friends/requests/{code}` | [친구 요청 취소, 거절](#api-17-친구-요청-취소-거절) | 로그인 |
| API-18 | **DELETE** | `/api/me/friends/{code}` | [친구 끊기](#api-18-친구-끊기) | 로그인 |
| API-19 | **PUT** | `/api/me/friends/{code}/favorite` | [즐겨찾기 설정](#api-19-즐겨찾기-설정) | 로그인 |
| API-20 | **PUT** | `/api/me/friends/{code}/groups` | [친구의 그룹 지정](#api-20-친구의-그룹-지정) | 로그인 |
| API-21 | **POST** | `/api/me/friends/groups` | [그룹 만들기](#api-21-그룹-만들기) | 로그인 |
| API-22 | **PATCH** | `/api/me/friends/groups/{id}` | [그룹 이름 변경](#api-22-그룹-이름-변경) | 로그인 |
| API-69 | **PUT** | `/api/me/friends/groups/{id}/members` | [그룹의 친구 지정](#api-69-그룹의-친구-지정) | 로그인 |
| API-23 | **DELETE** | `/api/me/friends/groups/{id}` | [그룹 삭제](#api-23-그룹-삭제) | 로그인 |
| API-24 | **POST** | `/api/meetings/{shareToken}/invites` | [친구를 모임에 초대](#api-24-친구를-모임에-초대) | 방장 |

### 2-5. 모임

| 번호 | 메서드 | 경로 | 기능 | 권한 |
|---|---|---|---|---|
| API-25 | **POST** | `/api/meetings` | [모임 만들기](#api-25-모임-만들기) | 로그인 |
| API-26 | **GET** | `/api/meetings/{shareToken}` | [모임 조회](#api-26-모임-조회) | 링크 |
| API-27 | **PATCH** | `/api/meetings/{shareToken}` | [모임 수정](#api-27-모임-수정) | 방장 |
| API-28 | **DELETE** | `/api/meetings/{shareToken}` | [모임 삭제](#api-28-모임-삭제) | 방장 |

### 2-6. 참여자

| 번호 | 메서드 | 경로 | 기능 | 권한 |
|---|---|---|---|---|
| API-29 | **POST** | `/api/meetings/{shareToken}/participants` | [모임 참여](#api-29-모임-참여) | 링크 |
| API-30 | **POST** | `/api/meetings/{shareToken}/participants/by-host` | [방장이 참여자 추가](#api-30-방장이-참여자-추가) | 방장 |
| API-31 | **PATCH** | `/api/participants/{id}` | [참여자 조건 수정](#api-31-참여자-조건-수정) | 본인, 추가한 방장 |
| API-32 | **DELETE** | `/api/participants/{id}` | [참여자 빼기](#api-32-참여자-빼기) | 본인, 방장 |

### 2-7. 추천

| 번호 | 메서드 | 경로 | 기능 | 권한 |
|---|---|---|---|---|
| API-33 | **POST** | `/api/meetings/{shareToken}/recommendations` | [모임 추천 시작](#api-33-모임-추천-시작) | 방장 |
| API-34 | **GET** | `/api/recommendations/{id}` | [모임 추천 조회](#api-34-모임-추천-조회) | 링크 |

### 2-8. 투표, 확정

| 번호 | 메서드 | 경로 | 기능 | 권한 |
|---|---|---|---|---|
| API-35 | **POST** | `/api/meetings/{shareToken}/vote` | [장소 투표](#api-35-장소-투표) | 참여자 |
| API-36 | **DELETE** | `/api/meetings/{shareToken}/vote` | [투표 취소](#api-36-투표-취소) | 참여자 |
| API-37 | **POST** | `/api/meetings/{shareToken}/confirmation` | [장소 확정](#api-37-장소-확정) | 방장 |
| API-38 | **DELETE** | `/api/meetings/{shareToken}/confirmation` | [장소 확정 취소](#api-38-장소-확정-취소) | 방장 |

### 2-9. 일정

| 번호 | 메서드 | 경로 | 기능 | 권한 |
|---|---|---|---|---|
| API-39 | **GET** | `/api/meetings/{shareToken}/schedule` | [일정 조회](#api-39-일정-조회) | 링크 |
| API-40 | **PUT** | `/api/meetings/{shareToken}/schedule` | [일정 방식 변경](#api-40-일정-방식-변경) | 방장 |
| API-41 | **PUT** | `/api/participants/{id}/availability` | [가능 시간 입력](#api-41-가능-시간-입력) | 본인, 추가한 방장 |
| API-42 | **POST** | `/api/meetings/{shareToken}/schedule/confirmation` | [시간 확정](#api-42-시간-확정) | 방장 |
| API-43 | **DELETE** | `/api/meetings/{shareToken}/schedule/confirmation` | [시간 확정 취소](#api-43-시간-확정-취소) | 방장 |
| API-44 | **PUT** | `/api/participants/{id}/attendance` | [참석 여부 입력](#api-44-참석-여부-입력) | 본인, 추가한 방장 |

### 2-10. 출발, 경로

| 번호 | 메서드 | 경로 | 기능 | 권한 |
|---|---|---|---|---|
| API-45 | **PUT** | `/api/participants/{id}/home-by` | [귀가 마감 입력](#api-45-귀가-마감-입력) | 본인, 추가한 방장 |
| API-46 | **GET** | `/api/meetings/{shareToken}/departures` | [출발 시각 조회](#api-46-출발-시각-조회) | 참여자, 방장 |
| API-70 | **GET** | `/api/meetings/{shareToken}/confirmed-route` | [확정 장소 경로 조회](#api-70-확정-장소-경로-조회) | 참여자, 방장 |

### 2-11. AI

| 번호 | 메서드 | 경로 | 기능 | 권한 |
|---|---|---|---|---|
| API-47 | **POST** | `/api/participants/{id}/conditions/preview` | [자연어 조건 미리보기](#api-47-자연어-조건-미리보기) | 본인 |
| API-48 | **POST** | `/api/participants/{id}/conditions/apply` | [자연어 조건 저장](#api-48-자연어-조건-저장) | 본인 |
| API-49 | **DELETE** | `/api/meetings/{shareToken}/suggestions/{id}` | [참여자 제안 삭제](#api-49-참여자-제안-삭제) | 방장 |
| API-50 | **POST** | `/api/prototype/purposes/interpret` | [직접 입력 목적 해석](#api-50-직접-입력-목적-해석) | 공개 |
| API-51 | **GET** | `/api/areas/{areaId}/story` | [상권 소개글 조회](#api-51-상권-소개글-조회) | 공개 |

### 2-12. 빠른 추천

| 번호 | 메서드 | 경로 | 기능 | 권한 |
|---|---|---|---|---|
| API-52 | **GET** | `/api/prototype/stations` | [역 목록](#api-52-역-목록) | 공개 |
| API-53 | **GET** | `/api/prototype/purposes` | [모임 목적 목록](#api-53-모임-목적-목록) | 공개 |
| API-54 | **POST** | `/api/prototype/recommendation-jobs` | [빠른 추천 시작](#api-54-빠른-추천-시작) | 공개 |
| API-55 | **GET** | `/api/prototype/recommendation-jobs/{jobId}` | [빠른 추천 조회](#api-55-빠른-추천-조회) | 공개 |
| API-56 | **POST** | `/api/prototype/recommendations` | [추천 (동기)](#api-56-추천-동기) | 공개 |
| API-57 | **POST** | `/api/prototype/recommendations/midpoint` | [중간 지점 추천 (동기)](#api-57-중간-지점-추천-동기) | 공개 |
| API-58 | **GET** | `/api/prototype/quota` | [외부 API 사용량 조회](#api-58-외부-api-사용량-조회) | 공개 |

### 2-13. 장소

| 번호 | 메서드 | 경로 | 기능 | 권한 |
|---|---|---|---|---|
| API-59 | **GET** | `/api/locations/search` | [출발지 검색](#api-59-출발지-검색) | 공개 |
| API-60 | **GET** | `/api/locations/nearby` | [주변 가게 검색](#api-60-주변-가게-검색) | 공개 |
| API-61 | **GET** | `/api/locations/place-photo` | [가게 사진 조회](#api-61-가게-사진-조회) | 공개 |

### 2-14. 운영

| 번호 | 메서드 | 경로 | 기능 | 권한 |
|---|---|---|---|---|
| API-62 | **GET** | `/api/health` | [서버 상태 확인](#api-62-서버-상태-확인) | 공개 |

## 3. API 상세

### 3-1. 인증

[API 목록으로](#2-api-목록)

#### API-01 카카오 로그인 시작

```http
GET /oauth2/authorization/kakao
```

카카오 로그인 화면으로 이동한다. 처음 로그인하면 회원으로 가입된다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 공개 | 302 Found | 시간당 30회 | F1305, F1309 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `redirect` | query | string | 선택 | 로그인 뒤 이동할 화면 경로 |

**응답** 본문 없음

#### API-02 카카오 로그인 콜백

```http
GET /login/oauth2/code/kakao
```

카카오가 호출하는 주소다. 세션을 만들고 로그인 전에 보던 화면으로 이동한다. 취소하면 `/?login=cancelled`, 실패하면 `/?login=failed`로 이동한다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 공개 | 302 Found | - | F1305, F1309 |

**응답** 본문 없음

#### API-03 로그아웃

```http
POST /api/auth/logout
```

세션을 끝낸다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 로그인 | 204 No Content | - | F1309 |

**응답** 본문 없음

#### API-04 개발용 로그인

```http
POST /api/auth/dev-login
```

카카오 없이 시험할 때 쓴다. `DEV_LOGIN_ENABLED=true`일 때만 열리며 배포 환경에서는 끈다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 공개 | 200 OK | - | - |

**요청 본문**

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `nickname` | string | 필수 | 닉네임 (1 ~ 20자) |

```json
{
  "nickname": "민지"
}
```

**응답**

```json
{
  "id": 1,
  "nickname": "민지",
  "createdAt": "2026-12-21T09:30:00Z"
}
```

| 필드 | 타입 | 설명 |
|---|---|---|
| `id` | long | 회원 id |
| `nickname` | string | 닉네임 |
| `createdAt` | string | 가입 시각 |

### 3-2. 회원

[API 목록으로](#2-api-목록)

#### API-05 내 정보 조회

```http
GET /api/me
```

로그인한 회원의 정보를 조회한다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 로그인 | 200 OK | - | F1306 |

**응답**

```json
{
  "id": 1,
  "nickname": "민지",
  "createdAt": "2026-12-21T09:30:00Z"
}
```

| 필드 | 타입 | 설명 |
|---|---|---|
| `id` | long | 회원 id |
| `nickname` | string | 닉네임 |
| `createdAt` | string | 가입 시각 |

#### API-06 내 정보 수정

```http
PATCH /api/me
```

닉네임을 바꾼다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 로그인 | 200 OK | 시간당 120회 | F1307 |

**요청 본문**

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `nickname` | string | 필수 | 닉네임 (1 ~ 20자) |

```json
{
  "nickname": "민지"
}
```

**응답**

```json
{
  "id": 1,
  "nickname": "민지",
  "createdAt": "2026-12-21T09:30:00Z"
}
```

| 필드 | 타입 | 설명 |
|---|---|---|
| `id` | long | 회원 id |
| `nickname` | string | 닉네임 |
| `createdAt` | string | 가입 시각 |

#### API-07 회원 탈퇴

```http
DELETE /api/me
```

카카오 연결을 끊고 회원 정보를 삭제한 뒤 세션을 끝낸다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 로그인 | 204 No Content | 시간당 120회 | F1308 |

**응답** 본문 없음

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 409 | `HOSTING_ACTIVE_MEETINGS` | 확정하지 않은 모임을 주최 중 |

#### API-08 내 모임 목록

```http
GET /api/me/meetings
```

만들었거나 참여했거나 초대받은 모임을 조회한다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 로그인 | 200 OK | - | F1302 |

**응답**

```json
[
  {
    "shareToken": "Qm9xT2k...",
    "title": "금요일 저녁 모임",
    "purposeLabel": "식사",
    "role": "HOST",
    "status": "CONFIRMED",
    "confirmedStationName": "강남",
    "createdAt": "2026-12-21T09:30:00Z",
    "timeDate": "2026-12-26",
    "timeStart": "18:00",
    "timeEnd": "21:00"
  }
]
```

| 필드 | 타입 | 설명 |
|---|---|---|
| `[].shareToken` | string | 모임 참여 링크의 토큰 |
| `[].title` | string | 모임 이름 |
| `[].purposeLabel` | string | 모임 목적 이름 |
| `[].role` | string | `HOST` 방장, `PARTICIPANT` 참여자 |
| `[].status` | string | `OPEN` 진행 중, `CONFIRMED` 확정 |
| `[].confirmedStationName` | string | 확정한 역 이름 |
| `[].createdAt` | string | 생성 시각 |
| `[].timeDate` | string | 약속 날짜. 확정 전에는 `null` |
| `[].timeStart` | string | 약속 시작 시각 |
| `[].timeEnd` | string | 약속 종료 시각 |

#### API-09 내 장소 목록

```http
GET /api/me/places
```

저장한 출발지를 조회한다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 로그인 | 200 OK | - | F1321 |

**응답**

```json
[
  {"id": 1, "label": "회사", "displayName": "강남역 2호선", "lat": 37.4977, "lng": 127.0279}
]
```

| 필드 | 타입 | 설명 |
|---|---|---|
| `[].id` | long | 내 장소 id |
| `[].label` | string | 장소 별칭 |
| `[].displayName` | string | 장소 이름 또는 주소 |
| `[].lat` | double | 위도 |
| `[].lng` | double | 경도 |

#### API-10 내 장소 추가

```http
POST /api/me/places
```

집, 회사처럼 자주 쓰는 출발지를 저장한다. 최대 10개.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 로그인 | 201 Created | 시간당 120회 | F1321 |

**요청 본문**

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `label` | string | 필수 | 장소 별칭 (1 ~ 20자) |
| `displayName` | string | 필수 | 장소 이름 또는 주소 (1 ~ 100자) |
| `lat` | double | 필수 | 위도 (33 ~ 39) |
| `lng` | double | 필수 | 경도 (124 ~ 132) |

```json
{
  "label": "회사",
  "displayName": "강남역 2호선",
  "lat": 37.4977,
  "lng": 127.0279
}
```

**응답**

```json
{
  "id": 1,
  "label": "회사",
  "displayName": "강남역 2호선",
  "lat": 37.4977,
  "lng": 127.0279
}
```

| 필드 | 타입 | 설명 |
|---|---|---|
| `id` | long | 내 장소 id |
| `label` | string | 장소 별칭 |
| `displayName` | string | 장소 이름 또는 주소 |
| `lat` | double | 위도 |
| `lng` | double | 경도 |

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 409 | `SAVED_PLACE_LIMIT` | 이미 10개를 저장함 |

#### API-11 내 장소 수정

```http
PATCH /api/me/places/{id}
```

저장한 출발지를 바꾼다. 모든 필드를 보낸다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 로그인 | 200 OK | 시간당 120회 | F1321 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `id` | path | long | 필수 | 내 장소 id |

**요청 본문**

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `label` | string | 필수 | 장소 별칭 (1 ~ 20자) |
| `displayName` | string | 필수 | 장소 이름 또는 주소 (1 ~ 100자) |
| `lat` | double | 필수 | 위도 (33 ~ 39) |
| `lng` | double | 필수 | 경도 (124 ~ 132) |

```json
{
  "label": "회사",
  "displayName": "강남역 2호선",
  "lat": 37.4977,
  "lng": 127.0279
}
```

**응답**

```json
{
  "id": 1,
  "label": "회사",
  "displayName": "강남역 2호선",
  "lat": 37.4977,
  "lng": 127.0279
}
```

| 필드 | 타입 | 설명 |
|---|---|---|
| `id` | long | 내 장소 id |
| `label` | string | 장소 별칭 |
| `displayName` | string | 장소 이름 또는 주소 |
| `lat` | double | 위도 |
| `lng` | double | 경도 |

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 404 | `RESOURCE_NOT_FOUND` | 내 장소가 아니거나 없음 |

#### API-12 내 장소 삭제

```http
DELETE /api/me/places/{id}
```

저장한 출발지를 삭제한다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 로그인 | 204 No Content | 시간당 120회 | F1321 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `id` | path | long | 필수 | 내 장소 id |

**응답** 본문 없음

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 404 | `RESOURCE_NOT_FOUND` | 내 장소가 아니거나 없음 |

#### API-13 비회원 참여 연결

```http
POST /api/me/participations/claim
```

로그인 전에 참여한 기록을 내 계정에 연결한다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 로그인 | 200 OK | - | F1322 |

**요청 본문**

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `shareToken` | string | 필수 | 모임 참여 링크의 토큰 (1 ~ 100자) |
| `participantToken` | string | 필수 | 참여자 토큰 (1 ~ 100자) |

```json
{
  "shareToken": "Qm9xT2k...",
  "participantToken": "pT4nLw8..."
}
```

**응답**

```json
{
  "id": 12,
  "nickname": "민지",
  "displayLocation": "강남역 근처",
  "hasLocation": true,
  "preference": "OPTIMAL",
  "maxTravelMinutes": 45,
  "maxTransfers": 1,
  "maxWalkingMinutes": null,
  "me": true,
  "shareRoute": true,
  "addedByHost": false
}
```

필드 설명: [ParticipantView](#participantview)

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 404 | `RESOURCE_NOT_FOUND` | 모임이 없음 |
| 403 | `FORBIDDEN` | 참여자 토큰이 틀리거나 다른 회원의 참여 |
| 409 | `ALREADY_JOINED_AS_MEMBER` | 이미 이 모임에 참여함 |

### 3-3. 프로필 사진

[API 목록으로](#2-api-목록)

#### API-63 내 사진 버전 조회

```http
GET /api/me/avatar/info
```

사진이 바뀌었는지 확인할 때 쓴다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 로그인 | 200 OK | - | F1326 |

**응답**

```json
{
  "version": 3
}
```

| 필드 | 타입 | 설명 |
|---|---|---|
| `version` | long | 사진 버전. 사진이 없으면 `null` |

#### API-64 내 사진 조회

```http
GET /api/me/avatar
```

이미지 파일을 돌려준다. 사진이 없으면 본문 없이 404.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 로그인 | 200 OK | - | F1326 |

**응답** 이미지 파일

#### API-65 내 사진 등록

```http
PUT /api/me/avatar
```

본문에 이미지 파일을 그대로 보낸다. PNG, JPEG, WebP만 가능하며 최대 300KB.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 로그인 | 204 No Content | 시간당 120회 | F1326 |

**요청 본문**

이미지 파일 (`image/png`, `image/jpeg`, `image/webp`)

**응답** 본문 없음

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 400 | `INVALID_INPUT` | 300KB를 넘거나 지원하지 않는 형식 |

#### API-66 내 사진 삭제

```http
DELETE /api/me/avatar
```

사진을 지우고 기본 캐릭터로 돌아간다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 로그인 | 204 No Content | 시간당 120회 | F1326 |

**응답** 본문 없음

#### API-67 친구 사진 조회

```http
GET /api/me/friends/{code}/avatar
```

친구의 이미지 파일을 돌려준다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 로그인 | 200 OK | - | F1326 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `code` | path | string | 필수 | 상대의 친구 코드 |

**응답** 이미지 파일

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 404 | `RESOURCE_NOT_FOUND` | 친구가 아니거나 사진이 없음 |

### 3-4. 친구

[API 목록으로](#2-api-목록)

#### API-14 친구 화면 조회

```http
GET /api/me/friends
```

내 친구 코드, 친구, 받은 요청, 보낸 요청, 그룹을 한 번에 조회한다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 로그인 | 200 OK | - | F1323 |

**응답**

```json
{
  "code": "H4NB6YTE",
  "friends": [
    {
      "code": "K7M2QX9A",
      "nickname": "민지",
      "groups": [1],
      "met": 5,
      "favorite": true,
      "lastMet": "2026-12-19"
    }
  ],
  "received": [{"code": "P3WZ8RTC", "nickname": "준호"}],
  "sent": [],
  "groups": [{"id": 1, "name": "대학 친구", "count": 4}]
}
```

| 필드 | 타입 | 설명 |
|---|---|---|
| `code` | string | 내 친구 코드 |
| `friends` | object[] | 친구 목록 |
| `friends[].code` | string | 친구 코드 |
| `friends[].nickname` | string | 닉네임 |
| `friends[].groups` | long[] | 속한 그룹 id |
| `friends[].met` | int | 올해 함께 확정한 모임 수 |
| `friends[].favorite` | boolean | 즐겨찾기 여부 |
| `friends[].lastMet` | string | 마지막으로 함께한 날짜. 없으면 `null` |
| `received` | object[] | 받은 요청 |
| `received[].code` | string | 친구 코드 |
| `received[].nickname` | string | 닉네임 |
| `sent` | object[] | 보낸 요청 |
| `sent[].code` | string | 친구 코드 |
| `sent[].nickname` | string | 닉네임 |
| `groups` | object[] | 내 그룹 |
| `groups[].id` | long | 그룹 id |
| `groups[].name` | string | 그룹 이름 |
| `groups[].count` | int | 친구 수 |

#### API-68 친구와 함께한 모임

```http
GET /api/me/friends/{code}/meetings
```

친구와 함께한 확정 모임을 조회한다. 다가오는 약속도 포함한다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 로그인 | 200 OK | - | F1324 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `code` | path | string | 필수 | 상대의 친구 코드 |

**응답**

```json
[
  {
    "title": "금요일 저녁 모임",
    "purposeLabel": "식사",
    "date": "2026-12-26",
    "start": "18:00",
    "place": "강남",
    "with": [{"nickname": "준호", "code": null}],
    "shareToken": "Qm9xT2k..."
  }
]
```

| 필드 | 타입 | 설명 |
|---|---|---|
| `[].title` | string | 모임 이름 |
| `[].purposeLabel` | string | 모임 목적 이름 |
| `[].date` | string | 날짜 |
| `[].start` | string | 시작 시각. 정하지 않았으면 `null` |
| `[].place` | string | 만난 장소 |
| `[].with` | object[] | 함께한 다른 참여자 |
| `[].with[].nickname` | string | 닉네임 |
| `[].with[].code` | string | 내 친구일 때만 표시. 아니면 `null` |
| `[].shareToken` | string | 내가 가진 모임 링크의 토큰. 없으면 `null` |

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 404 | `RESOURCE_NOT_FOUND` | 친구가 아니거나 없는 코드 |

#### API-15 친구 요청

```http
POST /api/me/friends/requests
```

친구 코드로 요청한다. 상대가 먼저 요청했다면 바로 친구가 된다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 로그인 | 200 OK | 시간당 60회 | F1323 |

**요청 본문**

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `code` | string | 필수 | 상대의 친구 코드 (1 ~ 12자) |

```json
{
  "code": "K7M2QX9A"
}
```

**응답**

```json
{
  "status": "REQUESTED",
  "person": {"code": "K7M2QX9A", "nickname": "민지"}
}
```

| 필드 | 타입 | 설명 |
|---|---|---|
| `status` | string | `REQUESTED` 요청함, `FRIENDS` 바로 친구가 됨 |
| `person` | object | 상대 정보 |
| `person.code` | string | 친구 코드 |
| `person.nickname` | string | 닉네임 |

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 400 | `INVALID_INPUT` | 내 친구 코드를 입력함 |
| 404 | `RESOURCE_NOT_FOUND` | 없는 친구 코드 |
| 409 | `CONFLICT` | 이미 친구이거나, 친구 200명 또는 상대가 받은 요청 50개를 채움 |

#### API-16 친구 요청 수락

```http
POST /api/me/friends/requests/{code}/accept
```

받은 요청을 수락한다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 로그인 | 200 OK | 시간당 60회 | F1323 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `code` | path | string | 필수 | 상대의 친구 코드 |

**응답**

```json
{
  "code": "K7M2QX9A",
  "nickname": "민지"
}
```

| 필드 | 타입 | 설명 |
|---|---|---|
| `code` | string | 친구 코드 |
| `nickname` | string | 닉네임 |

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 404 | `RESOURCE_NOT_FOUND` | 받은 요청이 없음 |
| 409 | `CONFLICT` | 나 또는 상대의 친구가 200명 |

#### API-17 친구 요청 취소, 거절

```http
DELETE /api/me/friends/requests/{code}
```

보낸 요청을 취소하거나 받은 요청을 거절한다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 로그인 | 204 No Content | 시간당 60회 | F1323 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `code` | path | string | 필수 | 상대의 친구 코드 |

**응답** 본문 없음

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 404 | `RESOURCE_NOT_FOUND` | 요청이 없음 |

#### API-18 친구 끊기

```http
DELETE /api/me/friends/{code}
```

친구 관계를 끊는다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 로그인 | 204 No Content | 시간당 60회 | F1323 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `code` | path | string | 필수 | 상대의 친구 코드 |

**응답** 본문 없음

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 404 | `RESOURCE_NOT_FOUND` | 친구가 아니거나 없는 코드 |

#### API-19 즐겨찾기 설정

```http
PUT /api/me/friends/{code}/favorite
```

즐겨찾기를 켜거나 끈다. 나에게만 보인다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 로그인 | 204 No Content | 시간당 60회 | F1324 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `code` | path | string | 필수 | 상대의 친구 코드 |

**요청 본문**

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `favorite` | boolean | 필수 | `true` 켜기, `false` 끄기 |

```json
{
  "favorite": true
}
```

**응답** 본문 없음

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 404 | `RESOURCE_NOT_FOUND` | 친구가 아니거나 없는 코드 |

#### API-20 친구의 그룹 지정

```http
PUT /api/me/friends/{code}/groups
```

친구가 속할 그룹을 보낸 목록으로 바꾼다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 로그인 | 204 No Content | 시간당 60회 | F1324 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `code` | path | string | 필수 | 상대의 친구 코드 |

**요청 본문**

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `groupIds` | long[] | 필수 | 그룹 id 목록. 빈 배열이면 모든 그룹에서 제외 (최대 20개) |

```json
{
  "groupIds": [1, 3]
}
```

**응답** 본문 없음

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 404 | `RESOURCE_NOT_FOUND` | 친구가 아니거나 그룹이 없음 |

#### API-21 그룹 만들기

```http
POST /api/me/friends/groups
```

친구 그룹을 만든다. 최대 20개.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 로그인 | 201 Created | 시간당 60회 | F1324 |

**요청 본문**

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `name` | string | 필수 | 그룹 이름 (1 ~ 12자) |

```json
{
  "name": "대학 친구"
}
```

**응답**

```json
{
  "id": 1,
  "name": "대학 친구",
  "count": 4
}
```

| 필드 | 타입 | 설명 |
|---|---|---|
| `id` | long | 그룹 id |
| `name` | string | 그룹 이름 |
| `count` | int | 친구 수 |

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 409 | `CONFLICT` | 같은 이름이 있거나 이미 20개 |

#### API-22 그룹 이름 변경

```http
PATCH /api/me/friends/groups/{id}
```

그룹 이름을 바꾼다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 로그인 | 204 No Content | 시간당 60회 | F1324 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `id` | path | long | 필수 | 그룹 id |

**요청 본문**

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `name` | string | 필수 | 그룹 이름 (1 ~ 12자) |

```json
{
  "name": "대학 친구"
}
```

**응답** 본문 없음

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 404 | `RESOURCE_NOT_FOUND` | 그룹이 없음 |
| 409 | `CONFLICT` | 같은 이름이 있음 |

#### API-69 그룹의 친구 지정

```http
PUT /api/me/friends/groups/{id}/members
```

그룹에 속한 친구를 보낸 목록으로 바꾼다. 친구가 아닌 코드가 있으면 아무것도 바꾸지 않는다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 로그인 | 204 No Content | 시간당 60회 | F1324 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `id` | path | long | 필수 | 그룹 id |

**요청 본문**

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `codes` | string[] | 필수 | 친구 코드 목록 (최대 200개) |

```json
{
  "codes": ["K7M2QX9A", "P3WZ8RTC"]
}
```

**응답** 본문 없음

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 404 | `RESOURCE_NOT_FOUND` | 그룹이 없거나 친구가 아닌 코드가 있음 |

#### API-23 그룹 삭제

```http
DELETE /api/me/friends/groups/{id}
```

그룹만 삭제하며 친구 관계는 유지한다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 로그인 | 204 No Content | 시간당 60회 | F1324 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `id` | path | long | 필수 | 그룹 id |

**응답** 본문 없음

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 404 | `RESOURCE_NOT_FOUND` | 그룹이 없음 |

#### API-24 친구를 모임에 초대

```http
POST /api/meetings/{shareToken}/invites
```

초대받은 친구의 내 모임에 표시된다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 방장 | 200 OK | 시간당 60회 | F1325 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | path | string | 필수 | 모임 참여 링크의 토큰 |

**요청 본문**

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `codes` | string[] | 필수 | 초대할 친구 코드 목록 (최대 30개) |

```json
{
  "codes": ["K7M2QX9A", "P3WZ8RTC"]
}
```

**응답**

```json
{
  "invited": 2
}
```

| 필드 | 타입 | 설명 |
|---|---|---|
| `invited` | int | 초대한 친구 수 |

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 404 | `RESOURCE_NOT_FOUND` | 친구가 아닌 코드가 있음 |

### 3-5. 모임

[API 목록으로](#2-api-목록)

#### API-25 모임 만들기

```http
POST /api/meetings
```

모임을 만들고 참여 링크에 쓸 `shareToken`을 받는다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 로그인 | 201 Created | 시간당 20회 | F1301 |

**요청 본문**

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `subpurposeCode` | string | 필수 | 모임 목적 코드. [코드 값](#1-6-코드-값) |
| `title` | string | 선택 | 모임 이름 (최대 40자) |
| `customPurpose` | object | 선택 | 직접 입력한 목적. API-50 결과를 쓴다 |
| `customPurpose.themeCode` | string | 선택 | 업종 테마 코드 (최대 24자) |
| `customPurpose.keyword` | string | 선택 | 가게 검색어 (최대 20자) |
| `customPurpose.source` | string | 선택 | 해석 방법. [코드 값](#1-6-코드-값) |
| `schedule` | object | 선택 | 일정 방식 |
| `schedule.mode` | string | 필수 | `POLL` 함께 정하기, `HOST` 방장이 정하기 |
| `schedule.candidateDates` | string[] | 선택 | 후보 날짜. `POLL`일 때 최대 14개 |
| `schedule.time` | object | 선택 | 약속 시간. `HOST`일 때 |
| `schedule.time.date` | string | 필수 | 날짜 |
| `schedule.time.start` | string | 필수 | 시작 시각 |
| `schedule.time.end` | string | 필수 | 종료 시각 |

```json
{
  "subpurposeCode": "DINING_MEAL",
  "title": "금요일 저녁 모임",
  "schedule": {"mode": "POLL", "candidateDates": ["2026-12-26", "2026-12-27"]}
}
```

**응답**

```json
{
  "shareToken": "Qm9xT2k...",
  "hostToken": null,
  "meeting": {
    "title": "금요일 저녁 모임",
    "subpurposeCode": "DINING_MEAL",
    "purposeLabel": "식사",
    "participants": [],
    "host": true
  }
}
```

| 필드 | 타입 | 설명 |
|---|---|---|
| `shareToken` | string | 모임 참여 링크의 토큰 |
| `hostToken` | string | 이전 방식의 방장 토큰. 항상 `null` |
| `meeting` | object | 만든 모임. [MeetingView](#meetingview) |

#### API-26 모임 조회

```http
GET /api/meetings/{shareToken}
```

참여자, 투표, 확정 장소, 일정 요약을 조회한다. 본인 확인 정보를 함께 보내면 내 참여와 투표도 표시된다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 링크 | 200 OK | - | F1302 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | path | string | 필수 | 모임 참여 링크의 토큰 |

**응답**

```json
{
  "title": "금요일 저녁 모임",
  "subpurposeCode": "DINING_MEAL",
  "purposeLabel": "식사",
  "createdAt": "2026-12-21T09:30:00Z",
  "participants": [
    {
      "id": 12,
      "nickname": "민지",
      "displayLocation": "강남역 근처",
      "hasLocation": true,
      "preference": "OPTIMAL",
      "maxTravelMinutes": 45,
      "maxTransfers": 1,
      "maxWalkingMinutes": null,
      "me": true,
      "shareRoute": true,
      "addedByHost": false
    }
  ],
  "latestRecommendationId": "a1b2c3d4",
  "host": false,
  "myParticipantId": 12,
  "decision": {
    "recommendationId": "a1b2c3d4",
    "tallies": [{"stationGroupId": "G0017", "count": 1, "voters": ["민지"]}],
    "myVote": "G0017",
    "confirmed": null
  },
  "schedule": {"mode": "POLL", "confirmedTime": null}
}
```

필드 설명: [MeetingView](#meetingview)

#### API-27 모임 수정

```http
PATCH /api/meetings/{shareToken}
```

보낸 항목만 바꾼다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 방장 | 200 OK | - | F1303 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | path | string | 필수 | 모임 참여 링크의 토큰 |

**요청 본문**

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `subpurposeCode` | string | 선택 | 모임 목적 코드. [코드 값](#1-6-코드-값) |
| `title` | string | 선택 | 모임 이름 (최대 40자) |
| `customPurpose` | object | 선택 | 직접 입력한 목적. 목적 코드와 함께 보낸다 |
| `customPurpose.themeCode` | string | 선택 | 업종 테마 코드 (최대 24자) |
| `customPurpose.keyword` | string | 선택 | 가게 검색어 (최대 20자) |
| `customPurpose.source` | string | 선택 | 해석 방법. [코드 값](#1-6-코드-값) |

```json
{
  "title": "토요일 점심 모임"
}
```

**응답**

```json
{
  "title": "금요일 저녁 모임",
  "subpurposeCode": "DINING_MEAL",
  "purposeLabel": "식사",
  "createdAt": "2026-12-21T09:30:00Z",
  "participants": [
    {
      "id": 12,
      "nickname": "민지",
      "displayLocation": "강남역 근처",
      "hasLocation": true,
      "preference": "OPTIMAL",
      "maxTravelMinutes": 45,
      "maxTransfers": 1,
      "maxWalkingMinutes": null,
      "me": true,
      "shareRoute": true,
      "addedByHost": false
    }
  ],
  "latestRecommendationId": "a1b2c3d4",
  "host": false,
  "myParticipantId": 12,
  "decision": {
    "recommendationId": "a1b2c3d4",
    "tallies": [{"stationGroupId": "G0017", "count": 1, "voters": ["민지"]}],
    "myVote": "G0017",
    "confirmed": null
  },
  "schedule": {"mode": "POLL", "confirmedTime": null}
}
```

필드 설명: [MeetingView](#meetingview)

#### API-28 모임 삭제

```http
DELETE /api/meetings/{shareToken}
```

참여자, 추천, 투표를 함께 삭제한다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 방장 | 204 No Content | - | F1304 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | path | string | 필수 | 모임 참여 링크의 토큰 |

**응답** 본문 없음

### 3-6. 참여자

[API 목록으로](#2-api-목록)

#### API-29 모임 참여

```http
POST /api/meetings/{shareToken}/participants
```

닉네임, 출발지, 이동 조건을 등록한다. 비회원도 참여할 수 있다. 출발지는 `origin`과 `originStationId` 중 하나를 보낸다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 링크 | 201 Created | 시간당 60회 | F1311 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | path | string | 필수 | 모임 참여 링크의 토큰 |

**요청 본문**

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `nickname` | string | 필수 | 닉네임 (1 ~ 20자) |
| `origin` | object | 선택 | 출발지 좌표. API-59 결과를 쓴다 |
| `origin.lat` | double | 필수 | 위도 (33 ~ 39) |
| `origin.lng` | double | 필수 | 경도 (124 ~ 132) |
| `origin.label` | string | 선택 | 장소 이름 (최대 100자) |
| `originStationId` | string | 선택 | 출발역 id (최대 16자) |
| `maxTravelMinutes` | int | 선택 | 최대 이동 시간(분), 기본 45 (10 ~ 180) |
| `maxTransfers` | int | 선택 | 최대 환승 횟수. 없으면 제한 없음 (0 ~ 5) |
| `maxWalkingMinutes` | int | 선택 | 최대 도보 시간(분). 없으면 제한 없음 (0 ~ 60) |
| `preference` | string | 선택 | 교통수단 선호, 기본 `OPTIMAL`. [코드 값](#1-6-코드-값) |
| `shareRoute` | boolean | 선택 | 내 상세 경로를 다른 참여자에게 공개, 기본 `false`. 참여 화면(API-29)은 `true`로 보낸다 |

```json
{
  "nickname": "민지",
  "origin": {"label": "강남역", "lat": 37.4977, "lng": 127.0279},
  "maxTravelMinutes": 45,
  "maxTransfers": 1,
  "preference": "OPTIMAL",
  "shareRoute": true
}
```

**응답**

```json
{
  "participantToken": "pT4nLw8...",
  "participant": {
    "id": 12,
    "nickname": "민지",
    "displayLocation": "강남역 근처",
    "hasLocation": true,
    "preference": "OPTIMAL",
    "maxTravelMinutes": 45,
    "maxTransfers": 1,
    "maxWalkingMinutes": null,
    "me": true,
    "shareRoute": true,
    "addedByHost": false
  }
}
```

| 필드 | 타입 | 설명 |
|---|---|---|
| `participantToken` | string | 참여자 토큰. 이 응답에서만 받을 수 있다 |
| `participant` | object | 등록한 참여자. [ParticipantView](#participantview) |

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 400 | `INVALID_INPUT` | 출발지가 없거나 추천 범위 밖 |
| 409 | `CONFLICT` | 참여자가 이미 8명 |
| 409 | `CONFLICT` | 모임에 같은 닉네임이 있음 |
| 409 | `ALREADY_JOINED_AS_MEMBER` | 이미 이 모임에 참여한 회원 |

#### API-30 방장이 참여자 추가

```http
POST /api/meetings/{shareToken}/participants/by-host
```

방장이 다른 사람을 대신 등록한다. 등록한 참여자의 조건은 방장이 고친다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 방장 | 201 Created | 시간당 60회 | F1313 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | path | string | 필수 | 모임 참여 링크의 토큰 |

**요청 본문**

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `nickname` | string | 필수 | 닉네임 (1 ~ 20자) |
| `origin` | object | 선택 | 출발지 좌표. API-59 결과를 쓴다 |
| `origin.lat` | double | 필수 | 위도 (33 ~ 39) |
| `origin.lng` | double | 필수 | 경도 (124 ~ 132) |
| `origin.label` | string | 선택 | 장소 이름 (최대 100자) |
| `originStationId` | string | 선택 | 출발역 id (최대 16자) |
| `maxTravelMinutes` | int | 선택 | 최대 이동 시간(분), 기본 45 (10 ~ 180) |
| `maxTransfers` | int | 선택 | 최대 환승 횟수. 없으면 제한 없음 (0 ~ 5) |
| `maxWalkingMinutes` | int | 선택 | 최대 도보 시간(분). 없으면 제한 없음 (0 ~ 60) |
| `preference` | string | 선택 | 교통수단 선호, 기본 `OPTIMAL`. [코드 값](#1-6-코드-값) |
| `shareRoute` | boolean | 선택 | 내 상세 경로를 다른 참여자에게 공개, 기본 `false`. 참여 화면(API-29)은 `true`로 보낸다 |

```json
{
  "nickname": "준호",
  "originStationId": "G0017",
  "maxTravelMinutes": 45,
  "maxTransfers": 1
}
```

**응답**

```json
{
  "id": 13,
  "nickname": "준호",
  "displayLocation": "강남역 근처",
  "hasLocation": true,
  "preference": "OPTIMAL",
  "maxTravelMinutes": 45,
  "maxTransfers": 1,
  "maxWalkingMinutes": null,
  "me": false,
  "shareRoute": false,
  "addedByHost": true
}
```

필드 설명: [ParticipantView](#participantview)

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 400 | `INVALID_INPUT` | 출발지가 없거나 추천 범위 밖 |
| 409 | `CONFLICT` | 참여자가 이미 8명 |
| 409 | `CONFLICT` | 모임에 같은 닉네임이 있음 |

#### API-31 참여자 조건 수정

```http
PATCH /api/participants/{id}
```

보낸 항목만 바꾼다. 환승, 도보 제한을 없애려면 `clear`로 시작하는 필드를 `true`로 보낸다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 본인, 추가한 방장 | 200 OK | - | F1312 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `id` | path | long | 필수 | 참여자 id |

**요청 본문**

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `nickname` | string | 선택 | 닉네임 (1 ~ 20자) |
| `origin` | object | 선택 | 출발지 좌표. API-59 결과를 쓴다 |
| `origin.lat` | double | 필수 | 위도 (33 ~ 39) |
| `origin.lng` | double | 필수 | 경도 (124 ~ 132) |
| `origin.label` | string | 선택 | 장소 이름 (최대 100자) |
| `originStationId` | string | 선택 | 출발역 id (최대 16자) |
| `maxTravelMinutes` | int | 선택 | 최대 이동 시간(분) (10 ~ 180) |
| `maxTransfers` | int | 선택 | 최대 환승 횟수 (0 ~ 5) |
| `clearMaxTransfers` | boolean | 선택 | `true`면 환승 제한 해제 |
| `maxWalkingMinutes` | int | 선택 | 최대 도보 시간(분) (0 ~ 60) |
| `clearMaxWalkingMinutes` | boolean | 선택 | `true`면 도보 제한 해제 |
| `preference` | string | 선택 | 교통수단 선호. [코드 값](#1-6-코드-값) |
| `shareRoute` | boolean | 선택 | 내 상세 경로를 다른 참여자에게 공개 |

```json
{
  "maxTravelMinutes": 60,
  "clearMaxTransfers": true
}
```

**응답**

```json
{
  "id": 12,
  "nickname": "민지",
  "displayLocation": "강남역 근처",
  "hasLocation": true,
  "preference": "OPTIMAL",
  "maxTravelMinutes": 60,
  "maxTransfers": null,
  "maxWalkingMinutes": null,
  "me": true,
  "shareRoute": true,
  "addedByHost": false
}
```

필드 설명: [ParticipantView](#participantview)

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 404 | `RESOURCE_NOT_FOUND` | 참여자가 없음 |
| 400 | `INVALID_INPUT` | 출발지가 없거나 추천 범위 밖 |
| 409 | `CONFLICT` | 모임에 같은 닉네임이 있음 |

#### API-32 참여자 빼기

```http
DELETE /api/participants/{id}
```

참여자와 출발지 정보를 삭제한다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 본인, 방장 | 204 No Content | - | F1312 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `id` | path | long | 필수 | 참여자 id |

**응답** 본문 없음

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 404 | `RESOURCE_NOT_FOUND` | 참여자가 없음 |

### 3-7. 추천

[API 목록으로](#2-api-목록)

#### API-33 모임 추천 시작

**출발지 검색부터 결과까지**　API-59에서 고른 좌표를 API-29로 등록한다. 방장이 API-33을 호출하면 서버가 참여자의 좌표와 이동 조건을 읽는다. 클라이언트는 API-34로 작업 상태와 결과를 확인한다. 투표는 API-35, 확정은 API-37이다.

일반 추천은 보정한 상권 중심을 도착점으로 쓰고, 보정하지 않은 곳은 역 좌표를 쓴다. [추천 엔진 설계서](RecommendationEngine.md) 7~9절에 경로 추정과 최종 검증 기준이 있다.

```http
POST /api/meetings/{shareToken}/recommendations
```

추천 작업을 만들고 바로 응답한다. 결과는 API-34로 조회한다. 진행 중인 작업이 있으면 그 작업을 돌려준다. 본문은 생략할 수 있다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 방장 | 202 Accepted | 시간당 8회 | F1331, F1333 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | path | string | 필수 | 모임 참여 링크의 토큰 |
| `method` | query | string | 선택 | 추천 방식, 기본 `PURPOSE_FIT`. 다른 값: `MIDPOINT` |

**요청 본문**

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `excludeStationIds` | string[] | 선택 | 추천에서 뺄 역 id (최대 30개) |

```json
{
  "excludeStationIds": ["G0019"]
}
```

**응답**

```json
{
  "jobId": "a1b2c3d4",
  "status": "RUNNING",
  "method": "PURPOSE_FIT",
  "progress": {"stage": "ROUTING", "routesDone": 3, "routesTotal": 16},
  "result": null,
  "error": null,
  "createdAt": "2026-12-21T09:30:00Z",
  "finishedAt": null
}
```

필드 설명: [JobView](#jobview)

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 409 | `CONFLICT` | 참여자가 2명 미만이거나, 시간이 정해지지 않았거나, 출발지가 없는 참여자가 있음 |
| 429 | `QUOTA_EXCEEDED` | 오늘 쓸 수 있는 장소 검색 한도가 부족함 (경로 한도가 부족하면 버스와 지하철 노선으로 계산한 예상 시간으로 추천) |
| 503 | `SERVICE_UNAVAILABLE` | 대기 중인 추천이 많음 |

#### API-34 모임 추천 조회

```http
GET /api/recommendations/{id}
```

진행 단계와 추천 결과를 조회한다. 끝날 때까지 1초 간격으로 호출한다. 다른 참여자의 출발지 근처 도보 구간은 경로를 공개한 경우에만 보이고, 숨기면 탑승 구간만 보인다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 링크 | 200 OK | - | F1331, F1332, F1333 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `id` | path | string | 필수 | 추천 id |
| `X-Share-Token` | header | string | 필수 | 모임 참여 링크의 토큰 |

**응답**

```json
{
  "jobId": "a1b2c3d4",
  "status": "DONE",
  "method": "PURPOSE_FIT",
  "progress": {"stage": "DONE", "routesDone": 16, "routesTotal": 16},
  "result": {
    "status": "DONE",
    "subpurposeCode": "DINING_MEAL",
    "recommendations": [
      {
        "candidateAreaId": "G0017",
        "displayName": "강남",
        "rank": 1,
        "travel": {
          "maxMinutes": 32,
          "spreadMinutes": 8,
          "allWithinLimits": true,
          "estimated": false
        },
        "purposeFit": {"level": "GOOD", "headline": "식사 모임에 잘 맞아요"},
        "participants": [
          {
            "nickname": "민지",
            "durationMinutes": 32,
            "transferCount": 1,
            "limitMinutes": 45,
            "withinLimit": true
          }
        ]
      }
    ],
    "nearbyRecommendations": [],
    "warnings": []
  },
  "error": null,
  "createdAt": "2026-12-21T09:30:00Z",
  "finishedAt": "2026-12-21T09:30:12Z",
  "stale": false
}
```

필드 설명: [JobView](#jobview)

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 401 | `UNAUTHORIZED` | `X-Share-Token`이 없음 |
| 404 | `RESOURCE_NOT_FOUND` | 추천이 없거나 다른 모임의 추천 |

### 3-8. 투표, 확정

[API 목록으로](#2-api-목록)

#### API-35 장소 투표

```http
POST /api/meetings/{shareToken}/vote
```

가장 최근 추천 결과 중 한 곳에 투표한다. 다시 보내면 표가 바뀐다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 참여자 | 200 OK | - | F1315 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | path | string | 필수 | 모임 참여 링크의 토큰 |

**요청 본문**

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `recommendationId` | string | 필수 | 가장 최근 추천 id (1 ~ 32자) |
| `stationGroupId` | string | 필수 | 고른 역 id. 결과 카드의 `candidateAreaId` (1 ~ 16자) |

```json
{
  "recommendationId": "a1b2c3d4",
  "stationGroupId": "G0017"
}
```

**응답**

```json
{
  "title": "금요일 저녁 모임",
  "subpurposeCode": "DINING_MEAL",
  "purposeLabel": "식사",
  "createdAt": "2026-12-21T09:30:00Z",
  "participants": [
    {
      "id": 12,
      "nickname": "민지",
      "displayLocation": "강남역 근처",
      "hasLocation": true,
      "preference": "OPTIMAL",
      "maxTravelMinutes": 45,
      "maxTransfers": 1,
      "maxWalkingMinutes": null,
      "me": true,
      "shareRoute": true,
      "addedByHost": false
    }
  ],
  "latestRecommendationId": "a1b2c3d4",
  "host": false,
  "myParticipantId": 12,
  "decision": {
    "recommendationId": "a1b2c3d4",
    "tallies": [{"stationGroupId": "G0017", "count": 1, "voters": ["민지"]}],
    "myVote": "G0017",
    "confirmed": null
  },
  "schedule": {"mode": "POLL", "confirmedTime": null}
}
```

필드 설명: [MeetingView](#meetingview)

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 400 | `INVALID_INPUT` | 추천 결과에 없는 장소 |
| 409 | `CONFLICT` | 추천 결과가 없거나, 끝나지 않았거나, 새 추천이 나옴 |

#### API-36 투표 취소

```http
DELETE /api/meetings/{shareToken}/vote
```

내 표를 취소한다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 참여자 | 200 OK | - | F1315 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | path | string | 필수 | 모임 참여 링크의 토큰 |

**응답**

```json
{
  "title": "금요일 저녁 모임",
  "subpurposeCode": "DINING_MEAL",
  "purposeLabel": "식사",
  "createdAt": "2026-12-21T09:30:00Z",
  "participants": [
    {
      "id": 12,
      "nickname": "민지",
      "displayLocation": "강남역 근처",
      "hasLocation": true,
      "preference": "OPTIMAL",
      "maxTravelMinutes": 45,
      "maxTransfers": 1,
      "maxWalkingMinutes": null,
      "me": true,
      "shareRoute": true,
      "addedByHost": false
    }
  ],
  "latestRecommendationId": "a1b2c3d4",
  "host": false,
  "myParticipantId": 12,
  "decision": {"recommendationId": "a1b2c3d4", "tallies": [], "myVote": null, "confirmed": null},
  "schedule": {"mode": "POLL", "confirmedTime": null}
}
```

필드 설명: [MeetingView](#meetingview)

#### API-37 장소 확정

```http
POST /api/meetings/{shareToken}/confirmation
```

가장 최근 추천 결과 중 한 곳을 확정한다. 다시 보내면 바뀐다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 방장 | 200 OK | - | F1316 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | path | string | 필수 | 모임 참여 링크의 토큰 |

**요청 본문**

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `recommendationId` | string | 필수 | 가장 최근 추천 id (1 ~ 32자) |
| `stationGroupId` | string | 필수 | 고른 역 id. 결과 카드의 `candidateAreaId` (1 ~ 16자) |

```json
{
  "recommendationId": "a1b2c3d4",
  "stationGroupId": "G0017"
}
```

**응답**

```json
{
  "title": "금요일 저녁 모임",
  "subpurposeCode": "DINING_MEAL",
  "purposeLabel": "식사",
  "createdAt": "2026-12-21T09:30:00Z",
  "participants": [
    {
      "id": 12,
      "nickname": "민지",
      "displayLocation": "강남역 근처",
      "hasLocation": true,
      "preference": "OPTIMAL",
      "maxTravelMinutes": 45,
      "maxTransfers": 1,
      "maxWalkingMinutes": null,
      "me": true,
      "shareRoute": true,
      "addedByHost": false
    }
  ],
  "latestRecommendationId": "a1b2c3d4",
  "host": true,
  "myParticipantId": 12,
  "decision": {
    "recommendationId": "a1b2c3d4",
    "tallies": [{"stationGroupId": "G0017", "count": 1, "voters": ["민지"]}],
    "myVote": "G0017",
    "confirmed": {
      "stationGroupId": "G0017",
      "stationName": "강남",
      "confirmedAt": "2026-12-22T09:00:00Z",
      "fromLatestRecommendation": true
    }
  },
  "schedule": {"mode": "POLL", "confirmedTime": null}
}
```

필드 설명: [MeetingView](#meetingview)

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 400 | `INVALID_INPUT` | 추천 결과에 없는 장소 |
| 409 | `CONFLICT` | 추천 결과가 없거나, 끝나지 않았거나, 새 추천이 나옴 |

#### API-38 장소 확정 취소

```http
DELETE /api/meetings/{shareToken}/confirmation
```

확정한 장소를 취소한다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 방장 | 200 OK | - | F1316 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | path | string | 필수 | 모임 참여 링크의 토큰 |

**응답**

```json
{
  "title": "금요일 저녁 모임",
  "subpurposeCode": "DINING_MEAL",
  "purposeLabel": "식사",
  "createdAt": "2026-12-21T09:30:00Z",
  "participants": [
    {
      "id": 12,
      "nickname": "민지",
      "displayLocation": "강남역 근처",
      "hasLocation": true,
      "preference": "OPTIMAL",
      "maxTravelMinutes": 45,
      "maxTransfers": 1,
      "maxWalkingMinutes": null,
      "me": true,
      "shareRoute": true,
      "addedByHost": false
    }
  ],
  "latestRecommendationId": "a1b2c3d4",
  "host": false,
  "myParticipantId": 12,
  "decision": {
    "recommendationId": "a1b2c3d4",
    "tallies": [{"stationGroupId": "G0017", "count": 1, "voters": ["민지"]}],
    "myVote": "G0017",
    "confirmed": null
  },
  "schedule": {"mode": "POLL", "confirmedTime": null}
}
```

필드 설명: [MeetingView](#meetingview)

### 3-9. 일정

[API 목록으로](#2-api-목록)

#### API-39 일정 조회

```http
GET /api/meetings/{shareToken}/schedule
```

후보 날짜, 30분 단위 가능 시간, 참석 여부를 조회한다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 링크 | 200 OK | - | F1317, F1318 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | path | string | 필수 | 모임 참여 링크의 토큰 |

**응답**

```json
{
  "mode": "POLL",
  "candidateDates": ["2026-12-26", "2026-12-27"],
  "confirmedTime": null,
  "editable": true,
  "participants": [
    {"id": 12, "nickname": "민지", "responded": true},
    {"id": 13, "nickname": "준호", "responded": true}
  ],
  "myParticipantId": 12,
  "myAvailability": {"2026-12-26": {"type": "RANGES", "ranges": [{"start": "18:00", "end": "21:00"}]}},
  "allAvailable": [
    {
      "date": "2026-12-26",
      "start": "18:00",
      "end": "21:00",
      "availableCount": 2,
      "available": [12, 13]
    }
  ]
}
```

필드 설명: [ScheduleView](#scheduleview)

#### API-40 일정 방식 변경

```http
PUT /api/meetings/{shareToken}/schedule
```

시간을 함께 정할지(`POLL`), 방장이 정할지(`HOST`) 고른다. 이미 받은 응답이 지워지는 변경이면 저장하지 않고 `applied: false`를 돌려준다. `confirm: true`로 다시 보내면 저장한다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 방장 | 200 OK | 시간당 120회 | F1317 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | path | string | 필수 | 모임 참여 링크의 토큰 |

**요청 본문**

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `mode` | string | 필수 | `POLL` 함께 정하기, `HOST` 방장이 정하기 |
| `candidateDates` | string[] | 선택 | 후보 날짜. `POLL`일 때 최대 14개 |
| `time` | object | 선택 | 약속 시간. `HOST`일 때 |
| `time.date` | string | 필수 | 날짜 |
| `time.start` | string | 필수 | 시작 시각 |
| `time.end` | string | 필수 | 종료 시각 |
| `confirm` | boolean | 선택 | `true`면 확인이 필요한 변경도 저장 |

```json
{
  "mode": "HOST",
  "time": {"date": "2026-12-26", "start": "18:00", "end": "21:00"},
  "confirm": false
}
```

**응답**

```json
{
  "applied": false,
  "schedule": null,
  "confirmation": {"kind": "DROP_RESPONSES", "droppedResponses": 2, "unavailableNicknames": []}
}
```

필드 설명: [ApplyResult](#applyresult)

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 400 | `INVALID_INPUT` | 오늘부터 60일을 벗어난 날짜이거나 후보 날짜가 14개 초과 |
| 409 | `CONFLICT` | 이미 시간을 확정함 |

#### API-41 가능 시간 입력

```http
PUT /api/participants/{id}/availability
```

날짜별 가능 시간을 저장한다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 본인, 추가한 방장 | 200 OK | 시간당 120회 | F1318 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `id` | path | long | 필수 | 참여자 id |

**요청 본문**

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `days` | object | 필수 | 날짜별 가능 시간. 키는 후보 날짜 |
| `days.{key}.type` | string | 필수 | `RANGES` 시간 지정, `ALL_DAY` 종일 가능, `NONE` 불가 |
| `days.{key}.ranges` | object[] | 선택 | 가능한 시간. `RANGES`일 때 (최대 10개) |
| `days.{key}.ranges[].start` | string | 필수 | 시작 시각 |
| `days.{key}.ranges[].end` | string | 필수 | 종료 시각 |

```json
{
  "days": {
    "2026-12-26": {"type": "RANGES", "ranges": [{"start": "18:00", "end": "21:00"}]},
    "2026-12-27": {"type": "NONE"}
  }
}
```

**응답**

```json
{
  "mode": "POLL",
  "candidateDates": ["2026-12-26", "2026-12-27"],
  "confirmedTime": null,
  "editable": true,
  "participants": [
    {"id": 12, "nickname": "민지", "responded": true},
    {"id": 13, "nickname": "준호", "responded": true}
  ],
  "myParticipantId": 12,
  "myAvailability": {"2026-12-26": {"type": "RANGES", "ranges": [{"start": "18:00", "end": "21:00"}]}},
  "allAvailable": [
    {
      "date": "2026-12-26",
      "start": "18:00",
      "end": "21:00",
      "availableCount": 2,
      "available": [12, 13]
    }
  ]
}
```

필드 설명: [ScheduleView](#scheduleview)

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 404 | `RESOURCE_NOT_FOUND` | 참여자가 없음 |
| 400 | `INVALID_INPUT` | 30분 단위가 아니거나 떨어진 시간이 하루 6개 초과 |
| 409 | `CONFLICT` | 방장이 정하는 모임이거나, 시간이 확정됐거나, 후보 날짜가 지남 |

#### API-42 시간 확정

```http
POST /api/meetings/{shareToken}/schedule/confirmation
```

후보 날짜 중에서 약속 시간을 확정한다. 안 되는 참여자가 있으면 저장하지 않고 `applied: false`를 돌려준다. `confirm: true`로 다시 보내면 확정한다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 방장 | 200 OK | 시간당 120회 | F1317 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | path | string | 필수 | 모임 참여 링크의 토큰 |

**요청 본문**

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `date` | string | 필수 | 날짜 |
| `start` | string | 필수 | 시작 시각 |
| `end` | string | 필수 | 종료 시각 |
| `confirm` | boolean | 선택 | `true`면 확인이 필요한 변경도 저장 |

```json
{
  "date": "2026-12-26",
  "start": "18:00",
  "end": "21:00",
  "confirm": false
}
```

**응답**

```json
{
  "applied": false,
  "schedule": null,
  "confirmation": {"kind": "UNAVAILABLE", "droppedResponses": 0, "unavailableNicknames": ["준호"]}
}
```

필드 설명: [ApplyResult](#applyresult)

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 400 | `INVALID_INPUT` | 후보에 없는 날짜이거나 잘못된 시간 |
| 409 | `CONFLICT` | 방장이 정하는 모임이거나 이미 확정함 |

#### API-43 시간 확정 취소

```http
DELETE /api/meetings/{shareToken}/schedule/confirmation
```

확정을 취소하고 가능 시간 입력을 다시 연다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 방장 | 200 OK | 시간당 120회 | F1317 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | path | string | 필수 | 모임 참여 링크의 토큰 |

**응답**

```json
{
  "mode": "POLL",
  "candidateDates": ["2026-12-26", "2026-12-27"],
  "confirmedTime": null,
  "editable": true,
  "participants": [
    {"id": 12, "nickname": "민지", "responded": true},
    {"id": 13, "nickname": "준호", "responded": true}
  ],
  "myParticipantId": 12,
  "myAvailability": {"2026-12-26": {"type": "RANGES", "ranges": [{"start": "18:00", "end": "21:00"}]}},
  "allAvailable": [
    {
      "date": "2026-12-26",
      "start": "18:00",
      "end": "21:00",
      "availableCount": 2,
      "available": [12, 13]
    }
  ]
}
```

필드 설명: [ScheduleView](#scheduleview)

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 409 | `CONFLICT` | 방장이 정하는 모임 |

#### API-44 참석 여부 입력

```http
PUT /api/participants/{id}/attendance
```

방장이 시간을 정한 모임에서 참석 여부를 표시한다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 본인, 추가한 방장 | 200 OK | 시간당 120회 | F1319 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `id` | path | long | 필수 | 참여자 id |

**요청 본문**

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `answer` | string | 필수 | `YES` 참석, `NO` 불참 |

```json
{
  "answer": "YES"
}
```

**응답**

```json
{
  "mode": "POLL",
  "candidateDates": ["2026-12-26", "2026-12-27"],
  "confirmedTime": null,
  "editable": true,
  "participants": [
    {"id": 12, "nickname": "민지", "responded": true},
    {"id": 13, "nickname": "준호", "responded": true}
  ],
  "myParticipantId": 12,
  "myAvailability": {"2026-12-26": {"type": "RANGES", "ranges": [{"start": "18:00", "end": "21:00"}]}},
  "allAvailable": [
    {
      "date": "2026-12-26",
      "start": "18:00",
      "end": "21:00",
      "availableCount": 2,
      "available": [12, 13]
    }
  ]
}
```

필드 설명: [ScheduleView](#scheduleview)

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 404 | `RESOURCE_NOT_FOUND` | 참여자가 없음 |
| 409 | `CONFLICT` | 함께 시간을 정하는 모임 |

### 3-10. 출발, 경로

[API 목록으로](#2-api-목록)

#### API-45 귀가 마감 입력

```http
PUT /api/participants/{id}/home-by
```

집에 도착해야 하는 시각을 저장한다. `null`을 보내면 지운다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 본인, 추가한 방장 | 200 OK | 시간당 60회 | F1320 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `id` | path | long | 필수 | 참여자 id |

**요청 본문**

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `homeBy` | string | 선택 | 귀가 마감 시각. `null`이면 삭제 |

```json
{
  "homeBy": "23:00"
}
```

**응답**

```json
{
  "participantId": 12,
  "homeBy": "23:00"
}
```

| 필드 | 타입 | 설명 |
|---|---|---|
| `participantId` | long | 참여자 id |
| `homeBy` | string | 귀가 마감 시각 |

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 404 | `RESOURCE_NOT_FOUND` | 참여자가 없음 |
| 400 | `INVALID_INPUT` | 30분 단위가 아님 |

#### API-46 출발 시각 조회

```http
GET /api/meetings/{shareToken}/departures
```

확정한 장소와 시간을 기준으로 사람별 출발 시각과 귀가 예상 시각을 조회한다. 장소나 시간이 정해지지 않았으면 `ready: false`.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 참여자, 방장 | 200 OK | - | F1338 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | path | string | 필수 | 모임 참여 링크의 토큰 |

**응답**

```json
{
  "ready": true,
  "homeBys": {"12": "23:00"},
  "date": "2026-12-26",
  "start": "18:00",
  "end": "21:00",
  "placeName": "강남",
  "source": "RECOMMENDATION",
  "rows": [
    {
      "participantId": 12,
      "nickname": "민지",
      "me": true,
      "status": "OK",
      "travelMinutes": 32,
      "leaveBy": {"time": "17:25", "dayOffset": 0},
      "homeArrival": {"time": "21:35", "dayOffset": 0},
      "homeBy": "23:00",
      "homeStatus": "OK"
    }
  ]
}
```

| 필드 | 타입 | 설명 |
|---|---|---|
| `ready` | boolean | 출발 시각을 계산할 수 있는지 |
| `reason` | string | 계산할 수 없는 이유. `NO_TIME` 시간 미정, `NO_PLACE` 장소 미정 |
| `homeBys` | object | 참여자별 귀가 마감. 키는 참여자 id |
| `date` | string | 날짜 |
| `start` | string | 시작 시각 |
| `end` | string | 종료 시각 |
| `placeName` | string | 확정한 역 이름 |
| `source` | string | 이동 시간 출처. `RECOMMENDATION`, `ROUTE`, `ESTIMATE` |
| `rows` | object[] | 참여자별 결과 |
| `rows[].participantId` | long | 참여자 id |
| `rows[].nickname` | string | 닉네임 |
| `rows[].me` | boolean | 나인지 |
| `rows[].status` | string | `OK`, `NO_ORIGIN` 출발지 없음, `ROUTE_FAILED` 경로 조회 실패 |
| `rows[].travelMinutes` | int | 이동 시간(분) |
| `rows[].estimated` | boolean | 추정한 시간인지 |
| `rows[].leaveBy` | object | 늦어도 출발할 시각 |
| `rows[].leaveBy.time` | string | 시각 |
| `rows[].leaveBy.dayOffset` | int | 약속 날짜 기준. -1 전날, 0 당일, 1 다음 날 |
| `rows[].homeArrival` | object | 귀가 예상 시각 |
| `rows[].homeArrival.time` | string | 시각 |
| `rows[].homeArrival.dayOffset` | int | 약속 날짜 기준. -1 전날, 0 당일, 1 다음 날 |
| `rows[].homeBy` | string | 귀가 마감 시각 |
| `rows[].homeStatus` | string | `NONE` 마감 없음, `OK` 지킬 수 있음, `LATE` 늦음 |
| `rows[].lateMinutes` | int | 늦는 시간(분) |
| `rows[].leaveVenueBy` | object | 마감을 지키려면 모임에서 나설 시각 |
| `rows[].leaveVenueBy.time` | string | 시각 |
| `rows[].leaveVenueBy.dayOffset` | int | 약속 날짜 기준. -1 전날, 0 당일, 1 다음 날 |
| `rows[].deadlineBeforeEnd` | boolean | 귀가 마감이 모임 종료보다 빠른지 |
| `rows[].attendance` | string | 참석 여부 |

#### API-70 확정 장소 경로 조회

```http
GET /api/meetings/{shareToken}/confirmed-route
```

확정한 장소까지 참여자별 경로를 조회한다. 장소를 확정하지 않았으면 `ready: false`.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 참여자, 방장 | 200 OK | - | F1336 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | path | string | 필수 | 모임 참여 링크의 토큰 |

**응답**

```json
{
  "ready": true,
  "card": {
    "candidateAreaId": "G0017",
    "displayName": "강남",
    "participants": [
      {
        "nickname": "민지",
        "durationMinutes": 32,
        "transferCount": 1,
        "legs": [
          {
            "mode": "SUBWAY",
            "durationSeconds": 1500,
            "lineNames": ["2호선"],
            "boardingStop": "홍대입구",
            "alightingStop": "강남"
          }
        ]
      }
    ]
  }
}
```

| 필드 | 타입 | 설명 |
|---|---|---|
| `ready` | boolean | 경로를 보여 줄 수 있는지 |
| `card` | object | 추천 결과 카드와 같은 형식. [Card](#card) |

### 3-11. AI

[API 목록으로](#2-api-목록)

#### API-47 자연어 조건 미리보기

```http
POST /api/participants/{id}/conditions/preview
```

문장을 이동 조건, 가능 시간, 귀가 마감으로 바꿔 보여 준다. 저장하지 않는다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 본인 | 200 OK | 시간당 30회 | F1310, F1342 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `id` | path | long | 필수 | 참여자 id |

**요청 본문**

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `text` | string | 필수 | 조건 문장 (1 ~ 200자) |

```json
{
  "text": "환승은 한 번까지만 하고 싶어요"
}
```

**응답**

```json
{
  "source": "AI",
  "changes": [{"field": "maxTransfers", "label": "환승", "before": "상관없음", "after": "1회까지"}],
  "suggestions": [],
  "notApplied": [],
  "patch": {"maxTransfers": 1},
  "tools": []
}
```

| 필드 | 타입 | 설명 |
|---|---|---|
| `source` | string | `AI` 해석함, `UNAVAILABLE` AI를 쓸 수 없음 |
| `changes` | object[] | 바뀌는 내 조건 |
| `changes[].field` | string | 바뀌는 항목 |
| `changes[].label` | string | 항목 이름 |
| `changes[].before` | string | 이전 값 |
| `changes[].after` | string | 바뀐 값 |
| `suggestions` | object[] | 방장에게 전달할 제안 |
| `suggestions[].kind` | string | `EXCLUDE_STATION` 역 제외, `PURPOSE` 목적 |
| `suggestions[].value` | string | 제안 값 |
| `suggestions[].label` | string | 화면에 표시할 문장 |
| `notApplied` | string[] | 반영하지 못한 내용 |
| `patch` | object | 저장할 값. API-48에 그대로 보낸다 |
| `patch.maxTravelMinutes` | int | 최대 이동 시간(분) |
| `patch.maxTransfers` | int | 최대 환승 횟수 |
| `patch.clearMaxTransfers` | boolean | `true`면 환승 제한 해제 |
| `patch.maxWalkingMinutes` | int | 최대 도보 시간(분) |
| `patch.clearMaxWalkingMinutes` | boolean | `true`면 도보 제한 해제 |
| `patch.preference` | string | 교통수단 선호 |
| `patch.excludeStationIds` | string[] | 방장에게 제안할 제외 역 id |
| `patch.purposeHint` | string | 방장에게 제안할 목적 |
| `patch.availability` | object[] | 날짜별 가능 시간 |
| `patch.availability[].date` | string | 날짜 |
| `patch.availability[].type` | string | `RANGES`, `ALL_DAY`, `NONE` |
| `patch.availability[].ranges` | object[] | 가능한 시간 |
| `patch.availability[].ranges[].start` | string | 시작 시각 |
| `patch.availability[].ranges[].end` | string | 종료 시각 |
| `patch.homeBy` | string | 귀가 마감 시각 |
| `patch.clearHomeBy` | boolean | `true`면 귀가 마감 삭제 |
| `tools` | string[] | 해석에 쓴 Tool 이름 |

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 404 | `RESOURCE_NOT_FOUND` | 참여자가 없음 |

#### API-48 자연어 조건 저장

```http
POST /api/participants/{id}/conditions/apply
```

미리보기에서 받은 `patch`를 그대로 보내 저장한다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 본인 | 200 OK | - | F1310, F1342 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `id` | path | long | 필수 | 참여자 id |

**요청 본문**

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `maxTravelMinutes` | int | 선택 | 최대 이동 시간(분) (10 ~ 180) |
| `maxTransfers` | int | 선택 | 최대 환승 횟수 (0 ~ 5) |
| `clearMaxTransfers` | boolean | 선택 | `true`면 환승 제한 해제 |
| `maxWalkingMinutes` | int | 선택 | 최대 도보 시간(분) (0 ~ 60) |
| `clearMaxWalkingMinutes` | boolean | 선택 | `true`면 도보 제한 해제 |
| `preference` | string | 선택 | 교통수단 선호 (최대 16자) |
| `excludeStationIds` | string[] | 선택 | 방장에게 제안할 제외 역 id (최대 5개) |
| `purposeHint` | string | 선택 | 방장에게 제안할 목적 (최대 40자) |
| `availability` | object[] | 선택 | 날짜별 가능 시간 (최대 14개) |
| `availability[].date` | string | 필수 | 날짜 (1 ~ 10자) |
| `availability[].type` | string | 필수 | `RANGES`, `ALL_DAY`, `NONE` (1 ~ 8자) |
| `availability[].ranges` | object[] | 선택 | 가능한 시간 (최대 10개) |
| `availability[].ranges[].start` | string | 필수 | 시작 시각 (1 ~ 5자) |
| `availability[].ranges[].end` | string | 필수 | 종료 시각 (1 ~ 5자) |
| `homeBy` | string | 선택 | 귀가 마감 시각 (최대 5자) |
| `clearHomeBy` | boolean | 선택 | `true`면 귀가 마감 삭제 |

```json
{
  "maxTransfers": 1
}
```

**응답**

```json
{
  "participant": null,
  "suggestionsAdded": 0,
  "availabilityDays": 1,
  "homeByChanged": false
}
```

| 필드 | 타입 | 설명 |
|---|---|---|
| `participant` | object | 바뀐 참여자. 이동 조건이 그대로면 `null`. [ParticipantView](#participantview) |
| `suggestionsAdded` | int | 방장에게 전달한 제안 수 |
| `availabilityDays` | int | 가능 시간을 바꾼 날짜 수 |
| `homeByChanged` | boolean | 귀가 마감을 바꿨는지 |

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 404 | `RESOURCE_NOT_FOUND` | 참여자가 없음 |
| 400 | `INVALID_INPUT` | 저장할 수 없는 값이 있음 |

#### API-49 참여자 제안 삭제

```http
DELETE /api/meetings/{shareToken}/suggestions/{id}
```

자연어 조건에서 나온 목적, 제외 역 제안을 지운다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 방장 | 204 No Content | - | F1342 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `shareToken` | path | string | 필수 | 모임 참여 링크의 토큰 |
| `id` | path | long | 필수 | 제안 id |

**응답** 본문 없음

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 404 | `RESOURCE_NOT_FOUND` | 제안이 없음 |

#### API-50 직접 입력 목적 해석

```http
POST /api/prototype/purposes/interpret
```

직접 입력한 목적을 추천에 쓸 목적과 검색어로 바꾼다. 사전에서 먼저 찾고 없으면 LLM을 쓴다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 공개 | 200 OK | 시간당 60회 | F1310, F1341 |

**요청 본문**

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `text` | string | 필수 | 직접 입력한 목적 (1 ~ 40자) |
| `selected` | string | 선택 | 해석하지 못했을 때 쓸 목적 코드. [코드 값](#1-6-코드-값) |

```json
{
  "text": "보드게임 카페",
  "selected": "SOCIAL_GENERAL"
}
```

**응답**

```json
{
  "purpose": "CAFE_TALK",
  "purposeLabel": "카페, 대화",
  "themeCode": "activity",
  "themeLabel": "방탈출, 보드게임, 공방",
  "keyword": "보드게임",
  "source": "DICTIONARY",
  "storeBasis": false,
  "message": "방탈출, 보드게임, 공방 카페, 대화 기준으로 찾을게요."
}
```

| 필드 | 타입 | 설명 |
|---|---|---|
| `purpose` | string | 해석한 모임 목적 코드 |
| `purposeLabel` | string | 모임 목적 이름 |
| `themeCode` | string | 업종 테마 코드 |
| `themeLabel` | string | 업종 테마 이름 |
| `keyword` | string | 가게 검색어 |
| `source` | string | 해석 방법. [코드 값](#1-6-코드-값) |
| `storeBasis` | boolean | 테마 가게 수를 순위에 반영했는지 |
| `message` | string | 안내 문장 |

#### API-51 상권 소개글 조회

```http
GET /api/areas/{areaId}/story
```

상권 데이터로 만든 소개글과 태그를 조회한다. 소개할 상권 데이터가 없으면 본문 없이 204.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 공개 | 200 OK / 204 No Content | 시간당 120회 | F1343 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `areaId` | path | string | 필수 | 역 id (1 ~ 64자) |
| `purpose` | query | string | 선택 | 모임 목적 코드 (최대 40자) |

**응답**

```json
{
  "name": "강남역 일대",
  "story": "식당과 카페가 가까이 모여 있어 저녁 약속을 잡기 좋아요.",
  "tags": ["맛집", "카페"],
  "source": "LLM"
}
```

| 필드 | 타입 | 설명 |
|---|---|---|
| `name` | string | 상권 이름 |
| `story` | string | 소개글 |
| `tags` | string[] | 태그 |
| `source` | string | `LLM` AI가 작성, `RULE` 원문 사용 |

### 3-12. 빠른 추천

[API 목록으로](#2-api-목록)

#### API-52 역 목록

```http
GET /api/prototype/stations
```

출발역으로 고를 수 있는 수도권 역을 조회한다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 공개 | 200 OK | - | F1337 |

**응답**

```json
[
  {
    "id": "G0017",
    "name": "강남",
    "lines": ["2호선", "신분당선"],
    "lat": 37.4977,
    "lng": 127.0279
  }
]
```

| 필드 | 타입 | 설명 |
|---|---|---|
| `[].id` | string | 역 id |
| `[].name` | string | 역 이름 |
| `[].lines` | string[] | 노선 |
| `[].lat` | double | 위도 |
| `[].lng` | double | 경도 |

#### API-53 모임 목적 목록

```http
GET /api/prototype/purposes
```

고를 수 있는 모임 목적을 조회한다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 공개 | 200 OK | - | F1301, F1337 |

**응답**

```json
[
  {"code": "SOCIAL_GENERAL", "label": "친목"},
  {"code": "DINING_MEAL", "label": "식사"}
]
```

| 필드 | 타입 | 설명 |
|---|---|---|
| `[].code` | string | 목적 코드 |
| `[].label` | string | 목적 이름 |

#### API-54 빠른 추천 시작

```http
POST /api/prototype/recommendation-jobs
```

추천 작업을 만들고 바로 응답한다. 결과는 API-55로 조회한다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 공개 | 202 Accepted | 시간당 8회 | F1333, F1337 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `method` | query | string | 선택 | 추천 방식, 기본 `PURPOSE_FIT`. 다른 값: `MIDPOINT` |

**요청 본문**

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `subpurposeCode` | string | 필수 | 모임 목적 코드. [코드 값](#1-6-코드-값) |
| `participants` | object[] | 필수 | 참여자 2 ~ 8명 (최대 8개) |
| `participants[].nickname` | string | 필수 | 닉네임 (1 ~ 20자) |
| `participants[].origin` | object | 선택 | 출발지 좌표. API-59 결과를 쓴다 |
| `participants[].origin.lat` | double | 필수 | 위도 (33 ~ 39) |
| `participants[].origin.lng` | double | 필수 | 경도 (124 ~ 132) |
| `participants[].origin.label` | string | 선택 | 장소 이름 (최대 100자) |
| `participants[].originStationId` | string | 선택 | 출발역 id (최대 16자) |
| `participants[].maxTravelMinutes` | int | 선택 | 최대 이동 시간(분), 기본 45 (10 ~ 180) |
| `participants[].maxTransfers` | int | 선택 | 최대 환승 횟수. 없으면 제한 없음 (0 ~ 5) |
| `participants[].maxWalkingMinutes` | int | 선택 | 최대 도보 시간(분). 없으면 제한 없음 (0 ~ 60) |
| `participants[].preference` | string | 선택 | 교통수단 선호, 기본 `OPTIMAL`. [코드 값](#1-6-코드-값) |
| `customPurpose` | object | 선택 | 직접 입력한 목적. API-50 결과를 쓴다 |
| `customPurpose.themeCode` | string | 선택 | 업종 테마 코드 (최대 24자) |
| `customPurpose.keyword` | string | 선택 | 가게 검색어 (최대 20자) |
| `customPurpose.source` | string | 선택 | 해석 방법. [코드 값](#1-6-코드-값) |
| `excludeStationIds` | string[] | 선택 | 추천에서 뺄 역 id (최대 30개) |

```json
{
  "subpurposeCode": "DINING_MEAL",
  "participants": [
    {"nickname": "민지", "originStationId": "G0017", "maxTravelMinutes": 45},
    {"nickname": "준호", "originStationId": "G0019"}
  ]
}
```

**응답**

```json
{
  "jobId": "a1b2c3d4",
  "status": "RUNNING",
  "method": "PURPOSE_FIT",
  "progress": {"stage": "ROUTING", "routesDone": 3, "routesTotal": 16},
  "result": null,
  "error": null,
  "createdAt": "2026-12-21T09:30:00Z",
  "finishedAt": null
}
```

필드 설명: [JobView](#jobview)

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 400 | `INVALID_INPUT` | 출발지가 없거나 추천 범위 밖 |
| 429 | `QUOTA_EXCEEDED` | 오늘 쓸 수 있는 장소 검색 한도가 부족함 (경로 한도가 부족하면 버스와 지하철 노선으로 계산한 예상 시간으로 추천) |
| 503 | `SERVICE_UNAVAILABLE` | 대기 중인 추천이 많음 |

#### API-55 빠른 추천 조회

```http
GET /api/prototype/recommendation-jobs/{jobId}
```

진행 단계와 추천 결과를 조회한다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 공개 | 200 OK | - | F1333, F1337 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `jobId` | path | string | 필수 | 추천 작업 id |

**응답**

```json
{
  "jobId": "a1b2c3d4",
  "status": "DONE",
  "method": "PURPOSE_FIT",
  "progress": {"stage": "DONE", "routesDone": 16, "routesTotal": 16},
  "result": {
    "status": "DONE",
    "subpurposeCode": "DINING_MEAL",
    "recommendations": [
      {
        "candidateAreaId": "G0017",
        "displayName": "강남",
        "rank": 1,
        "travel": {
          "maxMinutes": 32,
          "spreadMinutes": 8,
          "allWithinLimits": true,
          "estimated": false
        },
        "purposeFit": {"level": "GOOD", "headline": "식사 모임에 잘 맞아요"},
        "participants": [
          {
            "nickname": "민지",
            "durationMinutes": 32,
            "transferCount": 1,
            "limitMinutes": 45,
            "withinLimit": true
          }
        ]
      }
    ],
    "nearbyRecommendations": [],
    "warnings": []
  },
  "error": null,
  "createdAt": "2026-12-21T09:30:00Z",
  "finishedAt": "2026-12-21T09:30:12Z",
  "stale": false
}
```

필드 설명: [JobView](#jobview)

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 404 | `RESOURCE_NOT_FOUND` | 추천 작업이 없음 |

#### API-56 추천 (동기)

```http
POST /api/prototype/recommendations
```

결과가 나올 때까지 기다린다. 시험과 평가에 쓴다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 공개 | 200 OK | 시간당 8회 | F1337 |

**요청 본문**

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `subpurposeCode` | string | 필수 | 모임 목적 코드. [코드 값](#1-6-코드-값) |
| `participants` | object[] | 필수 | 참여자 2 ~ 8명 (최대 8개) |
| `participants[].nickname` | string | 필수 | 닉네임 (1 ~ 20자) |
| `participants[].origin` | object | 선택 | 출발지 좌표. API-59 결과를 쓴다 |
| `participants[].origin.lat` | double | 필수 | 위도 (33 ~ 39) |
| `participants[].origin.lng` | double | 필수 | 경도 (124 ~ 132) |
| `participants[].origin.label` | string | 선택 | 장소 이름 (최대 100자) |
| `participants[].originStationId` | string | 선택 | 출발역 id (최대 16자) |
| `participants[].maxTravelMinutes` | int | 선택 | 최대 이동 시간(분), 기본 45 (10 ~ 180) |
| `participants[].maxTransfers` | int | 선택 | 최대 환승 횟수. 없으면 제한 없음 (0 ~ 5) |
| `participants[].maxWalkingMinutes` | int | 선택 | 최대 도보 시간(분). 없으면 제한 없음 (0 ~ 60) |
| `participants[].preference` | string | 선택 | 교통수단 선호, 기본 `OPTIMAL`. [코드 값](#1-6-코드-값) |
| `customPurpose` | object | 선택 | 직접 입력한 목적. API-50 결과를 쓴다 |
| `customPurpose.themeCode` | string | 선택 | 업종 테마 코드 (최대 24자) |
| `customPurpose.keyword` | string | 선택 | 가게 검색어 (최대 20자) |
| `customPurpose.source` | string | 선택 | 해석 방법. [코드 값](#1-6-코드-값) |
| `excludeStationIds` | string[] | 선택 | 추천에서 뺄 역 id (최대 30개) |

```json
{
  "subpurposeCode": "DINING_MEAL",
  "participants": [
    {"nickname": "민지", "originStationId": "G0017", "maxTravelMinutes": 45},
    {"nickname": "준호", "originStationId": "G0019"}
  ]
}
```

**응답**

```json
{
  "status": "DONE",
  "subpurposeCode": "DINING_MEAL",
  "recommendations": [
    {
      "candidateAreaId": "G0017",
      "displayName": "강남",
      "rank": 1,
      "travel": {
        "maxMinutes": 32,
        "spreadMinutes": 8,
        "allWithinLimits": true,
        "estimated": false
      },
      "purposeFit": {"level": "GOOD", "headline": "식사 모임에 잘 맞아요"},
      "participants": [
        {
          "nickname": "민지",
          "durationMinutes": 32,
          "transferCount": 1,
          "limitMinutes": 45,
          "withinLimit": true
        }
      ]
    }
  ],
  "nearbyRecommendations": [],
  "warnings": []
}
```

필드 설명: [RecommendationResult](#recommendationresult)

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 400 | `INVALID_INPUT` | 출발지가 없거나 추천 범위 밖 |
| 429 | `QUOTA_EXCEEDED` | 오늘 쓸 수 있는 장소 검색 한도가 부족함 (경로 한도가 부족하면 버스와 지하철 노선으로 계산한 예상 시간으로 추천) |

#### API-57 중간 지점 추천 (동기)

```http
POST /api/prototype/recommendations/midpoint
```

목적을 빼고 지도상 중간 역을 고른다. 추천 결과 비교에 쓴다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 공개 | 200 OK | 시간당 8회 | F1337 |

**요청 본문**

| 필드 | 타입 | 필수 | 설명 |
|---|---|---|---|
| `subpurposeCode` | string | 필수 | 모임 목적 코드. [코드 값](#1-6-코드-값) |
| `participants` | object[] | 필수 | 참여자 2 ~ 8명 (최대 8개) |
| `participants[].nickname` | string | 필수 | 닉네임 (1 ~ 20자) |
| `participants[].origin` | object | 선택 | 출발지 좌표. API-59 결과를 쓴다 |
| `participants[].origin.lat` | double | 필수 | 위도 (33 ~ 39) |
| `participants[].origin.lng` | double | 필수 | 경도 (124 ~ 132) |
| `participants[].origin.label` | string | 선택 | 장소 이름 (최대 100자) |
| `participants[].originStationId` | string | 선택 | 출발역 id (최대 16자) |
| `participants[].maxTravelMinutes` | int | 선택 | 최대 이동 시간(분), 기본 45 (10 ~ 180) |
| `participants[].maxTransfers` | int | 선택 | 최대 환승 횟수. 없으면 제한 없음 (0 ~ 5) |
| `participants[].maxWalkingMinutes` | int | 선택 | 최대 도보 시간(분). 없으면 제한 없음 (0 ~ 60) |
| `participants[].preference` | string | 선택 | 교통수단 선호, 기본 `OPTIMAL`. [코드 값](#1-6-코드-값) |
| `customPurpose` | object | 선택 | 직접 입력한 목적. API-50 결과를 쓴다 |
| `customPurpose.themeCode` | string | 선택 | 업종 테마 코드 (최대 24자) |
| `customPurpose.keyword` | string | 선택 | 가게 검색어 (최대 20자) |
| `customPurpose.source` | string | 선택 | 해석 방법. [코드 값](#1-6-코드-값) |
| `excludeStationIds` | string[] | 선택 | 추천에서 뺄 역 id (최대 30개) |

```json
{
  "subpurposeCode": "DINING_MEAL",
  "participants": [
    {"nickname": "민지", "originStationId": "G0017", "maxTravelMinutes": 45},
    {"nickname": "준호", "originStationId": "G0019"}
  ]
}
```

**응답**

```json
{
  "status": "DONE",
  "subpurposeCode": "DINING_MEAL",
  "recommendations": [
    {
      "candidateAreaId": "G0017",
      "displayName": "강남",
      "rank": 1,
      "travel": {
        "maxMinutes": 32,
        "spreadMinutes": 8,
        "allWithinLimits": true,
        "estimated": false
      },
      "purposeFit": {"level": "GOOD", "headline": "식사 모임에 잘 맞아요"},
      "participants": [
        {
          "nickname": "민지",
          "durationMinutes": 32,
          "transferCount": 1,
          "limitMinutes": 45,
          "withinLimit": true
        }
      ]
    }
  ],
  "nearbyRecommendations": [],
  "warnings": []
}
```

필드 설명: [RecommendationResult](#recommendationresult)

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 400 | `INVALID_INPUT` | 출발지가 없거나 추천 범위 밖 |
| 429 | `QUOTA_EXCEEDED` | 오늘 쓸 수 있는 장소 검색 한도가 부족함 (경로 한도가 부족하면 버스와 지하철 노선으로 계산한 예상 시간으로 추천) |

#### API-58 외부 API 사용량 조회

```http
GET /api/prototype/quota
```

오늘 카카오 API를 호출한 수와 한도를 조회한다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 공개 | 200 OK | - | F1337 |

**응답**

```json
[
  {"api": "ROUTE", "date": "2026-12-22", "calls": 120, "limit": 1000, "quotaHit": false}
]
```

| 필드 | 타입 | 설명 |
|---|---|---|
| `[].api` | string | `ROUTE` 경로, `LOCAL` 장소 |
| `[].date` | string | 기준 날짜 |
| `[].calls` | int | 오늘 호출한 수 |
| `[].limit` | int | 하루 한도 |
| `[].quotaHit` | boolean | 카카오에서 한도 초과 응답을 받았는지 |

### 3-13. 장소

[API 목록으로](#2-api-목록)

#### API-59 출발지 검색

```http
GET /api/locations/search
```

역, 장소, 주소를 검색한다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 공개 | 200 OK | 시간당 300회 | F1334 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `query` | query | string | 필수 | 검색어 (1 ~ 60자) |

**응답**

```json
[
  {
    "kind": "STATION",
    "label": "강남",
    "detail": "2호선, 신분당선",
    "lat": 37.4977,
    "lng": 127.0279,
    "stationId": "G0017",
    "nearStation": "강남"
  }
]
```

| 필드 | 타입 | 설명 |
|---|---|---|
| `[].kind` | string | `STATION` 역, `PLACE` 장소, `ADDRESS` 주소 |
| `[].label` | string | 장소 이름 |
| `[].detail` | string | 노선 또는 주소 |
| `[].lat` | double | 위도 |
| `[].lng` | double | 경도 |
| `[].stationId` | string | 역 id. 역이 아니면 `null` |
| `[].nearStation` | string | 가장 가까운 역 |

#### API-60 주변 가게 검색

```http
GET /api/locations/nearby
```

추천된 역에서 500m 안의 가게를 검색한다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 공개 | 200 OK | 시간당 120회 | F1335 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `areaId` | query | string | 필수 | 역 id (1 ~ 64자) |
| `query` | query | string | 필수 | 검색어 (1 ~ 30자) |
| `page` | query | int | 선택 | 페이지 번호, 기본 1 (1 ~ 3) |

**응답**

```json
{
  "areaId": "G0017",
  "areaName": "강남",
  "status": "OK",
  "radiusMeters": 500,
  "places": [
    {
      "placeId": "12345678",
      "name": "예시 식당",
      "category": "한식",
      "address": "서울 강남구 ...",
      "walkMinutes": 4,
      "placeUrl": "https://place.map.kakao.com/12345678",
      "phone": "02-000-0000",
      "lat": 37.498,
      "lng": 127.028
    }
  ],
  "page": 1,
  "hasMore": true
}
```

| 필드 | 타입 | 설명 |
|---|---|---|
| `areaId` | string | 역 id |
| `areaName` | string | 역 이름 |
| `status` | string | `OK` 찾음, `NONE` 없음, `UNAVAILABLE` 검색 불가 |
| `radiusMeters` | int | 검색 반경(m) |
| `places` | object[] | 가게 목록 |
| `places[].placeId` | string | 카카오 장소 id |
| `places[].name` | string | 가게 이름 |
| `places[].category` | string | 업종 |
| `places[].address` | string | 주소 |
| `places[].walkMinutes` | int | 역에서 도보 시간(분) |
| `places[].placeUrl` | string | 카카오맵 주소 |
| `places[].phone` | string | 전화번호 |
| `places[].lat` | double | 위도 |
| `places[].lng` | double | 경도 |
| `page` | int | 현재 페이지 |
| `hasMore` | boolean | 다음 페이지가 있는지 |

**오류**

| HTTP | 코드 | 상황 |
|---|---|---|
| 404 | `RESOURCE_NOT_FOUND` | 역이 없음 |

#### API-61 가게 사진 조회

```http
GET /api/locations/place-photo
```

카카오 이미지 검색으로 사진 한 장을 찾는다. 없으면 `url`이 `null`.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 공개 | 200 OK | 시간당 600회 | F1335 |

**파라미터**

| 이름 | 위치 | 타입 | 필수 | 설명 |
|---|---|---|---|---|
| `name` | query | string | 필수 | 가게 이름 (1 ~ 60자) |
| `address` | query | string | 선택 | 가게 주소 (최대 120자) |

**응답**

```json
{
  "url": "https://.../thumb.jpg",
  "source": "https://..."
}
```

| 필드 | 타입 | 설명 |
|---|---|---|
| `url` | string | 이미지 주소. 없으면 `null` |
| `source` | string | 이미지가 실린 글 주소 |

### 3-14. 운영

[API 목록으로](#2-api-목록)

#### API-62 서버 상태 확인

```http
GET /api/health
```

서버와 DB 연결 상태를 조회한다. DB 연결에 실패하면 같은 형식으로 503을 돌려준다.

| 권한 | 성공 | 요청 제한 | 요구사항 |
|---|---|---|---|
| 공개 | 200 OK / 503 Service Unavailable | - | - |

**응답**

```json
{
  "status": "UP",
  "service": "meetpoint",
  "version": "0.0.1-SNAPSHOT",
  "activeProfiles": ["local"],
  "components": {"database": {"status": "UP", "detail": "PostGIS 3.4.3"}},
  "timestamp": "2026-12-22T17:19:50+09:00"
}
```

| 필드 | 타입 | 설명 |
|---|---|---|
| `status` | string | `UP` 정상, `DEGRADED` 일부 미연결, `DOWN` 연결 실패 |
| `service` | string | 서비스 이름 |
| `version` | string | 서비스 버전 |
| `activeProfiles` | string[] | 실행 프로필 |
| `components` | object | 구성 요소별 상태. 키는 이름 |
| `components.{key}.status` | string | `UP`, `DOWN`, `NOT_CONFIGURED` |
| `components.{key}.detail` | string | 설명 |
| `timestamp` | string | 응답 시각 |

## 4. 공통 객체

여러 API가 함께 쓰는 응답 객체다. 추천 관련 객체에서 값이 없는 필드는 응답에서 빠질 수 있다. 3절의 응답 예시는 일부 필드를 생략했다.

| 객체 | 내용 |
|---|---|
| [MeetingView](#meetingview) | 모임 |
| [ParticipantView](#participantview) | 참여자 |
| [ArrivalPoint](#arrivalpoint) | 만날 위치 |
| [ScheduleView](#scheduleview) | 일정 |
| [ApplyResult](#applyresult) | 일정 저장 결과 |
| [JobView](#jobview) | 추천 작업 |
| [RecommendationResult](#recommendationresult) | 추천 결과 |
| [Card](#card) | 추천 결과 카드 |
| [ParticipantTravel](#participanttravel) | 참여자별 이동 |
| [StoredRecommendation](#storedrecommendation) | 저장된 추천 요약 |

### MeetingView

모임

| 필드 | 타입 | 설명 |
|---|---|---|
| `title` | string | 모임 이름 |
| `subpurposeCode` | string | 모임 목적 코드 |
| `purposeLabel` | string | 모임 목적 이름 |
| `createdAt` | string | 생성 시각 |
| `locationsDeleteAt` | string | 출발지 좌표를 자동 삭제하는 시각 |
| `participants` | object[] | 참여자 목록. [ParticipantView](#participantview) |
| `latestRecommendationId` | string | 가장 최근 추천 id. 없으면 `null` |
| `host` | boolean | 내가 방장인지 |
| `myParticipantId` | long | 내 참여자 id. 참여 전에는 `null` |
| `customPurpose` | object | 직접 입력한 목적. 없으면 `null` |
| `customPurpose.themeCode` | string | 업종 테마 코드 |
| `customPurpose.themeLabel` | string | 업종 테마 이름 |
| `customPurpose.keyword` | string | 가게 검색어 |
| `customPurpose.source` | string | 해석 방법. [코드 값](#1-6-코드-값) |
| `customPurpose.message` | string | 안내 문장 |
| `decision` | object | 투표와 장소 확정 |
| `decision.recommendationId` | string | 투표 대상인 추천 id |
| `decision.tallies` | object[] | 장소별 득표 |
| `decision.tallies[].stationGroupId` | string | 역 id |
| `decision.tallies[].count` | int | 득표 수 |
| `decision.tallies[].voters` | string[] | 투표한 참여자 닉네임 |
| `decision.myVote` | string | 내가 투표한 역 id |
| `decision.confirmed` | object | 확정한 장소. 없으면 `null` |
| `decision.confirmed.stationGroupId` | string | 역 id |
| `decision.confirmed.stationName` | string | 역 이름 |
| `decision.confirmed.confirmedAt` | string | 확정 시각 |
| `decision.confirmed.fromLatestRecommendation` | boolean | 가장 최근 추천에서 고른 곳인지 |
| `decision.confirmed.arrivalPoint` | object | 만날 위치. [ArrivalPoint](#arrivalpoint) |
| `decision.confirmed.changedSince` | object | 확정 이후 바뀐 참여자. 없으면 `null` |
| `decision.confirmed.changedSince.joined` | string[] | 새로 참여한 사람 |
| `decision.confirmed.changedSince.changed` | string[] | 조건을 바꾼 사람 |
| `decision.confirmed.changedSince.left` | int | 나간 사람 수 |
| `hostIsMember` | boolean | 방장이 회원인 모임인지 |
| `memberParticipant` | boolean | 내 참여가 회원 계정에 연결됐는지 |
| `suggestions` | object[] | 참여자 제안. 방장에게만 표시 |
| `suggestions[].id` | long | 제안 id |
| `suggestions[].nickname` | string | 제안한 참여자 |
| `suggestions[].kind` | string | `EXCLUDE_STATION` 역 제외, `PURPOSE` 목적 |
| `suggestions[].value` | string | 제안 값 |
| `suggestions[].label` | string | 화면에 표시할 문장 |
| `schedule` | object | 일정 요약 |
| `schedule.mode` | string | 일정 방식. 정하지 않았으면 `null` |
| `schedule.confirmedTime` | object | 확정한 시간. 없으면 `null` |
| `schedule.confirmedTime.date` | string | 날짜 |
| `schedule.confirmedTime.start` | string | 시작 시각 |
| `schedule.confirmedTime.end` | string | 종료 시각 |
| `schedule.confirmedTime.confirmedAt` | string | 확정 시각 |

### ParticipantView

참여자

| 필드 | 타입 | 설명 |
|---|---|---|
| `id` | long | 참여자 id |
| `nickname` | string | 닉네임 |
| `displayLocation` | string | 공유용 출발지. 예: 강남역 근처 |
| `hasLocation` | boolean | 출발지가 남아 있는지 |
| `preference` | string | 교통수단 선호 |
| `maxTravelMinutes` | int | 최대 이동 시간(분) |
| `maxTransfers` | int | 최대 환승 횟수. 제한이 없으면 `null` |
| `maxWalkingMinutes` | int | 최대 도보 시간(분). 제한이 없으면 `null` |
| `me` | boolean | 나인지 |
| `shareRoute` | boolean | 상세 경로를 공개했는지 |
| `addedByHost` | boolean | 방장이 추가했는지 |

### ArrivalPoint

만날 위치

| 필드 | 타입 | 설명 |
|---|---|---|
| `lat` | double | 위도 |
| `lng` | double | 경도 |
| `kind` | string | `STATION` 역, `AREA` 상권 중심 |
| `estimated` | boolean | 추정한 위치인지 |
| `walkFromStationMinutes` | double | 역에서 도보 시간(분) |
| `walkCourse` | object | 산책 코스. 해당하는 장소만 |
| `walkCourse.name` | string | 코스 이름 |
| `walkCourse.meetingPoint` | string | 만나는 곳 |
| `walkCourse.distanceMeters` | int | 코스 길이(m) |
| `walkCourse.minutes` | int | 걷는 시간(분) |
| `walkCourse.shape` | string | 코스 형태. 예: `LOOP` 순환 |
| `walkCourse.connectedPath` | boolean | 이어진 길인지 |
| `walkCourse.guideUrl` | string | 안내 페이지 주소 |

### ScheduleView

일정

| 필드 | 타입 | 설명 |
|---|---|---|
| `mode` | string | 일정 방식. 정하지 않았으면 `null` |
| `candidateDates` | string[] | 후보 날짜 |
| `confirmedTime` | object | 확정한 시간. 없으면 `null` |
| `confirmedTime.date` | string | 날짜 |
| `confirmedTime.start` | string | 시작 시각 |
| `confirmedTime.end` | string | 종료 시각 |
| `confirmedTime.confirmedAt` | string | 확정 시각 |
| `editable` | boolean | 지금 가능 시간을 바꿀 수 있는지 |
| `participants` | object[] | 참여자별 응답 여부 |
| `participants[].id` | long | 참여자 id |
| `participants[].nickname` | string | 닉네임 |
| `participants[].responded` | boolean | 응답했는지 |
| `myParticipantId` | long | 내 참여자 id |
| `myAvailability` | object | 내가 입력한 가능 시간. 키는 날짜 |
| `myAvailability.{key}.type` | string | `RANGES`, `ALL_DAY`, `NONE` |
| `myAvailability.{key}.ranges` | object[] | 가능한 시간 |
| `myAvailability.{key}.ranges[].start` | string | 시작 시각 |
| `myAvailability.{key}.ranges[].end` | string | 종료 시각 |
| `grid` | object | 시간표 |
| `grid.start` | string | 표의 시작 시각 |
| `grid.end` | string | 표의 종료 시각 |
| `grid.slotMinutes` | int | 칸 간격(분) |
| `grid.days` | object[] | 날짜별 칸 |
| `grid.days[].date` | string | 날짜 |
| `grid.days[].slots` | object[] | 시간 칸 |
| `grid.days[].slots[].start` | string | 시작 시각 |
| `grid.days[].slots[].available` | long[] | 가능한 참여자 id |
| `grid.days[].slots[].unavailable` | long[] | 불가능한 참여자 id |
| `grid.days[].slots[].noResponse` | long[] | 응답하지 않은 참여자 id |
| `allAvailable` | object[] | 모두 가능한 시간 |
| `allAvailable[].date` | string | 날짜 |
| `allAvailable[].start` | string | 시작 시각 |
| `allAvailable[].end` | string | 종료 시각 |
| `allAvailable[].availableCount` | int | 가능한 사람 수 |
| `allAvailable[].available` | long[] | 가능한 참여자 id |
| `best` | object[] | 가장 많이 가능한 시간. 최대 3개 |
| `best[].date` | string | 날짜 |
| `best[].start` | string | 시작 시각 |
| `best[].end` | string | 종료 시각 |
| `best[].availableCount` | int | 가능한 사람 수 |
| `best[].available` | long[] | 가능한 참여자 id |
| `attendance` | object | 참석 여부 |
| `attendance.yes` | object[] | 참석 |
| `attendance.yes[].id` | long | 참여자 id |
| `attendance.yes[].nickname` | string | 닉네임 |
| `attendance.no` | object[] | 불참 |
| `attendance.no[].id` | long | 참여자 id |
| `attendance.no[].nickname` | string | 닉네임 |
| `attendance.noResponse` | object[] | 미응답 |
| `attendance.noResponse[].id` | long | 참여자 id |
| `attendance.noResponse[].nickname` | string | 닉네임 |
| `attendance.mine` | string | 내 응답. `YES`, `NO`, `null` |

### ApplyResult

일정 저장 결과

| 필드 | 타입 | 설명 |
|---|---|---|
| `applied` | boolean | 저장했는지 |
| `schedule` | object | 저장한 일정. `applied`가 `false`면 `null`. [ScheduleView](#scheduleview) |
| `confirmation` | object | 확인이 필요한 내용. 저장했으면 `null` |
| `confirmation.kind` | string | `DROP_RESPONSES` 응답이 지워짐, `UNAVAILABLE` 안 되는 사람이 있음 |
| `confirmation.droppedResponses` | int | 지워지는 응답 수 |
| `confirmation.unavailableNicknames` | string[] | 안 되는 참여자 |

### JobView

추천 작업

| 필드 | 타입 | 설명 |
|---|---|---|
| `jobId` | string | 추천 id |
| `status` | string | 작업 상태. [코드 값](#1-6-코드-값) |
| `method` | string | `PURPOSE_FIT` 목적 맞춤, `MIDPOINT` 중간 지점 |
| `progress` | object | 진행 단계 |
| `progress.stage` | string | 현재 단계. [코드 값](#1-6-코드-값) |
| `progress.routesDone` | int | 조회한 경로 수 |
| `progress.routesTotal` | int | 조회할 경로 수 |
| `result` | object | 추천 결과. 끝나기 전에는 `null`. [RecommendationResult](#recommendationresult) |
| `error` | object | 실패 정보. 실패가 아니면 `null` |
| `error.code` | string | 오류 코드 |
| `error.message` | string | 오류 안내 |
| `createdAt` | string | 생성 시각 |
| `finishedAt` | string | 끝난 시각 |
| `history` | object | DB에 저장된 요약. 전체 결과가 메모리에서 지워졌을 때만 표시. [StoredRecommendation](#storedrecommendation) |
| `notice` | string | 요약만 표시하는 이유 |
| `stale` | boolean | 추천 이후 참여자 조건이 바뀌었는지 |

### RecommendationResult

추천 결과

| 필드 | 타입 | 설명 |
|---|---|---|
| `status` | string | `DONE`, `PARTIAL`, `FAILED` |
| `subpurposeCode` | string | 모임 목적 코드 |
| `versions` | object | 계산 기준 버전 |
| `versions.policyVersion` | string | 추천 정책 버전 |
| `versions.scoringVersion` | string | 점수 계산 버전 |
| `versions.graphVersion` | string | 노선 데이터 버전 |
| `versions.analysisVersion` | string | 상권 분석 버전 |
| `versions.dataAsOf` | string | 데이터 기준일 |
| `recommendations` | object[] | 목적에 잘 맞는 곳. 최대 3개. [Card](#card) |
| `commonSummary` | string | 전체 요약 문장 |
| `noCandidateWithinLimits` | object | 조건에 맞는 곳이 없을 때 안내 |
| `noCandidateWithinLimits.blockingParticipants` | string[] | 조건을 넘는 참여자 |
| `noCandidateWithinLimits.nearestMaxMinutes` | int | 가장 가까운 곳의 최대 이동 시간(분) |
| `noCandidateWithinLimits.message` | string | 안내 문장 |
| `warnings` | object[] | 주의 사항 |
| `warnings[].code` | string | 주의 코드 |
| `warnings[].message` | string | 안내 문장 |
| `warnings[].candidateAreaId` | string | 관련된 역 id |
| `usage` | object | 외부 API 호출 수 |
| `usage.transitProvider` | string | 경로 제공자 |
| `usage.routeCalls` | int | 경로 조회 수 |
| `usage.routeBudget` | int | 경로 조회 한도 |
| `usage.placeSearchCalls` | int | 장소 검색 수 |
| `midpoint` | object | 중간 역. `MIDPOINT` 방식일 때 |
| `midpoint.stationId` | string | 역 id |
| `midpoint.stationName` | string | 역 이름 |
| `midpoint.distanceMeters` | int | 출발지들의 중심에서 역까지 거리(m) |
| `nearbyRecommendations` | object[] | 가까운 곳. 최대 3개. [Card](#card) |
| `customPurpose` | object | 직접 입력한 목적. API-50 결과를 쓴다 |
| `customPurpose.themeCode` | string | 업종 테마 코드 |
| `customPurpose.themeLabel` | string | 업종 테마 이름 |
| `customPurpose.keyword` | string | 가게 검색어 |
| `customPurpose.source` | string | 해석 방법. [코드 값](#1-6-코드-값) |
| `customPurpose.storeBasis` | boolean | 테마 가게 수를 순위에 반영했는지 |
| `customPurpose.message` | string | 안내 문장 |
| `balancedRecommendations` | object[] | 이동 시간이 고른 곳. [Card](#card) |

### Card

추천 결과 카드

| 필드 | 타입 | 설명 |
|---|---|---|
| `candidateAreaId` | string | 역 id. 투표와 확정에 쓴다 |
| `displayName` | string | 장소 이름 |
| `lines` | string[] | 노선 |
| `arrivalPoint` | object | 만날 위치. [ArrivalPoint](#arrivalpoint) |
| `rank` | int | 순위 |
| `selectionBenefits` | object[] | 추천 이유 |
| `selectionBenefits[].code` | string | 이유 코드 |
| `selectionBenefits[].text` | string | 추천 이유 |
| `selectionBenefits[].detail` | string | 근거 문장 |
| `selectionBenefits[].basis` | object | 근거 수치 |
| `selectionBenefits[].basis.metric` | string | 지표 |
| `selectionBenefits[].basis.value` | double | 값 |
| `selectionBenefits[].basis.unit` | string | 단위 |
| `selectionBenefits[].basis.comparedTo` | double | 비교한 다른 후보의 값 |
| `selectionBenefits[].basis.quality` | string | `VERIFIED` 확인, `ESTIMATED` 추정 |
| `selectionBenefits[].evidencePlaceIds` | string[] | 근거가 된 장소 id |
| `travel` | object | 이동 요약 |
| `travel.maxMinutes` | int | 가장 오래 걸리는 사람의 시간(분) |
| `travel.spreadMinutes` | int | 가장 긴 시간과 짧은 시간의 차이(분) |
| `travel.spreadNote` | string | 시간 차이 안내 |
| `travel.allWithinLimits` | boolean | 모두 조건 안에 드는지 |
| `travel.blockedBy` | string[] | 조건을 넘는 참여자 |
| `travel.estimated` | boolean | 추정한 시간인지 |
| `visitCandidates` | object[] | 주변 가게 |
| `visitCandidates[].placeId` | string | 카카오 장소 id |
| `visitCandidates[].name` | string | 가게 이름 |
| `visitCandidates[].category` | string | 업종 |
| `visitCandidates[].address` | string | 주소 |
| `visitCandidates[].walkMinutes` | int | 역에서 도보 시간(분) |
| `visitCandidates[].walkEstimated` | boolean | 도보 시간이 추정인지 |
| `visitCandidates[].placeUrl` | string | 카카오맵 주소 |
| `visitCandidates[].unverified` | string[] | 확인하지 못한 항목 |
| `visitCandidates[].detailCategory` | string | 세부 업종 |
| `visitCandidates[].phone` | string | 전화번호 |
| `finalScore` | double | 최종 점수 |
| `scores` | object | 세부 점수 |
| `scores.activity` | double | 목적 점수 |
| `metrics` | object[] | 점수에 쓴 지표 |
| `metrics[].code` | string | 지표 코드 |
| `metrics[].label` | string | 지표 이름 |
| `metrics[].group` | string | 지표 묶음 |
| `metrics[].rawValue` | double | 원래 값 |
| `metrics[].unit` | string | 단위 |
| `metrics[].score` | double | 점수 |
| `metrics[].status` | string | 값 상태 |
| `metrics[].quality` | string | 값의 신뢰 구분 |
| `participants` | object[] | 참여자별 이동. [ParticipantTravel](#participanttravel) |
| `district` | object | 상권 특징 |
| `district.name` | string | 상권 이름 |
| `district.description` | string | 상권 설명 |
| `district.purposes` | string[] | 잘 맞는 목적. 최대 2개 |
| `purposeFit` | object | 목적 적합도 |
| `purposeFit.level` | string | `GOOD` 잘 맞음, `OK` 보통, `WEAK` 약함 |
| `purposeFit.headline` | string | 한 줄 평가 |
| `purposeFit.reasons` | string[] | 근거. 최대 3개 |
| `purposeFit.topPercent` | int | 추천 범위 역 중 상위 몇 %인지 |
| `purposeFit.activityTopPercent` | int | 상권 활성도가 수도권 역 중 상위 몇 %인지. 모르면 생략 |
| `homeLateCount` | int | 귀가 마감을 못 지키는 사람 수 |

### ParticipantTravel

참여자별 이동

| 필드 | 타입 | 설명 |
|---|---|---|
| `nickname` | string | 닉네임 |
| `durationMinutes` | int | 이동 시간(분) |
| `transferCount` | int | 환승 횟수 |
| `walkingMinutes` | int | 도보 시간(분). 모르면 `null` |
| `limitMinutes` | int | 최대 이동 시간(분) |
| `withinLimit` | boolean | 조건 안에 드는지 |
| `legs` | object[] | 구간별 경로 |
| `legs[].mode` | string | `SUBWAY`, `BUS`, `WALKING`, `BUS_AND_SUBWAY`, `UNKNOWN` |
| `legs[].durationSeconds` | int | 구간 시간(초) |
| `legs[].points` | object[] | 지도에 그릴 좌표 |
| `legs[].points[].lat` | double | 위도 |
| `legs[].points[].lng` | double | 경도 |
| `legs[].lineNames` | string[] | 노선 이름 |
| `legs[].boardingStop` | string | 타는 곳 |
| `legs[].alightingStop` | string | 내리는 곳 |
| `walkingEstimated` | boolean | 도보 시간에 추정이 들어갔는지 |
| `walkNote` | string | 도보 제한 안내 |
| `originNear` | string | 공유용 출발지. 예: 강남역 근처 |
| `preference` | string | 교통수단 선호 |
| `preferenceScore` | double | 선호 충족도 0 ~ 100 |
| `nearPoint` | object | 지도에 표시할 출발지 근처 역 좌표 |
| `nearPoint.lat` | double | 위도 |
| `nearPoint.lng` | double | 경도 |
| `routeScope` | string | `FULL` 전체 경로, `TRANSIT_ONLY` 처음과 마지막 도보 제외 |
| `timing` | object | 출발, 귀가 시각. 약속 시간을 확정했을 때 |
| `timing.leaveBy` | object | 늦어도 출발할 시각 |
| `timing.leaveBy.time` | string | 시각 |
| `timing.leaveBy.dayOffset` | int | 약속 날짜 기준. -1 전날, 0 당일, 1 다음 날 |
| `timing.homeArrival` | object | 귀가 예상 시각 |
| `timing.homeArrival.time` | string | 시각 |
| `timing.homeArrival.dayOffset` | int | 약속 날짜 기준. -1 전날, 0 당일, 1 다음 날 |
| `timing.homeBy` | string | 귀가 마감 시각 |
| `timing.homeStatus` | string | `NONE` 마감 없음, `OK` 지킬 수 있음, `LATE` 늦음 |
| `timing.lateMinutes` | int | 늦는 시간(분) |
| `timing.leaveVenueBy` | object | 마감을 지키려면 모임에서 나설 시각 |
| `timing.leaveVenueBy.time` | string | 시각 |
| `timing.leaveVenueBy.dayOffset` | int | 약속 날짜 기준. -1 전날, 0 당일, 1 다음 날 |

### StoredRecommendation

저장된 추천 요약

| 필드 | 타입 | 설명 |
|---|---|---|
| `id` | string | 추천 id |
| `method` | string | 추천 방식 |
| `status` | string | 작업 상태 |
| `stage` | string | 마지막 단계 |
| `errorCode` | string | 오류 코드 |
| `errorMessage` | string | 오류 안내 |
| `subpurposeCode` | string | 모임 목적 코드 |
| `inputSnapshot` | object | 추천할 때의 조건 |
| `policyVersion` | string | 추천 정책 버전 |
| `scoringVersion` | string | 점수 계산 버전 |
| `graphVersion` | string | 노선 데이터 버전 |
| `routeCalls` | int | 경로 조회 수 |
| `placeCalls` | int | 장소 검색 수 |
| `createdAt` | string | 생성 시각 |
| `finishedAt` | string | 끝난 시각 |
| `candidates` | object[] | 저장된 후보 |
| `candidates[].stationGroupId` | string | 역 id |
| `candidates[].name` | string | 역 이름 |
| `candidates[].rank` | int | 목적 맞춤 순위 |
| `candidates[].scoreA` | double | 목적 점수 |
| `candidates[].benefitCodes` | string[] | 추천 이유 코드 |
| `candidates[].excludedReason` | string | 제외한 이유 |
| `candidates[].balancedRank` | int | 고른 이동 순위 |
| `candidates[].nearbyRank` | int | 가까운 순위 |
