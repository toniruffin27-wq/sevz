. ./lib.sh
$A logcat -c
hook --es orb IDLE; sleep 2
hook --es setup "'freeze:1000@@chat'"; sleep 2
hook --es say "'switch to the lady voice'"; sleep 6; shot 30-voice-switch-lady
hook --es say "'switch to the gentleman voice'"; sleep 5
hook --es setup "'netcheck:https://openrouter.ai/api/v1/models@@netcheck:https://example.com/x@@netcheck:http://openrouter.ai/api/v1/models'"; sleep 12
hook --es setup "'pref:privateMode=true@@netcheck:https://openrouter.ai/api/v1/models'"; sleep 6
hook --es setup "'pref:privateMode=false'"; sleep 2
$A logcat -d -s SEVZ-TEST:I | grep -v "orb fps" > /workspace/sevz/test-shots/t3-voice-net-log.txt
bash t4.sh
