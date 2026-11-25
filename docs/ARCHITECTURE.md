# MeetPoint 아키텍처

이 문서는 **지금 실제로 만들어진 시스템**의 구조와 그렇게 설계한 이유를 설명한다.

- 최종 목표 구조(3~5단계: 후보 지역 다각형, 산책·영화 등 목적 확장)는 [명세서 v2.5](MeetPoint_spec_v2.5.md) 5장을 본다.
- 기술별 버전·선택 이유는 [기술 명세서](tech-stack.md)와 [기술 선택·요구사항](REQUIREMENTS.md) 1부를 본다.
- 개별 규칙의 근거는 [결정 기록](stage1-decisions.md)의 D-번호를 본다.
- 기준일: 2026-11-25 (Flyway V8, 커밋 `fa8949a` 이후)

---

## 1. 설계 원칙

모든 구조 결정은 아래 다섯 가지에서 나왔다.

| 원칙 | 구조에 미친 영향 |
|---|---|
| **비싼 외부 호출은 마지막에, 적게** | 카카오 경로 API는 하루 한도가 있고 넘으면 과금된다. 그래서 638개 역 전체는 **우리가 만든 지하철 그래프로 먼저 추정**하고, 줄인 후보(최대 12곳)만 실제 경로로 확인한다. |
| **무거운 데이터 가공은 미리** | 공공데이터로 지하철 그래프와 역 주변 상권 지표를 만드는 일은 요청마다 할 필요가 없다. **오프라인 파이프라인(Python)**이 미리 만들어 DB에 넣고, 서버는 읽기만 한다. |
| **좌표는 서버 안에서만** | 출발 좌표는 계산에만 쓰고 응답·로그·기록에 넣지 않는다. 모임에서는 한 테이블에만 두고 14일 뒤 지운다. |
| **외부 결과는 저장하지 않음** | 카카오 경로·장소 결과는 약관 확인 전까지 메모리에서만 쓴다. DB에는 **우리가 계산한 값**(순위·점수·제외 사유)만 남긴다. |
| **1단계는 단순하게, 확장 지점은 분명하게** | 서버 1대·메모리 작업 큐·역 단위 후보로 시작한다. 여러 대 운영, 후보 지역 다각형은 나중에 바꿀 자리를 정해 두었다. |

---

## 2. 전체 구성

```mermaid
flowchart LR
    subgraph Browser["브라우저 (Vue 3)"]
        V["화면<br/>추천 · 모임 · 평가"]
        KM["카카오맵 JS SDK"]
    end
    subgraph Server["백엔드 (Spring Boot 4, Java 21)"]
        API["REST API"]
        REC["추천 엔진"]
        JOB["비동기 작업 큐"]
        MEET["모임 · 토큰"]
        QUOTA["호출 한도 관리"]
    end
    subgraph DB["PostgreSQL 16 + PostGIS"]
        G[("지하철 그래프<br/>상권 지표")]
        H[("추천 기록<br/>호출 사용량")]
        M[("모임 · 참여자<br/>원본 좌표")]
    end
    subgraph Offline["오프라인 파이프라인 (Python)"]
        P["그래프 구축<br/>상권 지표 계산<br/>DB 적재"]
    end
    KAKAO["카카오<br/>대중교통 경로 · 장소 검색"]
    PUB["공공데이터<br/>역 좌표 · 경유역 · TAGO 시간표 · 상가정보"]

    V -- "REST JSON" --> API
    V --> KM
    API --> REC & JOB & MEET
    REC --> QUOTA
    QUOTA -- "HTTPS" --> KAKAO
    REC -- "읽기" --> G
    JOB -- "기록" --> H
    QUOTA -- "사용량" --> H
    MEET --> M
    PUB --> P -- "psql 적재" --> G
```

| 구성 | 실행 시점 | 하는 일 |
|---|---|---|
| 프론트엔드 | 사용자 요청 | 입력, 진행 표시, 결과 카드·비교·지도 |
| 백엔드 | 사용자 요청 | 추천 계산, 작업 관리, 모임·권한, 호출 한도 |
| DB | 항상 | 그래프·지표(읽기 전용), 기록, 모임 |
| 파이프라인 | 데이터가 바뀔 때만 (수동) | 공공데이터 → 그래프·지표 → DB |
| 카카오 | 추천·검색 중 | 실제 경로(이동 제한 판정), 출발지·가게 검색 |

