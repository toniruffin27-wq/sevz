#!/bin/sh
# Live internet picture check (needs network; not run in CI). Usage: sh tests/r024/live.sh "snow leopard" [outdir]
set -e
T="$(cd "$(dirname "$0")" && pwd)"; APP="$T/../../app/src/main/java/com/sourceai/sevz"
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
javac -nowarn -encoding UTF-8 -source 8 -target 8 -d "$W" "$APP/WebPics.java" "$T/src/com/sourceai/sevz/R024Live.java" 2>&1 | grep -v "warning\|^Note:" || true
java -cp "$W" com.sourceai.sevz.R024Live "$@"
