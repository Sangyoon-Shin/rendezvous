-- =====================================================================
-- 랑데부 DB Schema
-- ---------------------------------------------------------------------
-- DBMS     : PostgreSQL 16 + PostGIS 3.4
-- 기준     : Flyway 마이그레이션 V1 ~ V21 적용 후의 최종 스키마
--            (원본: backend/src/main/resources/db/migration/)
-- 테이블   : 25개
--            1) 회원·친구      member, member_avatar, saved_place, friend_request, friendship,
--                              friend_favorite, friend_group, friend_group_member
--            2) 모임           meeting, participant, participant_location,
--                              participant_suggestion, meeting_invite,
--                              member_meeting_link, meeting_vote
--            3) 추천           recommendation, recommendation_candidate,
--                              recommendation_metric
--            4) 지하철·상권    station_group, transit_hub, subway_edge,
--                              station_area_metric, station_district_profile,
--                              bus_stop, bus_route
--            5) 운영           external_api_usage, pipeline_load_log
-- 실행     : 빈 DB 에서 psql -f schema.sql
--            (실제 서비스는 Flyway 가 마이그레이션 파일로 같은 스키마를 만든다)
-- =====================================================================

CREATE EXTENSION IF NOT EXISTS postgis;


-- =====================================================================
-- 1. 회원 · 친구
-- =====================================================================

-- 회원 (카카오 로그인으로 가입)
CREATE TABLE member (
    id              BIGSERIAL       PRIMARY KEY,
    kakao_id        VARCHAR(32)     NOT NULL UNIQUE,          -- 카카오 회원번호
    nickname        VARCHAR(20)     NOT NULL,
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT now(),
    last_login_at   TIMESTAMPTZ     NOT NULL DEFAULT now(),
    friend_code     VARCHAR(8)      UNIQUE                    -- 친구 추가용 코드
);

-- 프로필 사진 (V20). 회원 표와 나눠 회원 조회에 큰 값이 딸려 오지 않게 한다. 탈퇴하면 함께 삭제
CREATE TABLE member_avatar (
    member_id       BIGINT          PRIMARY KEY REFERENCES member(id) ON DELETE CASCADE,
    content_type    VARCHAR(20)     NOT NULL,                 -- image/png, image/jpeg, image/webp
    data            BYTEA           NOT NULL,                 -- 256px 정사각형, 300KB 이하
    updated_at      TIMESTAMPTZ     NOT NULL DEFAULT now()
);

-- 내 장소 (자주 쓰는 출발지: 집, 회사 등)
CREATE TABLE saved_place (
    id              BIGSERIAL       PRIMARY KEY,
    member_id       BIGINT          NOT NULL REFERENCES member(id) ON DELETE CASCADE,
    label           VARCHAR(20)     NOT NULL,                 -- 이름 (예: 집)
    display_name    VARCHAR(100)    NOT NULL,                 -- 화면에 보일 주소·장소명
    point           geometry(Point, 4326) NOT NULL,           -- 좌표 (WGS84)
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ     NOT NULL DEFAULT now()
);
CREATE INDEX saved_place_member_idx ON saved_place (member_id);

-- 친구 요청 (보낸 사람 → 받는 사람)
CREATE TABLE friend_request (
    from_member     BIGINT          NOT NULL REFERENCES member(id) ON DELETE CASCADE,
    to_member       BIGINT          NOT NULL REFERENCES member(id) ON DELETE CASCADE,
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT now(),
    PRIMARY KEY (from_member, to_member),
    CONSTRAINT friend_request_self_chk CHECK (from_member <> to_member)
);
CREATE INDEX friend_request_to_idx ON friend_request (to_member);

-- 친구 관계 (한 쌍을 한 행으로: 작은 id 가 member_low)
CREATE TABLE friendship (
    member_low      BIGINT          NOT NULL REFERENCES member(id) ON DELETE CASCADE,
    member_high     BIGINT          NOT NULL REFERENCES member(id) ON DELETE CASCADE,
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT now(),
    PRIMARY KEY (member_low, member_high),
    CONSTRAINT friendship_order_chk CHECK (member_low < member_high)
);
CREATE INDEX friendship_high_idx ON friendship (member_high);

