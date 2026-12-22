# 랑데부 (Rendezvous)

친구들과 **딱 중간에서** 만나기. 여러 사람의 출발지와 이동 조건(최대 이동시간 · 환승 · 도보), 모임 목적을 함께 따져
모두에게 공평한 만남 장소와 시간을 추천하고, 링크 하나로 참여 · 투표 · 확정까지 끝내는 서비스.

- **서비스 주소:** https://rdv-ssafy.duckdns.org
- **팀:** SSAFY 16기 8조 · 박천익 · 신상윤
- 저장소와 패키지 이름(`meetpoint`)은 개발 초기 가칭을 그대로 쓴다. 서비스 이름은 **랑데부**다.

## 제출 산출물 (`artifact/`)

| 산출물 | 파일 |
|---|---|
| 요구사항 정의서 | [artifact/Requirements.md](artifact/Requirements.md) |
| UseCase Diagram | [artifact/UseCase.md](artifact/UseCase.md) |
| WBS | [artifact/WBS.md](artifact/WBS.md) |
| ERD | [artifact/ERD.md](artifact/ERD.md) · [artifact/schema.sql](artifact/schema.sql) |
| API 설계서 | [artifact/API.md](artifact/API.md) |
| Class Diagram | [artifact/ClassDiagram.md](artifact/ClassDiagram.md) |
| 화면 정의서 | [artifact/Screens.md](artifact/Screens.md) (캡처: `artifact/screens/`) |
| 발표 자료 | `artifact/랑데부_08조_발표.pptx` |
| 시연영상 시나리오 | [artifact/시연영상_시나리오.md](artifact/시연영상_시나리오.md) |

## 개발 문서

- 개발 기준 문서: [docs/MeetPoint_spec_v2.5.md](docs/MeetPoint_spec_v2.5.md) (최상위 기준), 모임 일정: [docs/meeting-scheduling-spec.md](docs/meeting-scheduling-spec.md)
- 결정 기록(D-번호)·확인 필요 항목: [docs/stage1-decisions.md](docs/stage1-decisions.md)
- 아키텍처 (구조와 설계 이유): [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)
- 기술 명세서 (선택한 기술·버전·이유): [docs/tech-stack.md](docs/tech-stack.md), AI 기능: [docs/AI.md](docs/AI.md)
- 배포 (AWS EC2 · Docker Compose · GitLab CI): [docs/DEPLOY.md](docs/DEPLOY.md)
- 기술 선택(후보·선택 이유)과 사용자 요구사항 처리 결과: [docs/REQUIREMENTS.md](docs/REQUIREMENTS.md)
- 다시 요구한 요구사항의 해결 기록 (원인·해결·검증): [docs/REQUIREMENT-FOLLOWUPS.md](docs/REQUIREMENT-FOLLOWUPS.md)
- 진행 현황: [docs/PROGRESS.md](docs/PROGRESS.md), 작업 기록 (최신순): [docs/WORKLOG.md](docs/WORKLOG.md)
- Phase 0 기술 검증 기록: [docs/phase0/README.md](docs/phase0/README.md) (검증 스크립트: `tools/phase0/`)
- 이전 명세서: `docs/archive/`

## 현재 상태

