. ./lib.sh
exec 9>/workspace/emulator.lock; flock 9; echo "lock taken $(date +%T)"
uit() { python3 -c "import drive,sys; drive.tap(sys.argv[1])" "$1"; }
sfind() { python3 -c "import drive,sys; drive.sfind(sys.argv[1])" "$1"; }
fg() { $A shell dumpsys activity activities | grep -m1 mResumedActivity | grep -oE "com\.[a-z.]+/[.A-Za-z]+"; }
settings() { $A shell am start -n com.sourceai.sevz/.MainActivity >/dev/null; sleep 4; echo "fg: $(fg)"; uit "Settings"; sleep 6; sfind "＋ Add a model"; }
$A install -r ../app/build/outputs/apk/debug/app-debug.apk
$A logcat -c
hook; sleep 6; setup "svcstop@@hideModels:"; sleep 2
echo "--- pictures picker"
settings; echo "fg: $(fg)"; uit "Pictures model:*"; sleep 3; shot 222-pictures-picker; uit "Nemotron 3.5 Lightning*"; sleep 4
sfind "＋ Add a model"; echo "fg: $(fg)"; shot 223-pictures-changed-others-unchanged
echo "--- hide a built-in, then restore"
uit "－ Delete a model"; sleep 3; uit "Nemotron 3 Ultra 550B*"; sleep 3; echo "fg: $(fg)"; shot 224-hide-builtin-confirm; uit "Delete"; sleep 4
sfind "－ Delete a model"; uit "－ Delete a model"; sleep 3; echo "fg: $(fg)"; shot 225-builtin-hidden-restore-button; uit "Restore built-in models"; sleep 4
sfind "－ Delete a model"; uit "－ Delete a model"; sleep 3; shot 226-after-restore-list; $A shell input keyevent 4; sleep 2
echo "--- last model refusal"
setup "hideModels:auto/smartest-free,nvidia/nemotron-3-ultra-550b-a55b:free,nvidia/nemotron-3.5-super-vl:free,nvidia/nemotron-3.5-lightning:free"; sleep 3
settings; uit "－ Delete a model"; sleep 3; echo "fg: $(fg)"; shot 227-refuse-delete-last-model; $A shell input keyevent 4; sleep 1
setup "hideModels:"; sleep 2
$A shell run-as com.sourceai.sevz cat shared_prefs/sevz.xml 2>/dev/null | grep -E '"model|hiddenModels|customModels'
$A logcat -d -s SEVZ-TEST:I | grep -E "models:|toast|hidden models" > /workspace/sevz/test-shots/t23-models-log.txt
echo "--- speed after"
bash tspeed.sh after
echo "--- orb after"
$A shell am start -n com.sourceai.sevz/.MainActivity >/dev/null; sleep 5; echo "fg: $(fg)"; $A shell dumpsys gfxinfo com.sourceai.sevz reset >/dev/null; sleep 15
$A shell dumpsys gfxinfo com.sourceai.sevz | grep -E "Total frames|Janky|50th|90th|99th" > /workspace/sevz/test-shots/orb-gfx-after.txt
$A shell dumpsys meminfo com.sourceai.sevz | grep -E "TOTAL PSS|TOTAL:|Native Heap|Java Heap" > /workspace/sevz/test-shots/r3-meminfo.txt
exec 9>&-; echo "lock released $(date +%T)"; echo T23DONE
