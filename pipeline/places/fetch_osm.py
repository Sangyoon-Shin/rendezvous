"""산책·공원 테마용 OpenStreetMap 원본 받기 (D-47). Overpass API, 키 없음.

출력: data/raw/osm/parks.json (leisure=park), data/raw/osm/hanriver.json (한강 수면). data/raw 는 git 에서 뺀다.
OpenStreetMap 데이터는 ODbL: 저장·가공해도 되지만 화면에 "© OpenStreetMap contributors" 를 표시한다.
실행 (프로젝트 루트):  python -m pipeline.places.fetch_osm   (약 2분, 응답 약 11MB)
"""
from __future__ import annotations

import json
import urllib.parse
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
OUT_DIR = ROOT / "data" / "raw" / "osm"
ENDPOINT = "https://overpass-api.de/api/interpreter"
BBOX = "36.9,126.3,38.3,127.9"   # 수도권 (남, 서, 북, 동)
QUERIES = {
    "parks.json": f'[out:json][timeout:300];(way["leisure"="park"]({BBOX});relation["leisure"="park"]({BBOX}););out geom;',
    "hanriver.json": f'[out:json][timeout:300];(relation["natural"="water"]["name"="한강"]({BBOX});'
                     f'way["natural"="water"]["name"="한강"]({BBOX});relation["water"="river"]["name"="한강"]({BBOX});'
                     f'way["water"="river"]["name"="한강"]({BBOX}););out geom;',
}


def main() -> None:
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    for name, query in QUERIES.items():
        req = urllib.request.Request(ENDPOINT, data=urllib.parse.urlencode({"data": query}).encode(),
                                     headers={"User-Agent": "meetpoint-pipeline/0.1"})
        body = urllib.request.urlopen(req, timeout=400).read()
        n = len(json.loads(body)["elements"])
        (OUT_DIR / name).write_bytes(body)
        print(f"{name}: {n:,}개, {len(body) // 1024:,}KB")


if __name__ == "__main__":
    main()
