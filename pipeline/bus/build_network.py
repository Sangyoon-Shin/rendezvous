"""수도권 버스 노선망 만들기 (D-110): data/raw/bus/ 원천 → data/build/bus_network.json.

경로 조회 한도가 찼을 때의 예상 시간(백엔드 TransitSearch)에만 쓴다. 외부 호출은 없다.

- 정류장 순서와 좌표: 서울 OA-1095, 경기 기반정보(GBIS), 인천 15048265 · 15074309
- 구간 시간: 서울 OA-21217 실측의 평일 평균 (다른 지역 노선도 같은 정류장 사이면 쓴다).
  없으면 1.1분 + 직선거리 1km 당 1.01분 (서울 실측이 있는 경기 노선 구간에 맞춘 식 [가설])
- 기다리는 시간: 배차 간격의 절반, 최대 5분 [가설]. 카카오맵과 비교해 정했다 (12-23, 새 70쌍 평균 오차율 11.3%)
- 배차가 60분을 넘거나 배차를 모르는 노선, 심야와 출퇴근 전용 노선은 뺀다.
  인천은 재배포할 수 있는 배차 자료가 없어 서울 API 에 있는 노선 말고는 모두 5분으로 본다
- 쓰지 않는 자료: 국가교통DB GTFS (승인 없는 이용 · 제공 금지), 인천 노선현황표 (공공누리 변경금지)

실행 (프로젝트 루트):  python -m pipeline.bus.build_network
"""
from __future__ import annotations

import collections
import csv
import datetime as dt
import io
import json
import math
import re
import sys
import zipfile
from pathlib import Path

from pipeline.common.xlsx import read_rows

ROOT = Path(__file__).resolve().parents[2]
RAW = ROOT / "data" / "raw" / "bus"
OUT = ROOT / "data" / "build" / "bus_network.json"

MAX_WAIT = 5.0          # 분 [가설]
MAX_HEADWAY = 60.0      # 분. 이보다 뜸한 노선은 시각표를 보고 타야 해서 뺀다
SPEED_KMH = (3, 90)     # 직선거리 기준 속도가 이 밖이면 잘못된 실측으로 본다
# 서지 않고 지나기만 하는 곳 (고속도로 나들목, 분기점, 요금소). 이름에 표시가 있거나 JC · TG 로 끝난다.
# IC 로 끝나는 이름은 실제로 서는 정류장도 있어(청현마을.수원신갈IC) 표시가 있을 때만 뺀다
NO_STOP = re.compile(r"미정차|\((가상|경유|미경유)\)|(JC|TG)$")
SKIP_NAME = re.compile(r"^(N\d|심야|새벽)|출근|퇴근")

SOURCES = [
    {"name": "서울시 버스노선별 정류소 정보", "id": "OA-1095", "license": "이용허락범위 제한 없음"},
    {"name": "서울시 노선별 정류장 구간별 평균 운행시간 정보", "id": "OA-21217", "license": "이용허락범위 제한 없음"},
    {"name": "서울특별시 노선정보조회 서비스", "id": "15000193", "license": "공공저작물 출처표시 (제1유형)"},
    {"name": "경기도 기반정보 관리 (노선, 정류소, 노선별 정류소)", "id": "15080658", "license": "이용허락범위 제한 없음"},
    {"name": "인천광역시 버스노선별 정류장 현황", "id": "15048265", "license": "이용허락범위 제한 없음"},
    {"name": "인천광역시 시내버스 정류소 현황", "id": "15074309", "license": "이용허락범위 제한 없음"},
]

for _s in (sys.stdout, sys.stderr):
    if hasattr(_s, "reconfigure"):
        _s.reconfigure(encoding="utf-8")


def meters(a: tuple[float, float], b: tuple[float, float]) -> float:
    """두 (위도, 경도) 사이 거리. 백엔드 StationArea.distanceMeters 와 같은 식."""
    x = math.radians(b[1] - a[1]) * math.cos(math.radians((a[0] + b[0]) / 2))
    y = math.radians(b[0] - a[0])
    return math.hypot(x, y) * 6_371_000


def headway(text: str | None) -> float | None:
    """'10~15분', '690분' → 평균 분. 숫자가 없거나 0 이면 None."""
    v = [int(x) for x in re.findall(r"\d+", text or "")]
    return sum(v) / len(v) if v and max(v) > 0 else None


