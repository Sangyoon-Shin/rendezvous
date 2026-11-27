import json
import tempfile
import unittest
from pathlib import Path

from pipeline.places import restaurant_size as rs
from pipeline.places import station_metrics as sm


class RestaurantSizeTest(unittest.TestCase):

    def test_epsg5174_lands_in_seoul_with_datum_shift(self):
        """중부원점 (200000, 500000) 은 Bessel 38°N, 127.0029°E. WGS84 로는 북쪽 약 300m, 서쪽 약 200m 로 옮겨진다."""
        lat, lon = rs.epsg5174_to_wgs84(200000, 500000)
        self.assertAlmostEqual(lat, 38.0027, places=3)
        self.assertAlmostEqual(lon, 127.0008, places=3)
        lat, lon = rs.epsg5174_to_wgs84(198000, 452000)          # 서울 도심
        self.assertTrue(37.55 < lat < 37.59 and 126.96 < lon < 126.99)

    def test_load_keeps_group_kinds_once_with_coordinates(self):
        rows = [
            {"MNG_NO": "1", "BZSTAT_SE_NM": "한식", "FCLT_TOTAL_SCL": "150.5", "CRD_INFO_X": "198000", "CRD_INFO_Y": "452000"},
            {"MNG_NO": "1", "BZSTAT_SE_NM": "한식", "FCLT_TOTAL_SCL": "150.5", "CRD_INFO_X": "198000", "CRD_INFO_Y": "452000"},
            {"MNG_NO": "2", "BZSTAT_SE_NM": "김밥(도시락)", "FCLT_TOTAL_SCL": "300", "CRD_INFO_X": "198000", "CRD_INFO_Y": "452000"},
            {"MNG_NO": "3", "BZSTAT_SE_NM": "호프/통닭", "FCLT_TOTAL_SCL": None, "CRD_INFO_X": "", "CRD_INFO_Y": ""},
            {"MNG_NO": "4", "BZSTAT_SE_NM": "중국식", "FCLT_TOTAL_SCL": "", "CRD_INFO_X": "198100", "CRD_INFO_Y": "452000"},
        ]
        with tempfile.TemporaryDirectory() as d:
            Path(d, "restaurants_seoul.jsonl").write_text("\n".join(json.dumps(r) for r in rows), encoding="utf-8")
            out = rs.load_restaurants(Path(d))
        self.assertEqual([m2 for _, _, m2 in out], [150.5, 0.0])

    def test_count_large_ones_near_area_center(self):
        lat0, lon0 = 37.5, 127.0
        x0, y0 = sm.to_xy(lat0, lon0)
        near = sm.from_xy(x0 + 200, y0)
        far = sm.from_xy(x0 + 5000, y0)
        stations = [{"groupId": "A", "lat": lat0, "lon": lon0, "areaCenter": None},
                    {"groupId": "B", "lat": far[0], "lon": far[1], "areaCenter": None}]
        restaurants = [(near[0], near[1], 120.0), (near[0], near[1], 40.0), (near[0], near[1], 100.0),
                       (far[0], far[1], 50.0)]
        out = rs.count(stations, restaurants)
        self.assertEqual(out["A"], {"count": 2, "pct": 75.0, "largeShare": 67})
        self.assertEqual(out["B"]["count"], 0)
        self.assertEqual(out["B"]["largeShare"], 0)


if __name__ == "__main__":
    unittest.main()
