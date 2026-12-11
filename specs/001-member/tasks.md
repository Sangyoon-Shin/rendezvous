---

description: "Task list for 001-member (카카오 로그인 · 내 장소 · 내 모임)"
---

# Tasks: 카카오 로그인 · 내 장소 · 내 모임

**Input**: Design documents from `/specs/001-member/`

**Prerequisites**: [plan.md](plan.md), [spec.md](spec.md), [research.md](research.md), [data-model.md](data-model.md), [contracts/api.md](contracts/api.md), [quickstart.md](quickstart.md)

**Tests**: 포함한다. 헌법 개발 규칙 "인수 조건마다 테스트"와 spec "보안 설계 기록"의 검증 칸을 채우기 위해서다. 각 스토리에서 테스트를 먼저 쓰고 실패를 확인한 뒤 구현한다.

**Organization**: 사용자 스토리별로 묶어 각각 따로 구현 · 확인할 수 있게 한다.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: 병렬 가능 (다른 파일, 먼저 끝나야 할 작업 없음)
- **[Story]**: 해당 사용자 스토리 (US1~US6)

## Path Conventions

경로가 길어서 아래 약어를 쓴다.

- `BE/` = `backend/src/main/java/com/example/meetpoint/`
- `BR/` = `backend/src/main/resources/`
- `BT/` = `backend/src/test/java/com/example/meetpoint/`
- `FE/` = `frontend/src/`

---

## Phase 1: Setup (공통 준비)

**Purpose**: 의존성 · 설정 · 개발 환경

- [x] T001 `backend/build.gradle`에 `spring-boot-starter-security`, `spring-boot-starter-oauth2-client`, 테스트용 `spring-security-test` 추가 (plan Technical Context)
- [x] T002 `BR/application.yml`에 카카오 OAuth2 client · provider 등록(research R1: scope `profile_nickname`, `client_secret_post`, user-name-attribute `id`), 세션 쿠키(`HttpOnly`, `SameSite=Lax`, 미사용 12h, 쿠키 수명 7d — R2), `app.auth.dev-login-enabled: false`, `app.member.saved-place-limit: 10` 추가
- [x] T003 [P] `backend/.env.example`에 `KAKAO_CLIENT_SECRET=`, `KAKAO_ADMIN_KEY=`, `DEV_LOGIN_ENABLED=` 빈 항목과 설명 추가 (값은 넣지 않음)
- [x] T004 [P] `frontend/vite.config.js`에 `/api`, `/oauth2`, `/login/oauth2` → `http://localhost:8080` 프록시 추가, `FE/config/env.js` 기본 API 주소를 같은 출처(빈 값)로, `frontend/.env.example` 안내 수정 (R3)

---

## Phase 2: Foundational (모든 스토리의 선행 작업)

**Purpose**: DB · 보안 뼈대 · 권한 규칙. 이게 끝나야 스토리 작업을 시작할 수 있다.

**⚠️ CRITICAL**: 여기까지 끝나기 전에는 스토리 작업을 시작하지 않는다.

