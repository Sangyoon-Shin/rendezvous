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
METRICS = {"graphVersion": "v1", "region": "서울·경기·인천", "generatedAt": "2026-11-19T10:00:00",
           "storeSource": "소상공인시장진흥공단_상가(상권)정보_서울_202609.csv",
           "stations": [{"groupId": "G1", "region": "서울",
                         "areaCenter": {"lat": 37.495, "lon": 127.025, "shiftM": 450, "walkMin": 7.8}, "area500": {"restaurant": 5, "bar": 1, "cafe": 2, "dessert": 0, "foodAll": 8},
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
                                  "station_area_metric": len(ld.METRIC_PATHS), "station_district_profile": 0,
                                  "bus_stop": 0, "bus_route": 0})
        self.assertLess(sql.index("BEGIN;"), sql.index("TRUNCATE"))
        self.assertLess(sql.index("TRUNCATE"), sql.index("INSERT INTO station_group"))
        self.assertLess(sql.index("INSERT INTO pipeline_load_log"), sql.index("COMMIT;"))

    def test_station_group_upserted_not_truncated(self):
        """추천 이력이 station_group 을 참조하므로 비우지 않고 갱신한다."""
        sql, _ = ld.build_sql(GRAPH, METRICS)
        truncate = next(line for line in sql.splitlines() if line.startswith("TRUNCATE"))
        self.assertNotIn("station_group", truncate)
        self.assertIn("ON CONFLICT (id) DO UPDATE", sql)
        self.assertIn("DELETE FROM station_group WHERE graph_version <> 'v1';", sql)

    def test_area_center_loaded_or_null(self):
        """D-36: 상권 중심을 옮긴 역은 area_point, 아니면 NULL."""
        sql, _ = ld.build_sql(GRAPH, METRICS)
        self.assertIn("ST_SetSRID(ST_MakePoint(127.025, 37.495), 4326), 7.8,", sql)   # G1
        self.assertIn("'G2', '고잔', ST_SetSRID(ST_MakePoint(126.82, 37.31), 4326), NULL, NULL, NULL,", sql)

    def test_shared_coord_source_and_nulls(self):
        sql, _ = ld.build_sql(GRAPH, METRICS)
        self.assertIn("'SHARED'", sql)
        self.assertIn('"sharedFrom": "L4"', sql)
        self.assertIn("'walk_to_food_cluster_min', NULL, TRUE", sql)
        self.assertIn("'2026-09'", sql)

    def test_district_profiles_loaded(self):
        """D-39: 상권 특징은 그래프에 있는 역만, 버전이 다르면 중단."""
        districts = {"graphVersion": "v1", "generatedAt": "2026-11-25T11:00:00", "stationProfiles": {
            "G1": {"district": "강남역 일대", "description": "카페가 많다. 카페·대화 모임이라면 고를 만하다.",
                   "purposes": ["카페·대화"]},
            "G9": {"district": "없는 역", "description": "-", "purposes": []}}}
        sql, counts = ld.build_sql(GRAPH, METRICS, districts)
        self.assertEqual(counts["station_district_profile"], 1)
        self.assertIn("('G1', '강남역 일대', '카페가 많다. 카페·대화 모임이라면 고를 만하다.', '[\"카페·대화\"]'::jsonb", sql)
        self.assertIn("station_district_profile", next(l for l in sql.splitlines() if l.startswith("TRUNCATE")))
        with self.assertRaises(SystemExit):
            ld.build_sql(GRAPH, METRICS, {**districts, "graphVersion": "old"})

    def test_theme_counts_loaded(self):
        """D-40: 테마별 가게 수와 백분위를 지표로 넣고, 범위 밖 역은 넣지 않는다."""
        themes = {"graphVersion": "v1", "stations": {
            "G1": {"meat": {"count": 12, "pct": 80.5}},
            "G9": {"meat": {"count": 3, "pct": 10.0}}}}
        sql, counts = ld.build_sql(GRAPH, METRICS, None, themes)
        _, base = ld.build_sql(GRAPH, METRICS)
        self.assertEqual(counts["station_area_metric"], base["station_area_metric"] + 2)
        self.assertIn("'theme_meat_500m', 12, FALSE", sql)
        self.assertIn("'theme_meat_pct', 80.5, FALSE", sql)
        self.assertNotIn("'G9', 'theme_meat", sql)
        with self.assertRaises(SystemExit):
            ld.build_sql(GRAPH, METRICS, None, {**themes, "graphVersion": "old"})

    def test_group_counts_replace_theme_proxy(self):
        """D-50: 인허가 넓은 가게 수가 있으면 업종 수(대용) theme_group 은 넣지 않고 인허가 값을 넣는다."""
        themes = {"graphVersion": "v1", "stations": {"G1": {"meat": {"count": 12, "pct": 80.5},
                                                            "group": {"count": 99, "pct": 99.0}}}}
        group = {"graphVersion": "v1", "stations": {"G1": {"count": 7, "pct": 65.0, "largeShare": 31}}}
        sql, _ = ld.build_sql(GRAPH, METRICS, None, themes, None, group)
        self.assertIn("'theme_group_500m', 7, FALSE", sql)
        self.assertIn("'group_large_share', 31, FALSE", sql)
        self.assertNotIn("'theme_group_500m', 99", sql)
        self.assertIn("'theme_meat_500m', 12, FALSE", sql)
        sql, _ = ld.build_sql(GRAPH, METRICS, None, themes)            # 인허가가 없으면 대용 값
        self.assertIn("'theme_group_500m', 99, FALSE", sql)
        with self.assertRaises(SystemExit):
            ld.build_sql(GRAPH, METRICS, None, themes, None, {**group, "graphVersion": "old"})

    def test_bus_network_loaded(self):
        """D-110: 버스 정류장과 노선은 전체 교체한다."""
        bus = {"stops": [["가's", 37.5, 127.0], ["나", 37.51, 127.0]], "routes": [["146", "서울", 2.5, [0, 1], [0, 23]]]}
        sql, counts = ld.build_sql(GRAPH, METRICS, bus=bus)
        self.assertEqual((counts["bus_stop"], counts["bus_route"]), (2, 1))
        self.assertIn("(0, '가''s', 37.5, 127.0)", sql)
        self.assertIn("(0, '146', '서울', 2.5, '{0,1}', '{0,23}')", sql)
        truncate = next(line for line in sql.splitlines() if line.startswith("TRUNCATE"))
        self.assertIn("bus_route, bus_stop", truncate)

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
