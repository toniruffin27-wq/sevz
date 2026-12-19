#!/usr/bin/env bash
# Sevz 0.1.23 unit tests (plain JVM): procedural nebula textures + plasma star orb source rules. Usage: bash tests/r023/run.sh
set -euo pipefail
T="$(cd "$(dirname "$0")" && pwd)"; ROOT="$T/../.."; APP="$ROOT/app/src/main/java/com/sourceai/sevz"
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
# Pre-check: all source files must exist
for f in "$APP/NebulaNoise.java" "$T/src/com/sourceai/sevz/R023Test.java"; do
    [[ -f "$f" ]] || { echo "Missing source: $f" >&2; exit 1; }
done
JC_OUT=$(javac -nowarn -encoding UTF-8 -source 8 -target 8 -d "$W" "$APP/NebulaNoise.java" "$T/src/com/sourceai/sevz/R023Test.java" 2>&1) || { printf '%s\n' "$JC_OUT" >&2; exit 1; }
if [[ -n "$JC_OUT" ]]; then printf '%s\n' "$JC_OUT" | grep -v "warning\|^Note:" || true; fi
java -cp "$W" com.sourceai.sevz.R023Test "$ROOT"
