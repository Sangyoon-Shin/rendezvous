"""공공데이터포털(apis.data.go.kr) 호출 공통 처리.

- 인증키: backend/.env 의 DATA_GO_KR_SERVICE_KEY (인코딩·디코딩 형식 모두 허용, 명세서 13.2)
- 일일 한도 초과를 감지하면 QuotaExceeded 를 던진다. 호출한 쪽은 남은 작업을 다음 실행으로 미룬다.
  감지 신호: HTTP 429, 공통 오류 코드 22(LIMITED_NUMBER_OF_SERVICE_REQUESTS_EXCEEDS_ERROR)
"""
from __future__ import annotations

import json
import os
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
USER_AGENT = "meetpoint-pipeline/0.1"


class QuotaExceeded(Exception):
    pass


class ApiError(Exception):
    pass


def service_key() -> str:
    value = os.environ.get("DATA_GO_KR_SERVICE_KEY", "").strip()
    env_file = ROOT / "backend" / ".env"
    if not value and env_file.exists():
        for line in env_file.read_text(encoding="utf-8").splitlines():
            if line.startswith("DATA_GO_KR_SERVICE_KEY="):
                value = line.split("=", 1)[1].strip()
    if not value:
        raise SystemExit("DATA_GO_KR_SERVICE_KEY 가 비어 있음 (backend/.env)")
    return urllib.parse.unquote(value) if "%" in value else value


def _error_code(text: str) -> str | None:
    """XML·JSON 공통 오류 응답에서 returnReasonCode 를 꺼낸다."""
    for marker in ('"returnReasonCode"', "<returnReasonCode>"):
        if marker in text:
            tail = text.split(marker, 1)[1]
            digits = "".join(ch for ch in tail[:20] if ch.isdigit())
            return digits or None
    return None


def get_json(url: str, params: dict, timeout: float = 30.0, retries: int = 1) -> dict:
    query = urllib.parse.urlencode({"serviceKey": service_key(), **params})
    req = urllib.request.Request(f"{url}?{query}", headers={"User-Agent": USER_AGENT})
    for attempt in range(retries + 1):
        try:
            with urllib.request.urlopen(req, timeout=timeout) as resp:
                text = resp.read().decode("utf-8", errors="replace")
        except urllib.error.HTTPError as e:
            text = e.read().decode("utf-8", errors="replace")
            if e.code == 429 or _error_code(text) == "22":
                raise QuotaExceeded(f"HTTP {e.code}") from None
            if attempt < retries and e.code >= 500:
                time.sleep(3)
                continue
            raise ApiError(f"HTTP {e.code} {(_error_code(text) or text[:120])}") from None
        except (urllib.error.URLError, TimeoutError) as e:
            if attempt < retries:
                time.sleep(3)
                continue
            raise ApiError(f"{type(e).__name__}: {e}") from None
        code = _error_code(text)
        if code == "22":
            raise QuotaExceeded("resultCode 22")
        if code:
            raise ApiError(f"returnReasonCode {code}")
        try:
            return json.loads(text)
        except ValueError:
            raise ApiError(f"JSON 아님: {text[:120]}") from None
    raise ApiError("재시도 실패")


def items(body: dict) -> list[dict]:
    """data.go.kr 표준 응답(response.body.items.item)에서 항목 목록을 꺼낸다."""
    b = ((body or {}).get("response") or {}).get("body") or {}
    it = b.get("items") or {}
    it = it.get("item") if isinstance(it, dict) else it
    if isinstance(it, dict):
        return [it]
    return it or []


def result_code(body: dict) -> str | None:
    return (((body or {}).get("response") or {}).get("header") or {}).get("resultCode")
