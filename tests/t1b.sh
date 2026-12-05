. ./lib.sh
shot 10-files-move-confirm-blocking; echo "before YES:"; $A shell ls /sdcard/SevzTest/
tap_text "Yes"
wait_log "gate shown: confirm:Rename" 90 && sleep 3 && tap_text "Yes"
wait_log "gate shown: confirm:Delete" 90 && sleep 3 && shot 11-delete-confirm-blocking && echo "files while delete dialog is up (10s):" && $A shell ls /sdcard/SevzTest/ && sleep 10 && $A shell ls /sdcard/SevzTest/ && tap_text "Cancel"
wait_log "DECLINED" 30; echo "after decline:"; $A shell ls /sdcard/SevzTest/
for i in $(seq 1 90); do n=$($A logcat -d -s SEVZ-TEST:I | grep -c "gate shown: confirm:Delete"); [ "$n" -ge 2 ] && break; sleep 1; done
sleep 3; tap_text "Move to Trash"
wait_log "reply:" 90; sleep 3; shot 12-files-done-chat
$A shell ls -R /sdcard/SevzTest "/sdcard/Sevz\ Trash"
$A logcat -d -s SEVZ-TEST:I | grep -v "orb fps" > /workspace/sevz/test-shots/t1-files-log.txt
