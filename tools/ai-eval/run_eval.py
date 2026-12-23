"""랑데부 AI 평가 세트 실행 (W-6 목적 해석 · W-7 "더 하고 싶은 말").

실제 GMS 를 부르므로 크레딧이 든다. 자동 테스트에 넣지 않고 사람이 돌린다.
백엔드를 평가용 설정으로 띄운 뒤 실행한다 (README.md):

    python3 tools/ai-eval/run_eval.py --label before --runs 2 --log <백엔드 로그> --out <결과 폴더>

정답 여부 · 응답 시간 · 모델 호출 수(Tool 왕복 + 1) · 중복 Tool 호출 수를 사례별로 남기고 요약표를 만든다.
모델 호출 수 · 중복 수는 서버 로그 "ai run kind=… calls= dup=" 줄에서 읽는다 (입력 원문은 로그에 없음).
"""
import argparse
import datetime
import http.cookiejar
import json
import os
import re
import statistics
import sys
import time
import urllib.error
import urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
FIELDS = ["maxTravelMinutes", "maxTransfers", "clearMaxTransfers", "maxWalkingMinutes", "clearMaxWalkingMinutes", "preference"]
RUN_LINE = re.compile(r"ai run kind=(\w+) tools=\[([^\]]*)\] calls=(\d+) dup=(\d+) ms=(\d+) outcome=(\S+)")


class Api:
    def __init__(self, base, cookies=True):
        self.base = base
        self.jar = http.cookiejar.CookieJar()
        self.op = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(self.jar)) if cookies \
            else urllib.request.build_opener()

    def call(self, method, path, body=None, token=None):
        h = {"Content-Type": "application/json"}
        if token:
            h["Authorization"] = "Bearer " + token
        x = [c.value for c in self.jar if c.name == "XSRF-TOKEN"]
        if x:
            h["X-XSRF-TOKEN"] = x[0]
        req = urllib.request.Request(self.base + path, method=method, headers=h,
                                     data=None if body is None else json.dumps(body).encode())
        try:
            with self.op.open(req, timeout=90) as r:
                return r.status, json.loads(r.read() or b"null")
        except urllib.error.HTTPError as e:
            return e.code, e.read().decode(errors="replace")[:300]


class LogTail:
    """요청 하나가 끝난 뒤 새로 생긴 "ai run" 줄만 읽는다."""

    def __init__(self, path):
        self.path = path
        self.pos = os.path.getsize(path)

    def runs(self, kind):
        time.sleep(0.15)
        with open(self.path, encoding="utf-8", errors="replace") as f:
            f.seek(self.pos)
            text = f.read()
            self.pos = f.tell()
        out = []
        for m in RUN_LINE.finditer(text):
            if m.group(1) == kind:
                tools = [t.strip() for t in m.group(2).split(",") if t.strip()]
                out.append({"tools": tools, "calls": int(m.group(3)), "dup": int(m.group(4)),
                            "server_ms": int(m.group(5)), "outcome": m.group(6)})
        return out


def matches(expected, actual):
    return actual in expected if isinstance(expected, list) else actual == expected


def accepted(want, got):
    """W-6 accept 한 줄: 적힌 칸만 비교한다."""
    actual = {"purpose": got["purpose"], "theme": got["themeCode"], "keyword": got["keyword"]}
    return all(matches(v, actual[k]) for k, v in want.items())


# W-7.2: 평가 모임의 후보 날짜. 요일 토큰은 오늘+2일 이후 첫 그 요일 (실행 날짜와 관계없이 같은 모양)
WEEKDAY = {"MON": 0, "TUE": 1, "WED": 2, "THU": 3, "FRI": 4, "SAT": 5, "SUN": 6}
CANDIDATES = ("FRI", "SAT", "SUN", "WED")


def day_of(token, today=None):
    today = today or datetime.date.today()
    d = today + datetime.timedelta(days=2)
    while d.weekday() != WEEKDAY[token]:
        d += datetime.timedelta(days=1)
    return d.isoformat()


def time_view(availability):
    """patch.availability → {날짜: "ALL_DAY" | "NONE" | [[start, end], ...]}"""
    out = {}
    for d in availability or []:
        out[d["date"]] = [[r["start"], r["end"]] for r in d.get("ranges") or []] if d["type"] == "RANGES" else d["type"]
    return out


