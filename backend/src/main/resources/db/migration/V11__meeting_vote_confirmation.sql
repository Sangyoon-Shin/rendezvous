-- 후보 투표·확정 (stage1-decisions D-54, 명세서 3.1 "모두 결과 확인" 다음 단계를 앞당김).
--
-- station_group 을 외래 키로 참조하지 않는다: pipeline.db.load_stage1 이 station_group 을 TRUNCATE 로 다시 채우므로
-- 참조가 있으면 적재가 막힌다(recommendation_candidate 와 같은 문제). 대신 투표는 추천 작업에 묶고,
-- 확정한 곳은 역 이름을 함께 남겨 역 데이터가 다시 적재돼도 표시가 유지되게 한다.

-- 참여자 1명당 추천 작업 1개에 한 표 (다른 후보로 바꾸면 덮어씀)
CREATE TABLE meeting_vote (
    recommendation_id VARCHAR(32)  NOT NULL REFERENCES recommendation (id) ON DELETE CASCADE,
    participant_id    BIGINT       NOT NULL REFERENCES participant (id) ON DELETE CASCADE,
    station_group_id  VARCHAR(16)  NOT NULL,           -- 그 추천의 결과 카드에 나온 후보 (서비스에서 확인)
    voted_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (recommendation_id, participant_id)
);

-- 주최자가 확정한 곳 (모임당 1곳, 다시 확정하면 바뀜, 취소하면 NULL)
ALTER TABLE meeting
    ADD COLUMN confirmed_station_group_id  VARCHAR(16),
    ADD COLUMN confirmed_station_name      VARCHAR(60),
    ADD COLUMN confirmed_recommendation_id VARCHAR(32) REFERENCES recommendation (id) ON DELETE SET NULL,
    ADD COLUMN confirmed_at                TIMESTAMPTZ;
