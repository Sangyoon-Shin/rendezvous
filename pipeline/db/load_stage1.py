"""1단계 데이터 DB 적재 — 명세서 v2.5 C5.

data/build/subway_graph.json 과 data/build/station_metrics.json 을
station_group / transit_hub / subway_edge / station_area_metric 테이블에 넣는다.

- 테이블은 Flyway V2 가 만든다 (백엔드를 local 프로필로 한 번 실행).
- 한 트랜잭션 안에서 네 테이블을 비우고 다시 채운다. 여러 번 실행해도 결과가 같다.
  중간에 실패하면 전부 되돌아가 이전 데이터가 남는다.
- 추천 기록(recommendation_candidate, Flyway V3)이 station_group 을 참조하므로 함께 비워야 TRUNCATE 가 된다.
  분석용 기록(명세서 22장)을 몰래 지우지 않도록, 기록이 1건이라도 있으면 아무것도 지우지 않고 멈춘다.
  기록을 지우고 적재하려면 --reset-history (후보·지표 기록만 지우고 recommendation 작업 행은 남긴다).
- 추가 라이브러리 없이 SQL 을 만들어 psql 로 실행한다. 기본은 DB 컨테이너 안의 psql
  (docker exec -i meetpoint-db psql ...). 다른 psql 을 쓰려면 PSQL_CMD 환경 변수로 바꾼다.
  비밀번호는 다루지 않는다 (컨테이너 안 로컬 접속).

실행 (프로젝트 루트):
  python -m pipeline.db.load_stage1            # 적재
  python -m pipeline.db.load_stage1 --sql-only # data/build/load_stage1.sql 만 만든다
  python -m pipeline.db.load_stage1 --reset-history # 추천 후보 기록을 지우고 적재
"""
from __future__ import annotations

import argparse
import json
import os
import re
import shlex
import subprocess
import sys
from pathlib import Path

from pipeline.places import station_metrics as sm

ROOT = Path(__file__).resolve().parents[2]
GRAPH = ROOT / "data" / "build" / "subway_graph.json"
METRICS = ROOT / "data" / "build" / "station_metrics.json"
SQL_OUT = ROOT / "data" / "build" / "load_stage1.sql"
TABLES = ["station_area_metric", "subway_edge", "transit_hub", "station_group"]
# station_group 을 참조하는 추천 기록 (V3). 비어 있어도 TRUNCATE 목록에 있어야 PostgreSQL 이 허용한다.
HISTORY_TABLES = ["recommendation_metric", "recommendation_candidate"]
HISTORY_GUARD_MESSAGE = "추천 기록(recommendation_candidate)이 있어 적재를 멈춤"

for _s in (sys.stdout, sys.stderr):
    if hasattr(_s, "reconfigure"):
        _s.reconfigure(encoding="utf-8")


# ---------------------------------------------------------------- SQL 값

def lit(v) -> str:
    if v is None:
        return "NULL"
    if isinstance(v, bool):
        return "TRUE" if v else "FALSE"
    if isinstance(v, (int, float)):
        return repr(v)
    if isinstance(v, (dict, list)):
        return lit(json.dumps(v, ensure_ascii=False)) + "::jsonb"
    return "'" + str(v).replace("'", "''") + "'"


def point(lat: float, lon: float) -> str:
    return f"ST_SetSRID(ST_MakePoint({lon!r}, {lat!r}), 4326)"


def insert(table: str, cols: list[str], rows: list[list[str]], chunk: int = 500) -> list[str]:
    out = []
    for i in range(0, len(rows), chunk):
        values = ",\n".join("(" + ", ".join(r) + ")" for r in rows[i:i + chunk])
        out.append(f"INSERT INTO {table} ({', '.join(cols)}) VALUES\n{values};")
    return out


# ---------------------------------------------------------------- 행 만들기

def hub_coord_source(raw: str) -> tuple[str, str | None]:
    if raw.startswith("SHARED:"):
        return "SHARED", raw.split(":", 1)[1]
    return raw, None


