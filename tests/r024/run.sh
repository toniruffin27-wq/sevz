#!/usr/bin/env bash
# Sevz 0.1.24 unit tests (plain JVM): internet pictures (intent, parsers, fetch loop, Termux bridge), smooth voice, Source Voice,
# non-blue palette, GenPolicy photo-of fix. Usage: bash tests/r024/run.sh
set -euo pipefail
T="$(cd "$(dirname "$0")" && pwd)"; ROOT="$T/../.."; APP="$ROOT/app/src/main/java/com/sourceai/sevz"
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
# Pre-check: all source files must exist
for f in "$APP/WebPics.java" "$APP/VoiceText.java" "$APP/SourceVoice.java" "$APP/GenPolicy.java" "$APP/MediaProviders.java" "$T/src/com/sourceai/sevz/R024Test.java"; do
    [[ -f "$f" ]] || { echo "Missing source: $f" >&2; exit 1; }
done
JC_OUT=$(javac -nowarn -encoding UTF-8 -source 8 -target 8 -d "$W" "$APP/WebPics.java" "$APP/VoiceText.java" "$APP/SourceVoice.java" "$APP/GenPolicy.java" "$APP/MediaProviders.java" "$T/src/com/sourceai/sevz/R024Test.java" 2>&1) || { printf '%s\n' "$JC_OUT" >&2; exit 1; }
if [[ -n "$JC_OUT" ]]; then printf '%s\n' "$JC_OUT" | grep -v "warning\|^Note:" || true; fi
java -cp "$W" com.sourceai.sevz.R024Test "$ROOT"
