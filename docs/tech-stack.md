# MeetPoint 기술 명세서

이 문서는 MeetPoint 프로젝트에서 **실제로 선택해 쓰고 있는 기술**과 그 버전, 선택 이유를 정리한다.
요구사항·설계의 기준은 [명세서 v2.5](MeetPoint_spec_v2.5.md), 개별 결정의 근거는 [stage1-decisions.md](stage1-decisions.md)(D-xx)에 있다. 구성 요소가 어떻게 이어지는지(추천 흐름, 작업, 권한, 데이터 경계)는 [ARCHITECTURE.md](ARCHITECTURE.md)를 본다.

- 기준일: 2026-11-24 (빌드 파일과 실제로 해석된 의존성 버전 기준), 요청 제한·화면 스타일·환경 변수는 2026-12-04 갱신
- 범위: 백엔드, 데이터베이스, 데이터 파이프라인, 프론트엔드, 외부 API·데이터, 테스트, 개발 환경

---

## 1. 기술 선택 원칙

| 원칙 | 내용 | 근거 |
|---|---|---|
| 명세서 스택 안에서 | 명세서에 없는 기술은 들이지 않는다. 꼭 필요하면 결정 기록에 이유를 남기고 승인을 받는다 | 1단계 작업 지시, D-03·D-12 |
| 표준 기능 우선 | 각 도구의 기본 기능으로 해결되면 라이브러리를 추가하지 않는다 (예: 파이프라인은 Python 표준 라이브러리만, 차트는 SVG 직접 그림) | D-07, D-15, D-26 |
| 비밀값은 코드 밖 | API 키·DB 비밀번호는 `.env` 에만. 커밋 전 비밀값 검사 훅으로 막는다 | 15장, `tools/git/check_secrets.py` |
| 외부 데이터 저장 금지 | 카카오 등 외부 제공자 응답은 약관 확인 전 저장하지 않는다. 우리가 계산한 값만 DB 에 | 명세서 17.4, D-28 |
| 좌표는 서버 전용 | 출발 좌표는 한 테이블에만 두고, 응답·로그·스냅샷에 넣지 않는다 | 명세서 15.2, D-25·D-33 |

---

## 2. 전체 구성

```mermaid
flowchart LR
    U["브라우저<br/>Vue 3 + Vite"] -- "REST (JSON)<br/>Axios" --> B["백엔드<br/>Spring Boot 4.1 / Java 21"]
    B -- "JDBC (HikariCP)" --> D[("PostgreSQL 16<br/>+ PostGIS 3.4")]
    B -- "HTTPS (JDK HttpClient)" --> K["카카오<br/>대중교통 경로 · 장소 검색"]
    U -- "JS SDK" --> M["카카오맵"]
    P["데이터 파이프라인<br/>Python 3.12 (표준 라이브러리)"] -- "psql (docker exec)" --> D
    P -- "HTTPS" --> G["공공데이터<br/>TAGO · 경유역 · 상가정보"]
```

| 계층 | 하는 일 |
|---|---|
| 프론트엔드 | 모임 만들기·참여, 출발지 검색, 추천 진행·결과 카드, 지도·이동 흐름 그래프, 평가 기록·집계 |
| 백엔드 | 추천 계산(지하철 그래프 다익스트라, 실제 경로 판정, 목적 적합도 순위, 이점 문구), 비동기 작업, 호출 예산·일일 한도, 모임·토큰·개인정보 처리 |
| 데이터베이스 | 지하철 그래프, 역 주변 상권 지표, 추천 기록, 외부 API 사용량, 모임·참여자·원본 좌표 |
| 데이터 파이프라인 | 지하철 그래프 구축, 상권 지표 계산, DB 적재 (오프라인, 필요할 때 실행) |

---

## 3. 백엔드

