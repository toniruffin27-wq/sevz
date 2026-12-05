. ./lib.sh
$A logcat -c
$A shell am start -n com.sourceai.sevz/.MainActivity >/dev/null; sleep 12
shot 102a-before
$A shell input tap 670 1710; sleep 4
$A shell input text "Hello%sSevz,%sare%syou%sthere?"; sleep 4
shot 102b-typed
date +%T; $A shell input tap 943 936; echo SENT
sleep 50; shot 101-v011-real-reply-default; echo SHOT1
sleep 40; shot 101b-v011-real-reply-default; echo SHOT2
$A logcat -d | grep -iE "sevz" | grep -v "orb fps" > /workspace/sevz/test-shots/r3-logcat.txt
