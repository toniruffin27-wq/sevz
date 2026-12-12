#!/bin/sh
# Sevz 0.1.24 unit tests (plain JVM): internet pictures (intent, parsers, fetch loop, Termux bridge), smooth voice, Source Voice,
# non-blue palette, GenPolicy photo-of fix. Usage: sh tests/r024/run.sh
set -e
T="$(cd "$(dirname "$0")" && pwd)"; ROOT="$T/../.."; APP="$ROOT/app/src/main/java/com/sourceai/sevz"
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
javac -nowarn -encoding UTF-8 -source 8 -target 8 -d "$W" "$APP/WebPics.java" "$APP/VoiceText.java" "$APP/SourceVoice.java" "$APP/GenPolicy.java" "$APP/MediaProviders.java" "$T/src/com/sourceai/sevz/R024Test.java" 2>&1 | grep -v "warning\|^Note:" || true
java -cp "$W" com.sourceai.sevz.R024Test "$ROOT"
