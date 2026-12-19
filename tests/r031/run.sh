#!/usr/bin/env bash
# Sevz 0.1.31 (vc45) unit tests (plain JVM): unified medium-pastel matte gradient (baby blue top ~15% band only, cream, matte gold,
# light -> deeper matte peach, no dark blue), launcher icon stops, rotating matte-gold Sri Yantra + tetrahedrons, v0.1.30 features intact.
set -euo pipefail
T="$(cd "$(dirname "$0")" && pwd)"; ROOT="$T/../.."; APP="$ROOT/app/src/main/java/com/sourceai/sevz"
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
SRCS=("$APP/LuxuryTokens.java" "$APP/GenPolicy.java" "$APP/EcosystemAuthBroker.java" "$APP/ProcessSession.java" "$T/src/com/sourceai/sevz/R031Test.java")
for f in "${SRCS[@]}"; do [[ -f "$f" ]] || { echo "Missing source: $f" >&2; exit 1; }; done
JC_OUT=$(javac -nowarn -encoding UTF-8 -source 8 -target 8 -d "$W" "${SRCS[@]}" 2>&1) || { printf '%s\n' "$JC_OUT" >&2; exit 1; }
java -cp "$W" com.sourceai.sevz.R031Test "$ROOT"