-- 즐겨찾는 친구
CREATE TABLE friend_favorite (
    owner_member    BIGINT          NOT NULL REFERENCES member(id) ON DELETE CASCADE,
    friend_member   BIGINT          NOT NULL REFERENCES member(id) ON DELETE CASCADE,
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT now(),
    PRIMARY KEY (owner_member, friend_member)
);

-- 친구 그룹 (예: 대학 동기)
CREATE TABLE friend_group (
    id              BIGSERIAL       PRIMARY KEY,
    owner_member    BIGINT          NOT NULL REFERENCES member(id) ON DELETE CASCADE,
    name            VARCHAR(12)     NOT NULL,
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT now(),
    CONSTRAINT friend_group_name_once UNIQUE (owner_member, name)
);

-- 친구 그룹 구성원
CREATE TABLE friend_group_member (
    group_id        BIGINT          NOT NULL REFERENCES friend_group(id) ON DELETE CASCADE,
    friend_member   BIGINT          NOT NULL REFERENCES member(id) ON DELETE CASCADE,
    PRIMARY KEY (group_id, friend_member)
);


-- =====================================================================
-- 4. 지하철 · 상권 (공공데이터 파이프라인이 적재하는 기준 데이터)
--    추천 테이블이 참조하므로 먼저 만든다.
-- =====================================================================

-- 역 묶음 (환승역을 하나로 묶은 "만남 장소" 단위, 수도권 638곳)
CREATE TABLE station_group (
    id                  VARCHAR(16)     PRIMARY KEY,
    name                VARCHAR(100)    NOT NULL,
    point               geometry(Point, 4326) NOT NULL,       -- 역 좌표
    address             VARCHAR(300),
    graph_version       VARCHAR(32)     NOT NULL,
    area_point          geometry(Point, 4326),                -- 상권 중심 좌표
    area_walk_minutes   NUMERIC(4,1)                          -- 역 → 상권 중심 도보 시간
);
CREATE INDEX station_group_point_gix ON station_group USING gist (point);

-- 교통 거점 (호선별 역 / 버스 정류장)
CREATE TABLE transit_hub (
    id                  VARCHAR(64)     PRIMARY KEY,
    type                VARCHAR(16)     NOT NULL
                        CHECK (type IN ('SUBWAY', 'BUS', 'COMPLEX')),
    line_code           VARCHAR(16),
    line_name           VARCHAR(50),
    name                VARCHAR(100)    NOT NULL,
    station_group_id    VARCHAR(16)     REFERENCES station_group(id),
    point               geometry(Point, 4326) NOT NULL,
    coord_source        VARCHAR(16)     NOT NULL
                        CHECK (coord_source IN ('FILE', 'SUPPLEMENTED', 'OTHER_LINE', 'SHARED')),
    address             VARCHAR(300),
    source_ids          JSONB           NOT NULL DEFAULT '{}'::jsonb,  -- 원본 데이터별 ID
    route_count         INTEGER,
    ridership           INTEGER,                                       -- 승하차 인원
    graph_version       VARCHAR(32)     NOT NULL
);
CREATE INDEX transit_hub_group_idx ON transit_hub (station_group_id);
CREATE INDEX transit_hub_point_gix ON transit_hub USING gist (point);

