. ./lib.sh
utter() { $A shell am broadcast -n com.sourceai.sevz/.TestReceiver --es utter "'$1'" >/dev/null; }
focus() { $A shell dumpsys window | grep -m1 mCurrentFocus; }
$A logcat -c
$A shell appops set com.sourceai.sevz SYSTEM_ALERT_WINDOW deny
$A shell pm grant com.sourceai.sevz android.permission.RECORD_AUDIO
hook; sleep 6; setup "svcstart"; wait_log "service started" 60; sleep 3
shot 120-service-notification-start
$A shell input keyevent 3; sleep 5
echo "--- no Appear-on-top, at home screen"; focus
utter "hello there how are you"; sleep 4
utter "Sevz, open Settings"; sleep 8
focus; shot 121-bg-open-blocked-no-overlay
$A shell cmd statusbar expand-notifications; sleep 4; shot 122-listening-notification; $A shell cmd statusbar collapse; sleep 2
echo "--- grant Appear on top, restart service from the visible app"
$A shell appops set com.sourceai.sevz SYSTEM_ALERT_WINDOW allow
hook; sleep 6; setup "svcstop"; sleep 4; setup "svcstart"; wait_log "orb bubble shown" 60; sleep 2
$A shell input keyevent 3; sleep 5; shot 123-home-with-orb-bubble
utter "Sevz, open Settings"; sleep 10
focus; shot 124-bg-opened-settings
utter "Sevz"; sleep 3
utter "launch the clock app"; sleep 10
focus; shot 125-bg-wake-then-open-clock
utter "Sevz turn on power saving"; sleep 10
focus; shot 126-bg-battery-saver
utter "Sevz stop"; sleep 3
$A logcat -d -s SEVZ-TEST:I | grep -E "service|testreceiver|local|tool open_app|background|battery" > /workspace/sevz/test-shots/t10-background-log.txt
echo T10DONE
