"""회식·단체 테마의 역별 지표 (D-50): 단체로 앉을 만한 넓은 음식점 수.

입력
  - data/build/station_metrics.json          (역, 상권 중심 D-36)
  - data/raw/localdata/restaurants_*.jsonl   (fetch_restaurants.py, 일반음식점 인허가 중 영업 중)
출력
  - data/build/group_counts.json   역별 {count, pct, largeShare}

지표 [기준값은 모두 가설]
  - 회식 업태: 한식·중국식·일식·횟집·뷔페식·호프/통닭·정종/대포집/소주방·경양식·패밀리레스트랑(원본 표기) 등 (GROUP_KINDS). "기타"는 카페·버거가 섞여 뺀다
  - 넓은 가게: 시설총규모 ≥ {LARGE_M2}㎡ (좌석 수는 인허가에 없다. 대략 4인 테이블 8개 이상이 들어갈 크기)
  - count: 상권 중심(없으면 역) 반경 500m 안 넓은 회식 업태 가게 수 → pct: 수도권 역 중 백분위
  - largeShare: 그 반경 회식 업태 가게 중 넓은 가게 비율 (%)
좌표: 인허가 좌표는 Bessel 중부원점 TM (EPSG:5174) 이라 WGS84 로 바꾼다 (towgs84 7변수, 오차 수 m).

실행 (프로젝트 루트):  python -m pipeline.places.restaurant_size
적재: python -m pipeline.db.load_stage1 이 theme_group_500m(count) / theme_group_pct / group_large_share 로 넣는다.
"""
from __future__ import annotations

import json
import math
from datetime import datetime
from pathlib import Path

from pipeline.places import station_metrics as sm

ROOT = Path(__file__).resolve().parents[2]
RAW_DIR = ROOT / "data" / "raw" / "localdata"
OUT = ROOT / "data" / "build" / "group_counts.json"

LARGE_M2 = 100
GROUP_KINDS = {"한식", "중국식", "일식", "횟집", "뷔페식", "호프/통닭", "정종/대포집/소주방", "경양식",
               "패밀리레스트랑", "외국음식전문점(인도,태국등)", "식육(숯불구이)", "복어취급", "탕류(보신용)"}

# ---------------------------------------------------------------- EPSG:5174 → WGS84
_BESSEL_A, _BESSEL_F = 6377397.155, 1 / 299.1528128
_WGS_A, _WGS_F = 6378137.0, 1 / 298.257223563
_LAT0, _LON0, _K0, _X0, _Y0 = 38.0, 127.0028902777778, 1.0, 200000.0, 500000.0
_TOWGS84 = (-115.80, 474.99, 674.11, 1.16, -2.31, -1.63, 6.43)   # dx dy dz (m), rx ry rz (초), ds (ppm)


def _meridian(phi: float, a: float, e2: float) -> float:
    e4, e6 = e2 * e2, e2 ** 3
    return a * ((1 - e2 / 4 - 3 * e4 / 64 - 5 * e6 / 256) * phi
                - (3 * e2 / 8 + 3 * e4 / 32 + 45 * e6 / 1024) * math.sin(2 * phi)
                + (15 * e4 / 256 + 45 * e6 / 1024) * math.sin(4 * phi)
                - (35 * e6 / 3072) * math.sin(6 * phi))


def _tm_inverse(x: float, y: float) -> tuple[float, float]:
    """Bessel 횡메르카토르 역변환 (Snyder). x=동향, y=북향 → (위도, 경도) 라디안"""
    a, f = _BESSEL_A, _BESSEL_F
    e2 = f * (2 - f)
    ep2 = e2 / (1 - e2)
    m = _meridian(math.radians(_LAT0), a, e2) + (y - _Y0) / _K0
    mu = m / (a * (1 - e2 / 4 - 3 * e2 ** 2 / 64 - 5 * e2 ** 3 / 256))
    e1 = (1 - math.sqrt(1 - e2)) / (1 + math.sqrt(1 - e2))
    phi1 = (mu + (3 * e1 / 2 - 27 * e1 ** 3 / 32) * math.sin(2 * mu)
            + (21 * e1 ** 2 / 16 - 55 * e1 ** 4 / 32) * math.sin(4 * mu)
            + (151 * e1 ** 3 / 96) * math.sin(6 * mu) + (1097 * e1 ** 4 / 512) * math.sin(8 * mu))
    c1 = ep2 * math.cos(phi1) ** 2
    t1 = math.tan(phi1) ** 2
    n1 = a / math.sqrt(1 - e2 * math.sin(phi1) ** 2)
    r1 = a * (1 - e2) / (1 - e2 * math.sin(phi1) ** 2) ** 1.5
    d = (x - _X0) / (n1 * _K0)
    lat = phi1 - (n1 * math.tan(phi1) / r1) * (
        d ** 2 / 2 - (5 + 3 * t1 + 10 * c1 - 4 * c1 ** 2 - 9 * ep2) * d ** 4 / 24
        + (61 + 90 * t1 + 298 * c1 + 45 * t1 ** 2 - 252 * ep2 - 3 * c1 ** 2) * d ** 6 / 720)
    lon = math.radians(_LON0) + (d - (1 + 2 * t1 + c1) * d ** 3 / 6
                                 + (5 - 2 * c1 + 28 * t1 - 3 * c1 ** 2 + 8 * ep2 + 24 * t1 ** 2) * d ** 5 / 120
                                 ) / math.cos(phi1)
    return lat, lon


