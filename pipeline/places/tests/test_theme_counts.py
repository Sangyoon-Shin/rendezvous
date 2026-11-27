import json
import unittest

from pipeline.places import station_metrics as sm
from pipeline.places import theme_counts as tc


class ThemeCountsTest(unittest.TestCase):

    def test_dictionary_smalls_and_codes(self):
        """사전의 테마는 코드가 겹치지 않고, 셀 수 있는 테마만 소분류를 가진다."""
        d = json.loads(tc.DICTIONARY.read_text(encoding="utf-8"))
        codes = [t["code"] for t in d["themes"]]
        self.assertEqual(len(codes), len(set(codes)))
        themes = tc.load_themes()
        self.assertIn("meat", themes)
        self.assertNotIn("activity", themes)          # storeBasis false
        self.assertIn("돼지고기 구이/찜", themes["meat"])

    def test_small_in_two_themes(self):
        by_small = tc.theme_of_small({"seafood": {"일식 회/초밥", "횟집"}, "japanese": {"일식 회/초밥"}})
        self.assertEqual(sorted(by_small["일식 회/초밥"]), ["japanese", "seafood"])

    def test_count_uses_area_center_and_radius(self):
        lat0, lon0 = 37.5, 127.0
        x0, y0 = sm.to_xy(lat0, lon0)
        near = sm.from_xy(x0 + 200, y0)       # 상권 중심에서 200m
        far = sm.from_xy(x0 + 900, y0)        # 900m
        stations = [
            {"groupId": "A", "lat": lat0, "lon": lon0, "areaCenter": None},
            {"groupId": "B", "lat": far[0], "lon": far[1], "areaCenter": {"lat": lat0, "lon": lon0}},
        ]
        stores = [(near[0], near[1], ["meat"]), (near[0], near[1], ["meat", "korean"]), (far[0], far[1], ["meat"])]
        out = tc.count(stations, stores, ["korean", "meat"])
        self.assertEqual(out["A"]["meat"]["count"], 2)
        self.assertEqual(out["B"]["meat"]["count"], 2)    # 역이 멀어도 옮긴 상권 중심 기준
        self.assertEqual(out["A"]["korean"]["count"], 1)
        self.assertEqual(out["A"]["meat"]["pct"], 50.0)

    def test_quiet_theme_ranks_by_share_of_noisy_stores(self):
        """조용한 곳 테마 (D-48): 가게가 더 많아도 술집 비율이 높으면 백분위가 낮다."""
        lat0, lon0 = 37.5, 127.0
        far = sm.from_xy(*(v + 5000 for v in sm.to_xy(lat0, lon0)))
        stations = [{"groupId": "Busy", "lat": lat0, "lon": lon0, "areaCenter": None},
                    {"groupId": "Calm", "lat": far[0], "lon": far[1], "areaCenter": None}]
        stores = ([(lat0, lon0, ["date"])] * 10 + [(lat0, lon0, ["date" + tc.NOISE])] * 10
                  + [(far[0], far[1], ["date"])] * 8 + [(far[0], far[1], ["date" + tc.NOISE])] * 1)
        out = tc.count(stations, stores, ["date"], ["date"])
        self.assertEqual(out["Busy"]["date"], {"count": 10, "pct": 25.0, "noisyPct": 50})
        self.assertEqual(out["Calm"]["date"]["count"], 8)
        self.assertEqual(out["Calm"]["date"]["noisyPct"], 11)
        self.assertGreater(out["Calm"]["date"]["pct"], out["Busy"]["date"]["pct"])
        self.assertNotIn("date~noise", out["Busy"])

    def test_dictionary_noise_only_for_quiet_theme(self):
        noise = tc.load_noise()
        self.assertEqual(set(noise), {"date"})
        self.assertIn("노래방", noise["date"])
        self.assertTrue(noise["date"].isdisjoint(tc.load_themes()["date"]))


if __name__ == "__main__":
    unittest.main()
