. ./lib.sh
$A shell am start -n com.sourceai.sevz/.MainActivity >/dev/null; sleep 10; $A shell input keyevent 4; sleep 2; $A shell am start -n com.sourceai.sevz/.MainActivity >/dev/null; sleep 6; $A shell input tap 943 146; sleep 12; shot 103a-settings-top
for i in 1 2 3; do $A shell input swipe 540 1500 540 900 300; sleep 2; done; sleep 3
shot 103-settings-brain-key-masked
$A shell input swipe 540 1500 540 900 300; sleep 4
shot 103b-settings-privacy-toggle
echo DONE