- [x] T005 `BR/db/migration/V13__member_and_saved_place.sql` 작성: `member`(data-model.md `member.kakao_id` UNIQUE, `member.nickname` VARCHAR(20)), `saved_place`(data-model.md `saved_place.label` VARCHAR(20), `saved_place.display_name` VARCHAR(100), `saved_place.point` geometry(Point,4326), `saved_place.member_id` ON DELETE CASCADE), `meeting.owner_member_id`(data-model.md, ON DELETE SET NULL), `participant.member_id`(data-model.md, ON DELETE SET NULL) + 부분 유일 인덱스 `participant_member_once`
- [x] T006 [P] `BE/common/exception/ErrorCode.java`에 `LOGIN_REQUIRED`, `HOSTING_ACTIVE_MEETINGS`, `SAVED_PLACE_LIMIT`, `ALREADY_JOINED_AS_MEMBER` 추가 (contracts/api.md 6절)
- [x] T007 [P] `BE/common/security/Actor.java` 작성: `record Actor(String bearer, Long memberId)` + `isHost(meeting)`, `isSelf(participant)` 규칙 (data-model.md "권한 판단")
- [x] T008 [P] `BE/common/security/LoginRedirects.java` 작성: `/`로 시작하고 `//` · `\` · 스킴이 없는 내부 경로만 허용 (plan 보안 구현 "오픈 리다이렉트")
- [x] T009 [P] `BT/common/security/LoginRedirectsTest.java`: 내부 경로 허용, `https://evil.com` · `//evil.com` · `/\evil.com` 거부
- [x] T010 `BE/member/MemberRepository.java` (JdbcTemplate): `upsertByKakaoId`(data-model.md `member.kakao_id` ON CONFLICT), `findById`, `updateNickname`, `delete`
- [x] T011 `BE/common/security/SecurityConfig.java`: `oauth2Login`(로그인 시작 시 `redirect` 파라미터를 `LoginRedirects`로 검증해 세션 보관, 성공 → 그 경로 / 취소 · 실패 → `/?login=cancelled|failed`), 세션 고정 방지(`changeSessionId`), CSRF(`CookieCsrfTokenRepository` XSRF-TOKEN — R4, Security 7 API 확인), 경로 권한(`/api/me/**` 인증 필요 → `LOGIN_REQUIRED` JSON 401, 나머지 `/api/**`는 기존처럼 허용), 기존 `CorsConfig`와 충돌 없게 정리
- [x] T012 `BE/member/KakaoOAuth2UserService.java`: 카카오 응답에서 `id` · `properties.nickname`만 꺼내 `MemberRepository.upsertByKakaoId`(닉네임 20자 자르기, 없으면 "랑데부 회원"), 세션 principal에는 회원 id만. 카카오 토큰은 보관하지 않도록 `OAuth2AuthorizedClientService`를 저장하지 않는 구현으로 교체 (R1, FR-021)
- [x] T013 `BE/common/security/CurrentMember.java`: 컨트롤러에서 세션의 회원 id를 꺼내 `Actor`를 만드는 도우미 (`@AuthenticationPrincipal` 또는 `SecurityContextHolder`)
- [x] T014 `BE/member/DevLoginController.java`: `@ConditionalOnProperty(app.auth.dev-login-enabled=true)`일 때만 `POST /api/auth/dev-login` (R7). 가짜 회원번호 `dev-<닉네임 해시>`, 세션 발급
- [ ] T015 `BE/common/logging/LogSanitizer.java`: 카카오 토큰 형태 · 좌표 소수 값 마스킹 규칙 추가, 보안 사건 로그 형식(`LOGIN_SUCCESS` 등 + 회원 id만, plan "보안 사건 로그") 도우미 추가
- [x] T016 테스트 공통 픽스처 `BT/member/MemberFixtures.java`: 개발용 로그인을 켠 MockMvc 세션 · 테스트 회원 생성
- [x] T017 `BT/common/security/SecurityBaselineTest.java`: (a) 기본 설정에서 `/api/auth/dev-login` 404, (b) 세션 쿠키 `HttpOnly` · `SameSite=Lax`, (c) CSRF 토큰 없는 세션 POST 403, (d) 로그인 전후 세션 id 다름

**Checkpoint**: 서버가 뜨고, 기존 테스트 152개가 (모임 생성 관련을 빼고) 통과, 보안 기본 테스트 통과

---

## Phase 3: User Story 1 - 카카오로 시작하기 · 로그아웃 (Priority: P1) 🎯 MVP

**Goal**: 카카오(또는 개발용) 로그인 → 상단 닉네임 → 로그아웃

**Independent Test**: quickstart 2절 #1 · #2, 개발용 로그인으로 `/api/me` 200 → 로그아웃 → 401

### Tests for User Story 1

- [x] T018 [P] [US1] `BT/member/AuthFlowTest.java`: state 불일치 콜백 거부, 같은 카카오 id 두 번 로그인 시 회원 1명, 로그아웃 후 `/api/me` 401(`LOGIN_REQUIRED`), 취소 콜백 → `/?login=cancelled`
- [x] T019 [P] [US1] `BT/member/KakaoOAuth2UserServiceTest.java`: 닉네임 20자 자르기, 닉네임 없음 → "랑데부 회원", 응답 · 로그에 토큰 없음

### Implementation for User Story 1

