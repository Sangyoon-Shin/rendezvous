"""산책·공원 테마의 역별 지표 (D-47): 걸어서 갈 만한 공원과 한강까지의 거리.

입력
  - data/build/station_metrics.json   (역, 상권 중심 D-36)
  - data/raw/osm/parks.json           OpenStreetMap leisure=park (Overpass, 수도권 범위)
  - data/raw/osm/hanriver.json        OpenStreetMap 한강 수면 (natural=water, name=한강)
  OpenStreetMap 데이터는 ODbL 이라 저장·가공할 수 있고 "© OpenStreetMap contributors" 표시가 필요하다.
출력
  - data/build/green_counts.json   역별 {count, pct, greenM2, riverM}

지표 [기준값은 모두 가설]
  - 기준점: 역과 상권 중심 중 공원·강에 더 가까운 쪽 (공원은 상권 중심에서 떨어져 있는 경우가 많다)
  - count: 걸어서 약 10분({WALK_M}m) 안의 1ha 이상 공원 수
  - greenM2: 그 거리 안 공원 면적 합 (공원 하나는 {AREA_CAP_M2:,}㎡ 까지만 센다. 큰 산 공원 하나가 독차지하지 않게),
             한강이 그 거리 안이면 {RIVER_BONUS_M2:,}㎡ 를 더한다 (강변 산책로)
  - pct: greenM2 의 수도권 역 중 백분위
  - riverM: 한강 수면 가장자리까지 직선거리 (m)

실행 (프로젝트 루트):  python -m pipeline.places.green_space
적재: python -m pipeline.db.load_stage1 이 theme_walk_500m(count) / theme_walk_pct / walk_river_m 으로 넣는다.
"""
from __future__ import annotations

import json
import math
from datetime import datetime
from pathlib import Path

from pipeline.places import station_metrics as sm

ROOT = Path(__file__).resolve().parents[2]
PARKS = ROOT / "data" / "raw" / "osm" / "parks.json"
RIVER = ROOT / "data" / "raw" / "osm" / "hanriver.json"
OUT = ROOT / "data" / "build" / "green_counts.json"

WALK_M = 800            # 걸어서 약 10분 (직선 800m ≈ 실제 1km)
MIN_PARK_M2 = 2_000     # 이보다 작은 쌈지공원·어린이공원은 산책 면적에 넣지 않는다
COUNT_PARK_M2 = 10_000  # 공원 수는 1ha 이상만 센다
AREA_CAP_M2 = 300_000
RIVER_BONUS_M2 = 300_000

Ring = list[tuple[float, float]]


def ring_area(ring: Ring) -> float:
    a = 0.0
    for (x1, y1), (x2, y2) in zip(ring, ring[1:] + ring[:1]):
        a += x1 * y2 - x2 * y1
    return abs(a) / 2


def inside(x: float, y: float, ring: Ring) -> bool:
    hit = False
    n = len(ring)
    for i in range(n):
        x1, y1 = ring[i]
        x2, y2 = ring[(i + 1) % n]
        if (y1 > y) != (y2 > y) and x < (x2 - x1) * (y - y1) / (y2 - y1) + x1:
            hit = not hit
    return hit


def seg_dist(px: float, py: float, a: tuple[float, float], b: tuple[float, float]) -> float:
    (x1, y1), (x2, y2) = a, b
    dx, dy = x2 - x1, y2 - y1
    if dx == 0 and dy == 0:
        return math.hypot(px - x1, py - y1)
    t = max(0.0, min(1.0, ((px - x1) * dx + (py - y1) * dy) / (dx * dx + dy * dy)))
    return math.hypot(px - (x1 + t * dx), py - (y1 + t * dy))


def line_dist(x: float, y: float, line: Ring) -> float:
    return min(seg_dist(x, y, line[i], line[i + 1]) for i in range(len(line) - 1))


def to_ring(geometry: list[dict]) -> Ring:
    return [sm.to_xy(p["lat"], p["lon"]) for p in geometry]


def closed(ring: Ring) -> bool:
    return len(ring) >= 4 and math.hypot(ring[0][0] - ring[-1][0], ring[0][1] - ring[-1][1]) < 1


def join_rings(parts: list[Ring]) -> list[Ring]:
    """관계(relation)의 바깥 고리는 여러 선으로 쪼개져 있다. 끝점이 맞는 선끼리 이어 닫힌 고리를 만든다."""
    def same(a, b):
        return math.hypot(a[0] - b[0], a[1] - b[1]) < 1

    rings, pending = [], [list(r) for r in parts]
    while pending:
        cur = pending.pop()
        changed = True
        while not closed(cur) and changed:
            changed = False
            for i, other in enumerate(pending):
                if same(cur[-1], other[0]):
                    cur += other[1:]
                elif same(cur[-1], other[-1]):
                    cur += other[::-1][1:]
                elif same(cur[0], other[-1]):
                    cur = other + cur[1:]
                elif same(cur[0], other[0]):
                    cur = other[::-1] + cur[1:]
                else:
                    continue
                pending.pop(i)
                changed = True
                break
        if closed(cur):
            rings.append(cur)
    return rings