-- 지하철 그래프 간선 (승차 구간 / 환승)
CREATE TABLE subway_edge (
    id                  BIGSERIAL       PRIMARY KEY,
    from_hub            VARCHAR(64)     NOT NULL REFERENCES transit_hub(id),
    to_hub              VARCHAR(64)     NOT NULL REFERENCES transit_hub(id),
    minutes             NUMERIC(6,2)    NOT NULL CHECK (minutes > 0),
    kind                VARCHAR(16)     NOT NULL CHECK (kind IN ('RIDE', 'TRANSFER')),
    time_source         VARCHAR(24)     NOT NULL
                        CHECK (time_source IN ('TIMETABLE', 'DISTANCE_ESTIMATE', 'ASSUMED')),
    estimated           BOOLEAN         NOT NULL,
    sample_count        INTEGER         NOT NULL DEFAULT 0,
    length_m            INTEGER,
    graph_version       VARCHAR(32)     NOT NULL,
    UNIQUE (from_hub, to_hub),
    CHECK (estimated = (time_source <> 'TIMETABLE'))      -- 시간표 기반이 아니면 추정값
);
CREATE INDEX subway_edge_from_idx ON subway_edge (from_hub);

-- 역 주변 상권 지표 (점포 수, 업종 비율 등)
CREATE TABLE station_area_metric (
    station_group_id    VARCHAR(16)     NOT NULL REFERENCES station_group(id),
    metric_code         VARCHAR(48)     NOT NULL,
    raw_value           NUMERIC(10,3),
    estimated           BOOLEAN         NOT NULL,
    region              VARCHAR(20)     NOT NULL,
    data_as_of          VARCHAR(10)     NOT NULL,
    analysis_version    VARCHAR(32)     NOT NULL,
    PRIMARY KEY (station_group_id, metric_code)
);

-- 역 상권 소개 (상권 이름, 설명, 어울리는 모임 목적)
CREATE TABLE station_district_profile (
    station_group_id    VARCHAR(16)     PRIMARY KEY
                        REFERENCES station_group(id) ON DELETE CASCADE,
    district_name       VARCHAR(100)    NOT NULL,
    description         TEXT            NOT NULL,
    purposes            JSONB           NOT NULL,
    analysis_version    VARCHAR(32)     NOT NULL
);

-- 버스 정류장 (경로 조회 한도가 찼을 때의 예상 시간용)
CREATE TABLE bus_stop (
    id                  INTEGER         PRIMARY KEY,
    name                VARCHAR(200)    NOT NULL,
    lat                 DOUBLE PRECISION NOT NULL,
    lon                 DOUBLE PRECISION NOT NULL
);

-- 버스 노선 (지나는 정류장 순서와 첫 정류장부터 걸린 시간)
CREATE TABLE bus_route (
    id                  INTEGER         PRIMARY KEY,
    name                VARCHAR(100)    NOT NULL,
    region              VARCHAR(20)     NOT NULL,
    wait_minutes        NUMERIC(4,1)    NOT NULL CHECK (wait_minutes > 0),
    stop_ids            INTEGER[]       NOT NULL,                 -- 지나는 순서대로 bus_stop.id
    offset_tenths       INTEGER[]       NOT NULL,                 -- 0.1분 단위
    CHECK (cardinality(stop_ids) = cardinality(offset_tenths))
);


-- =====================================================================
-- 2. 모임
-- =====================================================================