- [x] T020 [US1] `BE/member/MemberController.java`: `GET /api/me`(MeView, 카카오 회원번호 제외), `POST /api/auth/logout`(세션 무효화, 204) (contracts/api.md 1 · 2절)
- [x] T021 [P] [US1] `BE/member/MemberDtos.java`: `MeView`, `UpdateMeRequest`(data-model.md `member.nickname` 1~20자)
- [x] T022 [P] [US1] `BE/common/security/RateLimiter.java`에 `LOGIN_START`(시간당 30) 추가, 로그인 시작 요청에 적용 (R8)
- [x] T023 [P] [US1] `FE/api/memberApi.js`: `fetchMe`, `logout` (+ 이후 스토리용 함수 자리)
- [x] T024 [US1] `FE/stores/auth.js`(Pinia): 앱 시작 시 `/api/me`로 상태 확인, `loginUrl(redirect)` = `/oauth2/authorization/kakao?redirect=…`, `logout`
- [x] T025 [US1] `FE/layouts/DefaultLayout.vue`: 헤더에 "카카오로 시작하기" 버튼 / 로그인 시 닉네임 메뉴(내 모임 · 내 장소 · 로그아웃), `?login=cancelled|failed` 안내 표시 (기존 `components/base` 사용)

**Checkpoint**: US1 단독으로 시연 가능

---

## Phase 4: User Story 2 - 방장은 회원으로 모임 만들기 (Priority: P1)

**Goal**: 모임 만들기는 로그인 필수, 방장 권한은 회원 기준, 다른 기기에서도 방장

**Independent Test**: quickstart 2절 #3 · #4

### Tests for User Story 2

- [x] T026 [P] [US2] `BT/meeting/MeetingOwnerTest.java`: 비로그인 `POST /api/meetings` → 401, 회원 생성 시 `owner_member_id` 저장 · 응답 `hostToken` null, 다른 회원 · 비회원의 방장 동작 403, 같은 회원의 다른 세션에서 방장 동작 성공, 예전 모임(owner 없음)은 주최자 토큰으로 계속 관리
- [x] T027 [US2] 기존 `BT/meeting/MeetingDbTest.java` · `BT/meeting/MeetingUnitTest.java` 등 모임 생성 테스트의 준비 단계만 회원 `Actor`로 변경, 검증 내용은 유지 (R9, SC-007)

### Implementation for User Story 2

- [x] T028 [US2] `BE/meeting/MeetingRepository.java`: `createMeeting`에 `ownerMemberId`, 모임 조회에 `owner_member_id` 포함
- [x] T029 [US2] `BE/meeting/MeetingService.java`: 메서드 인자를 `String authorization` → `Actor`로 바꾸고 `requireHost` · `isHost`를 `Actor.isHost` 규칙으로 (data-model.md "권한 판단"), `create`는 회원 필수 · 주최자 토큰 미반환 (R5)
- [x] T030 [US2] `BE/meeting/MeetingController.java`: 각 엔드포인트에서 `CurrentMember`로 `Actor` 생성해 서비스에 전달, `create`는 비로그인 시 `LOGIN_REQUIRED`
- [x] T031 [US2] `FE/router/index.js`: `meeting-create`에 로그인 필요 가드 → 비로그인이면 `auth.loginUrl('/meetings/new')`로 안내 화면
- [x] T032 [US2] `FE/views/MeetingCreateView.vue`: 비로그인 안내 상태, 생성 후 주최자 토큰 대신 회원 기준으로 방장 화면 진입 (`FE/stores/meetingTokens.js`의 주최자 토큰 의존 정리)

**Checkpoint**: US1 + US2로 "회원 방장이 모임을 만들고 다른 기기에서 관리" 시연 가능

---

## Phase 5: User Story 3 - 공유 링크로 참여: 로그인 / 비회원 선택 (Priority: P1)

**Goal**: 공유 링크에서 두 선택지, 회원 참여는 계정에 연결

**Independent Test**: quickstart 2절 #5 · #6 · #7

### Tests for User Story 3

- [x] T033 [P] [US3] `BT/meeting/MemberParticipationTest.java`: 로그인 참여 시 `participant.member_id` 저장, 같은 회원 재참여 409 `ALREADY_JOINED_AS_MEMBER`, 다른 세션에서 본인 정보 수정 성공, 비회원 토큰 참여는 기존대로, 다른 참여자에게 회원 정보 비노출(FR-025)

