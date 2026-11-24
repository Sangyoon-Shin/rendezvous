"""Save C7 estimates for fixed, fictional capital-area groups using the prototype HTTP API.

SEOUL-xx: 서울 출발만 (기존 12건). METRO-xx: 인천·경기 출발이 섞인 모임 (D-34 수도권 확장).
"""
import argparse
import json
from pathlib import Path
from urllib.request import Request, urlopen

ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / "docs" / "evaluation" / "stage1-baseline.json"
PREFIX = "/api/prototype"
SCENARIOS = (
    ("DINING_MEAL", ("신도림", "강남"), (45, 45)),
    ("DINING_MEAL", ("홍대입구", "왕십리", "사당"), (40, 45, 50)),
    ("DINING_MEAL", ("노원", "불암산", "연신내", "가산디지털단지", "수서"), (45, 50, 55, 60, 60)),
    ("DRINKING_GENERAL", ("신촌", "성수"), (40, 45)),
    ("DRINKING_GENERAL", ("공덕", "건대입구", "강남"), (45, 50, 50)),
    ("DRINKING_GENERAL", ("혜화", "왕십리", "수서", "사당", "영등포"), (50, 55, 55, 60, 65)),
    ("CAFE_TALK", ("신촌", "홍대입구"), (30, 35)),
    ("CAFE_TALK", ("불암산", "건대입구", "가산디지털단지"), (30, 30, 30)),
    ("CAFE_TALK", ("공덕", "여의도", "신도림", "강남", "성수"), (40, 45, 45, 50, 55)),
    ("SOCIAL_GENERAL", ("연신내", "노원"), (30, 30)),
    ("SOCIAL_GENERAL", ("이태원", "왕십리", "서울"), (45, 45, 45)),
    ("SOCIAL_GENERAL", ("가산디지털단지", "여의도", "홍대입구", "노원", "건대입구"), (45, 55, 50, 60, 60)),
)
METRO_SCENARIOS = (
    ("DINING_MEAL", ("부평", "수원", "강남"), (60, 60, 60)),
    ("DINING_MEAL", ("인천대입구", "판교", "의정부"), (70, 70, 70)),
    ("DRINKING_GENERAL", ("정발산", "부천", "신촌"), (50, 50, 45)),
    ("DRINKING_GENERAL", ("수원", "판교", "사당"), (55, 50, 45)),
    ("CAFE_TALK", ("부평", "신도림"), (35, 30)),
    ("SOCIAL_GENERAL", ("의정부", "노원", "미사"), (45, 40, 55)),
)


def call(base_url, path, payload=None):
    data = json.dumps(payload, ensure_ascii=False).encode("utf-8") if payload is not None else None
    with urlopen(Request(base_url + PREFIX + path, data, {"Content-Type": "application/json"}), timeout=90) as response:
        return json.load(response)


def summary(result):
    usage = result["usage"]
    if usage["transitProvider"] != "estimate" or usage["routeCalls"] != 0:
        raise RuntimeError("추정 모드 응답만 저장할 수 있습니다. 평가용으로 실행한 서버를 사용하세요.")
    if result["status"] != "DONE":
        raise RuntimeError(f"기준 결과를 계산하지 못했습니다: {result['status']}")
    return [
        {
            "stationId": card["candidateAreaId"],
            "station": card["displayName"],
            "activityScore": card["scores"]["activity"],
            "maxEstimatedMinutes": card["travel"]["maxMinutes"],
            "allWithinLimits": card["travel"]["allWithinLimits"],
        }
        for card in result["recommendations"]
    ]


def generate(base_url):
    stations = {}
    for station in call(base_url, "/stations"):
        stations.setdefault(station["name"], []).append(station["id"])
    cases = []
    versions = None
    numbered = [(f"SEOUL-{i:02d}", *s) for i, s in enumerate(SCENARIOS, start=1)]
    numbered += [(f"METRO-{i:02d}", *s) for i, s in enumerate(METRO_SCENARIOS, start=1)]
    for case_id, purpose, origins, limits in numbered:
        participants = []
        for index, (name, limit) in enumerate(zip(origins, limits, strict=True), start=1):
            ids = stations.get(name, [])
            if len(ids) != 1:
                raise RuntimeError(f"평가 출발역을 하나로 식별할 수 없습니다: {name}")
            participants.append({"nickname": f"참여자{index}", "originStationId": ids[0], "maxTravelMinutes": limit})
        request = {"subpurposeCode": purpose, "participants": participants}
        case = {
            "id": case_id,
            "subpurposeCode": purpose,
            "origins": [
                {"stationId": participant["originStationId"], "station": name, "maxTravelMinutes": limit}
                for participant, name, limit in zip(participants, origins, limits, strict=True)
            ],
        }
        for label, path in (("midpoint", "/recommendations/midpoint"), ("purposeFit", "/recommendations")):
            result = call(base_url, path, request)
            case[label] = summary(result)
            if versions is None:
                versions = result["versions"]
            if result["versions"] != versions:
                raise RuntimeError("평가 도중 데이터 버전이 바뀌었습니다.")
        if len(case["midpoint"]) != 1:
            raise RuntimeError(f"중간 역이 하나여야 합니다: {case['id']}")
        cases.append(case)
    return {
        "specVersion": "2.5",
        "scope": "CAPITAL_AREA",
        "scenarioType": "SYNTHETIC",
        "travelSource": "SUBWAY_GRAPH_ESTIMATE",
        "versions": versions,
        "cases": cases,
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base-url", default="http://127.0.0.1:8082")
    args = parser.parse_args()
    result = generate(args.base_url.rstrip("/"))
    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    temp = OUTPUT.with_suffix(".tmp")
    temp.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    temp.replace(OUTPUT)
    print(f"저장: {OUTPUT.relative_to(ROOT)} ({len(result['cases'])}건)")


if __name__ == "__main__":
    main()

