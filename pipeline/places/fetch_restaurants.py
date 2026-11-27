"""회식·단체 테마용 일반음식점 인허가 원본 받기 (D-50).

출처: 공공데이터포털 "행정안전부_식품_일반음식점 조회서비스" (apis.data.go.kr/1741000/general_restaurants/info).
      이용허락범위 제한 없음 → 저장·가공 가능. 키는 backend/.env 의 DATA_GO_KR_SERVICE_KEY (활용신청 필요, 자동 승인).
받는 것: 서울·경기·인천 도로명주소에서 영업 중(SALS_STTS_CD=01)인 업소. 한 번에 100건, 개발 계정 하루 10,000회.
출력: data/raw/localdata/restaurants_<지역>.jsonl (필요한 칸만: 관리번호·업소명·업태·위생업태·시설총규모·좌표 EPSG:5174)
      중간에 끊기면 다시 실행해서 이어 받는다 (<지역>.progress.json). data/raw 는 git 에서 뺀다.
실행 (프로젝트 루트):  python -m pipeline.places.fetch_restaurants [seoul|gyeonggi|incheon]
      (2026-11-27 기준 영업 중: 서울 118,655 · 경기 144,535 · 인천 31,874 → 약 2,950회, 504 가 잦아 재시도)
"""
from __future__ import annotations

import json
import os
import time
import urllib.parse
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
OUT_DIR = ROOT / "data" / "raw" / "localdata"
ENDPOINT = "https://apis.data.go.kr/1741000/general_restaurants/info"
ROWS = 100
RETRIES = 8
REGIONS = {"seoul": "서울특별시", "gyeonggi": "경기도", "incheon": "인천광역시"}
FIELDS = ("MNG_NO", "BPLC_NM", "BZSTAT_SE_NM", "SNTTN_BZSTAT_NM", "FCLT_TOTAL_SCL", "MLT_UTZTN_BSNSSP_YN",
          "CRD_INFO_X", "CRD_INFO_Y")


def service_key() -> str:
    key = os.environ.get("DATA_GO_KR_SERVICE_KEY")
    if not key:
        env = ROOT / "backend" / ".env"
        if env.exists():
            for line in env.read_text(encoding="utf-8").splitlines():
                if line.startswith("DATA_GO_KR_SERVICE_KEY="):
                    key = line.split("=", 1)[1].strip().strip('"')
    if not key:
        raise SystemExit("DATA_GO_KR_SERVICE_KEY 가 없음 (backend/.env)")
    # 포털의 "인코딩 키"(%2B 등)를 넣어 둔 경우가 있어 한 번 풀어 둔다. 요청 때 다시 인코딩한다
    return urllib.parse.unquote(key)


class ApiError(Exception):
    pass


def page(key: str, region: str, no: int) -> tuple[int, list[dict]]:
    params = {"serviceKey": key, "pageNo": no, "numOfRows": ROWS, "returnType": "json",
              "cond[SALS_STTS_CD::EQ]": "01", "cond[ROAD_NM_ADDR::LIKE]": region}
    url = ENDPOINT + "?" + urllib.parse.urlencode(params)
    req = urllib.request.Request(url, headers={"User-Agent": "meetpoint-pipeline/0.1"})
    try:
        body = urllib.request.urlopen(req, timeout=60).read()
    except urllib.error.HTTPError as e:   # 키는 메시지에 넣지 않는다
        raise ApiError(f"HTTP {e.code}: {e.read()[:200].decode('utf-8', 'replace')}") from None
    data = json.loads(body)
    if "response" not in data:
        raise ApiError(str(data)[:300])
    head = data["response"]["header"]
    if str(head.get("resultCode")) not in ("00", "0", "INFO-0"):
        raise ApiError(f"{head.get('resultCode')} {head.get('resultMsg')}")
    b = data["response"]["body"]
    items = (b.get("items") or {}).get("item") or []
    if isinstance(items, dict):
        items = [items]
    return int(b.get("totalCount") or 0), [{f: it.get(f) for f in FIELDS} for it in items]


def fetch_region(key: str, slug: str, region: str) -> None:
    out = OUT_DIR / f"restaurants_{slug}.jsonl"
    prog = OUT_DIR / f"{slug}.progress.json"
    state = json.loads(prog.read_text()) if prog.exists() else {"next": 1, "total": None}
    if state["next"] == 1 and out.exists():
        out.unlink()
    total = state["total"]
    with open(out, "a", encoding="utf-8") as fh:
        while total is None or (state["next"] - 1) * ROWS < total:
            for attempt in range(RETRIES):
                try:
                    total, items = page(key, region, state["next"])
                    break
                except (ApiError, OSError) as e:   # 504(게이트웨이 30초)가 자주 나지만 다시 부르면 대개 1초 안에 온다
                    if attempt == RETRIES - 1 or "NOT_REGISTERED" in str(e) or str(e).startswith(("-4", "-10")):
                        raise
                    time.sleep(3 * (attempt + 1))
            for it in items:
                fh.write(json.dumps(it, ensure_ascii=False) + "\n")
            fh.flush()
            state = {"next": state["next"] + 1, "total": total}
            prog.write_text(json.dumps(state))
            if state["next"] % 50 == 0:
                print(f"  {region}: {min((state['next'] - 1) * ROWS, total):,}/{total:,}", flush=True)
            if not items:
                break
            time.sleep(0.05)
    print(f"{region}: {total:,}곳 → {out.relative_to(ROOT)}", flush=True)


def main() -> None:
    """인자로 지역(seoul gyeonggi incheon)을 주면 그 지역만. 세 지역을 따로 띄워 나눠 받을 수 있다."""
    import sys
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    key = service_key()
    for slug in sys.argv[1:] or list(REGIONS):
        fetch_region(key, slug, REGIONS[slug])


if __name__ == "__main__":
    main()