class Park:
    def __init__(self, name: str, outers: list[Ring], lines: list[Ring]):
        self.name = name
        self.outers = outers            # 닫힌 바깥 고리 (면적·안쪽 판정)
        self.lines = lines              # 가장자리 선 (거리)
        self.area = sum(ring_area(r) for r in outers)
        xs = [x for l in lines for x, _ in l]
        ys = [y for l in lines for _, y in l]
        self.box = (min(xs), min(ys), max(xs), max(ys))

    def distance(self, x: float, y: float) -> float:
        if any(inside(x, y, r) for r in self.outers):
            return 0.0
        return min(line_dist(x, y, l) for l in self.lines)

    def near_box(self, x: float, y: float, r: float) -> bool:
        x0, y0, x1, y1 = self.box
        return x0 - r <= x <= x1 + r and y0 - r <= y <= y1 + r


def load_parks(path: Path = PARKS) -> list[Park]:
    parks = []
    for e in json.loads(path.read_text(encoding="utf-8"))["elements"]:
        name = e.get("tags", {}).get("name", "")
        if e["type"] == "way" and e.get("geometry"):
            ring = to_ring(e["geometry"])
            if len(ring) >= 2:
                parks.append(Park(name, [ring] if closed(ring) else [], [ring]))
        elif e["type"] == "relation":
            rings = [to_ring(m["geometry"]) for m in e.get("members", [])
                     if m.get("type") == "way" and m.get("role", "outer") in ("outer", "") and m.get("geometry")]
            rings = [r for r in rings if len(r) >= 2]
            if rings:
                parks.append(Park(name, join_rings(rings), rings))
    return [p for p in parks if p.area >= MIN_PARK_M2]


def load_river(path: Path = RIVER) -> list[Ring]:
    lines = []
    for e in json.loads(path.read_text(encoding="utf-8"))["elements"]:
        if e["type"] == "relation":
            lines += [to_ring(m["geometry"]) for m in e.get("members", []) if m.get("geometry")]
        elif e.get("geometry"):
            lines.append(to_ring(e["geometry"]))
    return [l for l in lines if len(l) >= 2]


def green_at(x: float, y: float, parks: list[Park]) -> tuple[int, float]:
    count, area = 0, 0.0
    for p in parks:
        if p.near_box(x, y, WALK_M) and p.distance(x, y) <= WALK_M:
            area += min(p.area, AREA_CAP_M2)
            if p.area >= COUNT_PARK_M2:
                count += 1
    return count, area


def river_at(x: float, y: float, river: list[Ring]) -> float:
    return min((line_dist(x, y, l) for l in river), default=math.inf)


def measure(stations: list[dict], parks: list[Park], river: list[Ring]) -> dict[str, dict]:
    raw = {}
    for st in stations:
        points = [(st["lat"], st["lon"])]
        if st.get("areaCenter"):
            points.append((st["areaCenter"]["lat"], st["areaCenter"]["lon"]))
        best = None
        for lat, lon in points:
            x, y = sm.to_xy(lat, lon)
            count, area = green_at(x, y, parks)
            river_m = river_at(x, y, river)
            score = area + (RIVER_BONUS_M2 if river_m <= WALK_M else 0)
            if best is None or score > best[2]:
                best = (count, area, score, river_m)
        raw[st["groupId"]] = best
    scores = [v[2] for v in raw.values()]
    return {gid: {"count": c, "pct": sm.percentile_rank(scores, s), "greenM2": round(a),
                  "riverM": None if math.isinf(r) else round(r)}
            for gid, (c, a, s, r) in raw.items()}


def build() -> dict:
    if not sm.OUT.exists():
        raise SystemExit("역 지표가 없음: 먼저 python -m pipeline.places.station_metrics")
    if not PARKS.exists() or not RIVER.exists():
        raise SystemExit("OpenStreetMap 원본이 없음: data/raw/osm/parks.json, hanriver.json (Overpass, 문서 docstring 참고)")
    metrics = json.loads(sm.OUT.read_text(encoding="utf-8"))
    parks = load_parks()
    river = load_river()
    return {"generatedAt": datetime.now().isoformat(timespec="seconds"), "graphVersion": metrics["graphVersion"],
            "source": "OpenStreetMap (© OpenStreetMap contributors, ODbL)", "parkCount": len(parks),
            "walkMeters": WALK_M, "stations": measure(metrics["stations"], parks, river)}


def main() -> None:
    g = build()
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(json.dumps(g, ensure_ascii=False, indent=1), encoding="utf-8")
    print(f"공원 {g['parkCount']:,}곳, 역 {len(g['stations'])}곳 → {OUT.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