---

## 3. 오프라인과 온라인의 분리

```mermaid
flowchart TB
    subgraph OFF["오프라인: 데이터가 바뀔 때 한 번"]
        A1["역 좌표 파일<br/>경유역 API<br/>TAGO 시간표"] --> B1["pipeline/subway<br/>지하철 그래프<br/>(783 노드, 1,876 간선)"]
        A2["상가정보 CSV<br/>(서울·경기·인천)"] --> B2["pipeline/places<br/>역 638곳 상권 지표<br/>+ 상권 중심(D-36)"]
        B1 & B2 --> C1["pipeline/db<br/>한 트랜잭션 적재"]
    end
    subgraph ON["온라인: 요청마다"]
        D1["백엔드 시작 후 첫 요청"] --> D2["그래프·지표를 메모리에 올림<br/>(StationDataRepository)"]
        D2 --> D3["추천마다 메모리에서 계산"]
    end
    C1 --> DB[("station_group · transit_hub<br/>subway_edge · station_area_metric")]
    DB --> D1
```

**이렇게 나눈 이유**
- 그래프 구축은 TAGO 호출 약 2,000회가 필요하고, 상권 지표는 상가 34만 건을 처리한다. 요청 경로에 둘 수 없다.
- 백엔드는 이 테이블을 **읽기만** 한다(명세서 17.3). 그래서 Java 쪽에 엔티티 매핑 없이 `JdbcTemplate`으로 한 번에 읽어 메모리에 둔다.
- 데이터를 다시 적재하면 백엔드를 재시작해 새 데이터를 읽는다.
- 적재는 지하철·지표 테이블을 교체하되, `station_group`은 추천 기록이 참조하므로 **비우지 않고 갱신**한다(과거 기록 보존).

---

## 4. 백엔드 구조

### 4.1 패키지

| 패키지 | 책임 | 주요 클래스 |
|---|---|---|
| `area` | 역(환승 묶음)·상권 지표·상권 중심 읽기, 수도권 범위 판정 | `StationDataRepository`, `StationData`, `StationArea` |
| `transit` | 지하철 그래프·다익스트라, 카카오 경로 어댑터, 교통 선호 선택 | `SubwayGraph`, `KakaoTransitRouteClient`, `RoutePreference` |
| `recommendation` | 추천 계산, 규칙, 출발지 처리, 이점 문구, 비동기 작업, 기록 | `PrototypeRecommendationService`, `RecommendationRules`, `Origins`, `BenefitEvaluator`, `RecommendationJobService`, `RecommendationHistoryRepository` |
| `purpose` | 세부 목적별 가중치·필수 조건·이점 목록 | `Subpurpose` |
| `location` | 출발지 검색(역 → 장소 → 주소), 가게 검색 | `LocationSearchService`, `KakaoPlaceSearchClient` |
| `meeting` | 모임·참여자·토큰, 결과 공개 범위, 좌표 보관 기간 | `MeetingService`, `MeetingRepository`, `LocationRetention` |
| `common` | 오류 형식, 요청 로그·마스킹, 카카오 HTTP·일일 한도, 토큰·요청 제한 | `KakaoHttp`, `KakaoQuota`, `Tokens`, `RateLimiter` |
| `health` | 상태 확인 | `HealthController` |

**의존 방향:** `meeting` → `recommendation` → `transit`·`area`·`purpose`·`location` → `common`.
- 추천 계산(`PrototypeRecommendationService`)은 모임을 모른다. 출발지·제한·목적만 받는다.
- 모임 서비스가 참여자 정보를 추천 요청으로 바꿔 넘기고, 결과를 받아 공개 범위를 적용한다.
- 작업 서비스는 기록과 `stale` 판정에 필요한 모임 id와 참여자별 입력 버전만 받는다(`MeetingRef`).

### 4.2 API

