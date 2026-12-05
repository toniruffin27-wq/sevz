. ./lib.sh
exec 9>/workspace/emulator.lock; flock 9; echo "lock taken $(date +%T)"
uit() { python3 -c "import drive,sys; drive.tap(sys.argv[1])" "$1"; }
sfind() { python3 -c "import drive,sys; drive.sfind(sys.argv[1])" "$1"; }
fg() { $A shell dumpsys window | grep -m1 mCurrentFocus | grep -oE "com\.[a-z.]+"; }
settings() { $A shell am start -n com.sourceai.sevz/.MainActivity >/dev/null; sleep 4; uit "Settings"; sleep 6; sfind "＋ Add a model"; }
$A install -r ../app/build/outputs/apk/debug/app-debug.apk
$A logcat -c
settings; echo "fg: $(fg)"; shot 215-brain-three-pickers-add-delete
uit "Video model:*"; sleep 3; shot 216-video-picker; uit "Nemotron 3.5 Super VL*"; sleep 4
sfind "＋ Add a model"; echo "fg: $(fg)"; shot 217-video-changed-chat-unchanged
uit "＋ Add a model"; sleep 3; uit "OpenRouter model (by its id)"; sleep 3; uit "e.g. meta-llama*"; sleep 1
$A shell input text "meta-llama/llama-3.3-70b-instruct:free"; sleep 1; uit "Add"; sleep 4
sfind "＋ Add a model"; uit "Pictures model:*"; sleep 3; echo "fg: $(fg)"; shot 218-pictures-picker-shows-added; $A shell input keyevent 4; sleep 2
sfind "－ Delete a model"; uit "－ Delete a model"; sleep 3; echo "fg: $(fg)"; shot 219-delete-list
uit "meta-llama/llama-3.3-70b-instruct:free*"; sleep 3; shot 220-delete-confirm; uit "Delete"; sleep 4
sfind "＋ Add a model"; shot 221-after-delete
$A shell run-as com.sourceai.sevz cat shared_prefs/sevz.xml 2>/dev/null | grep -E '"model|customModels|hiddenModels' 
$A logcat -d -s SEVZ-TEST:I | grep -E "models:|toast" > /workspace/sevz/test-shots/t22-models-log.txt
exec 9>&-; echo "lock released $(date +%T)"; echo T22DONE
