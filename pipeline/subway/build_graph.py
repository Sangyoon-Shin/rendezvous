"""지하철 그래프 구축 — 명세서 v2.4 8.3 (C1 역 노드 확정, C2 간선 생성).

입력
  - data/raw/api/route_stations_*.json : 도시철도 노선별 경유역 정보 API 응답 (역 순서)
  - data/raw/*도시철도역사정보*.xlsx    : 전국도시철도역사정보표준데이터 (역 좌표)
  - pipeline/subway/corrections.json    : 노선 대응표·별칭표·지선/순환 경로·구간 연결·좌표 보충
출력
  - data/build/subway_graph.json        : 노드·간선 (git 제외, 다시 만들 수 있는 산출물)
  - docs/graph/subway-graph-report.md   : 품질 리포트 (커밋)

역간 시간은 C3(TAGO 시간표)에서 채운다. 지금 RIDE 간선의 time_source 는 PENDING 이다.

실행 (프로젝트 루트):  python -m pipeline.subway.build_graph
"""
from __future__ import annotations

import collections
import json
import math
import re
import sys
from datetime import datetime
from pathlib import Path

from pipeline.common.xlsx import read_rows
from pipeline.subway import tago

ROOT = Path(__file__).resolve().parents[2]
CORRECTIONS = Path(__file__).with_name("corrections.json")
ROUTE_DIR = ROOT / "data" / "raw" / "api"
OUT_GRAPH = ROOT / "data" / "build" / "subway_graph.json"
OUT_REPORT = ROOT / "docs" / "graph" / "subway-graph-report.md"

BBOX = (36.8, 38.4, 126.3, 127.9)        # 수도권 대략 범위 (위도 min/max, 경도 min/max)
GROUP_RADIUS_M = 300                       # 같은 역(환승 묶음)으로 볼 좌표 거리 [가설, v2.4 미결]
TRANSFER_FLAG_RADIUS_M = 1000              # 두 노드 모두 좌표 파일에 '환승역'이면 이 거리까지 같은 역으로 본다
                                           # (서울 1·4호선 302m, 잠실 2·8호선 394m, 노원 4·7호선 306m 실측)
TRANSFER_MINUTES = 5                       # 환승 시간 가정값 [가설]
LONG_EDGE_M = 6000                         # 리포트에서 확인할 긴 간선 기준
ESTIMATE_KMH = 35                          # 거리 근사용 표정속도 [가설]
DWELL_MIN = 0.5                            # 거리 근사에 더하는 정차 시간(분) [가설]
MIN_KMH, MAX_KMH = 5, 200                  # 시간표로 구한 역간 속도가 이 범위를 벗어나면 짝짓기 오류로 보고 버린다

for _s in (sys.stdout, sys.stderr):
    if hasattr(_s, "reconfigure"):
        _s.reconfigure(encoding="utf-8")


# ---------------------------------------------------------------- 공통 도구

def norm(name: str) -> str:
    """'[노선]', '(부역명)', 공백, 가운뎃점, 끝의 '역'을 없앤 비교용 이름."""
    s = re.sub(r"\[.*?\]", "", name)
    s = re.sub(r"\(.*?\)", "", s)
    s = s.replace(" ", "").replace("·", "")
    return s[:-1] if s.endswith("역") and len(s) > 2 else s


def display(name: str) -> str:
    return re.sub(r"\s*\[.*?\]\s*$", "", name).strip()


def haversine_m(a: tuple[float, float], b: tuple[float, float]) -> float:
    lat1, lon1, lat2, lon2 = map(math.radians, (a[0], a[1], b[0], b[1]))
    h = math.sin((lat2 - lat1) / 2) ** 2 + math.cos(lat1) * math.cos(lat2) * math.sin((lon2 - lon1) / 2) ** 2
    return 2 * 6371000 * math.asin(math.sqrt(h))


def in_bbox(lat: float, lon: float) -> bool:
    return BBOX[0] < lat < BBOX[1] and BBOX[2] < lon < BBOX[3]


def node_id(line: str, name: str) -> str:
    return f"{line}:{name}"


# ---------------------------------------------------------------- 입력

def load_route_rows() -> tuple[list[dict], str]:
    files = sorted(ROUTE_DIR.glob("route_stations_*.json"))
    if not files:
        raise SystemExit("data/raw/api/route_stations_*.json 이 없음 (경유역 API 응답 캐시)")
    return json.loads(files[-1].read_text(encoding="utf-8")), files[-1].name


