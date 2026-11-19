-- 명세서 16.3: 외부 API 일일 사용량 (stage1-decisions D-29).
-- 우리가 센 호출 수만 저장한다 (외부 응답 내용 없음). 날짜는 한국 시간 기준.
CREATE TABLE external_api_usage (
    provider   VARCHAR(16) NOT NULL,                 -- KAKAO
    api        VARCHAR(16) NOT NULL,                 -- ROUTE(대중교통 경로) | LOCAL(장소·주소 검색)
    usage_date DATE        NOT NULL,
    calls      INTEGER     NOT NULL DEFAULT 0 CHECK (calls >= 0),
    quota_hit  BOOLEAN     NOT NULL DEFAULT FALSE,   -- 제공자가 한도 초과라고 답한 날
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (provider, api, usage_date)
);