def usable(name: str, minutes: float | None) -> bool:
    return minutes is not None and minutes <= MAX_HEADWAY and not SKIP_NAME.search(name)


def in_area(lat: float, lon: float) -> bool:
    """수도권 근처인지. 원본에 좌표가 (0, 0) 인 정류장이 있다."""
    return 36 < lat < 39 and 124 < lon < 129


def plausible(a, b, minutes: float) -> bool:
    if a is None or b is None:
        return minutes < 20
    return SPEED_KMH[0] <= meters(a, b) / 1000 / (minutes / 60) <= SPEED_KMH[1]


def section_minutes(a: str, b: str, xy: dict, measured: dict) -> float:
    if (a, b) in measured:
        return measured[a, b]
    return 1.1 + 1.01 * meters(xy[a], xy[b]) / 1000 if a in xy and b in xy else 1.5


def assemble(routes: list[dict], xy: dict, names: dict, measured: dict) -> dict:
    """노선 [{name, region, headway, stops, passed}] → 저장 형식. passed = 노선 목록에 서지 않는다고 적힌 정류장.

    좌표가 없거나 서지 않는 정류장은 빼되 지나는 시간은 남긴다.
    노선의 offsets 는 첫 정류장부터 걸린 시간이고 단위는 0.1분이다.
    """
    index: dict[str, int] = {}
    stops, out, seen = [], [], {}
    for r in routes:
        at, ids, offsets, prev = 0.0, [], [], None
        for s in r["stops"]:
            if prev is not None:
                at += section_minutes(prev, s, xy, measured)
            prev = s
            if s not in xy or s in r["passed"] or NO_STOP.search(names.get(s, "")):
                continue
            ids.append(s)
            offsets.append(round(at * 10))
        if len(ids) < 2:
            continue
        wait = round(min(r["headway"] / 2, MAX_WAIT), 1)
        key = (r["name"], tuple(ids))
        if key in seen:                       # 서울 노선은 경기 자료에도 있다
            seen[key][2] = min(seen[key][2], wait)
            continue
        for s in ids:
            if s not in index:
                index[s] = len(stops)
                stops.append([names.get(s, ""), round(xy[s][0], 6), round(xy[s][1], 6)])
        row = [r["name"], r["region"], wait, [index[s] for s in ids], offsets]
        seen[key] = row
        out.append(row)
    return {"stops": stops, "routes": out}


# ---------------------------------------------------------------- 원천 읽기

def one(pattern: str) -> Path:
    found = sorted(RAW.glob(pattern))
    if not found:
        raise SystemExit(f"data/raw/bus/{pattern} 없음 (data/README.md '버스' 절 참고)")
    return found[-1]


def sheets(path: Path) -> list[list[str]]:
    with zipfile.ZipFile(path) as z:
        n = sum(x.startswith("xl/worksheets/sheet") for x in z.namelist())
    return [r for i in range(n) for r in read_rows(str(path), i + 1) if r and r[0].isdigit()]


def read_csv(path: Path) -> list[list[str]]:
    raw = path.read_bytes()
    text = raw.decode("utf-8-sig") if raw[:3] == b"\xef\xbb\xbf" else raw.decode("cp949")
    return list(csv.reader(io.StringIO(text)))[1:]


def measured_minutes(path: Path, xy: dict) -> dict:
    """(출발 정류장, 도착 정류장) → 평일 평균 분."""
    total = collections.defaultdict(lambda: [0.0, 0])
    with zipfile.ZipFile(path) as z, z.open(z.namelist()[0]) as f:
        rows = csv.reader(io.TextIOWrapper(f, encoding="cp949", newline=""))
        next(rows)
        for r in rows:
            sec = float(r[4] or 0)
            if sec > 0 and dt.datetime.strptime(r[0], "%Y%m%d").weekday() < 5:
                t = total[r[2], r[3]]
                t[0] += sec
                t[1] += 1
    avg = {k: s / n / 60 for k, (s, n) in total.items()}
    return {k: m for k, m in avg.items() if plausible(xy.get(k[0]), xy.get(k[1]), m)}


def ordered(rows, key, seq, stop, name) -> dict:
    """노선 → {stops: 지나는 순서, passed: 서지 않는 정류장}"""
    d, passed = collections.defaultdict(list), collections.defaultdict(set)
    for r in rows:
        d[key(r)].append((int(r[seq]), r[stop]))
        if NO_STOP.search(r[name]):
            passed[key(r)].add(r[stop])
    return {k: dict(stops=[s for _, s in sorted(v)], passed=passed[k]) for k, v in d.items()}


