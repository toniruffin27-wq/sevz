#!/bin/sh
# Sevz 0.1.25 unit tests (plain JVM): Apple-style typography, roundness and metallic gold trim tokens, source rules, v0.1.24 features preserved.
# Usage: sh tests/r025/run.sh
set -e
T="$(cd "$(dirname "$0")" && pwd)"; ROOT="$T/../.."; APP="$ROOT/app/src/main/java/com/sourceai/sevz"
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
javac -nowarn -encoding UTF-8 -source 8 -target 8 -d "$W" "$APP/AppleTokens.java" "$APP/GenPolicy.java" "$T/src/com/sourceai/sevz/R025Test.java" 2>&1 | grep -v "warning\|^Note:" || true
java -cp "$W" com.sourceai.sevz.R025Test "$ROOT"