# 지표 코드 ← station_metrics.json 경로
METRIC_PATHS = {
    "restaurant_500m": ("area500", "restaurant"),
    "bar_500m": ("area500", "bar"),
    "cafe_500m": ("area500", "cafe"),
    "dessert_500m": ("area500", "dessert"),
    "food_all_500m": ("area500", "foodAll"),
    "restaurant_small_kinds_500m": ("restaurantSmallKinds500",),
    "restaurant_mid_entropy_500m": ("restaurantMidEntropy500",),
    "commercial_activity_pct": ("commercialActivityPct",),
    "menu_small_kinds_5min": ("benefitInputs", "menuSmallKinds5min"),
    "cafes_near_food_cluster_5min": ("benefitInputs", "cafesNearFoodCluster5min"),
    "bars_near_food_cluster_5min": ("benefitInputs", "barsNearFoodCluster5min"),
    "walk_to_food_cluster_min": ("benefitInputs", "walkToFoodClusterMin"),
    "cafes_5min": ("benefitInputs", "cafes5min"),
    # 여가 업소 (D-41)
    "karaoke_500m": ("leisure500", "karaoke"),
    "pc_game_500m": ("leisure500", "pcGame"),
    "study_500m": ("leisure500", "study"),
    "sports_500m": ("leisure500", "sports"),
    "sports_kinds_500m": ("leisure500", "sportsKinds"),
    "bowling_500m": ("leisure500", "bowling"),
    "billiards_500m": ("leisure500", "billiards"),
    "boardgame_500m": ("leisure500", "boardgame"),
    "karaoke_5min": ("leisure5min", "karaoke"),
    "study_5min": ("leisure5min", "study"),
    "sports_5min": ("leisure5min", "sports"),
    "boardgame_5min": ("leisure5min", "boardgame"),
}
# 직선거리 도보 추정이 들어간 지표 (문구에 '약')
ESTIMATED_METRICS = {"menu_small_kinds_5min", "cafes_near_food_cluster_5min", "bars_near_food_cluster_5min",
                     "walk_to_food_cluster_min", "cafes_5min",
                     "karaoke_5min", "study_5min", "sports_5min", "boardgame_5min"}


def data_as_of(store_source: str) -> str:
    m = re.search(r"_(\d{4})(\d{2})\.csv", store_source)
    if not m:
        raise SystemExit(f"상가정보 파일명에서 기준 연월을 읽지 못함: {store_source}")
    return f"{m.group(1)}-{m.group(2)}"


def build_sql(graph: dict, metrics: dict, reset_history: bool = False) -> tuple[str, dict]:
    version = graph["graphVersion"]
    if metrics.get("graphVersion") != version:
        raise SystemExit(f"지표({metrics.get('graphVersion')})와 그래프({version}) 버전이 다름: "
                         "python -m pipeline.places.station_metrics 를 다시 실행")

    groups = sm.station_groups(graph)
    group_rows = [[lit(g["groupId"]), lit(g["name"]), point(g["lat"], g["lon"]), lit(g["address"]), lit(version)]
                  for g in groups]

    hub_rows = []
    for n in graph["nodes"]:
        source, shared_from = hub_coord_source(n["coord_source"])
        ids = {k: v for k, v in {"fileStationId": n.get("file_station_id"), "routeStationIds": n.get("route_station_ids"),
                                 "tagoId": n.get("tago_id"), "sharedFrom": shared_from}.items() if v}
        hub_rows.append([lit(n["id"]), lit("SUBWAY"), lit(n["line"]), lit(n["line_name"]), lit(n["name"]),
                         lit(n["group_id"]), point(n["lat"], n["lon"]), lit(source), lit(n.get("address")),
                         lit(ids), lit(version)])

    edge_rows = []
    for e in graph["edges"]:
        if e["minutes"] is None:
            raise SystemExit(f"시간 없는 간선: {e['from']} → {e['to']} (그래프를 시간표와 함께 다시 빌드)")
        edge_rows.append([lit(e["from"]), lit(e["to"]), lit(round(e["minutes"], 2)), lit(e["kind"]),
                          lit(e["time_source"]), lit(e["estimated"]), lit(e.get("sample_count") or 0),
                          lit(e.get("length_m")), lit(version)])

    as_of = data_as_of(metrics["storeSource"])
    analysis = metrics["generatedAt"].replace("-", "").replace(":", "").replace("T", "-")[:15]
    metric_rows = []
    for st in metrics["stations"]:
        for code, path in METRIC_PATHS.items():
            v = st
            for k in path:
                v = v[k]
            metric_rows.append([lit(st["groupId"]), lit(code), lit(v), lit(code in ESTIMATED_METRICS),
                                lit(metrics["region"]), lit(as_of), lit(analysis)])

    counts = {"station_group": len(group_rows), "transit_hub": len(hub_rows), "subway_edge": len(edge_rows),
              "station_area_metric": len(metric_rows)}
    sql = ["\\set ON_ERROR_STOP on", "BEGIN;"]
    if not reset_history:
        sql.append("DO $$ BEGIN IF EXISTS (SELECT 1 FROM recommendation_candidate) THEN "
                   f"RAISE EXCEPTION '{HISTORY_GUARD_MESSAGE}'; END IF; END $$;")
    sql.append(f"TRUNCATE {', '.join(TABLES + HISTORY_TABLES)} RESTART IDENTITY;")
    sql += insert("station_group", ["id", "name", "point", "address", "graph_version"], group_rows)
    sql += insert("transit_hub", ["id", "type", "line_code", "line_name", "name", "station_group_id", "point",
                                  "coord_source", "address", "source_ids", "graph_version"], hub_rows)
    sql += insert("subway_edge", ["from_hub", "to_hub", "minutes", "kind", "time_source", "estimated",
                                  "sample_count", "length_m", "graph_version"], edge_rows)
    sql += insert("station_area_metric", ["station_group_id", "metric_code", "raw_value", "estimated", "region",
                                          "data_as_of", "analysis_version"], metric_rows)
    sql.append(f"INSERT INTO pipeline_load_log (dataset, version, row_counts) VALUES "
               f"('stage1', {lit(version)}, {lit(counts)});")
    sql.append("COMMIT;")
    sql.append("SELECT 'station_group' AS t, count(*) FROM station_group UNION ALL "
               "SELECT 'transit_hub', count(*) FROM transit_hub UNION ALL "
               "SELECT 'subway_edge', count(*) FROM subway_edge UNION ALL "
               "SELECT 'station_area_metric', count(*) FROM station_area_metric;")
    return "\n".join(sql) + "\n", counts


