"""상권 찾기 실험 테스트 — 작은 가상 격자로 상권 찾기·나누기·구역 성격을 확인한다 (원천 데이터 불필요).

실행 (프로젝트 루트):  python -m unittest discover -s pipeline -t . -p "test_*.py"
"""
from __future__ import annotations

import collections
import unittest

from pipeline.places import districts as dd


def block(x0: int, y0: int, w: int, h: int, n: int) -> dict:
    return {(x0 + i, y0 + j): n for i in range(w) for j in range(h)}


class HelpersTest(unittest.TestCase):

    def test_road_of_strips_branch_numbers(self):
        self.assertEqual(dd.road_of("인천광역시 부평구 부평문화로35번길"), "부평문화로")
        self.assertEqual(dd.road_of("서울특별시 마포구 와우산로21길"), "와우산로")
        self.assertEqual(dd.road_of("인천광역시 남동구 문화서로4번길"), "문화서로")
        self.assertEqual(dd.road_of("서울특별시 강남구 강남대로"), "강남대로")
        self.assertEqual(dd.road_of(""), "")

    def test_station_label_adds_suffix_once(self):
        self.assertEqual(dd.station_label("부평"), "부평역")
        self.assertEqual(dd.station_label("인하대역"), "인하대역")

    def test_kind_of(self):
        row = lambda big, mid, small: {"상권업종대분류명": big, "상권업종중분류명": mid, "상권업종소분류명": small}
        self.assertEqual(dd.kind_of(row("음식", "주점", "요리 주점")), ("bar", "요리 주점"))
        self.assertEqual(dd.kind_of(row("음식", "기타 간이", "빵/도넛")), ("cafe", "빵/도넛"))
        self.assertEqual(dd.kind_of(row("예술·스포츠", "유원지·오락", "노래방")), ("play", "노래방"))
        self.assertIsNone(dd.kind_of(row("예술·스포츠", "스포츠 서비스", "헬스장")))
        self.assertIsNone(dd.kind_of(row("소매", "종합 소매", "편의점")))


class FindDistrictsTest(unittest.TestCase):

    def run_find(self, counts: dict) -> list[set]:
        dd.counts_cache.clear()
        dd.counts_cache.update(counts)
        return dd.find_districts(counts)

    def test_separate_blocks_are_separate_districts(self):
        counts = {**block(0, 0, 4, 4, 15), **block(20, 0, 4, 4, 15)}
        found = self.run_find(counts)
        self.assertEqual(len(found), 2)

    def test_small_cluster_is_dropped(self):
        found = self.run_find(block(0, 0, 2, 2, 10))   # 40곳 < 최소 150곳
        self.assertEqual(found, [])

    def test_large_blob_splits_at_two_cores(self):
        # 넓고 옅은 띠(평균 7곳) 양 끝에 진한 핵심 두 개 → 하나의 덩어리지만 너무 넓어 둘로 나뉜다
        counts = block(0, 0, 40, 4, 7)
        counts.update(block(0, 0, 6, 4, 40))
        counts.update(block(34, 0, 6, 4, 40))
        found = self.run_find(counts)
        self.assertEqual(len(found), 2)
        left = next(d for d in found if (0, 0) in d)
        self.assertNotIn((39, 0), left)
        self.assertEqual(sum(len(d) for d in found), len({c for d in found for c in d}))   # 칸 중복 없음


