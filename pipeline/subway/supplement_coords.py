"""좌표 파일에 없는(또는 틀린) 역의 좌표를 OpenStreetMap 에서 찾아 보정표에 채운다.

- 출처: OpenStreetMap (© OpenStreetMap contributors, ODbL 1.0) — Overpass API 로 railway=station/halt 조회
  재배포할 수 있는 출처라서 쓴다. 예전에는 Kakao 장소 검색을 썼지만 카카오 API 결과는 저장·재배포하지 않는다
  (명세서 17.4, 2026-12-04 공개 저장소 검토).
- 대상: 최근 그래프(data/build/subway_graph.json)에서 coord_source=MISSING 인 노드 + --ids 로 준 노드
- 결과: pipeline/subway/corrections.json 의 supplement_coords 에 위도·경도·출처(OSM 요소 id) 기록
- 같은 이름 후보가 여러 곳이면 채우지 않고 화면에 알린다. 사람이 확인한 뒤 --pick 노드id=osm요소 로 고른다
  (예: --pick "L4:이촌=node/7238508817")

실행:  python -m pipeline.subway.supplement_coords [--ids L4:이촌 ...] [--pick ID=node/123 ...]
       그다음 python -m pipeline.subway.build_graph 다시 실행
키 필요 없음. 역 이름만 Overpass 로 보낸다.
"""
from __future__ import annotations

import argparse
import json
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from datetime import date
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]

from pipeline.subway.build_graph import BBOX, CORRECTIONS, OUT_GRAPH, in_bbox  # noqa: E402

for _s in (sys.stdout, sys.stderr):
    if hasattr(_s, "reconfigure"):
        _s.reconfigure(encoding="utf-8")

ENDPOINT = "https://overpass-api.de/api/interpreter"
SAME_PLACE_DECIMALS = 3   # 소수 셋째 자리(약 100m)까지 같으면 같은 역으로 본다


def search(name: str) -> list[dict]:
    """이름이 정확히 name(또는 name+역)인 역 요소. [{osm, lat, lon, tags}]"""
    bbox = f"{BBOX[0]},{BBOX[2]},{BBOX[1]},{BBOX[3]}"   # 남, 서, 북, 동
    pattern = "^" + name.replace('"', "") + "(역)?$"
    query = (f'[out:json][timeout:60];nwr["railway"~"^(station|halt)$"]["name"~"{pattern}"]({bbox});'
             "out center tags;")
    elements = None
    for attempt in range(6):   # Overpass 는 바쁠 때 502·504·429 를 준다: 기다렸다가 다시
        try:
            req = urllib.request.Request(ENDPOINT, data=urllib.parse.urlencode({"data": query}).encode(),
                                         headers={"User-Agent": "meetpoint-pipeline/0.1"})
            elements = json.loads(urllib.request.urlopen(req, timeout=90).read())["elements"]
            break
        except (urllib.error.URLError, OSError) as e:   # HTTP 오류·연결 끊김·시간 초과
            print(f"  Overpass 재시도 {attempt + 1}/6: {e}")
            time.sleep(5 * (attempt + 1))
    if elements is None:
        raise SystemExit("Overpass 응답 없음 — 잠시 뒤 다시 실행")
    time.sleep(1)   # 공용 서버 예의
    out = []
    for e in elements:
        lat = e.get("lat", e.get("center", {}).get("lat"))
        lon = e.get("lon", e.get("center", {}).get("lon"))
        if lat is not None and in_bbox(lat, lon):
            out.append({"osm": f"{e['type']}/{e['id']}", "lat": lat, "lon": lon, "tags": e.get("tags", {})})
    return out


def record(cand: dict, override: bool, address: str | None) -> dict:
    tags = cand["tags"]
    return {
        "lat": round(cand["lat"], 6), "lon": round(cand["lon"], 6),
        "source": f"OpenStreetMap {cand['osm']} (ODbL, {date.today().isoformat()})",
        "osm_name": tags.get("name"),
        **({"osm_operator": tags["operator"]} if tags.get("operator") else {}),
        **({"address": address} if address else {}),
        **({"override": True, "reason": "좌표 파일 값이 이웃 역과 같음(원천 오류)"} if override else {}),
    }


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--ids", nargs="*", default=[],
                    help="좌표 파일 값이 틀린 노드 id (예: L4:이촌). 다시 찾아 override 로 기록한다")
    ap.add_argument("--pick", nargs="*", default=[],
                    help="후보가 여럿일 때 고른 OSM 요소 (예: L4:이촌=node/7238508817)")
    args = ap.parse_args()
    picks = dict(p.split("=", 1) for p in args.pick)
    graph = json.loads(OUT_GRAPH.read_text(encoding="utf-8"))
    corr = json.loads(CORRECTIONS.read_text(encoding="utf-8"))
    targets = [n for n in graph["nodes"]
               if n["coord_source"] == "MISSING" or n["id"] in args.ids or n["id"] in picks]
    for n in targets:
        cands = search(n["key_name"])
        old = corr["supplement_coords"].get(n["id"], {})
        override = n["id"] in args.ids or bool(old.get("override"))
        if n["id"] in picks:
            chosen = [c for c in cands if c["osm"] == picks[n["id"]]]
        else:
            places = {(round(c["lat"], SAME_PLACE_DECIMALS), round(c["lon"], SAME_PLACE_DECIMALS)) for c in cands}
            chosen = cands[:1] if len(places) == 1 else []
        if chosen:
            corr["supplement_coords"][n["id"]] = record(chosen[0], override, old.get("address"))
            print(f"채움  {n['id']}: {chosen[0]['osm']} ({chosen[0]['lat']:.6f}, {chosen[0]['lon']:.6f})")
        else:
            listing = [(c["osm"], round(c["lat"], 6), round(c["lon"], 6), c["tags"].get("operator")) for c in cands]
            print(f"확인 필요  {n['id']}: 후보 {listing} → --pick {n['id']}=<osm> 로 고른다")
    write_supplements(corr["supplement_coords"])


def write_supplements(supp: dict) -> None:
    """보정표의 다른 부분 형식(사람이 읽는 배치)은 그대로 두고 supplement_coords 블록만 바꾼다."""
    text = CORRECTIONS.read_text(encoding="utf-8")
    start = text.index('"supplement_coords":')
    end = text.index("\n  }", start) + len("\n  }")
    body = ",\n".join(f"    {json.dumps(k, ensure_ascii=False)}: {json.dumps(v, ensure_ascii=False)}"
                      for k, v in sorted(supp.items()))
    new = text[:start] + '"supplement_coords": {' + (f"\n{body}\n  " if body else "") + "}" + text[end:]
    json.loads(new)  # 깨진 JSON 을 쓰지 않도록 확인
    CORRECTIONS.write_text(new, encoding="utf-8")


if __name__ == "__main__":
    main()
