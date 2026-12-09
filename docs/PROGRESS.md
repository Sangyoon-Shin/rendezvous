# 진행 현황 (PROGRESS)

> **처음 보는 사람·다른 PC·AI 도구(Codex, Claude)는 이 문서부터 읽는다.** 지금의 목표, 어디까지 됐는지, 진행 중인 작업, 다음 할 일을 한 장으로 둔다.
> 작업 단위가 끝날 때마다 이 문서를 고친다. 날짜별 자세한 기록은 [WORKLOG.md](WORKLOG.md), 결정 근거는 [stage1-decisions.md](stage1-decisions.md), 설계 기준은 [명세서 v2.5](MeetPoint_spec_v2.5.md), 수정 요구·개선 과정 전체는 [REVISION-HISTORY.md](REVISION-HISTORY.md).

마지막 갱신: 2026-12-04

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
| 5~7단계 시설·자연·복합 | △ 일부 앞당김 | 노래방·보드게임·실내 스포츠·스터디(D-58). 영화·산책·피크닉·복합 목적 없음 |

## 3. 지금 들어가 있는 기능 (요약)

- 목적 8개: 식사·술자리·카페·친목 / 노래방·놀거리·보드게임·방탈출·실내 스포츠·스터디 (D-58)
- 직접 입력 목적 (D-40): 사전 → 사전에 없으면 GMS(AI). 업종 테마(고깃집·와인바 등)와 검색어. 산책(공원·한강, D-47), 소개팅(조용한 곳, D-48), 회식(단체석, D-49·D-50) 테마
- 출발지: 역·장소·주소 검색 (D-25), 서울·경기·인천 (D-34·D-55)
- 순위: 큰 번화가는 제한 통과 후 목적별 상권 점수순, 동점은 최장 이동시간순(D-62). 가까운 곳은 기존 최장 이동시간순(D-38). 기본 제한 45분(D-52)
- 결과: 두 보기 "큰 번화가 위주 / 가까운 곳 위주" (D-38). 맨 위 지도·참여자별 경로·수단 그래프, 그 아래 장소별 카드: 이동 요약 · 목적과 맞는 정도(D-41) · 이 상권은(D-39) · 이곳을 선택하면 · 가볼 만한 곳(주소·전화·리뷰·길찾기, D-45) · 근처 검색(지도 번호, R-44) (D-53, D-60)
- 모임: 주최자가 참여자 추가(D-56), 링크 참여(선택), 투표·확정(D-54), 카카오톡 공유·길찾기·후보 빼고 다시·자동 갱신(D-57), 경로 공개 동의(D-35)와 공개 범위(D-59, D-61), 모임 목적 바꾸기
- 남용 방지: IP 당 요청 제한 — 추천 시작 시간당 8회(`RATE_LIMIT_RECOMMEND_PER_HOUR`), 출발지 검색 300, 모임 생성 20, 참여 60, 목적 해석 60, 근처 검색 120. 프록시 뒤 실제 IP(`FORWARD_HEADERS_STRATEGY`) (D-63). 카카오 일일 한도·작업당 예산(D-29·D-44)
- 화면: 밝고 깔끔한 톤(회색 배경·흰 카드·파랑·Pretendard, D-64), 다크 모드와 헤더 테마 버튼(자동·라이트·다크, D-65), 역 이름에서 "(지하)" 같은 구분용 꼬리 뗌(D-66)

## 4. 진행 중인 작업

> 커밋하지 않은 작업이 있으면 여기에 적는다. 다른 PC에서 이어받을 때 이 칸을 먼저 본다.

