"""역 주변 상가 지표 테스트 — 명세서 v2.5 1단계.

업종 분류·거리 계산은 항상 실행하고, 원천 데이터(data/raw)가 필요한 검사는 없으면 건너뛴다.
실행 (프로젝트 루트):  python -m unittest discover -s pipeline -t . -p "test_*.py"
"""
from __future__ import annotations

import math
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


class RegionOfTest(unittest.TestCase):

    def test_region_prefixes(self):
        self.assertEqual(sm.region_of("서울특별시 강남구 강남대로 396"), "서울")
        self.assertEqual(sm.region_of("서울시 중구"), "서울")
        self.assertEqual(sm.region_of("인천광역시 부평구"), "인천")
        self.assertEqual(sm.region_of("경기도 수원시"), "경기")
        self.assertIsNone(sm.region_of("충청남도 천안시"))
        self.assertIsNone(sm.region_of(None))
class ClassifyLeisureTest(unittest.TestCase):
    """D-58 여가 업종. 음식 지표와 따로 센다."""

    def test_small_categories(self):
        self.assertEqual(sm.classify_leisure("예술·스포츠", "노래방", "슈퍼스타코인노래방"), "karaoke")
        self.assertEqual(sm.classify_leisure("예술·스포츠", "독서실/스터디 카페", "작심스터디카페"), "study")
        self.assertEqual(sm.classify_leisure("예술·스포츠", "당구장", "올리브당구장"), "billiards")
        self.assertEqual(sm.classify_leisure("예술·스포츠", "볼링장", "코오롱볼링"), "bowling")
        self.assertEqual(sm.classify_leisure("예술·스포츠", "PC방", "어딘가PC"), "pcGame")

    def test_games_by_name(self):
        # 보드게임·방탈출은 "기타 오락장"이나 카페로 등록돼 있어 이름으로 고른다
        self.assertEqual(sm.classify_leisure("예술·스포츠", "기타 오락장", "레드버튼 강남점"), "boardgame")
        self.assertEqual(sm.classify_leisure("예술·스포츠", "기타 오락관련 서비스업", "키이스케이프 강남점"), "boardgame")
        self.assertEqual(sm.classify_leisure("음식", "카페", "보드게임카페 다이스"), "boardgame")
        self.assertIsNone(sm.classify_leisure("예술·스포츠", "기타 오락장", "동네 오락실"))

    def test_not_meeting_places(self):
        for small in ("헬스장", "수영장", "테니스장", "복권 발행/판매업"):
            self.assertIsNone(sm.classify_leisure("예술·스포츠", small, "x"), small)
        self.assertIsNone(sm.classify_leisure("음식", "카페", "스타벅스"))


class StationMetricsTest(unittest.TestCase):

    @classmethod
    def setUpClass(cls):
        try:
            cls.m = sm.build()
        except SystemExit as e:   # 그래프 또는 상가 파일 없음
            raise unittest.SkipTest(str(e))
        cls.by_name = {s["name"]: s for s in cls.m["stations"]}

    def test_capital_area_regions(self):
        self.assertTrue(self.m["stations"])
        for s in self.m["stations"]:
            self.assertIn(s["region"], sm.TEST_REGIONS, s["name"])
            self.assertTrue(s["address"].startswith(s["region"]), s["name"])
        for r in sm.TEST_REGIONS:
            self.assertGreater(self.m["regionCounts"][r], 0, r)
        self.assertEqual(self.by_name["강남"]["region"], "서울")
        self.assertEqual(self.by_name["부평"]["region"], "인천")
        self.assertEqual(self.by_name["수원역"]["region"], "경기")

    def test_area_center_moves_to_walkable_hotspot(self):
        """D-36: 인하대역은 반경 500m 밖 후문 상권 쪽으로 상권 중심을 옮긴다."""
        inha = self.by_name["인하대역"]
        c = inha["areaCenter"]
        self.assertIsNotNone(c)
        back_gate = sm.to_xy(37.4511225527104, 126.656454515472)   # 인하대학교 후문 (카카오 장소)
        self.assertLess(math.dist(sm.to_xy(c["lat"], c["lon"]), back_gate), 250)
        self.assertLessEqual(c["shiftM"], sm.AREA_SHIFT_MAX_M)
        self.assertGreater(inha["area500"]["restaurant"], 200)    # 역 중심이면 108곳

    def test_busy_station_keeps_its_own_center(self):
        for name in ("종각", "강남", "홍대입구", "부평"):
            self.assertIsNone(self.by_name[name]["areaCenter"], name)

    def test_shifted_center_is_not_closer_to_another_station(self):
        groups = {s["groupId"]: sm.to_xy(s["lat"], s["lon"]) for s in self.m["stations"]}
        for s in self.m["stations"]:
            c = s["areaCenter"]
            if not c:
                continue
            p = sm.to_xy(c["lat"], c["lon"])
            own = math.dist(p, groups[s["groupId"]])
            nearest_other = min(math.dist(p, xy) for g, xy in groups.items() if g != s["groupId"])
            self.assertLessEqual(own, nearest_other + 1, s["name"])

    def test_address_without_province_is_fixed(self):
        """구리시 8호선 연장 역은 원천 주소에 시·도가 없다 → 경기로 보정."""
        self.assertEqual(self.by_name["동구릉"]["region"], "경기")
        self.assertEqual(self.by_name["장자호수공원"]["region"], "경기")
    def test_only_regions(self):
        self.assertTrue(self.m["stations"])
        for s in self.m["stations"]:
            self.assertTrue(s["address"].startswith(sm.REGIONS), s["name"])
        names = list(self.by_name)
        # 그래프 이름은 원천 그대로("수원역", "구리(구리전통시장)")라 앞부분으로 확인한다
        for prefix in ("강남", "부평", "수원", "구리"):   # 서울 · 인천 · 경기 · 주소가 동부터 적힌 역 (address_prefix)
            self.assertTrue(any(x.startswith(prefix) for x in names), prefix)

    def test_leisure_counts_present(self):
        gangnam = next(s for s in self.m["stations"] if s["name"].startswith("강남"))
        self.assertGreater(gangnam["leisure500"]["karaoke"], 10)
        self.assertGreater(gangnam["leisure500"]["boardgame"], 0)
        for s in self.m["stations"]:
            self.assertLessEqual(s["leisure5min"]["karaoke"], s["leisure500"]["karaoke"], s["name"])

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
                # 밀집 지점은 상권 중심 반경 500m 안의 격자 중심, 상권 중심은 역에서 최대 700m (D-36)
                shift = s["areaCenter"]["shiftM"] if s["areaCenter"] else 0
                self.assertLessEqual(b["walkToFoodClusterMin"],
                                     sm.walk_min(shift + sm.AREA_M + sm.CLUSTER_CELL_M) + 0.1, s["name"])
            self.assertTrue(b["estimated"])


if __name__ == "__main__":
    unittest.main()