기능 구현과 배포가 끝났다 (2026-12-21, https://rdv-ssafy.duckdns.org). master 에 병합하면 GitLab CI 가 테스트 뒤 자동 배포한다.
범위는 서울·경기·인천 역 638곳, 대중교통. 남은 것은 실제 사용자 평가(명세서 §22.9)다. 진행 상황은 [docs/PROGRESS.md](docs/PROGRESS.md).

**들어가 있는 기능**

- **회원:** 카카오 로그인(방장), MY(닉네임 · 프로필 사진 · 탈퇴), 내 모임, 자주 가는 출발지(내 장소). 링크로 들어온 사람은 로그인 없이 참여할 수 있고, 나중에 로그인하면 그 참여를 계정에 잇는다.
- **친구 · 그룹:** 친구 코드로 친구 맺기, 즐겨찾기, 그룹으로 묶어 모임에 바로 초대.
- **모임:** 목적과 후보 날짜(최대 14일)로 모임 만들기 → 초대 링크 · 카카오톡 공유 · 친구 초대 → 각자 "참여하기"로 출발지와 조건 입력(방장도 같음).
- **시간:** 참여자가 시간표에 가능 시간을 칠하면 가장 많이 겹치는 후보 시간 3개를 보여 주고, 방장이 한 번에 확정한다. 확정 뒤에는 사람별 "늦어도 몇 시 출발"을 알려 준다.
- **추천:** 모두의 이동 제한을 지키는 후보 중 목적 적합도 · 평균 이동시간 · 사람 사이 시간 차이를 함께 따져 **최대 5곳**을 고른다(D-85 · D-86). 지하철 그래프로 후보를 좁히고 카카오 대중교통 실제 경로로 확인한다.
- **결과 화면:** 사람별 색 경로 지도, 후보를 바꾸면 그 역으로 이동(Fly-to), 역에서 걸어서 5분 안 가게 묶음, 후보 카드(사람별 이동시간 · 상권 특징 · 가볼 만한 곳 · 근처 검색), 투표 · 확정, 카카오맵 길찾기.
- **목적:** 식사·술자리·카페·친목, 노래방·보드게임·방탈출·실내 스포츠·스터디, 그리고 **기타**(직접 입력: 사전 → 사전에 없으면 LLM → 친목 기준). 산책은 공개 코스 4곳을 비교한다.
- **AI (Spring AI · SSAFY GMS):** 직접 입력 목적 해석, "많이 걷는 건 싫어" 같은 말을 이동 조건으로 바꾸기, 후보 상권 소개글.
- **개인정보:** 출발 좌표는 계산에만 쓰고 화면 · 로그 · 응답에는 "○○역 근처"로만 나온다. 다른 사람 경로는 공개 범위에 맞춰서만 보여 준다. 카카오 응답은 저장하지 않는다.
- **운영:** 비동기 추천과 진행 표시, 추천 기록, 카카오 일일 한도·IP 당 요청 제한, 밝은 톤·다크 모드, 모바일 화면.

## 빠른 시작

준비물: Docker, JDK 21, Node.js 22.18+ 또는 24.12+, Python 3.9+ (Gradle 은 Wrapper 로 실행).

```bash
bash scripts/setup.sh    # 훅·.env 준비 → DB(Docker) → 마이그레이션 → 데이터 적재(data/build) → npm install
cd backend && ./gradlew bootRun --args='--spring.profiles.active=local'    # http://localhost:8080
cd frontend && npm run dev                                                  # http://localhost:5173
```

| 키 | 되는 것 |
|---|---|
| **키 없이** (`backend/.env` 에 `TRANSIT_PROVIDER=estimate`) | 역으로 출발지 고르기, 지하철 그래프 **추정** 이동시간으로 추천 카드·상권 특징·모임·투표. 가게 목록·장소/주소 검색·지도는 안 나옴 |
| **카카오 키 2개** (`backend/.env` `KAKAO_REST_API_KEY`, `frontend/.env.local` `VITE_KAKAO_MAP_APP_KEY`) | 위 전부 + 카카오 실제 경로 시간, 가게 정보, 장소·주소 출발지, 지도·경로 표시, 카카오톡 공유 |
| 그 밖의 키 (TMAP·ODsay·공공데이터·GMS) | 데이터 파이프라인·검증 스크립트, 직접 입력 목적의 LLM 해석(GMS). 없어도 앱은 동작 |

**카카오 로그인 (001-member):** 모임을 만드는 방장은 카카오 로그인이 필요하다. 콘솔에서 [카카오 로그인] 활성화, 닉네임 동의항목, Redirect URI `http://localhost:5173/login/oauth2/code/kakao` 를 등록하고, [플랫폼 키 > REST API 키 > 클라이언트 시크릿]이 켜져 있으면 그 값을 **`backend/.env`** 의 `KAKAO_CLIENT_SECRET` 에 넣는다(루트 `.env` 는 DB 용). `frontend/.env.local` 의 `VITE_API_BASE_URL` 은 비워 Vite 프록시를 쓴다. 키 없이 시험할 때는 `backend/.env` 에 `DEV_LOGIN_ENABLED=true` 를 넣으면 개발용 로그인(`POST /api/auth/dev-login`)이 열린다 — 배포에서는 반드시 끈다. 자세한 것은 [specs/001-member/quickstart.md](specs/001-member/quickstart.md).

카카오 키는 [카카오 개발자 콘솔](https://developers.kakao.com)에서 앱을 만들어 받는다. JavaScript 키는 [플랫폼 > Web]에 `http://localhost:5173` 을 등록해야 지도가 뜬다.

**데모 데이터:** 개발용 로그인을 켠 상태에서 `python3 tools/dev/demo_meeting.py --until confirmed --friends` 를 실행하면 방장 1명 + 참여자 3명짜리 모임을 원하는 단계(참여 → 가능 시간 → 시간 확정 → 추천 → 투표 → 확정)까지 만들고, 사람마다 "그 사람으로 열기" 링크를 찍어 준다. `tools/dev/demo_avatars.py` · `demo_friends.py` 는 프로필 사진 · 친구 데모용.

## 데이터 출처와 라이선스

- **코드:** [MIT](LICENSE)가 있으면 그 조건을 따른다.
- **`data/build/*.json`:** 공공데이터(전국도시철도역사정보표준데이터, 국토교통부 TAGO, 소상공인시장진흥공단 상가(상권)정보)와 OpenStreetMap(© OpenStreetMap contributors, [ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/))을 가공한 값이다. 카카오 등 상용 API 결과는 넣지 않는다. 파일별 출처는 [data/README.md](data/README.md).
- **카카오·TMAP API 결과**는 저장·재배포하지 않는다 (명세서 17.4). 화면에서 실시간으로만 쓴다.

## 기술 스택

| 영역 | 기술 | 버전 |
|---|---|---|
| Backend | Java 21, Spring Boot (Web MVC, Data JPA 설정·JdbcTemplate 쿼리, Validation), Flyway, springdoc | Boot 4.1.2 |
| 로그인 | Spring Security + OAuth2 Client (카카오 로그인, 세션 쿠키 · CSRF) | — |
| AI | Spring AI (OpenAI 호환, SSAFY GMS) | Spring AI 2.0.2 |
| Database | PostgreSQL + PostGIS (Docker) | 16 + 3.4 |
| Frontend | Vue 3 + Vite, Pinia, Vue Router, Axios, Tailwind CSS, 카카오맵 JS SDK | Vue 3.5, Vite 8 |
| 데이터 파이프라인 | Python 표준 라이브러리 (지하철 그래프·상권 지표·DB 적재) | 3.9+ |
| 외부 API | 카카오 대중교통 경로·장소 검색, (선택) GMS LLM | — |
| Test | JUnit 5·AssertJ·MockMvc, Python unittest, node:test | — |
| 배포 | AWS EC2, Docker Compose, Caddy(HTTPS), GitLab CI/Runner, DuckDNS | — |

자세한 버전과 선택 이유는 [docs/tech-stack.md](docs/tech-stack.md), 구조는 [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## 디렉터리 구조

```text
├── backend/      # Spring Boot: member(로그인·MY·프로필 사진), friend(친구·그룹), meeting(모임·투표·확정), participant(참여),
│                 #   schedule(가능 시간·시간 확정), departure(출발 시각), recommendation(추천·작업·기록·균형 순위),
│                 #   transit(지하철 그래프·카카오 경로), area·place(역·상권·가게), location(출발지·근처 검색),
│                 #   purpose·ai(목적·LLM 해석·조건 바꾸기·상권 소개), metric, common(오류·로그·한도·요청 제한)
├── frontend/     # Vue 3: views(홈·빠른 추천·모임·MY·친구·내 장소), components(app·base·meeting·member·schedule·departure·prototype)
├── pipeline/     # Python: subway(지하철 그래프), places(상권 지표·상권 특징·공원), db(적재)
├── data/build/   # 파이프라인 산출물 JSON (git 포함, 새 PC 바로 적재)
├── artifact/     # 제출 산출물 (요구사항·UseCase·WBS·ERD·API·Class·화면 정의서, 발표 자료, 시연영상 시나리오)
├── docs/         # 명세서 v2.5, 결정 기록(D-번호), 진행 현황, 작업 기록, 요구사항, 아키텍처, 배포, 평가
├── specs/        # 기능별 명세 (001-member 등)
├── deploy/       # 자동 배포 타이머 (Runner 대신 쓸 때)
├── scripts/      # setup.sh(새 PC 설정), secrets.sh(키 암호화 묶음), deploy.sh · server-setup.sh(배포)
└── tools/        # dev(데모 데이터), docs(API 설계서 생성), git(커밋 전 비밀값 검사), ai-eval, phase0 검증 스크립트
```

## 실행 방법

### 0. 준비물

- JDK 21, Node.js 22.18+ 또는 24.12+, Docker Desktop
- Maven·Gradle 설치는 필요 없다 (Gradle Wrapper 사용)

### 0-1. 커밋 전 비밀값 검사 켜기 (저장소를 받은 뒤 1회)

```powershell
git config core.hooksPath .githooks
```

`backend/.env` 등에 있는 실제 키 값이 커밋에 섞이면 커밋을 막는다(`tools/git/check_secrets.py`, Python 3.9+ 필요).

### 새 PC 한 번에 설정

```bash
bash scripts/setup.sh         # Windows 는 Git Bash. 키 암호 입력 → DB → 마이그레이션 → 데이터 적재 → npm install
```

아래 1~2 와 데이터 적재를 대신 해 준다. 자세한 단계는 [docs/PROGRESS.md 7절](docs/PROGRESS.md). Claude Code 로 열면 CLAUDE.md 안내대로 이 스크립트를 띄워 준다.

### 1. 환경 변수 파일 만들기

```powershell
Copy-Item .env.example .env
Copy-Item backend/.env.example backend/.env
Copy-Item frontend/.env.example frontend/.env.local
```

`.env`의 `POSTGRES_PASSWORD`와 `backend/.env`의 `DB_PASSWORD`를 **같은 값**으로 바꾼다. 이 파일들은 `.gitignore`로 커밋되지 않는다.

**다른 PC로 옮길 때:** 실제 키가 든 세 파일은 암호를 걸어 `secrets.enc` 한 파일로 저장소에 올려 둔다 (암호 모르면 못 읽음).
Git Bash 에서 실행하고, 암호는 직접 입력한다.

```bash
bash scripts/secrets.sh unlock   # pull 받은 뒤: .env · backend/.env · frontend/.env.local 복원
bash scripts/secrets.sh lock     # 키를 바꾼 뒤: secrets.enc 다시 만들어 커밋
```

**DB 다시 만들기 (Flyway 오류로 백엔드가 안 뜰 때):** 2026-11-27 두 PC 작업을 합치면서 마이그레이션 번호를 바꿨다
(다른 PC의 V6·V7 → V11·V12, stage1-decisions D-61). 그 전에 만든 DB 는 같은 번호에 다른 내용이 들어 있어
Flyway 검증(validate) 오류로 백엔드가 뜨지 않는다. 로컬 DB 는 지우고 다시 만든다
(모임·추천 기록도 함께 지워진다).

```powershell
docker compose down -v          # DB 컨테이너와 데이터(볼륨 meetpoint-db-data) 삭제
docker compose up -d db         # 빈 DB 로 다시 시작 (healthy 될 때까지 기다림)
cd backend; ./gradlew bootRun --args='--spring.profiles.active=local'   # Flyway V1~V21 적용, 뜨면 그대로 둠
```

다른 터미널에서 (프로젝트 루트) 역 데이터를 다시 넣는다. `data/build/*.json` 은 git 에 있으므로 보통 `load_stage1` 만 하면 된다.
원천부터 다시 만들 때만 아래 명령을 앞에 돌린다 (필요한 원본은 "지하철 그래프"·"역 주변 상가 지표" 절 참고).

```powershell
python -m pipeline.places.station_metrics   # 역 지표 (여가 업소 수 포함, D-58)
python -m pipeline.places.districts         # 상권 특징 (D-39)
python -m pipeline.places.theme_counts      # 직접 입력 목적의 업종 수 (D-40)
python -m pipeline.places.green_space       # 산책·공원 (D-47, data/raw/osm/ 필요: fetch_osm)
python -m pipeline.db.load_stage1           # DB 적재
```

### 2. DB 실행

```powershell
docker compose up -d db
```

`docker ps`에서 `meetpoint-db`가 `healthy`가 될 때까지 기다린다. DB 포트는 `127.0.0.1`에만 열려 이 PC에서만 접속할 수 있다.

### 3. 백엔드 실행 (http://localhost:8080)

```powershell
cd backend; ./gradlew bootRun
```

- 기본 프로필은 `local`(PostGIS 연결)이다. 기동 시 Flyway가 `V1` ~ `V21` 마이그레이션을 적용한다 (테이블 25개, [ERD](artifact/ERD.md)).
- DB 없이 실행하려면:

```powershell
cd backend; ./gradlew bootRun --args='--spring.profiles.active=nodb'
```

### 4. 프론트엔드 실행 (http://localhost:5173)

```powershell
cd frontend; npm install; npm run dev
```

### 5. 확인

| 확인 | 방법 | 기대 결과 |
|---|---|---|
| Health Check | `curl http://localhost:8080/api/health` | `local`: `status: UP`, `database: UP (PostGIS x.y.z)` / `nodb`: `status: DEGRADED`, `database: NOT_CONFIGURED` |
| API 문서 | http://localhost:8080/swagger-ui.html | Swagger UI |
| 프론트엔드 연동 | http://localhost:5173/status (바닥글 "시스템 상태") | 백엔드·데이터베이스 정상 표시 |
| 테스트 | `cd backend; ./gradlew test` (DB 테스트는 로컬 DB 있을 때), `cd frontend; node --test tests/*.test.js` | 모두 통과 (2026-12-21 기준 백엔드 254개 · 프론트 25개) |

## 환경 변수

| 파일 | 변수 | 설명 |
|---|---|---|
| `.env` | `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`, `POSTGRES_PORT` | Docker DB 설정 |
| `backend/.env` | `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | local 프로필 DB 연결 (기본값 없음: 없으면 기동 실패) |
| | `DB_CONNECTION_TIMEOUT_MS` | 커넥션 대기 시간, 기본 3000 |
| | `SERVER_PORT`, `LOG_LEVEL`, `CORS_ALLOWED_ORIGINS` | 서버 포트, 로그 레벨, CORS 허용 Origin(쉼표 구분) |
| | `SWAGGER_ENABLED`, `HEALTH_EXPOSE_DETAILS` | 배포 환경에서는 `false`: Swagger 화면 끄기, Health 응답의 프로필·오류 상세 숨기기 |
| | `KAKAO_REST_API_KEY` | 카카오 경로·장소 검색 (없으면 추정 모드로만) |
| | `TMAP_APP_KEY`, `ODSAY_API_KEY`, `DATA_GO_KR_SERVICE_KEY` | 파이프라인·검증 스크립트용 |
| | `GMS_API_KEY` | AI 기능(직접 입력 목적 해석 · 조건 바꾸기 · 상권 소개). 없으면 사전만 쓰고 AI 기능은 꺼짐 |
| | `KAKAO_CLIENT_SECRET`, `KAKAO_ADMIN_KEY` | 카카오 로그인 클라이언트 시크릿(켰을 때만), 탈퇴 시 카카오 연결 끊기용 Admin 키(선택) |
| | `DEV_LOGIN_ENABLED` | 개발 · 데모용 가짜 로그인. 배포에서는 반드시 `false` |
| | `TRANSIT_PROVIDER` | `kakao`(기본) 또는 `estimate`(외부 경로 호출 없이 지하철 그래프 추정) |
| | `RATE_LIMIT_RECOMMEND_PER_HOUR`, `FORWARD_HEADERS_STRATEGY` | IP 당 시간당 추천 횟수(기본 8), 프록시 뒤 실제 IP 읽기(기본 native) |
| `frontend/.env.local` | `VITE_API_BASE_URL`, `VITE_API_TIMEOUT_MS` | 백엔드 주소, 요청 타임아웃 |
| | `VITE_KAKAO_MAP_APP_KEY` | 카카오맵·공유용 JavaScript 키. 비어 있으면 지도 자리에 "미연결" 표시 |

백엔드는 OS 환경 변수가 `backend/.env`보다 우선한다. 프로필은 `.env`가 아니라 실행 인자로 고른다.
`backend/.env`는 실행 위치가 `backend/`이든 프로젝트 루트(IDE 기본)이든 읽힌다.

> ⚠️ **키는 `backend/.env`에만 넣는다.** `.env.example` 파일들은 git에 올라가는 양식이라 항상 비워 둔다.

## API 규칙 (골격 단계에서 정한 것)

- 성공 응답: DTO를 그대로 반환 (명세서 14·18장 예시 형식)
- 오류 응답: `ErrorResponse { code, message, status, path, requestId, timestamp, fieldErrors }`
- 모든 응답에 `X-Request-Id` 헤더. 로그에는 메서드·경로·상태·소요 시간만 남기고 쿼리 문자열·본문은 남기지 않는다(명세서 15.2).
- CORS: `/api/**`, 허용 헤더 `Authorization`, `Content-Type`, `X-Share-Token`, `X-Request-Id`

## 지하철 그래프 (명세서 1단계 C1·C2)

```powershell
python -m pipeline.subway.build_graph                      # 1) 노드·간선 (처음 한 번은 시간 없이)
python -m pipeline.subway.fetch_sources                    # 2) 경유역·TAGO 역 검색·시간표 수집 (이어받기, 한도 초과 시 다음 날 같은 명령)
python -m pipeline.subway.build_graph                      # 3) 시간표로 역간 시간까지 채워 다시 빌드
python -m unittest discover -s pipeline -t . -p "test_*.py"  # 그래프 테스트 G1~G10
```

- TAGO 수집은 약 2,250회 호출이며, 2026-11-19에는 하루 안에 끝났다. 응답은 `data/raw/api/tago/`에 캐시된다.
- 역간 시간은 열차 탑승 시간만이다(대기 시간 없음). 후보 축소용 추정치이며 화면에 보여주지 않는다(명세서 8.3).

- 입력: `data/raw/api/route_stations_*.json`(경유역 API 캐시), `data/raw/*도시철도역사정보*.xlsx`, `pipeline/subway/corrections.json`(노선 대응·별칭·지선/순환·구간 연결·공유 선로·좌표 보충)
- 좌표가 없거나 틀린 역은 `python -m pipeline.subway.supplement_coords`로 OpenStreetMap(ODbL) 역 좌표를 보정표에 채운 뒤 다시 빌드한다 (키 필요 없음).

## 역 주변 상가 지표와 DB 적재 (명세서 1단계 C4·C5, 범위 수도권 D-34)

```powershell
python -m pipeline.places.station_metrics   # 수도권 역 638곳(서울 308·경기 244·인천 86)의 음식점·주점·카페 + 노래방·스터디카페·실내 스포츠·보드게임(D-58) 지표 → data/build/station_metrics.json, docs/graph/station-metrics-report.md
python -m pipeline.places.fetch_osm         # 산책·공원(D-47): OpenStreetMap 공원·한강 → data/raw/osm/ (키 없음, 약 2분)
python -m pipeline.places.green_space       # 역별 걸어서 10분 안 공원 수·면적, 한강 거리 → data/build/green_counts.json
python -m pipeline.db.load_stage1           # transit_hub·subway_edge·station_area_metric 교체, station_group 갱신(추천 이력이 참조)
```

- 입력: `data/raw/소상공인시장진흥공단_상가(상권)정보_{서울,경기,인천}_*.csv` 세 파일 (공공데이터포털 전국 압축 파일에서 꺼내 넣는다, 기준 연월이 같아야 함)
- 적재 전에 백엔드를 `local` 프로필로 한 번 실행해 Flyway V2 로 테이블을 만든다.
- 적재는 한 트랜잭션이라 실패하면 이전 데이터가 그대로 남고, 여러 번 실행해도 결과가 같다. 기본은 DB 컨테이너 안의 psql 을 쓰며(`docker exec`), 다른 psql 은 `PSQL_CMD` 로 지정한다.
- 추천 후보 기록(`recommendation_candidate`)이 역 데이터를 참조하므로, 기록이 1건이라도 있으면 아무것도 지우지 않고 멈춘다. 기록을 지우고 다시 적재하려면 `--reset-history` 를 붙인다 (후보·지표 기록만 지우고 `recommendation` 작업 행은 남긴다).
- 품질 리포트: [docs/graph/subway-graph-report.md](docs/graph/subway-graph-report.md)

## 1단계 추천 API (명세서 1단계 C6, 동기 프로토타입)

```powershell
curl.exe -s "http://localhost:8080/api/locations/search?query=서울시청"   # 출발지 검색 (역 → 장소 → 주소, 수도권만)
curl.exe -s http://localhost:8080/api/prototype/stations       # 수도권 638역 목록
curl.exe -s http://localhost:8080/api/prototype/purposes       # 목적 목록 (DINING_MEAL 등)
```

화면은 **비동기 작업**을 쓴다: `POST /api/prototype/recommendation-jobs?method=PURPOSE_FIT` (또는 `MIDPOINT`) → `202 {jobId}` → `GET /api/prototype/recommendation-jobs/{jobId}` 를 1초마다 조회해 `progress { stage, routesDone, routesTotal }` 와 끝나면 `result` 를 받는다 (작업은 메모리에만, 30분 뒤 삭제). 아래 동기 API 는 기준 결과 도구·디버깅용으로 남겨 둔다.

`POST /api/prototype/recommendations` 예:

```json
{ "subpurposeCode": "DINING_MEAL",
  "participants": [ { "nickname": "민수", "origin": { "label": "서울특별시청", "lat": 37.5664, "lng": 126.9779 },
                      "maxTravelMinutes": 60, "maxWalkingMinutes": 15 },
                    { "nickname": "지은", "originStationId": "G0265", "maxTravelMinutes": 45, "maxTransfers": 1 } ] }
```

- 출발지는 실제 출발 장소(`origin`, 검색 결과의 좌표)다. 역 id(`originStationId`)도 받는다. 좌표는 계산에만 쓰고 저장·로그·응답에 넣지 않으며, 결과에는 "○○역 근처"로만 나온다.
- 흐름: 출발지에서 도보 15분 안의 역(최대 3) → 다익스트라 추정으로 각자 제한 + 15분 안의 역 → 축소 최대 8곳 → **카카오 실제 경로**(추천 1회 ≤ 40회) → 모두 제한 통과한 곳 중 목적 적합도 · 평균 이동시간 · 시간 차이로 최대 5곳(균형 순위 D-85 · D-86) → "이곳을 선택하면" 문구 + 카카오 방문 후보
- `backend/.env` 의 `KAKAO_REST_API_KEY` 가 필요하다. 화면 개발 중에는 `TRANSIT_PROVIDER=estimate` 로 외부 경로 호출 없이 추정값을 쓸 수 있다(결과에 '추정' 경고).
- 데이터는 처음 요청 때 DB 에서 읽어 메모리에 둔다. `load_stage1` 로 다시 적재하면 백엔드를 재시작한다.
- 외부 호출 한도 (명세서 16.3): 카카오 무료 한도를 다 쓴다(D-44): 경로 하루 1,000회, 장소·주소 검색 100,000회(`KAKAO_LOCAL_DAILY_FREE`, 카카오 쿼터 문서 기준). 비율은 `KAKAO_DAILY_USAGE_RATIO`(기본 1.0), 추가 상한은 `KAKAO_ROUTE_DAILY_CAP`·`KAKAO_LOCAL_DAILY_CAP`(기본 0 = 없음). 유료 API 를 켜 두었다면 비율을 0.9 처럼 낮춰 여유를 둔다. 오늘 사용량은 `curl.exe -s http://localhost:8080/api/prototype/quota`. 남은 한도가 이번 추천에 모자라면 시작 시 429 `QUOTA_EXCEEDED`.

**결과 화면:** 홈의 **출발역만 넣고 바로 찾기**나 <http://localhost:5173/prototype>에서 목적과 참여자 2~8명의 출발지·이동 조건을 넣으면 최대 5개 후보가 나온다. 지도 아래 후보 카드를 좌우로 넘기며 장점·근거·이동시간을 보고, 앞에 놓인 카드의 참여자별 경로가 지도에 보인다. 입력 초안은 이 브라우저에만 남고, 출발지는 역으로 고른 경우에만 저장한다. 기타 입력 원문은 초안에 저장하지 않는다.

## 모임 만들고 추천 받기

화면별 자세한 설명은 [화면 정의서](artifact/Screens.md)를 본다.

1. **모임 만들기** — 카카오로 로그인한 뒤 [모임 만들기](http://localhost:5173/meetings/new)에서 목적을 고르고 달력에서 후보 날짜를 누르거나 끌어서 고른다(최대 14일). 방장이 날짜 · 시간을 바로 정할 수도 있다. 모임 이름과 내 출발지를 넣으면 모임 화면으로 간다.
2. **초대** — "직접 입력하고 싶은 사람에게 링크 보내기"의 초대 링크 복사 · 카카오톡 공유, 또는 친구 · 그룹에서 골라 초대한다(시간 확정 전까지). 링크로 들어온 사람은 카카오로 참여하거나 비회원으로 출발지(역 · 장소 · 주소)와 최대 이동시간 · 환승 · 도보 조건을 넣는다. 한 모임 8명까지.
3. **시간 정하기** — 참여자가 시간표에 가능 시간을 칠하면 가장 많이 겹치는 후보 시간 3개가 나온다. 방장이 하나를 골라 "이 시간으로 확정"을 누른다. 확정되면 참여자에게 참석 여부를 묻는다.
4. **추천 받기** — 출발지가 있는 참여자가 2명 이상이면 방장이 "추천 받기"를 누른다. 진행 상황이 보이고, 최대 5곳이 탭과 카드로 나온다. 참여자가 바뀌면 이전 추천은 "지금 조건과 다름"으로 표시되고 다시 추천을 권한다. "다른 후보 보기"로 지금 후보를 빼고 다시 받을 수 있다.
5. **투표 · 확정** — 참여자는 카드의 "여기 좋아요"로 투표하고(한 사람 한 표, 바꾸기 가능), 방장은 한 곳을 확정한다. 확정되면 약속 카드에 날짜 · 시간 · 장소가 채워지고, 사람별 "늦어도 몇 시 출발 · 약 N분"이 나온다.
6. **공유 · 길찾기** — 만날 곳을 카카오톡으로 알리고, 카카오맵 길찾기로 각자 길을 찾는다. 카카오톡 공유 링크가 열리려면 카카오 콘솔 [앱 > 제품 링크 관리 > 웹 도메인]에 서비스 주소(로컬은 `http://localhost:5173`)를 등록해야 한다.
7. **경로 공개 범위** — 참여자 행을 누르면 공개 범위에 맞춰 상세 경로가 펼쳐진다. 모임 구성원은 본인과 공개에 동의한 참여자의 전체 경로를, 그 밖의 사람은 탑승 구간과 환승 도보만 본다. 링크만 열어 본 방문자에게는 이동시간과 환승 수만 보인다(D-59, D-61, D-71).

## 다음 단계

[docs/PROGRESS.md](docs/PROGRESS.md) 5절(다음 할 일)과 [전체 점검 결과](docs/evaluation/project-audit-2026-12-02.md)를 본다. 남은 큰 일은 배포 주소로 실제 모임 10곳 이상의 선택 의향 평가(명세서 §22.9)다.
