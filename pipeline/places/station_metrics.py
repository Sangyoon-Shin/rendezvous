"""역 주변 상가 지표 — 명세서 v2.5 1단계 (목적 적합도 A, 이점 목록 10.11 의 판정 재료).

입력
  - data/build/subway_graph.json                     (역 좌표·환승 묶음·주소)
  - data/raw/소상공인시장진흥공단_상가(상권)정보_*.csv  (상가 위치·업종, 공공데이터)
출력
  - data/build/station_metrics.json                  (역(환승 묶음)별 지표, git 제외 산출물)
  - docs/graph/station-metrics-report.md             (분포와 상위 역, 이점 기준값 조정용)

거리: 직선거리 × 1.3 ÷ 시속 4.5km 를 도보 시간으로 본다 (명세서 4.3). 도보 5분 = 직선 약 288m.
범위: 수도권 (TEST_REGIONS = 서울·경기·인천, D-34). 지하철 그래프도 수도권 전체.
      상가 CSV 는 범위의 지역 파일이 모두 있어야 한다 (없으면 경계 역의 지표가 작게 나오므로 중단).

실행 (프로젝트 루트):  python -m pipeline.places.station_metrics
"""
from __future__ import annotations

import collections
import csv
import json
import math
import sys
from datetime import datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
GRAPH = ROOT / "data" / "build" / "subway_graph.json"
OUT = ROOT / "data" / "build" / "station_metrics.json"
REPORT = ROOT / "docs" / "graph" / "station-metrics-report.md"

TEST_REGIONS = ("서울", "경기", "인천")    # 추천 범위 (역 주소 앞부분, 상가 CSV 지역명). 넓힐 때 이 값만 바꾼다
# 원천 주소에 시·도가 빠진 역 (구리시 8호선 별내선 연장 구간). 동 이름 → 붙일 앞부분
ADDRESS_PREFIX_FIXES = {"인창동": "경기도 구리시 ", "수택동": "경기도 구리시 "}
WALK_FACTOR, WALK_M_PER_MIN = 1.3, 75     # 명세서 4.3
AREA_M = 500                              # 목적 적합도 A 를 세는 역 반경 (명세서 21.2 1단계)
FIVE_MIN_M = 5 * WALK_M_PER_MIN / WALK_FACTOR   # 도보 5분 ≈ 288m (직선)
CLUSTER_CELL_M = 100                      # 음식점 밀집 지점을 찾는 격자 크기

for _s in (sys.stdout, sys.stderr):
    if hasattr(_s, "reconfigure"):
        _s.reconfigure(encoding="utf-8")

# ---------------------------------------------------------------- 업종 분류

EXCLUDED_SMALL = {"일반 유흥 주점", "무도 유흥 주점", "구내식당"}   # 모임 추천에 맞지 않음
DESSERT_SMALL = {"빵/도넛", "떡/한과", "아이스크림/빙수"}


def classify(mid: str, small: str) -> str | None:
    """음식 대분류 상가를 restaurant / bar / cafe / dessert 로 나눈다. 해당 없으면 None."""
    mid, small = mid.strip(), small.strip()
    if small in EXCLUDED_SMALL:
        return None
    if mid == "주점":
        return "bar"
    if mid == "비알코올":
        return "cafe" if small == "카페" else "dessert"
    if small in DESSERT_SMALL:
        return "dessert"
    return "restaurant"


# ---------------------------------------------------------------- 거리·격자

def to_xy(lat: float, lon: float, lat0: float = 37.55) -> tuple[float, float]:
    """작은 범위용 평면 근사 (미터). 서울 범위에서 오차는 무시할 수준."""
    return (lon * 111_320 * math.cos(math.radians(lat0)), lat * 110_574)


def walk_min(d_m: float) -> float:
    return d_m * WALK_FACTOR / WALK_M_PER_MIN


