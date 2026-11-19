-- 명세서 v2.5 1단계 C5: 지하철 그래프와 역 주변 상가 지표.
-- 이 테이블들은 Python 파이프라인만 쓴다 (명세서 17.3). Spring 은 읽기만 한다.
-- 적재: python -m pipeline.db.load_stage1  (전체 교체, 여러 번 실행해도 같은 결과)

-- 역(환승 묶음). 1단계 후보 단위이자 출발지 단위. 이후 단계에서 candidate_area 로 옮긴다.
CREATE TABLE station_group (
    id            VARCHAR(16)  PRIMARY KEY,            -- 그래프의 group_id (예: G0037)
    name          VARCHAR(100) NOT NULL,
    point         geometry(Point, 4326) NOT NULL,      -- 소속 노드 좌표의 평균
    address       VARCHAR(300),
    graph_version VARCHAR(32)  NOT NULL
);
CREATE INDEX station_group_point_gix ON station_group USING GIST (point);

-- 노선별 역 노드 (명세서 17.2 transit_hub, 1단계는 SUBWAY 만)
CREATE TABLE transit_hub (
    id               VARCHAR(64)  PRIMARY KEY,         -- 노선코드:역이름 (예: L2:강남)
    type             VARCHAR(16)  NOT NULL CHECK (type IN ('SUBWAY', 'BUS', 'COMPLEX')),
    line_code        VARCHAR(16),
    line_name        VARCHAR(50),
    name             VARCHAR(100) NOT NULL,
    station_group_id VARCHAR(16)  REFERENCES station_group (id),
    point            geometry(Point, 4326) NOT NULL,
    coord_source     VARCHAR(16)  NOT NULL CHECK (coord_source IN ('FILE', 'SUPPLEMENTED', 'OTHER_LINE', 'SHARED')),
                     -- OTHER_LINE: 같은 역 다른 노선 좌표, SHARED: 공유 선로 구간 (원 노선은 source_ids.sharedFrom)
    address          VARCHAR(300),
    source_ids       JSONB        NOT NULL DEFAULT '{}'::jsonb,  -- 좌표 파일 역번호, 경유역 sttn_id, TAGO 역 ID
    route_count      INTEGER,
    ridership        INTEGER,
    graph_version    VARCHAR(32)  NOT NULL
);
CREATE INDEX transit_hub_point_gix ON transit_hub USING GIST (point);
CREATE INDEX transit_hub_group_idx ON transit_hub (station_group_id);

-- 역간 간선 (명세서 8.3 간선 품질 기록)
CREATE TABLE subway_edge (
    id            BIGSERIAL    PRIMARY KEY,
    from_hub      VARCHAR(64)  NOT NULL REFERENCES transit_hub (id),
    to_hub        VARCHAR(64)  NOT NULL REFERENCES transit_hub (id),
    minutes       NUMERIC(6, 2) NOT NULL CHECK (minutes > 0),
    kind          VARCHAR(16)  NOT NULL CHECK (kind IN ('RIDE', 'TRANSFER')),
    time_source   VARCHAR(24)  NOT NULL CHECK (time_source IN ('TIMETABLE', 'DISTANCE_ESTIMATE', 'ASSUMED')),
    estimated     BOOLEAN      NOT NULL,
    sample_count  INTEGER      NOT NULL DEFAULT 0,
    length_m      INTEGER,
    graph_version VARCHAR(32)  NOT NULL,
    UNIQUE (from_hub, to_hub),
    CHECK (estimated = (time_source <> 'TIMETABLE'))
);
CREATE INDEX subway_edge_from_idx ON subway_edge (from_hub);

-- 역 주변 상가 지표 (1단계 목적 적합도 A·이점 목록 10.11 재료). 이후 단계에서 area_metric 으로 옮긴다.
CREATE TABLE station_area_metric (
    station_group_id VARCHAR(16)  NOT NULL REFERENCES station_group (id),
    metric_code      VARCHAR(48)  NOT NULL,
    raw_value        NUMERIC(10, 3),                   -- 계산할 수 없으면 NULL (예: 음식점 없음 → 밀집 지점 도보)
    estimated        BOOLEAN      NOT NULL,            -- 직선거리 기반 도보 추정이면 true (문구에 '약')
    region           VARCHAR(20)  NOT NULL,            -- 1단계 테스트 범위 (서울)
    data_as_of       VARCHAR(10)  NOT NULL,            -- 상가정보 기준 연월 (예: 2026-09)
    analysis_version VARCHAR(32)  NOT NULL,
    PRIMARY KEY (station_group_id, metric_code)
);

-- 적재 이력: 무엇을 언제 넣었는지 (재실행해도 마지막 한 줄만 바뀌지 않고 쌓인다)
CREATE TABLE pipeline_load_log (
    id            BIGSERIAL   PRIMARY KEY,
    dataset       VARCHAR(48) NOT NULL,
    version       VARCHAR(32) NOT NULL,
    row_counts    JSONB       NOT NULL,
    loaded_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);