def main() -> None:
    seoul = sheets_by_header(one("seoul/OA-1095/서울*.xlsx"))
    api = {x["busRouteId"]: x for x in json.loads(one("seoul/api_15000193/*.json").read_text(encoding="utf-8"))
           ["msgBody"]["itemList"]}
    gg_route = [r + [""] * (15 - len(r)) for r in sheets(one("gyeonggi/gbis/GGD_RouteInfo_M.xlsx"))]
    gg_seq = sheets(one("gyeonggi/gbis/GGD_RouteStationInfo_M.xlsx"))
    gg_stop = sheets(one("gyeonggi/gbis/GGD_StationInfo_M.xlsx"))
    ic_seq = read_csv(one("incheon/15048265/*.csv"))
    ic_stop = read_csv(one("incheon/15074309/*.csv"))

    xy, names = {}, {}
    for r in gg_stop:
        if r[6] and r[7]:
            xy[r[8]], names[r[8]] = (float(r[7]), float(r[6])), r[1]
    for r in ic_stop:                         # 원본의 '위도' 칸에 경도가, '경도' 칸에 위도가 들어 있다
        if r[3] not in xy:
            xy[r[3]], names[r[3]] = (float(r[9]), float(r[7])), r[1]
    for r in seoul:
        xy[r[3]], names[r[3]] = (float(r[7]), float(r[6])), r[5]
    xy = {k: p for k, p in xy.items() if in_area(*p)}
    measured = measured_minutes(one("seoul/OA-21217/*.zip"), xy)

    api_headway = {k: headway(x.get("term")) for k, x in api.items()}
    candidates = []
    seoul_name = {r[0]: r[1] for r in seoul}
    for k, seq in ordered(seoul, lambda r: r[0], 2, 3, 5).items():
        candidates.append(dict(name=seoul_name[k], region="서울", headway=api_headway.get(k), **seq))
    gg_headway = {r[4]: headway(r[9]) for r in reversed(gg_route)}
    gg_name = {**{r[1]: r[2] for r in gg_seq}, **{r[4]: r[3] for r in gg_route}}
    for k, seq in ordered(gg_seq, lambda r: r[1], 3, 5, 4).items():
        candidates.append(dict(name=gg_name[k], region="경기", headway=gg_headway.get(k), **seq))
    ic_name = {r[4]: r[3] for r in ic_seq}
    for (_, k), seq in ordered(ic_seq, lambda r: (r[2], r[4]), 5, 8, 6).items():
        candidates.append(dict(name=ic_name[k], region="인천", headway=api_headway.get(k) or 2 * MAX_WAIT, **seq))

    routes = [c for c in candidates if usable(c["name"], c["headway"])]
    net = assemble(routes, xy, names, measured)
    now = dt.datetime.now()
    head = {"version": now.strftime("%Y%m%d-%H%M%S"), "generatedAt": now.isoformat(timespec="seconds"),
            "timesAsOf": one("seoul/OA-21217/*.zip").stem.rsplit("_", 1)[-1], "sources": SOURCES}
    write(head, net)
    by = collections.Counter(r[1] for r in net["routes"])
    print(f"{OUT.relative_to(ROOT)}: 정류장 {len(net['stops'])}, 노선 {len(net['routes'])} {dict(by)}, "
          f"뺀 노선 {len(candidates) - len(routes)}, {OUT.stat().st_size / 1e6:.1f}MB")


def sheets_by_header(path: Path) -> list[list[str]]:
    return [r for r in read_rows(str(path))[1:] if len(r) > 7 and r[6] and r[7]]


def write(head: dict, net: dict) -> None:
    """정류장·노선을 한 줄에 하나씩 써서 git 에서 바뀐 줄만 보이게 한다."""
    def line(v) -> str:
        return json.dumps(v, ensure_ascii=False, separators=(",", ":"))
    parts = [f'"{k}": {line(v)}' for k, v in head.items()]
    parts += [f'"{k}": [\n' + ",\n".join(map(line, net[k])) + "\n]" for k in ("stops", "routes")]
    OUT.write_text("{\n" + ",\n".join(parts) + "\n}\n", encoding="utf-8")


if __name__ == "__main__":
    main()
