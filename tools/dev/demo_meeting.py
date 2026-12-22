"""데모 모임 만들기 — 여러 사람이 쓰는 흐름을 웹에서 직접 보기 위한 개발 도구 (W-9.6).

백엔드를 개발용 로그인으로 띄운 상태에서 (DEV_LOGIN_ENABLED=true) 실행한다:

    python3 tools/dev/demo_meeting.py --until confirmed

방장 1명 + 참여자 3명(모두 개발용 회원)이 모임을 만들고 원하는 단계까지 진행한 뒤,
사람마다 "그 사람으로 로그인해서 이 모임 열기" 링크를 찍는다. 창마다 다른 사람으로 보려면
일반 창 · 시크릿 창 · 다른 브라우저를 섞어 연다 (로그인은 브라우저 쿠키 단위).

단계 (--until)
  joined       모임 만들기 + 4명 참여 (출발지 · 후보 날짜 금 · 토)
  availability 4명이 가능 시간 입력 (토요일 저녁이 겹침)
  time         방장이 토요일 18:00 ~ 21:00 으로 시간 확정
  recommended  방장이 장소 추천 실행 (실제 카카오 경로를 부른다 — 하루 한도 안에서)
  voted        참여자들이 1위 후보에 투표
  confirmed    방장이 1위 후보로 장소 확정 (친구 순위 +1 확인용으로 --friends 와 함께)

--friends 를 주면 4명을 서로 친구로 맺는다 (친구 화면 · 순위 확인용).
개발용 회원은 이름이 "데모-" 로 시작한다. 지우려면 각자 MY 에서 탈퇴하거나 DB 에서 dev- 회원을 지운다.
"""
import argparse
import datetime
import http.cookiejar
import json
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

STAGES = ["joined", "availability", "time", "recommended", "voted", "confirmed"]
PEOPLE = [("데모-방장", "홍대입구"), ("데모-지영", "잠실"), ("데모-민수", "사당"), ("데모-하은", "여의도")]


class Member:
    def __init__(self, base, nickname):
        self.base = base
        self.nickname = nickname
        self.jar = http.cookiejar.CookieJar()
        self.op = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(self.jar))
        self.call("GET", "/api/health")
        st, body = self.call("POST", "/api/auth/dev-login", {"nickname": nickname})
        if st >= 400:
            sys.exit(f"개발용 로그인이 안 돼요 ({st}). 백엔드를 DEV_LOGIN_ENABLED=true 로 띄웠는지 확인해 주세요.")

    def call(self, method, path, body=None, headers=None):
        h = {"Content-Type": "application/json", **(headers or {})}
        xsrf = [c.value for c in self.jar if c.name == "XSRF-TOKEN"]
        if xsrf:
            h["X-XSRF-TOKEN"] = xsrf[0]
        req = urllib.request.Request(self.base + path, method=method, headers=h,
                                     data=None if body is None else json.dumps(body).encode())
        try:
            with self.op.open(req, timeout=120) as r:
                raw = r.read()
                return r.status, json.loads(raw) if raw else None
        except urllib.error.HTTPError as e:
            return e.code, e.read().decode(errors="replace")[:300]


def must(result, what):
    st, body = result
    if st >= 400:
        sys.exit(f"{what} 실패 ({st}): {body}")
    return body