class GridIndex:
    def __init__(self, cell_m: float = 300):
        self.cell, self.bins = cell_m, collections.defaultdict(list)

    def add(self, x: float, y: float, item) -> None:
        self.bins[(int(x // self.cell), int(y // self.cell))].append((x, y, item))

    def within(self, x: float, y: float, r: float):
        k = int(r // self.cell) + 1
        cx, cy = int(x // self.cell), int(y // self.cell)
        r2 = r * r
        for i in range(cx - k, cx + k + 1):
            for j in range(cy - k, cy + k + 1):
                for px, py, item in self.bins.get((i, j), ()):
                    if (px - x) ** 2 + (py - y) ** 2 <= r2:
                        yield item, math.hypot(px - x, py - y)


# ---------------------------------------------------------------- 입력

def store_files() -> list[Path]:
    """범위 지역의 상가 CSV (지역마다 하나, 최신 연월). 하나라도 없으면 중단."""
    files = []
    for region in TEST_REGIONS:
        found = sorted((ROOT / "data" / "raw").glob(f"소상공인시장진흥공단_상가*정보_{region}_*.csv"))
        if not found:
            raise SystemExit(f"data/raw/ 에 {region} 상가(상권)정보 CSV 가 없음 (data/README.md 참고)")
        files.append(found[-1])
    months = {f.stem.rsplit("_", 1)[-1] for f in files}
    if len(months) != 1:
        raise SystemExit(f"지역별 상가정보 기준 연월이 다름: {sorted(months)} (같은 연월 파일로 맞추기)")
    return files


def region_of(address: str | None) -> str | None:
    """역 주소 → 범위 지역명 (서울특별시·서울시 → 서울). 범위 밖이면 None."""
    return next((r for r in TEST_REGIONS if (address or "").startswith(r)), None)


def load_stores() -> tuple[list[dict], str]:
    files = store_files()
    stores = []
    for f in files:
        with open(f, encoding="utf-8-sig", newline="") as fh:
            for row in csv.DictReader(fh):
                if row["상권업종대분류명"] != "음식":
                    continue
                kind = classify(row["상권업종중분류명"], row["상권업종소분류명"])
                if not kind:
                    continue
                try:
                    lat, lon = float(row["위도"]), float(row["경도"])
                except ValueError:
                    continue
                stores.append({"id": row["상가업소번호"], "name": row["상호명"], "kind": kind,
                               "mid": row["상권업종중분류명"].strip(), "small": row["상권업종소분류명"].strip(),
                               "lat": lat, "lon": lon})
    return stores, ", ".join(f.name for f in files)


def station_groups(graph: dict) -> list[dict]:
    groups = collections.defaultdict(list)
    for n in graph["nodes"]:
        groups[n["group_id"]].append(n)
    out = []
    for gid, members in groups.items():
        address = next((m["address"] for m in members if m.get("address")), None)
        if address and address.split()[0] in ADDRESS_PREFIX_FIXES:
            address = ADDRESS_PREFIX_FIXES[address.split()[0]] + address
        lat = sum(m["lat"] for m in members) / len(members)
        lon = sum(m["lon"] for m in members) / len(members)
        out.append({"groupId": gid, "name": members[0]["name"], "lines": sorted({m["line_name"] for m in members}),
                    "nodeIds": sorted(m["id"] for m in members), "lat": lat, "lon": lon, "address": address})
    return out


# ---------------------------------------------------------------- 지표

def entropy(counter: collections.Counter) -> float:
    total = sum(counter.values())
    return -sum(c / total * math.log(c / total) for c in counter.values() if c) if total else 0.0


def metrics_for(st: dict, index: GridIndex) -> dict:
    x, y = to_xy(st["lat"], st["lon"])
    area = list(index.within(x, y, AREA_M))
    near = [s for s, d in area if d <= FIVE_MIN_M]
    kinds = collections.Counter(s["kind"] for s, _ in area)
    restaurants = [s for s, _ in area if s["kind"] == "restaurant"]

    # 음식점·주점 밀집 지점: 100m 격자 중 가장 많은 칸의 중심
    cells = collections.Counter()
    for s, _ in area:
        if s["kind"] in ("restaurant", "bar"):
            sx, sy = to_xy(s["lat"], s["lon"])
            cells[(int(sx // CLUSTER_CELL_M), int(sy // CLUSTER_CELL_M))] += 1
    if cells:
        (cx, cy), _ = cells.most_common(1)[0]
        center = ((cx + 0.5) * CLUSTER_CELL_M, (cy + 0.5) * CLUSTER_CELL_M)
        around_center = [s for s, _ in index.within(center[0], center[1], FIVE_MIN_M)]
        center_dist = math.hypot(center[0] - x, center[1] - y)
    else:
        around_center, center_dist = [], None

    return {
        "area500": {"restaurant": kinds["restaurant"], "bar": kinds["bar"], "cafe": kinds["cafe"],
                    "dessert": kinds["dessert"], "foodAll": len(area)},
        "restaurantSmallKinds500": len({s["small"] for s in restaurants}),
        "restaurantMidEntropy500": round(entropy(collections.Counter(s["mid"] for s in restaurants)), 3),
        # 이점 목록(10.11) 판정 재료
        "benefitInputs": {
            "menuSmallKinds5min": len({s["small"] for s in near if s["kind"] == "restaurant"}),   # MENU_CHOICE
            "cafesNearFoodCluster5min": sum(1 for s in around_center if s["kind"] == "cafe"),     # CAFE_AFTER
            "barsNearFoodCluster5min": sum(1 for s in around_center if s["kind"] == "bar"),       # SECOND_ROUND
            "walkToFoodClusterMin": round(walk_min(center_dist), 1) if center_dist is not None else None,  # NEAR_EXIT
            "cafes5min": sum(1 for s in near if s["kind"] == "cafe"),                              # CAFE_STAY
            "estimated": True,   # 직선거리 기반 도보 추정 (명세서 4.3, 10.11 규칙 4: 문구에 '약')
        },
    }


def percentile_rank(values: list[float], v: float) -> float:
    if not values:
        return 0.0
    below = sum(1 for x in values if x < v)
    equal = sum(1 for x in values if x == v)
    return round(100 * (below + 0.5 * equal) / len(values), 1)


def build() -> dict:
    if not GRAPH.exists():
        raise SystemExit("그래프가 없음: 먼저 python -m pipeline.subway.build_graph")
    graph = json.loads(GRAPH.read_text(encoding="utf-8"))
    stores, src = load_stores()
    index = GridIndex()
    for s in stores:
        index.add(*to_xy(s["lat"], s["lon"]), s)
    stations = []
    for st in station_groups(graph):
        st["region"] = region_of(st["address"])
        if st["region"]:
            stations.append(st)
    for st in stations:
        st.update(metrics_for(st, index))
    food_all = [st["area500"]["foodAll"] for st in stations]   # 백분위는 범위 전체(수도권) 역 기준
    for st in stations:
        st["commercialActivityPct"] = percentile_rank(food_all, st["area500"]["foodAll"])
    return {"generatedAt": datetime.now().isoformat(timespec="seconds"), "region": "·".join(TEST_REGIONS),
            "regionCounts": {r: sum(1 for s in stations if s["region"] == r) for r in TEST_REGIONS},
            "graphVersion": graph["graphVersion"],
            "storeSource": src, "storeCount": len(stores),
            "params": {"areaM": AREA_M, "fiveMinM": round(FIVE_MIN_M), "walkFactor": WALK_FACTOR,
                       "walkMPerMin": WALK_M_PER_MIN, "excludedSmall": sorted(EXCLUDED_SMALL)},
            "stations": sorted(stations, key=lambda s: -s["area500"]["foodAll"])}


def quantiles(vals: list[float]) -> str:
    v = sorted(vals)
    q = lambda p: v[min(len(v) - 1, int(p * len(v)))]
    return f"{q(0.1)} / {q(0.25)} / {q(0.5)} / {q(0.75)} / {q(0.9)} / {v[-1]}"


def report(m: dict) -> str:
    st = m["stations"]
    bi = lambda k: [s["benefitInputs"][k] for s in st if s["benefitInputs"][k] is not None]
    lines = [
        "# 역 주변 상가 지표 리포트",
        "",
        f"- 범위: **{m['region']}** 역 {len(st)}곳 (환승역은 1곳; "
        + ", ".join(f"{r} {c}곳" for r, c in m["regionCounts"].items()) + f") · 음식 상가 {m['storeCount']:,}곳",
        f"- 상가 원천: {m['storeSource']}",
        "- 상권 활성도 백분위는 범위 전체 역 기준",
        f"- 반경: 목적 적합도 {m['params']['areaM']}m, 도보 5분 = 직선 {m['params']['fiveMinM']}m (직선 × {m['params']['walkFactor']} ÷ {m['params']['walkMPerMin']}m/분)",
        f"- 제외 업종: {', '.join(m['params']['excludedSmall'])}",
        "- 생성: `python -m pipeline.places.station_metrics` (명세서 v2.5 1단계)",
        "",
        "## 분포 (10% / 25% / 50% / 75% / 90% / 최대) — 이점 목록(10.11) 기준값 조정용",
        "",
        "| 지표 | 분포 | 이점 목록 기준 [가설] |",
        "|---|---|---|",
        f"| 반경 500m 음식점 | {quantiles([s['area500']['restaurant'] for s in st])} | A 지표 |",
        f"| 반경 500m 주점 | {quantiles([s['area500']['bar'] for s in st])} | A 지표 |",
        f"| 반경 500m 카페 | {quantiles([s['area500']['cafe'] for s in st])} | A 지표 |",
        f"| 도보 5분 음식점 업종(소분류) 수 | {quantiles(bi('menuSmallKinds5min'))} | `MENU_CHOICE` ≥ 12 |",
        f"| 밀집 지점 도보 5분 카페 | {quantiles(bi('cafesNearFoodCluster5min'))} | `CAFE_AFTER` ≥ 10 |",
        f"| 밀집 지점 도보 5분 주점 | {quantiles(bi('barsNearFoodCluster5min'))} | `SECOND_ROUND` ≥ 20 |",
        f"| 역 → 밀집 지점 도보(분) | {quantiles(bi('walkToFoodClusterMin'))} | `NEAR_EXIT` ≤ 3 |",
        f"| 도보 5분 카페 | {quantiles(bi('cafes5min'))} | `CAFE_STAY` ≥ 25 |",
        "",
        "## 음식·주점·카페가 많은 역 상위 20",
        "",
        "| 역 | 지역 | 노선 | 500m 음식점 | 주점 | 카페 | 업종 수(5분) | 밀집 지점까지 |",
        "|---|---|---|---|---|---|---|---|",
    ]
    for s in st[:20]:
        b = s["benefitInputs"]
        lines.append(f"| {s['name']} | {s['region']} | {', '.join(s['lines'])} | {s['area500']['restaurant']} | "
                     f"{s['area500']['bar']} | {s['area500']['cafe']} | {b['menuSmallKinds5min']} | "
                     f"약 {b['walkToFoodClusterMin']}분 |")
    lines += ["", "## 지역별 상위 5", "", "| 지역 | 역 (500m 음식·주점·카페 합) |", "|---|---|"]
    for r in m["regionCounts"]:
        top = [s for s in st if s["region"] == r][:5]
        lines.append(f"| {r} | " + ", ".join(f"{s['name']} {s['area500']['foodAll']}" for s in top) + " |")
    lines += ["", "## 음식점이 적은 역 하위 10 (후보로는 남지만 목적 적합도가 낮음)", "",
              "| 역 | 지역 | 노선 | 500m 음식점 | 주점 | 카페 |", "|---|---|---|---|---|---|"]
    for s in st[-10:]:
        lines.append(f"| {s['name']} | {s['region']} | {', '.join(s['lines'])} | {s['area500']['restaurant']} | "
                     f"{s['area500']['bar']} | {s['area500']['cafe']} |")
    return "\n".join(lines) + "\n"


def main() -> None:
    m = build()
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(json.dumps(m, ensure_ascii=False, indent=1), encoding="utf-8")
    REPORT.parent.mkdir(parents=True, exist_ok=True)
    REPORT.write_text(report(m), encoding="utf-8")
    print(f"{m['region']} 역 {len(m['stations'])}곳, 음식 상가 {m['storeCount']:,}곳 → {OUT.relative_to(ROOT)}, "
          f"{REPORT.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
