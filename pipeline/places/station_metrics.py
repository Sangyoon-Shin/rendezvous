"""역 주변 상가 지표 — 명세서 v2.5 1단계 (목적 적합도 A, 이점 목록 10.11 의 판정 재료).

입력
  - data/build/subway_graph.json                     (역 좌표·환승 묶음·주소)
  - data/raw/소상공인시장진흥공단_상가(상권)정보_*.csv  (상가 위치·업종, 공공데이터)
출력
  - data/build/station_metrics.json                  (역(환승 묶음)별 지표, git 제외 산출물)
  - docs/graph/station-metrics-report.md             (분포와 상위 역, 이점 기준값 조정용)

거리: 직선거리 × 1.3 ÷ 시속 4.5km 를 도보 시간으로 본다 (명세서 4.3). 도보 5분 = 직선 약 288m.
범위: 서울·경기·인천 (REGIONS, D-55). 상권 활성도 백분위도 이 범위의 역끼리 비교한다.

실행 (프로젝트 루트):  python -m pipeline.places.station_metrics
"""
from __future__ import annotations

import collections
import csv
import json
import math
import re
import sys
import unicodedata
from datetime import datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
GRAPH = ROOT / "data" / "build" / "subway_graph.json"
OUT = ROOT / "data" / "build" / "station_metrics.json"
REPORT = ROOT / "docs" / "graph" / "station-metrics-report.md"

REGIONS = ("서울", "경기", "인천")         # 추천 범위 (역 주소 앞부분, D-55). 백엔드 app.recommendation.region 과 맞춘다
REGION_LABEL = "·".join(REGIONS)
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


# ---------------------------------------------------------------- 여가 업종 (D-58: 노래방·스터디·실내 스포츠·보드게임)

# 예술·스포츠 대분류 소분류 → 종류. 헬스장·수영장·테니스장은 모임 장소로 고르는 경우가 드물어 뺀다
LEISURE_SMALL = {
    "노래방": "karaoke",
    "PC방": "pcGame", "전자 게임장": "pcGame",
    "독서실/스터디 카페": "study",
    "볼링장": "bowling", "당구장": "billiards", "탁구장": "tableTennis",
    "골프 연습장": "golf", "스쿼시/라켓볼장": "squash",
}
SPORTS_KINDS = ("bowling", "billiards", "tableTennis", "golf", "squash")
# 보드게임 카페·방탈출은 별도 분류가 없어 "기타 오락장" 등에 섞여 있다 → 가게 이름으로 고른다
GAME_NAME = re.compile(r"보드게임|보드카페|방탈출|이스케이프|escape|레드버튼|홈즈앤루팡|더지니어스|비트포비아|키이스케이프",
                       re.IGNORECASE)
GAME_SMALL = {"기타 오락장", "기타 오락관련 서비스업", "카페"}


def classify_leisure(big: str, small: str, name: str) -> str | None:
    """여가 업종 종류. 해당 없으면 None. 음식 지표(classify)와 따로 센다 — 음식 상권 지표가 바뀌지 않게."""
    small = small.strip()
    if small in GAME_SMALL and GAME_NAME.search(name):
        return "boardgame"
    if big == "예술·스포츠":
        return LEISURE_SMALL.get(small)
    return None


# ---------------------------------------------------------------- 거리·격자

def to_xy(lat: float, lon: float, lat0: float = 37.55) -> tuple[float, float]:
    """작은 범위용 평면 근사 (미터). 수도권 범위에서 오차는 무시할 수준."""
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
    """범위 안 시도의 상가정보 CSV (시도마다 가장 최근 것). macOS 가 한글 파일명을 NFD 로 저장해도 찾는다."""
    found: dict[str, Path] = {}
    for f in sorted((ROOT / "data" / "raw").glob("*.csv")):
        name = unicodedata.normalize("NFC", f.name)
        if not name.startswith("소상공인시장진흥공단_상가(상권)정보_"):
            continue
        for region in REGIONS:
            if f"_{region}_" in name:
                found[region] = f   # 이름순 마지막(가장 최근)이 남는다
    missing = [r for r in REGIONS if r not in found]
    if missing:
        raise SystemExit(f"data/raw/ 에 상가(상권)정보 CSV 가 없음: {', '.join(missing)} (data/README.md 참고)")
    return [found[r] for r in REGIONS]


def load_stores() -> tuple[list[dict], str, list[dict]]:
    """음식 상가와 여가 업소(D-58)를 따로 돌려준다."""
    files = store_files()
    stores, leisure = [], []
    for f in files:
        with open(f, encoding="utf-8-sig", newline="") as fh:
            for row in csv.DictReader(fh):
                lk = classify_leisure(row["상권업종대분류명"], row["상권업종소분류명"], row["상호명"])
                if lk:
                    try:
                        leisure.append({"kind": lk, "lat": float(row["위도"]), "lon": float(row["경도"])})
                    except ValueError:
                        pass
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
    return stores, ", ".join(unicodedata.normalize("NFC", f.name) for f in files), leisure


