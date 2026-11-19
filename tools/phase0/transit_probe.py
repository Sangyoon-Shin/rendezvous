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

def _min(seconds):
    """초 → 분. 값이 없으면 0 으로 바꾸지 않고 None 을 유지한다 (누락을 0분으로 오판하지 않도록)."""
    return seconds / 60 if isinstance(seconds, (int, float)) else None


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
            "total_min": _min(p.get("totalTime")),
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
            "total_min": _min(it.get("totalTime")),
            "transfers": it.get("transferCount"),
            "walk_min": _min(it.get("totalWalkTime")),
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


def quota_exceeded(status: int, body) -> bool:
    """제공자별 한도 초과 신호: HTTP 429(카카오 공지·TMAP), 카카오 본문 code -10(무료 제공량 소진),
    ODsay 본문 error code 429 (HTTP 200 으로 옴)."""
    if status == 429:
        return True
    if isinstance(body, dict):
        if body.get("code") == -10:
            return True
        text = str(body.get("error") or body.get("message") or "")
        if "'429'" in text or "quota" in text.lower():
            return True
    return False


def classify(status: int, body, err, parse) -> tuple[str, str | None, list[dict]]:
    """(결과, 사유, 사용 가능한 경로 목록). 결과 = SUCCESS | FAILED. 예외로 스크립트를 멈추지 않는다."""
    if quota_exceeded(status, body):
        return "FAILED", "QUOTA_EXCEEDED", []
    if status == 200 and isinstance(body, dict) and "error" in body:
        return "FAILED", "BODY_ERROR " + str(body["error"])[:200], []
    if status != 200:
        return "FAILED", err or f"HTTP {status}", []
    try:
        options = parse(body)
    except Exception as e:  # 예상 밖 응답 구조
        return "FAILED", f"PARSE_ERROR {type(e).__name__}", []
    if not options:
        return "FAILED", "NO_ROUTES", []
    usable = [x for x in options if x.get("total_min") is not None]
    if not usable:
        return "FAILED", "MISSING_FIELDS total_min", []
    return "SUCCESS", None, usable


