"""1단계 DB 적재 테스트 — 명세서 v2.5 C5.

SQL 생성은 작은 가짜 데이터로 항상 검사한다. 실제 DB 비교는 산출물과 DB 컨테이너가 있을 때만 한다.
실행 (프로젝트 루트):  python -m unittest discover -s pipeline -t . -p "test_*.py"
"""
from __future__ import annotations

import json
import subprocess
import unittest

from pipeline.db import load_stage1 as ld

GRAPH = {
    "graphVersion": "v1",
    "nodes": [
        {"id": "L2:강남", "line": "L2", "line_name": "2호선", "name": "강남", "group_id": "G1", "lat": 37.49, "lon": 127.02,
         "coord_source": "FILE", "address": "서울특별시 강남구", "file_station_id": "222", "route_station_ids": ["1"], "tago_id": "T1"},
        {"id": "SB:고잔", "line": "SB", "line_name": "수인분당선", "name": "고잔", "group_id": "G2", "lat": 37.31, "lon": 126.82,
         "coord_source": "SHARED:L4", "address": None, "file_station_id": None, "route_station_ids": []},
    ],
    "edges": [{"from": "L2:강남", "to": "SB:고잔", "kind": "RIDE", "minutes": 3.333, "time_source": "TIMETABLE",
               "estimated": False, "sample_count": 9, "length_m": 900}],
}
METRICS = {"graphVersion": "v1", "region": "서울", "generatedAt": "2026-11-19T10:00:00",
           "storeSource": "소상공인시장진흥공단_상가(상권)정보_서울_202609.csv",
           "stations": [{"groupId": "G1", "area500": {"restaurant": 5, "bar": 1, "cafe": 2, "dessert": 0, "foodAll": 8},
                         "restaurantSmallKinds500": 3, "restaurantMidEntropy500": 0.5, "commercialActivityPct": 50.0,
                         "benefitInputs": {"menuSmallKinds5min": 2, "cafesNearFoodCluster5min": 1, "barsNearFoodCluster5min": 0,
                                           "walkToFoodClusterMin": None, "cafes5min": 1, "estimated": True},
                         # D-58 여가 업소
                         "leisure500": {"karaoke": 3, "pcGame": 1, "study": 2, "sports": 4, "sportsKinds": 2,
                                        "bowling": 0, "billiards": 3, "boardgame": 1},
                         "leisure5min": {"karaoke": 1, "study": 1, "sports": 2, "boardgame": 0}}]}


class BuildSqlTest(unittest.TestCase):

    def test_counts_and_transaction(self):
        sql, counts = ld.build_sql(GRAPH, METRICS)
        self.assertEqual(counts, {"station_group": 2, "transit_hub": 2, "subway_edge": 1,
                                  "station_area_metric": len(ld.METRIC_PATHS)})
        self.assertLess(sql.index("BEGIN;"), sql.index("TRUNCATE"))
        self.assertLess(sql.index("TRUNCATE"), sql.index("INSERT INTO station_group"))
        self.assertLess(sql.index("INSERT INTO pipeline_load_log"), sql.index("COMMIT;"))

    def test_truncate_includes_history_tables_referencing_station_group(self):
        # recommendation_candidate 가 station_group 을 참조하므로 함께 비우지 않으면 PostgreSQL 이 TRUNCATE 를 거부한다
        sql, _ = ld.build_sql(GRAPH, METRICS)
        truncate = next(line for line in sql.splitlines() if line.startswith("TRUNCATE"))
        for table in ld.TABLES + ld.HISTORY_TABLES:
            self.assertIn(table, truncate)
        self.assertNotIn("CASCADE", truncate)

    def test_history_guard_runs_before_truncate_by_default(self):
        sql, _ = ld.build_sql(GRAPH, METRICS)
        self.assertIn(ld.HISTORY_GUARD_MESSAGE, sql)
        self.assertLess(sql.index(ld.HISTORY_GUARD_MESSAGE), sql.index("TRUNCATE"))

    def test_reset_history_skips_guard(self):
        sql, _ = ld.build_sql(GRAPH, METRICS, reset_history=True)
        self.assertNotIn(ld.HISTORY_GUARD_MESSAGE, sql)
        self.assertIn("recommendation_candidate", sql.split("TRUNCATE", 1)[1].splitlines()[0])

    def test_shared_coord_source_and_nulls(self):
        sql, _ = ld.build_sql(GRAPH, METRICS)
        self.assertIn("'SHARED'", sql)
        self.assertIn('"sharedFrom": "L4"', sql)
        self.assertIn("'walk_to_food_cluster_min', NULL, TRUE", sql)
        self.assertIn("'2026-09'", sql)

    def test_quotes_escaped(self):
        self.assertEqual(ld.lit("O'Neil"), "'O''Neil'")

    def test_version_mismatch_rejected(self):
        with self.assertRaises(SystemExit):
            ld.build_sql(GRAPH, {**METRICS, "graphVersion": "old"})

    def test_missing_edge_time_rejected(self):
        g = json.loads(json.dumps(GRAPH))
        g["edges"][0]["minutes"] = None
        with self.assertRaises(SystemExit):
            ld.build_sql(g, METRICS)


class LoadedDatabaseTest(unittest.TestCase):
    """DB 가 마지막 산출물과 같은지 (적재 후 실행)."""

    @classmethod
    def setUpClass(cls):
        if not (ld.GRAPH.exists() and ld.METRICS.exists()):
            raise unittest.SkipTest("산출물 없음")
        try:
            cls.out = ld.run_psql("SELECT graph_version, count(*) FROM transit_hub GROUP BY 1;")
        except (SystemExit, FileNotFoundError, subprocess.SubprocessError) as e:
            raise unittest.SkipTest(f"DB 접속 불가: {e}")

    def test_db_matches_build(self):
        graph = json.loads(ld.GRAPH.read_text(encoding="utf-8"))
        rows = [line.split() for line in self.out.split("\n") if line.strip()]
        if not rows:
            self.skipTest("아직 적재 안 됨")
        self.assertEqual(rows, [[graph["graphVersion"], str(len(graph["nodes"]))]])


if __name__ == "__main__":
    unittest.main()
