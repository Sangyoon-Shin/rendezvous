"""버스 노선망 만들기 테스트 (D-110). 원천 파일 없이 작은 값으로 검사한다."""
from __future__ import annotations

import json
import unittest

from pipeline.bus import build_network as bn

XY = {"A": (37.50, 127.00), "B": (37.51, 127.00), "D": (37.53, 127.00), "X": (37.52, 127.00)}
NAMES = {"A": "가", "B": "나", "D": "라", "X": "다(미정차)"}


def route(name="1", headway=20.0, stops=("A", "B", "X", "C", "D"), passed=()):
    return dict(name=name, region="서울", headway=headway, stops=list(stops), passed=set(passed))


class BuildNetworkTest(unittest.TestCase):

    def test_headway(self):
        self.assertEqual(bn.headway("10~20분"), 15)
        self.assertIsNone(bn.headway("0"))
        self.assertIsNone(bn.headway(""))

    def test_rare_unknown_and_special_routes_are_left_out(self):
        self.assertTrue(bn.usable("146", 60))
        for name, h in (("146", 61), ("146", None), ("N13", 20), ("8762퇴근", 20), ("새벽A160", 20)):
            self.assertFalse(bn.usable(name, h), name)

    def test_unusable_stops_keep_their_travel_time(self):
        """서지 않거나 좌표가 없는 정류장은 빠지지만 지나는 시간은 남는다."""
        net = bn.assemble([route()], XY, NAMES, {("A", "B"): 2.0, ("B", "X"): 3.0, ("X", "C"): 1.0, ("C", "D"): 4.0})
        self.assertEqual([s[0] for s in net["stops"]], ["가", "나", "라"])
        self.assertEqual(net["routes"], [["1", "서울", 5.0, [0, 1, 2], [0, 20, 100]]])

    def test_stop_passed_by_one_route_is_still_a_stop_for_others(self):
        net = bn.assemble([route(stops="ABD", passed="B"), route("2", stops="ABD")], XY, NAMES, {})
        self.assertEqual([len(r[3]) for r in net["routes"]], [2, 3])
        self.assertEqual(net["routes"][0][4][-1], net["routes"][1][4][-1])

    def test_places_buses_only_pass_through(self):
        for name in ("과천IC(미정차)", "홍은IC(가상)", "안현JC(경유)", "남동IC(미경유)", "공항입구JC", "남청라TG"):
            self.assertTrue(bn.NO_STOP.search(name), name)
        for name in ("JC회관", "청현마을.수원신갈IC", "휘경유수지견인차고지앞", "일산동부경찰서(중)", "(임시)철산교"):
            self.assertFalse(bn.NO_STOP.search(name), name)

    def test_no_stop_marks_come_from_the_route_list(self):
        rows = [["R", "2", "b", "과천IC(미정차)"], ["R", "1", "a", "가"]]
        self.assertEqual(bn.ordered(rows, lambda r: r[0], 1, 2, 3), {"R": dict(stops=["a", "b"], passed={"b"})})

    def test_distance_estimate_when_not_measured(self):
        km = bn.meters(XY["A"], XY["B"]) / 1000
        self.assertAlmostEqual(bn.section_minutes("A", "B", XY, {}), 1.1 + 1.01 * km)
        self.assertEqual(bn.section_minutes("A", "없음", XY, {}), 1.5)

    def test_implausible_measurement_rejected(self):
        self.assertTrue(bn.plausible(XY["A"], XY["B"], 3))
        self.assertFalse(bn.plausible(XY["A"], XY["B"], 0.1))
        self.assertFalse(bn.plausible(XY["A"], XY["B"], 60))

    def test_zero_coordinates_are_not_a_place(self):
        self.assertFalse(bn.in_area(0.0, 0.0))
        self.assertTrue(bn.in_area(*XY["A"]))

    def test_same_route_from_two_sources_is_kept_once(self):
        net = bn.assemble([route(headway=20, stops="AB"), route(headway=4, stops="AB")], XY, NAMES, {})
        self.assertEqual(len(net["routes"]), 1)
        self.assertEqual(net["routes"][0][2], 2.0)

    def test_committed_file_uses_only_redistributable_sources(self):
        if not bn.OUT.exists():
            self.skipTest("산출물 없음")
        data = json.loads(bn.OUT.read_text(encoding="utf-8"))
        self.assertEqual(data["sources"], bn.SOURCES)
        n = len(data["stops"])
        for name, region, wait, stops, offsets in data["routes"]:
            self.assertTrue(len(stops) == len(offsets) >= 2 and max(stops) < n and 0 < wait <= bn.MAX_WAIT, name)
            self.assertEqual(offsets, sorted(offsets), name)
        for _, lat, lon in data["stops"]:
            self.assertTrue(bn.in_area(lat, lon))


if __name__ == "__main__":
    unittest.main()
