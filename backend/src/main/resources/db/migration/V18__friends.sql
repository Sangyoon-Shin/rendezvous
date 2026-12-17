-- W-4 친구 · 그룹 · 초대 (specs/002-friends plan R1 ~ R3, R5).
-- 친구에게 보이는 건 닉네임과 친구 코드뿐이다. 회원이 탈퇴하면 아래 행은 모두 함께 지워진다 (CASCADE).

-- 친구 코드: 8자, 헷갈리는 글자(0 · O · 1 · I) 없음. 처음 친구 화면을 열 때 만든다 (R1)
ALTER TABLE member ADD COLUMN friend_code VARCHAR(8) UNIQUE;

-- 친구 관계: 서로 같은 한 줄 (작은 id · 큰 id) (R2)
CREATE TABLE friendship (
    member_low  BIGINT      NOT NULL REFERENCES member (id) ON DELETE CASCADE,
    member_high BIGINT      NOT NULL REFERENCES member (id) ON DELETE CASCADE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (member_low, member_high),
    CONSTRAINT friendship_order_chk CHECK (member_low < member_high)
);
CREATE INDEX friendship_high_idx ON friendship (member_high);

-- 친구 요청: 수락 · 거절 · 취소하면 지운다
CREATE TABLE friend_request (
    from_member BIGINT      NOT NULL REFERENCES member (id) ON DELETE CASCADE,
    to_member   BIGINT      NOT NULL REFERENCES member (id) ON DELETE CASCADE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (from_member, to_member),
    CONSTRAINT friend_request_self_chk CHECK (from_member <> to_member)
);
CREATE INDEX friend_request_to_idx ON friend_request (to_member);

-- 그룹: 만든 사람만 본다. 한 친구가 여러 그룹에 들어갈 수 있다 (R3)
CREATE TABLE friend_group (
    id           BIGSERIAL   PRIMARY KEY,
    owner_member BIGINT      NOT NULL REFERENCES member (id) ON DELETE CASCADE,
    name         VARCHAR(12) NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT friend_group_name_once UNIQUE (owner_member, name)
);
CREATE TABLE friend_group_member (
    group_id      BIGINT NOT NULL REFERENCES friend_group (id) ON DELETE CASCADE,
    friend_member BIGINT NOT NULL REFERENCES member (id) ON DELETE CASCADE,
    PRIMARY KEY (group_id, friend_member)
);

-- 모임 초대: 방장이 친구를 초대하면 그 회원의 내 모임에 보인다 (R5). 참여하면 일반 참여로 보인다
CREATE TABLE meeting_invite (
    meeting_id  BIGINT      NOT NULL REFERENCES meeting (id) ON DELETE CASCADE,
    member_id   BIGINT      NOT NULL REFERENCES member (id) ON DELETE CASCADE,
    invited_by  BIGINT      REFERENCES member (id) ON DELETE SET NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (meeting_id, member_id)
);
CREATE INDEX meeting_invite_member_idx ON meeting_invite (member_id);
