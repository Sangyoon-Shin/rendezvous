-- 001-member: 카카오 로그인 회원 · 내 장소 · 모임/참여자의 회원 연결 (specs/001-member/data-model.md)

-- 회원. 카카오 회원번호와 닉네임만 둔다 (이메일 · 사진 · 카카오 토큰은 저장하지 않음, spec FR-003 · FR-021)
CREATE TABLE member (
    id            BIGSERIAL    PRIMARY KEY,
    kakao_id      VARCHAR(32)  NOT NULL UNIQUE,              -- 개발용 로그인은 'dev-' 접두어
    nickname      VARCHAR(20)  NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    last_login_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- 내 장소 (집 · 회사 등). 본인 출발지 채우기에만 쓰고, 다른 사람 응답 · 로그 · 추천 기록에 넣지 않는다 (FR-025, FR-026)
CREATE TABLE saved_place (
    id           BIGSERIAL    PRIMARY KEY,
    member_id    BIGINT       NOT NULL REFERENCES member (id) ON DELETE CASCADE,
    label        VARCHAR(20)  NOT NULL,
    display_name VARCHAR(100) NOT NULL,
    point        geometry(Point, 4326) NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX saved_place_member_idx ON saved_place (member_id);

-- 방장 회원. 이 버전 이후 새 모임은 서비스에서 필수, 예전 모임은 NULL (주최자 토큰으로 관리)
ALTER TABLE meeting ADD COLUMN owner_member_id BIGINT REFERENCES member (id) ON DELETE SET NULL;
CREATE INDEX meeting_owner_idx ON meeting (owner_member_id);

-- 회원 참여자. 비회원 참여는 NULL. 한 회원은 한 모임에 참여자 하나
ALTER TABLE participant ADD COLUMN member_id BIGINT REFERENCES member (id) ON DELETE SET NULL;
CREATE UNIQUE INDEX participant_member_once ON participant (meeting_id, member_id) WHERE member_id IS NOT NULL;
CREATE INDEX participant_member_idx ON participant (member_id);
