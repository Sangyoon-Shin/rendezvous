"""시연용 데이터: 바뀐 화면을 한 계정에서 모두 볼 수 있게 채운다 (12-22, 개발 DB 전용).

백엔드를 개발용 로그인으로 띄운 상태에서 (DEV_LOGIN_ENABLED=true) 실행한다:

    python3 tools/dev/demo_showcase.py

다른 데모 회원과 섞이지 않게 "시연-" 회원만 쓴다 (화면 이름은 앞말 없이 "민지"처럼).
친구 10명, 받은 요청 2건, 그룹 4개, 올해 지난 약속 15개, 진행 중인 모임 4개를 만든다.
지난 약속은 로컬 DB 에 바로 적고, 진행 중인 모임 2개는 카카오 경로로 실제 추천을 받는다.
다시 실행하면 이미 있는 것은 두고 추천만 새로 받는다 (추천 결과는 서버 메모리에만 있어 서버를 다시 켜면 사라진다).
카카오 경로 하루 한도를 다 썼으면 백엔드를 --app.recommendation.transit-provider=estimate 로 띄운다 (노선으로 추정, 경로 호출 없음).
"""
import argparse
import datetime as dt
import hashlib
import secrets
import sys
import time
import urllib.parse
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from demo_avatars import CHARACTERS, ROOT, upload  # noqa: E402
from demo_friends import psql  # noqa: E402
from demo_meeting import Member, must  # noqa: E402

ME = "상윤"
HOME = {"상윤": "홍대입구", "민지": "잠실", "준혁": "사당", "서연": "여의도", "태윤": "왕십리", "하린": "신림",
        "도현": "건대입구", "유나": "합정", "지후": "노원", "수빈": "강남", "건우": "성수"}
FRIENDS = [n for n in HOME if n != ME]
ASKING = ["은우", "채원"]
GROUPS = {"대학 동기": ["민지", "준혁", "서연", "태윤"], "SSAFY": ["민지", "하린", "도현", "유나", "지후"],
          "동네친구": ["유나", "수빈"], "보드게임": ["준혁", "태윤", "도현"]}
FAVORITES = ["민지", "서연", "도현"]
# (날짜, 시작 시, 끝 시, 제목, 목적, 만난 곳, 함께한 친구)
PAST = [
    ("01-17", 18, 21, "새해 첫 모임", "DINING_MEAL", "종각", "민지 준혁 서연 태윤"),
    ("02-14", 14, 17, "카페 수다", "CAFE_TALK", "성수", "민지 서연"),
    ("03-07", 13, 18, "보드게임 하는 날", "HOBBY_BOARDGAME", "홍대입구", "준혁 태윤 도현"),
    ("04-11", 17, 21, "벚꽃 보고 저녁", "DINING_MEAL", "여의도", "민지 서연 유나"),
    ("05-23", 18, 23, "SSAFY 회식", "DRINKING_GENERAL", "강남", "민지 하린 도현 유나 지후"),
    ("06-20", 19, 22, "민지 생일", "DINING_MEAL", "잠실", "민지 준혁 서연 하린"),
    ("07-18", 18, 22, "여름 치맥", "DRINKING_GENERAL", "건대입구", "준혁 도현 태윤 민지"),
    ("08-22", 19, 22, "노래방", "HOBBY_KARAOKE", "신촌", "유나 수빈 민지"),
    ("09-12", 14, 18, "프로젝트 회의", "STUDY_GROUP", "역삼", "하린 도현 지후"),
    ("10-17", 18, 21, "가을 저녁", "DINING_MEAL", "을지로3가", "민지 준혁 서연"),
    ("11-14", 18, 22, "동기 모임", "DRINKING_GENERAL", "사당", "민지 준혁 서연 태윤"),
    ("11-28", 15, 18, "디저트 투어", "CAFE_TALK", "합정", "유나 서연"),
    ("12-05", 18, 21, "동네 저녁", "DINING_MEAL", "홍대입구", "유나 수빈"),
    ("12-12", 18, 23, "연말 보드게임", "HOBBY_BOARDGAME", "신촌", "민지 도현 태윤 준혁"),
    ("12-19", 18, 22, "SSAFY 송년회", "DRINKING_GENERAL", "종각", "민지 하린 도현 유나 지후 서연"),
]


def sha(s):
    return hashlib.sha256(s.encode()).hexdigest()


def member_sql(name):
    return f"(SELECT id FROM member WHERE kakao_id = 'dev-{sha('시연-' + name)[:24]}')"


