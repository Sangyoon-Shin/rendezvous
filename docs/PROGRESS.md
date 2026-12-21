# 진행 현황 (PROGRESS)

> **처음 보는 사람·다른 PC·AI 도구(Codex, Claude)는 이 문서부터 읽는다.** 지금의 목표, 어디까지 됐는지, 진행 중인 작업, 다음 할 일을 한 장으로 둔다.
> 작업 단위가 끝날 때마다 이 문서를 고친다. 날짜별 자세한 기록은 [WORKLOG.md](WORKLOG.md), 결정 근거는 [stage1-decisions.md](stage1-decisions.md), 설계 기준은 [명세서 v2.5](MeetPoint_spec_v2.5.md), 수정 요구·개선 과정 전체는 [REVISION-HISTORY.md](REVISION-HISTORY.md).

마지막 갱신: 2026-12-21

---

## 1. 목표

- **지금 단계:** 명세서 v2.5 **1단계 "선택 가능성 프로토타입"** — 일행이 이 서비스가 고른 후보로 실제 모임을 잡을지 확인한다 (명세서 21.2).
- **1단계 완료 기준:** §22.9 선택 의향 평가 1회 실시·결과 보고, 지도상 중간 역(비교 버전 A)과 비교, 22.6d 이점 문구 테스트 통과, baseline 저장.
- **범위:** 서울·경기·인천 (D-34·D-55), 대중교통(카카오 실경로), 목적 8개 + 직접 입력 목적(D-40).

## 2. 단계별 현황

| 단계 (명세서 21.2) | 상태 | 비고 |
|---|---|---|
| Phase 0 기술 검증 | ✅ | [phase0/README.md](phase0/README.md) |
| 1단계 프로토타입 | △ **구현 완료, 평가 전** | 22.9 실제 사용자 평가가 남음 (배포 필요). baseline 파일은 `s3` 그대로 |
| 2단계 실제 교통 | △ 대부분 | 선호 경로·비동기·호출 예산 완료. 버스 정류장 후보는 미구현 |
| 3단계 정책 엔진 구조 | ❌ | 목적이 코드(enum)에 있음, 격자 상권 분석 대신 역 반경 500m |
| 4단계 사용자 서비스 | △ 기능 완료 | 모임·링크·토큰·투표·공유. "3명이 각자 기기로" 확인은 배포 후 |
| 5~7단계 시설·자연·복합 | △ 일부 앞당김 | 노래방·보드게임·실내 스포츠·스터디(D-58). 산책 코스 4곳 시범 적용(D-70). 영화·피크닉·복합 목적 없음 |

## 3. 지금 들어가 있는 기능 (요약)

