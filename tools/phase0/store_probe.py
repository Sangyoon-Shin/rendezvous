"""Phase 0: 소상공인 상가(상권)정보 API 검증 (명세서 v2.2 9.2, 13.2, 21.2 Phase 0).

부평역·구월동 반경 500m 상가를 조회해 응답 필드 구조와 업종 대분류별 개수만 기록한다.

필요한 키: DATA_GO_KR_SERVICE_KEY (공공데이터포털 '소상공인시장진흥공단_상가(상권)정보' 활용 신청 후 발급,
           '일반 인증키(Decoding)' 값을 넣는다)

주의: 엔드포인트와 파라미터(storeListInRadius, radius, cx, cy, type, numOfRows, pageNo)는 공식 명세서
      대신 2차 자료로 확인한 것이다. 이 스크립트의 첫 번째 목적이 그것을 공식 응답으로 확인하는 것이다.

사용법:  python tools/phase0/store_probe.py
"""
from __future__ import annotations

import urllib.parse
from collections import Counter

from common import Place, http_json, key_or_none, key_structure, load_env, setting, write_result

DEFAULT_BASE = "https://apis.data.go.kr/B553077/api/open/sdsc2"
ENDPOINT = DEFAULT_BASE + "/storeListInRadius"  # main() 에서 SEMAS_API_BASE_URL 로 덮어씀
POINTS = [Place("부평역", 37.4895, 126.7245, "COMMERCIAL"), Place("구월동 로데오거리", 37.4486, 126.7020, "COMMERCIAL")]
RADIUS_M = 500
PAGE_SIZE = 1000
MAX_PAGES = 10


def items_of(body: dict) -> tuple[list[dict], int | None, str | None]:
    """data.go.kr 공통 응답에서 (항목 목록, totalCount, resultCode) 를 꺼낸다. 구조가 다르면 빈 목록."""
    header = (body or {}).get("header") or (body or {}).get("response", {}).get("header") or {}
    b = (body or {}).get("body") or (body or {}).get("response", {}).get("body") or {}
    items = b.get("items") or []
    if isinstance(items, dict):
        items = items.get("item") or []
    if isinstance(items, dict):
        items = [items]
    return items, b.get("totalCount"), header.get("resultCode")


def probe_point(key: str, p: Place) -> dict:
    all_items, schema, total, code = [], None, None, None
    for page in range(1, MAX_PAGES + 1):
        params = {"serviceKey": key, "radius": RADIUS_M, "cx": p.lon, "cy": p.lat, "type": "json",
                  "numOfRows": PAGE_SIZE, "pageNo": page}
        status, body, ms, err = http_json(ENDPOINT + "?" + urllib.parse.urlencode(params), timeout=30)
        if status != 200 or body is None:
            return {"point": p.name, "status": "ERROR", "http": status, "error": err}
        if schema is None:
            schema = key_structure(body)
        items, total, code = items_of(body)
        all_items.extend(items)
        if not items or (total is not None and len(all_items) >= int(total)):
            break
    sample_keys = sorted(all_items[0].keys()) if all_items else []
    lcls_key = next((k for k in sample_keys if "Lcls" in k and k.endswith("Nm")), None)
    mcls_key = next((k for k in sample_keys if "Mcls" in k and k.endswith("Nm")), None)
    return {
        "point": p.name, "status": "OK" if all_items else "EMPTY", "resultCode": code,
        "radiusM": RADIUS_M, "totalCount": total, "fetched": len(all_items),
        "itemFields": sample_keys,
        "hasCoordinates": all(("lon" in it and "lat" in it) for it in all_items[:50]) if all_items else None,
        "countByLargeCategory": dict(Counter(it.get(lcls_key) for it in all_items).most_common()) if lcls_key else None,
        "middleCategoryKinds": len({it.get(mcls_key) for it in all_items}) if mcls_key else None,
        "responseSchema": schema,
    }


def main() -> None:
    global ENDPOINT
    env = load_env()
    ENDPOINT = setting(env, "SEMAS_API_BASE_URL", DEFAULT_BASE) + "/storeListInRadius"
    key = key_or_none(env, "DATA_GO_KR_SERVICE_KEY")
    if key and "%" in key:
        # 포털의 '인코딩' 키(%2B 등 포함)를 넣은 경우 디코딩해서 쓴다. urlencode 가 다시 인코딩하므로
        # 그대로 쓰면 이중 인코딩되어 SERVICE_KEY_IS_NOT_REGISTERED_ERROR(30) 가 난다 (2026-11-18 확인).
        key = urllib.parse.unquote(key)
    if not key:
        print("[store] NOT_CONFIGURED: DATA_GO_KR_SERVICE_KEY 가 비어 있어 호출하지 않음")
        result = {"status": "NOT_CONFIGURED", "missingEnv": "DATA_GO_KR_SERVICE_KEY"}
    else:
        rows = [probe_point(key, p) for p in POINTS]
        for r in rows:
            print(f"[store] {r['point']}: {r['status']} 총 {r.get('totalCount')}건, 대분류 {r.get('countByLargeCategory')}")
        result = {"status": "PROBED", "points": rows}
    path = write_result("store-semas", {"endpoint": ENDPOINT, **result})
    print(f"[store] 결과: {path.relative_to(path.parents[3])}")


if __name__ == "__main__":
    main()