def past_sql(sid):
    year = dt.date.today().year
    out = []
    for md, start, end, title, purpose, place, who in PAST:
        day = dt.date.fromisoformat(f"{year}-{md}")
        share = secrets.token_urlsafe(32)
        made, fixed = day - dt.timedelta(days=7), day - dt.timedelta(days=3)
        m = f"(SELECT id FROM meeting WHERE share_token_hash = '{sha(share)}')"
        out.append(f"""INSERT INTO meeting (share_token_hash, host_token_hash, title, subpurpose_code, created_at, updated_at,
  expires_at, owner_member_id, schedule_mode, candidate_dates, time_date, time_start_min, time_end_min, time_confirmed_at,
  confirmed_station_group_id, confirmed_station_name, confirmed_at)
VALUES ('{sha(share)}', '{sha(secrets.token_urlsafe(32))}', '{title}', '{purpose}', '{made}', '{fixed}',
  now() + interval '90 days', {member_sql(ME)}, 'POLL', ARRAY['{day}'::date], '{day}', {start * 60}, {end * 60}, '{fixed}',
  '{sid[place]}', '{place}', '{fixed} 12:00+09');""")
        for n in [ME, *who.split()]:
            out.append(f"""INSERT INTO participant (meeting_id, token_hash, nickname, display_location, member_id, share_route, created_at)
VALUES ({m}, '{sha(secrets.token_urlsafe(32))}', '{n}', '{HOME[n]}역 근처', {member_sql(n)}, true, '{made}');
INSERT INTO member_meeting_link (member_id, meeting_id, share_token, linked_at) VALUES ({member_sql(n)}, {m}, '{share}', '{made}')
ON CONFLICT DO NOTHING;""")
    return "BEGIN;\n" + "\n".join(out) + "\nCOMMIT;\n"


def make_meeting(people, sid, title, purpose, days, who, hours=None, fixed=None):
    """hours: {이름: [(날짜 순번, 시작, 끝)]}, fixed: (날짜 순번, 시작, 끝)"""
    host = people[ME]
    for old in must(host.call("GET", "/api/me/meetings"), "내 모임"):
        if old["title"] == title:
            return old["shareToken"]
    m = must(host.call("POST", "/api/meetings", {"subpurposeCode": purpose, "title": title, "schedule": {
        "mode": "POLL", "candidateDates": [d.isoformat() for d in days]}}), title)
    share = m["shareToken"]
    for n in [ME, *who]:
        j = must(people[n].call("POST", f"/api/meetings/{share}/participants", {
            "nickname": n, "originStationId": sid[HOME[n]], "maxTravelMinutes": 60, "shareRoute": True}), n + " 참여")
        if hours:
            plan = {d.isoformat(): {"type": "NONE"} for d in days}
            for i, s, e in hours[n]:
                plan[days[i].isoformat()] = {"type": "RANGES", "ranges": [{"start": f"{s:02}:00", "end": f"{e:02}:00"}]}
            must(people[n].call("PUT", f"/api/participants/{j['participant']['id']}/availability", {"days": plan}), "가능 시간")
    if fixed:
        i, s, e = fixed
        must(host.call("POST", f"/api/meetings/{share}/schedule/confirmation", {
            "date": days[i].isoformat(), "start": f"{s:02}:00", "end": f"{e:02}:00", "confirm": True}), "시간 확정")
    return share


