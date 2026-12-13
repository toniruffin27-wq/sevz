#!/usr/bin/env bash
# Sevz 0.1.28 unit tests (plain JVM): lock card width + keypad math, zero-blue lock fills, night peach gradient, wiring/source checks, GenPolicy untouched.
set -euo pipefail
T="$(cd "$(dirname "$0")" && pwd)"; ROOT="$T/../.."; APP="$ROOT/app/src/main/java/com/sourceai/sevz"
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
# Pre-check: all source files must exist
for f in "$APP/LuxuryTokens.java" "$APP/GenPolicy.java" "$T/src/com/sourceai/sevz/R028Test.java"; do
    [[ -f "$f" ]] || { echo "Missing source: $f" >&2; exit 1; }
done
javac -nowarn -encoding UTF-8 -source 8 -target 8 -d "$W" "$APP/LuxuryTokens.java" "$APP/GenPolicy.java" "$T/src/com/sourceai/sevz/R028Test.java" 2>&1 | grep -v "warning\|^Note:"
java -cp "$W" com.sourceai.sevz.R028Test "$ROOT"
