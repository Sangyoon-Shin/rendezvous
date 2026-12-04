"""공개 저장소(포트폴리오)용 사본을 만든다 — 커밋 기록 없이 지금 HEAD 상태만.

작업 저장소(SSAFY GitLab)에는 암호를 건 키 묶음(secrets.enc)이 있고, 작업 기록 문서가 자세하다.
공개 사본에서는 아래를 바꾼 뒤, 비밀값·개인정보·상용 API 값이 남았는지 검사한다.

- 뺀다: secrets.enc, 시안 사진(design-preview/ikseon.jpg, 사용자 선택 2026-12-04)
- 막는다: .gitignore 와 커밋 전 검사에 secrets.enc 추가, secrets.sh 의 "커밋" 안내를 "비공개 저장소에서만"으로
- 더한다: LICENSE (MIT, 2026-12-04 사용자 선택)
- 키 안내: README·CLAUDE.md 의 secrets.enc 안내를 공개 저장소용으로

실행:  python3 tools/git/export_public.py ../meetpoint-public
       대상 폴더에 .git 이 있으면 그대로 두고 파일만 바꾼다 (커밋·push 는 사람이 확인 후).
"""
from __future__ import annotations

import io
import re
import shutil
import subprocess
import sys
import tarfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
REMOVE = ["secrets.enc", "frontend/src/design-preview/ikseon.jpg",
          "tools/git/export_public.py"]   # 이 스크립트는 작업 저장소용 (검사 문자열 목록이 들어 있음)
LICENSE = """MIT License

Copyright (c) 2026 박천익

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.

---
Data in data/build/ is derived from Korean public data (data.go.kr) and
OpenStreetMap (© OpenStreetMap contributors, ODbL 1.0). See data/README.md for
the source and terms of each file. This license covers the code only.
"""
# 공개 사본에 남으면 안 되는 문자열 (이메일·작업 PC 이름·로컬 경로·내부 저장소·상용 API 표식).
# GitHub 아이디(저장소 주소)와 LICENSE 저작권자 이름은 사용자가 공개하기로 한 것이라 넣지 않는다.
FORBIDDEN = ["@gmail.com", "@naver.com", "1000ik", "bagcheon", "/Users/", "lab.ssafy", "aicoreproject",
             "Kakao Local 키워드 검색"]
FORBIDDEN_ALLOWED_FILES: set[str] = set()


def replace(path: Path, old: str, new: str) -> None:
    text = path.read_text(encoding="utf-8")
    if old not in text:
        raise SystemExit(f"바꿀 문장을 못 찾음: {path} — {old[:40]}…  (원본이 바뀌었으면 이 스크립트도 고친다)")
    path.write_text(text.replace(old, new, 1), encoding="utf-8")


