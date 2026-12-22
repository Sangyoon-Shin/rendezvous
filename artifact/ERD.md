# 랑데부 ERD

[목차와 검색이 있는 HTML 열람본](index.html#ERD)

- DBMS: PostgreSQL 16 + PostGIS 3.4
- 기준: Flyway 마이그레이션 V1 ~ V21 적용 후 최종 스키마 ([schema.sql](schema.sql))
- 테이블 25개, 5개 영역: 회원·친구 / 모임 / 추천 / 지하철·상권 / 운영
- 그림은 GitLab 에서 바로 보인다 (Mermaid).

## 1. 전체 구조 (요약)

| 확인할 내용 | 상세 도표 | 중심 테이블 |
|---|---|---|
| 회원 정보와 친구 관계 | 2-1 회원 · 친구 | `member`, `friendship` |
| 모임 참여와 투표 | 2-2 모임 · 추천 | `meeting`, `participant`, `meeting_vote` |
| 추천에 쓰는 기준 데이터 | 2-3 지하철 · 상권 | `station_group` |
| 외부 API 사용량 | 2-4 운영 | `external_api_usage` |

영역 사이의 관계만 보여 준다. 컬럼은 2절.

```mermaid
erDiagram
    member ||--o{ saved_place : "내 장소"
    member ||--o| member_avatar : "프로필 사진"
    member ||--o{ friendship : "친구"
    member ||--o{ friend_request : "친구 요청"
    member ||--o{ friend_favorite : "즐겨찾기"
    member ||--o{ friend_group : "그룹 소유"
    friend_group ||--o{ friend_group_member : "구성원"
    member ||--o{ friend_group_member : "그룹에 속함"

    member |o--o{ meeting : "방장"
    meeting ||--o{ participant : "참여"
    member |o--o{ participant : "회원 참여"
    meeting ||--o{ meeting_invite : "초대"
    member ||--o{ meeting_invite : "초대받음"
    meeting ||--o{ member_meeting_link : "내 모임"
    member ||--o{ member_meeting_link : "내 모임"
    participant ||--o| participant_location : "출발 좌표"
    participant ||--o{ participant_suggestion : "제안"

    meeting |o--o{ recommendation : "추천 요청"
    recommendation |o--o{ meeting : "확정"
    recommendation ||--o{ recommendation_candidate : "후보"
    recommendation_candidate ||--o{ recommendation_metric : "지표"
    recommendation ||--o{ meeting_vote : "투표 대상"
    participant ||--o{ meeting_vote : "투표"

    station_group ||--o{ recommendation_candidate : "후보 역"
    station_group |o--o{ transit_hub : "호선별 역"
    transit_hub ||--o{ subway_edge : "출발·도착"
    station_group ||--o{ station_area_metric : "상권 지표"
    station_group ||--o| station_district_profile : "상권 소개"
```

## 2. 상세 ERD (전체 컬럼)

`PK` 기본 키, `FK` 외래 키, `UK` 유니크. 타입의 `geometry` 는 PostGIS `geometry(Point, 4326)`.

### 2-1. 회원 · 친구

```mermaid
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

### 2-2. 모임 · 추천

```mermaid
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

    member |o--o{ meeting : "방장"
    meeting ||--o{ participant : ""
    member |o--o{ participant : ""
    participant ||--o| participant_location : ""
    participant ||--o{ participant_suggestion : ""
    meeting ||--o{ meeting_invite : ""
    member ||--o{ meeting_invite : "초대받음"
    member |o--o{ meeting_invite : "초대함"
    meeting ||--o{ member_meeting_link : ""
    member ||--o{ member_meeting_link : ""
    meeting |o--o{ recommendation : ""
    recommendation |o--o{ meeting : "확정"
    recommendation ||--o{ recommendation_candidate : ""
    recommendation_candidate ||--o{ recommendation_metric : ""
    recommendation ||--o{ meeting_vote : ""
    participant ||--o{ meeting_vote : ""
```

### 2-3. 지하철 · 상권 (공공데이터 기준 데이터)

```mermaid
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

    station_group |o--o{ transit_hub : ""
    transit_hub ||--o{ subway_edge : "from"
    transit_hub ||--o{ subway_edge : "to"
    station_group ||--o{ station_area_metric : ""
    station_group ||--o| station_district_profile : ""
    station_group ||--o{ recommendation_candidate : ""
```

### 2-4. 운영 (다른 테이블과 관계 없음)

```mermaid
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

## 3. 설계 메모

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