-- 모임 (링크로 공유, 방장은 회원)
CREATE TABLE meeting (
    id                          BIGSERIAL       PRIMARY KEY,
    share_token_hash            CHAR(64)        NOT NULL UNIQUE,  -- 참여 링크 토큰 (SHA-256)
    host_token_hash             CHAR(64)        NOT NULL UNIQUE,  -- 방장 토큰 (SHA-256)
    title                       VARCHAR(40),
    subpurpose_code             VARCHAR(40)     NOT NULL,         -- 모임 목적 (식사, 술자리 …)
    constraints                 JSONB           NOT NULL DEFAULT '{}'::jsonb,
    created_at                  TIMESTAMPTZ     NOT NULL DEFAULT now(),
    updated_at                  TIMESTAMPTZ     NOT NULL DEFAULT now(),
    expires_at                  TIMESTAMPTZ     NOT NULL,
    -- 장소 확정
    confirmed_station_group_id  VARCHAR(16),
    confirmed_station_name      VARCHAR(60),
    confirmed_recommendation_id VARCHAR(32),                      -- FK 는 recommendation 생성 뒤 추가
    confirmed_at                TIMESTAMPTZ,
    -- 직접 입력 목적 (AI 해석 결과)
    custom_theme_code           VARCHAR(24),
    custom_keyword              VARCHAR(20),
    custom_source               VARCHAR(16),                      -- 사전 / LLM / 기본값
    owner_member_id             BIGINT          REFERENCES member(id) ON DELETE SET NULL,
    -- 일정
    schedule_mode               VARCHAR(8)      CONSTRAINT meeting_schedule_mode_chk
                                                CHECK (schedule_mode IN ('POLL', 'HOST')),
    candidate_dates             DATE[],
    time_date                   DATE,
    time_start_min              SMALLINT,                         -- 0시부터 분 (30분 단위)
    time_end_min                SMALLINT,
    time_confirmed_at           TIMESTAMPTZ,
    CONSTRAINT meeting_time_all_or_none_chk CHECK (
        (time_date IS NULL) = (time_start_min IS NULL)
        AND (time_date IS NULL) = (time_end_min IS NULL)),
    CONSTRAINT meeting_time_range_chk CHECK (
        time_start_min IS NULL
        OR (time_start_min % 30 = 0 AND time_end_min % 30 = 0
            AND time_start_min >= 0 AND time_start_min < time_end_min
            AND time_end_min <= 1440))
);
CREATE INDEX meeting_owner_idx ON meeting (owner_member_id);

-- 참여자 (비회원도 닉네임 + 토큰으로 참여)
CREATE TABLE participant (
    id                  BIGSERIAL       PRIMARY KEY,
    meeting_id          BIGINT          NOT NULL REFERENCES meeting(id) ON DELETE CASCADE,
    token_hash          CHAR(64)        NOT NULL UNIQUE,      -- 참여자 토큰 (SHA-256)
    nickname            VARCHAR(20)     NOT NULL,
    display_location    VARCHAR(60),                          -- 출발지 표시 이름
    preference          VARCHAR(16)     NOT NULL DEFAULT 'OPTIMAL',
    max_travel_minutes  INTEGER         NOT NULL DEFAULT 60,  -- 최대 이동시간
    max_transfers       INTEGER,                              -- 최대 환승 횟수
    max_walking_minutes INTEGER,                              -- 최대 도보 시간
    version             INTEGER         NOT NULL DEFAULT 1,   -- 낙관적 잠금
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ     NOT NULL DEFAULT now(),
    added_by_host       BOOLEAN         NOT NULL DEFAULT false,
    share_route         BOOLEAN         NOT NULL DEFAULT false,
    member_id           BIGINT          REFERENCES member(id) ON DELETE SET NULL,
    availability        JSONB,                                -- 가능한 날짜·시간
    availability_at     TIMESTAMPTZ,
    attendance          VARCHAR(3)      CONSTRAINT participant_attendance_chk
                                        CHECK (attendance IN ('YES', 'NO')),
    attendance_at       TIMESTAMPTZ,
    home_by_min         SMALLINT,                             -- 귀가 마감 시각 (분)
    home_by_at          TIMESTAMPTZ,
    UNIQUE (meeting_id, nickname),
    CONSTRAINT participant_home_by_pair CHECK ((home_by_min IS NULL) = (home_by_at IS NULL)),
    CONSTRAINT participant_home_by_valid CHECK (
        home_by_min IS NULL
        OR (home_by_min BETWEEN 0 AND 1410 AND home_by_min % 30 = 0))
);
CREATE INDEX participant_meeting_idx ON participant (meeting_id);
CREATE INDEX participant_member_idx ON participant (member_id);
CREATE UNIQUE INDEX participant_member_once ON participant (meeting_id, member_id)
    WHERE member_id IS NOT NULL;                              -- 한 회원은 모임에 한 번만

