"""Phase 0: SSAFY GMS(AI 모델 API) 연결 확인.

1) 모델 목록 조회 (토큰 소모 없음)  2) 아주 짧은 chat 요청 1회.
키는 GMS_API_KEY (backend/.env 또는 OS 환경 변수), 주소는 GMS_API_BASE_URL.
GMS_API_BASE_URL 이 비어 있으면 아래 '후보 주소'를 쓴다. 후보 주소는 공식 문서로 확인하지 못한 값이다.

사용법:  python tools/phase0/gms_probe.py [--model 모델명]
키·응답 원문은 저장하지 않고, 상태 코드와 모델 이름 목록만 기록한다.
"""
from __future__ import annotations

import argparse

from common import http_json, key_or_none, load_env, setting, write_result

CANDIDATE_BASE = "https://gms.ssafy.io/gmsapi/api.openai.com/v1"


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--model", default=None, help="chat 테스트 모델 (기본: 목록에서 mini/nano 계열 자동 선택)")
    args = ap.parse_args()

    env = load_env()
    key = key_or_none(env, "GMS_API_KEY")
    base = setting(env, "GMS_API_BASE_URL", CANDIDATE_BASE)
    if not key:
        print("[gms] NOT_CONFIGURED: GMS_API_KEY 가 비어 있어 호출하지 않음")
        write_result("gms", {"status": "NOT_CONFIGURED", "baseUrl": base})
        return

    auth = {"Authorization": f"Bearer {key}"}
    status, body, ms, err = http_json(f"{base}/models", headers=auth, timeout=20)
    models = sorted(m.get("id") for m in (body or {}).get("data", []) if isinstance(m, dict)) if status == 200 else []
    print(f"[gms] GET /models -> HTTP {status} ({ms:.0f} ms) {err or ''} 모델 {len(models)}개")
    if status != 200 and isinstance(body, dict):
        print(f"[gms] 오류 응답 키: {sorted(body.keys())}, message: {str(body.get('error') or body.get('message'))[:200]}")

    model = args.model or next((m for m in models if "mini" in m or "nano" in m), models[0] if models else "gpt-4o-mini")
    payload = {"model": model, "messages": [{"role": "user", "content": "OK 라고만 답해"}], "max_tokens": 5}
    c_status, c_body, c_ms, c_err = http_json(f"{base}/chat/completions", method="POST", headers=auth,
                                              body=payload, timeout=30)
    reply = None
    if c_status == 200:
        reply = (((c_body or {}).get("choices") or [{}])[0].get("message") or {}).get("content")
    print(f"[gms] POST /chat/completions model={model} -> HTTP {c_status} ({c_ms:.0f} ms) {c_err or ''} 응답={reply!r}")
    if c_status != 200 and isinstance(c_body, dict):
        print(f"[gms] 오류: {str(c_body.get('error') or c_body.get('message'))[:300]}")

    path = write_result("gms", {
        "status": "OK" if c_status == 200 else "ERROR", "baseUrl": base,
        "baseUrlSource": "env" if env.get("GMS_API_BASE_URL", "").strip() else "candidate(unverified)",
        "models": {"http": status, "count": len(models), "ids": models},
        "chat": {"http": c_status, "model": model, "latencyMs": round(c_ms), "replied": reply is not None},
    })
    print(f"[gms] 결과: {path.relative_to(path.parents[3])}")


if __name__ == "__main__":
    main()
