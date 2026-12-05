. ./lib.sh
uit() { python3 -c "import drive,sys; drive.tap(sys.argv[1])" "$1"; }
$A install -r ../app/build/outputs/apk/debug/app-debug.apk
$A logcat -c
hook; sleep 8; setup "svcstart"; wait_log "service started" 90; sleep 3
$A shell input keyevent 3; sleep 6; shot 160-widgets-listening
echo "--- simulate Android killing Sevz (am crash)"
$A shell am crash com.sourceai.sevz; sleep 25
$A shell input keyevent 3; sleep 4; shot 161-after-kill-widget-paused
$A shell cmd statusbar expand-notifications; sleep 5; shot 162-resume-notification
uit "Tap to resume Sevz listening"; sleep 15; shot 163-tapped-resume-listening
wait_log "talk intent: listening service on" 30 && echo RESUMED
echo "--- package replaced"
$A install -r ../app/build/outputs/apk/debug/app-debug.apk; sleep 15
$A shell input keyevent 3; sleep 4; shot 164-after-update-widget-paused
$A shell cmd statusbar expand-notifications; sleep 5; shot 165-after-update-resume-notification; $A shell cmd statusbar collapse
$A logcat -d -s SEVZ-TEST:I | grep -E "resume|service|talk intent|widget refresh" > /workspace/sevz/test-shots/t12-resume-log.txt
echo "--- reboot"
$A reboot
for i in $(seq 1 200); do sleep 6; b=$($A shell getprop sys.boot_completed 2>/dev/null | tr -d '\r'); [ "$b" = "1" ] && break; done; echo "boot_completed=$b after $((i*6))s"
sleep 60
$A shell input keyevent 82; sleep 3; $A shell input keyevent 3; sleep 8; shot 166-after-reboot-widget-paused
$A shell cmd statusbar expand-notifications; sleep 6; shot 167-after-reboot-resume-notification; $A shell cmd statusbar collapse
$A logcat -d -s SEVZ-TEST:I | grep -E "resume|service|widget refresh" > /workspace/sevz/test-shots/t12-reboot-log.txt
echo T12DONE