| 영역 | 엔드포인트 | 설명 |
|---|---|---|
| 상태 | `GET /api/health` | 서버·DB 상태 |
| 출발지 | `GET /api/locations/search?query=` | 역 → 카카오 장소 → 주소 순, 수도권만 |
| 빠른 추천 | `POST /api/prototype/recommendation-jobs?method=PURPOSE_FIT\|MIDPOINT` | 비동기 시작 → `202 {jobId}` |
| | `GET /api/prototype/recommendation-jobs/{jobId}` | 진행·결과 (1초마다 조회) |
| | `POST /api/prototype/recommendations`, `/recommendations/midpoint` | 동기 계산 (평가 도구·테스트용) |
| | `GET /api/prototype/stations`, `/purposes`, `/quota` | 역 목록, 목적, 오늘 호출 사용량 |
| 모임 | `POST /api/meetings` | 모임 생성 → 공유·주최자 토큰 (한 번만 응답) |
| | `GET`·`PATCH`·`DELETE /api/meetings/{shareToken}` | 조회·수정·삭제(주최자) |
| | `POST /api/meetings/{shareToken}/participants` | 참여 → 참여자 토큰 |
| | `PATCH`·`DELETE /api/participants/{id}` | 본인 수정(경로 공개 동의 포함)·나가기 |
| | `POST /api/meetings/{shareToken}/recommendations` | 주최자 추천 실행 |
| | `GET /api/recommendations/{id}` (`X-Share-Token`) | 모임 결과 (공개 범위 적용) |

성공 응답은 DTO 그대로, 오류는 공통 `ErrorResponse`(코드·메시지·요청 id)로 통일했다(Q-04).

---

## 5. 추천 계산 흐름

추천 한 번은 아래 6단계다. **비싼 단계일수록 대상이 적어지도록** 깔때기 모양으로 설계했다.

```mermaid
flowchart TB
    S0["0. 시작 전 확인 (preflight)<br/>출발지 범위 · 데이터 적재 · 카카오 키 · 오늘 남은 호출 수"]
    S1["1. 출발지 처리<br/>실제 좌표 → 걸어서 15분 안 역 ≤3곳<br/>없으면 버스 근사 (D-25, D-32)"]
    S2["2. 전체 추정 (외부 호출 0회)<br/>수도권 역 638곳 × 참여자<br/>다중 출발점 다익스트라 + 상권 중심까지 도보"]
    S3["3. 후보 줄이기<br/>번화가 위주 8곳 (0.6 이동 + 0.4 목적)<br/>+ 가까운 순 4곳 (D-38), 1km 간격"]
    S4["4. 실제 경로 (카카오, 최대 40회 + 재시도)<br/>후보 × 참여자, 동시 5, 같은 쌍은 한 번<br/>교통 선호로 경로 선택 → 이동·도보 제한 판정"]
    S5["5. 순위<br/>큰 번화가 위주 3곳 (목적 적합도 우선, D-37)<br/>가까운 곳 위주 3곳 (가장 먼 사람 시간 순)"]
    S6["6. 가게·이점 문구 (카카오 장소 검색)<br/>카드 최대 6장, 같은 후보는 한 번<br/>'이곳을 선택하면' 문구는 우리 지표로 판정"]
    S0 --> S1 --> S2 --> S3 --> S4 --> S5 --> S6
```

| 단계 | 대상 수 (2명 예) | 외부 호출 | 왜 이렇게 했나 |
|---|---|---|---|
| 2. 전체 추정 | 638역 | 0 | 그래프 계산은 밀리초 단위. 모든 역을 공평하게 검토 |
| 3. 후보 줄이기 | 12곳 | 0 | 실제 경로 확인할 곳만 남김. 1km 간격으로 비슷한 곳 중복 방지 |
| 4. 실제 경로 | 12곳 × 2명 = 최대 24회 | 경로 API | 이동 제한은 추정이 아닌 **실제 시간으로** 판정(서비스의 약속) |
| 5. 순위 | 통과한 곳 | 0 | 같은 경로 결과로 두 가지 보기 생성 |
| 6. 가게·문구 | 최대 6장 | 장소 API ≤ 18회 | 화면에 보일 카드만 |

**도착점(D-36):** 후보마다 "상권 중심"이 있다. 역에서 직선 700m 안에 확실히 큰 음식점 밀집이 있으면 그 지점이고, 없으면 역이다. 카카오 경로의 목적지, 가게 검색 중심, 지도 도착점, 1km 간격 판정은 모두 이 지점 기준이다. 출발 쪽 접근 역 계산은 역 좌표를 쓴다.

**비교 버전(중간 역):** 출발 좌표들의 지리적 중심에서 가장 가까운 역 1곳만 같은 흐름으로 계산한다(상권 중심 미적용, 두 보기 없음). 평가(명세서 22.9)에서 대조군으로 쓴다.