### Implementation for User Story 3

- [x] T034 [US3] `BE/meeting/MeetingService.java` · `BE/meeting/MeetingRepository.java`: `join`에서 로그인 회원이면 `participant.member_id` 채움(data-model.md `participant.member_id`), 본인 판단 · `vote`를 `Actor.isSelf`로, `MeetingView.viewer`에 `isMemberParticipant` 추가 (contracts/api.md 5절)
- [x] T035 [US3] `FE/views/MeetingView.vue`: 비로그인 진입 시 "카카오로 로그인하고 이용하기 / 비회원으로 이용하기" 선택 화면(로그인 이점 3줄), 로그인 상태면 닉네임 미리 채운 참여 폼, 이미 회원 참여자면 바로 내 정보로
- [x] T036 [P] [US3] `BE/member/MemberController.java` · `BE/member/MemberService.java`: `POST /api/me/participations/claim` (이 브라우저의 비회원 참여를 계정에 연결, spec Edge Cases)
- [x] T037 [US3] `FE/views/MeetingView.vue`: 로그인 후 이 모임의 비회원 참여 토큰이 있으면 "내 계정에 연결할까요?" 안내 → claim

**Checkpoint**: P1 스토리(US1~US3) 완료 = MVP

---

## Phase 6: User Story 4 - 내 장소 저장 · 출발지로 고르기 (Priority: P2)

**Goal**: 집 · 회사 등 최대 10개 저장, 출발지 입력에서 한 번에 선택

**Independent Test**: quickstart 2절 #8

### Tests for User Story 4

- [x] T038 [P] [US4] `BT/member/SavedPlaceTest.java`: CRUD, 11번째 저장 409 `SAVED_PLACE_LIMIT`, 남의 장소 조회 · 수정 · 삭제 404, 로그 · 모임 응답에 저장 좌표 없음

### Implementation for User Story 4

- [x] T039 [P] [US4] `BE/member/SavedPlaceRepository.java`: 모든 질의에 `member_id = :me` 조건 (data-model.md `saved_place.member_id`, `saved_place.point`)
- [x] T040 [US4] `BE/member/SavedPlaceService.java`: 상한(`app.member.saved-place-limit`), 입력 검증(data-model.md `saved_place.label`, `saved_place.display_name`, 좌표 범위는 기존 `Origin` 규칙과 동일)
- [x] T041 [US4] `BE/member/MemberController.java`: `/api/me/places` GET · POST · PATCH · DELETE, `RateLimiter.MEMBER_WRITE`(시간당 120) 적용 (contracts/api.md 3절, R8)
- [x] T042 [P] [US4] `FE/api/memberApi.js` 장소 함수, `FE/views/MyPlacesView.vue`(목록 · 추가 · 수정 · 삭제, 장소 검색은 기존 `GET /api/locations/search` 사용), `FE/router/index.js`에 `/me/places`(로그인 필요)
- [x] T043 [US4] `FE/components/prototype/OriginInput.vue`: 로그인 회원이면 저장 장소를 맨 위 선택지로, 고르면 기존 `Origin(label, lat, lng)` 형식으로 채움 (R10)

---

## Phase 7: User Story 5 - 내 모임 모아 보기 (Priority: P2)

**Goal**: 주최 · 참여 모임 목록, 눌러서 맞는 권한으로 열기

**Independent Test**: quickstart 2절 #9

### Tests for User Story 5

- [x] T044 [P] [US5] `BT/member/MyMeetingsTest.java`: 주최 · 참여가 역할과 함께 최신순, 확정 모임은 장소 표시, 삭제된 모임은 목록에서 빠짐, 남의 모임은 안 보임

### Implementation for User Story 5

- [x] T045 [US5] `BE/member/MemberRepository.java` · `BE/member/MemberService.java`: 내 모임 UNION 질의 (data-model.md "내 모임 목록 질의"), `GET /api/me/meetings` (contracts/api.md 4절 `MyMeetingView`)
- [x] T046 [US5] `FE/views/MyMeetingsView.vue`(목록 · 빈 상태 · 모임 만들기 버튼), `FE/router/index.js`에 `/me/meetings`(로그인 필요)

---

## Phase 8: User Story 6 - 내 정보 수정 · 탈퇴 (Priority: P3)

