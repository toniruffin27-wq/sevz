#!/usr/bin/env bash
# Sevz 0.1.30: fetch the offline speech engine (sherpa-onnx 2.0.4 AAR, arm64-v8a libsherpa-onnx-jni.so + libonnxruntime.so)
# and the streaming Zipformer English model (~70 MB, Apache-2.0), verify both pinned SHA-256 checksums,
# unpack the model into app/src/main/assets/asr/ and write asr/MANIFEST.sha256 (one SHA-256 per file)
# that HydrationManager re-checks on the tablet. Both artifacts are gitignored: CI runs this before assembleRelease.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"

AAR_URL="https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.4/sherpa-onnx-2.0.4.aar"
AAR_SHA="1a0408dd0b315e20c2f7a340476c56e5581e923f44e0dc38e9f7750640905efc"
AAR_DEST="$ROOT/app/libs/sherpa-onnx-2.0.4.aar"

MODEL_ID="sherpa-onnx-streaming-zipformer-en-kroko-2025-08-06"
MODEL_URL="https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/${MODEL_ID}.tar.bz2"
MODEL_SHA="c8676e5ff9ac2a85296e53ee0fd4d5fb1db6770e7a7647166eeafe349ade6834"
MODEL_DEST="$ROOT/app/src/main/assets/asr"

TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

fetch_with_retry() {
  local url="$1" out="$2" n=0
  until curl -fsSL --retry 3 --retry-delay 5 -o "$out" "$url"; do
    n=$((n+1))
    if [ "$n" -ge 3 ]; then echo "::error::download failed: $url" >&2; exit 1; fi
    sleep 10
  done
}

# 1. sherpa-onnx AAR
mkdir -p "$(dirname "$AAR_DEST")"
if [ -f "$AAR_DEST" ] && [ "$(sha256sum "$AAR_DEST" | cut -d' ' -f1)" = "$AAR_SHA" ]; then
  echo "sherpa-onnx AAR already cached and verified: $AAR_DEST"
elif [ -n "${SHERPA_AAR:-}" ] && [ -f "${SHERPA_AAR}" ]; then
  cp "${SHERPA_AAR}" "$AAR_DEST"
else
  fetch_with_retry "$AAR_URL" "$AAR_DEST"
fi
GOT_AAR="$(sha256sum "$AAR_DEST" | cut -d' ' -f1)"
if [ "$GOT_AAR" != "$AAR_SHA" ]; then
  echo "::error::sherpa-onnx AAR SHA-256 mismatch: $GOT_AAR (expected $AAR_SHA)" >&2
  exit 1
fi

# 2. Streaming Zipformer EN model (~70 MB)
TAR="$TMP/model.tar.bz2"
if [ -n "${ASR_MODEL_TAR:-}" ] && [ -f "${ASR_MODEL_TAR}" ]; then
  cp "${ASR_MODEL_TAR}" "$TAR"
else
  fetch_with_retry "$MODEL_URL" "$TAR"
fi
GOT_MODEL="$(sha256sum "$TAR" | cut -d' ' -f1)"
if [ "$GOT_MODEL" != "$MODEL_SHA" ]; then
  echo "::error::Zipformer model SHA-256 mismatch: $GOT_MODEL (expected $MODEL_SHA)" >&2
  exit 1
fi

rm -rf "$MODEL_DEST"
mkdir -p "$MODEL_DEST/$MODEL_ID"
if command -v bzip2 >/dev/null 2>&1; then
  tar -xjf "$TAR" -C "$TMP"
else
  python3 -c 'import sys, tarfile; tarfile.open(sys.argv[1], "r:bz2").extractall(sys.argv[2])' "$TAR" "$TMP"
fi

for f in encoder.onnx decoder.onnx joiner.onnx tokens.txt; do
  src="$TMP/$MODEL_ID/$f"
  if [ ! -f "$src" ]; then echo "::error::missing $f in archive" >&2; exit 1; fi
  cp "$src" "$MODEL_DEST/$MODEL_ID/$f"
done

(
  cd "$MODEL_DEST/$MODEL_ID"
  find . -type f | sed 's|^\./||' | LC_ALL=C sort | while read -r f; do
    printf '%s  %s\n' "$(sha256sum "$f" | cut -d' ' -f1)" "$f"
  done
) > "$MODEL_DEST/MANIFEST.sha256"

echo "sherpa-onnx streaming Zipformer ready: $(wc -l < "$MODEL_DEST/MANIFEST.sha256") files, $(du -sh "$MODEL_DEST" | cut -f1)"
cat "$MODEL_DEST/MANIFEST.sha256"
