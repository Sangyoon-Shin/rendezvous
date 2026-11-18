"""Phase 0 검증 스크립트 공통 모듈 (표준 라이브러리만 사용).

- 키는 OS 환경 변수 또는 backend/.env 에서 읽는다. 키 값은 출력·저장하지 않는다.
- 외부 제공자 응답 원문은 저장하지 않는다 (명세서 v2.2 17.4: 약관 확인 전 저장 금지).
  결과 파일에는 집계 지표와 응답 '필드 구조(키 이름)'만 남긴다.
"""
from __future__ import annotations

import json
import os
import statistics
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from dataclasses import dataclass
from datetime import datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
RESULTS_DIR = ROOT / "docs" / "phase0" / "results"
USER_AGENT = "meetpoint-phase0-probe/0.1"

# Windows 콘솔에서도 한글이 깨지지 않도록
for _stream in (sys.stdout, sys.stderr):  # 오류 메시지(stderr)도 한글이 깨지지 않게
    if hasattr(_stream, "reconfigure"):
        _stream.reconfigure(encoding="utf-8")


def load_env() -> dict[str, str]:
    """backend/.env 를 읽고 OS 환경 변수로 덮어쓴다 (OS 환경 변수 우선)."""
    values: dict[str, str] = {}
    env_file = ROOT / "backend" / ".env"
    if env_file.exists():
        for line in env_file.read_text(encoding="utf-8").splitlines():
            line = line.strip()
            if not line or line.startswith("#") or "=" not in line:
                continue
            key, _, value = line.partition("=")
            values[key.strip()] = value.strip()
    for key, value in os.environ.items():
        values[key] = value
    return values


def key_or_none(env: dict[str, str], name: str) -> str | None:
    value = env.get(name, "").strip()
    return value or None


def setting(env: dict[str, str], name: str, default: str) -> str:
    """URL·타임아웃 같은 비밀이 아닌 설정. 비어 있으면 기본값 (backend/.env.example 과 같은 값)."""
    return (env.get(name, "").strip() or default).rstrip("/")


def timeout_sec(env: dict[str, str]) -> float:
    return int(setting(env, "EXTERNAL_API_TIMEOUT_MS", "5000")) / 1000


@dataclass(frozen=True)
class Place:
    name: str
    lat: float
    lon: float
    kind: str  # COMMERCIAL | NATURE


# 표본 지점. 좌표는 지도에서 읽은 근사값(약 ±100m)이며 검증용 표본일 뿐 서비스 데이터가 아니다.
ORIGINS = [
    Place("부평역", 37.4895, 126.7245, "COMMERCIAL"),
    Place("수원역", 37.2659, 127.0000, "COMMERCIAL"),
    Place("서울역", 37.5547, 126.9707, "COMMERCIAL"),
    Place("강남역", 37.4979, 127.0276, "COMMERCIAL"),
    Place("홍대입구역", 37.5572, 126.9245, "COMMERCIAL"),
]
DESTINATIONS = [
    Place("구월동 로데오거리", 37.4486, 126.7020, "COMMERCIAL"),
    Place("홍대입구역", 37.5572, 126.9245, "COMMERCIAL"),
    Place("서울숲", 37.5444, 127.0374, "NATURE"),
    Place("올림픽공원", 37.5206, 127.1214, "NATURE"),
    Place("인천대공원", 37.4560, 126.7530, "NATURE"),
    Place("일산호수공원", 37.6565, 126.7675, "NATURE"),
]
SUBSTITUTE = Place("강남역", 37.4979, 127.0276, "COMMERCIAL")


def sample_pairs() -> list[tuple[Place, Place]]:
    """출발 5곳 × 도착 6곳 = 30쌍. 출발=도착이면 강남역으로 대체. 공원(NATURE) 도착 20쌍 포함."""
    pairs = []
    for o in ORIGINS:
        for d in DESTINATIONS:
            pairs.append((o, SUBSTITUTE if o.name == d.name else d))
    return pairs


def http_json(url: str, *, method: str = "GET", headers: dict | None = None, body: dict | None = None,
              timeout: float = 15.0) -> tuple[int, dict | None, float, str | None]:
    """(HTTP 상태, JSON 본문, 소요 ms, 오류 설명) 을 돌려준다. 예외를 삼키지 않고 오류 설명으로 남긴다."""
    data = json.dumps(body).encode("utf-8") if body is not None else None
    req = urllib.request.Request(url, data=data, method=method)
    req.add_header("User-Agent", USER_AGENT)
    req.add_header("Accept", "application/json")
    if data is not None:
        req.add_header("Content-Type", "application/json")
    for k, v in (headers or {}).items():
        req.add_header(k, v)
    start = time.perf_counter()
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            raw = resp.read()
            elapsed = (time.perf_counter() - start) * 1000
            return resp.status, _parse_json(raw), elapsed, None
    except urllib.error.HTTPError as e:
        elapsed = (time.perf_counter() - start) * 1000
        return e.code, _parse_json(e.read()), elapsed, f"HTTP {e.code}"
    except (urllib.error.URLError, TimeoutError) as e:
        elapsed = (time.perf_counter() - start) * 1000
        return 0, None, elapsed, f"{type(e).__name__}: {getattr(e, 'reason', e)}"


def _parse_json(raw: bytes) -> dict | None:
    try:
        return json.loads(raw.decode("utf-8"))
    except (ValueError, UnicodeDecodeError):
        return None


def key_structure(obj, depth: int = 0, max_depth: int = 6):
    """응답의 값은 버리고 키 이름과 타입만 남긴다 (필드 존재 확인용)."""
    if depth >= max_depth:
        return "…"
    if isinstance(obj, dict):
        return {k: key_structure(v, depth + 1, max_depth) for k, v in obj.items()}
    if isinstance(obj, list):
        return [key_structure(obj[0], depth + 1, max_depth)] if obj else []
    return type(obj).__name__


def percentile(values: list[float], p: float) -> float | None:
    if not values:
        return None
    if len(values) == 1:
        return values[0]
    return statistics.quantiles(values, n=100, method="inclusive")[int(p) - 1]


# 외부 제공자 데이터(쌍별 이동시간 등)는 약관 확인 전까지 저장소에 넣지 않는다 (명세서 17.4).
# 분석에 필요해 로컬에만 두는 값은 git 제외 폴더에 쓴다.
PRIVATE_DIR = ROOT / "data" / "private" / "phase0"


def _write(dir_: Path, name: str, payload: dict, now: datetime) -> Path:
    text = json.dumps({"generatedAt": now.isoformat(timespec="seconds"), **payload}, ensure_ascii=False, indent=2)
    history = dir_ / "history"
    history.mkdir(parents=True, exist_ok=True)
    (history / f"{name}-{now.strftime('%Y%m%d-%H%M%S')}.json").write_text(text, encoding="utf-8")
    path = dir_ / f"{name}.json"
    path.write_text(text, encoding="utf-8")
    return path


def write_result(name: str, payload: dict, private_payload: dict | None = None) -> Path:
    """공개 결과(집계·판정·필드 구조)는 docs/phase0/results/ 에, 외부 제공자 값이 담긴 상세는
    data/private/phase0/ (git 제외) 에 쓴다. 둘 다 실행마다 history/ 에 따로 남긴다
    (이전 결과가 덮어써져 사라지는 일 방지, 2026-11-18 두 번 발생)."""
    now = datetime.now()
    if private_payload is not None:
        _write(PRIVATE_DIR, name, private_payload, now)
    return _write(RESULTS_DIR, name, payload, now)
