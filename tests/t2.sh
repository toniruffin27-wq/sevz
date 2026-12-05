. ./lib.sh
$A logcat -c; hook; sleep 4; setup "freeze:1000@@chat"; sleep 2
run_script t2 t2-device.json "Phone abilities test"
wait_log "gate shown: confirm:Call" 200 && sleep 3 && shot 20-call-confirm && tap_text "Open dialer"
sleep 6; shot 21-dialer-opened
wait_log "tool draft_sms" 60; sleep 4; shot 22-sms-draft
wait_log "reply:" 200; sleep 2
$A shell dumpsys alarm | grep -i -E "deskclock|sourceai" | head -8
$A shell dumpsys notification --noredact | grep -i -E "sevz|Call the printer" | head -5
$A logcat -d -s SEVZ-TEST:I | grep -v "orb fps" > /workspace/sevz/test-shots/t2-device-log.txt
grep -E "tool |reminder" /workspace/sevz/test-shots/t2-device-log.txt
