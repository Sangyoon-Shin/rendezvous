"""transit_probe 의 실패 처리 테스트 (실제 API 를 호출하지 않는다).

실행:  python -m unittest discover -s tools/phase0 -p "test_*.py"
"""
from __future__ import annotations

import unittest

import common
import transit_probe as tp

PAIRS = common.sample_pairs()[:5]


def kakao_body(total_sec):
    return {"status": "OK", "routes": [
        {"properties": {"totalTime": total_sec, "transfers": 0},
         "steps": [{"properties": {"type": "SUBWAY", "time": 600}}]},
        {"properties": {"totalTime": total_sec, "transfers": 1},
         "steps": [{"properties": {"type": "BUS", "time": 700}}]},
    ]}


class FakeProvider:
    """호출 순서대로 미리 정한 응답을 돌려주고, 호출 횟수를 센다."""

    def __init__(self, responses):
        self.responses = list(responses)
        self.calls = 0

    def __call__(self, key, o, d, dt):
        self.calls += 1
        return self.responses.pop(0) if self.responses else (200, kakao_body(1800), 10.0, None)


class ProbeFailureHandlingTest(unittest.TestCase):

    def setUp(self):
        self._orig = dict(tp.PROVIDERS)
        tp.CALL_INTERVAL_SEC = 0

    def tearDown(self):
        tp.PROVIDERS.clear()
        tp.PROVIDERS.update(self._orig)

    def use(self, fake, time_param=False):
        tp.PROVIDERS["kakao"] = ("KAKAO_REST_API_KEY", fake, tp.parse_kakao, time_param)

    def test_missing_total_time_is_recorded_as_failure_not_crash(self):
        body = kakao_body(1800)
        for r in body["routes"]:
            r["properties"].pop("totalTime")  # 모든 경로에서 총 시간 누락
        body_none = {"status": "OK", "routes": [{"properties": {"totalTime": None}, "steps": []}]}
        self.use(FakeProvider([(200, body, 5.0, None), (200, body_none, 5.0, None)]))
        result = tp.probe("kakao", "k", PAIRS[:2])
        # 총 시간이 빠졌거나 None 이면 0분으로 바꾸지 않고 '필드 누락 실패'로 기록해야 한다
        for row in result["pairs"]:
            self.assertEqual(row["outcome"], "FAILED")
            self.assertIn("MISSING_FIELDS", row["reason"])
        self.assertEqual(result["checklist"]["successRate"], 0.0)  # 응답은 왔으나 쓸 수 없음 → 실패로 집계

    def test_one_missing_route_does_not_hide_valid_ones(self):
        body = kakao_body(1800)
        body["routes"][0]["properties"]["totalTime"] = None  # 일부 경로만 누락
        self.use(FakeProvider([(200, body, 5.0, None)]))
        row = tp.probe("kakao", "k", PAIRS[:1], keep_details=True)["_private"]["pairs"][0]
        self.assertEqual(row["outcome"], "SUCCESS")
        self.assertEqual(row["routeCount"], 1)
        self.assertEqual(row["minTotalMin"], 30.0)

    def test_unexpected_structure_is_parse_error(self):
        self.use(FakeProvider([(200, {"routes": [{"properties": "broken"}]}, 5.0, None)]))
        result = tp.probe("kakao", "k", PAIRS[:1])
        self.assertEqual(result["pairs"][0]["outcome"], "FAILED")
        self.assertTrue(result["pairs"][0]["reason"].startswith("PARSE_ERROR"))

    def test_quota_stops_further_calls_and_marks_skipped(self):
        fake = FakeProvider([(200, kakao_body(1800), 5.0, None), (429, {"message": "quota"}, 5.0, "HTTP 429")])
        self.use(fake, time_param=True)
        result = tp.probe("kakao", "k", PAIRS)
        outcomes = [p["outcome"] for p in result["pairs"]]
        self.assertEqual(outcomes, ["SUCCESS", "FAILED", "SKIPPED", "SKIPPED", "SKIPPED"])
        self.assertEqual(fake.calls, 2)  # 한도 초과 뒤 호출 없음, 시각 비교 호출도 없음
        self.assertIsNone(result["timeParamCheck"])
        self.assertEqual(result["status"], "STOPPED_BY_QUOTA")
        counts = result["checklist"]["counts"]
        self.assertEqual((counts["success"], counts["quotaExceeded"], counts["skipped"]), (1, 1, 3))
        self.assertEqual(result["checklist"]["successRate"], 1.0)  # 한도 초과·미실행은 성공률에서 제외

    def test_odsay_style_body_quota_and_kakao_code_minus_10(self):
        self.assertTrue(tp.quota_exceeded(200, {"error": [{"code": "429", "message": "Daily quota exceeded"}]}))
        self.assertTrue(tp.quota_exceeded(400, {"code": -10, "msg": "free quota"}))
        self.assertFalse(tp.quota_exceeded(200, kakao_body(1800)))

    def test_details_not_kept_by_default(self):
        self.use(FakeProvider([]))
        result = tp.probe("kakao", "k", PAIRS[:1])
        self.assertIsNone(result["_private"])
        self.assertNotIn("minTotalMin", result["pairs"][0])
        kept = tp.probe("kakao", "k", PAIRS[:1], keep_details=True)
        self.assertIn("minTotalMin", kept["_private"]["pairs"][0])


if __name__ == "__main__":
    unittest.main()
