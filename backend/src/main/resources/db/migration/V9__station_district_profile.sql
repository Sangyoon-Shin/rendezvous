-- D-39: 추천 카드의 상권 특징. 상가 밀집으로 찾은 상권(pipeline/places/districts.py)을 역의 도착점에 연결한 결과.
-- 공공 상가 데이터에서 규칙으로 만든 문장이다 (외부 API 결과 아님). 파이프라인(load_stage1)이 비우고 다시 채운다.
CREATE TABLE station_district_profile (
    station_group_id VARCHAR(16)  PRIMARY KEY REFERENCES station_group (id) ON DELETE CASCADE,
    district_name    VARCHAR(100) NOT NULL,             -- 예: 부평역 일대
    description      TEXT         NOT NULL,             -- 강점 → 추천 목적 → 아쉬운 점 한 문단
    purposes         JSONB        NOT NULL,             -- 잘 맞는 목적 (최대 2개, 예: ["술자리","친목"])
    analysis_version VARCHAR(32)  NOT NULL
);
