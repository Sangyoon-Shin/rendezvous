# 랑데부 ERD

[목차와 검색이 있는 HTML 열람본](index.html#ERD)

- DBMS: PostgreSQL 16 + PostGIS 3.4
- 기준: Flyway 마이그레이션 V1 ~ V22 적용 후 최종 스키마 ([schema.sql](schema.sql))
- 테이블 27개, 5개 영역: 회원·친구 / 모임 / 추천 / 지하철·상권 / 운영
- 색은 테이블의 소속 영역을 나타낸다. 한글 논리명 아래에 실제 테이블명을 표시했다.
- 전체도에는 키 컬럼을, 상세도에는 해당 영역의 전체 컬럼의 한글 설명, 영문 이름과 SQL 타입을 표시했다. 다른 영역의 테이블은 ‘참조’로 표시하고 필요한 컬럼만 남겼다.

## 1. 전체 구조

![랑데부 전체 ERD · 27개 테이블과 33개 외래 키](diagrams/erd-all.svg)

[전체 ERD 크게 열기](diagrams/erd-all.svg)

**관계선 읽기**　원은 0, 짧은 막대는 1, 갈라진 끝은 여러 행을 뜻한다. 예를 들어 회원의 저장 장소는 0개 이상이고 각 저장 장소의 회원은 반드시 한 명이다. 같은 테이블 사이에 선이 여러 개라면 연결되는 FK 컬럼명을 확인한다.

### 영역별로 찾기

| 확인할 내용 | 상세 도표 | 중심 테이블 |
|---|---|---|
| 회원 정보와 친구 관계 | 2-1 회원 · 친구 | `member`, `friendship` |
| 모임 참여와 초대 | 2-2 모임 · 참여 | `meeting`, `participant` |
| 추천과 투표 | 2-3 추천 후보 · 투표 · 확정 | `recommendation`, `meeting_vote` |
| 추천에 쓰는 기준 데이터 | 2-4 지하철 · 상권 | `station_group` |
| 외부 API 사용량 | 2-5 운영 | `external_api_usage` |

<details>
<summary>분할 화면용 · 영역별 테이블과 주요 연결 보기</summary>

![영역별 테이블 구성](erd-overview.svg)

![영역 사이의 주요 연결](diagrams/erd-map.svg)

운영 테이블은 다른 영역과 외래 키로 연결되지 않는다.

</details>

## 2. 상세 ERD (전체 컬럼)

`PK` 기본 키, `FK` 외래 키, `UK` 유니크. 분할 화면용 도표에서 관계선의 숫자는 해당 쪽에 연결될 수 있는 행 수다. 예를 들어 회원 한 명은 저장 장소를 0개 이상 가질 수 있다(1 대 0..N).

`Point · 4326`은 PostGIS `geometry(Point, 4326)`이다. 복합 고유 제약과 부분 인덱스는 [SQL 스키마](schema.sql)에서 확인할 수 있다.

### 2-1. 회원 · 친구

![영역별 ERD 1](diagrams/erd-domain-1.svg)

[원본 크기로 열기](diagrams/erd-domain-1.svg)

<details>
<summary>분할 화면용 · 관계와 세부 정의 보기</summary>

![테이블 연결과 개수](diagrams/erd-01-links.svg)

![member · member_avatar](diagrams/erd-01-1.svg)

![saved_place · friend_request · friendship](diagrams/erd-01-2.svg)

![friend_favorite · friend_group · friend_group_member](diagrams/erd-01-3.svg)

</details>

<details>
<summary>Mermaid 원본 보기</summary>

```text
erDiagram
    member {
        bigint id PK
        varchar kakao_id UK "카카오 회원번호"
        varchar nickname
        timestamptz created_at
        timestamptz last_login_at
        varchar friend_code UK "친구 추가 코드"
    }
    member_avatar {
        bigint member_id PK,FK
        varchar content_type "png · jpeg · webp"
        bytea data "256px, 300KB 이하"
        timestamptz updated_at
    }
    saved_place {
        bigint id PK
        bigint member_id FK
        varchar label "예: 집, 회사"
        varchar display_name
        geometry point
        timestamptz created_at
        timestamptz updated_at
    }
    friend_request {
        bigint from_member PK,FK
        bigint to_member PK,FK
        timestamptz created_at
    }
    friendship {
        bigint member_low PK,FK "작은 id"
        bigint member_high PK,FK "큰 id"
        timestamptz created_at
    }
    friend_favorite {
        bigint owner_member PK,FK
        bigint friend_member PK,FK
        timestamptz created_at
    }
    friend_group {
        bigint id PK
        bigint owner_member FK
        varchar name "owner 안에서 유일"
        timestamptz created_at
    }
    friend_group_member {
        bigint group_id PK,FK
        bigint friend_member PK,FK
    }

    member ||--o{ saved_place : ""
    member ||--o| member_avatar : ""
    member ||--o{ friend_request : "보냄"
    member ||--o{ friend_request : "받음"
    member ||--o{ friendship : "low"
    member ||--o{ friendship : "high"
    member ||--o{ friend_favorite : "owner"
    member ||--o{ friend_favorite : "friend"
    member ||--o{ friend_group : "owner"
    friend_group ||--o{ friend_group_member : ""
    member ||--o{ friend_group_member : "friend"
```

</details>

### 2-2. 모임 · 참여

![영역별 ERD 2](diagrams/erd-domain-2.svg)

[원본 크기로 열기](diagrams/erd-domain-2.svg)

<details>
<summary>분할 화면용 · 관계와 세부 정의 보기</summary>

![테이블 연결과 개수](diagrams/erd-02-links.svg)

![member](diagrams/erd-02-1.svg)

![meeting](diagrams/erd-02-2.svg)

![participant](diagrams/erd-02-3.svg)

![participant_location · participant_suggestion · meeting_invite](diagrams/erd-02-4.svg)

![member_meeting_link](diagrams/erd-02-5.svg)

</details>

<details>
<summary>Mermaid 원본 보기</summary>

```text
erDiagram
    member {
        bigint id PK
    }
    meeting {
        bigint id PK
        char share_token_hash UK "참여 링크 토큰 SHA-256"
        char host_token_hash UK "방장 토큰 SHA-256"
        varchar title
        varchar subpurpose_code "모임 목적"
        jsonb constraints
        timestamptz created_at
        timestamptz updated_at
        timestamptz expires_at
        varchar confirmed_station_group_id "확정 역 (논리 참조)"
        varchar confirmed_station_name
        varchar confirmed_recommendation_id FK
        timestamptz confirmed_at
        varchar custom_theme_code "직접 입력 목적 해석"
        varchar custom_keyword
        varchar custom_source "사전 / LLM / 기본"
        bigint owner_member_id FK "방장"
        varchar schedule_mode "POLL / HOST"
        date_array candidate_dates
        date time_date
        smallint time_start_min
        smallint time_end_min
        timestamptz time_confirmed_at
    }
    participant {
        bigint id PK
        bigint meeting_id FK
        char token_hash UK
        varchar nickname "모임 안에서 유일"
        varchar display_location
        varchar preference
        int max_travel_minutes
        int max_transfers
        int max_walking_minutes
        int version "낙관적 잠금"
        timestamptz created_at
        timestamptz updated_at
        boolean added_by_host
        boolean share_route
        bigint member_id FK "비회원이면 NULL"
        jsonb availability
        timestamptz availability_at
        varchar attendance "YES / NO"
        timestamptz attendance_at
        smallint home_by_min "귀가 마감"
        timestamptz home_by_at
    }
    participant_location {
        bigint participant_id PK,FK
        geometry point "출발 좌표"
        int location_version
        timestamptz delete_after "14일 뒤 삭제"
    }
    participant_suggestion {
        bigint id PK
        bigint participant_id FK
        varchar kind
        varchar value
        varchar label
        timestamptz created_at
    }
    meeting_invite {
        bigint meeting_id PK,FK
        bigint member_id PK,FK
        bigint invited_by FK
        timestamptz created_at
    }
    member_meeting_link {
        bigint member_id PK,FK
        bigint meeting_id PK,FK
        varchar share_token
        timestamptz linked_at
    }
    member |o--o{ meeting : "방장"
    meeting ||--o{ participant : "참여"
    member |o--o{ participant : "회원 참여"
    participant ||--o| participant_location : "출발 좌표"
    participant ||--o{ participant_suggestion : ""
    meeting ||--o{ meeting_invite : "초대"
    member ||--o{ meeting_invite : "초대받음"
    member |o--o{ meeting_invite : "초대함"
    meeting ||--o{ member_meeting_link : ""
    member ||--o{ member_meeting_link : ""
```

</details>

### 2-3. 추천 후보 · 투표 · 확정

모임과 참여자는 연결에 필요한 기본 키만 표시했다. 전체 컬럼은 2-2에 있다.

![영역별 ERD 3](diagrams/erd-domain-3.svg)

[원본 크기로 열기](diagrams/erd-domain-3.svg)

<details>
<summary>분할 화면용 · 관계와 세부 정의 보기</summary>

![테이블 연결과 개수](diagrams/erd-03-links.svg)

![meeting · participant](diagrams/erd-03-1.svg)

![recommendation](diagrams/erd-03-2.svg)

![recommendation_candidate · recommendation_metric](diagrams/erd-03-3.svg)

![meeting_vote](diagrams/erd-03-4.svg)

</details>

<details>
<summary>Mermaid 원본 보기</summary>

```text
erDiagram
    meeting {
        bigint id PK
    }
    participant {
        bigint id PK
    }
    recommendation {
        varchar id PK
        varchar method "PURPOSE_FIT / MIDPOINT"
        varchar status "PENDING ~ FAILED"
        varchar stage "진행 단계"
        varchar error_code
        varchar error_message
        varchar subpurpose_code
        jsonb input_snapshot "요청 당시 입력"
        varchar policy_version
        varchar scoring_version
        varchar graph_version
        varchar analysis_version
        varchar data_as_of
        varchar transit_provider
        int route_calls
        int place_calls
        int result_count
        boolean stale
        timestamptz created_at
        timestamptz started_at
        timestamptz finished_at
        bigint meeting_id FK "NULL 이면 빠른 추천"
    }
    recommendation_candidate {
        bigint id PK
        varchar recommendation_id FK
        varchar station_group_id FK
        int display_rank
        numeric score_a
        numeric final_score
        jsonb estimated_minutes "참여자별 이동시간"
        text_array benefit_codes
        varchar excluded_reason
        int nearby_rank
        int balanced_rank "균형 순위 1~5"
    }
    recommendation_metric {
        bigint candidate_id PK,FK
        varchar metric_code PK
        numeric raw_value
        numeric score
        varchar status
        varchar quality
    }
    meeting_vote {
        varchar recommendation_id PK,FK
        bigint participant_id PK,FK
        varchar station_group_id "논리 참조"
        timestamptz voted_at
    }

    meeting |o--o{ recommendation : "추천 요청"
    recommendation |o--o{ meeting : "확정"
    recommendation ||--o{ recommendation_candidate : ""
    recommendation_candidate ||--o{ recommendation_metric : ""
    recommendation ||--o{ meeting_vote : "투표 대상"
    participant ||--o{ meeting_vote : "투표"
```

</details>

### 2-4. 지하철 · 상권 (공공데이터 기준 데이터)

![영역별 ERD 4](diagrams/erd-domain-4.svg)

[원본 크기로 열기](diagrams/erd-domain-4.svg)

<details>
<summary>분할 화면용 · 관계와 세부 정의 보기</summary>

![테이블 연결과 개수](diagrams/erd-04-links.svg)

![station_group](diagrams/erd-04-1.svg)

![transit_hub](diagrams/erd-04-2.svg)

![subway_edge · station_area_metric](diagrams/erd-04-3.svg)

![station_district_profile · recommendation_candidate · bus_stop](diagrams/erd-04-4.svg)

![bus_route](diagrams/erd-04-5.svg)

</details>

<details>
<summary>Mermaid 원본 보기</summary>

```text
erDiagram
    station_group {
        varchar id PK
        varchar name
        geometry point "역 좌표"
        varchar address
        varchar graph_version
        geometry area_point "상권 중심"
        numeric area_walk_minutes
    }
    transit_hub {
        varchar id PK
        varchar type "SUBWAY / BUS / COMPLEX"
        varchar line_code
        varchar line_name
        varchar name
        varchar station_group_id FK
        geometry point
        varchar coord_source
        varchar address
        jsonb source_ids
        int route_count
        int ridership
        varchar graph_version
    }
    subway_edge {
        bigint id PK
        varchar from_hub FK
        varchar to_hub FK
        numeric minutes
        varchar kind "RIDE / TRANSFER"
        varchar time_source
        boolean estimated
        int sample_count
        int length_m
        varchar graph_version
    }
    station_area_metric {
        varchar station_group_id PK,FK
        varchar metric_code PK
        numeric raw_value
        boolean estimated
        varchar region
        varchar data_as_of
        varchar analysis_version
    }
    station_district_profile {
        varchar station_group_id PK,FK
        varchar district_name
        text description
        jsonb purposes "어울리는 목적"
        varchar analysis_version
    }
    recommendation_candidate {
        bigint id PK
        varchar station_group_id FK
    }
    bus_stop {
        int id PK
        varchar name
        float lat
        float lon
    }
    bus_route {
        int id PK
        varchar name
        varchar region
        numeric wait_minutes
        array stop_ids "정류장 순서"
        array offset_tenths "누적 시간(0.1분)"
    }

    station_group |o--o{ transit_hub : ""
    transit_hub ||--o{ subway_edge : "from"
    transit_hub ||--o{ subway_edge : "to"
    station_group ||--o{ station_area_metric : ""
    station_group ||--o| station_district_profile : ""
    station_group ||--o{ recommendation_candidate : "후보 역"
```

</details>

### 2-5. 운영 (다른 테이블과 관계 없음)

![영역별 ERD 5](diagrams/erd-domain-5.svg)

[원본 크기로 열기](diagrams/erd-domain-5.svg)

<details>
<summary>분할 화면용 · 관계와 세부 정의 보기</summary>

![external_api_usage · pipeline_load_log](diagrams/erd-05-1.svg)

</details>

<details>
<summary>Mermaid 원본 보기</summary>

```text
erDiagram
    external_api_usage {
        varchar provider PK
        varchar api PK
        date usage_date PK
        int calls
        boolean quota_hit
        timestamptz updated_at
    }
    pipeline_load_log {
        bigint id PK
        varchar dataset
        varchar version
        jsonb row_counts
        timestamptz loaded_at
    }
```

</details>

## 3. 설계 메모

### 추천에 쓰는 좌표

| 위치 | 컬럼 | 역할 |
|---|---|---|
| 참여자가 선택한 지점 | `participant_location.point` | 실제 경로의 출발지 |
| 역 대표 좌표 | `station_group.point` | 출발지 주변에서 접근할 역 탐색 |
| 상권 중심 | `station_group.area_point` | 경로의 목적지와 가게 검색 중심. NULL이면 역 대표 좌표 사용 |

세 지점의 관계는 추천할 때 계산한다. 참여자별로 모든 역과의 조합을 미리 저장하지 않는다. [추천 엔진 설계서](RecommendationEngine.md) 4절에 종로3가의 도착점을 조회하는 SQL이 있다.

### 데이터 관리 원칙

| 항목 | 내용 |
|---|---|
| 비회원 참여 | `participant.member_id` 는 NULL 허용. 계정 없이 닉네임과 토큰으로 참여하고, 권한은 토큰 해시(`token_hash`, `share_token_hash`, `host_token_hash`)로 구분한다. 토큰 원문은 저장하지 않는다. |
| 개인정보 | 출발 좌표는 `participant_location` 으로 분리하고 `delete_after`(14일) 가 지나면 삭제한다. |
| 친구 관계 | `friendship` 은 한 쌍을 한 행으로 저장한다 (`member_low < member_high` CHECK). 중복 행이 생기지 않는다. |
| 서로 참조 | `meeting.confirmed_recommendation_id → recommendation`, `recommendation.meeting_id → meeting`. 그래서 schema.sql 에서는 FK 하나를 테이블 생성 뒤 `ALTER TABLE` 로 추가한다. |
| 논리 참조 | `meeting.confirmed_station_group_id`, `meeting_vote.station_group_id` 는 `station_group` 을 FK 없이 참조한다. 역 데이터를 파이프라인이 다시 적재할 때 참조가 있으면 적재가 막혀서 FK 를 걸지 않고, 대신 확정한 역 이름(`confirmed_station_name`)을 함께 저장한다 (D-54). |
| 탈퇴 처리 | 회원 삭제 시 내 장소·친구·초대는 CASCADE 로 삭제, 방장이었던 모임(`meeting.owner_member_id`)과 참여 기록(`participant.member_id`)은 SET NULL 로 남겨 다른 참여자의 모임이 깨지지 않게 한다. |
| 동시성 | 모임당 진행 중인 추천은 1개 (`recommendation_one_active_per_meeting` 부분 유니크 인덱스). 참여자 수정은 `version` 으로 낙관적 잠금. |
| 프로필 사진 | 이미지 바이트는 `member_avatar` 로 나눠 회원 조회에 큰 값이 딸려 오지 않게 했다. 회원과 1:0..1, 탈퇴하면 CASCADE 로 삭제. 형식은 저장 전에 파일 앞부분으로 확인한다 (V20). |
| 균형 순위 | `recommendation_candidate.balanced_rank` 는 목적 순위(`display_rank`)와 별도로 매기는 균형 추천(최대 5곳) 순서다. 모두에게 무난한 곳을 고르고, 비어 있으면 화면은 목적 순위를 쓴다 (V21, D-85 · D-86). |
| 공간 검색 | `station_group.point`, `transit_hub.point` 에 GiST 인덱스. 출발지에서 가까운 역 찾기에 쓴다. |
