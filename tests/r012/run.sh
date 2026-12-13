#!/usr/bin/env bash
# Sevz 0.1.12 unit tests (plain JVM, no Android): memory ranking/budget/secret filter, job trust check,
# adult-picture router gating, allowlist toggle and refusal filter. Usage: bash tests/r012/run.sh
set -euo pipefail
T="$(cd "$(dirname "$0")" && pwd)"; APP="$T/../../app/src/main/java/com/sourceai/sevz"
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
# Pre-check: all source files must exist
for f in "$APP/MemoryRank.java" "$APP/JobTrust.java" "$APP/GenPolicy.java" "$T/src/com/sourceai/sevz/R012Test.java"; do
    [[ -f "$f" ]] || { echo "Missing source: $f" >&2; exit 1; }
done
javac -nowarn -encoding UTF-8 -source 8 -target 8 -d "$W" "$APP/MemoryRank.java" "$APP/JobTrust.java" "$APP/GenPolicy.java" "$T/src/com/sourceai/sevz/R012Test.java" 2>&1 | grep -v "warning\|^Note:"
java -cp "$W" com.sourceai.sevz.R012Test
