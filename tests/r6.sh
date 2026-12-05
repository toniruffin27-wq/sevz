. ./lib.sh
$A install -r ../SourceAI-Sevz-v0.1.1.apk
$A shell am force-stop com.sourceai.sevz; sleep 2
$A shell am start -n com.sourceai.sevz/.MainActivity >/dev/null; sleep 15
shot 150-release-v011-launch
$A shell input tap 943 146; sleep 12
shot 151-release-settings-top
for i in 1 2 3 4; do $A shell input swipe 540 1500 540 700 400; sleep 2; done; sleep 3
shot 152-release-settings-brain
$A shell input swipe 540 1500 540 900 400; sleep 4
shot 153-release-settings-brain2
echo R6DONE
