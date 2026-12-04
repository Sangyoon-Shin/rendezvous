# data/

원천 데이터와 가공 결과를 두는 폴더다. **`build/*.json` 과 이 README 만 git 에 올라간다** (`.gitignore`).

| 폴더 | 내용 | git |
|---|---|---|
| `raw/` | 공공데이터포털 등에서 직접 내려받은 원천 파일 | 제외 (용량·라이선스) |
| `raw/api/` | 공공 API 응답 캐시 (경유역 정보 `route_stations_*.json`, TAGO 역 검색 `tago/search/`, 시간표 `tago/schedule/`) — `pipeline.subway.fetch_sources`가 만들고, 있으면 다시 받지 않음 | 제외 |
| `build/` | 파이프라인 산출물 (`subway_graph.json`, `station_metrics.json` 등) — 새 PC 에서 바로 적재하도록 JSON 만 올림. 공공데이터·OpenStreetMap 가공값만 (아래 "`build/` 파일별 출처") | `*.json` 포함 |
| `private/` | 외부 제공자 값이 담긴 분석 결과 (예: 경로 API 쌍별 이동시간) | 제외 (약관 확인 전 저장 금지, 명세서 17.4) |

## `raw/`에 넣어야 하는 파일

| 파일 | 출처 | 쓰는 곳 |
|---|---|---|
| `*도시철도역사정보*.xlsx` | 공공데이터포털 "전국도시철도역사정보표준데이터" → 파일데이터 정보 → 다운로드 | `tools/phase0/station_match.py`, 지하철 그래프 |
| `소상공인시장진흥공단_상가(상권)정보_{서울,경기,인천}_*.csv` | 공공데이터포털 "소상공인시장진흥공단_상가(상권)정보" → 파일데이터 (zip 안의 시도별 CSV) | `pipeline.places.station_metrics` 역 주변 상가 지표 (D-55) |

파일 이름은 바꾸지 않아도 된다. 스크립트는 이름 패턴으로 찾고, 여러 개면 가장 마지막(이름순) 파일을 쓴다.

## `build/` 파일별 출처와 이용 조건

카카오·TMAP·ODsay 같은 상용 API 의 결과는 넣지 않는다 (명세서 17.4). 좌표 보정표(`pipeline/subway/corrections.json`)의 보충 좌표도 OpenStreetMap 에서 가져온다 (2026-12-04 카카오 장소 검색 값에서 교체).

| 파일 | 내용 | 원천 | 이용 조건 |
|---|---|---|---|
| `subway_graph.json` | 수도권 지하철 노드(역 좌표)·간선(역간 시간) | 전국도시철도역사정보표준데이터(공공데이터포털), 국토교통부 TAGO 지하철 정보·시간표, 국토교통부 도시철도 노선별 경유역 정보(공공데이터포털), 좌표 보충 6곳은 OpenStreetMap | 공공데이터: 공공데이터포털 이용허락범위(출처 표시). OSM 좌표: © OpenStreetMap contributors, [ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/) |
| `station_metrics.json` | 역 반경 500m 음식점·주점·카페·여가 업소 수, 상권 활성도 | 소상공인시장진흥공단 상가(상권)정보(공공데이터포털) + 위 역 좌표 | 공공데이터포털 이용허락범위(출처 표시). 역 좌표 일부는 ODbL |
| `theme_counts.json` | 직접 입력 목적의 업종별 가게 수 | 소상공인시장진흥공단 상가(상권)정보 + 역 좌표 | 위와 같음 |
| `districts.json` | 상가 밀집으로 찾은 상권과 설명 문장 | 소상공인시장진흥공단 상가(상권)정보 + 역 좌표 | 위와 같음 |
| `green_counts.json` | 역에서 걸어서 10분 안 공원 수·면적, 한강까지 거리 | OpenStreetMap 공원·한강 (Overpass API) | © OpenStreetMap contributors, [ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/) — 이 파일(파생 데이터베이스)을 다시 배포할 때도 ODbL 과 출처 표시를 따른다. [OSM 저작권 안내](https://www.openstreetmap.org/copyright) |

- 원천 파일과 공공 API 응답 캐시(`raw/`)는 용량·라이선스 때문에 올리지 않는다.
- 화면 바닥글에도 OpenStreetMap 출처를 표시한다.
