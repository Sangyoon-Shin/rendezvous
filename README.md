# MeetPoint

여러 참여자의 출발 위치와 대중교통 선호도, 이동 공평성, 모임 목적을 종합적으로 분석하여 식사·술자리·문화생활·산책·취미활동 등 다양한 목적에 적합한 만남 지역과 실제 장소를 추천하는 서비스.

- 개발 기준 문서: [docs/MeetPoint_spec_v2.5.md](docs/MeetPoint_spec_v2.5.md) (최상위 기준)
- 골격 단계 결정 사항·확인 필요 항목: [docs/stage1-decisions.md](docs/stage1-decisions.md)
- 아키텍처 (구조와 설계 이유): [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)
- 기술 명세서 (선택한 기술·버전·이유): [docs/tech-stack.md](docs/tech-stack.md)
- 기술 선택(후보·선택 이유)과 사용자 요구사항 처리 결과: [docs/REQUIREMENTS.md](docs/REQUIREMENTS.md)
- 다시 요구한 요구사항의 해결 기록 (원인·해결·검증): [docs/REQUIREMENT-FOLLOWUPS.md](docs/REQUIREMENT-FOLLOWUPS.md)
- 작업 기록 (최신순): [docs/WORKLOG.md](docs/WORKLOG.md)
- Phase 0 기술 검증 기록: [docs/phase0/README.md](docs/phase0/README.md) (검증 스크립트: `tools/phase0/`)
- 이전 명세서: `docs/archive/`

## 현재 상태

**개발 골격 단계(Bootstrap) 완료.** 프론트엔드·백엔드·DB가 연결된 실행 가능한 뼈대와 Health Check만 있다. 추천 알고리즘과 외부 API(Kakao, 대중교통) 연동은 아직 구현하지 않았다.

> 명세서 21.2의 "1단계(동작하는 기본 추천)"와는 다른 작업이다. 자세한 내용은 `docs/stage1-decisions.md` Q-01.

## 기술 스택

| 영역 | 기술 | 버전 |
|---|---|---|
| Language | Java | 21 (Zulu 21.0.13에서 확인) |
| Backend | Spring Boot (Web MVC, Data JPA, Validation) | 4.1.2 |
| Build | Gradle Wrapper | 9.9.1 |
| DB 마이그레이션 | Flyway (Spring Boot 관리 버전) | — |
| API 문서 | springdoc-openapi (Swagger UI) | 3.2.0 |
| Database | PostgreSQL + PostGIS (Docker) | 16.4 + 3.4.3 (`postgis/postgis:16-3.4`) |
| Test | JUnit 5, Mockito, Spring Boot Test | Spring Boot 관리 버전 |
| Frontend | Vue 3 + Vite | Vue 3.5.45, Vite 8.3.8 |
| 상태 관리 / 라우팅 / HTTP | Pinia / Vue Router / Axios | 4.1.0 / 5.5.1 / 1.21.1 |
| Node.js | — | 24.18.0에서 확인 (`^22.18.0 \|\| >=24.12.0` 필요) |

## 디렉터리 구조

```text
agent project/
├── README.md
├── .gitignore
├── .env.example                 # docker-compose 용 (루트 .env 로 복사)
├── docker-compose.yml           # PostgreSQL + PostGIS
├── docs/
│   ├── MeetPoint_spec_v2.5.md   # 개발 기준 명세서
│   ├── stage1-decisions.md      # 골격 단계 결정·확인 필요 항목·알려진 문제
│   ├── tech-stack.md            # 기술 명세서 (스택·버전·선택 이유)
│   ├── phase0/                  # Phase 0 기술 검증 기록과 results/ (집계 결과만)
│   └── archive/                 # 이전 명세서
├── data/                        # 원천 데이터(raw/)·로컬 전용 결과(private/) — README 외 git 제외
├── pipeline/                    # Python 오프라인 분석 (명세서 5.4)
│   ├── common/                  # 공통 (XLSX 읽기 등)
│   └── subway/                  # 지하철 그래프 구축: build_graph.py, corrections.json(보정표), tests/
├── tools/
│   └── phase0/                  # 검증 스크립트 (Python 표준 라이브러리)
├── backend/                     # Spring Boot
│   ├── .env.example             # backend/.env 로 복사
│   ├── build.gradle
│   └── src/
│       ├── main/java/com/example/meetpoint/
│       │   ├── MeetpointApplication.java
│       │   ├── common/
│       │   │   ├── config/      # AppProperties, CorsConfig, OpenApiConfig
│       │   │   ├── exception/   # ErrorCode, BusinessException, GlobalExceptionHandler
│       │   │   ├── logging/     # RequestLoggingFilter (X-Request-Id, 좌표 비기록)
│       │   │   └── response/    # ErrorResponse (공통 오류 형식)
│       │   ├── health/          # Controller → Service → DatabaseStatusChecker
│       │   ├── meeting/  participant/  location/  transit/  place/
│       │   ├── area/  metric/  purpose/  recommendation/
│       │   │                    # 명세서 11.2 도메인 패키지 (package-info 에 책임·FR·단계 기록)
│       ├── main/resources/
│       │   ├── application.yml          # 공통
│       │   ├── application-local.yml    # PostGIS 연결
│       │   ├── application-nodb.yml     # DB 없이 실행
│       │   └── db/migration/V1__enable_postgis.sql
│       └── test/java/...                # 컨텍스트, Health API, CORS, 오류 형식 테스트
└── frontend/                    # Vue 3 + Vite
    ├── .env.example             # frontend/.env.local 로 복사
    ├── vite.config.js
    └── src/
        ├── main.js  App.vue
        ├── api/        # http.js (Axios 인스턴스, 오류 정규화), healthApi.js
        ├── config/     # env.js (환경 변수 단일 진입점)
        ├── layouts/    # DefaultLayout.vue (공통 헤더·푸터)
        ├── router/     # index.js (레이아웃 + 자식 라우트, 404)
        ├── stores/     # health.js (Pinia)
        ├── views/      # HomeView.vue (초기 화면 + 시스템 상태), NotFoundView.vue
        └── assets/     # main.css (색상 토큰, 다크 모드)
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
cd backend; ./gradlew bootRun --args='--spring.profiles.active=local'   # Flyway V1~V12 적용, 뜨면 그대로 둠
```

