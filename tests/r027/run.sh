#!/usr/bin/env bash
# Sevz 0.1.27 unit tests (plain JVM): real SourceBots API on :8097 + confirmed-only delete, 0110 process lock + revoke,
# auth broker packages, VAD/barge-in without an ASR model, luxury peach tokens, ADB bootstrap, wiring/source checks.
set -euo pipefail
T="$(cd "$(dirname "$0")" && pwd)"; ROOT="$T/../.."; APP="$ROOT/app/src/main/java/com/sourceai/sevz"
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
# Pre-check: all source files must exist
for f in "$APP/ProcessSession.java" "$APP/EcosystemAuthBroker.java" "$APP/CommandCenterClient.java" "$APP/SmartHomeConnector.java" "$APP/VoiceTurnController.java" "$APP/LuxuryTokens.java" "$APP/AdbBootstrap.java" "$APP/AppleTokens.java" "$APP/GenPolicy.java" "$T/src/com/sourceai/sevz/R027Test.java"; do
    [[ -f "$f" ]] || { echo "Missing source: $f" >&2; exit 1; }
done
javac -nowarn -encoding UTF-8 -source 8 -target 8 -d "$W" "$APP/ProcessSession.java" "$APP/EcosystemAuthBroker.java" "$APP/CommandCenterClient.java" "$APP/SmartHomeConnector.java" "$APP/VoiceTurnController.java" "$APP/LuxuryTokens.java" "$APP/AdbBootstrap.java" "$APP/AppleTokens.java" "$APP/GenPolicy.java" "$T/src/com/sourceai/sevz/R027Test.java" 2>&1 | grep -v "warning\|^Note:"
java -cp "$W" com.sourceai.sevz.R027Test "$ROOT"