# ---------------------------------------------------------------- 실행

def root_env() -> dict:
    env = {}
    p = ROOT / ".env"
    if p.exists():
        for line in p.read_text(encoding="utf-8").splitlines():
            if "=" in line and not line.lstrip().startswith("#"):
                k, v = line.split("=", 1)
                env[k.strip()] = v.strip()
    return env


def psql_cmd() -> list[str]:
    if os.environ.get("PSQL_CMD"):
        return shlex.split(os.environ["PSQL_CMD"])
    env = root_env()
    user, db = env.get("POSTGRES_USER", "meetpoint"), env.get("POSTGRES_DB", "meetpoint")
    return ["docker", "exec", "-i", "meetpoint-db", "psql", "-U", user, "-d", db, "-X", "-q", "-A", "-t", "-F", " "]


def run_psql(sql: str) -> str:
    r = subprocess.run(psql_cmd(), input=sql.encode("utf-8"), capture_output=True)
    out, err = r.stdout.decode("utf-8", "replace"), r.stderr.decode("utf-8", "replace")
    if r.returncode != 0:
        if "does not exist" in err and "relation" in err:
            err += "\n→ 테이블이 없음: 백엔드를 local 프로필로 한 번 실행해 Flyway V2 를 적용하세요."
        if HISTORY_GUARD_MESSAGE in err:
            err += ("\n→ 아무것도 지우지 않았습니다. 추천 후보 기록을 지우고 적재하려면 --reset-history 를 붙이세요"
                    " (recommendation 작업 행은 남고, 후보·지표 기록만 지워집니다).")
        raise SystemExit(f"psql 실패 (exit {r.returncode}):\n{err.strip()}")
    return out


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--sql-only", action="store_true", help="SQL 파일만 만들고 실행하지 않음")
    ap.add_argument("--reset-history", action="store_true",
                    help="추천 후보·지표 기록(recommendation_candidate·recommendation_metric)을 지우고 적재")
    args = ap.parse_args()
    for f in (GRAPH, METRICS):
        if not f.exists():
            raise SystemExit(f"{f.relative_to(ROOT)} 없음: build_graph → station_metrics 순서로 먼저 실행")
    graph = json.loads(GRAPH.read_text(encoding="utf-8"))
    metrics = json.loads(METRICS.read_text(encoding="utf-8"))
    sql, counts = build_sql(graph, metrics, reset_history=args.reset_history)
    SQL_OUT.write_text(sql, encoding="utf-8")
    print(f"SQL {SQL_OUT.relative_to(ROOT)} ({counts})")
    if args.sql_only:
        return
    out = run_psql(sql)
    loaded = {t: int(c) for t, c in (line.split() for line in out.split("\n") if line.strip())}
    if loaded != counts:
        raise SystemExit(f"적재 건수 불일치: 기대 {counts}, DB {loaded}")
    print(f"적재 완료 (그래프 {graph['graphVersion']}): {loaded}")


if __name__ == "__main__":
    main()