def recommend(people, share, votes, confirm):
    host = people[ME]
    job = must(host.call("POST", f"/api/meetings/{share}/recommendations", {}), "추천")["jobId"]
    for _ in range(90):
        time.sleep(1)
        st, view = host.call("GET", f"/api/recommendations/{job}", headers={"X-Share-Token": share})
        if st < 400 and view.get("status") in ("DONE", "FAILED"):
            break
    cards = (view.get("result") or {}).get("recommendations") if st < 400 else None
    if not cards:
        sys.exit(f"추천 결과가 없어요: {view}")
    time.sleep(2)   # 결과가 화면에 뜬 직후에는 DB 기록이 덜 끝나 투표가 409 로 막힐 수 있다
    pick = lambda i: {"recommendationId": job, "stationGroupId": cards[min(i, len(cards) - 1)]["candidateAreaId"]}
    for n, i in votes.items():
        must(people[n].call("POST", f"/api/meetings/{share}/vote", pick(i)), "투표")
    if confirm:
        must(host.call("POST", f"/api/meetings/{share}/confirmation", pick(0)), "장소 확정")
    return [c["displayName"] for c in cards]


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--base", default="http://localhost:8080")
    ap.add_argument("--web", default="http://localhost:5173")
    a = ap.parse_args()

    people = {n: Member(a.base, "시연-" + n) for n in [ME, *FRIENDS, *ASKING]}
    me = people[ME]
    first = not must(me.call("GET", "/api/me/friends"), "친구")["friends"]
    sid, spot = {}, {}
    for s in must(me.call("GET", "/api/prototype/stations"), "역 목록"):
        for key in (s["name"], s["name"].split("(")[0]):
            sid.setdefault(key, s["id"])
            spot.setdefault(key, s)
    if first:
        for i, (n, p) in enumerate(people.items()):
            must(p.call("PATCH", "/api/me", {"nickname": n}), "이름")
            upload(p, (ROOT / f"frontend/public/avatars/rangi-{CHARACTERS[i % len(CHARACTERS)]}.png").read_bytes())

        code = {n: must(p.call("GET", "/api/me/friends"), "친구 코드")["code"] for n, p in people.items()}
        for n in [*FRIENDS, *ASKING]:
            must(people[n].call("POST", "/api/me/friends/requests", {"code": code[ME]}), "친구 요청")
        for n in FRIENDS:
            must(me.call("POST", f"/api/me/friends/requests/{code[n]}/accept", {}), "수락")
        for g, names in GROUPS.items():
            gid = must(me.call("POST", "/api/me/friends/groups", {"name": g}), "그룹")["id"]
            must(me.call("PUT", f"/api/me/friends/groups/{gid}/members", {"codes": [code[n] for n in names]}), "그룹 친구")
        for n in FAVORITES:
            must(me.call("PUT", f"/api/me/friends/{code[n]}/favorite", {"favorite": True}), "즐겨찾기")
        for label, st in (("집", "홍대입구"), ("회사", "역삼")):
            must(me.call("POST", "/api/me/places", {"label": label, "displayName": st + "역", "lat": spot[st]["lat"],
                                                    "lng": spot[st]["lng"]}), "내 장소")
        print(f"친구 {len(FRIENDS)}명, 받은 요청 {len(ASKING)}건, 그룹 {len(GROUPS)}개")
        psql(past_sql(sid))
        print(f"지난 약속 {len(PAST)}개")

    today = dt.date.today()
    sat = today + dt.timedelta(days=(5 - today.weekday()) % 7 or 7)
    fri, next_sat = sat - dt.timedelta(days=1), sat + dt.timedelta(days=7)
    if fri <= today:
        fri, sat, next_sat = (d + dt.timedelta(days=7) for d in (fri, sat, next_sat))
    links = []
    s = make_meeting(people, sid, "연말 저녁 모임", "DINING_MEAL", [fri, sat], ["민지", "준혁", "서연"],
                     {"상윤": [(1, 18, 24)], "민지": [(0, 18, 24), (1, 17, 24)], "준혁": [(0, 18, 24), (1, 18, 24)],
                      "서연": [(1, 17, 22)]}, (1, 18, 21))
    print("추천:", ", ".join(recommend(people, s, {"상윤": 1, "민지": 0, "준혁": 0, "서연": 1}, False)))
    links.append(("후보 비교, 투표, 가게 찾기", s))
    s = make_meeting(people, sid, "크리스마스 파티", "DRINKING_GENERAL", [fri], ["민지", "하린", "도현", "유나", "수빈"],
                     {n: [(0, 17 + i % 2, 23)] for i, n in enumerate(["상윤", "민지", "하린", "도현", "유나", "수빈"])}, (0, 18, 22))
    print("추천:", ", ".join(recommend(people, s, {"민지": 0, "하린": 0, "도현": 0, "유나": 1}, True)))
    links.append(("장소까지 확정, 6명", s))
    s = make_meeting(people, sid, "신년회", "SOCIAL_GENERAL", [next_sat, next_sat + dt.timedelta(days=1)], ["민지", "준혁", "서연", "태윤"],
                     {"상윤": [(0, 14, 22), (1, 12, 16)], "민지": [(0, 16, 23), (1, 12, 18)], "준혁": [(0, 17, 23), (1, 13, 17)],
                      "서연": [(0, 15, 21)], "태윤": [(0, 17, 22), (1, 12, 15)]})
    links.append(("시간 정하는 중", s))
    s = make_meeting(people, sid, "새해 카페 모임", "CAFE_TALK", [next_sat + dt.timedelta(days=7)], ["유나", "수빈"], None, (0, 14, 17))
    links.append(("장소만 정하면 됨", s))
    for what, path in [("친구", "/me/friends"), *((w, "/m/" + x) for w, x in links)]:
        print(f"{what}: {a.web}/dev/login?" + urllib.parse.urlencode({"as": "시연-" + ME, "next": path}))


if __name__ == "__main__":
    main()
