-- 경로 조회 한도가 찼을 때의 예상 시간에 쓰는 수도권 버스 노선망 (D-110).
-- Python 파이프라인만 쓰고(전체 교체) Spring 은 읽기만 한다. 적재: python -m pipeline.db.load_stage1
CREATE TABLE bus_stop (
    id   INTEGER      PRIMARY KEY,                 -- bus_network.json 의 정류장 순번 (0부터)
    name VARCHAR(200) NOT NULL,
    lat  DOUBLE PRECISION NOT NULL,
    lon  DOUBLE PRECISION NOT NULL
);

CREATE TABLE bus_route (
    id             INTEGER       PRIMARY KEY,
    name           VARCHAR(100)  NOT NULL,
    region         VARCHAR(20)   NOT NULL,
    wait_minutes   NUMERIC(4, 1) NOT NULL CHECK (wait_minutes > 0),
    stop_ids       INTEGER[]     NOT NULL,         -- 지나는 순서대로 bus_stop.id
    offset_tenths  INTEGER[]     NOT NULL,         -- 첫 정류장부터 걸린 시간 (0.1분)
    CHECK (cardinality(stop_ids) = cardinality(offset_tenths))
);
