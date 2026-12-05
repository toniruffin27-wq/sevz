#!/bin/sh
# JVM checks for Sevz 0.1.7 clips (real app sources, real screen.py, a real clip made by sev-video.py). Usage: sh tests/r017/run.sh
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
javac -nowarn -encoding UTF-8 -source 8 -target 8 -cp "/workspace/sevz-jvm/json.jar:$AJ:$RJ" -d "$W/out" $(ls $APP/*.java) "$BC" "$T/src/com/sourceai/sevz/R017Test.java" 2>&1 | grep -v "^Note:\|warning: \[options\]\|^1 warning\|^[0-9]* warnings"
sleep 1
java -cp "$W/out:/workspace/sevz-jvm/json.jar:$AJ" com.sourceai.sevz.R017Test $P