| 항목 | 선택 | 버전 | 선택 이유 / 비고 |
|---|---|---|---|
| 언어 | Java | 21 (LTS) | 명세서 지정. 가상 스레드로 경로 조회 병렬 처리 |
| 프레임워크 | Spring Boot | 4.1.2 (Spring Framework 7.0.10) | 명세서 "Spring Boot", 작업 시점 Initializr 기본 안정 버전 (D-02). 모듈형 스타터 사용 |
| 웹 | Spring Web MVC (내장 Tomcat) | Tomcat 11.0.27 | REST API, `@RestControllerAdvice` 공통 오류 응답 |
| JSON | Jackson | 3.1.7 (`tools.jackson`) | Spring Boot 4 기본. 응답 DTO 는 Java record |
| DB 접근 | Spring JDBC (`JdbcTemplate`) | Spring 7.0.10 | 공간 쿼리(PostGIS)·JSONB·원자적 upsert 를 SQL 로 직접 표현. 분석 테이블은 Python 이 쓰고 Spring 은 읽음 (명세서 17.3) |
| JPA | Spring Data JPA (Hibernate) | Hibernate 7.4.13 | 스타터 포함, `ddl-auto: validate` 만. 엔티티 미사용. Hibernate Spatial 은 아직 안 들임 (D-06) |
| 커넥션 풀 | HikariCP | 7.0.2 | Spring Boot 기본. 연결 대기 3초(`DB_CONNECTION_TIMEOUT_MS`)로 Health 가 오래 멈추지 않게 |
| DB 마이그레이션 | Flyway | 12.4.0 (+ flyway-database-postgresql) | 명세서 17.5. `V1`~`V8` (아래 4장) |
| JDBC 드라이버 | PostgreSQL JDBC | 42.7.14 | |
| 입력 검증 | Jakarta Bean Validation (Hibernate Validator) | Boot 관리 버전 | 요청 DTO 의 `@NotNull`·`@Size`·`@Min` 등 |
| API 문서 | springdoc-openapi | 3.2.0 | Swagger UI. 운영에서는 `SWAGGER_ENABLED=false` |
| 외부 HTTP | JDK `java.net.http.HttpClient` | Java 21 | 카카오 호출. 라이브러리 추가 없이 타임아웃·오류 구분 |
| 비동기 작업 | JDK `ThreadPoolExecutor` + 가상 스레드 | Java 21 | 추천 작업 동시 2·대기 20, 작업 안 경로 조회 동시 5 (명세서 14.3·16.3, D-27) |
| 예약 작업 | Spring `@Scheduled` | Spring 7.0.10 | 원본 좌표 14일 삭제 배치 (매시간, D-33) |
| 빌드 | Gradle (Groovy DSL) + Wrapper | 9.9.1 | 이 PC 에 Gradle 미설치라 Wrapper 로 실행 (D-01) |

**패키지 구조** (명세서 11.2를 따름)

| 패키지 | 내용 |
|---|---|
| `common` | 설정, 공통 오류(`ErrorCode`·`ErrorResponse`), 요청 로그·마스킹, 카카오 HTTP·일일 한도(`kakao`), 토큰·요청 제한(`security`) |
| `transit` | 지하철 그래프·다익스트라(`graph`), 경로 API 어댑터(`client`), 교통 선호 선택(`preference`) |
| `area` | 역(환승 묶음)과 상권 지표 읽기 |
| `location` | 출발지 검색, 카카오 장소 검색 |
| `purpose` | 세부 목적 정책 (가중치·필수 조건·이점 목록) |
| `recommendation` | 추천 계산, 비동기 작업, 기록 저장, 출발지 처리, 이점 문구 |
| `meeting` | 모임·참여자·토큰·좌표 보관 배치 |
| `health` | 상태 확인 API |

**실행 프로필**: `local`(PostGIS 연결, 기본) / `nodb`(DB 없이 실행, 테스트 기본) — D-08

---

## 4. 데이터베이스

| 항목 | 선택 | 버전 | 비고 |
|---|---|---|---|
| DBMS | PostgreSQL | 16.4 | 명세서 17.3 |
| 공간 확장 | PostGIS | 3.4.3 | 좌표는 EPSG:4326, GiST 인덱스 |
| 실행 | Docker 이미지 `postgis/postgis:16-3.4` | | 포트는 `127.0.0.1` 에만 공개 (D-11) |
| JSON | JSONB | | 입력 스냅샷, 원천 id 묶음 |

**스키마 (Flyway)**

| 버전 | 테이블 | 쓰는 쪽 |
|---|---|---|
| V1 | PostGIS 확장 | — |
| V2 | `station_group`, `transit_hub`, `subway_edge`, `station_area_metric`, `pipeline_load_log` | 파이프라인이 쓰고 백엔드가 읽음 (D-14) |
| V3 | `recommendation`, `recommendation_candidate`, `recommendation_metric` | 백엔드 (우리 계산값만, D-28) |
| V4 | `external_api_usage` | 백엔드 (일일 호출 수, D-29) |
| V5 | `meeting`, `participant`, `participant_location` + 추천의 `meeting_id`, 모임당 실행 중 작업 1개 부분 유일 인덱스 | 백엔드 (D-33) |
| V6 | `participant.share_route` (다른 참여자에게 경로 공개 동의, 기본 false) | 백엔드 (D-35) |
| V7 | `station_group.area_point`, `area_walk_minutes` (후보의 상권 중심, 파이프라인이 채움) | 백엔드 (D-36) |
| V8 | `recommendation_candidate.nearby_rank` ("가까운 곳" 보기 순위) | 백엔드 (D-38) |
| V22 | `bus_stop`, `bus_route` (한도 소진 때의 예상 시간용 버스 노선망) | 파이프라인이 쓰고 백엔드가 읽음 (D-110) |