-- 참여자 출발 좌표 (개인정보: 14일 뒤 삭제)
CREATE TABLE participant_location (
    participant_id      BIGINT          PRIMARY KEY
                        REFERENCES participant(id) ON DELETE CASCADE,
    point               geometry(Point, 4326) NOT NULL,
    location_version    INTEGER         NOT NULL DEFAULT 1,
    delete_after        TIMESTAMPTZ     NOT NULL
);
CREATE INDEX participant_location_delete_idx ON participant_location (delete_after);

-- 참여자가 제안한 목적·장소
CREATE TABLE participant_suggestion (
    id                  BIGSERIAL       PRIMARY KEY,
    participant_id      BIGINT          NOT NULL REFERENCES participant(id) ON DELETE CASCADE,
    kind                VARCHAR(16)     NOT NULL,
    value               VARCHAR(40)     NOT NULL,
    label               VARCHAR(60)     NOT NULL,
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT now(),
    UNIQUE (participant_id, kind, value)
);
CREATE INDEX participant_suggestion_participant_idx ON participant_suggestion (participant_id);

-- 모임 초대 (방장이 친구를 초대)
CREATE TABLE meeting_invite (
    meeting_id          BIGINT          NOT NULL REFERENCES meeting(id) ON DELETE CASCADE,
    member_id           BIGINT          NOT NULL REFERENCES member(id) ON DELETE CASCADE,
    invited_by          BIGINT          REFERENCES member(id) ON DELETE SET NULL,
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT now(),
    PRIMARY KEY (meeting_id, member_id)
);
CREATE INDEX meeting_invite_member_idx ON meeting_invite (member_id);

-- 회원 ↔ 모임 연결 ("내 모임" 목록)
CREATE TABLE member_meeting_link (
    member_id           BIGINT          NOT NULL REFERENCES member(id) ON DELETE CASCADE,
    meeting_id          BIGINT          NOT NULL REFERENCES meeting(id) ON DELETE CASCADE,
    share_token         VARCHAR(64)     NOT NULL,
    linked_at           TIMESTAMPTZ     NOT NULL DEFAULT now(),
    PRIMARY KEY (member_id, meeting_id)
);


-- =====================================================================
-- 3. 추천
-- =====================================================================

-- 추천 요청 (비동기 작업 단위, 입력·버전 기록)
CREATE TABLE recommendation (
    id                  VARCHAR(32)     PRIMARY KEY,
    method              VARCHAR(16)     NOT NULL
                        CHECK (method IN ('PURPOSE_FIT', 'MIDPOINT')),
    status              VARCHAR(16)     NOT NULL
                        CHECK (status IN ('PENDING', 'RUNNING', 'DONE', 'PARTIAL', 'FAILED')),
    stage               VARCHAR(16)     NOT NULL DEFAULT 'QUEUED',   -- 진행 단계
    error_code          VARCHAR(40),
    error_message       VARCHAR(300),
    subpurpose_code     VARCHAR(40)     NOT NULL,
    input_snapshot      JSONB           NOT NULL,                    -- 요청 당시 입력값
    policy_version      VARCHAR(32),
    scoring_version     VARCHAR(32),
    graph_version       VARCHAR(32),
    analysis_version    VARCHAR(32),
    data_as_of          VARCHAR(10),
    transit_provider    VARCHAR(16),                                 -- KAKAO / ESTIMATE
    route_calls         INTEGER         NOT NULL DEFAULT 0,          -- 외부 경로 API 호출 수
    place_calls         INTEGER         NOT NULL DEFAULT 0,          -- 외부 장소 API 호출 수
    result_count        INTEGER,
    stale               BOOLEAN         NOT NULL DEFAULT false,      -- 조건 변경으로 낡음
    created_at          TIMESTAMPTZ     NOT NULL,
    started_at          TIMESTAMPTZ,
    finished_at         TIMESTAMPTZ,
    meeting_id          BIGINT          REFERENCES meeting(id) ON DELETE CASCADE  -- NULL = 빠른 추천
);
CREATE INDEX recommendation_created_idx ON recommendation (created_at);
CREATE INDEX recommendation_meeting_idx ON recommendation (meeting_id, created_at DESC);
CREATE INDEX recommendation_status_idx ON recommendation (status)
    WHERE status IN ('PENDING', 'RUNNING');
