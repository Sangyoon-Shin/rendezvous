"""공개 저장소(포트폴리오)용 사본을 만든다 — 커밋 기록 없이 지금 HEAD 상태만.

작업 저장소(SSAFY GitLab)에는 암호를 건 키 묶음(secrets.enc)이 있고, 작업 기록 문서가 자세하다.
공개 사본에서는 아래를 바꾼 뒤, 비밀값·개인정보·상용 API 값이 남았는지 검사한다.

- 뺀다: secrets.enc, 시안 사진(design-preview/ikseon.jpg, 사용자 선택 2026-12-04)
- 막는다: .gitignore 와 커밋 전 검사에 secrets.enc 추가, secrets.sh 의 "커밋" 안내를 "비공개 저장소에서만"으로
- 더한다: LICENSE (MIT, 2026-12-04 사용자 선택)
- 키 안내: README·CLAUDE.md 의 secrets.enc 안내를 공개 저장소용으로
- 실명: LICENSE 저작권자는 GitHub 아이디로, 문서 속 "MIT LICENSE(저작권자 실명)"은 "MIT LICENSE"로 (사용자 선택 2026-12-09)
- 교육과정 표식: GMS 를 이름 없이 "GMS (OpenAI 호환 API)"로, 기본 주소는 비우고 GMS_API_BASE_URL 로만 받는다
  (사용자 선택 2026-12-09). 주소가 비면 LLM 을 부르지 않는다.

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
          "tools/git/export_public.py",   # 이 스크립트는 작업 저장소용 (검사 문자열 목록이 들어 있음)
          "docs/AI-COMPETITION-PLAN.md"]  # 교육과정 경진대회 준비 문서 (2026-12-09)
LICENSE = """MIT License

Copyright (c) 2026 qkrcjsdlr10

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
REAL_NAME = "박천익"   # 공개 사본에 남기지 않는 실명 (2026-12-09 사용자 선택)
# 공개 사본에 남으면 안 되는 문자열 (이메일·작업 PC 이름·로컬 경로·내부 저장소·상용 API 표식).
# GitHub 아이디(저장소 주소)는 사용자가 공개하기로 한 것이라 넣지 않는다. 실명은 2026-12-09 부터 막는다.
FORBIDDEN = ["@gmail.com", "@naver.com", "1000ik", "bagcheon", "/Users/", "lab.ssafy", "aicoreproject",
             "Kakao Local 키워드 검색", REAL_NAME]
FORBIDDEN_ALLOWED_FILES: set[str] = set()
# 대소문자 없이 찾는 표식 (교육과정 이름, 2026-12-09 사용자 선택)
FORBIDDEN_CI = ["ssafy", "싸피"]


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
    readme = dst / "docs/DEVELOPMENT.md"
    text = readme.read_text(encoding="utf-8")
    start = text.index("**다른 PC로 옮길 때:**")
    end = text.index("```", text.index("```", start) + 3) + 3
    readme.write_text(text[:start] + "**여러 PC 사이에 키 옮기기:** `bash scripts/secrets.sh lock` 으로 세 파일을 암호를 건 "
                      "`secrets.enc` 하나로 묶고 다른 PC에서 `unlock` 으로 푼다. **비공개 저장소에서만** 쓰고, 이 공개 "
                      "저장소에는 올리지 않는다(`.gitignore`·커밋 전 검사가 막음)." + text[end:], encoding="utf-8")
    replace(readme, "- **코드:** [MIT](../LICENSE)가 있으면 그 조건을 따른다.", "- **코드:** [MIT License](../LICENSE).")
    replace(dst / "CLAUDE.md", "키가 바뀌면 `bash scripts/secrets.sh lock` 으로 `secrets.enc` 를 다시 만들어 커밋한다.",
            "공개 저장소에는 `secrets.enc` 가 없다. 키는 `.env.example` 을 복사해 직접 넣는다 (docs/DEVELOPMENT.md \"빠른 시작\").")
    (dst / "LICENSE").write_text(LICENSE, encoding="utf-8")

    strip_course_marks(dst)
    strip_real_name(dst)


def strip_real_name(dst: Path) -> None:
    """문서 속 \"MIT LICENSE(저작권자 실명)\" 표기를 뺀다. LICENSE 는 위 상수가 이미 GitHub 아이디."""
    pattern = re.compile(r"MIT LICENSE\((?:저작권자 )?" + REAL_NAME + r"\)")
    for p in dst.rglob("*.md"):
        if ".git" in p.parts:
            continue
        text = p.read_text(encoding="utf-8")
        new = pattern.sub("MIT LICENSE", text)
        if new != text:
            p.write_text(new, encoding="utf-8")


