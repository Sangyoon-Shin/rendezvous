# Implementation Plan: 카카오 로그인 · 내 장소 · 내 모임

**Branch**: `001-member` | **Date**: 2026-12-10 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/001-member/spec.md`

## Summary

카카오 로그인(OAuth2)만으로 회원을 만들고, 방장은 회원 필수 · 참여자는 로그인/비회원 선택으로 바꾼다. 회원은 집 · 회사 같은 장소를 저장해 출발지로 쓰고, 내가 주최 · 참여한 모임을 어느 기기에서든 본다.

기술 접근: Spring Security `oauth2Login`(카카오 제공자 직접 등록) + 서버 세션 쿠키 + CSRF 토큰. 기존 링크 · 토큰 권한은 그대로 두고, 판단 지점에 "로그인 회원"을 더한 `Actor` 규칙으로 합친다. 개발 서버는 Vite 프록시로 같은 출처를 만든다. 새 테이블은 `member`, `saved_place` 두 개, 기존 `meeting` · `participant`에 회원 연결 컬럼을 더한다(Flyway V13).

## Technical Context

**Language/Version**: Java 21 (백엔드), JavaScript ES2022 + Vue 3.5 (프론트)

**Primary Dependencies**: Spring Boot 4.1.2, **추가** `spring-boot-starter-security`, `spring-boot-starter-oauth2-client` (Boot 관리 버전) / Vue Router 5, Pinia 4, Axios

**Storage**: PostgreSQL 16 + PostGIS 3.4, Flyway V13 추가 ([data-model.md](data-model.md))

**Testing**: JUnit 5 · AssertJ · MockMvc(`spring-security-test` 추가), DB 테스트는 로컬 PostGIS, 프론트 node:test

**Target Platform**: 로컬 개발(macOS · Windows), 이후 단일 서버 배포(HTTPS 뒤)

**Project Type**: 웹 애플리케이션 (backend/ + frontend/ 모노레포)

**Performance Goals**: 로그인 왕복은 카카오 응답 시간 + 수백 ms. 내 모임 · 내 장소 조회는 일반 목록 조회 수준(체감 즉시)

**Constraints**: 카카오 토큰 · 저장 좌표를 응답 · DB(토큰) · 로그에 남기지 않음, 키 없이도 테스트 통과(개발용 로그인), 기존 비회원 참여 단계 유지

**Scale/Scope**: 팀 시연 · 사용자 평가 규모(수십 명). 새 화면 3개(로그인 안내 · 내 모임 · 내 장소) + 기존 화면 3개 수정(헤더 · 모임 만들기 · 모임 참여)

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| 원칙 | 판정 | 근거 |
| --- | --- | --- |
| I. 외부 호출 적게 | ✅ | 카카오 로그인은 로그인 때 토큰 교환 + 회원 정보 1회. 탈퇴 시 연결 끊기 1회. 추천 예산과 무관 |
| II. 무거운 가공은 요청 밖 | ✅ | 해당 없음 |
| III. 개인정보 최소 · 한곳 · 기한 | ✅ | 카카오에서 회원번호 · 닉네임만. 저장 장소는 헌법의 예외 조항(본인이 지울 때까지, 본인만, 로그 금지)을 따름. 모임 출발 좌표 규칙은 그대로 |
| IV. 외부 결과 저장 안 함 | ✅ | 카카오 토큰 저장 안 함(R1, R6). 회원번호는 우리가 식별에 쓰는 값 |
| V. LLM은 해석만 | ✅ | 해당 없음 |
| VI. 키 없이도 동작 | ✅ | 개발용 로그인(R7)으로 테스트 · 연습. 배포에선 꺼짐 확인 테스트 |
| VII. 단순하게 | ✅ | 추가 의존성은 확정 스택의 Spring Security(+OAuth2 Client) 뿐. JWT · Spring Session · Redis 안 씀(R2) |
| 개발 규칙: 명세 먼저 · AC마다 테스트 · Flyway · 기록 | ✅ | [quickstart.md](quickstart.md) 테스트 표, V13 신규, PROGRESS/WORKLOG 갱신 예정 |

**Phase 1 설계 후 재확인**: 위반 없음. Complexity Tracking 비움.

## 보안 구현 *(spec "보안 설계 기록"의 구현 대응)*

| 위협 (spec 표) | 구현 | 확인 테스트 (quickstart 1) |
| --- | --- | --- |
| OAuth CSRF | Spring Security `OAuth2AuthorizationRequestRedirectFilter`가 state 생성 · 세션 보관, 콜백에서 불일치 시 거부 | state 불일치 콜백 거부 |
| 인가 코드 가로채기 | redirect-uri 고정(`{baseUrl}/login/oauth2/code/kakao`, 콘솔 등록 주소와 일치), 코드 교환은 서버에서 1회 | (콘솔 설정 + 프레임워크) |
| 카카오 토큰 유출 | 커스텀 `OAuth2UserService`가 회원 정보만 꺼내고 토큰은 버림. `OAuth2AuthorizedClientService`는 기본(메모리) 대신 저장하지 않는 구현으로 교체. `LogSanitizer`에 토큰 형태 마스킹 추가 | 응답 · 로그에 토큰 없음 |
| 로그인 상태 탈취 | 세션 쿠키 `HttpOnly`, `SameSite=Lax`, 배포 `Secure` (`server.servlet.session.cookie.*`) | 세션 쿠키 속성 |
| CSRF | `CookieCsrfTokenRepository`(XSRF-TOKEN) + axios 자동 헤더 (R4) | CSRF 토큰 없는 POST 거부 |
| 세션 고정 | 로그인 성공 시 세션 id 변경(Spring Security 기본 `changeSessionId`) | 로그인 시 세션 재발급 |
| 오픈 리다이렉트 | 로그인 시작 시 `redirect`를 `/`로 시작하고 `//`·`\`·스킴이 없는 경로만 세션에 보관, 성공 핸들러가 그 값만 사용 | 외부 redirect 거부 |
| 남의 정보 열람 | `Actor` 규칙(R5), 내 장소 질의는 항상 `member_id = 나` 조건 → 남의 것은 404 | 남의 장소 접근, 방장 동작 |
| 저장 좌표 노출 | 내 장소 응답은 본인 요청에만, 모임 응답 DTO에는 기존처럼 "○○역 근처"만, 로그에 좌표 미기록 | 응답 · 로그 검사 |
| 과도한 요청 | `RateLimiter` `LOGIN_START`, `MEMBER_WRITE` (R8) | (단위 테스트) |
| 개발용 로그인 잔존 | `@ConditionalOnProperty(app.auth.dev-login-enabled=true)`로만 빈 등록 | 개발용 로그인 기본 꺼짐 |
| 과도한 수집 | scope `profile_nickname`만 | (설정 확인) |
| 탈퇴 후 잔존 | 회원 삭제(장소 CASCADE), 모임 연결 SET NULL, Admin 키로 카카오 연결 끊기(R6) | 탈퇴 테스트 |
| 전송 중 가로채기 | 배포 시 HTTPS 프록시 뒤, `forward-headers-strategy` 기존 설정 활용 | (배포 체크리스트) |

