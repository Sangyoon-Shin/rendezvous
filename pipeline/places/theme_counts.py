"""직접 입력 목적의 업종(테마)별 역 주변 가게 수 (D-40).

입력
  - backend/src/main/resources/purpose/custom-purposes.json   (테마 사전, 백엔드와 같은 파일)
  - data/build/station_metrics.json                           (역 상권 중심 D-36, 범위)
  - data/raw/소상공인시장진흥공단_상가(상권)정보_*.csv           (공공 상가정보)
출력
  - data/build/theme_counts.json   역별 {테마: 반경 500m 가게 수, 수도권 역 중 백분위}

조용한 곳 테마 (D-48, 예: 소개팅·데이트): 사전에 noisySmall(술집·노래방·PC방 같은 시끄러운 업종)이 있으면
  - noisyPct: 반경 500m 안 (테마 가게 + 시끄러운 가게) 중 시끄러운 가게 비율 (%)
  - pct: 가게 수가 아니라 조용함 점수 = 테마 가게 수 × (1 − 시끄러운 비율)^{NOISE_POWER} 의 백분위
    (가게가 많아도 유흥가면 내려가고, 가게가 적당하고 조용하면 올라간다) [가설]

적재: python -m pipeline.db.load_stage1 이 station_area_metric 에 theme_<code>_500m / theme_<code>_pct 로 넣는다.
실행 (프로젝트 루트):  python -m pipeline.places.theme_counts
"""
from __future__ import annotations

import csv
import json
from datetime import datetime
from pathlib import Path

from pipeline.places import station_metrics as sm

ROOT = Path(__file__).resolve().parents[2]
DICTIONARY = ROOT / "backend" / "src" / "main" / "resources" / "purpose" / "custom-purposes.json"
OUT = ROOT / "data" / "build" / "theme_counts.json"
NOISE_POWER = 2
NOISE = "~noise"   # 시끄러운 가게를 세는 내부 코드 꼬리표: "<테마>~noise"


def load_themes(path: Path = DICTIONARY) -> dict[str, set[str]]:
    """공공 분류로 셀 수 있는 테마만: 코드 → 소분류명 집합."""
    d = json.loads(path.read_text(encoding="utf-8"))
    return {t["code"]: set(t["small"]) for t in d["themes"] if t.get("storeBasis") and t["small"]}


def load_noise(path: Path = DICTIONARY) -> dict[str, set[str]]:
    """조용한 곳 테마: 코드 → 시끄러운 업종 소분류명 집합 (D-48)."""
    d = json.loads(path.read_text(encoding="utf-8"))
    return {t["code"]: set(t["noisySmall"]) for t in d["themes"]
            if t.get("storeBasis") and t["small"] and t.get("noisySmall")}


def theme_of_small(themes: dict[str, set[str]]) -> dict[str, list[str]]:
    """소분류 → 테마 코드 목록 (한 소분류가 둘 이상 테마에 들어갈 수 있다, 예: 일식 회/초밥)."""
    out: dict[str, list[str]] = {}
    for code, smalls in themes.items():
        for s in smalls:
            out.setdefault(s, []).append(code)
    return out


def load_theme_stores(by_small: dict[str, list[str]]) -> list[tuple[float, float, list[str]]]:
    stores = []
    for f in sm.store_files():
        with open(f, encoding="utf-8-sig", newline="") as fh:
            for row in csv.DictReader(fh):
                codes = by_small.get(row["상권업종소분류명"].strip())
                if not codes:
                    continue
                try:
                    lat, lon = float(row["위도"]), float(row["경도"])
                except ValueError:
                    continue
                stores.append((lat, lon, codes))
    return stores


def count(stations: list[dict], stores: list[tuple[float, float, list[str]]], codes: list[str],
          noisy: list[str] = ()) -> dict:
    """역별 상권 중심(없으면 역) 반경 500m 안 테마별 가게 수와 수도권 역 중 백분위.

    noisy 의 테마는 stores 에 "<테마>~noise" 로 시끄러운 가게도 들어 있고, 백분위를 조용함 점수로 매긴다."""
    codes = list(codes) + [c + NOISE for c in noisy]
    index = sm.GridIndex()
    for lat, lon, cs in stores:
        index.add(*sm.to_xy(lat, lon), cs)
    counts = {}
    for st in stations:
        c = st.get("areaCenter") or {"lat": st["lat"], "lon": st["lon"]}
        x, y = sm.to_xy(c["lat"], c["lon"])
        n = dict.fromkeys(codes, 0)
        for cs, _ in index.within(x, y, sm.AREA_M):
            for code in cs:
                n[code] += 1
        counts[st["groupId"]] = n
    out: dict[str, dict] = {gid: {} for gid in counts}
    for code in codes:
        if code.endswith(NOISE):
            continue
        if code in noisy:
            share = {gid: noisy_share(n[code], n[code + NOISE]) for gid, n in counts.items()}
            score = {gid: counts[gid][code] * (1 - share[gid]) ** NOISE_POWER for gid in counts}
        else:
            share, score = None, {gid: counts[gid][code] for gid in counts}
        values = list(score.values())
        for gid in counts:
            out[gid][code] = {"count": counts[gid][code], "pct": sm.percentile_rank(values, score[gid])}
            if share is not None:
                out[gid][code]["noisyPct"] = round(share[gid] * 100)
    return out


def noisy_share(quiet: int, noisy: int) -> float:
    return noisy / (quiet + noisy) if quiet + noisy else 0.0


def build() -> dict:
    metrics_path = sm.OUT
    if not metrics_path.exists():
        raise SystemExit("역 지표가 없음: 먼저 python -m pipeline.places.station_metrics")
    metrics = json.loads(metrics_path.read_text(encoding="utf-8"))
    themes = load_themes()
    noise = load_noise()
    by_small = theme_of_small(themes | {code + NOISE: smalls for code, smalls in noise.items()})
    stores = load_theme_stores(by_small)
    return {"generatedAt": datetime.now().isoformat(timespec="seconds"), "graphVersion": metrics["graphVersion"],
            "dictionaryVersion": json.loads(DICTIONARY.read_text(encoding="utf-8"))["version"],
            "storeCount": len(stores), "themes": sorted(themes),
            "stations": count(metrics["stations"], stores, sorted(themes), sorted(noise))}


def main() -> None:
    t = build()
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(json.dumps(t, ensure_ascii=False, indent=1), encoding="utf-8")
    print(f"테마 {len(t['themes'])}개, 가게 {t['storeCount']:,}곳, 역 {len(t['stations'])}곳 → {OUT.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