---

## 5. 데이터 파이프라인 (오프라인)

| 항목 | 선택 | 버전 | 비고 |
|---|---|---|---|
| 언어 | Python | 3.12 | **표준 라이브러리만** 사용 (urllib, json, csv, zipfile·xml 로 xlsx 읽기, unittest) — 설치 절차 없이 실행 |
| DB 적재 | `psql` (DB 컨테이너 안, `docker exec`) | PostgreSQL 16 | 파이썬 DB 드라이버를 들이지 않음. 한 트랜잭션으로 전체 교체 (D-15) |
| 테스트 | `unittest` | 3.12 | `python -m unittest discover -s pipeline -t . -p "test_*.py"` |

| 모듈 | 하는 일 |
|---|---|
| `pipeline/subway` | 역 좌표 파일 + 경유역 API + TAGO 시간표로 수도권 지하철 그래프 (노드 783, 간선 1,876), 보정표 `corrections.json` |
| `pipeline/places` | 상가(상권)정보로 수도권 역 638곳(서울·경기·인천)의 음식점·주점·카페 지표. OpenStreetMap 으로 공원·한강 지표(D-47) |
| `pipeline/bus` | 서울·경기·인천 공공데이터로 버스 노선망 (정류장 43,597, 노선 2,565). 한도 소진 때의 예상 시간에만 씀 (D-110) |
| `pipeline/db` | 그래프·지표를 V2 테이블에 적재, 건수·버전 검증 |
| `tools/phase0` | 외부 API 검증 스크립트 (Phase 0) |
| `tools/git` | 커밋 전 비밀값 검사 훅 |

---

## 6. 프론트엔드

| 항목 | 선택 | 버전 | 선택 이유 / 비고 |
|---|---|---|---|
| 프레임워크 | Vue | 3.5.45 | 명세서 지정. Composition API + `<script setup>` |
| 빌드·개발 서버 | Vite | 8.3.8 (+ @vitejs/plugin-vue 6.0.11) | 명세서 지정. 개발 서버 5173 |
| 라우팅 | Vue Router | 5.5.1 | 명세서 스택에 없지만 화면 이동에 필요해 공식 라우터 사용 (Q-03) |
| 상태 관리 | Pinia | 4.1.0 | 명세서 지정 |
| HTTP | Axios | 1.21.1 | 명세서 지정. 오류를 `ApiError` 하나로 정규화 |
| 언어 | JavaScript | ES 모듈 | TypeScript 미사용 (D-03) |
| 지도 | 카카오맵 JavaScript SDK | 동적 로드 (`autoload=false`) | 키 `VITE_KAKAO_MAP_APP_KEY`, 키 없으면 "미연결" 표시 |
| 스타일 | 일반 CSS + 디자인 토큰 | — | `main.css` 의 색·간격·모서리·글자 크기·그림자 변수. 밝은 톤(D-64)과 다크(`<html data-theme>`, D-65). 테마는 `composables/useTheme.js` + 헤더 `ThemeToggle`, 첫 그림 전 `index.html` 스크립트로 적용. UI 라이브러리 없음 |
| 글꼴 | Pretendard Variable (jsdelivr CDN) | v1.3.9 | 한글 고딕 하나로 통일(D-64). 명세서 스택 밖의 외부 파일이라 이유를 남김: 시스템 글꼴은 OS 마다 달라 화면이 크게 달라짐. 받지 못하면 시스템 고딕으로 대체 |
| 공통 컴포넌트 | 자체 `components/base` 13개 | — | Button·Panel·Alert·Badge·FormField·Select·ToggleGroup·ChoiceCards·Disclosure·PageHeader (D-26), CopyField·ShareButton(D-57), ThemeToggle(D-65) |
| 차트 | SVG 직접 그림 | — | 이동 흐름 그래프 (차트 라이브러리 없음) |
| 런타임 | Node.js | 24.18 (지원 `^22.18.0 \|\| >=24.12.0`), npm 11.16 | |

---

## 7. 외부 API·데이터

