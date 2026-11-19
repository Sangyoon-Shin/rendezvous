"""TAGO(국토교통부 지하철정보) 역 ID 매칭과 시간표 기반 역간 시간 계산 — 명세서 v2.4 8.3.

- 역 매칭: TAGO 역 검색 결과에서 정규화 이름(별칭 반영)이 같고 노선 코드가 같은 항목만 채택한다.
- 역간 시간: 이웃 두 역의 같은 방향 시간표에서 종착역이 같은 열차를 짝지어(앞 역 출발 → 다음 역 도착,
  15분 이내 최소 차이) 중앙값을 낸다. 짝이 MIN_SAMPLES 미만이면 실패로 보고 거리 근사로 넘긴다.
"""
from __future__ import annotations

import json
import re
import statistics
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
TAGO_DIR = ROOT / "data" / "raw" / "api" / "tago"
SEARCH_DIR = TAGO_DIR / "search"
SCHEDULE_DIR = TAGO_DIR / "schedule"
TAGO_BASE = "https://apis.data.go.kr/1613000/SubwayInfo"   # 오퍼레이션은 대문자 G 로 시작 (Phase 0 확인)
DAILY_TYPE = "01"                                          # 평일
MAX_PAIR_SEC = 900
MIN_SAMPLES = 5
# TAGO 의 '1호선'·'2호선' 등에는 부산·대구·대전·광주 노선도 섞여 있다 (Phase C 확인). 역 ID 접두사로 걸러낸다.
NON_CAPITAL_ID_PREFIXES = ("MTRBS", "MTRBG", "MTRDG", "MTRDJ", "MTRGJ")

# TAGO 노선명 → 노선 코드. 처음 보는 노선명은 매칭에서 빠지고 리포트에 남는다.
TAGO_ROUTE_CODES = {
    "1호선": "L1", "2호선": "L2", "3호선": "L3", "4호선": "L4", "5호선": "L5", "6호선": "L6",
    "7호선": "L7", "8호선": "L8", "9호선": "L9", "수인분당": "SB", "수인분당선": "SB", "분당": "SB",
    "경의중앙": "GJ", "경의중앙선": "GJ", "경춘": "GC", "경춘선": "GC", "경강": "GG", "경강선": "GG",
    "서해": "SH", "서해선": "SH", "인천1호선": "IC1", "인천2호선": "IC2", "공항": "AREX", "공항철도": "AREX",
    "신분당": "SBD", "신분당선": "SBD", "에버라인": "EVER", "용인에버라인": "EVER", "의정부": "UJB",
    "의정부경전철": "UJB", "우이신설": "UIS", "우이신설선": "UIS", "김포골드라인": "GIMPO", "김포골드": "GIMPO",
    "신림": "SILLIM", "신림선": "SILLIM", "GTX-A": "GTXA", "GTXA": "GTXA",
}


def norm(name: str) -> str:
    s = re.sub(r"\[.*?\]", "", name)
    s = re.sub(r"\(.*?\)", "", s)
    s = s.replace(" ", "").replace("·", "").replace(".", "")  # TAGO 는 가운뎃점 대신 마침표 (예: 시청.용인대)
    return s[:-1] if s.endswith("역") and len(s) > 2 else s


def search_keywords(nodes: list[dict], aliases: dict[str, str]) -> list[str]:
    """노드마다 검색할 이름: 경유역 이름과 별칭(최신 이름)을 모두 쓴다."""
    words = set()
    for n in nodes:
        words.update(_words(n, aliases))
    return sorted(words)


def _words(n: dict, aliases: dict[str, str]) -> list[str]:
    """검색어: 경유역 정규화 이름, 별칭(최신 이름), 가운뎃점이 있는 원래 표시 이름(예: '시청·용인대')."""
    words = [n["key_name"]]
    if n["key_name"] in aliases:
        words.append(norm(aliases[n["key_name"]]))
    shown = re.sub(r"\(.*?\)", "", n.get("name") or "").replace(" ", "")
    if "·" in shown:
        base = shown[:-1] if shown.endswith("역") else shown
        words += [base, base.replace("·", ".")]
    return words


def search_cache_path(keyword: str) -> Path:
    return SEARCH_DIR / f"{keyword}.json"


def schedule_cache_path(tago_id: str, ud: str) -> Path:
    return SCHEDULE_DIR / f"{tago_id}_{ud}_{DAILY_TYPE}.json"


def load_search(keyword: str) -> list[dict] | None:
    p = search_cache_path(keyword)
    return json.loads(p.read_text(encoding="utf-8")) if p.exists() else None


def load_schedule(tago_id: str, ud: str) -> list[dict] | None:
    p = schedule_cache_path(tago_id, ud)
    return json.loads(p.read_text(encoding="utf-8")) if p.exists() else None


def map_nodes(nodes: list[dict], aliases: dict[str, str]) -> tuple[dict[str, str], dict[str, list]]:
    """노드 id → TAGO 역 ID. 매칭 실패·모호·검색 미완료를 함께 돌려준다."""
    mapping: dict[str, str] = {}
    problems: dict[str, list] = {"not_searched": [], "no_match": [], "ambiguous": [], "unknown_route_names": []}
    unknown_routes: set[str] = set()
    for n in nodes:
        words = _words(n, aliases)
        results, searched = [], False
        for w in words:
            r = load_search(w)
            if r is not None:
                searched = True
                results += r
        if not searched:
            problems["not_searched"].append(n["id"])
            continue
        for r in results:
            if r.get("subwayRouteName") not in TAGO_ROUTE_CODES:
                unknown_routes.add(r.get("subwayRouteName"))
        targets = {norm(w) for w in words}
        hits = {r["subwayStationId"] for r in results
                if norm(r.get("subwayStationName", "")) in targets
                and TAGO_ROUTE_CODES.get(r.get("subwayRouteName")) == n["line"]
                and not r["subwayStationId"].startswith(NON_CAPITAL_ID_PREFIXES)}
        if len(hits) == 1:
            mapping[n["id"]] = hits.pop()
        elif not hits:
            problems["no_match"].append(n["id"])
        else:
            problems["ambiguous"].append(f"{n['id']}: {sorted(hits)}")
    problems["unknown_route_names"] = sorted(x for x in unknown_routes if x)
    return mapping, problems


def _sec(t: str | None) -> int | None:
    if not t or len(t) < 6 or not t[:6].isdigit() or t[:6] == "000000":
        return None
    return int(t[:2]) * 3600 + int(t[2:4]) * 60 + int(t[4:6])


def ride_seconds(a_id: str, b_id: str) -> tuple[float | None, int]:
    """a → b 의 역간 시간(초, 중앙값)과 짝지은 열차 수. 두 방향(U/D) 중 짝이 많은 쪽을 쓴다."""
    best: tuple[float | None, int] = (None, 0)
    for ud in ("U", "D"):
        a, b = load_schedule(a_id, ud), load_schedule(b_id, ud)
        if not a or not b:
            continue
        arrivals: dict[str, list[int]] = {}
        for y in b:
            s = _sec(y.get("arrTime")) or _sec(y.get("depTime"))
            if s is not None:
                arrivals.setdefault(y.get("endSubwayStationId"), []).append(s)
        diffs = []
        for x in a:
            dep = _sec(x.get("depTime")) or _sec(x.get("arrTime"))
            if dep is None:
                continue
            cands = [s - dep for s in arrivals.get(x.get("endSubwayStationId"), []) if 0 < s - dep <= MAX_PAIR_SEC]
            if cands:
                diffs.append(min(cands))
        if len(diffs) > best[1]:
            best = (statistics.median(diffs), len(diffs))
    return best
