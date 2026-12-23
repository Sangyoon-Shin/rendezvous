"""Recompute both circles from the same 202609 source. Run from the repository root."""
import json
from pathlib import Path
import sys
import unicodedata
from unittest.mock import patch
from pipeline.places import station_metrics as m

raw = Path(sys.argv[1])
files = [
    next(f for f in raw.glob("*.csv")
         if unicodedata.normalize("NFC", f.name).endswith(f"_{region}_202609.csv"))
    for region in m.TEST_REGIONS
]
stations = json.loads(Path("data/build/station_metrics.json").read_text())["stations"]
station = next(s for s in stations if s["groupId"] == "G0518")
with patch.object(m, "store_files", return_value=files):
    stores, _, _ = m.load_stores()
index = m.GridIndex()
for store in stores:
    index.add(*m.to_xy(store["lat"], store["lon"]), store)
for center in [station, station["areaCenter"]]:
    xy = m.to_xy(center["lat"], center["lon"])
    with patch.object(m, "area_center", return_value=(*xy, center is not station)):
        metrics = m.metrics_for(station, index)
    area = metrics["area500"]
    if center is not station:
        assert area == station["area500"]
    counts = [s["area500"]["foodAll"] if s is not station else area["foodAll"] for s in stations]
    pct = m.percentile_rank(counts, area["foodAll"])
    n = area["restaurant"]
    kinds = metrics["restaurantSmallKinds500"]
    score = 50*n/(n+350) + 30*min(1,kinds/40) + 0.2*pct
    print(area, kinds, pct, round(score, 1))