def export(dst: Path) -> None:
    dst.mkdir(parents=True, exist_ok=True)
    for child in dst.iterdir():   # .git 만 남기고 비운다
        if child.name == ".git":
            continue
        shutil.rmtree(child) if child.is_dir() else child.unlink()
    archive = subprocess.run(["git", "archive", "HEAD"], cwd=ROOT, capture_output=True, check=True).stdout
    with tarfile.open(fileobj=io.BytesIO(archive)) as tar:
        tar.extractall(dst, filter="data")
    for rel in REMOVE:
        (dst / rel).unlink(missing_ok=True)

    # 시안 사진 자리
    dp = dst / "frontend/src/design-preview/DesignPreview.vue"
    replace(dp, "import photo from './ikseon.jpg'\n", "")
    text = dp.read_text(encoding="utf-8")
    start = text.index('          <figure class="guide-photo">')
    end = text.index("</figure>", start) + len("</figure>\n")
    dp.write_text(text[:start] + text[end:], encoding="utf-8")

    # secrets.enc 를 실수로 올리지 않게
    gi = dst / ".gitignore"
    gi.write_text(gi.read_text(encoding="utf-8").rstrip("\n")
                  + "\n\n# 공개 저장소: 암호를 건 키 묶음도 올리지 않는다 (scripts/secrets.sh)\nsecrets.enc\n",
                  encoding="utf-8")
    replace(dst / "tools/git/check_secrets.py", 'SECRET_FILES = ["backend/.env", ".env", "frontend/.env.local"]\n',
            'SECRET_FILES = ["backend/.env", ".env", "frontend/.env.local"]\n'
            'BLOCKED_FILES = ["secrets.enc"]   # 공개 저장소: 암호를 건 키 묶음도 커밋하지 않는다\n')
    replace(dst / "tools/git/check_secrets.py", "        if name in SECRET_FILES:\n",
            "        if name in SECRET_FILES or name in BLOCKED_FILES:\n")
    replace(dst / "scripts/secrets.sh", '(이제 git add $OUT 후 커밋)"', '(비공개 저장소에서만 커밋. 공개 저장소에는 올리지 않음)"')
    replace(dst / "scripts/secrets.sh", "#   잠그기 (키를 바꾼 뒤):  bash scripts/secrets.sh lock     → secrets.enc 를 커밋",
            "#   잠그기 (키를 바꾼 뒤):  bash scripts/secrets.sh lock     → secrets.enc 는 비공개 저장소에서만 커밋")

    # 키 안내
    readme = dst / "README.md"
    text = readme.read_text(encoding="utf-8")
    start = text.index("**다른 PC로 옮길 때:**")
    end = text.index("```", text.index("```", start) + 3) + 3
    readme.write_text(text[:start] + "**여러 PC 사이에 키 옮기기:** `bash scripts/secrets.sh lock` 으로 세 파일을 암호를 건 "
                      "`secrets.enc` 하나로 묶고 다른 PC에서 `unlock` 으로 푼다. **비공개 저장소에서만** 쓰고, 이 공개 "
                      "저장소에는 올리지 않는다(`.gitignore`·커밋 전 검사가 막음)." + text[end:], encoding="utf-8")
    replace(readme, "- **코드:** [MIT](LICENSE)가 있으면 그 조건을 따른다.", "- **코드:** [MIT License](LICENSE).")
    replace(dst / "CLAUDE.md", "키가 바뀌면 `bash scripts/secrets.sh lock` 으로 `secrets.enc` 를 다시 만들어 커밋한다.",
            "공개 저장소에는 `secrets.enc` 가 없다. 키는 `.env.example` 을 복사해 직접 넣는다 (README \"빠른 시작\").")
    (dst / "LICENSE").write_text(LICENSE, encoding="utf-8")


def scan(dst: Path) -> list[str]:
    """비밀값·개인정보·상용 API 표식 검사. 비밀값은 이 PC 의 .env 값으로 찾는다 (값은 출력하지 않음)."""
    values = {}
    for rel in ["backend/.env", ".env", "frontend/.env.local"]:
        f = ROOT / rel
        if not f.exists():
            continue
        for line in f.read_text(encoding="utf-8").splitlines():
            m = re.match(r"\s*([A-Z0-9_]+)\s*=\s*(.*)$", line)
            if m and re.search(r"KEY|SECRET|TOKEN|PASSWORD", m.group(1)):
                v = m.group(2).strip().strip("'\"")
                if len(v) >= 6 and v != "change-me":
                    values[m.group(1)] = v
    problems = []
    for p in dst.rglob("*"):
        if ".git" in p.parts or not p.is_file():
            continue
        rel = p.relative_to(dst).as_posix()
        if rel in REMOVE or rel.endswith("/.env") or rel == ".env" or rel.endswith(".env.local"):
            problems.append(f"{rel}: 있으면 안 되는 파일")
        text = p.read_bytes().decode("utf-8", "ignore")
        problems += [f"{rel}: {k} 실제 값" for k, v in values.items() if v in text]
        if rel not in FORBIDDEN_ALLOWED_FILES:
            problems += [f"{rel}: '{w}'" for w in FORBIDDEN if w in text]
    return problems


def main() -> int:
    if len(sys.argv) != 2:
        print(__doc__)
        return 2
    dst = Path(sys.argv[1]).resolve()
    if dst == ROOT or ROOT in dst.parents:
        raise SystemExit("대상은 작업 저장소 밖이어야 한다")
    export(dst)
    problems = scan(dst)
    count = sum(1 for p in dst.rglob("*") if p.is_file() and ".git" not in p.parts)
    print(f"공개 사본: {dst} (파일 {count}개)")
    if problems:
        print("검사 실패:")
        for p in problems:
            print("  -", p)
        return 1
    print("검사 통과: 비밀값·개인정보·카카오 표식 없음")
    return 0


if __name__ == "__main__":
    sys.exit(main())
