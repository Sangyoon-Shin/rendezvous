-- 명세서 15장·17.1: 모임·참여자·원본 좌표 (4단계 기능 부분, stage1-decisions D-33).
-- 토큰은 해시(SHA-256 hex)만 저장한다. 원본 좌표는 participant_location 에만 두고 어떤 응답에도 내보내지 않는다.

CREATE TABLE meeting (
    id               BIGSERIAL    PRIMARY KEY,
    share_token_hash CHAR(64)     NOT NULL UNIQUE,
    host_token_hash  CHAR(64)     NOT NULL UNIQUE,
    title            VARCHAR(40),
    subpurpose_code  VARCHAR(40)  NOT NULL,
    constraints      JSONB        NOT NULL DEFAULT '{}'::jsonb,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    expires_at       TIMESTAMPTZ  NOT NULL                -- 원본 좌표 삭제 시점 (생성 + 14일 [가설], 15.2)
);

CREATE TABLE participant (
    id                  BIGSERIAL    PRIMARY KEY,
    meeting_id          BIGINT       NOT NULL REFERENCES meeting (id) ON DELETE CASCADE,
    token_hash          CHAR(64)     NOT NULL UNIQUE,
    nickname            VARCHAR(20)  NOT NULL,
    display_location    VARCHAR(60),                      -- 공유용 표시 "○○역 근처" (15.2)
    preference          VARCHAR(16)  NOT NULL DEFAULT 'OPTIMAL',
    max_travel_minutes  INTEGER      NOT NULL DEFAULT 60,
    max_transfers       INTEGER,
    max_walking_minutes INTEGER,
    version             INTEGER      NOT NULL DEFAULT 1,  -- 정보가 바뀔 때마다 +1 (추천 결과 stale 판정, 14.3)
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (meeting_id, nickname)
);
CREATE INDEX participant_meeting_idx ON participant (meeting_id);

-- 서버 전용. 응답·로그·스냅샷에 넣지 않는다 (15.2, 14.2)
CREATE TABLE participant_location (
    participant_id   BIGINT       PRIMARY KEY REFERENCES participant (id) ON DELETE CASCADE,
    point            geometry(Point, 4326) NOT NULL,
    location_version INTEGER      NOT NULL DEFAULT 1,
    delete_after     TIMESTAMPTZ  NOT NULL
);
CREATE INDEX participant_location_delete_idx ON participant_location (delete_after);

-- 추천 기록을 모임에 연결하고, 모임당 실행 중 작업은 1개만 (14.3)
ALTER TABLE recommendation ADD COLUMN meeting_id BIGINT REFERENCES meeting (id) ON DELETE CASCADE;
CREATE UNIQUE INDEX recommendation_one_active_per_meeting
    ON recommendation (meeting_id) WHERE meeting_id IS NOT NULL AND status IN ('PENDING', 'RUNNING');
CREATE INDEX recommendation_meeting_idx ON recommendation (meeting_id, created_at DESC);
