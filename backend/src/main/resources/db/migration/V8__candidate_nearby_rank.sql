-- D-38: "가까운 곳" 보기의 순위. 큰 번화가 보기 순위(display_rank)와 따로 기록한다 (없으면 NULL).
ALTER TABLE recommendation_candidate ADD COLUMN nearby_rank INTEGER;
