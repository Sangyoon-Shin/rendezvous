"""Phase 0: 대중교통 경로 API 검증 (명세서 v2.2 12.1).

사용법 (프로젝트 루트에서):
    python tools/phase0/transit_probe.py                  # 키가 설정된 제공자 모두
    python tools/phase0/transit_probe.py --provider kakao
    python tools/phase0/transit_probe.py --limit 5        # 표본 일부만 (호출량 절약)

필요한 키 (backend/.env 또는 OS 환경 변수):
    KAKAO_REST_API_KEY, TMAP_APP_KEY, ODSAY_API_KEY
키가 없는 제공자는 NOT_CONFIGURED 로 기록하고 호출하지 않는다.

저장하는 것: 집계 지표, 체크리스트 판정, 응답 필드 구조(키 이름). 경로 원문은 저장하지 않는다.
"""
from __future__ import annotations

import argparse
import time
import urllib.parse
from datetime import datetime, timedelta

from common import (Place, http_json, key_or_none, key_structure, load_env, percentile, sample_pairs, setting,
                    timeout_sec, write_result)

CALL_INTERVAL_SEC = 0.3
# main() 에서 backend/.env 의 *_API_BASE_URL, EXTERNAL_API_TIMEOUT_MS 로 채운다
CFG = {"kakao": "https://dapi.kakao.com", "tmap": "https://apis.openapi.sk.com",
       "odsay": "https://api.odsay.com/v1/api", "timeout": 5.0}


# ---------- 제공자별 호출과 공통 형식 변환 ----------
# 공통 RouteOption: total_min, transfers, walk_min, bus_min, subway_min, segment_times(bool)

def call_kakao(key: str, o: Place, d: Place, depart: datetime | None):
    params = {"start_x": o.lon, "start_y": o.lat, "end_x": d.lon, "end_y": d.lat}
    url = f"{CFG['kakao']}/v2/routing/publictraffic?" + urllib.parse.urlencode(params)
    return http_json(url, headers={"Authorization": f"KakaoAK {key}"}, timeout=CFG["timeout"])


def parse_kakao(body: dict) -> list[dict]:
    if not body or body.get("status") not in (None, "OK") and not body.get("routes"):
        return []
    options = []
    for r in body.get("routes") or []:
        p = r.get("properties", {})
        minutes = {"BUS": 0.0, "SUBWAY": 0.0, "WALKING": 0.0}
        has_times = True
        for s in r.get("steps") or []:
            sp = s.get("properties", {})
            t = sp.get("time")
            if t is None:
                has_times = False
                continue
            minutes[sp.get("type", "OTHER")] = minutes.get(sp.get("type", "OTHER"), 0.0) + t / 60
        options.append({
            "total_min": (p.get("totalTime") or 0) / 60,
            "transfers": p.get("transfers"),
            # 카카오 steps 에는 환승 도보만 있고 처음·마지막 도보가 없다 (Phase 0 확인) → 총 도보 시간은 알 수 없음
            "walk_min": None,
            "transfer_walk_min": minutes.get("WALKING"),
            "bus_min": minutes.get("BUS"),
            "subway_min": minutes.get("SUBWAY"),
            "segment_times": has_times and bool(r.get("steps")),
        })
    return options


def call_tmap(key: str, o: Place, d: Place, depart: datetime | None):
    body = {"startX": str(o.lon), "startY": str(o.lat), "endX": str(d.lon), "endY": str(d.lat),
            "lang": 0, "format": "json", "count": 10}
    if depart:
        body["searchDttm"] = depart.strftime("%Y%m%d%H%M")
    return http_json(f"{CFG['tmap']}/transit/routes", method="POST",
                     headers={"appKey": key}, body=body, timeout=CFG["timeout"])


def parse_tmap(body: dict) -> list[dict]:
    its = (((body or {}).get("metaData") or {}).get("plan") or {}).get("itineraries") or []
    options = []
    for it in its:
        minutes = {}
        has_times = True
        for leg in it.get("legs") or []:
            t = leg.get("sectionTime")
            if t is None:
                has_times = False
                continue
            minutes[leg.get("mode", "OTHER")] = minutes.get(leg.get("mode", "OTHER"), 0.0) + t / 60
        options.append({
            "total_min": (it.get("totalTime") or 0) / 60,
            "transfers": it.get("transferCount"),
            "walk_min": (it.get("totalWalkTime") or 0) / 60,
            "bus_min": minutes.get("BUS", 0.0),
            "subway_min": minutes.get("SUBWAY", 0.0),
            "segment_times": has_times and bool(it.get("legs")),
        })
    return options


