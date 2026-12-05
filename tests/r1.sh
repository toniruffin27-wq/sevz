. ./lib.sh
$A logcat -c
$A shell am start -n com.sourceai.sevz/.MainActivity >/dev/null; sleep 12
shot 100-v011-launch
$A shell input tap 382 1710; sleep 4     # Chat mode
shot 100b-chat-mode
