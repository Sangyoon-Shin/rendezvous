"""데모 회원 프로필 사진 — 랑이 캐릭터 그림(frontend/public/avatars/rangi-*.png)을 데모 회원들 프로필에 넣는다 (12-21).

백엔드를 개발용 로그인으로 띄운 상태에서:

    python3 tools/dev/demo_avatars.py

데모-방장과 친구 데모 회원(demo_friends.py 의 7명)에게 캐릭터를 하나씩 돌려 가며 넣는다.
"""
import argparse
import sys
import urllib.request
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from demo_meeting import Member  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
CHARACTERS = ["berry", "mint", "lemon", "sky", "peach", "grape"]
PEOPLE = ["데모-방장", "데모-지영", "데모-민수", "데모-하은", "데모-서준", "데모-도윤", "데모-예린", "데모-준호"]


def upload(m, png):
    xsrf = [c.value for c in m.jar if c.name == "XSRF-TOKEN"]
    req = urllib.request.Request(m.base + "/api/me/avatar", data=png, method="PUT",
                                 headers={"Content-Type": "image/png", "X-XSRF-TOKEN": xsrf[0] if xsrf else ""})
    with m.op.open(req, timeout=30) as r:
        return r.status


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--base", default="http://localhost:8080")
    a = ap.parse_args()
    for i, name in enumerate(PEOPLE):
        key = CHARACTERS[i % len(CHARACTERS)]
        png = (ROOT / "frontend/public/avatars" / f"rangi-{key}.png").read_bytes()
        print(name, key, upload(Member(a.base, name), png))


if __name__ == "__main__":
    main()
