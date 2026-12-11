# Research: 001-member (카카오 로그인 · 내 장소 · 내 모임)

각 항목은 결정 · 이유 · 검토한 대안 순서로 적는다. 근거가 되는 기존 코드 · 문서는 경로로 남긴다.

---

## R1. 카카오 로그인 구현 방식

- **결정**: Spring Security `oauth2Login()` + `spring-boot-starter-oauth2-client`. 카카오는 Spring 기본 제공자가 아니므로 `spring.security.oauth2.client.provider.kakao`에 주소를 직접 등록한다.
  - authorization-uri `https://kauth.kakao.com/oauth/authorize`
  - token-uri `https://kauth.kakao.com/oauth/token`
  - user-info-uri `https://kapi.kakao.com/v2/user/me`, user-name-attribute `id`
  - client-id = 기존 `KAKAO_REST_API_KEY`, client-secret = `KAKAO_CLIENT_SECRET`(콘솔에서 사용 설정 시), client-authentication-method `client_secret_post`
  - scope `profile_nickname` 하나 (FR-003)
- **이유**: state 값 생성 · 검증(FR-020), 인가 코드 교환, 토큰을 서버 메모리에서만 쓰는 흐름(FR-021)을 프레임워크가 처리한다. 직접 만들면 이 보안 처리를 모두 손으로 짜야 한다.
- **대안**: (a) 컨트롤러에서 카카오 API를 직접 호출하는 수제 구현 — 상윤의 AI 코어 프로젝트(`team9/allfiles/backend/app/api/auth.py`)가 이 방식. state · 일회용 티켓을 직접 관리해야 해서 실수 위험이 크다. (b) 프론트에서 카카오 JS SDK로 로그인 후 토큰을 서버로 전달 — 토큰이 브라우저를 거쳐 FR-021 위반.

## R2. 로그인 상태 보관: 서버 세션 vs JWT

- **결정**: 서버 세션(Tomcat `HttpSession`, 메모리). 세션 쿠키는 `HttpOnly`, `SameSite=Lax`, 배포 시 `Secure`. 미사용 12시간이면 만료, 쿠키 수명 7일(브라우저를 닫아도 유지, FR-005).
- **이유**: 같은 사이트 SPA라 쿠키 세션이 가장 단순하다. 스크립트가 식별값을 읽을 수 없다(FR-022). 로그아웃 · 탈퇴 시 서버에서 즉시 무효화된다(FR-006).
- **대안**: JWT — 저장 위치(localStorage면 XSS에 노출), 무효화 · 갱신 처리가 추가로 필요. 기술스택 확정안 1-1에서 이미 제외. Spring Session JDBC(서버 재시작 후에도 로그인 유지) — 서버 1대 · 개발 단계에서는 이득이 작다(헌법 VII). 서버가 재시작되면 다시 로그인해야 하는 점은 받아들인다.

## R3. 프론트(5173)와 백엔드(8080)가 다른 포트인 문제

- **결정**: 개발 서버에 Vite 프록시를 둔다. `/api`, `/oauth2`, `/login/oauth2`를 `http://localhost:8080`으로 넘기고, 프론트의 API 기본 주소를 같은 출처(빈 값)로 바꾼다. 카카오 Redirect URI는 `http://localhost:5173/login/oauth2/code/kakao`로 등록한다.
- **이유**: 브라우저 입장에서 모든 요청이 같은 출처가 되어 쿠키 · CSRF 처리가 기본 동작 그대로 된다. 배포 때도 한 도메인 뒤(nginx 등)에 두면 같은 구조다.
- **대안**: CORS `allowCredentials` + axios `withCredentials` — 개발 · 배포 설정이 갈라지고 CSRF 쿠키 공유가 복잡해진다.
- **확인 필요(구현 시)**: 프록시가 `Host`를 유지해서 Spring이 만드는 redirect-uri의 `{baseUrl}`이 `http://localhost:5173`이 되는지. 안 되면 redirect-uri를 설정으로 고정한다.

## R4. CSRF 방어

- **결정**: 세션 쿠키 `SameSite=Lax` + Spring Security CSRF 토큰(쿠키 `XSRF-TOKEN`, 헤더 `X-XSRF-TOKEN`). axios는 같은 출처 요청에 이 헤더를 자동으로 붙인다.
- **적용 범위**: 세션으로 인증하는 상태 변경 요청(POST · PATCH · DELETE). 기존 비회원 토큰 API(`Authorization: Bearer`)는 쿠키를 쓰지 않으므로 CSRF 대상이 아니지만, 같은 경로에 세션이 함께 쓰일 수 있어 `/api/**` 전체에 켠다(헤더는 axios가 자동으로 보냄).
- **이유**: Lax만으로도 최신 브라우저의 교차 사이트 POST는 막히지만, 오래된 브라우저 · 같은 사이트 하위 도메인 공격까지 막기 위해 토큰을 함께 쓴다(심층 방어).
- **확인 필요(구현 시)**: Spring Security 7의 SPA용 CSRF 설정 API 이름(`csrf.spa()` 여부). 없으면 `CookieCsrfTokenRepository.withHttpOnlyFalse()` + `CsrfTokenRequestAttributeHandler`로 구성한다.

## R5. 기존 토큰 권한과 회원 권한 합치기

- **현재**: `MeetingService`의 모든 메서드가 `String authorization`(Bearer 토큰)을 받아 `repo.isHost(meetingId, hash)` · `participantByTokenHash(hash)`로 권한을 판단한다.
- **결정**: 컨트롤러에서 `Actor(String bearer, Long memberId)`를 만들어 서비스에 넘긴다. 판단 규칙:
  - 방장: `meeting.owner_member_id = memberId` **또는** (`owner_member_id IS NULL`인 예전 모임에 한해) 주최자 토큰 일치
  - 본인 참여자: `participant.member_id = memberId` **또는** 참여자 토큰 일치
