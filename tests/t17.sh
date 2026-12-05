. ./lib.sh
uit() { python3 -c "import drive,sys; drive.tap(sys.argv[1])" "$1"; }
sfind() { python3 -c "import drive,sys; drive.sfind(sys.argv[1])" "$1"; }
$A install -r ../app/build/outputs/apk/debug/app-debug.apk
$A logcat -c
hook; sleep 8; setup "svcstop@@pref:speakReplies=false@@pref:releaseFlags=false"; sleep 3
echo "--- network lock: huggingface.co outside a download"
setup "netcheck:https://huggingface.co/"; sleep 8
echo "--- selftest (incl. on-device path with faked generation)"
setup "selftest"; wait_log "selftest TOTAL" 400; sleep 2
$A shell run-as com.sourceai.sevz cat files/selftest.log > /workspace/sevz/test-shots/t17-selftest.log
echo "--- settings: pick the on-device model -> disclosure dialog"
$A shell am start -n com.sourceai.sevz/.MainActivity >/dev/null; sleep 5; $A shell input tap 943 146; sleep 8
sfind "Model:*"; uit "Model:*"; sleep 4; uit "On-device:*"; sleep 5; shot 193-local-model-download-dialog
uit "Cancel"; sleep 2; $A shell input keyevent 4; sleep 2
echo "--- download + integrity"
setup "localdl"; wait_log "localdl (OK|FAILED)" 3000
setup "localverify"; wait_log "localverify" 600
echo "--- load"
setup "localload"; wait_log "localload (OK|FAILED)" 900
$A logcat -d -s SEVZ-TEST:I SEVZ-Net:* | grep -E "netcheck|blocked host|model download host|localdl|localverify|localload|selftest TOTAL" > /workspace/sevz/test-shots/t17-local-log.txt
echo T17DONE
