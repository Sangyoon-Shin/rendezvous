"""지하철 그래프 테스트 — 명세서 v2.4 22.6b (명세서 1단계 완료 기준 G1~G10).

원천 데이터(data/raw)가 없는 환경에서는 건너뛴다.
실행 (프로젝트 루트):  python -m unittest discover -s pipeline -t . -p "test_*.py"
"""
from __future__ import annotations

import heapq
import unittest

from pipeline.subway import build_graph as bg

AVG_SPEED_M_PER_MIN = 35_000 / 60  # 거리 기반 가중치용 표정속도 [가설] — C3에서 실제 시간으로 바뀜


def shortest_path(graph: dict, start: str, goal: str) -> list[str]:
    adj: dict[str, list[tuple[str, float]]] = {}
    for e in graph["edges"]:
        w = e["minutes"] if e["minutes"] is not None else (e["length_m"] or 0) / AVG_SPEED_M_PER_MIN
        adj.setdefault(e["from"], []).append((e["to"], w))
    dist, prev, pq = {start: 0.0}, {}, [(0.0, start)]
    while pq:
        d, u = heapq.heappop(pq)
        if u == goal:
            break
        if d > dist.get(u, float("inf")):
            continue
        for v, w in adj.get(u, []):
            if d + w < dist.get(v, float("inf")):
                dist[v], prev[v] = d + w, u
                heapq.heappush(pq, (d + w, v))
    path, cur = [goal], goal
    while cur != start:
        cur = prev[cur]
        path.append(cur)
    return path[::-1]


class SubwayGraphTest(unittest.TestCase):

    @classmethod
    def setUpClass(cls):
        try:
            cls.g = bg.build()
        except SystemExit as e:  # 원천 데이터 없음
            raise unittest.SkipTest(str(e))
        cls.nodes = {n["id"]: n for n in cls.g["nodes"]}
        cls.edges = {(e["from"], e["to"]): e for e in cls.g["edges"]}

    def has_edge(self, a: str, b: str) -> bool:
        return (a, b) in self.edges

    def test_g1_homonym_stations_stay_separate(self):
        self.assertNotEqual(self.nodes["GJ:양평"]["group_id"], self.nodes["L5:양평"]["group_id"])
        self.assertNotEqual(self.nodes["GJ:신촌"]["group_id"], self.nodes["L2:신촌"]["group_id"])

    def test_g1b_real_transfers_are_grouped(self):
        for a, b in [("L1:서울", "L4:서울"), ("L2:잠실", "L8:잠실"), ("L4:이촌", "GJ:이촌"), ("L4:노원", "L7:노원")]:
            self.assertEqual(self.nodes[a]["group_id"], self.nodes[b]["group_id"], f"{a} / {b}")

    def test_g2_line2_loop_closed(self):
        self.assertTrue(self.has_edge("L2:충정로", "L2:시청"))
        self.assertTrue(self.has_edge("L2:시청", "L2:충정로"))

    def test_g3_no_branch_sequence_errors(self):
        self.assertFalse(self.has_edge("L2:충정로", "L2:용답"))
        self.assertFalse(self.has_edge("L5:상일동", "L5:둔촌동"))
        self.assertFalse(self.has_edge("L5:마천", "L5:강일"))
        self.assertFalse(self.has_edge("L6:구산", "L6:새절"))
        self.assertFalse(self.has_edge("SB:사리", "SB:달월"))   # 공유 선로 구간을 건너뛴 간선

    def test_g4_branches_exist(self):
        for a, b in [("L2:성수", "L2:용답"), ("L2:신도림", "L2:도림천"), ("L5:강동", "L5:둔촌동"),
                     ("L1:병점", "L1:서동탄"), ("L1:금천구청", "L1:광명"), ("SB:사리", "SB:한대앞")]:
            self.assertTrue(self.has_edge(a, b), f"{a} → {b}")

    def test_g4b_line6_loop_is_one_way(self):
        self.assertTrue(self.has_edge("L6:응암", "L6:역촌"))
        self.assertFalse(self.has_edge("L6:역촌", "L6:응암"))
        self.assertTrue(self.has_edge("L6:구산", "L6:응암"))

    def test_g5_operating_segments_connected(self):
        for a, b in [("L1:청량리", "L1:회기"), ("L1:구로", "L1:구일"), ("L3:지축", "L3:삼송"),
                     ("L4:금정", "L4:산본"), ("L8:장자호수공원", "L8:암사역사공원")]:
            self.assertTrue(self.has_edge(a, b), f"{a} → {b}")

    def test_g6_transfer_edges_within_station_groups(self):
        groups: dict[str, list[dict]] = {}
        for n in self.g["nodes"]:
            groups.setdefault(n["group_id"], []).append(n)
        for members in groups.values():
            for a in members:
                for b in members:
                    if a["line"] != b["line"]:
                        e = self.edges.get((a["id"], b["id"]))
                        self.assertIsNotNone(e, f"{a['id']} → {b['id']}")
                        self.assertEqual(e["kind"], "TRANSFER")

    def test_g7_every_edge_has_time_source(self):
        for e in self.g["edges"]:
            self.assertIn(e["time_source"], {"TIMETABLE", "DISTANCE_ESTIMATE", "ASSUMED", "PENDING"})

    def test_g7b_ride_times_filled_when_timetables_cached(self):
        from pipeline.subway import tago
        if not (tago.SCHEDULE_DIR.exists() and any(tago.SCHEDULE_DIR.iterdir())):
            self.skipTest("TAGO 시간표 캐시 없음")
        ride = [e for e in self.g["edges"] if e["kind"] == "RIDE"]
        self.assertFalse([e for e in ride if e["time_source"] == "PENDING"])
        for e in ride:
            self.assertIsNotNone(e["minutes"], f"{e['from']} → {e['to']}")
            self.assertGreater(e["minutes"], 0)
            self.assertEqual(e["estimated"], e["time_source"] != "TIMETABLE")
        ratio = sum(e["estimated"] for e in ride) / len(ride)
        self.assertLessEqual(ratio, 0.20)   # 명세서 v2.4 목표 [가설]
        self.assertEqual(self.edges[("L1:서울", "L1:시청")]["time_source"], "TIMETABLE")

    def test_g7c_no_adjacent_stations_with_same_coordinates(self):
        self.assertEqual(self.g["issues"].get("short_ride_edges", []), [])

    def test_g8_no_isolated_nodes(self):
        self.assertEqual(self.g["issues"].get("isolated_nodes"), [])

    def test_g9_coordinates_inside_capital_area(self):
        for n in self.g["nodes"]:
            self.assertIsNotNone(n["lat"], n["id"])
            self.assertTrue(bg.in_bbox(n["lat"], n["lon"]), n["id"])
        self.assertEqual(self.nodes["GJ:양원"]["coord_source"], "SUPPLEMENTED")  # 원천 좌표가 경북으로 잘못됨

    def test_g10_bupyeong_to_seoul_uses_line1(self):
        path = shortest_path(self.g, "L1:부평", "L1:서울")
        lines = {self.nodes[n]["line"] for n in path}
        self.assertEqual(lines, {"L1"}, path)


if __name__ == "__main__":
    unittest.main()
