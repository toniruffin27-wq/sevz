#!/usr/bin/env bash
# Sevz 0.1.33 (vc47) unit tests (plain JVM).
set -euo pipefail
T="$(cd "$(dirname "$0")" && pwd)"; ROOT="$T/../.."; APP="$ROOT/app/src/main/java/com/sourceai/sevz"
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
javac -nowarn -encoding UTF-8 -source 8 -target 8 -d "$W" "$APP/ConversationStyle.java" "$T/src/com/sourceai/sevz/R033Test.java"
java -cp "$W" com.sourceai.sevz.R033Test "$ROOT"