CREATE UNIQUE INDEX recommendation_one_active_per_meeting ON recommendation (meeting_id)
    WHERE meeting_id IS NOT NULL AND status IN ('PENDING', 'RUNNING');  -- 모임당 진행 중 추천 1개

-- 모임 ↔ 확정 추천 (meeting 과 recommendation 이 서로 참조하므로 나중에 추가)
ALTER TABLE meeting
    ADD CONSTRAINT meeting_confirmed_recommendation_id_fkey
    FOREIGN KEY (confirmed_recommendation_id) REFERENCES recommendation(id) ON DELETE SET NULL;

-- 추천 후보 역 (표시 순위 또는 제외 사유 중 하나만)
CREATE TABLE recommendation_candidate (
    id                  BIGSERIAL       PRIMARY KEY,
    recommendation_id   VARCHAR(32)     NOT NULL REFERENCES recommendation(id) ON DELETE CASCADE,
    station_group_id    VARCHAR(16)     NOT NULL REFERENCES station_group(id),
    display_rank        INTEGER,
    score_a             NUMERIC(5,1),
    final_score         NUMERIC(5,1),
    estimated_minutes   JSONB           NOT NULL,             -- 참여자별 예상 이동시간
    benefit_codes       TEXT[]          NOT NULL DEFAULT '{}'::text[],
    excluded_reason     VARCHAR(32),
    nearby_rank         INTEGER,
    balanced_rank       INTEGER         CHECK (balanced_rank BETWEEN 1 AND 5),  -- 균형 순위 (V21)
    CHECK ((display_rank IS NULL) = (excluded_reason IS NOT NULL))
);
CREATE INDEX recommendation_candidate_rec_idx ON recommendation_candidate (recommendation_id);

-- 후보별 평가 지표 (점수 근거)
CREATE TABLE recommendation_metric (
    candidate_id        BIGINT          NOT NULL
                        REFERENCES recommendation_candidate(id) ON DELETE CASCADE,
    metric_code         VARCHAR(48)     NOT NULL,
    raw_value           NUMERIC(10,3),
    score               NUMERIC(5,1),
    status              VARCHAR(16)     NOT NULL,
    quality             VARCHAR(16)     NOT NULL,
    PRIMARY KEY (candidate_id, metric_code)
);

-- 장소 투표 (참여자당 추천 1건에 한 표)
CREATE TABLE meeting_vote (
    recommendation_id   VARCHAR(32)     NOT NULL REFERENCES recommendation(id) ON DELETE CASCADE,
    participant_id      BIGINT          NOT NULL REFERENCES participant(id) ON DELETE CASCADE,
    station_group_id    VARCHAR(16)     NOT NULL,
    voted_at            TIMESTAMPTZ     NOT NULL DEFAULT now(),
    PRIMARY KEY (recommendation_id, participant_id)
);


-- =====================================================================
-- 5. 운영
-- =====================================================================

-- 외부 API 일일 사용량 (카카오 일일 한도 관리)
CREATE TABLE external_api_usage (
    provider            VARCHAR(16)     NOT NULL,
    api                 VARCHAR(16)     NOT NULL,
    usage_date          DATE            NOT NULL,
    calls               INTEGER         NOT NULL DEFAULT 0 CHECK (calls >= 0),
    quota_hit           BOOLEAN         NOT NULL DEFAULT false,
    updated_at          TIMESTAMPTZ     NOT NULL DEFAULT now(),
    PRIMARY KEY (provider, api, usage_date)
);

-- 데이터 파이프라인 적재 기록
CREATE TABLE pipeline_load_log (
    id                  BIGSERIAL       PRIMARY KEY,
    dataset             VARCHAR(48)     NOT NULL,
    version             VARCHAR(32)     NOT NULL,
    row_counts          JSONB           NOT NULL,
    loaded_at           TIMESTAMPTZ     NOT NULL DEFAULT now()
);