def probe(name: str, key: str, pairs, keep_details: bool = False) -> dict:
    _, call, parse, doc_time_param = PROVIDERS[name]
    per_pair, latencies, schema = [], [], None
    stopped = False
    for o, d in pairs:
        base = {"origin": o.name, "destination": d.name, "destKind": d.kind}
        if stopped:
            # 한도 초과 뒤에는 호출하지 않는다
            per_pair.append({**base, "outcome": "SKIPPED", "reason": "QUOTA_EXCEEDED_EARLIER"})
            continue
        status, body, ms, err = call(key, o, d, None)
        latencies.append(ms)
        outcome, reason, options = classify(status, body, err, parse)
        if reason == "QUOTA_EXCEEDED":
            stopped = True
            print(f"[{name}] 한도 초과 감지 → 남은 {len(pairs) - len(per_pair) - 1}쌍은 호출하지 않음")
        if schema is None and outcome == "SUCCESS":
            schema = key_structure(body)
        row = {**base, "outcome": outcome, "reason": reason, "http": status,
               "errorBodyKeys": sorted(body.keys()) if (outcome == "FAILED" and isinstance(body, dict)) else None,
               "routeCount": len(options)}
        if options:
            best = min(options, key=lambda x: x["total_min"])
            row.update({
                "segmentTimes": all(x["segment_times"] for x in options),
                "hasTransfers": all(x["transfers"] is not None for x in options),
                "hasWalk": all(x["walk_min"] is not None for x in options),
                # 외부 제공자 값: 공개 결과에서 제외, --keep-details 일 때만 로컬 저장
                "minTotalMin": round(best["total_min"], 1),
                "busSubwaySplit": [round(best["bus_min"] or 0), round(best["subway_min"] or 0)],
            })
        per_pair.append(row)
        time.sleep(CALL_INTERVAL_SEC)

    success = [p for p in per_pair if p["outcome"] == "SUCCESS"]
    quota_failed = [p for p in per_pair if p.get("reason") == "QUOTA_EXCEEDED"]
    failed = [p for p in per_pair if p["outcome"] == "FAILED" and p not in quota_failed]
    skipped = [p for p in per_pair if p["outcome"] == "SKIPPED"]
    answered = success + failed  # 한도 초과·미실행을 뺀, 실제로 응답을 판정한 쌍
    nature = [p for p in answered if p["destKind"] == "NATURE"]
    nature_ok = [p for p in nature if p["outcome"] == "SUCCESS"]

    time_check = None
    extra_calls = 0
    if doc_time_param and pairs and not stopped:
        o, d = pairs[0]
        s1, b1, _, e1 = call(key, o, d, None)
        s2, b2, _, e2 = call(key, o, d, next_weekday_19())
        extra_calls = 2
        r1, r2 = classify(s1, b1, e1, parse), classify(s2, b2, e2, parse)
        if "QUOTA_EXCEEDED" in (r1[1], r2[1]):
            stopped = True
        t1 = sorted(x["total_min"] for x in r1[2])[:3]
        t2 = sorted(x["total_min"] for x in r2[2])[:3]
        time_check = {"pair": f"{o.name}→{d.name}", "http": [s1, s2], "outcomes": [r1[0], r2[0]],
                      "noTimeMin": t1, "weekday19Min": t2,
                      "totalsChanged": (t1 != t2) if (t1 and t2) else None}

    checklist = {
        "counts": {"success": len(success), "failed": len(failed), "quotaExceeded": len(quota_failed),
                   "skipped": len(skipped)},
        "multipleRoutes": all(p["routeCount"] >= 2 for p in success) if success else None,
        "totalTransferWalk": all(p["hasTransfers"] and p["hasWalk"] for p in success) if success else None,
        "segmentModeAndTime": all(p["segmentTimes"] for p in success) if success else None,
        "departureTimeParam": "DOC_SUPPORTED" if doc_time_param else "NOT_IN_DOC",
        # 성공률은 한도 초과·미실행을 빼고 실제로 판정한 쌍 기준
        "successRate": round(len(success) / len(answered), 3) if answered else None,
        "successRatePass(>=0.95)": (len(success) / len(answered) >= 0.95) if answered else None,
        "natureDestinationsOk": f"{len(nature_ok)}/{len(nature)}",
        "latencyMs": {"p50": round(percentile(latencies, 50) or 0), "p95": round(percentile(latencies, 95) or 0)},
        "storageTerms": "MANUAL_CHECK_REQUIRED",
    }
    provider_values = ("minTotalMin", "busSubwaySplit")
    public_pairs = [{k: v for k, v in p.items() if k not in provider_values} for p in per_pair]
    public_time = ({k: time_check[k] for k in ("pair", "http", "outcomes", "totalsChanged")}
                   if time_check else None)
    return {"status": "STOPPED_BY_QUOTA" if stopped else "PROBED",
            "calls": len(latencies) + extra_calls, "checklist": checklist,
            "timeParamCheck": public_time, "pairs": public_pairs, "responseSchema": schema,
            "_private": {"pairs": per_pair, "timeParamCheck": time_check} if keep_details else None}


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--provider", choices=sorted(PROVIDERS), action="append")
    ap.add_argument("--exclude", choices=sorted(PROVIDERS), action="append", default=[],
                    help="제외할 제공자 (한도 소진 등). 여러 번 지정 가능")
    ap.add_argument("--limit", type=int, default=None, help="표본 쌍 개수 제한 (기본 30)")
    ap.add_argument("--keep-details", action="store_true",
                    help="쌍별 외부 제공자 값(이동·탑승 시간)을 data/private/phase0/ 에 저장. "
                         "기본은 저장하지 않음 (약관 확인 전, 명세서 17.4)")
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
            result = probe(name, key, pairs, keep_details=args.keep_details)
            c = result["checklist"]
            n = c["counts"]
            print(f"[{name}] 성공 {n['success']} / 실패 {n['failed']} / 한도초과 {n['quotaExceeded']} / "
                  f"미실행 {n['skipped']} | 성공률(판정분) {c['successRate']}, 공원 도착 {c['natureDestinationsOk']}, "
                  f"복수 경로 {c['multipleRoutes']}, 구간 시간 {c['segmentModeAndTime']}, "
                  f"p50/p95 {c['latencyMs']['p50']}/{c['latencyMs']['p95']} ms")
        private = result.pop("_private", None)
        path = write_result(f"transit-{name}", {"provider": name, **result},
                            {"provider": name, **private} if private else None)
        print(f"[{name}] 결과: {path.relative_to(path.parents[3])}")


if __name__ == "__main__":
    main()
