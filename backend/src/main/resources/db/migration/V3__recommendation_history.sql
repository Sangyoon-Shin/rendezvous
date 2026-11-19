-- 명세서 v2.5 14.2·17.1: 추천 작업과 결과 기록 (1단계 프로토타입 범위, stage1-decisions D-28).
--
-- 저장하는 것: 우리가 계산한 값만 (작업 상태, 버전, 입력 스냅샷, 후보 역·순위·점수·지표, 그래프 추정 시간, 제외 사유).
-- 저장하지 않는 것 (명세서 17.4 — 외부 제공자 약관 확인 전):
--   카카오 경로·이동시간·환승·도보·구간 좌표, 카카오 장소 검색 결과, 그것으로 판단한 이동 제한 통과 여부.
-- 개인정보 (15.2): 출발 좌표·이름·장소 이름은 넣지 않는다. 출발지는 "○○역 근처" 표시만.
-- 1단계에는 모임(meeting)이 없어 meeting_id 는 두지 않는다 (4단계에서 추가).

CREATE TABLE recommendation (
    id               VARCHAR(32)  PRIMARY KEY,               -- 작업 id (24자 난수)
    method           VARCHAR(16)  NOT NULL CHECK (method IN ('PURPOSE_FIT', 'MIDPOINT')),
    status           VARCHAR(16)  NOT NULL CHECK (status IN ('PENDING', 'RUNNING', 'DONE', 'PARTIAL', 'FAILED')),
    stage            VARCHAR(16)  NOT NULL DEFAULT 'QUEUED',
    error_code       VARCHAR(40),
    error_message    VARCHAR(300),
    subpurpose_code  VARCHAR(40)  NOT NULL,
    input_snapshot   JSONB        NOT NULL,                  -- 좌표·이름 없음
    policy_version   VARCHAR(32),
    scoring_version  VARCHAR(32),
    graph_version    VARCHAR(32),
    analysis_version VARCHAR(32),
    data_as_of       VARCHAR(10),
    transit_provider VARCHAR(16),
    route_calls      INTEGER      NOT NULL DEFAULT 0,         -- 16.3 api_calls
    place_calls      INTEGER      NOT NULL DEFAULT 0,
    result_count     INTEGER,
    stale            BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at       TIMESTAMPTZ  NOT NULL,
    started_at       TIMESTAMPTZ,
    finished_at      TIMESTAMPTZ
);
CREATE INDEX recommendation_status_idx ON recommendation (status) WHERE status IN ('PENDING', 'RUNNING');
CREATE INDEX recommendation_created_idx ON recommendation (created_at);

-- 축소 단계에 남은 후보 역 (결과에 나온 곳 + 제외된 곳). 22장 분석용
CREATE TABLE recommendation_candidate (
    id                BIGSERIAL    PRIMARY KEY,
    recommendation_id VARCHAR(32)  NOT NULL REFERENCES recommendation (id) ON DELETE CASCADE,
    station_group_id  VARCHAR(16)  NOT NULL REFERENCES station_group (id),
    display_rank      INTEGER,                                -- 결과 카드 순위 (제외면 NULL)
    score_a           NUMERIC(5, 1),
    final_score       NUMERIC(5, 1),
    estimated_minutes JSONB        NOT NULL,                  -- 참여자 순서대로 그래프 추정 시간 (화면·API 에 내보내지 않음, 8.5)
    benefit_codes     TEXT[]       NOT NULL DEFAULT '{}',     -- 우리 지표로만 판정한 이점 문구 코드
    excluded_reason   VARCHAR(32),                            -- BLOCKED_BY_LIMIT, ROUTE_NOT_FOUND, … , NOT_SELECTED
    CHECK ((display_rank IS NULL) = (excluded_reason IS NOT NULL))
);
CREATE INDEX recommendation_candidate_rec_idx ON recommendation_candidate (recommendation_id);

-- 추천 시점의 지표 값 스냅샷 (명세서 17.1 recommendation_metric)
CREATE TABLE recommendation_metric (
    candidate_id BIGINT       NOT NULL REFERENCES recommendation_candidate (id) ON DELETE CASCADE,
    metric_code  VARCHAR(48)  NOT NULL,
    raw_value    NUMERIC(10, 3),
    score        NUMERIC(5, 1),
    status       VARCHAR(16)  NOT NULL,
    quality      VARCHAR(16)  NOT NULL,
    PRIMARY KEY (candidate_id, metric_code)
);
