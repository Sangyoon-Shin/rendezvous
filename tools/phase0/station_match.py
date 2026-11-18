"""Phase 0: 역 좌표 파일(전국도시철도역사정보표준데이터)과 도시철도 노선별 경유역 API 의 역 이름 대조.

입력:
  - data/raw/ 아래의 '*도시철도역사정보*.xlsx' (공공데이터포털에서 사용자가 내려받은 파일)
  - 경유역 API (DATA_GO_KR_SERVICE_KEY 필요, 1회 호출)
출력: docs/phase0/results/station-match.json (집계와 불일치 역 이름 목록만)

사용법:  python tools/phase0/station_match.py
"""
from __future__ import annotations

import collections
import re
import urllib.parse

from common import ROOT, http_json, key_or_none, load_env, write_result
from xlsx_read import read_rows

ROUTE_API = "https://apis.data.go.kr/1613000/UrbanRailwayLinespecificStation/getUrbanRailwayLinespecificStation"
CAPITAL_ADDR = re.compile(r"(서울|인천|경기)")
BBOX = (36.8, 38.4, 126.3, 127.9)  # 수도권 대략 범위 (위도 min/max, 경도 min/max)


def norm(name: str) -> str:
    """'[노선]', '(부역명)', 공백, 가운뎃점, 끝의 '역'을 없앤다."""
    s = re.sub(r"\[.*?\]", "", name)
    s = re.sub(r"\(.*?\)", "", s)
    s = s.replace(" ", "").replace("·", "")
    return s[:-1] if s.endswith("역") and len(s) > 2 else s


def in_bbox(lat: str, lon: str) -> bool:
    try:
        la, lo = float(lat), float(lon)
    except ValueError:
        return False
    return BBOX[0] < la < BBOX[1] and BBOX[2] < lo < BBOX[3]


def route_stations(key: str, opr_ymd: str = "20251101") -> list[dict]:
    """numOfRows 는 1000 이하만 허용 (2000 이면 HTTP 200 + Error 51 INVALID_PARAMETER, 2026-11-18 확인)."""
    out: list[dict] = []
    page = 1
    while True:
        params = {"serviceKey": urllib.parse.unquote(key), "pageNo": page, "numOfRows": 1000, "opr_ymd": opr_ymd,
                  "sarea_nm": "수도권", "dataType": "JSON"}
        status, body, _, err = http_json(ROUTE_API + "?" + urllib.parse.urlencode(params), timeout=60)
        if status != 200 or not body or "Response" not in body:
            raise SystemExit(f"경유역 API 실패: HTTP {status} {err} {str(body)[:200]}")
        b = body["Response"]["body"]
        items = b["items"]["item"]
        items = items if isinstance(items, list) else [items]
        out.extend(items)
        if not items or len(out) >= int(b.get("totalCount", len(out))):
            return out
        page += 1


def main() -> None:
    files = sorted((ROOT / "data" / "raw").glob("*도시철도역사정보*.xlsx"))
    if not files:
        raise SystemExit("data/raw/ 에 '*도시철도역사정보*.xlsx' 파일이 없음")
    rows = read_rows(str(files[-1]))
    header, records = rows[0], [dict(zip(rows[0], r)) for r in rows[1:]]
    capital = [r for r in records if CAPITAL_ADDR.match(r.get("역사도로명주소", ""))]
    bad_coord = [r for r in capital if not in_bbox(r.get("역위도", ""), r.get("역경도", ""))]

    key = key_or_none(load_env(), "DATA_GO_KR_SERVICE_KEY")
    if not key:
        raise SystemExit("DATA_GO_KR_SERVICE_KEY 가 비어 있음")
    api = route_stations(key)

    file_names = {norm(r["역사명"]) for r in capital}
    api_names = {norm(r["sttn_nm"]) for r in api}
    matched_rows = sum(norm(r["sttn_nm"]) in file_names for r in api)
    result = {
        "file": files[-1].name, "fileColumns": header,
        "fileRowsTotal": len(records), "fileRowsCapital": len(capital),
        "badCoordinates": [(r["역사명"], r["노선명"]) for r in bad_coord],
        "transferTypes": dict(collections.Counter(r["환승역구분"] for r in capital)),
        "fileLineNames": sorted({r["노선명"] for r in capital}),
        "fileDataDates": dict(collections.Counter(r["데이터기준일자"] for r in capital).most_common(5)),
        "routeApiRows": len(api), "routeApiGroups": len({r["rte_id"] for r in api}),
        "uniqueNames": {"file": len(file_names), "routeApi": len(api_names)},
        "routeApiRowMatchRate": round(matched_rows / len(api), 3),
        "onlyInRouteApi": sorted(api_names - file_names),
        "onlyInFile": sorted(file_names - api_names),
    }
    path = write_result("station-match", result)
    print(f"수도권 {len(capital)}역, 좌표 이상 {len(bad_coord)}, 경유역 행 매칭률 {result['routeApiRowMatchRate']}")
    print(f"경유역에만: {result['onlyInRouteApi']}")
    print(f"파일에만: {result['onlyInFile']}")
    print(f"결과: {path.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