- 목적 8개: 식사·술자리·카페·친목 / 노래방·놀거리·보드게임·방탈출·실내 스포츠·스터디 (D-58)
- 직접 입력 목적 (D-40·D-69): `기타`를 고르면 입력할 수 있다. 사전 → 사전에 없으면 GMS(AI) → 친목 기준. 산책(공원·한강, D-47), 소개팅(조용한 곳, D-48), 회식(단체석, D-49·D-50) 등 테마와 검색어를 해석한다.
- 산책 추천(D-70): 공개 안내 코스 4곳의 만남 지점까지 이동 제한을 확인하고, 사람별 최장 시간이 가장 짧은 후보보다 15분 이내인 코스끼리 점수순으로 비교한다. 결과는 만남 지점·코스 거리·예상 산책 시간을 보여 준다.
- 참여자 상세 경로(D-71): 빠른 추천과 초대 링크 모임에서 참여자 행을 누르면 교통수단·구간 시간·제공된 노선명과 승하차 지점을 펼친다. 모임 공개 범위는 기존 규칙을 적용한다.
- 출발지: 역·장소·주소 검색 (D-25), 서울·경기·인천 (D-34·D-55)
- 순위: 큰 번화가는 제한 통과 후 목적별 상권 점수순, 동점은 최장 이동시간순(D-62). 가까운 곳은 기존 최장 이동시간순(D-38). 기본 제한 45분(D-52)
- 통합 추천(s7, D-86) 최대 5곳을 처음부터 모두 보여 주고, 세로 카드를 좌우로 넘겨 본다(앞 카드 = 지도 후보). 균형 후보가 비어 있으면 기존 추천 목록을 사용한다.
- 추천 결과(D-86). 맨 위 지도·참여자별 경로·수단 그래프, 그 아래 장소별 카드: 이동 요약 · 목적과 맞는 정도(D-41) · 이 상권은(D-39) · 이곳을 선택하면 · 가볼 만한 곳(주소·전화·리뷰·길찾기, D-45) · 근처 검색(지도 번호, R-44) (D-53, D-60)
- 모임: 주최자가 참여자 추가(D-56), 링크 참여(선택), 투표·확정(D-54), 카카오톡 공유·길찾기·후보 빼고 다시·자동 갱신(D-57), 경로 공개 동의(D-35)와 공개 범위(D-59, D-61), 모임 목적 바꾸기
- 남용 방지: IP 당 요청 제한 — 추천 시작 시간당 8회(`RATE_LIMIT_RECOMMEND_PER_HOUR`), 출발지 검색 300, 모임 생성 20, 참여 60, 목적 해석 60, 근처 검색 120. 프록시 뒤 실제 IP(`FORWARD_HEADERS_STRATEGY`) (D-63). 카카오 일일 한도·작업당 예산(D-29·D-44)
- 화면: 밝고 깔끔한 톤(회색 배경·흰 카드·파랑·Pretendard, D-64), 다크 모드와 헤더 테마 버튼(자동·라이트·다크, D-65), 역 이름에서 "(지하)" 같은 구분용 꼬리 뗌(D-66)
- 홈 첫 화면에서 빠른 추천·모임 초대와 출발지별 이동시간을 담은 약도를 보여 준다. 모바일에서는 모임 초대를 보조 링크로, 지도 위 설명을 한 줄로 표시한다.

## 4. 진행 중인 작업

- 12-21 **추천 결과 개선** (브랜치 `fix/balanced-slots`, 커밋 5개, push 완료, MR !25 머지 대기): 카드 5곳 세로 카드 좌우 슬라이드(D-86 수정) · 균형 추천 3~5번째 목적 50점 하한과 종합 점수 5점 차이 조건 · 공평성 가중치 50 · 25 · 25 · 한 명이라도 5분 미만 이동하면 제외(D-85 보정). 백엔드 254 · 프론트 25 통과, 추정 모드 확인. **남은 것**: 실제 카카오 경로 확인(12-21 카카오 한도 소진), MR 머지. 요구사항 R-60 ~ R-68 · 수정 이력 25 ~ 28 정리. 보류(사용자 결정): 종각 같은 사무실 동네 점수 낮추기, 영등포 등 쪼개진 상권 합치기.
- 12-21 균형 추천(007-balanced) — ✅ MR !24 머지. [결과](../specs/007-balanced/results.md)

> 커밋하지 않은 작업이 있으면 여기에 적는다. 다른 PC에서 이어받을 때 이 칸을 먼저 본다.

