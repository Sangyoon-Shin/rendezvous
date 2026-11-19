"""커밋 직전에 실제 비밀값(API 키·비밀번호)이 스테이징된 내용에 들어갔는지 검사한다.

동작:
  1. 로컬 비밀 파일(backend/.env, .env, frontend/.env.local)에서 이름에 KEY·PASSWORD·SECRET·TOKEN 이
     들어간 변수의 값(8자 이상)을 모은다. (값은 화면에 출력하지 않는다)
  2. `git diff --cached` 로 이번 커밋에 추가되는 줄을 읽어 그 값이 들어 있는지 찾는다.
     공공데이터포털 키처럼 %인코딩된 형태와 디코딩된 형태를 모두 검사한다.
  3. 비밀 파일 자체가 스테이징됐는지도 검사한다.
발견하면 파일 이름과 변수 이름만 알려 주고 종료 코드 1 로 커밋을 막는다.

사용: .githooks/pre-commit 에서 호출 (설치: git config core.hooksPath .githooks)
"""
from __future__ import annotations

import re
import subprocess
import sys
import urllib.parse
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SECRET_FILES = ["backend/.env", ".env", "frontend/.env.local"]
SECRET_NAME = re.compile(r"KEY|PASSWORD|SECRET|TOKEN")
MIN_LEN = 8

for _stream in (sys.stdout, sys.stderr):
    if hasattr(_stream, "reconfigure"):
        _stream.reconfigure(encoding="utf-8")


def load_secrets() -> list[tuple[str, str]]:
    found: list[tuple[str, str]] = []
    for rel in SECRET_FILES:
        path = ROOT / rel
        if not path.exists():
            continue
        for line in path.read_text(encoding="utf-8", errors="ignore").splitlines():
            m = re.match(r"^\s*([A-Za-z0-9_]+)\s*=\s*(.+?)\s*$", line)
            if not m or not SECRET_NAME.search(m.group(1)) or len(m.group(2)) < MIN_LEN:
                continue
            value = m.group(2)
            for variant in {value, urllib.parse.unquote(value), urllib.parse.quote(value, safe="")}:
                if len(variant) >= MIN_LEN:
                    found.append((m.group(1), variant))
    return found


def staged_added_lines() -> dict[str, list[str]]:
    diff = subprocess.run(["git", "diff", "--cached", "-U0", "--no-color"], cwd=ROOT, capture_output=True,
                          text=True, encoding="utf-8", errors="replace").stdout
    added: dict[str, list[str]] = {}
    current = None
    for line in diff.splitlines():
        if line.startswith("+++ "):
            current = line[6:] if line.startswith("+++ b/") else None
        elif current and line.startswith("+") and not line.startswith("+++"):
            added.setdefault(current, []).append(line[1:])
    return added


def main() -> int:
    staged_names = subprocess.run(["git", "diff", "--cached", "--name-only"], cwd=ROOT, capture_output=True,
                                  text=True, encoding="utf-8").stdout.split()
    problems: list[str] = []
    for name in staged_names:
        if name in SECRET_FILES:
            problems.append(f"{name}: 비밀값 파일 자체가 스테이징됨")

    secrets = load_secrets()
    for path, lines in staged_added_lines().items():
        text = "\n".join(lines)
        hit = sorted({var for var, value in secrets if value in text})
        if hit:
            problems.append(f"{path}: {', '.join(hit)} 의 실제 값이 들어 있음")

    if problems:
        print("✋ 커밋 중단: 비밀값이 포함돼 있습니다.", file=sys.stderr)
        for p in problems:
            print(f"   - {p}", file=sys.stderr)
        print("   키는 backend/.env 에만 두고 .env.example 등에는 비워 두세요.", file=sys.stderr)
        print("   (스테이징 해제: git restore --staged <파일>)", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
