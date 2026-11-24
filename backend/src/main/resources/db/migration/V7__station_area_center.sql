-- D-36: 후보의 상권 중심. 역에서 걸어갈 만한 거리(직선 700m) 안에 역 중심보다 확실히 큰 음식점 밀집이 있으면
-- 그 지점을 도착점·지표 기준으로 쓴다. 없으면 NULL → 역 좌표(point)가 상권 중심.
-- 파이프라인(load_stage1)이 채운다.
ALTER TABLE station_group
    ADD COLUMN area_point        geometry(Point, 4326),
    ADD COLUMN area_walk_minutes NUMERIC(4, 1);   -- 역 → 상권 중심 도보 추정 (직선 × 1.3 ÷ 75m/분)