class ZoneTest(unittest.TestCase):

    def test_bar_and_cafe_zones_separate(self):
        base = {"restaurant": 0.63, "bar": 0.11, "cafe": 0.17, "play": 0.09}
        by_cell = collections.defaultdict(list)
        cells = set()
        for i in range(10):
            for j in range(3):
                kind = "bar" if i < 4 else ("cafe" if i >= 6 else "restaurant")
                c = (i, j)
                cells.add(c)
                # 성격 업종 5곳 + 식당 4곳 (구역 이름은 가장 많은 도로명)
                by_cell[c] += [(i * 100.0, j * 100.0, kind, "x", "술길" if kind == "bar" else "카페길", "동")] * 5
                by_cell[c] += [(i * 100.0, j * 100.0, "restaurant", "백반", "밥길", "동")] * 4
        zones = dd.zones_of(cells, by_cell, base)
        kinds = {z["kind"] for z in zones}
        self.assertIn("bar", kinds)
        self.assertIn("cafe", kinds)
        bar = next(z for z in zones if z["kind"] == "bar")
        self.assertEqual(bar["roads"][0], "술길")

    def test_cell_label_mixed_when_few(self):
        base = {"restaurant": 0.63, "bar": 0.11, "cafe": 0.17, "play": 0.09}
        self.assertEqual(dd.cell_label(collections.Counter({"bar": 2}), base), "mixed")
        self.assertEqual(dd.cell_label(collections.Counter({"bar": 5, "restaurant": 5}), base), "bar")
        self.assertEqual(dd.cell_label(collections.Counter({"restaurant": 10}), base), "restaurant")


BASE = {"restaurant": 0.63, "bar": 0.11, "cafe": 0.17, "play": 0.09}


def district(counts: dict, zones=(), specialties=(), kind_rank=None, total=362) -> dict:
    return {"stores": sum(counts.values()), "rank": 3, "total": total, "counts": counts, "zones": list(zones),
            "specialties": list(specialties), "kindRank": kind_rank or {k: 100 for k in dd.KINDS}}


def zone(kind: str, stores: int, roads=("가로", "나로")) -> dict:
    return {"kind": kind, "stores": stores, "roads": list(roads), "topSmall": []}


class DescribeTest(unittest.TestCase):

    def test_particle_by_final_consonant(self):
        self.assertTrue(dd.has_final("오락장"))
        self.assertFalse(dd.has_final("훠궈"))
        self.assertFalse(dd.has_final("PC"))
        self.assertEqual(dd.josa("술집", "이", "가"), "이")
        self.assertEqual(dd.josa("카페·디저트", "은", "는"), "는")

    def test_more_and_less_than_other_districts(self):
        # 술집 22% (평균 11% → 2.0배), 카페 8.5% (평균 17% → 0.5배)
        d = district({"restaurant": 590, "bar": 220, "cafe": 85, "play": 105})
        text = dd.describe(d, BASE)
        self.assertIn("다른 상권보다 술집(2.0배)이 많고, 카페·디저트(0.5배)는 적다.", text)
        self.assertTrue(text.startswith("상가 1,000곳(수도권 3위)."))

    def test_average_mix(self):
        d = district({"restaurant": 630, "bar": 110, "cafe": 170, "play": 90})
        self.assertIn("식당·술집·카페 비율은 다른 상권과 비슷하다.", dd.describe(d, BASE))

    def test_specialty_and_rank(self):
        d = district({"restaurant": 630, "bar": 110, "cafe": 170, "play": 90},
                     specialties=[{"small": "마라탕/훠궈", "count": 30, "lq": 2.1}],
                     kind_rank={"restaurant": 40, "bar": 2, "cafe": 50, "play": 60})
        text = dd.describe(d, BASE)
        self.assertIn("세부 업종은 마라탕/훠궈(2.1배)가 특히 많다.", text)
        self.assertIn("가게 수로는 수도권 상권 중 술집 2위다.", text)
        self.assertNotIn("식당 40위", text)

    def test_where_uses_big_zones_only_and_skips_less(self):
        d = district({"restaurant": 590, "bar": 220, "cafe": 85, "play": 105},
                     zones=[zone("bar", 200, ("술길", "밤길")), zone("play", 30), zone("cafe", 80, ("카페길", "x"))])
        text = dd.describe(d, BASE)
        self.assertIn("술집은 술길·밤길 쪽에 모여 있다.", text)   # 놀거리 30곳은 작아서, 카페는 평균보다 적어서 뺀다
        self.assertNotIn("카페길", text)

if __name__ == "__main__":
    unittest.main()
