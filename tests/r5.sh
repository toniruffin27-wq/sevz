. ./lib.sh
$A logcat -c
$A shell am start -n com.sourceai.sevz/.MainActivity >/dev/null; sleep 12
$A shell input tap 670 1710; sleep 4
$A shell input text "hi"; sleep 6
shot 104a-typed
date +%T; $A shell input tap 943 936; echo SENT
sleep 45; shot 104-v011-real-reply; echo SHOT1
sleep 30; shot 104b-v011-real-reply; echo SHOT2