| 대상 | 용도 | 사용 시점 | 저장 | 비고 |
|---|---|---|---|---|
| 카카오 대중교통 경로 (`/v2/routing/publictraffic`) | **주 경로 제공자**. 실제 이동시간·환승·구간으로 이동 제한 판정, 교통 선호 선택 | 추천 실행 중 | 안 함 (메모리만) | 일일 무료 1,000건(다 쓰면 429, 유료 설정 시 10원/건) → 무료 한도 전부 = 하루 1,000회 (D-29·D-44) |
| 카카오 장소·주소 검색 (`/v2/local/...`) | 출발지 검색, 가볼 만한 가게 | 요청 시점 | 안 함 | 일일 무료 키워드·카테고리 검색·주소 변환 각 100,000건(유료 설정 시 2원·0.5원/건) → 무료 한도 전부 = 하루 100,000회 (D-44) |
| 카카오맵 JS SDK | 결과 지도 | 브라우저 | — | 도메인 등록 필요 |
| TMAP 대중교통 | 처음·마지막 도보 추정식 보정용 | Phase 0 검증 | 개인 폴더만 | 일 약 10회 (실측) |
| ODsay | 도보 포함 경로 비교용 | Phase 0 검증 | 개인 폴더만 | 일 약 30회 (실측) |
| 공공데이터포털 — TAGO 지하철 시간표, 도시철도 경유역 | 지하철 그래프 역간 시간·순서 | 파이프라인 | 응답 캐시 `data/raw/api/` (git 제외) | |
| 공공데이터 — 전국 도시철도역사정보 (xlsx) | 역 좌표·주소 | 파이프라인 | `data/raw/` (git 제외) | 좌표 오류 3건 보정 |
| 공공데이터 — 서울·경기·인천 버스 노선과 정류장, 서울 구간별 운행시간 | 한도 소진 때의 예상 시간 (D-110) | 파이프라인 | `data/raw/bus/` (git 제외) | 파일별 이용 조건은 [data/README.md](../data/README.md) |
| 소상공인시장진흥공단 상가(상권)정보 (CSV, 서울·경기·인천) | 역 주변 상권 지표 | 파이프라인 | `data/raw/` (git 제외) | 기준월 2026-09 |
| OpenStreetMap (Overpass) | 산책·공원 테마: 역별 걸어서 10분 안 공원 수·면적, 한강 거리 (D-47) | 파이프라인 | 원본 `data/raw/osm/` (git 제외), 역별 지표만 DB | ODbL — 저장·가공 가능, 화면에 "© OpenStreetMap contributors" 표시(푸터·카드 상세). 명세서상 산책은 5단계 이후였으나 사용자 요청으로 앞당김 |
| SSAFY GMS (OpenAI 호환) | 직접 입력 목적 중 사전에 없는 말 해석 (D-40) | Phase 0 / 2026-11-25 | 하루 200회 | 추천 문구는 LLM 을 쓰지 않음 (명세서 10.9·10.11). 입력 원문은 저장하지 않음 |

---

## 8. 테스트·품질

| 대상 | 도구 | 버전 | 범위 |
|---|---|---|---|
| 백엔드 단위·통합 | JUnit Jupiter | 6.0.3 | 추천 규칙(22.6d E1~E7), 다익스트라, 카카오 응답 해석, 교통 선호, 호출 예산·한도, 비동기 작업, 모임 권한·개인정보 |
| 단언 | AssertJ | 3.27.7 | |
| 비동기 대기 | Awaitility | 4.3.0 | 작업 완료 대기 |
| API 테스트 | Spring MockMvc (`nodb` 프로필) | Boot 4.1.2 | 오류 형식, CORS, 상태 코드 |
| 실제 DB 테스트 | 로컬 PostGIS 직접 연결 | — | 기록 저장, 한도 동시성, 모임 흐름. DB 가 없으면 자동 건너뜀 |
| 파이프라인 | Python `unittest` | 3.12 | 그래프 G1~G10, 지표, 적재 SQL |
| 프론트 로직 | Node `node:test` | Node 24 | 평가 집계, 작업 조회 (라이브러리 없이) |
| 화면 확인 | 브라우저 수동 확인 | — | 1440×900·768×1024·390×844, 라이트/다크 |
| 비밀값 | Git pre-commit 훅 (`.githooks`) | — | `.env` 의 키 값이 커밋에 들어가면 차단 |

화면 단위 자동 테스트(컴포넌트·E2E)는 아직 없다. 4단계 본격 프론트 작업 때 도구를 정한다.

---

## 9. 개발 환경·설정

