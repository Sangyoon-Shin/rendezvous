"""친구 화면 데모 데이터 — 친구 · 그룹 · 즐겨찾기 · 자주 만난 친구 순위가 채워진 화면을 보기 위한 개발 도구 (W-4, 12-19).

백엔드를 개발용 로그인으로 띄운 상태에서 (DEV_LOGIN_ENABLED=true) 실행한다:

    python3 tools/dev/demo_friends.py            # 데모-방장 기준
    python3 tools/dev/demo_friends.py --me 상윤   # 다른 개발용 회원 기준

나(--me) + 친구 7명(모두 "데모-" 개발용 회원)을 서로 친구로 맺고, 그룹 3개 · 즐겨찾기 2명을 만든다.
"자주 만난 친구" 순위는 장소가 확정된 모임 수라, 모임 5개를 만들어 사람을 나눠 넣은 뒤
확정 시각만 로컬 DB 에 직접 적는다(카카오 경로를 부르지 않으려고 — 개발 DB 전용).
"""
import argparse
import datetime
import subprocess
import sys
import urllib.parse
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from demo_meeting import Member, must  # noqa: E402

FRIENDS = [("데모-지영", "잠실"), ("데모-민수", "사당"), ("데모-하은", "여의도"), ("데모-서준", "홍대입구"),
           ("데모-도윤", "건대입구"), ("데모-예린", "신림"), ("데모-준호", "왕십리")]
# 확정 모임마다 함께한 친구 → 지영 5 · 민수 3 · 하은 3 · 서준 2 · 도윤 1 · 예린 1 · 준호 0
MEETINGS = [
    ("데모 · 송년회", "DRINKING_GENERAL", ["데모-지영", "데모-민수", "데모-하은", "데모-서준", "데모-도윤", "데모-예린"]),
    ("데모 · 동기 저녁", "DINING_MEAL", ["데모-지영", "데모-민수", "데모-하은"]),
    ("데모 · 카페 수다", "CAFE_TALK", ["데모-지영", "데모-하은", "데모-서준"]),
    ("데모 · 보드게임", "HOBBY_BOARDGAME", ["데모-지영", "데모-민수"]),
    ("데모 · 점심", "DINING_MEAL", ["데모-지영"]),
]
GROUPS = {"대학 동기": ["데모-지영", "데모-민수", "데모-하은"], "SSAFY": ["데모-서준", "데모-도윤", "데모-지영"],
          "동네친구": ["데모-예린", "데모-준호"]}
FAVORITES = ["데모-지영", "데모-서준"]
STATIONS = {"종각": None, "을지로3가": None, "강남": None, "홍대입구": None, "성수": None}


def psql(sql):
    root = Path(__file__).resolve().parents[2]
    cmd = ["docker", "compose", "exec", "-T", "db", "sh", "-c",
           'psql -v ON_ERROR_STOP=1 -U "${POSTGRES_USER:-meetpoint}" -d "${POSTGRES_DB:-meetpoint}" -q']
    r = subprocess.run(cmd, input=sql, text=True, capture_output=True, cwd=root)
    if r.returncode:
        sys.exit("DB 에 적지 못했어요: " + r.stderr.strip()[:300])


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--base", default="http://localhost:8080")
    ap.add_argument("--web", default="http://localhost:5173")
    ap.add_argument("--me", default="데모-방장", help="친구 화면을 볼 개발용 회원 이름")
    a = ap.parse_args()

    me = Member(a.base, a.me)
    stations = must(me.call("GET", "/api/prototype/stations"), "역 목록")
    sid = {}
    for s in stations:
        sid.setdefault(s["name"], s["id"])
        sid.setdefault(s["name"].split("(")[0], s["id"])
    people = {n: Member(a.base, n) for n, _ in FRIENDS}
    home = dict(FRIENDS)

    my_code = must(me.call("GET", "/api/me/friends"), "내 친구 코드")["code"]
    for n, p in people.items():
        code = must(p.call("GET", "/api/me/friends"), "친구 코드")["code"]
        p.call("POST", "/api/me/friends/requests", {"code": my_code})
        me.call("POST", f"/api/me/friends/requests/{code}/accept", {})
        p.code = code
    print(f"친구 {len(people)}명")

    have = {g["name"]: g["id"] for g in must(me.call("GET", "/api/me/friends"), "그룹")["groups"]}
    for name in GROUPS:
        if name not in have:
            have[name] = must(me.call("POST", "/api/me/friends/groups", {"name": name}), "그룹 만들기")["id"]
    for n, p in people.items():
        ids = [have[g] for g, members in GROUPS.items() if n in members]
        must(me.call("PUT", f"/api/me/friends/{p.code}/groups", {"groupIds": ids}), "그룹 넣기")
        must(me.call("PUT", f"/api/me/friends/{p.code}/favorite", {"favorite": n in FAVORITES}), "즐겨찾기")
    print("그룹 3개 · 즐겨찾기 2명")

    day = datetime.date.today() + datetime.timedelta(days=3)
    shares = []
    for (title, purpose, who), station in zip(MEETINGS, STATIONS):
        m = must(me.call("POST", "/api/meetings", {"subpurposeCode": purpose, "title": title,
                                                    "schedule": {"mode": "POLL", "candidateDates": [day.isoformat()]}}), "모임")
        share = m["shareToken"]
        must(me.call("POST", f"/api/meetings/{share}/participants",
                     {"nickname": a.me.removeprefix("데모-"), "originStationId": sid["홍대입구"], "maxTravelMinutes": 60}), "나 참여")
        for n in who:
            must(people[n].call("POST", f"/api/meetings/{share}/participants",
                                {"nickname": n.removeprefix("데모-"), "originStationId": sid[home[n]], "maxTravelMinutes": 60}), n + " 참여")
        shares.append((share, station))
    # 확정 시각만 적는다 (개발 DB 전용, 카카오 경로 없이)
    psql("".join(f"UPDATE meeting SET confirmed_at = now() - interval '{i} day', confirmed_station_name = '{st}' "
                 f"WHERE share_token_hash = encode(sha256(convert_to('{sh}', 'UTF8')), 'hex');\n" for i, (sh, st) in enumerate(shares)))
    print(f"확정 모임 {len(shares)}개 (지영 5 · 민수 3 · 하은 3 · 서준 2 · 도윤 1 · 예린 1 · 준호 0)")

    q = urllib.parse.urlencode({"as": a.me, "next": "/me/friends"})
    print(f"\n친구 화면: {a.web}/dev/login?{q}")


if __name__ == "__main__":
    main()
