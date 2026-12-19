#!/usr/bin/env bash
# Sevz 0.1.26 unit tests (plain JVM): process-lifetime PIN session, Streamline auth broker, Command Center client,
# Smart Home schema/confirmation/missing-link, VAD + barge-in + live transcript controller.
set -euo pipefail
T="$(cd "$(dirname "$0")" && pwd)"; ROOT="$T/../.."; APP="$ROOT/app/src/main/java/com/sourceai/sevz"
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
# Pre-check: all source files must exist
for f in "$APP/ProcessSession.java" "$APP/EcosystemAuthBroker.java" "$APP/CommandCenterClient.java" "$APP/SmartHomeConnector.java" "$APP/VoiceTurnController.java" "$APP/GenPolicy.java" "$T/src/com/sourceai/sevz/R026Test.java"; do
    [[ -f "$f" ]] || { echo "Missing source: $f" >&2; exit 1; }
done
JC_OUT=$(javac -nowarn -encoding UTF-8 -source 8 -target 8 -d "$W" "$APP/ProcessSession.java" "$APP/EcosystemAuthBroker.java" "$APP/CommandCenterClient.java" "$APP/SmartHomeConnector.java" "$APP/VoiceTurnController.java" "$APP/GenPolicy.java" "$T/src/com/sourceai/sevz/R026Test.java" 2>&1) || { printf '%s\n' "$JC_OUT" >&2; exit 1; }
if [[ -n "$JC_OUT" ]]; then printf '%s\n' "$JC_OUT" | grep -v "warning\|^Note:" || true; fi
java -cp "$W" com.sourceai.sevz.R026Test "$ROOT"
