# 랑데부 WBS (작업 분해 · 역할 분담)

- 작성: 신상윤 (2026-12-11) · 상태: **초안 — 박천익 확인 후 확정**
- 이 문서가 **할 일의 기준(SSOT)** 이다. 사람도 Claude 도 작업을 시작 · 끝낼 때 여기 상태를 고친다.
- 보기 좋은 그림 버전: [랑데부 작업 지도](https://claude.ai/artifact/9TPH4TcdNFSDR46Pw6SHHZ) (상윤이 공유 권한을 줘야 열림). 내용이 다르면 **이 문서가 우선**.
- 일정은 **가정**이다. 최종 발표 · 제출일이 정해지면 6절 간트의 날짜만 고친다.

## 0. 읽는 법

| 표시 | 뜻 |
| --- | --- |
| 🟦 상윤 · 🟩 천익 · 🟪 공동 | 담당 |
| ✅ 완료 · 🔄 진행 중 · ⏳ 할 일 · 👀 리뷰 대기 | 상태 |
| `W-x.y` | WBS 번호. 브랜치 · 커밋 · MR 설명에 적는다 |

---

## 1. 지금까지 한 것 (완료)

### W-0 MeetPoint 기반 (🟩 천익, 11-18 ~ 12-10) ✅

랑데부의 뼈대. MeetPoint 저장소 97커밋을 그대로 가져왔다.

| 번호 | 작업 | 담당 | 상태 | 결과물 |
| --- | --- | --- | --- | --- |
| W-0.1 | Phase 0 외부 API 검증, 명세서 v2.3 ~ v2.5 | 🟩 | ✅ | `docs/phase0/`, `docs/MeetPoint_spec_v2.5.md` |
| W-0.2 | 공공데이터 파이프라인: 지하철 그래프(783 노드) · 상권 지표(역 638곳) · 공원 | 🟩 | ✅ | `pipeline/`, `data/build/` |
| W-0.3 | 추천 엔진: 그래프 추정 → 카카오 실경로 → 목적 적합도 순위, 두 가지 보기 | 🟩 | ✅ | `backend/.../recommendation`, `transit` |
| W-0.4 | 모임 · 링크 참여 · 투표 · 확정, 개인정보(좌표 14일) | 🟩 | ✅ | `backend/.../meeting` |
| W-0.5 | 목적 확장: 회식 · 소개팅 · 여가 · 산책 코스, 직접 입력 목적(GMS) | 🟩 | ✅ | D-40 ~ D-70 |
| W-0.6 | 운영: 호출 한도 · IP 요청 제한 · 다크 모드 · 공개 사본 | 🟩 | ✅ | D-29 ~ D-68 |
| W-0.7 | 문서 체계: PROGRESS · WORKLOG · 결정 기록(D-번호) · ARCHITECTURE | 🟩 | ✅ | `docs/` |

### W-1 기획 · 협업 준비 (12-09 ~ 12-11) ✅

| 번호 | 작업 | 담당 | 상태 | 결과물 |
| --- | --- | --- | --- | --- |
| W-1.1 | AI 코어 프로젝트(모임 장소 플래너) 정리 · 동작 확인 | 🟦 | ✅ | Notion "최종 관통 프로젝트" |
| W-1.2 | 상윤 · MeetPoint 기능 비교, 가져갈 것 / 뺄 것 | 🟦 | ✅ | `docs/planning/통합기획_초안.md` |
| W-1.3 | 기술 스택 · 아키텍처 확정안 (Spring AI · 카카오 로그인 · 요구조건 점검) | 🟦 | ✅ | `docs/planning/기술스택_아키텍처_확정안.md` |
| W-1.4 | 팀명 · 서비스명 "랑데부" | 🟦 | ✅ | |
| W-1.5 | GitLab 프로젝트 · MeetPoint 이력 이전 | 🟦🟩 | ✅ | `8team/rendezvous` |
| W-1.6 | spec-kit 도입 · 헌법 초안 · Mac 개발 환경 확인 | 🟦 | ✅ | `.specify/`, `AGENTS.md` |
| W-1.7 | MeetPoint 미커밋 작업 이전 · 시간 조율 구현 명세 초안 | 🟩 | ✅ | `docs/meeting-scheduling-spec.md` |
| W-1.8 | **WBS · 역할 분담 (이 문서)** | 🟦 | ✅ | `docs/WBS.md` |

### W-2 `001-member` 카카오 로그인 · 내 장소 · 내 모임 (🟦 상윤, 12-10 ~ 12-11) 👀

| 번호 | 작업 | 담당 | 상태 | 결과물 |
| --- | --- | --- | --- | --- |
| W-2.1 | spec · plan · tasks (보안 설계 기록 포함) | 🟦 | ✅ | `specs/001-member/` |
| W-2.2 | US1 카카오 로그인 · 세션 · CSRF | 🟦 | ✅ | `common/security`, 실제 로그인 확인 |
| W-2.3 | US2 방장은 회원 · US3 참여 로그인/비회원 선택 | 🟦 | ✅ | MR 1 병합 (`6ea28b4`) |
| W-2.4 | US4 내 장소 · US5 내 모임 · US6 탈퇴 | 🟦 | 👀 | MR 2 리뷰 대기 (🟩 리뷰) |
| W-2.5 | 보안 테스트 · 보안 표 검증 칸 | 🟦 | ✅ | 백엔드 172 통과 |

---

## 2. 앞으로 할 것

역할 기준: **🟦 상윤 = 회원 · AI(Spring AI) · AI 발표 자료**, **🟩 천익 = 모임 시간 · 추천 엔진 쪽 · 배포**. 자기 영역 코드를 원래 쓴 사람이 맡아 충돌과 학습 비용을 줄인다.

| 번호 | spec / 작업 | 담당 | 상태 | 선행 | 예상 | 완료 기준 |
| --- | --- | --- | --- | --- | --- | --- |
| W-3.1 | 헌법 1.0.0 합의 (`.specify/memory/constitution.md`) | 🟪 | ⏳ | — | 0.5일 | 두 사람 MR 승인 |
| W-3.2 | 카카오 앱 이름 → 랑데부, Admin 키 등록 | 🟩 | ⏳ | — | 0.5일 | 동의 화면에 "랑데부", 탈퇴 시 연결 끊기 확인 |
| W-4 | **`002-friends`** 친구 목록 · 즐겨찾기 · 회원 친구를 모임에 초대 | 🟩 | ⏳ | W-2 (W-9.1 뒤 권장) | 3일 | 친구 추가 → 즐겨찾기 → 모임 초대 → 친구 화면에 초대 표시 |
| W-5 | **`003-schedule`** 가능 시간 · 겹침 히트맵 · 방장 시간 확정 | 🟩 | ⏳ | W-2 | 3일 | `docs/meeting-scheduling-spec.md` 완료 기준 4개 |
| W-6 | **`004-spring-ai`** 목적 해석을 Spring AI 2.0.2 로 교체 · Tool · Prompt 구조 | 🟦 | ⏳ | W-2 | 2일 | 기존 목적 해석 테스트 통과, `prompts/*.st` |
| W-7 | **`005-nl-conditions`** "더 하고 싶은 말" Agent (다중 Tool) | 🟦 | ⏳ | W-5, W-6 | 4일 | 예문 1개로 Tool 3개 연쇄 호출, 확인 후 저장 |
| W-8 | **`006-departure-time`** 귀가 마감 · 늦어도 출발 시각 · 일정 보기 | 🟩 | ⏳ | W-5 | 2일 | 확정 시각 기준 사람별 출발 · 귀가 시각 표시 |
| W-9.1 | 배포 (HTTPS, 카카오 Redirect URI · JS 도메인 등록) | 🟩 | ⏳ | W-5 | 2일 | 휴대폰으로 실제 모임 진행 |
| W-9.2 | AI 구현 자료 `docs/AI.md` (Tool · 프롬프트 · 실행 예시 캡처) | 🟦 | ⏳ | W-7 | 1일 | SSAFY AI 평가 항목 충족 |
| W-9.3 | 유스케이스 다이어그램 · 화면 설계 | 🟦 | ⏳ | W-8 | 1일 | Mermaid + 화면 캡처 |
| W-9.4 | 간트 차트 · README 최종 | 🟩 | ⏳ | W-8 | 1일 | 제출물 5종 완성 |
| W-9.5 | 통합 테스트 · 발표 자료 · 시연 리허설 | 🟪 | ⏳ | W-9.1 ~ 9.4 | 2일 | 시연 시나리오 1회 끊김 없이 |

---

## 3. 각자 Claude 로 진행하는 법

### 3-1. 작업 시작 (매번)

```bash
cd ~/SSAFY/rendezvous            # 천익은 자기 PC 의 rendezvous 폴더
git switch master && git pull
git switch -c 00N-기능명          # 예: 003-schedule (spec 번호와 같게)
```

그다음 Claude Code 를 이 폴더에서 열고 아래처럼 시작한다.

```text
docs/WBS.md 의 W-5 를 시작할게. AGENTS.md 와 헌법(.specify/memory/constitution.md)을 따르고,
WBS 상태를 🔄 로 바꾼 뒤 spec-kit 순서(specify → clarify → plan → tasks → implement)로 진행해 줘.
```

### 3-2. spec 시작 문장 (복사해서 쓰기)

- **W-4 `002-friends` (🟩)**
  ```text
  /speckit-specify 회원끼리 친구를 맺고(요청 · 수락), 친구 중 즐겨찾기를 표시하고, 방장이 모임을 만들 때 친구 목록에서
  골라 초대한다. 초대받은 친구는 내 모임 · 알림 목록에서 초대를 보고 참여한다. 비회원 친구는 기존처럼 공유 링크로 초대한다.
  친구에게 보이는 정보는 닉네임뿐이고 내 장소 · 출발지는 보이지 않는다. 001-member 의 회원 · 권한(Actor) 구조를 따른다.
  ```
- **W-5 `003-schedule` (🟩)**
  ```text
  /speckit-specify docs/meeting-scheduling-spec.md 를 기능 명세로 옮긴다. 방장이 날짜 · 시간대 후보를 등록하고, 참여자는
  30분 칸으로 가능 시간을 고르고, 히트맵으로 겹치는 시간을 보고, 방장이 시간을 확정한 뒤 장소 추천으로 넘어간다.
  상윤 AI 코어 프로젝트(team9/allfiles)의 domain/meeting.py 겹침 계산 규칙을 참고한다.
  ```
- **W-6 `004-spring-ai` (🟦)**
  ```text
  /speckit-specify 직접 입력 목적 해석(GmsPurposeLlm, JDK HttpClient)을 Spring AI 2.0.2 ChatClient 로 바꾼다.
  동작(사전 → LLM → 친목 기준)과 결과는 그대로 두고, Client · Tool · Prompt 역할을 ai 패키지로 나누고 프롬프트는
  resources/prompts/*.st 파일로 분리한다. SSAFY 특화 모듈(Spring AI) 적용 근거로 쓴다.
  ```
- **W-7 `005-nl-conditions` (🟦)**
  ```text
  /speckit-specify 참여 설문 맨 아래 "더 하고 싶은 말"에 자유 문장을 쓰면 Spring AI Agent 가 Tool(getMeetingSchedule ·
  getMyConditions · searchStation · listPurposes)로 사실을 확인해 가능 시간 · 귀가 마감 · 이동 제한 · 교통 선호 · 제외 역으로
  바꿔 보여 주고, 사용자가 확인한 뒤 본인 조건에만 저장한다. 순위 · 점수는 LLM 이 바꾸지 않는다.
  설계는 docs/planning/기술스택_아키텍처_확정안.md 3장.
  ```
- **W-8 `006-departure-time` (🟩)**
  ```text
  /speckit-specify 참여자가 집 도착 마감 시각을 넣으면, 확정된 약속 시각 기준으로 사람별 "늦어도 출발할 시각"과
  "집 도착 예상"을 추천 카드와 모임 화면에 보여 준다. 확정된 모임은 내 모임에서 일정(날짜 · 시간 · 장소)으로 보인다.
  ```

### 3-3. 작업 끝 (매번)

1. 테스트: `cd backend && ./gradlew test --rerun` (DB 테스트를 위해 `docker compose up -d db` 먼저), `cd frontend && npm run build && node --test tests/*.test.js`
2. 이 문서의 상태를 ✅ / 👀 로, `docs/PROGRESS.md` · `docs/WORKLOG.md` 갱신 (AGENTS.md 규칙)
3. push → MR, 상대를 Reviewer 로. 기능이 끝난 MR 은 "Delete source branch" 체크

### 3-4. 겹치지 않게 하는 규칙

- **Flyway 번호 충돌 주의**: 둘이 동시에 새 마이그레이션을 만들면 번호가 겹친다. MR 올리기 직전에 `master` 를 받아 마지막 번호 다음으로 파일 이름을 맞춘다 (현재 마지막: V14). 이미 `master` 에 들어간 파일은 고치지 않는다.
- `MeetingService` · `MeetingView.vue` 는 둘 다 고칠 일이 많다. 큰 변경 전에 단톡방에 "W-x 로 MeetingView 고침" 한 줄.
- `docs/PROGRESS.md` · `docs/WORKLOG.md` 는 충돌이 잦다 — 자기 항목을 **맨 위에 새 줄로만** 추가하고 남의 줄은 고치지 않는다.

---

## 4. 의존 관계

```mermaid
flowchart LR
    W2["W-2 001-member ✅"] --> W4["W-4 002-friends 🟩"]
    W2 --> W5["W-5 003-schedule 🟩"]
    W2 --> W6["W-6 004-spring-ai 🟦"]
    W5 --> W7["W-7 005-nl-conditions 🟦"]
    W6 --> W7
    W5 --> W8["W-8 006-departure-time 🟩"]
    W5 --> W91["W-9.1 배포 🟩"]
    W7 --> W92["W-9.2 AI 자료 🟦"]
    W8 --> W93["W-9.3 유스케이스 · 화면 🟦"]
    W8 --> W94["W-9.4 간트 · README 🟩"]
    W91 & W92 & W93 & W94 --> W95["W-9.5 통합 · 발표 🟪"]
```

## 5. 담당별 요약

| 담당 | 완료 | 앞으로 |
| --- | --- | --- |
| 🟦 상윤 | W-1.1 ~ 1.4 · 1.6 · 1.8, W-2 전체 | W-6, W-7, W-9.2, W-9.3 |
| 🟩 천익 | W-0 전체, W-1.7 | W-3.2, W-4, W-5, W-8, W-9.1, W-9.4 |
| 🟪 공동 | W-1.5 | W-3.1, W-9.5 |

## 6. 일정 (가정 — 발표일 확정 후 날짜만 고친다)

```mermaid
gantt
    title 랑데부 일정 (가정)
    dateFormat YYYY-MM-DD
    axisFormat %m-%d

    section 완료
    W-0 MeetPoint 기반 🟩           :done, w0, 2026-11-18, 2026-12-10
    W-1 기획 · 협업 준비 🟦🟩         :done, w1, 2026-12-09, 2026-12-11
    W-2 001-member 🟦               :done, w2, 2026-12-10, 2026-12-12

    section 상윤 🟦
    W-6 004-spring-ai               :w6, 2026-12-12, 2d
    W-7 005-nl-conditions           :w7, after w6 w5, 4d
    W-9.2 AI 자료                   :w92, after w7, 1d
    W-9.3 유스케이스 · 화면 설계      :w93, after w8, 1d

    section 천익 🟩
    W-3.2 카카오 앱 정리             :w32, 2026-12-12, 1d
    W-5 003-schedule                :w5, 2026-12-12, 3d
    W-8 006-departure-time          :w8, after w5, 2d
    W-9.1 배포                      :w91, after w8, 2d
    W-4 002-friends                 :w4, after w91, 3d
    W-9.4 간트 · README              :w94, after w4, 1d

    section 공동 🟪
    W-3.1 헌법 합의                  :w31, 2026-12-12, 1d
    W-9.5 통합 · 발표 리허설          :crit, w95, after w92 w93 w91 w94, 2d
```
