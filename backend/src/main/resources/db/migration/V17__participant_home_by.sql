-- 귀가 마감 (specs/006-departure-time, W-8 · D-81).
-- 집 도착 마감 시각만 저장한다(자정부터 분, 30분 단위). 날짜는 약속 날짜 기준으로 해석한다(마감 ≤ 약속 시작이면 다음 날).
-- 참여자 행에 붙어 참여자 · 모임 삭제 때 함께 지워진다. 저장해도 participant.version 은 올리지 않는다(경로와 무관).
-- 출발 · 귀가 시각과 이동 시간은 저장하지 않는다(볼 때마다 계산, 카카오 결과 비저장 — 명세서 17.4).
ALTER TABLE participant
    ADD COLUMN home_by_min SMALLINT,
    ADD COLUMN home_by_at  TIMESTAMPTZ,
    ADD CONSTRAINT participant_home_by_valid
        CHECK (home_by_min IS NULL OR (home_by_min BETWEEN 0 AND 1410 AND home_by_min % 30 = 0)),
    ADD CONSTRAINT participant_home_by_pair
        CHECK ((home_by_min IS NULL) = (home_by_at IS NULL));
