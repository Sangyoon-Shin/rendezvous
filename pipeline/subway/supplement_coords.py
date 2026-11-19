"""좌표 파일에 없는 역의 좌표를 Kakao 장소 검색(지하철역 카테고리 SW8)으로 찾아 보정표에 채운다.

- 대상: 최근 그래프(data/build/subway_graph.json)에서 coord_source=MISSING 인 노드
- 결과: pipeline/subway/corrections.json 의 supplement_coords 에 위도·경도·출처·검색어 기록
- 후보가 없거나 여러 개면 채우지 않고 화면에 알린다 (사람이 확인)

실행:  python -m pipeline.subway.supplement_coords   (그다음 build_graph 다시 실행)
필요: backend/.env 의 KAKAO_REST_API_KEY
"""
from __future__ import annotations

import argparse
import json
import sys
import urllib.parse
from datetime import date
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools" / "phase0"))
from common import http_json, key_or_none, load_env, setting  # noqa: E402

from pipeline.subway.build_graph import CORRECTIONS, OUT_GRAPH, in_bbox  # noqa: E402

for _s in (sys.stdout, sys.stderr):
    if hasattr(_s, "reconfigure"):
        _s.reconfigure(encoding="utf-8")


def search(base: str, key: str, query: str) -> list[dict]:
    url = f"{base}/v2/local/search/keyword.json?" + urllib.parse.urlencode(
        {"query": query, "category_group_code": "SW8", "size": 5})
    status, body, _, err = http_json(url, headers={"Authorization": f"KakaoAK {key}"})
    if status != 200 or not body:
        raise SystemExit(f"Kakao 검색 실패: HTTP {status} {err}")
    return body.get("documents", [])


def main() -> None:
    env = load_env()
    key = key_or_none(env, "KAKAO_REST_API_KEY")
    if not key:
        raise SystemExit("KAKAO_REST_API_KEY 가 비어 있음")
    base = setting(env, "KAKAO_API_BASE_URL", "https://dapi.kakao.com")
    ap = argparse.ArgumentParser()
    ap.add_argument("--ids", nargs="*", default=[],
                    help="좌표 파일 값이 틀린 노드 id (예: L4:이촌). 다시 찾아 override 로 기록한다")
    args = ap.parse_args()
    graph = json.loads(OUT_GRAPH.read_text(encoding="utf-8"))
    corr = json.loads(CORRECTIONS.read_text(encoding="utf-8"))
    targets = [n for n in graph["nodes"] if n["coord_source"] == "MISSING" or n["id"] in args.ids]
    for n in targets:
        query = f"{n['key_name']}역 {n['line_name']}"
        docs = [d for d in search(base, key, query) if in_bbox(float(d["y"]), float(d["x"]))]
        exact = [d for d in docs if d["place_name"].startswith(n["key_name"] + "역")]
        if len(exact) >= 1 and len({(round(float(d["y"]), 3), round(float(d["x"]), 3)) for d in exact}) == 1:
            d = exact[0]
            corr["supplement_coords"][n["id"]] = {
                "lat": round(float(d["y"]), 6), "lon": round(float(d["x"]), 6),
                "source": f"Kakao Local 키워드 검색 SW8 ({date.today().isoformat()})",
                "query": query, "place_name": d["place_name"],
                **({"override": True, "reason": "좌표 파일 값이 이웃 역과 같음(원천 오류)"} if n["id"] in args.ids else {})}
            print(f"채움  {n['id']}: {d['place_name']} ({d['y']}, {d['x']})")
        else:
            print(f"확인 필요  {n['id']}: 후보 {[d['place_name'] for d in docs]}")
    write_supplements(corr["supplement_coords"])


def write_supplements(supp: dict) -> None:
    """보정표의 다른 부분 형식(사람이 읽는 배치)은 그대로 두고 supplement_coords 블록만 바꾼다.
    supplement_coords 는 보정표의 마지막 키여야 한다."""
    text = CORRECTIONS.read_text(encoding="utf-8")
    start = text.index('"supplement_coords":')
    body = ",\n".join(f"    {json.dumps(k, ensure_ascii=False)}: {json.dumps(v, ensure_ascii=False)}"
                      for k, v in sorted(supp.items()))
    new = text[:start] + '"supplement_coords": {' + (f"\n{body}\n  " if body else "") + "}\n}\n"
    json.loads(new)  # 깨진 JSON 을 쓰지 않도록 확인
    CORRECTIONS.write_text(new, encoding="utf-8")


if __name__ == "__main__":
    main()
