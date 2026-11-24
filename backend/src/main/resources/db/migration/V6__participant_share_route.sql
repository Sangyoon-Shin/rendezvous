-- D-35: 참여자 본인이 동의하면 다른 참여자에게 자기 이동 경로(구간·좌표)를 보여 준다.
-- 기본은 비공개(false). 추천 입력이 아니므로 바꿔도 version(stale 판정)은 올리지 않는다.
ALTER TABLE participant ADD COLUMN share_route BOOLEAN NOT NULL DEFAULT FALSE;
