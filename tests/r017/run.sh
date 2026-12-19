#!/usr/bin/env bash
# JVM checks for Sevz 0.1.7 clips (real app sources, real screen.py, a real clip made by sev-video.py). Usage: bash tests/r017/run.sh
set -euo pipefail
. /workspace/tools/env.sh
T="$(cd "$(dirname "$0")" && pwd)"; APP=/workspace/sevz/app/src/main/java/com/sourceai/sevz
W=$(mktemp -d); mkdir -p "$W/out" "$W/sev/data/images" "$W/sd/Download/Sev"
cp /workspace/sev-clean/core/screen.py "$W/sev/"
python3 /workspace/sev-clean/addons/sev-video.py "a red fox" --from /workspace/sev-video-test/in/sev-20261129-160000-test-0.jpg --seconds 4 --out-dir "$W/sd/Download/Sev" >/dev/null
mv "$W"/sd/Download/Sev/*.mp4 "$W/sd/Download/Sev/sev-20261129-170000-a-red-fox.mp4"; mv "$W"/sd/Download/Sev/*.mp4.txt "$W/sd/Download/Sev/sev-20261129-170000-a-red-fox.mp4.txt"
P=18191
SEV_DIR="$W/sev" SEV_SCREEN_PORT=$P SEV_IMAGE_DIR="$W/sd/Download/Sev" python3 "$W/sev/screen.py" >"$W/screen.log" 2>&1 & S=$!
trap 'kill $S 2>/dev/null; rm -rf "$W"' EXIT
AJ=$ANDROID_HOME/platforms/android-34/android.jar
RJ=/workspace/sevz/app/build/intermediates/compile_and_runtime_not_namespaced_r_class_jar/release/processReleaseResources/R.jar
BC=/workspace/sevz/app/build/generated/source/buildConfig/release/com/sourceai/sevz/BuildConfig.java
# Pre-check: all source files must exist
for f in "$APP"/*.java "$BC" "$T/src/com/sourceai/sevz/R017Test.java"; do
    [[ -f "$f" ]] || { echo "Missing source: $f" >&2; exit 1; }
done
JC_OUT=$(javac -nowarn -encoding UTF-8 -source 8 -target 8 -cp "/workspace/sevz-jvm/json.jar:$AJ:$RJ" -d "$W/out" "$APP"/*.java "$BC" "$T/src/com/sourceai/sevz/R017Test.java" 2>&1) || { printf '%s\n' "$JC_OUT" >&2; exit 1; }
if [[ -n "$JC_OUT" ]]; then printf '%s\n' "$JC_OUT" | grep -v "^Note:\|warning: \[options\]\|^1 warning\|^[0-9]* warnings" || true; fi
sleep 1
java -cp "$W/out:/workspace/sevz-jvm/json.jar:$AJ" com.sourceai.sevz.R017Test $P