**추정 모드:** `TRANSIT_PROVIDER=estimate`면 4단계를 그래프 추정값으로 대신해 경로 호출 없이 전체 흐름을 돌린다(화면 개발·기준 결과 생성용).

---

## 6. 비동기 작업과 기록

추천은 카카오 호출 때문에 수 초가 걸리므로 **작업(job)**으로 돌리고, 화면은 1초마다 진행을 조회한다.

```mermaid
stateDiagram-v2
    [*] --> PENDING: POST (preflight 통과)
    PENDING --> RUNNING: 작업 스레드 배정 (동시 2, 대기 20)
    RUNNING --> RUNNING: 단계 알림 ESTIMATING → ROUTING n/전체 → PLACES
    RUNNING --> DONE: 결과 (PARTIAL 포함)
    RUNNING --> FAILED: 경로 전부 실패 · 5분 초과
    PENDING --> FAILED: 서버 재시작 (SERVER_RESTART)
    DONE --> [*]: 30분 뒤 메모리에서 삭제 (DB 요약은 남음)
```

| 저장 위치 | 내용 | 기간 |
|---|---|---|
| 메모리 (`RecommendationJobService`) | 진행 상태, 전체 결과(카카오 경로·가게 포함) | 완료 후 30분, 최대 200개 |
| DB `recommendation` (V3) | 상태·단계·오류, 입력 스냅샷("○○역 근처"와 제한만), 버전, 호출 수 | 영구 |
| DB `recommendation_candidate` (V3, V8) | 축소 후보 전체: 번화가 순위·가까운 곳 순위·제외 사유, 목적 점수, 추정 시간, 이점 코드 | 영구 |

메모리 결과가 사라진 뒤 같은 작업 id로 조회하면 DB 요약과 "경로·가게 정보는 저장하지 않아요" 안내를 준다. 입력 오류(범위 밖, 데이터 없음, 키 없음, 한도 부족)는 작업을 만들기 전에 바로 400·429·503으로 돌려준다.

**왜 메모리 큐인가:** 1단계는 서버 1대라 충분하고, 결과를 DB에 기록하므로 재시작에도 요약은 남는다. 여러 대로 늘리면 작업 큐·요청 제한을 Redis 같은 공유 저장소로 옮겨야 한다(확장 지점).

---

## 7. 외부 호출 관리

```mermaid
flowchart LR
    R["경로·장소 호출 요청"] --> Q{"KakaoQuota<br/>오늘 사용량 원자적 예약"}
    Q -- "한도 안" --> K["카카오 호출"]
    Q -- "한도 도달" --> X["호출하지 않음<br/>QUOTA_EXCEEDED"]
    K -- "5xx·네트워크·타임아웃" --> RT{"작업 재시도 여유?"}
    RT -- "예 (1회)" --> K
    K -- "429·한도 초과 응답" --> STOP["그날 중단"]
```

| 장치 | 규칙 | 근거 |
|---|---|---|
| 일일 한도 | 호출마다 먼저 DB에 1회 예약(`INSERT … ON CONFLICT`). 무료 한도 90%와 테스트 상한(경로 300·장소 1,000) 중 작은 값에서 멈춤 | D-29, D-30 |
| 시작 전 확인 | 이번 작업의 최대 호출 수가 남아 있지 않으면 시작하지 않음 | D-29 |
| 작업 예산 | 첫 조회 ≤ 40, 재시도 포함 ≤ 50, 동시 5. 재시도는 일시적 장애만 1회 | D-29 |
| 중복 제거 | 같은 출발 좌표·같은 후보는 작업 안에서 한 번만(메모리 공유) | D-31 |
| 저장 금지 | 카카오 응답은 메모리에서만 | 명세서 17.4 |

---

## 8. 모임과 권한

```mermaid
sequenceDiagram
    actor H as 주최자
    actor P as 참여자
    participant S as 백엔드
    participant D as DB
    H->>S: 모임 만들기
    S->>D: 공유·주최자 토큰의 SHA-256 해시만 저장
    S-->>H: 공유 링크 + 주최자 링크 (원본 토큰은 이때 한 번만)
    H-->>P: 공유 링크 전달
    P->>S: 참여 (이름, 출발지, 제한, 경로 공개 동의)
    S->>D: 참여자(+토큰 해시), 원본 좌표는 participant_location 에만
    S-->>P: 참여자 토큰 (브라우저에 보관)
    H->>S: 추천 실행 (Bearer 주최자 토큰)
    S->>S: 모임 → 추천 요청 변환, 작업 실행 (입력 버전 기록)
    P->>S: 결과 조회 (공유 토큰 + Bearer 참여자 토큰)
    S-->>P: 본인 + 공개 동의자의 경로 상세, 나머지는 시간·환승만
```

