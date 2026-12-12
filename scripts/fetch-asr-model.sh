#!/bin/sh
# Sevz 0.1.29: fetch the offline English speech model (Vosk small en-us 0.15, Apache-2.0), verify the pinned
# SHA-256 of the zip, unpack it into app/src/main/assets/asr/ and write asr/MANIFEST.sha256 (one SHA-256 per
# file) that the app re-checks on the tablet. The model is gitignored: CI runs this before assembleRelease.
# Optional: ASR_MODEL_ZIP=/path/to/zip uses a local copy (still SHA-256 checked).
set -e
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
URL="https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip"
SHA="30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498"
ID="vosk-model-small-en-us-0.15"
DEST="$ROOT/app/src/main/assets/asr"
TMP="$(mktemp -d)"; trap 'rm -rf "$TMP"' EXIT
ZIP="$TMP/model.zip"
if [ -n "$ASR_MODEL_ZIP" ] && [ -f "$ASR_MODEL_ZIP" ]; then cp "$ASR_MODEL_ZIP" "$ZIP"; else
  n=0; until curl -fsSL --retry 3 --retry-delay 5 -o "$ZIP" "$URL"; do n=$((n+1)); [ $n -ge 3 ] && { echo "model download failed"; exit 1; }; sleep 10; done
fi
GOT="$(sha256sum "$ZIP" | cut -d' ' -f1)"
[ "$GOT" = "$SHA" ] || { echo "::error::model zip SHA-256 mismatch: $GOT"; exit 1; }
rm -rf "$DEST"; mkdir -p "$DEST"
unzip -q "$ZIP" -d "$DEST"
rm -f "$DEST/$ID/README"
( cd "$DEST/$ID" && find . -type f | sed 's|^\./||' | LC_ALL=C sort | while read -r f; do printf '%s  %s\n' "$(sha256sum "$f" | cut -d' ' -f1)" "$f"; done ) > "$DEST/MANIFEST.sha256"
echo "offline speech model ready: $(wc -l < "$DEST/MANIFEST.sha256") files, $(du -sh "$DEST" | cut -f1)"
cat "$DEST/MANIFEST.sha256"