보안 사건 로그(FR-028): `LOGIN_SUCCESS`, `LOGIN_FAILURE`, `LOGIN_CANCELLED`, `LOGOUT`, `WITHDRAW`, `KAKAO_UNLINK_FAILED`를 회원 id만 붙여 기록한다(카카오 회원번호 · 닉네임 · 토큰 제외).

## Project Structure

### Documentation (this feature)

```text
specs/001-member/
├── spec.md
├── plan.md              # 이 문서
├── research.md          # R1~R10 결정
├── data-model.md        # V13 테이블 · 권한 규칙
├── quickstart.md        # 확인 가이드 · 보안 테스트 표
├── contracts/api.md     # 엔드포인트 · 오류 코드
├── checklists/requirements.md
└── tasks.md             # /speckit-tasks 에서 생성
```

### Source Code (repository root)

```text
backend/
├── build.gradle                                   # + security, oauth2-client, security-test
└── src/main/
    ├── java/com/example/meetpoint/
    │   ├── member/                                # 새 패키지
    │   │   ├── MemberController.java              # /api/me, /api/me/places, /api/me/meetings, claim
    │   │   ├── MemberService.java                 # 닉네임 · 탈퇴 · 내 모임 · 참여 연결
    │   │   ├── MemberRepository.java              # JdbcTemplate (기존 관례)
    │   │   ├── SavedPlaceService.java / SavedPlaceRepository.java
    │   │   ├── KakaoOAuth2UserService.java        # 카카오 응답 → 회원 upsert, 토큰 버림
    │   │   ├── KakaoUnlinkClient.java             # Admin 키 연결 끊기
    │   │   ├── DevLoginController.java            # 조건부 빈
    │   │   └── MemberDtos.java
    │   ├── common/security/
    │   │   ├── SecurityConfig.java                # oauth2Login, 세션, CSRF, 경로 권한, 성공/실패 핸들러
    │   │   ├── LoginRedirects.java                # 내부 경로 검증
    │   │   ├── Actor.java                         # (bearer, memberId) — R5
    │   │   └── RateLimiter.java                   # + LOGIN_START, MEMBER_WRITE
    │   ├── common/exception/ErrorCode.java        # + 새 코드 4개
    │   └── meeting/                               # MeetingController · MeetingService · MeetingRepository: Actor 적용, owner/member 연결
    └── resources/
        ├── application.yml                        # oauth2 client/provider, session cookie, app.auth.*, app.member.*
        └── db/migration/V13__member_and_saved_place.sql

backend/src/test/java/com/example/meetpoint/
├── member/                                        # 회원 · 장소 · 내 모임 · 탈퇴 · 보안 테스트
└── meeting/MeetingDbTest.java ...                 # 준비 단계만 회원 픽스처로 변경 (R9)

frontend/
├── vite.config.js                                 # /api, /oauth2, /login/oauth2 프록시 (R3)
├── .env.example                                   # VITE_API_BASE_URL 비우기 안내
└── src/
    ├── stores/auth.js                             # 새: /api/me 상태, 로그인 · 로그아웃
    ├── api/memberApi.js                           # 새
    ├── router/index.js                            # 내 모임 · 내 장소 경로, 로그인 필요 가드
    ├── layouts/DefaultLayout.vue                  # 헤더 로그인 버튼 / 닉네임 메뉴
    ├── views/MyMeetingsView.vue, MyPlacesView.vue # 새
    ├── views/MeetingCreateView.vue                # 비로그인 → 로그인 안내
    ├── views/MeetingView.vue                      # 참여 선택지(로그인/비회원), 회원 참여
    └── components/prototype/OriginInput.vue       # 저장 장소 선택지
```

**Structure Decision**: 기존 모노레포 구조를 그대로 쓰고, 회원 관련 코드는 MeetPoint 패키지 관례(도메인별 패키지 + JdbcTemplate 리포지토리 + record DTO)를 따라 `member` 패키지 하나로 모은다. 보안 설정은 기존 `common/security`에 둔다.

## Complexity Tracking

> 헌법 위반 없음.