def judge_conditions(case, preview):
    if preview.get("source") != "AI":
        return False, "AI 를 쓰지 못함 (" + str(preview.get("source")) + ")"
    patch = preview["patch"]
    wrong = []
    want_days = {day_of(k): v for k, v in case["expect"].get("availability", {}).items()}
    got_days = time_view(patch.get("availability"))
    if got_days != want_days:
        wrong.append(f"가능 시간={got_days} (기대 {want_days})")
    for f in ("homeBy", "clearHomeBy"):
        actual = patch.get(f)
        if f in case["expect"]:
            if actual != case["expect"][f]:
                wrong.append(f"{f}={actual!r} (기대 {case['expect'][f]!r})")
        elif actual not in (None, False):
            wrong.append(f"{f}={actual!r} (기대 없음)")
    for f in FIELDS:
        actual = patch.get(f)
        if f in case["expect"]:
            if not matches(case["expect"][f], actual):
                wrong.append(f"{f}={actual!r} (기대 {case['expect'][f]!r})")
        elif actual not in (None, False):
            wrong.append(f"{f}={actual!r} (기대 없음)")
    if "suggest" in case or True:
        want = sorted(tuple(s) for s in case.get("suggest", []))
        got = sorted((s["kind"], s["label"]) for s in preview["suggestions"])
        if got != want:
            wrong.append(f"제안={got} (기대 {want})")
    if "notApplied" in case and bool(preview["notApplied"]) != case["notApplied"]:
        wrong.append(f"반영 못한 말 {'있음' if preview['notApplied'] else '없음'} (기대 {'있음' if case['notApplied'] else '없음'})")
    return not wrong, "; ".join(wrong)


def setup_meeting(base, profiles):
    """평가 모임 두 개: poll(참여자와 함께 정하기, 후보 금 · 토 · 일 · 수) · host(방장이 토요일 18~21시로 정함, W-7.2)."""
    host = Api(base)
    host.call("GET", "/api/health")
    host.call("POST", "/api/auth/dev-login", {"nickname": "eval-방장"})
    schedules = {
        "poll": {"mode": "POLL", "candidateDates": sorted(day_of(t) for t in CANDIDATES)},
        "host": {"mode": "HOST", "time": {"date": day_of("SAT"), "start": "18:00", "end": "21:00"}},
    }
    shares = {}
    for kind, schedule in schedules.items():
        st, m = host.call("POST", "/api/meetings", {"subpurposeCode": "CAFE_TALK", "title": "AI 평가 " + kind,
                                                    "schedule": schedule})
        if st != 201 and st != 200:
            sys.exit(f"모임을 만들지 못했어요: {st} {m}")
        shares[kind] = m["shareToken"]
    people = {}
    for name, p in profiles.items():
        guest = Api(base, cookies=False)
        share = shares[p.get("_meeting", "poll")]
        body = {"nickname": "eval-" + name, "originStationId": "G0625", **{k: v for k, v in p.items() if not k.startswith("_")}}
        st, j = guest.call("POST", f"/api/meetings/{share}/participants", body)
        if st not in (200, 201):
            sys.exit(f"참여자를 만들지 못했어요: {st} {j}")
        pid, tok = j["participant"]["id"], j["participantToken"]
        if "_availability" in p:
            days = {day_of(k): v for k, v in p["_availability"].items()}
            st, j = guest.call("PUT", f"/api/participants/{pid}/availability", {"days": days}, tok)
            if st != 200:
                sys.exit(f"가능 시간을 넣지 못했어요: {st} {j}")
        if "_homeBy" in p:
            st, j = guest.call("PUT", f"/api/participants/{pid}/home-by", {"homeBy": p["_homeBy"]}, tok)
            if st != 200:
                sys.exit(f"귀가 마감을 넣지 못했어요: {st} {j}")
        people[name] = (guest, pid, tok)
    return host, list(shares.values()), people


