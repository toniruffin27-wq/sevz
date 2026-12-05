#!/bin/bash
# Starts 4 mock cores, compiles SevzCore.java (app source, unchanged) + CoreTest, runs it.
source /workspace/tools/env.sh
cd "$(dirname "$0")"
PY=/tmp/r5venv/bin/python
for spec in "8080 normal 0.5" "8081 slow 3" "8082 silent 0" "8083 close 0"; do set -- $spec; PORT=$1 MODE=$2 DELAY=$3 $PY mock_core.py > mock-$1.log 2>&1 & done
sleep 2
rm -rf out && mkdir out
javac -d out -cp /tmp/json.jar ../../app/src/main/java/com/sourceai/sevz/SevzCore.java src/com/sourceai/sevz/CoreTest.java && java -cp out:/tmp/json.jar com.sourceai.sevz.CoreTest
rc=$?
pkill -f mock_core.py
exit $rc