- 12-04 D-67 (상용 API 결과 제거·데이터 출처·공개 사본 스크립트) 작업 중 — 아래 "공개 포트폴리오 저장소". D-66 까지 커밋함. 다음 화면 작업: 역·상권 이름이 다를 때 설명(점검 C-10, "을지로4가" 카드에 "을지로3가역 일대").
- **D-50 회식 = 넓은 식당 수 (행정안전부 일반음식점 인허가)** — 코드는 커밋됨(`fetch_restaurants.py`, `restaurant_size.py`, 적재·설명 문구). 남은 것:
  1. 원본 받기 `python -m pipeline.places.fetch_restaurants [seoul gyeonggi incheon]` (공공데이터포털 "행정안전부_식품_일반음식점 조회서비스" 활용 승인된 `DATA_GO_KR_SERVICE_KEY`, 약 2,950회, 504 가 잦아 끊기면 다시 실행하면 이어 받음). 11-27 기준 서울·인천 완료, 경기 진행 중 (원본은 `data/raw/localdata/`, git 제외)
  2. 업태 분포 확인 후 `python -m pipeline.places.restaurant_size` → `data/build/group_counts.json` (git 에 올림) → `load_stage1`
  3. 홍대입구+잠실 회식 결과를 D-49(충무로·신림·종로3가)와 비교, D-50/R-49 문서
- 11-27 두 PC 작업 병합(D-61). 다른 PC 의 로컬 DB 는 `bash scripts/setup.sh --reset-db` 로 다시 만들어야 한다.

## 5. 다음 할 일 (우선순위)

> 2026-12-02 전체 점검 결과: [evaluation/project-audit-2026-12-02.md](evaluation/project-audit-2026-12-02.md) (배포 설정 없음, 역 이름 "(지하)" 노출 등. 추천 API 사람별 제한은 12-03 D-63 으로 해결)

1. **배포** — 다른 사람이 휴대폰으로 쓰려면 실제 주소 필요. 그 주소를 카카오 콘솔 [JavaScript SDK 도메인]·[제품 링크 관리 > 웹 도메인]에 추가
2. **§22.9 선택 의향 평가** — 실제 모임 10곳 이상, 결과 보고 (1단계 완료 기준)
3. **팀 검토** — D-34~D-62 의 [가설] 값과 명세서 변경(10.0 예외, 3.5 카드, 7.2 표, 22.9 범위)
4. 직접 입력 사전과 여가 목적(D-58) 정리: "노래방" 같은 말을 여가 목적으로 보낼지 테마로 둘지 (지금은 둘 다 있음)
5. 한도가 부족할 때 추정 모드로 대신 보여 줄지 결정 (지금은 "내일 다시" 안내만)
6. 점검 남은 것: 역·상권 이름 설명(C-10), 카드 길이(C-11), 평가 기준 결과(baseline) 재생성, 화면 컴포넌트 테스트(D-13), 약속 시간 정하기(E-15)
7. 전체 프론트 디자인 (AGENTS.md "사용자와 정한 작업 방식"의 7단계, 기능 마무리 뒤. 톤은 D-64·D-65 로 먼저 바꿈)
8. 나중 단계: 밀집 지점이 둘인 역과 출구 번호 안내, 버스로만 가는 후보, 영화·피크닉·복합 목적, 3단계 정책 엔진

## 공개 포트폴리오 저장소

- GitHub [qkrcjsdlr10/Meet-Point](https://github.com/qkrcjsdlr10/Meet-Point) (브랜치 `main`). 작업 저장소는 여전히 SSAFY GitLab `origin`.
- 공개 사본은 **`python3 tools/git/export_public.py ../meetpoint-public`** 로만 만든다 (D-67): 커밋 기록 없이 HEAD 상태, `secrets.enc`·시안 사진 제외, MIT LICENSE, `.gitignore`·커밋 검사에 `secrets.enc`, 끝에 비밀값·개인정보·카카오 표식 검사. 그다음 `meetpoint-public/` 에서 커밋(작성자 GitHub noreply)하고 push.
- 12-04 첫 공개본(`b68f050`)에 카카오 좌표·경로 시간이 들어 있었다는 검토가 있어, D-67 로 고친 뒤 공개 커밋을 새로 만들어 덮어쓴다(사용자 확인 후).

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