def load_station_file() -> tuple[list[dict], str]:
    files = sorted((ROOT / "data" / "raw").glob("*도시철도역사정보*.xlsx"))
    if not files:
        raise SystemExit("data/raw/ 에 '*도시철도역사정보*.xlsx' 가 없음 (data/README.md 참고)")
    rows = read_rows(str(files[-1]))
    return [dict(zip(rows[0], r)) for r in rows[1:]], files[-1].name


# ---------------------------------------------------------------- 구축

def build() -> dict:
    corr = json.loads(CORRECTIONS.read_text(encoding="utf-8"))
    routes, route_src = load_route_rows()
    station_rows, file_src = load_station_file()
    issues: dict[str, list] = collections.defaultdict(list)

    # C1-1. 노드 = (노선 코드, 정규화 이름) — 경유역 API 기준
    nodes: dict[str, dict] = {}
    group_members: dict[str, list[tuple[int, str]]] = collections.defaultdict(list)
    for r in routes:
        line = corr["line_codes"].get(r["rte_id"])
        if not line:
            issues["unknown_route_group"].append(r["rte_id"])
            continue
        n = norm(r["sttn_nm"])
        nid = node_id(line, n)
        node = nodes.setdefault(nid, {
            "id": nid, "line": line, "line_name": corr["line_names"][line], "key_name": n,
            "name": display(r["sttn_nm"]), "route_station_ids": [], "route_groups": [],
            "lat": None, "lon": None, "coord_source": None, "file_station_id": None, "group_id": None,
        })
        node["route_station_ids"].append(r["sttn_id"])
        if r["rte_id"] not in node["route_groups"]:
            node["route_groups"].append(r["rte_id"])
        group_members[r["rte_id"]].append((int(r["sttn_seq"]), n))

    # C1-2. 좌표: 같은 이름(별칭 반영) + 노선 코드가 맞는 좌표 파일 행만 확정 (동명이역 보호)
    file_index: dict[str, list[dict]] = collections.defaultdict(list)
    bad_coord_rows = []
    for row in station_rows:
        try:
            lat, lon = float(row["역위도"]), float(row["역경도"])
        except (TypeError, ValueError):
            continue
        if not in_bbox(lat, lon):
            bad_coord_rows.append(f"{row['역사명']} ({row['노선명']})")
            continue
        file_index[norm(row["역사명"])].append({**row, "_lat": lat, "_lon": lon,
                                               "_codes": corr["file_line_codes"].get(row["노선명"], [])})
    # 범위 밖 행 중 수도권 노선 역 이름과 겹치는 것만 남긴다 (부산·대구 등 다른 지역 행은 정상 제외)
    route_names = {norm(r["sttn_nm"]) for r in routes}
    issues["file_rows_outside_bbox"] = sorted({x for x in bad_coord_rows
                                               if norm(x.split(" (")[0]) in route_names})

    for node in nodes.values():
        target = norm(corr["aliases"].get(node["key_name"], node["key_name"]))
        cands = file_index.get(target, [])
        same_line = [c for c in cands if node["line"] in c["_codes"]]
        supplement = corr["supplement_coords"].get(node["id"])
        if supplement and supplement.get("override"):
            # 좌표 파일 값이 틀린 것으로 확인된 역 (예: 이웃 역과 같은 좌표)
            node.update(lat=supplement["lat"], lon=supplement["lon"], coord_source="SUPPLEMENTED",
                        file_transfer=any("환승" in (c.get("환승역구분") or "") for c in same_line),
                        address=supplement.get("address") or (same_line[0].get("역사도로명주소") if same_line else None))
        elif same_line:
            first = same_line[0]
            far = [c for c in same_line[1:] if haversine_m((first["_lat"], first["_lon"]),
                                                           (c["_lat"], c["_lon"])) > GROUP_RADIUS_M]
            if far:
                issues["ambiguous_same_line_coords"].append(node["id"])
            node.update(lat=first["_lat"], lon=first["_lon"], coord_source="FILE",
                        file_station_id=first["역번호"], name=first["역사명"],
                        file_transfer="환승" in (first.get("환승역구분") or ""),
                        address=first.get("역사도로명주소") or None)
        elif supplement:
            node.update(lat=supplement["lat"], lon=supplement["lon"], coord_source="SUPPLEMENTED",
                        address=supplement.get("address"))
        elif cands:
            # 같은 노선 행은 없지만 같은 이름의 다른 노선 역이 있다 → 같은 역사로 보고 좌표를 빌린다 (추정)
            c = cands[0]
            node["address"] = c.get("역사도로명주소") or None
            if len({(round(x["_lat"], 3), round(x["_lon"], 3)) for x in cands}) > 1 and any(
                    haversine_m((c["_lat"], c["_lon"]), (x["_lat"], x["_lon"])) > GROUP_RADIUS_M for x in cands):
                issues["other_line_coord_ambiguous"].append(node["id"])
            node.update(lat=c["_lat"], lon=c["_lon"], coord_source="OTHER_LINE")
        else:
            node["coord_source"] = "MISSING"
            issues["missing_coords"].append(node["id"])

    # C1-2a. 시·도 없이 동부터 적힌 주소 보완 (지역 범위 판정은 주소 앞부분으로 한다)
    for nid, prefix in corr.get("address_prefix", {}).items():
        node = nodes.get(nid)
        if node is None:
            issues["address_prefix_unknown_node"].append(nid)
        elif node.get("address") and not node["address"].startswith(prefix.strip().split()[0]):
            node["address"] = prefix + node["address"]

    # C1-2b. 공유 선로 구간: 다른 노선 역을 함께 쓰는 노드를 via 노선 좌표로 만든다
    for sp in corr.get("shared_paths", []):
        for name in sp["path"]:
            nid, via_id = node_id(sp["line"], name), node_id(sp["via"], name)
            if nid in nodes:
                continue
            via = nodes.get(via_id)
            if not via:
                issues["shared_path_via_missing"].append(f"{sp['line']} via {via_id}")
                continue
            nodes[nid] = {**{k: via[k] for k in ("lat", "lon", "name", "file_station_id", "file_transfer", "address")
                             if k in via},
                          "id": nid, "line": sp["line"], "line_name": corr["line_names"][sp["line"]],
                          "key_name": name, "route_station_ids": [], "route_groups": [],
                          "coord_source": f"SHARED:{sp['via']}", "group_id": None}
        if sp.get("verify"):
            issues["shared_paths_to_verify"].append(f"{sp['line']} via {sp['via']}: {' - '.join(sp['path'])}")

    # C1-3. 환승 묶음: 이름(별칭 반영)이 같고 (300m 이내 또는 둘 다 '환승역' 표시이며 1km 이내)인 노드들
    def same_station(a: dict, b: dict) -> bool:
        if a["lat"] is None or b["lat"] is None:
            return False
        d = haversine_m((a["lat"], a["lon"]), (b["lat"], b["lon"]))
        return d <= GROUP_RADIUS_M or (a.get("file_transfer") and b.get("file_transfer")
                                       and d <= TRANSFER_FLAG_RADIUS_M)

    by_name: dict[str, list[dict]] = collections.defaultdict(list)
    for node in nodes.values():
        by_name[norm(corr["aliases"].get(node["key_name"], node["key_name"]))].append(node)
    group_seq = 0
    for name, members in sorted(by_name.items()):
        for node in members:
            if node["group_id"]:
                continue
            group_seq += 1
            gid = f"G{group_seq:04d}"
            node["group_id"] = gid
            # 묶음에 들어온 노드와 가까운 노드를 차례로 끌어들인다 (A-B, B-C 가 가까우면 A·B·C 한 묶음)
            frontier = [node]
            while frontier:
                cur = frontier.pop()
                for other in members:
                    if not other["group_id"] and same_station(cur, other):
                        other["group_id"] = gid
                        frontier.append(other)
        if len(members) > 1 and len({m["group_id"] for m in members}) > 1:
            issues["same_name_split_groups"].append(
                f"{name}: " + ", ".join(f"{m['line']}→{m['group_id']}" for m in members))

    # C2. RIDE 간선: 그룹 순번(또는 보정 경로) + 구간 연결
    edges: dict[tuple[str, str], dict] = {}

    def add_ride(line: str, a: str, b: str, oneway: bool, origin: str) -> None:
        ia, ib = node_id(line, a), node_id(line, b)
        if ia not in nodes or ib not in nodes:
            issues["edge_unknown_station"].append(f"{origin}: {ia} → {ib}")
            return
        pairs = [(ia, ib)] if oneway else [(ia, ib), (ib, ia)]
        for f, t in pairs:
            edges.setdefault((f, t), {"from": f, "to": t, "kind": "RIDE", "line": line, "minutes": None,
                                      "time_source": "PENDING", "estimated": None, "sample_count": 0,
                                      "origin": origin})

    for rid, members in group_members.items():
        line = corr["line_codes"][rid]
        names_in_group = {n for _, n in members}
        override = corr["group_paths"].get(rid)
        if override:
            covered = set()
            for item in override:
                path, oneway = (item["path"], item.get("oneway", False)) if isinstance(item, dict) else (item, False)
                unknown = [p for p in path if p not in names_in_group]
                if unknown:
                    issues["path_name_not_in_group"].append(f"{rid}: {unknown}")
                covered.update(path)
                for a, b in zip(path, path[1:]):
                    add_ride(line, a, b, oneway, f"path:{rid}")
            missing = sorted(names_in_group - covered)
            if missing:
                issues["group_station_not_in_paths"].append(f"{rid}: {missing}")
        else:
            ordered = [n for _, n in sorted(members)]
            for a, b in zip(ordered, ordered[1:]):
                add_ride(line, a, b, False, f"seq:{rid}")

    for j in corr["joins"]:
        add_ride(j["line"], j["a"], j["b"], False, "join")

    for sp in corr.get("shared_paths", []):
        if "replaces" in sp:  # 중간 역을 건너뛴 순번 간선 제거 (예: 수인분당선 사리→달월)
            a, b = (node_id(sp["line"], x) for x in sp["replaces"])
            if not (edges.pop((a, b), None) and edges.pop((b, a), None)):
                issues["shared_path_replace_not_found"].append(f"{a} ↔ {b}")
        for a, b in zip(sp["path"], sp["path"][1:]):
            add_ride(sp["line"], a, b, False, f"shared:{sp['via']}")

    # C2. TRANSFER 간선: 같은 환승 묶음 안의 다른 노선 노드끼리 (가정값)
    by_group: dict[str, list[dict]] = collections.defaultdict(list)
    for node in nodes.values():
        by_group[node["group_id"]].append(node)
    for gid, members in by_group.items():
        for a in members:
            for b in members:
                if a["line"] != b["line"]:
                    edges[(a["id"], b["id"])] = {"from": a["id"], "to": b["id"], "kind": "TRANSFER",
                                                 "line": None, "minutes": TRANSFER_MINUTES,
                                                 "time_source": "ASSUMED", "estimated": True,
                                                 "sample_count": 0, "origin": "group"}

    # C3. 역간 시간: TAGO 시간표 짝짓기 → 실패하면 좌표 거리 근사 (명세서 v2.4 8.3)
    tago_map, tago_problems = tago.map_nodes(list(nodes.values()), corr["aliases"])
    for nid, tid in tago_map.items():
        nodes[nid]["tago_id"] = tid
    for k in ("no_match", "ambiguous"):
        issues[f"tago_{k}"] = tago_problems[k]
    have_schedules = tago.SCHEDULE_DIR.exists() and any(tago.SCHEDULE_DIR.iterdir())

    # 거리와 긴 간선
    for e in edges.values():
        a, b = nodes[e["from"]], nodes[e["to"]]
        e["length_m"] = (round(haversine_m((a["lat"], a["lon"]), (b["lat"], b["lon"])))
                         if a["lat"] is not None and b["lat"] is not None else None)
        if e["kind"] == "RIDE" and e["length_m"] is not None and e["length_m"] < 200 and e["from"] < e["to"]:
            issues["short_ride_edges"].append(f"{e['from']} ↔ {e['to']} ({e['length_m']}m)")
        if e["kind"] == "RIDE" and e["length_m"] and e["length_m"] > LONG_EDGE_M and e["from"] < e["to"]:
            issues["long_ride_edges"].append(f"{e['from']} ↔ {e['to']} ({e['length_m']/1000:.1f}km)")
        if e["kind"] != "RIDE" or not have_schedules:
            continue
        ta, tb = tago_map.get(e["from"]), tago_map.get(e["to"])
        sec, samples = tago.ride_seconds(ta, tb) if ta and tb else (None, 0)
        # 200m 미만이면 좌표 문제로 보고 속도 검사를 하지 않는다 (아래 short_ride_edges 로 보고)
        speed = (e["length_m"] / sec * 3.6) if (sec and e["length_m"] and e["length_m"] >= 200) else None
        plausible = sec is not None and samples >= tago.MIN_SAMPLES and (speed is None or MIN_KMH <= speed <= MAX_KMH)
        if plausible:
            e.update(minutes=round(sec / 60, 2), time_source="TIMETABLE", estimated=False, sample_count=samples)
        else:
            if sec is not None and samples >= tago.MIN_SAMPLES:
                issues["timetable_rejected_speed"].append(f"{e['from']} → {e['to']}: {sec}s, {speed:.0f}km/h")
            e.update(minutes=round(e["length_m"] / 1000 / ESTIMATE_KMH * 60 + DWELL_MIN, 2) if e["length_m"] else None,
                     time_source="DISTANCE_ESTIMATE", estimated=True, sample_count=samples)
            issues["timetable_failed_edges"].append(
                f"{e['from']} → {e['to']} (짝 {samples}" + ("" if ta and tb else ", TAGO ID 없음") + ")")

    degree = collections.Counter()
    for e in edges.values():
        if e["kind"] == "RIDE":
            degree[e["from"]] += 1
            degree[e["to"]] += 1
    issues["isolated_nodes"] = sorted(n for n in nodes if degree[n] == 0)

    return {
        "graphVersion": datetime.now().strftime("%Y%m%d-%H%M%S"),
        "sources": {"routeStations": route_src, "stationFile": file_src, "corrections": CORRECTIONS.name},
        "params": {"groupRadiusM": GROUP_RADIUS_M, "transferMinutes": TRANSFER_MINUTES},
        "nodes": sorted(nodes.values(), key=lambda n: n["id"]),
        "edges": sorted(edges.values(), key=lambda e: (e["from"], e["to"])),
        "issues": {k: v for k, v in issues.items()},
    }


