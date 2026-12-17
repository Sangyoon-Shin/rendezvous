-- W-4 친구 즐겨찾기 (상윤 12-17: 친구 목록 · 즐겨찾기 · 그룹은 따로 관리). 내가 표시하고 나만 본다.
-- 친구를 끊으면 서로의 즐겨찾기도 지운다 (서비스에서), 탈퇴하면 CASCADE.
CREATE TABLE friend_favorite (
    owner_member  BIGINT      NOT NULL REFERENCES member (id) ON DELETE CASCADE,
    friend_member BIGINT      NOT NULL REFERENCES member (id) ON DELETE CASCADE,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (owner_member, friend_member)
);
