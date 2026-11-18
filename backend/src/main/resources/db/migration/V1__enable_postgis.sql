-- 명세서 v2.2 17.3: 공간 데이터는 PostGIS 로 저장한다.
-- 도메인 테이블은 각 기능 단계에서 별도 마이그레이션으로 추가한다.
CREATE EXTENSION IF NOT EXISTS postgis;
