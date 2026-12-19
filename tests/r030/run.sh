#!/usr/bin/env bash
# Sevz 0.1.30 (vc44) unit tests (plain JVM): sherpa-onnx streaming Zipformer constants + voice commands,
# Keystore AES-GCM envelope crypto, EcosystemBus events + handoff, Jarvis proactive agency, TurnQueue persistence,
# DeletionAudit readable log, unified bold color grade, zero FLAG_SECURE, zero UNTESTED, GenPolicy intact, CI hardening.
set -euo pipefail
T="$(cd "$(dirname "$0")" && pwd)"; ROOT="$T/../.."; APP="$ROOT/app/src/main/java/com/sourceai/sevz"
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
SRCS=(
  "$APP/LuxuryTokens.java"
  "$APP/AppleTokens.java"
  "$APP/GenPolicy.java"
  "$APP/ProcessSession.java"
  "$APP/EcosystemAuthBroker.java"
  "$APP/AsrPhrases.java"
  "$APP/SelfUpdater.java"
  "$APP/JarvisAgency.java"
  "$T/src/com/sourceai/sevz/R030Test.java"
)
for f in "${SRCS[@]}"; do
    [[ -f "$f" ]] || { echo "Missing source: $f" >&2; exit 1; }
done
JC_OUT=$(javac -nowarn -encoding UTF-8 -source 8 -target 8 -d "$W" "${SRCS[@]}" 2>&1) || { printf '%s\n' "$JC_OUT" >&2; exit 1; }
java -cp "$W" com.sourceai.sevz.R030Test "$ROOT"
