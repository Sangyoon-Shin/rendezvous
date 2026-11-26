import json
import tempfile
import unittest
from pathlib import Path

from pipeline.places import green_space as gs
from pipeline.places import station_metrics as sm


def square(lat0, lon0, side_m):
    """(lat0, lon0) 을 남서쪽 꼭짓점으로 하는 정사각형 꼭짓점 (geometry 형식, 닫힘)."""
    x0, y0 = sm.to_xy(lat0, lon0)
    pts = [(x0, y0), (x0 + side_m, y0), (x0 + side_m, y0 + side_m), (x0, y0 + side_m), (x0, y0)]
    return [dict(zip(("lat", "lon"), sm.from_xy(x, y))) for x, y in pts]


class GreenSpaceTest(unittest.TestCase):

    def test_ring_area_and_inside(self):
        ring = [(0, 0), (100, 0), (100, 100), (0, 100)]
        self.assertAlmostEqual(gs.ring_area(ring), 10_000)
        self.assertTrue(gs.inside(50, 50, ring))
        self.assertFalse(gs.inside(150, 50, ring))

    def test_join_rings_closes_split_outer(self):
        parts = [[(0, 0), (100, 0)], [(100, 100), (100, 0)], [(100, 100), (0, 100), (0, 0)]]
        rings = gs.join_rings(parts)
        self.assertEqual(len(rings), 1)
        self.assertAlmostEqual(gs.ring_area(rings[0]), 10_000)

    def test_measure_counts_parks_within_walk_and_river_bonus(self):
        lat0, lon0 = 37.5, 127.0
        x0, y0 = sm.to_xy(lat0, lon0)
        near = sm.from_xy(x0 + 300, y0)        # 역에서 300m 떨어진 200m×200m 공원 (4ha)
        far = sm.from_xy(x0 + 3000, y0)        # 3km 떨어진 공원
        river_near = sm.from_xy(x0 - 500, y0)
        parks = {"elements": [
            {"type": "way", "tags": {"name": "가까운공원"}, "geometry": square(near[0], near[1], 200)},
            {"type": "way", "tags": {"name": "먼공원"}, "geometry": square(far[0], far[1], 200)},
            {"type": "way", "tags": {"name": "쌈지"}, "geometry": square(near[0], near[1], 30)},   # 900㎡ → 제외
        ]}
        river = {"elements": [{"type": "way", "geometry": [
            dict(zip(("lat", "lon"), river_near)), dict(zip(("lat", "lon"), sm.from_xy(x0 - 500, y0 + 1000)))]}]}
        with tempfile.TemporaryDirectory() as d:
            pp, rp = Path(d) / "p.json", Path(d) / "r.json"
            pp.write_text(json.dumps(parks), encoding="utf-8")
            rp.write_text(json.dumps(river), encoding="utf-8")
            loaded = gs.load_parks(pp)
            self.assertEqual(sorted(p.name for p in loaded), ["가까운공원", "먼공원"])
            stations = [{"groupId": "A", "lat": lat0, "lon": lon0, "areaCenter": None},
                        {"groupId": "B", "lat": far[0] + 0.1, "lon": far[1], "areaCenter": None}]
            out = gs.measure(stations, loaded, gs.load_river(rp))
        self.assertEqual(out["A"]["count"], 1)
        self.assertAlmostEqual(out["A"]["greenM2"], 40_000, delta=50)
        self.assertEqual(out["A"]["riverM"], 500)
        self.assertEqual(out["B"]["count"], 0)
        self.assertGreater(out["A"]["pct"], out["B"]["pct"])

    def test_walk_theme_is_not_a_store_theme(self):
        from pipeline.places import theme_counts as tc
        self.assertNotIn("walk", tc.load_themes())     # 공공 상가정보로 세지 않는다
