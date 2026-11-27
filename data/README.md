# data/

원천 데이터와 가공 결과를 두는 폴더다. **`build/*.json` 과 이 README 만 git 에 올라간다** (`.gitignore`).

| 폴더 | 내용 | git |
|---|---|---|
| `raw/` | 공공데이터포털 등에서 직접 내려받은 원천 파일 | 제외 (용량·라이선스) |
| `raw/api/` | 공공 API 응답 캐시 (경유역 정보 `route_stations_*.json`, TAGO 역 검색 `tago/search/`, 시간표 `tago/schedule/`) — `pipeline.subway.fetch_sources`가 만들고, 있으면 다시 받지 않음 | 제외 |
| `build/` | 파이프라인 산출물 (`subway_graph.json`, `station_metrics.json` 등) — 새 PC 에서 바로 적재하도록 JSON 만 올림 (공공데이터·OpenStreetMap 가공값, 카카오 값 없음) | `*.json` 포함 |
| `private/` | 외부 제공자 값이 담긴 분석 결과 (예: 경로 API 쌍별 이동시간) | 제외 (약관 확인 전 저장 금지, 명세서 17.4) |

## `raw/`에 넣어야 하는 파일

| 파일 | 출처 | 쓰는 곳 |
|---|---|---|
| `*도시철도역사정보*.xlsx` | 공공데이터포털 "전국도시철도역사정보표준데이터" → 파일데이터 정보 → 다운로드 | `tools/phase0/station_match.py`, 지하철 그래프 |
| `소상공인시장진흥공단_상가(상권)정보_{서울,경기,인천}_*.csv` | 공공데이터포털 "소상공인시장진흥공단_상가(상권)정보" → 파일데이터 (zip 안의 시도별 CSV) | `pipeline.places.station_metrics` 역 주변 상가 지표 (D-55) |

파일 이름은 바꾸지 않아도 된다. 스크립트는 이름 패턴으로 찾고, 여러 개면 가장 마지막(이름순) 파일을 쓴다.