다른 터미널에서 (프로젝트 루트) 역 데이터를 다시 넣는다. `data/build/` 는 git 에 없으므로 없거나 오래됐으면 먼저 만든다
(필요한 원본은 아래 "지하철 그래프"·"역 주변 상가 지표" 절 참고).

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

- 기본 프로필은 `local`(PostGIS 연결)이다. 기동 시 Flyway가 `V1__enable_postgis.sql`을 적용한다.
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
| 테스트 | `cd backend; ./gradlew test` | 14개 테스트 통과 |

## 환경 변수

| 파일 | 변수 | 설명 |
|---|---|---|
| `.env` | `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`, `POSTGRES_PORT` | Docker DB 설정 |
| `backend/.env` | `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | local 프로필 DB 연결 (기본값 없음: 없으면 기동 실패) |
| | `DB_CONNECTION_TIMEOUT_MS` | 커넥션 대기 시간, 기본 3000 |
| | `SERVER_PORT`, `LOG_LEVEL`, `CORS_ALLOWED_ORIGINS` | 서버 포트, 로그 레벨, CORS 허용 Origin(쉼표 구분) |
| | `SWAGGER_ENABLED`, `HEALTH_EXPOSE_DETAILS` | 배포 환경에서는 `false`: Swagger 화면 끄기, Health 응답의 프로필·오류 상세 숨기기 |
| | `KAKAO_REST_API_KEY`, `TMAP_APP_KEY`, `ODSAY_API_KEY`, `DATA_GO_KR_SERVICE_KEY` | 외부 API 키. 지금은 Phase 0 검증 스크립트만 사용 |
| | `TRANSIT_PROVIDER` | **미연결.** Phase 0 결과로 정하고 2단계에서 사용 |
| `frontend/.env.local` | `VITE_API_BASE_URL`, `VITE_API_TIMEOUT_MS` | 백엔드 주소, 요청 타임아웃 |
| | `VITE_KAKAO_MAP_APP_KEY` | **미연결.** 비어 있으면 화면에 "미연결" 표시 |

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
- 좌표가 없는 역은 `python -m pipeline.subway.supplement_coords`로 Kakao 검색 결과를 보정표에 채운 뒤 다시 빌드한다.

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
curl.exe -s http://localhost:8080/api/prototype/purposes       # SOCIAL_GENERAL · DINING_MEAL · DRINKING_GENERAL · CAFE_TALK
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
- 흐름: 출발지에서 도보 15분 안의 역(최대 3) → 다익스트라 추정으로 각자 제한 + 15분 안의 역 → 축소 최대 8곳 → **카카오 실제 경로**(추천 1회 ≤ 40회) → 모두 제한 통과한 곳을 목적 적합도 순으로 최대 3곳(1km 간격) → "이곳을 선택하면" 문구 + 카카오 방문 후보
- `backend/.env` 의 `KAKAO_REST_API_KEY` 가 필요하다. 화면 개발 중에는 `TRANSIT_PROVIDER=estimate` 로 외부 경로 호출 없이 추정값을 쓸 수 있다(결과에 '추정' 경고).
- 데이터는 처음 요청 때 DB 에서 읽어 메모리에 둔다. `load_stage1` 로 다시 적재하면 백엔드를 재시작한다.
- 외부 호출 한도 (명세서 16.3): 카카오 무료 한도를 다 쓴다(D-44): 경로 하루 1,000회, 장소·주소 검색 100,000회(`KAKAO_LOCAL_DAILY_FREE`, 카카오 쿼터 문서 기준). 비율은 `KAKAO_DAILY_USAGE_RATIO`(기본 1.0), 추가 상한은 `KAKAO_ROUTE_DAILY_CAP`·`KAKAO_LOCAL_DAILY_CAP`(기본 0 = 없음). 유료 API 를 켜 두었다면 비율을 0.9 처럼 낮춰 여유를 둔다. 오늘 사용량은 `curl.exe -s http://localhost:8080/api/prototype/quota`. 남은 한도가 이번 추천에 모자라면 시작 시 429 `QUOTA_EXCEEDED`.