| 요소 | 설계 | 이유 |
|---|---|---|
| 토큰 | 256비트 난수, DB에는 SHA-256 해시만. 공유 토큰은 링크 경로, 주최자·참여자 토큰은 `Authorization` 헤더 | 계정 없이 링크로 참여. DB가 유출돼도 토큰 원본 없음. URL 로그에 권한 토큰이 남지 않음 |
| 결과 공개 범위 | 경로 상세(구간·도보)는 본인 + 공개 동의자(D-35), 동의자 경로는 모임 참여자·주최자에게만 | 경로 시작점이 출발 위치를 드러내므로 본인 선택 |
| 버전 확인 | 실행 때 참여자별 입력 버전을 기록. 지금 버전과 다르면 `stale`, 경로 상세도 그 버전일 때만 | 바뀐 출발지·같은 이름의 다른 사람에게 옛 경로를 보이지 않음 |
| 동시 실행 | 모임당 실행 중 작업 1개(DB 부분 유일 인덱스) | 중복 실행으로 호출 낭비 방지 |
| 요청 제한 | IP당 모임 생성 20회/시간, 참여 60회/시간 | 링크 기반 서비스의 남용 방지 |

---

## 9. 개인정보와 데이터 경계

```mermaid
flowchart LR
    IN["출발 좌표 입력"] --> CALC["추천 계산 (메모리)"]
    IN -- "모임일 때만" --> LOC[("participant_location<br/>14일 뒤 삭제<br/>나가면 즉시 삭제")]
    CALC --> KAKAO["카카오 경로 요청"]
    CALC --> RES["응답: '○○역 근처'만<br/>경로 상세는 공개 범위 안에서만"]
    CALC --> REC[("추천 기록: 좌표·장소 이름 없음")]
    CALC -. "기록하지 않음" .-> LOG["요청 로그: 경로·상태·시간만"]
```

| 데이터 | 어디에 남는가 | 남지 않는 곳 |
|---|---|---|
| 출발 좌표 | 모임: `participant_location`(14일). 빠른 추천: 계산 중 메모리만 | 응답, 로그, 추천 기록, 브라우저 초안(역 출발만 저장) |
| 카카오 경로·가게 | 작업 메모리(최대 30분) | DB |
| 토큰 | 브라우저(본인 것), DB에는 해시 | 로그(토큰 형태 경로 구간 마스킹), URL 쿼리 |
| 검색어 | 없음 | 로그, 캐시 |

---

## 10. 데이터베이스

```mermaid
erDiagram
    station_group ||--o{ transit_hub : "환승 묶음"
    transit_hub ||--o{ subway_edge : "간선"
    station_group ||--o{ station_area_metric : "상권 지표"
    recommendation ||--o{ recommendation_candidate : "축소 후보"
    recommendation_candidate ||--o{ recommendation_metric : "지표 스냅샷"
    station_group ||--o{ recommendation_candidate : ""
    meeting ||--o{ participant : ""
    participant ||--o| participant_location : "원본 좌표"
    meeting ||--o{ recommendation : "모임 추천"
```

| 마이그레이션 | 테이블 | 쓰는 쪽 → 읽는 쪽 |
|---|---|---|
| V1 | PostGIS 확장 | — |
| V2 | `station_group`, `transit_hub`, `subway_edge`, `station_area_metric`, `pipeline_load_log` | 파이프라인 → 백엔드 |
| V3 | `recommendation`, `recommendation_candidate`, `recommendation_metric` | 백엔드 |
| V4 | `external_api_usage` (일일 호출 수) | 백엔드 |
| V5 | `meeting`, `participant`, `participant_location` (+ 모임당 실행 중 작업 1개) | 백엔드 |
| V6 | `participant.share_route` (경로 공개 동의) | 백엔드 |
| V7 | `station_group.area_point`, `area_walk_minutes` (상권 중심) | 파이프라인 → 백엔드 |
| V8 | `recommendation_candidate.nearby_rank` | 백엔드 |