def run_conditions(base, tail, runs, only):
    spec = json.load(open(os.path.join(HERE, "cases_conditions.json"), encoding="utf-8"))
    host, shares, people = setup_meeting(base, spec["profiles"])
    rows = []
    for case in spec["cases"]:
        if only and case["id"] not in only:
            continue
        guest, pid, tok = people[case.get("profile", "default")]
        for r in range(runs):
            t0 = time.perf_counter()
            st, p = guest.call("POST", f"/api/participants/{pid}/conditions/preview", {"text": case["text"]}, tok)
            ms = round((time.perf_counter() - t0) * 1000)
            logs = tail.runs("conditions")
            info = logs[-1] if logs else {"tools": [], "calls": 0, "dup": 0, "server_ms": None, "outcome": "none"}
            ok, why = judge_conditions(case, p) if st == 200 else (False, f"HTTP {st}: {p}")
            rows.append({"suite": "conditions", "id": case["id"], "group": case["group"], "text": case["text"], "run": r + 1,
                         "ok": ok, "why": why, "ms": ms, **info})
            mark = "O" if ok else "X"
            print(f"  [{mark}] {case['id']} #{r + 1} {ms:>5}ms calls={info['calls']} dup={info['dup']} {info['tools']}"
                  + ("" if ok else "  ← " + why), flush=True)
    for share in shares:
        host.call("DELETE", f"/api/meetings/{share}")
    return rows


def run_purpose(base, tail, runs, only):
    spec = json.load(open(os.path.join(HERE, "cases_purpose.json"), encoding="utf-8"))
    api = Api(base, cookies=False)
    rows = []
    for case in spec["cases"]:
        if only and case["id"] not in only:
            continue
        for r in range(runs):
            t0 = time.perf_counter()
            st, p = api.call("POST", "/api/prototype/purposes/interpret", {"text": case["text"], "selected": "SOCIAL_GENERAL"})
            ms = round((time.perf_counter() - t0) * 1000)
            logs = tail.runs("purpose")
            info = logs[-1] if logs else {"tools": [], "calls": 0, "dup": 0, "server_ms": None, "outcome": "none"}
            if st != 200:
                ok, why, source = False, f"HTTP {st}: {p}", None
            else:
                source = p["source"]
                if "accept" in case:
                    ok = any(accepted(a, p) for a in case["accept"])
                    want = case["accept"]
                else:
                    ok = matches(case["purpose"], p["purpose"])
                    want = case["purpose"]
                why = "" if ok else f"purpose={p['purpose']} theme={p['themeCode']} keyword={p['keyword']} source={source} (기대 {want})"
            rows.append({"suite": "purpose", "id": case["id"], "group": "목적 해석", "text": case["text"], "run": r + 1,
                         "ok": ok, "why": why, "ms": ms, "source": source, **info})
            mark = "O" if ok else "X"
            print(f"  [{mark}] {case['id']} #{r + 1} {ms:>5}ms source={source} calls={info['calls']} dup={info['dup']}"
                  + ("" if ok else "  ← " + why), flush=True)
    return rows


def pct(values, q):
    if not values:
        return None
    s = sorted(values)
    return s[min(len(s) - 1, int(round(q * (len(s) - 1))))]


def summarize(rows):
    out = {}
    for suite in ("conditions", "purpose"):
        rs = [r for r in rows if r["suite"] == suite]
        ai = [r for r in rs if r["calls"] > 0]
        if not rs:
            continue
        cases = sorted({r["id"] for r in rs})
        stable = [c for c in cases if all(r["ok"] for r in rs if r["id"] == c)]
        out[suite] = {
            "runs": len(rs), "ai_runs": len(ai), "accuracy": round(sum(r["ok"] for r in rs) / len(rs), 3),
            "ai_accuracy": round(sum(r["ok"] for r in ai) / len(ai), 3) if ai else None,
            "cases": len(cases), "cases_all_runs_ok": len(stable),
            "ms_avg": round(statistics.mean(r["ms"] for r in ai)) if ai else None,
            "ms_p50": pct([r["ms"] for r in ai], 0.5), "ms_p90": pct([r["ms"] for r in ai], 0.9),
            "ms_max": max((r["ms"] for r in ai), default=None),
            "calls_avg": round(statistics.mean(r["calls"] for r in ai), 2) if ai else None,
            "calls_total": sum(r["calls"] for r in ai),
            "dup_total": sum(r["dup"] for r in ai), "dup_runs": sum(1 for r in ai if r["dup"] > 0),
            "tool_calls_avg": round(statistics.mean(len(r["tools"]) for r in ai), 2) if ai else None,
            "failed": [f"{r['id']}#{r['run']}: {r['why']}" for r in rs if not r["ok"]],
        }
    return out