**결과 화면:** 프론트 개발 서버(`npm run dev`)에서 <http://localhost:5173/prototype>. 목적 8가지(먹고 마시기: 식사·술자리·카페·친목 / 함께 하기: 노래방·놀거리·보드게임·방탈출·실내 스포츠·스터디 — D-58) 중 하나와 참여자(이름·출발지 검색·최대 이동시간·환승·도보 제한)를 넣으면 카드 최대 3장을 보여준다 (명세서 3.5 순서: 지역 이름 → 이곳을 선택하면 → 가볼 만한 곳 → 각자 이동시간(참고) → 상세 보기). **후보 비교**로 장점·추천 근거·고려할 점·각자 이동시간을 모아 보고, **지도·경로 보기** 또는 카드의 **경로 보기**로 후보별 이동시간·교통수단·경로를 확인한다. 입력 초안은 그 브라우저에만 저장되며, 장소·주소 출발지는 저장하지 않는다(역 출발지만).

## 모임 만들고 추천 받기 (D-33, D-54, D-56)

1. 개발 서버를 실행한 뒤 [모임 만들기](http://localhost:5173/meetings/new)에서 목적을 고르고 모임을 생성합니다. **주최자 링크**는 이때 한 번만 보이며, 다른 브라우저나 기기에서 주최자로 들어갈 때 씁니다. 남에게 보내지 마세요.
2. **참여자 추가하러 가기**를 눌러 모임 페이지로 갑니다. 주최자가 **참여자 추가** 양식에 함께할 사람의 이름·출발지(역·장소·주소 검색 후 선택)·최대 이동시간·환승·도보·선호를 넣고 **추가하기**를 누릅니다. 추가한 사람은 목록의 **고치기**·**빼기**로 관리합니다.
3. (선택) 스스로 입력하고 싶은 사람에게는 **직접 입력하고 싶은 사람에게 링크 보내기**의 공유 링크를 보냅니다. 링크로 들어온 사람은 **참여하기**로 본인 정보를 넣고, 본인만 고칠 수 있으며, 결과에서 후보에 투표할 수 있습니다. `localhost` 링크는 같은 PC 테스트용이며, 다른 기기에서 열려면 접근 가능한 서비스 주소가 필요합니다.
4. 출발지가 있는 참여자가 두 명 이상이면 주최자가 **추천 받기**를 누릅니다. 카카오 실제 경로로 추천하려면 백엔드에 `KAKAO_REST_API_KEY`를 설정합니다.
5. 결과 카드에서 링크로 참여한 사람은 **여기 좋아요**로 투표하고(한 사람 한 곳), 주최자는 **이곳으로 확정**으로 만날 곳을 정합니다. 확정한 곳은 결과 맨 위에 모두에게 보입니다. 다른 사람의 표는 새로고침하면 보입니다.
6. **지도·경로 보기**에서는 본인 경로 구간만 지도에 보이고, 다른 사람의 이동은 이동시간·환승 횟수까지만 보입니다. 참여 정보가 바뀌면 주최자가 다시 추천을 실행합니다.
7. 결과와 확정한 곳은 **카카오톡으로 공유**할 수 있고, 카드·확정 안내의 **카카오맵 길찾기**로 각자 현재 위치에서 길을 찾습니다. 카카오톡 공유 링크가 열리려면 카카오 콘솔 [앱 > 제품 링크 관리 > 웹 도메인]에 서비스 주소(로컬은 `http://localhost:5173`)를 등록해야 합니다. 공유를 못 쓰면 휴대폰 공유 창이나 링크 복사로 대신합니다.
8. 주최자는 카드의 **이 후보 빼고 다시**나 **다른 후보 보기**로 후보를 바꿔 받을 수 있습니다(다시 받을 때마다 경로 조회를 새로 씁니다). 표는 새 후보 기준으로 다시 모입니다.

## 다음 단계

명세서 21.2 순서를 따른다.

1. **Phase 0 — 기술 검증:** 카카오 대중교통 API 실제 호출(구간 정보·시각 지정·저장 약관), TMAP·ODsay 비교, 상가정보 적재, 지하철 그래프 데이터 확보 가능성, 공원·산책로 데이터 출처 조사
2. **명세서 1단계 — 동작하는 기본 추천(외부 API 없음):** `transit.graph`에 지하철 그래프·다익스트라, 역 반경 점포 수 기반 임시 점수, 동기 추천 API, baseline 저장
