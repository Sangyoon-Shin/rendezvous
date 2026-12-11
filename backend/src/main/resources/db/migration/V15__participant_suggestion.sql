-- W-7 "더 하고 싶은 말" (specs/005-nl-conditions): 모임 전체에 관한 요청을 방장에게 제안으로 남긴다.
-- 원문은 저장하지 않고 구조화한 값만 둔다 (상윤 결정 2026-12-11, 헌법 III). 참여자가 빠지면 함께 지운다.
CREATE TABLE participant_suggestion (
    id             BIGSERIAL    PRIMARY KEY,
    participant_id BIGINT       NOT NULL REFERENCES participant (id) ON DELETE CASCADE,
    kind           VARCHAR(16)  NOT NULL,          -- EXCLUDE_STATION | PURPOSE
    value          VARCHAR(40)  NOT NULL,          -- 역 묶음 id 또는 목적 코드
    label          VARCHAR(60)  NOT NULL,          -- 표시 이름 (역 이름 · 목적 이름)
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (participant_id, kind, value)
);
CREATE INDEX participant_suggestion_participant_idx ON participant_suggestion (participant_id);
