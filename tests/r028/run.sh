#!/bin/sh
# Sevz 0.1.28 unit tests (plain JVM): lock card width + keypad math, zero-blue lock fills, night peach gradient, wiring/source checks, GenPolicy untouched.
set -e
T="$(cd "$(dirname "$0")" && pwd)"; ROOT="$T/../.."; APP="$ROOT/app/src/main/java/com/sourceai/sevz"
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
javac -nowarn -encoding UTF-8 -source 8 -target 8 -d "$W" "$APP/LuxuryTokens.java" "$APP/GenPolicy.java" "$T/src/com/sourceai/sevz/R028Test.java" 2>&1 | grep -v "warning\|^Note:" || true
java -cp "$W" com.sourceai.sevz.R028Test "$ROOT"
