"""역 주변 상가 지표 테스트 — 명세서 v2.5 1단계.

업종 분류·거리 계산은 항상 실행하고, 원천 데이터(data/raw)가 필요한 검사는 없으면 건너뛴다.
실행 (프로젝트 루트):  python -m unittest discover -s pipeline -t . -p "test_*.py"
"""
from __future__ import annotations

import unittest

from pipeline.places import station_metrics as sm


class ClassifyTest(unittest.TestCase):

    def test_categories(self):
        self.assertEqual(sm.classify("한식", "백반/한정식"), "restaurant")
        self.assertEqual(sm.classify("주점", "요리 주점"), "bar")
        self.assertEqual(sm.classify("주점", "생맥주 전문"), "bar")
        self.assertEqual(sm.classify("비알코올 ", "카페"), "cafe")
        self.assertEqual(sm.classify("기타 간이", "빵/도넛"), "dessert")
        self.assertEqual(sm.classify("구내식당·뷔페", "뷔페"), "restaurant")

    def test_excluded(self):
        for mid, small in [("주점", "일반 유흥 주점"), ("주점", "무도 유흥 주점"), ("구내식당·뷔페", "구내식당")]:
            self.assertIsNone(sm.classify(mid, small), small)

    def test_five_minute_walk_radius(self):
        self.assertAlmostEqual(sm.walk_min(sm.FIVE_MIN_M), 5.0)
        self.assertAlmostEqual(round(sm.FIVE_MIN_M), 288)


class StationMetricsTest(unittest.TestCase):

    @classmethod
    def setUpClass(cls):
        try:
            cls.m = sm.build()
        except SystemExit as e:   # 그래프 또는 상가 파일 없음
            raise unittest.SkipTest(str(e))
        cls.by_name = {s["name"]: s for s in cls.m["stations"]}

    def test_only_regions(self):
        self.assertTrue(self.m["stations"])
        for s in self.m["stations"]:
            self.assertTrue(s["address"].startswith(sm.REGIONS), s["name"])
        names = list(self.by_name)
        # 그래프 이름은 원천 그대로("수원역", "구리(구리전통시장)")라 앞부분으로 확인한다
        for prefix in ("강남", "부평", "수원", "구리"):   # 서울 · 인천 · 경기 · 주소가 동부터 적힌 역 (address_prefix)
            self.assertTrue(any(x.startswith(prefix) for x in names), prefix)

    def test_transfer_station_counted_once(self):
        self.assertEqual(sum(1 for s in self.m["stations"] if s["name"] == "홍대입구"), 1)

    def test_busy_area_beats_quiet_area(self):
        self.assertGreater(self.by_name["강남"]["area500"]["restaurant"],
                           self.by_name["개화"]["area500"]["restaurant"])
        self.assertGreater(self.by_name["강남"]["commercialActivityPct"], 90)

    def test_metric_ranges(self):
        for s in self.m["stations"]:
            b = s["benefitInputs"]
            self.assertLessEqual(b["cafes5min"], s["area500"]["cafe"], s["name"])
            self.assertTrue(0 <= s["commercialActivityPct"] <= 100)
            if b["walkToFoodClusterMin"] is not None:
                # 밀집 지점은 반경 500m 안의 격자 중심 → 최대 약 500m+격자 반대각선
                self.assertLessEqual(b["walkToFoodClusterMin"], sm.walk_min(sm.AREA_M + sm.CLUSTER_CELL_M))
            self.assertTrue(b["estimated"])


if __name__ == "__main__":
    unittest.main()
