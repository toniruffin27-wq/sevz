. ./lib.sh
exec 9>/workspace/emulator.lock; flock 9; echo "lock taken $(date +%T)"
uit() { python3 -c "import drive,sys; drive.tap(sys.argv[1])" "$1"; }
stap() { python3 -c "import drive,sys; drive.stap(sys.argv[1])" "$1"; }
sfind() { python3 -c "import drive,sys; drive.sfind(sys.argv[1])" "$1"; }
fg() { $A shell dumpsys activity activities | grep -m1 mResumedActivity | grep -oE "com\.[a-z.]+/[.A-Za-z]+"; }
settings() { $A shell am start -n com.sourceai.sevz/.MainActivity >/dev/null; sleep 5; echo "fg: $(fg)"; uit "Settings"; sleep 7; sfind "－ Delete a model"; echo "fg: $(fg)"; }
$A logcat -c
echo "--- hide a built-in, then restore"
settings; uit "－ Delete a model"; sleep 3; uit "Nemotron 3 Ultra 550B*"; sleep 3; shot 228-hide-builtin-confirm-dialog; uit "Delete"; sleep 5
sfind "－ Delete a model"; uit "－ Delete a model"; sleep 3; echo "fg: $(fg)"; shot 229-builtin-hidden-restore-button; uit "Restore built-in models"; sleep 5
sfind "－ Delete a model"; uit "－ Delete a model"; sleep 3; shot 230-after-restore-list; $A shell input keyevent 4; sleep 2
echo "--- chat picker change, then restart"
sfind "Chat model:*"; uit "Chat model:*"; sleep 3; uit "Smartest free*"; sleep 4
$A shell run-as com.sourceai.sevz cat shared_prefs/sevz.xml | grep -E '"model|hiddenModels'
$A shell am force-stop com.sourceai.sevz; sleep 3; echo "force-stopped $(date +%T)"
settings; sfind "Pictures model:*"; echo "fg: $(fg)"; shot 231-after-restart-three-pickers-remembered
$A shell run-as com.sourceai.sevz cat shared_prefs/sevz.xml | grep -E '"model|hiddenModels'
hook; sleep 5; setup "pref:model=google/gemma-4-31b-it:free"; sleep 2
$A logcat -d -s SEVZ-TEST:I | grep -E "models:|toast|setup" > /workspace/sevz/test-shots/t24-models-log.txt
exec 9>&-; echo "lock released $(date +%T)"; echo T24DONE