**Goal**: 닉네임 변경, 탈퇴(카카오 연결 끊기 포함)

**Independent Test**: quickstart 2절 #10 · #11

### Tests for User Story 6

- [x] T047 [P] [US6] `BT/member/WithdrawTest.java`: 닉네임 변경(1~20자), 확정 전 주최 모임 있으면 409 `HOSTING_ACTIVE_MEETINGS`, 탈퇴 시 회원 · 장소 삭제 · 참여자 `member_id` NULL · 세션 무효화, Admin 키 없을 때도 삭제 진행 + `KAKAO_UNLINK_FAILED` 기록, 재가입 시 새 회원

### Implementation for User Story 6

- [x] T048 [P] [US6] `BE/member/KakaoUnlinkClient.java`: Admin 키로 `POST /v1/user/unlink` (R6), 키 · 응답 원문 로그 금지, 기존 `KakaoHttp` 재사용 검토
- [x] T049 [US6] `BE/member/MemberService.java` · `BE/member/MemberController.java`: `PATCH /api/me`, `DELETE /api/me` (탈퇴 순서: 주최 모임 확인 → DB 삭제(한 트랜잭션) → 카카오 연결 끊기 → 세션 무효화 → `WITHDRAW` 기록)
- [x] T050 [US6] `FE/views/MyPlacesView.vue` 또는 새 `FE/views/MyAccountView.vue`: 닉네임 변경 · 탈퇴(확인 대화상자, 막힐 때 안내)

---

## Phase 9: Polish & Cross-Cutting

- [x] T051 [P] `BT/common/security/SensitiveDataLeakTest.java`: 전체 흐름 실행 중 로그 · 응답에 카카오 토큰 · 저장 좌표 · 카카오 회원번호가 없는지 검사 (SC-006)
- [x] T052 전체 테스트 실행(`./gradlew test`, 프론트 `npm run build && node --test tests/*.test.js`) — 기존 152개 포함 모두 통과 확인 (SC-007)
- [x] T053 spec "보안 설계 기록" 표의 "검증" 칸에 테스트 이름 채우기 (plan 보안 구현 표 기준)
- [x] T054 [P] 카카오 콘솔 실제 로그인 확인(quickstart 0 · 2절, 실제 카카오 계정) — 콘솔 설정이 끝난 뒤
- [x] T055 [P] `README.md` 실행 방법에 카카오 로그인 설정 · 개발용 로그인 안내, `docs/ARCHITECTURE.md` ⑧(계정 없는 링크 방식)에 회원 방장 변경 반영
- [x] T056 `docs/PROGRESS.md` · `docs/WORKLOG.md` 갱신, `docs/stage1-decisions.md`에 D-번호(방장 회원 필수, 카카오 로그인 전용, 내 장소 보관 예외) 추가
- [ ] T057 키를 넣었다면 `bash scripts/secrets.sh lock`으로 `secrets.enc` 갱신 (사람이 실행)

## 구현 메모 (2026-12-10, MVP US1~US3)

- T016: 픽스처는 `BT/member/ApiClient.java`(쿠키 · CSRF 를 들고 다니는 HTTP 클라이언트) + `BT/member/LocalDb.java`로 만들었다.
- T018 · T026 · T033: `BT/common/security/SecurityBaselineTest.java`(DB 없이 7개)와 `BT/member/MemberFlowTest.java`(로컬 DB, US1 · US2 · US3 · 닉네임)로 묶었다.
- T027: 기존 테스트를 회원 픽스처로 바꾸는 대신, 서비스에 예전 방식(방장 회원 없음) `create(req, ip)`을 남겨 기존 152개가 그대로 "예전 모임 호환"을 검증하게 했다. API 는 회원 경로만 부른다. 바꾼 것은 `null` 인자 형 변환뿐.
- T031: 라우터 가드 대신 `MeetingCreateView` 안에서 로그인 안내를 보여 준다 (로그인 상태를 앱 시작 때 비동기로 확인하므로 화면 안 처리가 단순).
- T015(LogSanitizer 보강)는 아직. 보안 사건 로그는 `SecurityEvents`로 회원 id 만 남긴다.
- 2026-12-10 실제 카카오 계정 로그인 성공 (PKCE 포함). 첫 실패 원인은 클라이언트 시크릿 누락(`invalid_client`) — 로그인 실패 시 카카오 오류 식별자(KOE…, invalid_client 등)만 보안 사건 로그에 남기도록 보강했다.

