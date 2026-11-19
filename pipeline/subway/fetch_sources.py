"""지하철 그래프 원천 데이터를 나눠서 수집한다 (이어받기 가능).

단계
  1. route     : 도시철도 노선별 경유역 정보 (1~2회)
  2. search    : TAGO 역 검색 — 노드 이름마다 1회 (약 640회)
  3. schedule  : TAGO 역별 평일 시간표 — 매칭된 역 × 상·하행 (약 1,500회)

- 응답은 data/raw/api/ 아래에 파일로 저장하고, 이미 있는 것은 다시 받지 않는다.
- 일일 한도 초과(HTTP 429 / 코드 22)를 만나거나 --max-calls 에 닿으면 멈춘다. 다음 날 같은 명령으로 이어서 받는다.
- search·schedule 단계는 그래프(data/build/subway_graph.json)가 먼저 있어야 한다.

실행:  python -m pipeline.subway.fetch_sources [--max-calls 900] [--stage all|route|search|schedule]
"""
from __future__ import annotations

import argparse
import json
import sys
from datetime import date

from pipeline.common import datagokr
from pipeline.subway import tago
from pipeline.subway.build_graph import CORRECTIONS, OUT_GRAPH, ROUTE_DIR

for _s in (sys.stdout, sys.stderr):
    if hasattr(_s, "reconfigure"):
        _s.reconfigure(encoding="utf-8")

ROUTE_API = "https://apis.data.go.kr/1613000/UrbanRailwayLinespecificStation/getUrbanRailwayLinespecificStation"
ROUTE_OPR_YMD = "20251101"


class Budget:
    def __init__(self, limit: int):
        self.limit, self.used = limit, 0

    def take(self) -> bool:
        if self.used >= self.limit:
            return False
        self.used += 1
        return True


def fetch_route(budget: Budget) -> str:
    path = ROUTE_DIR / f"route_stations_{ROUTE_OPR_YMD}.json"
    if path.exists():
        return "캐시 있음"
    rows, page = [], 1
    while True:
        if not budget.take():
            return "호출 한도(--max-calls) 도달"
        # 이 API 는 응답 최상위가 'Response' 이고 numOfRows 최대 1000 (Phase 0 확인)
        body = datagokr.get_json(ROUTE_API, {"pageNo": page, "numOfRows": 1000, "opr_ymd": ROUTE_OPR_YMD,
                                             "sarea_nm": "수도권", "dataType": "JSON"})
        if "Response" not in body:
            raise datagokr.ApiError(f"예상 밖 응답: {str(body)[:120]}")
        b = body["Response"]["body"]
        it = b["items"]["item"]
        rows += it if isinstance(it, list) else [it]
        if len(rows) >= int(b.get("totalCount", len(rows))) or not it:
            break
        page += 1
    ROUTE_DIR.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(rows, ensure_ascii=False), encoding="utf-8")
    return f"{len(rows)}행 저장"


def fetch_search(budget: Budget, graph: dict, aliases: dict) -> tuple[int, int]:
    tago.SEARCH_DIR.mkdir(parents=True, exist_ok=True)
    words = tago.search_keywords(graph["nodes"], aliases)
    todo = [w for w in words if not tago.search_cache_path(w).exists()]
    done = 0
    for w in todo:
        if not budget.take():
            break
        body = datagokr.get_json(f"{tago.TAGO_BASE}/GetKwrdFndSubwaySttnList",
                                 {"subwayStationName": w, "_type": "json", "numOfRows": 100, "pageNo": 1})
        tago.search_cache_path(w).write_text(json.dumps(datagokr.items(body), ensure_ascii=False),
                                             encoding="utf-8")
        done += 1
    return done, len(todo) - done


def fetch_schedule(budget: Budget, graph: dict, aliases: dict) -> tuple[int, int, int]:
    tago.SCHEDULE_DIR.mkdir(parents=True, exist_ok=True)
    mapping, _ = tago.map_nodes(graph["nodes"], aliases)
    todo = [(tid, ud) for tid in sorted(set(mapping.values())) for ud in ("U", "D")
            if not tago.schedule_cache_path(tid, ud).exists()]
    done = 0
    for tid, ud in todo:
        rows, page = [], 1
        while True:
            if not budget.take():
                return done, len(todo) - done, len(mapping)
            body = datagokr.get_json(f"{tago.TAGO_BASE}/GetSubwaySttnAcctoSchdulList",
                                     {"subwayStationId": tid, "dailyTypeCode": tago.DAILY_TYPE,
                                      "upDownTypeCode": ud, "_type": "json", "numOfRows": 500, "pageNo": page})
            got = datagokr.items(body)
            rows += got
            total = int((((body.get("response") or {}).get("body") or {}).get("totalCount")) or len(rows))
            if len(rows) >= total or not got:
                break
            page += 1
        tago.schedule_cache_path(tid, ud).write_text(json.dumps(rows, ensure_ascii=False), encoding="utf-8")
        done += 1
    return done, len(todo) - done, len(mapping)


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--max-calls", type=int, default=900, help="이번 실행에서 쓸 최대 호출 수 (기본 900)")
    ap.add_argument("--stage", choices=["all", "route", "search", "schedule"], default="all")
    args = ap.parse_args()
    budget = Budget(args.max_calls)
    aliases = json.loads(CORRECTIONS.read_text(encoding="utf-8"))["aliases"]
    print(f"[{date.today()}] 호출 예산 {args.max_calls}회")
    try:
        if args.stage in ("all", "route"):
            print(f"1. 경유역: {fetch_route(budget)}")
        if args.stage in ("all", "search", "schedule"):
            if not OUT_GRAPH.exists():
                raise SystemExit("그래프가 없음: 먼저 python -m pipeline.subway.build_graph")
            graph = json.loads(OUT_GRAPH.read_text(encoding="utf-8"))
            if args.stage in ("all", "search"):
                done, left = fetch_search(budget, graph, aliases)
                print(f"2. TAGO 역 검색: 이번 {done}회, 남은 {left}회")
            if args.stage in ("all", "schedule"):
                done, left, mapped = fetch_schedule(budget, graph, aliases)
                print(f"3. TAGO 시간표: 매칭된 역 {mapped}개, 이번 {done}건, 남은 {left}건")
    except datagokr.QuotaExceeded as e:
        print(f"⏸ 일일 한도 초과({e}) — 여기까지 저장됨. 내일 같은 명령으로 이어서 받으세요.")
    print(f"사용한 호출: {budget.used}회")


if __name__ == "__main__":
    main()
