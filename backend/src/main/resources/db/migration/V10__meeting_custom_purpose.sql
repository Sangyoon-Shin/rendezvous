-- D-40: 모임 목적 직접 입력의 해석 결과. 사용자가 쓴 원문은 저장하지 않는다.
-- 셋 다 NULL 이면 버튼으로 고른 목적만 쓴다.
ALTER TABLE meeting
    ADD COLUMN custom_theme_code VARCHAR(24),   -- 업종 테마 코드 (purpose/custom-purposes.json, 없으면 NULL)
    ADD COLUMN custom_keyword    VARCHAR(20),   -- 가게 검색어
    ADD COLUMN custom_source     VARCHAR(16);   -- DICTIONARY | LLM | FALLBACK