def call_odsay(key: str, o: Place, d: Place, depart: datetime | None):
    params = {"apiKey": key, "SX": o.lon, "SY": o.lat, "EX": d.lon, "EY": d.lat, "OPT": 0}
    url = f"{CFG['odsay']}/searchPubTransPathT?" + urllib.parse.urlencode(params)
    return http_json(url, timeout=CFG["timeout"])


def parse_odsay(body: dict) -> list[dict]:
    paths = (((body or {}).get("result")) or {}).get("path") or []
    options = []
    for p in paths:
        info = p.get("info", {})
        minutes = {1: 0.0, 2: 0.0, 3: 0.0}
        has_times = True
        for sp in p.get("subPath") or []:
            t = sp.get("sectionTime")
            if t is None:
                has_times = False
                continue
            minutes[sp.get("trafficType")] = minutes.get(sp.get("trafficType"), 0.0) + t  # 분 단위
        rides = (info.get("busTransitCount") or 0) + (info.get("subwayTransitCount") or 0)
        options.append({
            "total_min": info.get("totalTime"),
            # busTransitCount/subwayTransitCount 의 의미(탑승 수인지 환승 수인지)는 응답으로 확인 필요.
            # 여기서는 '탑승 수 - 1'로 가정하고 원값 합계도 함께 남긴다.
            "transfers": max(rides - 1, 0) if rides else None,
            "transit_count_raw": rides,
            "walk_min": minutes.get(3),
            "bus_min": minutes.get(2),
            "subway_min": minutes.get(1),
            "segment_times": has_times and bool(p.get("subPath")),
        })
    return options


PROVIDERS = {
    # name: (env key, call, parse, 문서상 시각 지정 지원)
    "kakao": ("KAKAO_REST_API_KEY", call_kakao, parse_kakao, False),
    "tmap": ("TMAP_APP_KEY", call_tmap, parse_tmap, True),
    "odsay": ("ODSAY_API_KEY", call_odsay, parse_odsay, False),
}


def next_weekday_19() -> datetime:
    """기본 시간대 가정(명세서 2.2): 평일 19시."""
    d = datetime.now() + timedelta(days=1)
    while d.weekday() >= 5:
        d += timedelta(days=1)
    return d.replace(hour=19, minute=0, second=0, microsecond=0)