- 12-21 **제출 산출물 `artifact/`** (🟩, 브랜치 `docs/artifacts`, MR 전): `schema.sql`(V1~V19 최종 스키마, 로컬 DB 와 pg_dump 비교 일치) · `ERD.md` · `ClassDiagram.md`(Mermaid) · `API.md`(`tools/docs/gen_api_doc.py` 로 생성) · `UseCase.md` · `Requirements.md` · `Screens.md`(화면정의서, 캡처 `screens/` 19장) · `WBS.md`(제출용, 커밋 날짜 기준). 실제 구현(PostgreSQL) 기준, 이름 "랑데부". 남은 것: GitLab 에서 그림 확인 · PPT · 시연 영상.
- 12-21 **천익 디자인안 골라 가져오기** (브랜치 `chore/cheonik-picks`, 🟩, MR): OpenAI 키 설정(`OPENAI_API_KEY` · `OPENAI_API_BASE_URL` 이 있으면 GMS 대신, GMS 토큰 소진), 새 화면 맨 위부터, 빠른 추천 제목, 폰 위 바 `?` → 사용법, 사용법 FAQ 3개. 백엔드 245 · 프론트 20 통과. 남은 것: 병합, 빠른 추천 위 메뉴 위치 상의.
- 12-19 **W-9.6 3차 (브랜치 `design/sangyoon`, 🟦, push 완료 · MR 예정)**: 2차 병합(`e13d2ba`, 태그 `design-base`) 뒤 천익(`design/cheonik`)과 각자 확장 → 상윤 버전을 MR 로 올리고, 천익 브랜치에서 `410ad4d`(새 화면 맨 위 · 뒤로 가면 위치 유지) · `70a0083`/`4553624`(폰 상단 물음표 버튼) · `572b72d`(빠른 추천 제목)을 골라 가져온 뒤 그 브랜치를 지우기로 함. 3차 내용: 홈 첫 화면 꽉 채우기(가장자리 투명 지도 + 출발역에서 뻗는 경로 + 랑이), 사용법 `/guide` 분리, 랑이 파스텔, 핵심 버튼 베리 그라데이션, 알약 글자 버튼 · danger, 복사 칸, 경로 여러 명 토글 + 카카오맵식 세로 줄(`RouteTimeline`), 상권 소개글 LLM(`AreaStoryWriter`, `/api/areas/{id}/story`, 역 · 목적마다 서버 메모리 캐시, 실패하면 원문) + 해시태그, uiverse 점 원 로더(`DotSpinner`), 가게 분류 굵게, 친구 더미 `tools/dev/demo_friends.py`. 백엔드 245 · 프론트 20 통과. 웹이 기준, 폰은 반응형만.
- 12-19 **W-9.6 2차 디자인 개편 (ufree.kr 참고)** (로컬 브랜치 `design/ufree-style`, 🟦, push 안 함 — 상윤 확인 뒤): 캐릭터 "랑이"(지도 핀 몸통, 찾는 중 · 결과 · 달력 · 지도 들기), 선 아이콘(`RdvIcon`)으로 이모지 전부 교체, 홈(사람마다 다른 색 경로가 모이는 지도 · 이렇게 써요 · 자주 묻는 질문), 모임 만들기(달력 끌어 고르기 · 추가 설정 · "다음"이 빈 칸 안내 · 이름 창 · 폭죽), 참여 두 단계 창(출발역 · 노선 배지 → 이름 · 이동), 가능 시간 사각형 드래그, 지도 사람마다 한 색 선 + 가운데 랑이, 가게 사진(`/api/locations/place-photo`, 카카오 이미지 검색, 저장 안 함). 고친 것: Tailwind `container` · `grid` 클래스 충돌, `/meetings/new` 가 좁은 폭(`/me` 접두사) 적용. 백엔드 242 · 프론트 20 통과, 폰 · 웹 화면 캡처 확인. 남은 것: 형과 MeetingView 구조 합의 뒤 MR, 가게 사진 출처 표시 · 약관 확인, 폰(실기기) 드래그 확인.
- 12-17 **W-4 `002-friends` 친구 · 그룹 · 자주 만난 친구** (브랜치 `002-friends`, 🟦, 👀): 친구 코드로 요청 · 수락, 그룹(나만 봄, 한 친구 여러 그룹), 올해 함께 확정된 모임 수 순위(나만 봄), 방장이 친구 · 그룹 초대 → 친구의 내 모임에 "초대받음" (D-84, V18, [spec](../specs/002-friends/spec.md)). 화면은 지금 구조로 `/me/friends` · 모임 주최자 칸 "친구 초대" — 모바일 디자인(W-9.6) 합의되면 옮긴다. 백엔드 236 · 프론트 20 통과. 남은 것: MR, 브라우저 화면 확인.
- 12-17 **W-9.6 모바일 디자인 제안** (브랜치 `design/mobile-tailwind`, 🟦, 천익 합의 대기): `frontend/DESIGN.md` — 무채색 버튼 · 입력, 색은 로고(베리 그라데이션 손글씨 Rendezvous) · 지도 · AI 표시에만, 하단 탭 · 시작 화면 2초 · 지도 3단 시트 · 가게 묶음 원. 프로토타입 · 워드마크 시안은 claude.ai 페이지(링크는 단톡방).
- 12-15 **W-7.2 "더 하고 싶은 말" 2단계** (✅ 병합 `b0a4691` 12-15 19:37): 가능 시간 · 귀가 마감을 말로 — 시간 문맥(오늘 · 요일 붙은 후보 · 내 응답 · 귀가)을 프롬프트에 넣고, 서버가 후보 날짜 · 30분 안쪽 맞춤 · 말한 날짜만 덮어쓰기로 검증해 W-5 `saveAvailability` · W-8 `saveHomeBy` 로 저장 (D-83, [spec](../specs/005-nl-conditions-2/spec.md), `docs/AI.md` 2-5). 평가 세트 51사례 × 2회 100%(1단계 32사례 98.4 → 100%, 모델 호출 1.31 그대로), 시간 문장은 모델 호출 1회 · Tool 0. W-5 `ScheduleRepository.availability` 가 응답 안 한 참여자에서 예외 → 고침(`eeed9ab`, 천익에게 알림). 백엔드 232 · 프론트 20 통과. 남은 것: 브라우저 화면 확인(미확인), W-9.2 캡처.
- 12-11 **W-7.3 AI 효율 · 평가 세트** (브랜치 `chore/ai-eval-efficiency`, 🟦): 평가 세트 `tools/ai-eval/`(W-7 32 · W-6 14사례), 실행 기록에 모델 호출 수 · 중복 Tool 호출. W-7 지금 조건을 문맥으로, `searchStations` 한 번에, temperature 0, 답 전 점검 → 모델 호출 -44%, p50 2.7 → 1.7초, 정답률 96.9 → 98.4% (D-78, `docs/AI.md` 2-6 — W-5 plan 결정 번호는 D-79 부터). 백엔드 195 통과. MR 대기.
- 12-15 **W-8 `006-departure-time`** (브랜치 `006-departure-time`, 🟩, 🔄): spec 작성 — [specs/006-departure-time/spec.md](../specs/006-departure-time/spec.md). 사용자 결정: 마감 못 지키는 후보는 표시만, 집 = 출발지, 귀가 마감 시각까지 참여자 모두 공개. master 머지 완료(✅ `118d1f6` 12-15, MR !12): V17 귀가 마감, `departure` 패키지(계산 · 이동 시간 · API), 모임 화면 출발 · 귀가 칸, 추천 카드 표시, 내 모임 세 묶음, D-81 · D-82. 백엔드 221 · 프론트 20 통과. 미확인: 추천 카드 표시 브라우저 확인 · 휴대폰.
- 12-15 **W-5 `003-schedule` 구현** (브랜치 `003-schedule`, 🟩, 커밋 `4979754`, ✅ MR !11 머지 `d76a4f5` 12-15 15:44): tasks T001 ~ T030. 서버 `schedule` 패키지(V16, 순수 계산 `ScheduleCalculator`, API 6개, 추천은 시간 확정 뒤에만), 화면 `components/schedule/*`(모임 만들기 방식 선택, 모임 화면 시간 칸 · 히트맵 · 확정, 맨 위 약속 요약, 내 모임 날짜). 백엔드 208 · 프론트 16 통과. D-79 · D-80. 다음: MR → W-8 `006-departure-time`(확정 시간 기준 출발 · 귀가 시각, `ScheduleService.stateOf` 로 읽음). 12-15 사용자 요청으로 가능 시간 입력 · 방장 확정 범위를 드래그로 바꿈(하루 구간 6개). 남은 확인: 방장이 정하기 화면 · 휴대폰 손가락 드래그 · 1분 시연.
- 12-11 **W-5 `003-schedule`** (브랜치 `003-schedule`, 🟩): spec 작성 — [specs/003-schedule/spec.md](../specs/003-schedule/spec.md). 사용자 결정: 방장이 모임마다 "참여자와 함께 정하기(기본) / 방장이 정하기"를 고른다, 함께 정하기는 방장이 후보 날짜만 고르고 참여자가 날짜별 가능 시간 구간(종일 · 안 됨 · 구간 1~3개)을 넣는다, 겹침은 30분 칸 히트맵, 방장이 시작~끝으로 확정해야 장소 추천. spec MR !9. plan 완료 — [plan.md](../specs/003-schedule/plan.md) · research R1~R12 · data-model(V16, 새 테이블 없이 meeting 6칸 · participant 4칸) · contracts · quickstart. 다음: tasks → 구현. 열린 점: 상윤 원본 `domain/meeting.py` 겹침 규칙 확인(MR !9 리뷰), 결정 기록은 D-79 · D-80.
- 12-11 **W-7 1단계 `005-nl-conditions`** (브랜치 `005-nl-conditions`, `004-spring-ai` 위, 🟦): "더 하고 싶은 말" Agent — 참여자 글 → Tool 3개(getMyConditions · searchStation · listPurposes) → 미리보기 → 확인 저장, 제외 역 · 목적은 방장 제안(V15 `participant_suggestion`). 모델 gpt-6-luna(sol 은 GMS 에서 Tool 불가, D-77). 백엔드 192 · 실제 GMS 예문 10개 기대대로, `docs/AI.md` 2절. 남은 것: W-6 병합 뒤 master 받아 MR, 브라우저 화면 확인(미확인), 2단계(가능 시간 · 귀가 마감)는 W-5 · W-8 뒤. V15 번호가 천익 W-5 마이그레이션과 겹치지 않는지 병합 전 확인.
- 12-11 **W-6 `004-spring-ai`** (브랜치 `004-spring-ai`, 🟦): 직접 입력 목적 해석을 Spring AI 2.0.2 ChatClient + `listPurposes` Tool + `prompts/purpose-classify.st` 로 교체(D-76). 백엔드 178 통과, 실제 GMS 3건 · Tool 호출 확인, `docs/AI.md` 시작. MR 리뷰 대기. 다음(🟦): W-7 `005-nl-conditions` (W-5 완료 뒤).
- 12-11 **001-member 구현 완료** (브랜치 `001-member`, US1~US6): 카카오 로그인 · 방장 회원 필수 · 참여 로그인/비회원 선택 · 내 장소 · 내 모임 · 탈퇴. Flyway V13 · V14. 백엔드 172 · 프론트 12 테스트 통과, 실제 카카오 로그인 확인. MR 1(US1~US3)은 `master` 에 병합됨, US4~US6 은 `master` 를 받아 합친 뒤 MR 2 로 올림. 남은 것: secrets.enc 갱신(KAKAO_CLIENT_SECRET, 사람이 lock), 카카오 앱 이름 → 랑데부, Admin 키 넣으면 탈퇴 시 연결 끊기 실제 확인.
- 12-11 **001-member 1차 병합** (`master` `6ea28b4`): MVP US1~US3(카카오 로그인 · 방장 회원 필수 · 링크 참여 로그인/비회원 선택) 구현·병합. 12-10 실제 카카오 계정 로그인 확인. tasks 57개 중 36개 완료, **남은 21개**: T015(LogSanitizer 보강), US4 내 장소(T038~T043), US5 내 모임(T044~T046), US6 내 정보·탈퇴(T047~T050), 마무리(T051~T057). 자세한 것은 [specs/001-member/tasks.md](../specs/001-member/tasks.md) "구현 메모".
- 12-10 **랑데부 시작 준비** (`master` 병합 `8e79658`): spec-kit 초기화, 헌법 초안, `docs/planning/` 기획 문서. 팀 합의 후 헌법 1.0.0 → spec `001-member`(회원 · 내 장소) · `002-friends`(친구 · 초대) · `003-schedule`(가능 시간) · `004-spring-ai` · `005-nl-conditions`("더 하고 싶은 말") · `006-departure-time` 순서 ([기술스택_아키텍처_확정안 4-1](planning/기술스택_아키텍처_확정안.md)).

