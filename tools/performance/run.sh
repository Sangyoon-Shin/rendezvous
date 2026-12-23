#!/bin/bash
set -eu
set -o pipefail
cd "$(dirname "$0")/../.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
cat > "$work/class.gradle" <<'GRADLE'
allprojects {
    tasks.register("benchClasspath") {
        dependsOn "testClasses"
        doLast { file(System.getenv("BENCH_CP")).text = sourceSets.test.runtimeClasspath.asPath }
    }
}
GRADLE
(cd backend && BENCH_CP="$work/cp" ./gradlew -I "$work/class.gradle" benchClasspath) >&2
cp_path=$(cat "$work/cp")
if [[ "${1:-}" == "--compare" ]]; then
    shift
    python3 tools/performance/midpoint.py "$work"
    javac -proc:none -cp "$cp_path" -d "$work" "$work/PrototypeRecommendationService.java" tools/performance/Compare.java
    java -cp "$work:$cp_path" com.example.meetpoint.recommendation.Compare "$@" |
        awk '/^(group,|[0-9]+,)/ {print; next} {print > "/dev/stderr"}'
    exit
fi
javac -proc:none -cp "$cp_path" -d "$work" tools/performance/RecommendationBench.java
java -cp "$work:$cp_path" com.example.meetpoint.recommendation.RecommendationBench "$@" |
    awk '/^(people,|[2468],|ok=|elapsed_ms=)/ {print; next} {print > "/dev/stderr"}'
