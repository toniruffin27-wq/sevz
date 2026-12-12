#!/bin/sh
# Sevz 0.1.23 unit tests (plain JVM): procedural nebula textures + plasma star orb source rules. Usage: sh tests/r023/run.sh
set -e
T="$(cd "$(dirname "$0")" && pwd)"; ROOT="$T/../.."; APP="$ROOT/app/src/main/java/com/sourceai/sevz"
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
javac -nowarn -encoding UTF-8 -source 8 -target 8 -d "$W" "$APP/NebulaNoise.java" "$T/src/com/sourceai/sevz/R023Test.java" 2>&1 | grep -v "warning\|^Note:" || true
java -cp "$W" com.sourceai.sevz.R023Test "$ROOT"