- 12-11 **MeetPoint 미커밋 작업 이전** (브랜치 `chore/meetpoint-carryover`): MeetPoint 저장소에 남아 있던 "이동시간 위주" 이름 변경과 [시간 조율 구현 명세 초안](meeting-scheduling-spec.md)을 옮겼다. 명세 초안은 팀 검토 후 `003-schedule` spec 의 입력으로 쓴다. [AI-COMPETITION-PLAN.md](AI-COMPETITION-PLAN.md)는 MeetPoint 때처럼 git 에서 제외(`.git/info/exclude`)해 로컬에만 있다.
- 12-09 D-68 공개 사본 정리 — 작업 저장소 커밋·GitLab push 끝(`6ccc064`). 같은 날 `secrets.enc` 암호를 바꿔 다시 묶음(새 PC 에서 `unlock` 할 때 새 암호).
- 12-04 D-67 (상용 API 결과 제거·데이터 출처·공개 사본 스크립트) 작업 중 — 아래 "공개 포트폴리오 저장소". D-66 까지 커밋함. 다음 화면 작업: 역·상권 이름이 다를 때 설명(점검 C-10, "을지로4가" 카드에 "을지로3가역 일대").
- **D-50 회식 = 넓은 식당 수 (행정안전부 일반음식점 인허가)** — 코드는 커밋됨(`fetch_restaurants.py`, `restaurant_size.py`, 적재·설명 문구). 남은 것:
  1. 원본 받기 `python -m pipeline.places.fetch_restaurants [seoul gyeonggi incheon]` (공공데이터포털 "행정안전부_식품_일반음식점 조회서비스" 활용 승인된 `DATA_GO_KR_SERVICE_KEY`, 약 2,950회, 504 가 잦아 끊기면 다시 실행하면 이어 받음). 11-27 기준 서울·인천 완료, 경기 진행 중 (원본은 `data/raw/localdata/`, git 제외)
  2. 업태 분포 확인 후 `python -m pipeline.places.restaurant_size` → `data/build/group_counts.json` (git 에 올림) → `load_stage1`
  3. 홍대입구+잠실 회식 결과를 D-49(충무로·신림·종로3가)와 비교, D-50/R-49 문서
