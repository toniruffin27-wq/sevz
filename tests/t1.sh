. ./lib.sh
$A logcat -c; hook; sleep 4; setup "pref:speakReplies=false@@freeze:1000@@chat"; sleep 3
run_script t1 t1-files.json "Organize my SevzTest folder"
wait_log "gate shown: confirm:Move" 150 && sleep 3 && shot 10-files-move-confirm && tap_text "Yes"
wait_log "gate shown: confirm:Rename" 90 && sleep 3 && tap_text "Yes"
wait_log "gate shown: confirm:Delete" 90 && sleep 3 && shot 11-delete-confirm-blocking && echo "files while delete dialog is up:" && $A shell ls /sdcard/SevzTest/ && sleep 5 && $A shell ls /sdcard/SevzTest/ && tap_text "Cancel"
wait_log "DECLINED" 30; echo "after decline:"; $A shell ls /sdcard/SevzTest/
sleep 4
for i in $(seq 1 60); do n=$($A logcat -d -s SEVZ-TEST:I | grep -c "gate shown: confirm:Delete"); [ "$n" -ge 2 ] && break; sleep 1; done
sleep 3; tap_text "Move to Trash"
wait_log "reply:" 90; sleep 3; shot 12-files-done-chat
$A shell ls -R /sdcard/SevzTest "/sdcard/Sevz Trash"
$A logcat -d -s SEVZ-TEST:I | grep -v "orb fps" > /workspace/sevz/test-shots/t1-files-log.txt