| 항목 | 값 |
|---|---|
| OS | Windows 11 (Git Bash·PowerShell), macOS (Docker 는 Colima) — 두 PC, `scripts/setup.sh` 로 같은 절차 |
| JDK | Zulu OpenJDK 21.0.13 |
| 컨테이너 | Docker Compose (`docker compose up -d db`) |
| 포트 | 백엔드 8080, 프론트 5173, DB 127.0.0.1:5432 |
| 설정 파일 | `backend/.env` (백엔드), `frontend/.env.local` (프론트, `VITE_` 만 — 비밀값 금지), 루트 `.env` (Docker) |
| 주요 환경 변수 | `DB_URL`·`DB_USERNAME`·`DB_PASSWORD`, `KAKAO_REST_API_KEY`, `TRANSIT_PROVIDER`(kakao/estimate), `KAKAO_ROUTE_DAILY_CAP`·`KAKAO_LOCAL_DAILY_CAP`, `CORS_ALLOWED_ORIGINS`, `SWAGGER_ENABLED`, `HEALTH_EXPOSE_DETAILS`, `RATE_LIMIT_RECOMMEND_PER_HOUR`, `FORWARD_HEADERS_STRATEGY`, `VITE_API_BASE_URL`, `VITE_KAKAO_MAP_APP_KEY` |
| 형상 관리 | Git (pre-commit 비밀값 훅, `.gitattributes` 로 훅 파일 LF) |

---

## 10. 보안·개인정보 관련 기술 결정

| 주제 | 구현 |
|---|---|
| 모임 토큰 | 256비트 보안 난수, DB 에는 SHA-256 해시만. 공유 토큰은 링크 경로, 주최자·참여자 토큰은 `Authorization: Bearer` (URL 금지) |
| 출발 좌표 | `participant_location` 에만, 14일 뒤 배치 삭제·참여자 삭제 시 즉시. 응답에는 "○○역 근처"만, 다른 사람 경로 상세는 가림 |
| 로그 | 요청 경로·상태·시간만. 쿼리 문자열·본문 미기록, 토큰 형태 경로 구간 마스킹 |
| 외부 데이터 | 카카오 응답은 메모리에서만. 같은 요청 안 중복 호출만 공유 |
| 요청 제한 | IP 당 시간당: 추천 시작 8(`RATE_LIMIT_RECOMMEND_PER_HOUR`)·출발지 검색 300·모임 생성 20·참여 60·목적 해석 60·근처 검색 120 (메모리, D-63). 넘으면 429 와 "약 N분 뒤" |
| 클라이언트 IP | `server.forward-headers-strategy: native`(Tomcat RemoteIpValve) — 사설망·localhost 에서 온 요청의 `X-Forwarded-For` 만 믿음. 배포 프록시는 이 헤더를 덮어써야 함 (`FORWARD_HEADERS_STRATEGY`, D-63) |
| 외부 호출 비용 | 호출마다 일일 사용량 원자적 예약, 무료 한도 × 쓸 비율(기본 100%, 추가 상한을 넣었으면 그 값)에서 중단, 작업당 50회 예산 |
| CORS | `/api/**` 만, 허용 Origin 은 환경 변수 |

---

## 11. 들이지 않은 기술과 미결 사항

| 기술 | 상태 | 이유 |
|---|---|---|
| Tailwind CSS, shadcn-vue 등 UI 라이브러리 | **보류** | 명세서 스택 밖. 12-03 톤 변경 때 사용자가 "지금 방식 유지"를 고름(D-64). 전체 디자인 7단계 때 다시 확인 |
| TypeScript | 미사용 | D-03. 전환하려면 초기에 하는 편이 쌈 |
| Hibernate Spatial / JPA 엔티티 | 미사용 | 공간 쿼리는 SQL 로 충분. 후보 지역 구조(3단계)에서 다시 판단 |
| Redis·메시지 큐 | 미사용 | 작업·요청 제한은 서버 1대 메모리로 충분 (1단계). 여러 대로 늘릴 때 필요 |
| 파이썬 DB 드라이버·pandas 등 | 미사용 | 표준 라이브러리로 충분, 설치 절차 없음 |
| 화면 자동 테스트 (Vitest·Playwright 등) | 미정 | 4단계에서 선택 |
| 버스 정류장 데이터 | 미적재 | 버스 전용 후보는 3단계 후보 지역과 함께 (D-32) |

미결: 카카오·TMAP 결과 저장 약관, 목적 적합도 기준 조정(D-18). 카카오 무료 한도는 2026-11-25 공식 쿼터 문서로 확인했다.
