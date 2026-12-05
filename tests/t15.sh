. ./lib.sh
$A install -r ../app/build/outputs/apk/debug/app-debug.apk
$A logcat -c
hook; sleep 8; setup "svcstop@@pref:speakReplies=false"; sleep 3
setup "selftest"; wait_log "selftest TOTAL" 300; sleep 2
$A shell run-as com.sourceai.sevz cat files/selftest.log > /workspace/sevz/test-shots/t15-selftest.log
echo "--- service: clarifying question answered without the wake word"
setup "svcstart"; wait_log "service started" 60; sleep 2; $A shell input keyevent 3; sleep 3
$A shell am broadcast -n com.sourceai.sevz/.TestReceiver --es speechsim "'0:ready;;200:begin;;400:partial:sevz open con;;900:end;;1000:result:sevz open con tax|sevz open contacts;0.35;;1400:ready'" >/dev/null
sleep 10
$A shell am broadcast -n com.sourceai.sevz/.TestReceiver --es speechsim "'0:ready;;200:begin;;400:partial:yes;;600:end;;700:result:yes;0.9;;1100:ready'" >/dev/null
sleep 10; shot 188-service-clarify-answered-contacts
setup "svcstop"; sleep 2
$A logcat -d -s SEVZ-TEST:I | grep -E "service utterance|service command|service reply|local: open|tool open_app|clarify" > /workspace/sevz/test-shots/t15-service-clarify-log.txt
echo T15DONE
bash t13.sh
