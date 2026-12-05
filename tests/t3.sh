. ./lib.sh
$A logcat -c; hook; sleep 5
for st in IDLE LISTENING THINKING RESPONDING; do
  case $st in LISTENING) ex="--ef level 8.0 --es heard 'Sevz, what is on my calendar'";; RESPONDING) ex="--ez pulse true --es cap 'Good evening, Kate. Everything is in order.'";; *) ex="";; esac
  eval hook --es setup "'voice@@hideSteps@@unfreeze'" --es orb $st $ex; sleep 6; shot orb-$st
done
# responding frame sequence
for i in 1 2 3 4 5 6; do shot orb-RESPONDING-frame$i; done
hook --es orb IDLE; sleep 2
hook --es setup "'freeze:1000@@chat'"; sleep 2
hook --es scriptFile /dev/null --es say "'switch to the lady voice'"; sleep 6; shot 30-voice-switch-lady
hook --es say "'switch to the gentleman voice'"; sleep 6
hook --es setup "'netcheck:https://openrouter.ai/api/v1/models@@netcheck:https://example.com/x@@netcheck:http://openrouter.ai/api/v1/models'"; sleep 12
hook --es setup "'pref:privateMode=true@@netcheck:https://openrouter.ai/api/v1/models'"; sleep 6
hook --es setup "'pref:privateMode=false'"; sleep 2
$A logcat -d -s SEVZ-TEST:I | grep -v "orb fps" > /workspace/sevz/test-shots/t3-orb-voice-net-log.txt
$A logcat -d -s SEVZ-TEST:I | grep "orb fps" | tail -8 >> /workspace/sevz/test-shots/t3-orb-voice-net-log.txt
