-- 001-member US5 내 모임 (research R11): 모임을 여는 공유 토큰은 DB 에 해시만 있어 목록에서 링크를 만들 수 없다.
-- 회원이 만들거나 참여한(또는 연결한) 모임에 한해, 그 회원이 이미 가진 공유 토큰을 회원별로 보관한다.
-- 본인의 내 모임 목록에서만 내려주고, 모임 · 회원이 지워지면 함께 지운다.
CREATE TABLE member_meeting_link (
    member_id   BIGINT       NOT NULL REFERENCES member (id) ON DELETE CASCADE,
    meeting_id  BIGINT       NOT NULL REFERENCES meeting (id) ON DELETE CASCADE,
    share_token VARCHAR(64)  NOT NULL,
    linked_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (member_id, meeting_id)
);
