"""Compile a benchmark-only alternative shortlist without editing the application."""
from pathlib import Path
import sys

source = Path("backend/src/main/java/com/example/meetpoint/recommendation/PrototypeRecommendationService.java")
code = source.read_text()
target = "                List<Estimated> byPurpose = RecommendationRules.shortlist(estimates, limits, sizes[0]);"
assert code.count(target) == 1
replacement = """                if (Boolean.getBoolean("bench.geo")) {
                    double lat = origins.stream().mapToDouble(Origins.Origin::lat).average().orElseThrow();
                    double lon = origins.stream().mapToDouble(Origins.Origin::lng).average().orElseThrow();
                    shortlist = estimates.stream().sorted(Comparator.comparingDouble((Estimated e) ->
                            StationArea.distanceMeters(lat, lon, e.area().lat(), e.area().lon()))
                            .thenComparing(e -> e.area().id())).limit(sizes[0] + sizes[1]).toList();
                } else {
""" + target
end = "shortlist.addAll(RecommendationRules.shortlistNearby(estimates, limits, sizes[1], byPurpose));"
assert code.count(end) == 1
(Path(sys.argv[1]) / source.name).write_text(code.replace(target, replacement).replace(end, end+"\n                }"))
