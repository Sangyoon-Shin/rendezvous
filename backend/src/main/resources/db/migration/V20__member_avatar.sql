-- 프로필 사진 (12-21 상윤: MY 에서 사진 올리기 · 기본 캐릭터 고르기).
-- 회원 표와 따로 두어 기존 회원 질의에 큰 값이 딸려 오지 않게 한다. 탈퇴하면 함께 지운다.
CREATE TABLE member_avatar (
    member_id    BIGINT PRIMARY KEY REFERENCES member (id) ON DELETE CASCADE,
    content_type VARCHAR(20) NOT NULL,
    data         BYTEA       NOT NULL,
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);
