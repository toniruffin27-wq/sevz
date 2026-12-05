. ./lib.sh
$A logcat -c; hook; sleep 6
setup "pref:privateMode=true"; sleep 3
hook --es local "'Sevz, open Instagram.'"; sleep 6
hook --es local "'can you open settings please?'"; sleep 8
shot 110-local-open-settings
hook --es local "'Hey Sevz, launch the Clock app'"; sleep 8
shot 111-local-open-clock
hook --es local "'Sevz turn off power saving'"; sleep 8
shot 112-battery-saver-screen
hook; sleep 6; shot 113-private-mode-banner
setup "pref:privateMode=false"; sleep 3
hook --es local "'Sevz, could you open Instagram for me'"; sleep 6
hook --es local "'set an alarm for 7 and text mom'"; sleep 5
$A logcat -d -s SEVZ-TEST:I | grep -E "local|tool open_app|battery" > /workspace/sevz/test-shots/t9-local-commands-log.txt
echo T9DONE
