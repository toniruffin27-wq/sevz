. ./lib.sh
$A shell input tap 670 1710; sleep 3
$A shell input text "Hello%sSevz,%sare%syou%sthere?"; sleep 3
$A shell input keyevent 111; sleep 2
date +%T; $A shell input tap 943 1710; echo SENT
sleep 60; shot 101-v011-real-reply-default; echo SHOT1
sleep 30; shot 101b-v011-real-reply-default; echo SHOT2
$A logcat -d | grep -iE "sevz|AndroidRuntime" | grep -v "orb fps" > /workspace/sevz/test-shots/r2-logcat.txt