- 11-27 두 PC 작업 병합(D-61). 다른 PC 의 로컬 DB 는 `bash scripts/setup.sh --reset-db` 로 다시 만들어야 한다.

## 5. 다음 할 일 (우선순위)

- 균형 추천의 카카오 실경로 및 3곳·5곳 사용자 선택 비교.

> **경진대회 AI 구현 준비 (12-09):** 해야 할 일은 [AI-COMPETITION-PLAN.md](AI-COMPETITION-PLAN.md). 먼저 기본 기능 명세서·모듈 3가지 자료 확인(사용자), 그다음 자연어 조건 입력(B-1)·AI 테마 데이터 구성(B-2)·증빙·발표자료.

> 2026-12-02 전체 점검 결과: [evaluation/project-audit-2026-12-02.md](evaluation/project-audit-2026-12-02.md) (배포 설정 없음, 역 이름 "(지하)" 노출 등. 추천 API 사람별 제한은 12-03 D-63 으로 해결)

1. **배포** — 다른 사람이 휴대폰으로 쓰려면 실제 주소 필요. 그 주소를 카카오 콘솔 [JavaScript SDK 도메인]·[제품 링크 관리 > 웹 도메인]에 추가
2. **§22.9 선택 의향 평가** — 실제 모임 10곳 이상, 결과 보고 (1단계 완료 기준)
3. **팀 검토** — D-34~D-62 의 [가설] 값과 명세서 변경(10.0 예외, 3.5 카드, 7.2 표, 22.9 범위)
4. 직접 입력 사전과 여가 목적(D-58) 정리: "노래방" 같은 말을 여가 목적으로 보낼지 테마로 둘지 (지금은 둘 다 있음)
5. 한도가 부족할 때 추정 모드로 대신 보여 줄지 결정 (지금은 "내일 다시" 안내만)
6. 점검 남은 것: 역·상권 이름 설명(C-10), 카드 길이(C-11), 평가 기준 결과(baseline) 재생성, 화면 컴포넌트 테스트(D-13), 약속 시간 정하기(E-15, [구현 명세 초안](meeting-scheduling-spec.md))
7. 전체 프론트 디자인 (AGENTS.md "사용자와 정한 작업 방식"의 7단계, 기능 마무리 뒤. 톤은 D-64·D-65 로 먼저 바꿈)
   - 12-10 홈 첫 화면을 개선했다. 후보 요약·투표 노출, 모바일 출발지 입력 단순화, 모임 생성 후 초대 안내 개선이 남았다. 확인 범위와 근거는 [WORKLOG.md](WORKLOG.md#2026-12-10).
8. 나중 단계: 밀집 지점이 둘인 역과 출구 번호 안내, 버스로만 가는 후보, 영화·피크닉·복합 목적, 3단계 정책 엔진

## 공개 포트폴리오 저장소

- GitHub [qkrcjsdlr10/Meet-Point](https://github.com/qkrcjsdlr10/Meet-Point) (브랜치 `main`). 작업 저장소는 여전히 SSAFY GitLab `origin`.
- 공개 사본은 **`python3 tools/git/export_public.py ../meetpoint-public`** 로만 만든다 (D-67): 커밋 기록 없이 HEAD 상태, `secrets.enc`·시안 사진 제외, MIT LICENSE, `.gitignore`·커밋 검사에 `secrets.enc`, 끝에 비밀값·개인정보·카카오 표식 검사. 그다음 `meetpoint-public/` 에서 커밋(작성자 GitHub noreply)하고 push.
- 12-04 첫 공개본(`b68f050`)에 카카오 좌표·경로 시간이 들어 있었다는 검토가 있어 D-67 로 고쳤다.
- 12-09: 이전 공개 커밋을 남기지 않으려고 저장소를 지우고 같은 이름으로 다시 만들었다(사용자 선택). 같은 날 실명도 빼려고 한 번 더 다시 만들었다. 지금 공개본은 커밋 1개 `f1b7ac7`(D-67·D-68 반영, LICENSE 저작권자 GitHub 아이디). 다음 공개부터는 사본을 다시 만들고 새 커밋을 얹어 push 한다.
- 12-09 D-68: 공개 사본에서 교육과정 이름과 GMS 기본 주소를 뺀다(`strip_course_marks`, 검사에 이름 대소문자 무관 검사). 공개 사본에 쓰는 문서에는 그 이름을 적지 않는다(검사에 걸림).

## 6. 사용자·팀 확인이 필요한 것

- 카카오·TMAP 결과 저장·캐싱 약관 (명세서 17.4)
- D-59: 다른 참여자에게 **탑승 정류장**이 공개됨 (집 좌표는 비공개) — 팀 개인정보 기준과 맞는지
- GMS 사용 한도·약관
- 테스트 모임 10곳 이상 모집

## 7. 새 PC에서 시작하기

```bash
git pull                      # 브랜치 master
bash scripts/setup.sh         # Windows 는 Git Bash 에서. 키 암호를 한 번 입력
```

`scripts/setup.sh` 가 하는 일 (여러 번 실행해도 됨):
1. 커밋 전 비밀값 검사 훅 켜기 (`git config core.hooksPath .githooks`)
2. **키**: `.env`·`backend/.env`·`frontend/.env.local` 이 없으면 `secrets.enc` 를 풂(`bash scripts/secrets.sh unlock`, 암호 입력). `secrets.enc` 가 없는 저장소(공개 사본)면 `.env.example` 을 복사 — 키 없이도 `TRANSIT_PROVIDER=estimate` 로 추정 추천 가능
3. **DB**: `docker compose up -d db` (macOS 는 `brew install colima docker docker-compose` → `colima start`)
4. **마이그레이션**: 백엔드를 `--migrate-only` 로 한 번 띄워 Flyway V1~V12 적용. 예전 번호로 만든 DB 면 `--reset-db` 로 다시 (모임·추천 기록 지워짐, D-61)
5. **데이터**: `data/build/*.json`(git 에 있음) → `python -m pipeline.db.load_stage1`. 원천부터 다시 만들려면 [README 지하철 그래프·상가 지표 절](../README.md)
6. **프론트 패키지**: `npm install`

그다음 서버: `cd backend && ./gradlew bootRun --args='--spring.profiles.active=local'`, `cd frontend && npm run dev` → http://localhost:5173

> 다른 Vite 프로젝트가 같은 5173 포트를 쓰고 있으면 `localhost:5173` 이 그쪽 화면으로 열릴 수 있다(IPv4·IPv6 를 나눠 잡음, 12-04 확인). 그 서버를 끄고 다시 연다. 백엔드 CORS 가 `http://localhost:5173` 만 허용해서 `127.0.0.1:5173` 으로 열면 API 가 막힌다.

## 8. 테스트

```bash
cd backend && ./gradlew test                                   # 백엔드 (DB 테스트는 로컬 DB 있을 때)
python -m unittest discover -s pipeline -t .                   # 파이프라인 (프로젝트 루트에서)
cd frontend && npm run build && node --test tests/*.test.js    # 프론트
```

마지막 확인 (2026-12-04): 백엔드 150 통과 · 파이프라인 67 통과(1 건너뜀) · 프론트 빌드·테스트 9.