def station_groups(graph: dict) -> list[dict]:
    groups = collections.defaultdict(list)
    for n in graph["nodes"]:
        groups[n["group_id"]].append(n)
    out = []
    for gid, members in groups.items():
        address = next((m["address"] for m in members if m.get("address")), None)
        lat = sum(m["lat"] for m in members) / len(members)
        lon = sum(m["lon"] for m in members) / len(members)
        out.append({"groupId": gid, "name": members[0]["name"], "lines": sorted({m["line_name"] for m in members}),
                    "nodeIds": sorted(m["id"] for m in members), "lat": lat, "lon": lon, "address": address})
    return out


# ---------------------------------------------------------------- 지표

def entropy(counter: collections.Counter) -> float:
    total = sum(counter.values())
    return -sum(c / total * math.log(c / total) for c in counter.values() if c) if total else 0.0


def leisure_for(st: dict, index: GridIndex) -> dict:
    """여가 업소 수: 반경 500m(목적 적합도 A)와 도보 5분(이점 문구 "선택지가 많아요") (D-58)."""
    x, y = to_xy(st["lat"], st["lon"])
    area = list(index.within(x, y, AREA_M))
    k500 = collections.Counter(s["kind"] for s, _ in area)
    k5 = collections.Counter(s["kind"] for s, d in area if d <= FIVE_MIN_M)
    sports500 = sum(k500[k] for k in SPORTS_KINDS)
    return {
        "leisure500": {"karaoke": k500["karaoke"], "pcGame": k500["pcGame"], "study": k500["study"],
                       "sports": sports500, "sportsKinds": sum(1 for k in SPORTS_KINDS if k500[k]),
                       "bowling": k500["bowling"], "billiards": k500["billiards"], "boardgame": k500["boardgame"]},
        "leisure5min": {"karaoke": k5["karaoke"], "study": k5["study"],
                        "sports": sum(k5[k] for k in SPORTS_KINDS), "boardgame": k5["boardgame"]},
    }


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
    stores, src, leisure = load_stores()
    index = GridIndex()
    for s in stores:
        index.add(*to_xy(s["lat"], s["lon"]), s)
    leisure_index = GridIndex()
    for s in leisure:
        leisure_index.add(*to_xy(s["lat"], s["lon"]), s)
    stations = [st for st in station_groups(graph) if (st["address"] or "").startswith(REGIONS)]
    for st in stations:
        st.update(metrics_for(st, index))
        st.update(leisure_for(st, leisure_index))
    food_all = [st["area500"]["foodAll"] for st in stations]
    for st in stations:
        st["commercialActivityPct"] = percentile_rank(food_all, st["area500"]["foodAll"])
    return {"generatedAt": datetime.now().isoformat(timespec="seconds"), "region": REGION_LABEL,
            "graphVersion": graph["graphVersion"],
            "storeSource": src, "storeCount": len(stores),
            "leisureCount": dict(collections.Counter(s["kind"] for s in leisure)),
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
        f"- 범위: **{m['region']}** 역 {len(st)}곳 (환승역은 1곳) · 상가 {m['storeCount']:,}곳 ({m['storeSource']})",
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
        "## 여가 업소 (D-58) — 반경 500m, 0곳 역 비율",
        "",
        f"- 업소 수: {', '.join(f'{k} {v:,}' for k, v in sorted(m['leisureCount'].items()))}",
        "",
        "| 지표 | 분포 (10/25/50/75/90%/최대) | 0곳인 역 |",
        "|---|---|---|",
        *[f"| 500m {k} | {quantiles([s['leisure500'][k] for s in st])} | "
          f"{sum(1 for s in st if not s['leisure500'][k])}/{len(st)} |"
          for k in ("karaoke", "pcGame", "study", "sports", "sportsKinds", "bowling", "billiards", "boardgame")],
        *[f"| 도보 5분 {k} | {quantiles([s['leisure5min'][k] for s in st])} | "
          f"{sum(1 for s in st if not s['leisure5min'][k])}/{len(st)} |"
          for k in ("karaoke", "study", "sports", "boardgame")],
        "",
        "## 음식·주점·카페가 많은 역 상위 20",
        "",
        "| 역 | 노선 | 500m 음식점 | 주점 | 카페 | 업종 수(5분) | 밀집 지점까지 |",
        "|---|---|---|---|---|---|---|",
    ]
    for s in st[:20]:
        b = s["benefitInputs"]
        lines.append(f"| {s['name']} | {', '.join(s['lines'])} | {s['area500']['restaurant']} | {s['area500']['bar']} | "
                     f"{s['area500']['cafe']} | {b['menuSmallKinds5min']} | 약 {b['walkToFoodClusterMin']}분 |")
    lines += ["", "## 음식점이 적은 역 하위 10 (후보로는 남지만 목적 적합도가 낮음)", "",
              "| 역 | 노선 | 500m 음식점 | 주점 | 카페 |", "|---|---|---|---|---|"]
    for s in st[-10:]:
        lines.append(f"| {s['name']} | {', '.join(s['lines'])} | {s['area500']['restaurant']} | {s['area500']['bar']} | {s['area500']['cafe']} |")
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
