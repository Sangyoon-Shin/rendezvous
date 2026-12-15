-- W-5 모임 시간 조율 (specs/003-schedule data-model.md). 새 테이블 없이 모임 · 참여자에 칸을 더한다 (research R2).
-- 시각은 자정부터의 분(30의 배수, 끝은 1440 = 24:00 허용), 날짜는 한국 시간 기준 벽시계 날짜 (research R3).
ALTER TABLE meeting
    ADD COLUMN schedule_mode     VARCHAR(8),     -- POLL(참여자와 함께 정하기) | HOST(방장이 정하기) | NULL(예전 모임 · 방식 없음)
    ADD COLUMN candidate_dates   DATE[],         -- POLL 후보 날짜 (오름차순)
    ADD COLUMN time_date         DATE,           -- 확정된 약속 날짜 (NULL = 확정 전)
    ADD COLUMN time_start_min    SMALLINT,
    ADD COLUMN time_end_min      SMALLINT,
    ADD COLUMN time_confirmed_at TIMESTAMPTZ,
    ADD CONSTRAINT meeting_schedule_mode_chk CHECK (schedule_mode IN ('POLL', 'HOST')),
    ADD CONSTRAINT meeting_time_all_or_none_chk CHECK (
        (time_date IS NULL) = (time_start_min IS NULL) AND (time_date IS NULL) = (time_end_min IS NULL)),
    ADD CONSTRAINT meeting_time_range_chk CHECK (time_start_min IS NULL OR (
        time_start_min % 30 = 0 AND time_end_min % 30 = 0 AND time_start_min >= 0
        AND time_start_min < time_end_min AND time_end_min <= 1440));

-- 가능 시간 응답(POLL)과 참석 표시(HOST). 참여자 행에 붙어 참여자 · 모임 삭제 때 함께 지워진다 (FR-034).
-- 이 칸들을 바꿔도 participant.version 은 올리지 않는다 (추천 입력이 아님).
ALTER TABLE participant
    ADD COLUMN availability    JSONB,
    ADD COLUMN availability_at TIMESTAMPTZ,
    ADD COLUMN attendance      VARCHAR(3),
    ADD COLUMN attendance_at   TIMESTAMPTZ,
    ADD CONSTRAINT participant_attendance_chk CHECK (attendance IN ('YES', 'NO'));
