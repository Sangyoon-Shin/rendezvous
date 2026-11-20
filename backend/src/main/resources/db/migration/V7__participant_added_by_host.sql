-- 주최자가 직접 추가한 참여자 (stage1-decisions D-39).
-- 기본 흐름은 주최자가 참여자를 한 명씩 입력하고, 원하는 사람만 공유 링크로 직접 들어와 입력한다.
-- 주최자가 추가한 참여자는 본인 토큰을 받지 않으므로(token_hash 는 버린 난수의 해시) 주최자가 고치고 뺀다.
ALTER TABLE participant ADD COLUMN added_by_host BOOLEAN NOT NULL DEFAULT FALSE;