- **새 모임**: 회원만 만들 수 있고, 주최자 토큰은 만들되 **응답으로 돌려주지 않는다**(해시 컬럼 NOT NULL · UNIQUE 유지용 임의 값). 그래서 새 모임은 로그인한 방장만 관리할 수 있다(FR-011).
- **이유**: 서비스 로직(투표 · 확정 · 추천)은 그대로 두고 "누구인가"를 판단하는 부분만 바꾼다. 비회원 참여(FR-015)와 예전 모임 호환을 함께 지킨다.
- **대안**: Spring Security 권한 표현식(`@PreAuthorize`)으로 전부 옮기기 — 기존 토큰 방식과 섞기 어렵고 변경 범위가 크다.

## R6. 탈퇴 시 카카오 연결 끊기

- **결정**: 카카오 "연결 끊기" API를 **Admin 키**로 호출한다(`POST https://kapi.kakao.com/v1/user/unlink`, `target_id_type=user_id`, `target_id=카카오 회원번호`). Admin 키는 `KAKAO_ADMIN_KEY`로 서버 `.env`에만 둔다. 키가 없거나 호출이 실패해도 랑데부 데이터 삭제는 진행하고, 실패를 보안 사건으로 기록한다.
- **이유**: 로그인 때 받은 카카오 토큰을 저장하지 않으므로(FR-021) 사용자 토큰으로는 나중에 연결을 끊을 수 없다.
- **대안**: 탈퇴 직전에 카카오 재로그인을 시켜 새 토큰으로 연결 끊기 — 흐름이 길어지고 실패 지점이 늘어난다.
- **주의**: Admin 키는 모든 사용자 정보를 다룰 수 있는 강한 키다. 연결 끊기 외에는 쓰지 않고, 로그 · 응답에 절대 남기지 않는다.

## R7. 키 없이 돌리는 개발용 로그인

- **결정**: `app.auth.dev-login-enabled`(기본 `false`)가 `true`일 때만 `POST /api/auth/dev-login {nickname}` 엔드포인트를 등록한다. 가짜 카카오 회원번호(`dev-` 접두어)로 회원을 만들고 세션을 연다. 자동 테스트는 이 설정을 켜고 돌린다.
- **배포 차단 확인**: 기본 설정으로 애플리케이션을 띄우면 이 경로가 404인지 테스트한다(FR-009, 보안 표 "개발용 대체 로그인").
- **이유**: 헌법 VI(키 없이도 전체 흐름) · 자동 테스트에서 카카오를 부르지 않기 위해.

## R8. 요청 수 제한

- **결정**: 기존 `RateLimiter`(IP별, 메모리)에 `LOGIN_START`(시간당 30회), `MEMBER_WRITE`(내 장소 · 닉네임 · 탈퇴, 시간당 120회)를 추가한다. 값은 [가설]로 적고 설정으로 뺀다.
- **이유**: FR-027. 새 기술 없이 기존 장치를 재사용한다.

## R9. 기존 테스트(152개) 영향

- **영향**: 모임 생성이 회원 필수로 바뀌어 `MeetingDbTest` 등 모임을 만드는 테스트의 준비 단계가 깨진다.
- **결정**: 테스트용 회원을 만드는 픽스처를 두고 `service.create(..., actor)`에 회원을 넘긴다. 검증 내용(좌표 비공개, 권한, 투표 · 확정)은 바꾸지 않는다(SC-007). 예전 모임(방장 회원 없음) 호환 테스트를 하나 추가한다.

## R10. 저장 장소 좌표를 브라우저에 줄지

- **결정**: 내 장소 조회 응답에는 본인에게만 좌표를 준다. 출발지 선택 시 기존 `Origin(label, lat, lng)` 형식을 그대로 쓴다.
- **이유**: 본인 브라우저에 본인 좌표를 주는 것은 노출이 아니다. 기존 출발지 입력(장소 검색 결과도 좌표를 브라우저가 들고 있음)과 같은 흐름이라 변경이 작다.
- **대안**: `savedPlaceId`만 보내고 서버가 좌표로 바꾸기 — 빠른 추천 · 참여 요청 DTO를 모두 바꿔야 해서 범위가 커진다. 필요하면 후속으로.

## R11. 내 모임 목록에서 모임 열기 (구현 중 추가, 2026-12-11)

- **문제**: 모임은 공유 토큰으로 연다(`/m/{shareToken}`). 그런데 DB 에는 공유 토큰의 해시만 있어 내 모임 목록에서 링크를 만들 수 없다.
- **결정**: 회원이 만들거나 회원으로 참여 · 연결(claim)한 순간, 그 회원이 이미 가진 공유 토큰을 `member_meeting_link(member_id, meeting_id, share_token)` (Flyway V14)에 보관한다. 본인 목록에서만 내려주고, 모임 · 회원이 지워지면 함께 지운다 (D-75).
- **이유**: 공유 토큰은 단톡방에 보내는 보기 · 참여용 링크라 노출 위험이 낮고, 이 회원은 이미 그 토큰을 가졌다. 모든 모임 API 를 모임 id 로 여는 방식(대안)은 변경 범위가 너무 크다.
- **대안**: (a) 공유 토큰을 meeting 에 평문 저장 — 회원과 무관한 모임까지 노출 범위가 넓어짐 (b) 서버 키로 암호화 — 이 위험 수준에 비해 과함.