# ---------------------------------------------------------------- 리포트

def report(g: dict) -> str:
    nodes, edges, iss = g["nodes"], g["edges"], g["issues"]
    coord = collections.Counter(n["coord_source"] for n in nodes)
    ride = [e for e in edges if e["kind"] == "RIDE"]
    transfer = [e for e in edges if e["kind"] == "TRANSFER"]
    groups = {n["group_id"] for n in nodes}
    per_line = collections.Counter(n["line"] for n in nodes)
    lines = [
        "# 지하철 그래프 품질 리포트",
        "",
        f"- 그래프 버전: `{g['graphVersion']}`",
        f"- 입력: `{g['sources']['routeStations']}`, `{g['sources']['stationFile']}`, `{g['sources']['corrections']}`",
        f"- 파라미터: 환승 묶음 반경 {g['params']['groupRadiusM']}m, 환승 시간 {g['params']['transferMinutes']}분 [가설]",
        "- 생성: `python -m pipeline.subway.build_graph` (명세서 v2.4 8.3)",
        "",
        "## 요약",
        "",
        "| 항목 | 값 |",
        "|---|---|",
        f"| 노드(노선별 역) | {len(nodes)} |",
        f"| 역(환승 묶음) | {len(groups)} |",
        f"| RIDE 간선(방향별) | {len(ride)} |",
        f"| TRANSFER 간선(방향별) | {len(transfer)} |",
        f"| 좌표 출처 | " + ", ".join(f"{k} {v}" for k, v in sorted(coord.items())) + " |",
        f"| 고립 노드 | {len(iss.get('isolated_nodes', []))} |",
        f"| RIDE 시간 출처 | " + ", ".join(f"{k} {v}" for k, v in sorted(
            collections.Counter(e["time_source"] for e in ride).items())) + " |",
        f"| RIDE 추정 비율 | {sum(1 for e in ride if e['estimated'])/len(ride)*100:.1f}% (목표 20% 이하 [가설]) |"
        if ride and all(e["time_source"] != "PENDING" for e in ride) else "| RIDE 추정 비율 | 시간표 미수집 (PENDING) |",
        f"| TAGO 역 ID 매칭 | {sum(1 for n in nodes if n.get('tago_id'))}/{len(nodes)} |",
        "",
        "## 노선별 RIDE 간선 시간 출처",
        "",
        "| 노선 | 간선 | 시간표 | 거리 근사 | 추정 비율 |",
        "|---|---|---|---|---|",
    ]
    by_line = collections.defaultdict(list)
    for e in ride:
        by_line[e["line"]].append(e)
    lname = {n["line"]: n["line_name"] for n in nodes}
    for line, es in sorted(by_line.items()):
        tt = sum(1 for e in es if e["time_source"] == "TIMETABLE")
        est = sum(1 for e in es if e["time_source"] == "DISTANCE_ESTIMATE")
        lines.append(f"| {lname[line]} (`{line}`) | {len(es)} | {tt} | {est} | {est/len(es)*100:.0f}% |")
    lines += [
        "",
        "## 노선별 노드 수",
        "",
        "| 노선 | 노드 |",
        "|---|---|",
    ]
    names = {n["line"]: n["line_name"] for n in nodes}
    lines += [f"| {names[k]} (`{k}`) | {v} |" for k, v in sorted(per_line.items())]
    lines += ["", "## 확인 필요 항목", ""]
    labels = {
        "missing_coords": "좌표 없음 (보충 필요)",
        "other_line_coord_ambiguous": "다른 노선 좌표를 빌렸는데 후보가 여러 곳",
        "ambiguous_same_line_coords": "같은 노선 후보 좌표가 여러 곳",
        "same_name_split_groups": "이름은 같지만 300m를 넘어 다른 역으로 나뉨 (동명이역 또는 좌표 확인)",
        "edge_unknown_station": "간선 끝 역을 찾지 못함",
        "path_name_not_in_group": "보정 경로의 역이 그룹에 없음",
        "group_station_not_in_paths": "보정 경로에서 빠진 그룹 역",
        "long_ride_edges": f"{LONG_EDGE_M/1000:.0f}km를 넘는 RIDE 간선 (실제 장거리인지 확인)",
        "isolated_nodes": "고립 노드",
        "file_rows_outside_bbox": "수도권 범위 밖 좌표라 제외한 좌표 파일 행",
        "unknown_route_group": "노선 코드가 없는 경유역 그룹",
        "shared_paths_to_verify": "공유 선로 구간 중 실제 운행을 다시 확인할 것",
        "shared_path_via_missing": "공유 선로 구간의 기준 노선 역이 없음",
        "shared_path_replace_not_found": "공유 선로로 대체할 순번 간선을 찾지 못함",
        "short_ride_edges": "200m 미만 RIDE 간선 — 이웃 역 좌표가 같은 원천 오류 의심 (supplement_coords --ids 로 보정)",
        "tago_no_match": "TAGO 역 ID 를 찾지 못한 노드 (거리 근사로 처리)",
        "tago_ambiguous": "TAGO 역 ID 후보가 여러 개인 노드",
        "timetable_rejected_speed": f"시간표 결과의 속도가 {MIN_KMH}~{MAX_KMH}km/h 밖이라 버린 간선",
        "timetable_failed_edges": "시간표 짝짓기 실패로 거리 근사를 쓴 간선 (방향별)",
    }
    for key, label in labels.items():
        items = iss.get(key) or []
        lines.append(f"### {label} — {len(items)}건")
        lines.append("")
        lines += [f"- {x}" for x in items] or ["- 없음"]
        lines.append("")
    oth = [n["id"] for n in nodes if n["coord_source"] == "OTHER_LINE"]
    lines += [f"### 다른 노선 좌표를 빌린 노드 (`OTHER_LINE`) — {len(oth)}건", ""]
    lines += [f"- {x}" for x in oth] or ["- 없음"]
    lines.append("")
    return "\n".join(lines)


def main() -> None:
    g = build()
    OUT_GRAPH.parent.mkdir(parents=True, exist_ok=True)
    OUT_GRAPH.write_text(json.dumps(g, ensure_ascii=False, indent=1), encoding="utf-8")
    OUT_REPORT.parent.mkdir(parents=True, exist_ok=True)
    OUT_REPORT.write_text(report(g), encoding="utf-8")
    iss = g["issues"]
    print(f"노드 {len(g['nodes'])}, 간선 {len(g['edges'])}, 고립 {len(iss.get('isolated_nodes', []))}, "
          f"좌표 없음 {len(iss.get('missing_coords', []))}, 간선 오류 {len(iss.get('edge_unknown_station', []))}")
    print(f"그래프: {OUT_GRAPH.relative_to(ROOT)}  리포트: {OUT_REPORT.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
