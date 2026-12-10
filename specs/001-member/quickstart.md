# Quickstart: 001-member 확인 가이드

구현이 끝난 뒤 이 순서로 기능이 동작하는지 확인한다. 엔드포인트 상세는 [contracts/api.md](contracts/api.md), 테이블은 [data-model.md](data-model.md).

## 0. 준비

1. 카카오 개발자 콘솔 (MeetPoint에서 쓰는 앱)
   - [카카오 로그인] 활성화
   - Redirect URI 등록: `http://localhost:5173/login/oauth2/code/kakao`
   - [동의항목] 닉네임(`profile_nickname`) 설정
   - (선택) [보안] Client Secret 사용 → 값을 `backend/.env`의 `KAKAO_CLIENT_SECRET`에
   - [앱 키] Admin 키 → `backend/.env`의 `KAKAO_ADMIN_KEY` (탈퇴 시 연결 끊기용, 없어도 탈퇴는 됨)
2. `frontend/.env.local`의 `VITE_API_BASE_URL`을 비운다(Vite 프록시 사용, research R3).
3. 키를 바꿨으면 `bash scripts/secrets.sh lock`으로 `secrets.enc`를 다시 만든다.
4. 서버 실행: `cd backend && ./gradlew bootRun --args='--spring.profiles.active=local'`, `cd frontend && npm run dev`

## 1. 자동 테스트

```bash
cd backend && ./gradlew test          # 기존 152개 + 회원 기능 테스트 (개발용 로그인 사용, 카카오 호출 없음)
cd frontend && npm run build && node --test tests/*.test.js
```

기대: 모두 통과. 특히 아래 보안 테스트가 있어야 한다.

| 테스트 | 확인 내용 | 보안 표 항목 |
| --- | --- | --- |
| state 불일치 콜백 거부 | 위조된 state로 콜백 → 로그인 안 됨 | OAuth CSRF |
| 개발용 로그인 기본 꺼짐 | 기본 설정에서 `POST /api/auth/dev-login` → 404 | 개발용 로그인 |
| 세션 쿠키 속성 | `HttpOnly`, `SameSite=Lax` | 로그인 상태 탈취 |
| CSRF 토큰 없는 회원 POST 거부 | 403 | CSRF |
| 로그인 시 세션 재발급 | 로그인 전후 세션 id 다름 | 세션 고정 |
| 외부 redirect 거부 | `redirect=https://evil.com` → `/`로 이동 | 오픈 리다이렉트 |
| 남의 장소 접근 | 다른 회원의 `/api/me/places/{id}` → 404 | 정보 열람 |
| 비회원 · 다른 회원의 방장 동작 | 403 | 정보 열람 |
| 응답 · 로그에 토큰 · 저장 좌표 없음 | 로그 캡처 검사 | 토큰 유출 · 좌표 노출 |

## 2. 수동 시나리오 (브라우저)

| # | 시나리오 | 기대 결과 | 관련 |
| --- | --- | --- | --- |
| 1 | 상단 "카카오로 시작하기" → 동의 | 돌아와서 상단에 닉네임 | US1 |
| 2 | 카카오 동의 화면에서 취소 | "카카오 로그인을 취소했어요" 안내 | US1-3 |
| 3 | 로그아웃 → 모임 만들기 | 로그인 안내 → 로그인 후 모임 만들기 화면 복귀 | US2-1 |
| 4 | 모임 만들기 → 시크릿 창에서 같은 계정 로그인 → 내 모임 → 그 모임 | 방장 기능(추천 · 확정) 사용 가능 | US2-3 |
| 5 | 공유 링크를 시크릿 창(비로그인)에서 열기 | "카카오로 로그인하고 이용하기 / 비회원으로 이용하기" | US3-1 |
| 6 | 5에서 비회원 선택 → 이름 · 출발지 입력 | 기존과 같은 단계로 참여 | US3-2 |
| 7 | 5에서 로그인 선택 | 같은 링크로 돌아와 이름 칸에 닉네임 | US3-3 |
| 8 | 내 장소에 "집" 저장 → 모임 참여 출발지에서 "집" 선택 | 출발지가 채워짐, 다른 참여자에겐 "○○역 근처"만 | US4 |
| 9 | 내 모임 | 주최 · 참여 모임이 역할 · 상태와 함께 최신순 | US5 |
| 10 | 확정 전 모임을 주최 중인 상태로 탈퇴 | 거부 안내 | US6-3 |
| 11 | 주최 모임 정리 후 탈퇴 → 다시 카카오로 시작하기 | 새 회원(이전 장소 · 모임 없음) | US6-2 |
| 12 | 빠른 추천 (비로그인) | 기존처럼 동작 | FR-016 |

## 3. 완료 후 할 일

- spec "보안 설계 기록" 표의 "검증" 칸에 1번 표의 테스트 이름을 채운다.
- `docs/PROGRESS.md`, `docs/WORKLOG.md` 갱신, 새 결정은 `docs/stage1-decisions.md`에 D-번호로.