## 구현 메모 (2026-12-11, US4~US6 · 마무리)

- US4~US6 테스트는 `BT/member/MemberPagesTest.java` 하나로 묶었다 (T038 · T044 · T047). T051(유출 검사)은 같은 파일의 `us4_savedCoordinatesAreNotShownToOthers` 가 응답과 서버 로그(OutputCapture)를 함께 검사한다.
- US5 구현 중 공유 토큰이 해시만 있어 목록에서 모임을 열 수 없다는 문제를 발견 → research R11 · D-75 · Flyway **V14** `member_meeting_link` 추가.
- T050: 닉네임 · 탈퇴는 새 화면 `FE/views/MyAccountView.vue`(`/me`). 헤더에 내 모임 · 내 장소 · 닉네임(내 정보) 링크.
- T043: 저장 장소는 출발지 입력칸 위의 버튼(칩)으로 보여 준다 (검색 목록에 섞지 않음 — 한 번 클릭, SC-004).
- T054: 2026-12-10 실제 카카오 로그인 확인. 탈퇴 시 카카오 연결 끊기(Admin 키)는 키가 없어 실제 호출은 미확인.
- T015(LogSanitizer 보강)는 하지 않았다 — 유출 검사(T051)에서 새로 마스킹할 값이 나오지 않았고, 보안 사건 로그는 처음부터 회원 id 만 남긴다.
- 남은 것: T057(secrets.enc 갱신, 사람이 실행).

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (1)** → **Foundational (2)** → 스토리 단계(3~8) → **Polish (9)**
- Foundational이 끝나기 전에는 어떤 스토리도 시작하지 않는다.

### User Story Dependencies

| 스토리 | 선행 | 비고 |
| --- | --- | --- |
| US1 (P1) | Foundational | MVP의 시작 |
| US2 (P1) | US1 (로그인 상태 · 헤더) | 백엔드 테스트는 개발용 로그인으로 US1과 병렬 가능 |
| US3 (P1) | US1, US2 (`Actor` 적용된 MeetingService) | |
| US4 (P2) | US1 | US2 · US3와 병렬 가능 (OriginInput 수정만 US3 이후 권장) |
| US5 (P2) | US2, US3 (owner · member 연결 데이터) | |
| US6 (P3) | US1 (US5의 주최 모임 확인 질의를 재사용하면 US5 이후) | |

### Within Each User Story

- 테스트 작성 → 실패 확인 → 리포지토리 → 서비스 → 컨트롤러 → 화면

### Parallel Opportunities

- Setup: T003, T004 병렬
- Foundational: T006 · T007 · T008 · T009 병렬, 이후 T010 → T011 · T012 → T013 · T014
- US1: T018 · T019 · T021 · T022 · T023 병렬
- US4는 백엔드(T038~T041)와 프론트(T042)를 두 사람이 나눠 병렬 가능

---

## Parallel Example: User Story 4

```text
# 테스트와 리포지토리를 동시에
Task: "T038 [US4] BT/member/SavedPlaceTest.java"
Task: "T039 [US4] BE/member/SavedPlaceRepository.java"
Task: "T042 [US4] FE/views/MyPlacesView.vue + router"
```

---

## Implementation Strategy

### MVP First (P1 = US1 ~ US3)

1. Phase 1 Setup → Phase 2 Foundational
2. US1 → 확인(개발용 로그인으로)
3. US2 → 확인(다른 세션에서 방장)
4. US3 → 확인(비회원 · 회원 참여)
5. **여기서 MR 1차**: 회원 방장 + 참여 선택까지 리뷰 · 병합

### Incremental Delivery

6. US4 내 장소 → US5 내 모임 → MR 2차
7. US6 탈퇴 · Polish → MR 3차

### 두 사람이 나눌 때 (제안)

- 상윤: Foundational 보안(T011~T017) → US1 → US3 화면 → US4 화면
- 천익: US2 MeetingService `Actor` 전환(T028~T030, 기존 코드 작성자) → 기존 테스트 정리(T027) → US5
- 카카오 콘솔 실제 확인(T054)은 콘솔 권한이 있는 사람
