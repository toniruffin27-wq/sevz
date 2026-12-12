#!/bin/sh
# Live Source Voice check against a running source_voice.py on 127.0.0.1:8096 (not in CI). Usage: sh tests/r024/voice-live.sh
set -e
T="$(cd "$(dirname "$0")" && pwd)"; APP="$T/../../app/src/main/java/com/sourceai/sevz"
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
javac -nowarn -encoding UTF-8 -source 8 -target 8 -d "$W" "$APP/VoiceText.java" "$APP/SourceVoice.java" "$T/src/com/sourceai/sevz/R024VoiceLive.java" 2>&1 | grep -v "warning\|^Note:" || true
java -cp "$W" com.sourceai.sevz.R024VoiceLive
