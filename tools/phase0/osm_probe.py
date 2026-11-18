"""Phase 0: OpenStreetMap 공원·보행로 데이터 품질 표본 조사 (명세서 v2.2 9.4, 13.3, 13.5).

키가 필요 없다 (Overpass 공개 API). 공원 몇 곳에 대해 다음을 측정한다:
  - 공원 경계(면)가 OSM에 있는가
  - 공원 안 보행 경로 개수와 총 길이(km)  → nature.walkable_length_m 후보
  - 화장실·벤치·출입구 노드 개수         → 편의시설·접근 지점 후보

사용법:  python tools/phase0/osm_probe.py
결과는 집계 값만 저장한다. OSM 데이터는 ODbL 라이선스다 (출처: © OpenStreetMap contributors).
"""
from __future__ import annotations

import math
import time
import urllib.parse

from common import http_json, load_env, setting, write_result

OVERPASS = setting(load_env(), "OVERPASS_API_URL", "https://overpass-api.de/api/interpreter")
PARKS = ["인천대공원", "서울숲", "올림픽공원", "일산호수공원", "부천중앙공원", "월드컵공원"]
PATH_HIGHWAYS = "footway|path|pedestrian|track|steps|cycleway|living_street|service"


def overpass(query: str, retries: int = 2) -> tuple[int, dict | None, str | None]:
    """공개 Overpass 서버는 일시적으로 429/502/504 를 낸다 (2026-11-18 502 확인). 잠시 쉬고 재시도한다."""
    url = OVERPASS + "?" + urllib.parse.urlencode({"data": query})
    for attempt in range(retries + 1):
        status, body, _, err = http_json(url, timeout=120)
        if status not in (429, 502, 503, 504) or attempt == retries:
            return status, body, err
        time.sleep(15 * (attempt + 1))
    return status, body, err


def haversine_km(a, b) -> float:
    lat1, lon1, lat2, lon2 = map(math.radians, (a["lat"], a["lon"], b["lat"], b["lon"]))
    h = math.sin((lat2 - lat1) / 2) ** 2 + math.cos(lat1) * math.cos(lat2) * math.sin((lon2 - lon1) / 2) ** 2
    return 2 * 6371.0 * math.asin(math.sqrt(h))


def probe_park(name: str) -> dict:
    q = f"""[out:json][timeout:90];
nwr["leisure"="park"]["name"="{name}"]->.k;
.k out tags center;
.k map_to_area->.a;
way(area.a)["highway"~"^({PATH_HIGHWAYS})$"];out geom;
nwr(area.a)["amenity"="toilets"];out count;
nwr(area.a)["amenity"="bench"];out count;
node(area.a)["entrance"];out count;
"""
    status, body, err = overpass(q)
    if status != 200 or not body:
        return {"park": name, "status": "ERROR", "http": status, "error": err}
    els = body.get("elements", [])
    parks = [e for e in els if e.get("tags", {}).get("leisure") == "park"]
    ways = [e for e in els if e["type"] == "way" and "highway" in e.get("tags", {})]
    counts = [int(e["tags"]["total"]) for e in els if e["type"] == "count"]
    by_type: dict[str, float] = {}
    for w in ways:
        g = w.get("geometry") or []
        length = sum(haversine_km(g[i], g[i + 1]) for i in range(len(g) - 1))
        by_type[w["tags"]["highway"]] = by_type.get(w["tags"]["highway"], 0.0) + length
    walk_types = {k: v for k, v in by_type.items() if k != "service"}
    return {
        "park": name,
        "status": "FOUND" if parks else "NOT_FOUND_BY_EXACT_NAME",
        "osmObjects": [f"{p['type']}/{p['id']}" for p in parks],
        "hasBoundary": any(p["type"] in ("way", "relation") for p in parks),
        "pathWays": len(ways),
        "walkableKm": round(sum(walk_types.values()), 2),
        "kmByHighwayType": {k: round(v, 2) for k, v in sorted(by_type.items(), key=lambda x: -x[1])},
        "toilets": counts[0] if len(counts) > 0 else None,
        "benches": counts[1] if len(counts) > 1 else None,
        "entranceNodes": counts[2] if len(counts) > 2 else None,
    }


def main() -> None:
    rows = []
    for name in PARKS:
        print(f"[osm] {name} 조회 중…")
        row = probe_park(name)
        rows.append(row)
        print(f"[osm] {name}: {row.get('status')} 경계={row.get('hasBoundary')} 보행로={row.get('walkableKm')}km "
              f"화장실={row.get('toilets')} 벤치={row.get('benches')} 입구={row.get('entranceNodes')}")
        time.sleep(3)  # Overpass 공개 서버 부하 배려
    path = write_result("osm-parks", {"source": "OpenStreetMap via Overpass API (ODbL)", "parks": rows})
    print(f"[osm] 결과: {path.relative_to(path.parents[3])}")


if __name__ == "__main__":
    main()
