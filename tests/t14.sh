. ./lib.sh
$A install -r ../app/build/outputs/apk/debug/app-debug.apk
$A logcat -c
echo "--- force-stop while listening"
hook; sleep 8; setup "svcstart@@pref:speakReplies=false"; wait_log "service started" 90; sleep 3
$A shell am force-stop com.sourceai.sevz; sleep 4
$A shell input keyevent 3; sleep 4; shot 181-after-force-stop-home
$A shell am start -n com.sourceai.sevz/.MainActivity >/dev/null; wait_log "service started" 60 && echo REOPEN_RESTARTED; sleep 4; shot 182-reopen-after-force-stop-listening
$A shell input keyevent 3; sleep 5; shot 183-widgets-listening-again
echo "--- self test (honesty + misheard)"
hook; sleep 6; setup "selftest"; wait_log "selftest TOTAL" 300; sleep 2
$A shell run-as com.sourceai.sevz cat files/selftest.log > /workspace/sevz/test-shots/t14-selftest.log
echo "--- speech sim A in the app: long sentence with 1.9 s and 2.2 s pauses"
setup "svcstop"; sleep 4
hook; sleep 6
SIMA="0:ready;;200:begin;;400:partial:set a;;900:partial:set a timer;;1300:end;;1500:result:set a timer;;1900:ready;;3200:begin;;3400:partial:for;;3900:partial:for 10;;4300:end;;4500:result:for 10;;5000:ready;;6500:begin;;6700:partial:minutes;;7000:end;;7200:result:minutes|minute;0.82;;7600:ready"
setup "speechsim:$SIMA"
sleep 6; shot 184-live-transcript-mid-sentence
wait_log "utterance final" 40; sleep 4; shot 185-sim-A-whole-sentence-handled
echo "--- speech sim B: recognizer restart gap of 2.8 s while she keeps talking"
$A shell am start -n com.sourceai.sevz/.MainActivity >/dev/null; sleep 5
SIMB="0:ready;;200:begin;;500:partial:open the;;800:end;;1000:result:open the;;3800:ready;;3900:begin;;4100:partial:clock;;4300:end;;4500:result:clock app;0.9;;5000:ready"
setup "speechsim:$SIMB"
sleep 12; shot 186-sim-B-restart-gap
echo "--- speech sim C in the background service: filler before the name, mid pause"
$A shell am start -n com.sourceai.sevz/.MainActivity >/dev/null; sleep 5
setup "svcstart"; wait_log "service started" 60; sleep 2
$A shell input keyevent 3; sleep 3
SIMC="0:ready;;200:begin;;400:partial:um sevz open;;800:end;;1000:result:um sevz open|um saves open;0.7;;1400:ready;;2900:begin;;3100:partial:calculator;;3400:end;;3600:result:calculator;0.88;;4000:ready"
$A shell am broadcast -n com.sourceai.sevz/.TestReceiver --es speechsim "'$SIMC'" >/dev/null
sleep 12; shot 187-sim-C-service-opened-calculator
setup "svcstop"
$A logcat -d -s SEVZ-TEST:I | grep -E "speechsim|utterance final|heard so far|local:|tool open_app|service command|reply|echo|barge|resume|service started|service stopped" > /workspace/sevz/test-shots/t14-speech-log.txt
echo T14DONE