def _to_ecef(lat: float, lon: float, a: float, f: float) -> tuple[float, float, float]:
    e2 = f * (2 - f)
    n = a / math.sqrt(1 - e2 * math.sin(lat) ** 2)
    return (n * math.cos(lat) * math.cos(lon), n * math.cos(lat) * math.sin(lon), n * (1 - e2) * math.sin(lat))


def _from_ecef(x: float, y: float, z: float, a: float, f: float) -> tuple[float, float]:
    e2 = f * (2 - f)
    lon = math.atan2(y, x)
    p = math.hypot(x, y)
    lat = math.atan2(z, p * (1 - e2))
    for _ in range(6):
        n = a / math.sqrt(1 - e2 * math.sin(lat) ** 2)
        lat = math.atan2(z + e2 * n * math.sin(lat), p)
    return lat, lon


def epsg5174_to_wgs84(x: float, y: float) -> tuple[float, float]:
    """EPSG:5174 (Bessel 중부원점, 보정계수 없음) → WGS84 (위도, 경도) 도"""
    lat, lon = _tm_inverse(x, y)
    bx, by, bz = _to_ecef(lat, lon, _BESSEL_A, _BESSEL_F)
    dx, dy, dz, rx, ry, rz, ds = _TOWGS84
    rx, ry, rz = (math.radians(v / 3600) for v in (rx, ry, rz))
    s = 1 + ds * 1e-6
    # PROJ towgs84 는 position vector 규약
    wx = dx + s * (bx - rz * by + ry * bz)
    wy = dy + s * (rz * bx + by - rx * bz)
    wz = dz + s * (-ry * bx + rx * by + bz)
    wlat, wlon = _from_ecef(wx, wy, wz, _WGS_A, _WGS_F)
    return math.degrees(wlat), math.degrees(wlon)


# ---------------------------------------------------------------- 역별 집계

def _num(v) -> float | None:
    try:
        return float(v)
    except (TypeError, ValueError):
        return None


def load_restaurants(raw_dir: Path = RAW_DIR) -> list[tuple[float, float, float]]:
    """회식 업태 영업 중 업소: (위도, 경도, 시설총규모㎡). 좌표가 없으면 뺀다. 같은 관리번호는 한 번만."""
    out, seen = [], set()
    for f in sorted(raw_dir.glob("restaurants_*.jsonl")):
        for line in f.read_text(encoding="utf-8").splitlines():
            r = json.loads(line)
            if r.get("MNG_NO") in seen or (r.get("BZSTAT_SE_NM") or "").strip() not in GROUP_KINDS:
                continue
            seen.add(r.get("MNG_NO"))
            x, y = _num(r.get("CRD_INFO_X")), _num(r.get("CRD_INFO_Y"))
            if not x or not y:
                continue
            lat, lon = epsg5174_to_wgs84(x, y)
            out.append((lat, lon, _num(r.get("FCLT_TOTAL_SCL")) or 0.0))
    return out


def count(stations: list[dict], restaurants: list[tuple[float, float, float]]) -> dict[str, dict]:
    index = sm.GridIndex()
    for lat, lon, m2 in restaurants:
        index.add(*sm.to_xy(lat, lon), m2)
    raw = {}
    for st in stations:
        c = st.get("areaCenter") or {"lat": st["lat"], "lon": st["lon"]}
        x, y = sm.to_xy(c["lat"], c["lon"])
        sizes = [m2 for m2, _ in index.within(x, y, sm.AREA_M)]
        raw[st["groupId"]] = (sum(1 for m2 in sizes if m2 >= LARGE_M2), len(sizes))
    values = [large for large, _ in raw.values()]
    return {gid: {"count": large, "pct": sm.percentile_rank(values, large),
                  "largeShare": round(100 * large / total) if total else 0}
            for gid, (large, total) in raw.items()}


def build() -> dict:
    if not sm.OUT.exists():
        raise SystemExit("역 지표가 없음: 먼저 python -m pipeline.places.station_metrics")
    if not any(RAW_DIR.glob("restaurants_*.jsonl")):
        raise SystemExit("일반음식점 원본이 없음: python -m pipeline.places.fetch_restaurants")
    metrics = json.loads(sm.OUT.read_text(encoding="utf-8"))
    restaurants = load_restaurants()
    return {"generatedAt": datetime.now().isoformat(timespec="seconds"), "graphVersion": metrics["graphVersion"],
            "source": "행정안전부_식품_일반음식점 (공공데이터포털)", "restaurantCount": len(restaurants),
            "largeM2": LARGE_M2, "stations": count(metrics["stations"], restaurants)}


def main() -> None:
    g = build()
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(json.dumps(g, ensure_ascii=False, indent=1), encoding="utf-8")
    print(f"회식 업태 {g['restaurantCount']:,}곳, 역 {len(g['stations'])}곳 → {OUT.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
