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
AVERAGE = {"restaurant": 630, "bar": 110, "cafe": 170, "play": 90}


def district(counts: dict, zones=(), specialties=(), rank=200, kind_rank=None, diversity_rank=300) -> dict:
    return {"stores": sum(counts.values()), "rank": rank, "total": 362, "counts": counts, "zones": list(zones),
            "specialties": list(specialties), "kindRank": kind_rank or {k: 100 for k in dd.KINDS},
            "diversityRank": diversity_rank}


def zone(kind: str, stores: int, roads=("가로", "나로")) -> dict:
    return {"kind": kind, "stores": stores, "roads": list(roads), "topSmall": []}


class DescribeTest(unittest.TestCase):

    def test_particle_by_final_consonant(self):
        self.assertTrue(dd.has_final("오락장"))
        self.assertFalse(dd.has_final("훠궈"))
        self.assertFalse(dd.has_final("PC"))
        self.assertEqual(dd.josa("술집", "이", "가"), "이")
        self.assertEqual(dd.josa("카페", "은", "는"), "는")

    def test_bar_district_recommends_drinking(self):
        d = district({"restaurant": 520, "bar": 230, "cafe": 150, "play": 100},
                     zones=[zone("bar", 200, ("술길", "밤길"))])
        text = dd.describe(d, BASE)
        self.assertIn("술집이 술길·밤길 쪽에 거리를 이룰 만큼 모여 있다", text)
        self.assertEqual(d["fitPurposes"][0]["purpose"], "술자리")
        self.assertNotRegex(text, r"\d+(\.\d+)?배")   # 배수 같은 수치는 문장에 쓰지 않는다

    def test_cafe_district_warns_about_bars(self):
        d = district({"restaurant": 600, "bar": 60, "cafe": 290, "play": 50},
                     zones=[zone("cafe", 200, ("카페길", "x"))])
        text = dd.describe(d, BASE)
        self.assertEqual(d["fitPurposes"][0]["purpose"], "카페·대화")
        self.assertIn("카페·대화 모임", text)
        self.assertIn("다만 술집은 적은 편이라 술자리에는 아쉽다.", text)

    def test_big_store_count_alone_is_not_a_strength(self):
        # 큰 상권(가게 수 순위 10위권)이어도 비율이 평균이면 '술집이 많다'고 하지 않는다
        d = district(AVERAGE, rank=5, kind_rank={"restaurant": 5, "bar": 10, "cafe": 10, "play": 10})
        text = dd.describe(d, BASE)
        self.assertIn("수도권에서 손꼽히는 큰 번화가라 갈 곳이 넉넉하다.", text)
        self.assertNotIn("술집 비중", text)
        self.assertLessEqual(len(d["fitPurposes"]), 2)

    def test_zone_location_mentioned_even_if_not_strength(self):
        d = district(AVERAGE, zones=[zone("bar", 120, ("경원대로", "시장로")), zone("play", 300, ("문화로", "시장로"))])
        self.assertIn("술집은 경원대로·시장로, 놀거리는 문화로·시장로 쪽에 모여 있다.", dd.describe(d, BASE))

    def test_specialty_wording(self):
        d = district(AVERAGE, specialties=[{"small": "경양식", "count": 40, "lq": 3.0},
                                           {"small": "마라탕/훠궈", "count": 20, "lq": 2.0},
                                           {"small": "기타 오락관련 서비스업", "count": 30, "lq": 4.0}])
        text = dd.describe(d, BASE)
        self.assertIn("경양식집과 마라탕집이 다른 곳보다 유난히 많다", text)
        self.assertNotIn("기타 오락", text)   # 무엇이 들어가는지 확인 안 된 분류는 쓰지 않는다

if __name__ == "__main__":
    unittest.main()