def probe(name: str, key: str, pairs) -> dict:
    _, call, parse, doc_time_param = PROVIDERS[name]
    per_pair, latencies, schema = [], [], None
    for o, d in pairs:
        status, body, ms, err = call(key, o, d, None)
        latencies.append(ms)
        if status == 200 and isinstance(body, dict) and "error" in body:
            # ODsay 는 HTTP 200 본문에 error 를 담아 보낸다 (예: 429 Daily quota exceeded)
            err = "BODY_ERROR " + str(body["error"])[:200]
            status = -1
        options = parse(body) if status == 200 else []
        if schema is None and status == 200 and body:
            schema = key_structure(body)
        per_pair.append({
            "origin": o.name, "destination": d.name, "destKind": d.kind,
            "http": status, "error": err,
            "errorBodyKeys": sorted(body.keys()) if (status != 200 and isinstance(body, dict)) else None,
            "routeCount": len(options),
            "minTotalMin": round(min(x["total_min"] for x in options if x["total_min"] is not None), 1)
            if options else None,
            "segmentTimes": all(x["segment_times"] for x in options) if options else None,
            "hasTransfers": all(x["transfers"] is not None for x in options) if options else None,
            "hasWalk": all(x["walk_min"] is not None for x in options) if options else None,
            # 최단 경로의 [버스 탑승 분, 지하철 탑승 분]
            "busSubwaySplit": (lambda b: [round(b["bus_min"] or 0), round(b["subway_min"] or 0)])(
                min(options, key=lambda x: x["total_min"] or 1e9)) if options else None,
        })
        time.sleep(CALL_INTERVAL_SEC)

    ok = [p for p in per_pair if p["routeCount"] > 0]
    nature = [p for p in per_pair if p["destKind"] == "NATURE"]
    nature_ok = [p for p in nature if p["routeCount"] > 0]

    time_check = None
    if doc_time_param and pairs:
        o, d = pairs[0]
        s1, b1, _, _ = call(key, o, d, None)
        s2, b2, _, _ = call(key, o, d, next_weekday_19())
        t1 = [x["total_min"] for x in parse(b1)] if s1 == 200 else []
        t2 = [x["total_min"] for x in parse(b2)] if s2 == 200 else []
        time_check = {"pair": f"{o.name}→{d.name}", "noTimeMin": sorted(t1)[:3], "weekday19Min": sorted(t2)[:3],
                      "http": [s1, s2]}

    checklist = {
        "multipleRoutes": all(p["routeCount"] >= 2 for p in ok) if ok else None,
        "totalTransferWalk": all(p["hasTransfers"] and p["hasWalk"] for p in ok) if ok else None,
        "segmentModeAndTime": all(p["segmentTimes"] for p in ok) if ok else None,
        "departureTimeParam": "DOC_SUPPORTED" if doc_time_param else "NOT_IN_DOC",
        "successRate": round(len(ok) / len(per_pair), 3) if per_pair else None,
        "successRatePass(>=0.95)": (len(ok) / len(per_pair) >= 0.95) if per_pair else None,
        "natureDestinationsOk": f"{len(nature_ok)}/{len(nature)}",
        "latencyMs": {"p50": round(percentile(latencies, 50) or 0), "p95": round(percentile(latencies, 95) or 0)},
        "storageTerms": "MANUAL_CHECK_REQUIRED",
    }
    # 공개 결과에는 외부 제공자 값(이동시간·탑승 시간)을 빼고, 상세는 git 제외 폴더로 보낸다 (명세서 17.4)
    provider_values = ("minTotalMin", "busSubwaySplit")
    public_pairs = [{k: v for k, v in p.items() if k not in provider_values} for p in per_pair]
    return {"status": "PROBED", "calls": len(pairs) + (2 if time_check else 0), "checklist": checklist,
            "timeParamCheck": {"pair": time_check["pair"], "http": time_check["http"],
                               "totalsChanged": time_check["noTimeMin"] != time_check["weekday19Min"]}
            if time_check else None,
            "pairs": public_pairs, "responseSchema": schema,
            "_private": {"pairs": per_pair, "timeParamCheck": time_check}}


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--provider", choices=sorted(PROVIDERS), action="append")
    ap.add_argument("--exclude", choices=sorted(PROVIDERS), action="append", default=[],
                    help="제외할 제공자 (한도 소진 등). 여러 번 지정 가능")
    ap.add_argument("--limit", type=int, default=None, help="표본 쌍 개수 제한 (기본 30)")
    args = ap.parse_args()

    env = load_env()
    CFG.update(kakao=setting(env, "KAKAO_API_BASE_URL", CFG["kakao"]),
               tmap=setting(env, "TMAP_API_BASE_URL", CFG["tmap"]),
               odsay=setting(env, "ODSAY_API_BASE_URL", CFG["odsay"]),
               timeout=timeout_sec(env))
    pairs = sample_pairs()[: args.limit] if args.limit else sample_pairs()
    for name in [p for p in (args.provider or sorted(PROVIDERS)) if p not in args.exclude]:
        key = key_or_none(env, PROVIDERS[name][0])
        if not key:
            # 키가 없을 때는 결과 파일을 쓰지 않는다 (기존 검증 결과를 NOT_CONFIGURED 로 덮어쓰지 않도록)
            print(f"[{name}] NOT_CONFIGURED: {PROVIDERS[name][0]} 가 비어 있어 호출하지 않음 (결과 파일 유지)")
            continue
        else:
            print(f"[{name}] {len(pairs)}쌍 조회 중…")
            result = probe(name, key, pairs)
            c = result["checklist"]
            print(f"[{name}] 성공률 {c['successRate']}, 공원 도착 {c['natureDestinationsOk']}, "
                  f"복수 경로 {c['multipleRoutes']}, 구간 시간 {c['segmentModeAndTime']}, "
                  f"p50/p95 {c['latencyMs']['p50']}/{c['latencyMs']['p95']} ms")
        private = result.pop("_private", None)
        path = write_result(f"transit-{name}", {"provider": name, **result},
                            {"provider": name, **private} if private else None)
        print(f"[{name}] 결과: {path.relative_to(path.parents[3])}")


if __name__ == "__main__":
    main()