GMS_URL = "https://gms.ssafy.io/gmsapi/api.openai.com/v1"


def strip_course_marks(dst: Path) -> None:
    """교육과정 이름과 그 GMS 주소를 뺀다. 주소는 각자 GMS_API_BASE_URL 에 넣는다."""
    gms = dst / "backend/src/main/java/com/example/meetpoint/purpose/GmsProperties.java"
    replace(gms, " * SSAFY GMS (OpenAI 호환) 설정", " * GMS (OpenAI 호환 API) 설정")
    replace(gms, f'        if (baseUrl == null || baseUrl.isBlank()) {{\n            baseUrl = "{GMS_URL}";\n        }}\n', "")
    replace(gms, " * 키는 backend/.env 의 GMS_API_KEY 에서만 읽는다.\n",
            " * 키는 backend/.env 의 GMS_API_KEY 에서만 읽는다. 주소(GMS_API_BASE_URL)가 비면 LLM 을 부르지 않는다.\n")
    replace(gms, "return purposeEnabled && apiKey != null",
            "return purposeEnabled && baseUrl != null && !baseUrl.isBlank() && apiKey != null")
    test = dst / "backend/src/test/java/com/example/meetpoint/purpose/PurposeInterpreterTest.java"
    replace(test, 'assertThat(new GmsProperties("k", null, null, 0, true, 200).configured()).isTrue();',
            'assertThat(new GmsProperties("k", null, null, 0, true, 200).configured()).isFalse();   // 주소 없음\n'
            '        assertThat(new GmsProperties("k", "https://llm.example/v1", null, 0, true, 200).configured()).isTrue();')

    yml = dst / "backend/src/main/resources/application.yml"
    replace(yml, "    # SSAFY GMS (OpenAI 호환).", "    # GMS (OpenAI 호환 API).")
    replace(yml, "${GMS_API_BASE_URL:" + GMS_URL + "}", "${GMS_API_BASE_URL:}")

    env = dst / "backend/.env.example"
    replace(env, "# SSAFY GMS (AI 모델 API)", "# GMS (OpenAI 호환 AI 모델 API)")
    replace(env, f"GMS_API_BASE_URL={GMS_URL}\n", "GMS_API_BASE_URL=\n")

    probe = dst / "tools/phase0/gms_probe.py"
    replace(probe, '"""Phase 0: SSAFY GMS(AI 모델 API) 연결 확인.', '"""Phase 0: GMS(OpenAI 호환 AI 모델 API) 연결 확인.')
    replace(probe, "GMS_API_BASE_URL 이 비어 있으면 아래 '후보 주소'를 쓴다. 후보 주소는 공식 문서로 확인하지 못한 값이다.",
            "GMS_API_BASE_URL 이 비어 있으면 호출하지 않는다.")
    replace(probe, f'CANDIDATE_BASE = "{GMS_URL}"', 'CANDIDATE_BASE = ""')
    replace(probe, "    if not key:\n", "    if not key or not base:\n")
    replace(probe, "GMS_API_KEY 가 비어 있어 호출하지 않음", "GMS_API_KEY 또는 GMS_API_BASE_URL 이 비어 있어 호출하지 않음")

    for rel in ["docs/phase0/results/gms.json", "docs/phase0/results/history/gms-20261118-162528.json"]:
        replace(dst / rel, f'"baseUrl": "{GMS_URL}"', '"baseUrl": "(GMS_API_BASE_URL)"')
    replace(dst / "docs/phase0/README.md", "| SSAFY GMS (AI 모델 API) 연결 |", "| GMS (OpenAI 호환 AI 모델 API) 연결 |")
    replace(dst / "docs/tech-stack.md", "| SSAFY GMS (OpenAI 호환) |", "| GMS (OpenAI 호환 API) |")
    replace(dst / "docs/WORKLOG.md", "다른 프로젝트(SSAFY vue_ws)", "다른 Vue 프로젝트")
    replace(dst / "docs/PROGRESS.md", "작업 저장소는 여전히 SSAFY GitLab `origin`.", "작업 저장소는 별도 비공개 GitLab `origin`.")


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
            lower = text.lower()
            problems += [f"{rel}: '{w}' (대소문자 무관)" for w in FORBIDDEN_CI if w in lower]
        if any(w in rel.lower() for w in FORBIDDEN_CI):
            problems.append(f"{rel}: 파일 이름에 교육과정 표식")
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
