#!/bin/sh
# Sevz 0.1.29 unit tests (plain JVM): offline ASR spoken-delete matching + model paths, OAuth PKCE (S256) / authorize URL /
# state / redirect, pinned signing-cert allowlist (real public certs of Sevz/GSAI and SourceBots as fixtures), universal
# memory scoring, hydration checksum state machine, self-update gating, ADB one-shot (3 apps) + One UI locked list,
# zero navy / zero blue, wiring, GenPolicy untouched.
set -e
T="$(cd "$(dirname "$0")" && pwd)"; ROOT="$T/../.."; APP="$ROOT/app/src/main/java/com/sourceai/sevz"
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
javac -nowarn -encoding UTF-8 -source 8 -target 8 -d "$W" "$APP/LuxuryTokens.java" "$APP/GenPolicy.java" "$APP/ProcessSession.java" "$APP/EcosystemAuthBroker.java" \
  "$APP/AsrPhrases.java" "$APP/OAuthPkce.java" "$APP/MemoryVectors.java" "$APP/HydrationManager.java" "$APP/SelfUpdater.java" "$APP/AdbBootstrap.java" \
  "$T/src/com/sourceai/sevz/R029Test.java" 2>&1 | grep -v "warning\|^Note:" || true
java -cp "$W" com.sourceai.sevz.R029Test "$ROOT"