공간 자료형(`geometry(Point, 4326)`)과 GiST 인덱스는 역 좌표·상권 중심·원본 좌표에 쓴다. 입력 스냅샷과 원천 id 묶음은 JSONB다.

---

## 11. 프론트엔드 구조

```mermaid
flowchart TB
    subgraph Views["views (라우트 단위 화면)"]
        PV["PrototypeView<br/>빠른 추천 · 평가 비교"]
        MC["MeetingCreateView"]
        MV["MeetingView<br/>참여 · 추천 실행 · 결과"]
        EV["EvaluationSummaryView"]
    end
    subgraph Comp["components/prototype (기능 컴포넌트)"]
        OI["OriginInput"]
        RP["RecommendationProgress"]
        RR["RecommendationResults<br/>(큰 번화가 / 가까운 곳 전환)"]
        RC["ResultCard"]
        MAP["CandidateRouteMap"]
        TF["TravelFlow"]
    end
    BASE["components/base<br/>공통 UI 10개 + CSS 토큰"]
    ST["stores (Pinia)<br/>prototype · meetingTokens · health"]
    API["api<br/>http · prototypeApi · meetingApi<br/>recommendationJob(1초 조회) · apiError"]
    PV & MV --> RR --> RC & MAP
    MAP --> TF
    PV & MV --> OI & RP
    Views & Comp --> BASE
    PV --> ST --> API
    MV --> API
    API -- "REST" --> BE["백엔드"]
    MAP -- "SDK" --> KM["카카오맵"]
```

| 층 | 역할 | 설계 포인트 |
|---|---|---|
| views | 화면 흐름과 상태 연결 | 빠른 추천과 공유 모임이 **같은 결과 컴포넌트**(`RecommendationResults`)를 씀 |
| components/prototype | 결과 카드, 지도, 진행, 출발지 입력 | 지도·흐름 그래프는 `routeColors.js`로 같은 수단 색. 도착 안내는 `arrival.js` |
| components/base | 버튼·패널·알림·선택 상자 등 | UI 라이브러리 없이 모양·접근성 통일(D-26) |
| stores | 입력 초안, 결과, 모임 토큰 | 토큰은 모임별로 브라우저에 보관. 초안에는 역 출발지만(좌표 미저장) |
| api | 서버 호출, 작업 조회 | 오류를 `ApiError` 하나로. 작업 조회는 일시 오류 3회 재시도, 새 요청이 오면 이전 조회 중단 |

**평가 블라인드 유지:** 평가용 비교 화면에서는 두 방식을 무작위 순서로 보여 주고, 진행 표시를 하나로 합치며, "가까운 곳" 보기 버튼을 숨긴다. 한쪽에만 보이는 차이로 방식이 드러나지 않게 하기 위해서다.

---

## 12. 확장 지점과 현재 한계

| 지금 | 바꿀 때 | 영향 범위 |
|---|---|---|
| 후보 = 역(환승 묶음) + 상권 중심 하나 | 3단계 후보 지역(다각형), 밀집 지점 여러 개, 출구 안내 | `area` 패키지, V2·V7 테이블 → `candidate_area` |
| 상권 4개 목적 | 산책·영화·운동 등 | `purpose` 정책 + 새 지표 파이프라인 |
| 버스는 출발지 쪽 근사만 | 버스로만 가는 후보 | 버스 정류장 데이터, 후보 생성 |
| 서버 1대, 메모리 작업·요청 제한 | 여러 대 운영 | `RecommendationJobService`, `RateLimiter` → 공유 저장소 |
| 카카오 결과 미저장 | 약관 확인 후 캐시 | `fetchRoutes` 앞에 캐시 층 |
| 화면 자동 테스트 없음 | Vitest·Playwright | 프론트 |

---

## 13. 관련 문서

| 문서 | 내용 |
|---|---|
| [명세서 v2.5](MeetPoint_spec_v2.5.md) | 요구사항·목표 구조(5장)·알고리즘·단계 |
| [결정 기록](stage1-decisions.md) | D-01~D-38 각 규칙의 근거 |
| [기술 명세서](tech-stack.md) | 버전 목록 |
| [기술 선택·요구사항](REQUIREMENTS.md) | 기술 후보와 선택 이유, 요구사항 처리 결과 |
| [WORKLOG](WORKLOG.md) | 작업 기록 |
| [지하철 그래프 리포트](graph/subway-graph-report.md), [상권 지표 리포트](graph/station-metrics-report.md) | 데이터 품질 |