def write_md(path, label, meta, summary, rows):
    lines = [f"# AI 평가 결과 — {label}", "", f"- 실행: {meta['started']} · 반복 {meta['runs']}회 · 커밋 {meta['commit']}", ""]
    names = {"conditions": "W-7 더 하고 싶은 말", "purpose": "W-6 목적 해석"}
    lines += ["| 항목 | " + " | ".join(names[s] for s in summary) + " |", "| --- |" + " --- |" * len(summary)]
    keys = [("정답률", "accuracy"), ("AI 가 푼 것의 정답률", "ai_accuracy"), ("모든 반복 정답인 사례", "cases_all_runs_ok"), ("AI 실행 수", "ai_runs"),
            ("평균 응답(ms)", "ms_avg"), ("p50(ms)", "ms_p50"), ("p90(ms)", "ms_p90"), ("최대(ms)", "ms_max"),
            ("평균 모델 호출", "calls_avg"), ("모델 호출 합계", "calls_total"), ("평균 Tool 호출", "tool_calls_avg"),
            ("중복 Tool 호출 합계", "dup_total"), ("중복이 생긴 실행", "dup_runs")]
    for title, k in keys:
        vals = []
        for s in summary.values():
            v = s[k]
            if k in ("accuracy", "ai_accuracy"):
                v = f"{v * 100:.1f}%"
            elif k == "cases_all_runs_ok":
                v = f"{v}/{s['cases']}"
            vals.append(str(v))
        lines.append(f"| {title} | " + " | ".join(vals) + " |")
    lines += ["", "## 틀린 것", ""]
    for s, v in summary.items():
        for f in v["failed"]:
            lines.append(f"- [{names[s]}] {f}")
    if not any(v["failed"] for v in summary.values()):
        lines.append("- 없음")
    lines += ["", "## 사례별", "", "| 사례 | 반복 | 정답 | ms | 모델 호출 | 중복 | Tool |", "| --- | --- | --- | --- | --- | --- | --- |"]
    for r in rows:
        lines.append(f"| {r['id']} {r['text']} | {r['run']} | {'O' if r['ok'] else 'X'} | {r['ms']} | {r['calls']} | {r['dup']} | {', '.join(r['tools'])} |")
    open(path, "w", encoding="utf-8").write("\n".join(lines) + "\n")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--label", required=True)
    ap.add_argument("--base", default="http://localhost:8080")
    ap.add_argument("--log", required=True, help="백엔드 로그 파일 (ai run 줄을 읽음)")
    ap.add_argument("--out", required=True, help="결과를 쓸 폴더")
    ap.add_argument("--runs", type=int, default=2)
    ap.add_argument("--suite", choices=["all", "conditions", "purpose"], default="all")
    ap.add_argument("--only", nargs="*", help="사례 id 만")
    a = ap.parse_args()
    os.makedirs(a.out, exist_ok=True)
    tail = LogTail(a.log)
    commit = os.popen("git -C " + HERE + " rev-parse --short HEAD").read().strip()
    meta = {"label": a.label, "started": time.strftime("%Y-%m-%d %H:%M"), "runs": a.runs, "commit": commit}
    rows = []
    if a.suite in ("all", "conditions"):
        print("W-7 더 하고 싶은 말")
        rows += run_conditions(a.base, tail, a.runs, a.only)
    if a.suite in ("all", "purpose"):
        print("W-6 목적 해석")
        rows += run_purpose(a.base, tail, a.runs, a.only)
    summary = summarize(rows)
    json.dump({"meta": meta, "summary": summary, "rows": rows},
              open(os.path.join(a.out, f"{a.label}.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    write_md(os.path.join(a.out, f"{a.label}.md"), a.label, meta, summary, rows)
    print(json.dumps(summary, ensure_ascii=False, indent=1))


if __name__ == "__main__":
    main()