def next_weekday(day, weekday):
    d = day + datetime.timedelta(days=2)
    while d.weekday() != weekday:
        d += datetime.timedelta(days=1)
    return d


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--base", default="http://localhost:8080", help="백엔드 주소")
    ap.add_argument("--web", default="http://localhost:5173", help="프론트 주소 (링크에 씀)")
    ap.add_argument("--until", choices=STAGES, default="time")
    ap.add_argument("--friends", action="store_true", help="4명을 서로 친구로 맺기")
    a = ap.parse_args()
    upto = STAGES.index(a.until)

    stations = must(Member(a.base, PEOPLE[0][0]).call("GET", "/api/prototype/stations"), "역 목록")
    # 역 이름에 괄호 부역명이 붙기도 한다 (예: 잠실(송파구청))
    sid = {}
    for s in stations:
        sid.setdefault(s["name"], s["id"])
        sid.setdefault(s["name"].split("(")[0], s["id"])
    people = [Member(a.base, n) for n, _ in PEOPLE]
    host = people[0]

    fri = next_weekday(datetime.date.today(), 4)
    sat = fri + datetime.timedelta(days=1)
    m = must(host.call("POST", "/api/meetings", {
        "subpurposeCode": "DINING_MEAL", "title": "데모 연말 저녁",
        "schedule": {"mode": "POLL", "candidateDates": [fri.isoformat(), sat.isoformat()]}}), "모임 만들기")
    share = m["shareToken"]
    print(f"모임 만듦: {a.web}/m/{share}")

    pids = {}
    for p, (_, station) in zip(people, PEOPLE):
        j = must(p.call("POST", f"/api/meetings/{share}/participants",
                        {"nickname": p.nickname.removeprefix("데모-"), "originStationId": sid[station], "maxTravelMinutes": 60, "shareRoute": True}),
                 f"{p.nickname} 참여")
        pids[p.nickname] = j["participant"]["id"]
    print("4명 참여 (홍대입구 · 잠실 · 사당 · 여의도)")

    if a.friends:
        codes = {p.nickname: must(p.call("GET", "/api/me/friends"), "친구 코드")["code"] for p in people}
        for i, p in enumerate(people):
            for q in people[i + 1:]:
                p.call("POST", "/api/me/friends/requests", {"code": codes[q.nickname]})
                q.call("POST", f"/api/me/friends/requests/{codes[p.nickname]}/accept", {})
        print("4명 서로 친구")

    if upto >= STAGES.index("availability"):
        evening = {"type": "RANGES", "ranges": [{"start": "18:00", "end": "24:00"}]}
        days = [{sat.isoformat(): evening, fri.isoformat(): {"type": "NONE"}},
                {sat.isoformat(): {"type": "ALL_DAY"}, fri.isoformat(): evening},
                {sat.isoformat(): evening, fri.isoformat(): evening},
                {sat.isoformat(): {"type": "RANGES", "ranges": [{"start": "17:00", "end": "22:00"}]}, fri.isoformat(): {"type": "NONE"}}]
        for p, d in zip(people, days):
            must(p.call("PUT", f"/api/participants/{pids[p.nickname]}/availability", {"days": d}), f"{p.nickname} 가능 시간")
        print(f"가능 시간 입력 ({sat:%m/%d} 토요일 18 ~ 22시가 모두 겹침)")

    if upto >= STAGES.index("time"):
        must(host.call("POST", f"/api/meetings/{share}/schedule/confirmation",
                       {"date": sat.isoformat(), "start": "18:00", "end": "21:00", "confirm": True}), "시간 확정")
        print(f"시간 확정: {sat:%m/%d} 18:00 ~ 21:00")

    job = None
    if upto >= STAGES.index("recommended"):
        job = must(host.call("POST", f"/api/meetings/{share}/recommendations", {}), "추천 실행")
        print("추천 실행 중", end="", flush=True)
        for _ in range(120):
            time.sleep(1)
            st, view = host.call("GET", f"/api/recommendations/{job['jobId']}", headers={"X-Share-Token": share})
            if st < 400 and view and view.get("status") in ("DONE", "FAILED"):
                job = view
                break
            print(".", end="", flush=True)
        print()
        if job.get("status") != "DONE" or not (job.get("result") or {}).get("recommendations"):
            sys.exit(f"추천 결과가 없어요: {job.get('status')} {job.get('error')}")
        top = job["result"]["recommendations"][0]
        print(f"추천 1위: {top['displayName']}")

    if upto >= STAGES.index("voted"):
        pick = {"recommendationId": job["jobId"], "stationGroupId": top["candidateAreaId"]}
        for p in people[1:]:
            must(p.call("POST", f"/api/meetings/{share}/vote", pick), f"{p.nickname} 투표")
        print(f"3명이 {top['displayName']} 에 투표")

    if upto >= STAGES.index("confirmed"):
        must(host.call("POST", f"/api/meetings/{share}/confirmation", pick), "장소 확정")
        print(f"장소 확정: {top['displayName']}")

    print("\n사람마다 열기 (창마다 다른 사람이면 일반 창 · 시크릿 창 · 다른 브라우저를 섞어 쓰세요)")
    for p in people:
        q = urllib.parse.urlencode({"as": p.nickname, "next": f"/m/{share}"})
        print(f"  {p.nickname:8} {a.web}/dev/login?{q}")


if __name__ == "__main__":
    main()
