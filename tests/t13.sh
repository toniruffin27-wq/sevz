. ./lib.sh
uit() { python3 -c "import drive,sys; drive.tap(sys.argv[1])" "$1"; }
sfind() { python3 -c "import drive,sys; drive.sfind(sys.argv[1])" "$1"; }
stap() { python3 -c "import drive,sys; drive.stap(sys.argv[1])" "$1"; }
openbrain() {  # open Settings and scroll to the Brain section
  $A shell am start -n com.sourceai.sevz/.MainActivity >/dev/null; sleep 8; $A shell input tap 943 146; sleep 10
  }
restart() { $A shell am force-stop com.sourceai.sevz; sleep 3; $A shell am start -n com.sourceai.sevz/.MainActivity >/dev/null; sleep 12; }
$A logcat -c
hook; sleep 6; setup "svcstop@@clearBodies@@pref:speakReplies=false@@chat"; sleep 4
echo "--- pick Nemotron Ultra in the model picker"
openbrain; sfind "Model:*"; sleep 1; shot 170-brain-before; uit "Model:*"; sleep 4; shot 171-model-picker; uit "Nemotron 3 Ultra*"; sleep 4; shot 172-picked-nemotron
restart; shot 173-after-restart-nemotron-status
echo "--- request A (real): Nemotron + privacy ON, at most 2 tries"
hook --ez real true; sleep 4; setup "pref:maxModelTries=2"; sleep 3
hook --ez real true --es say "'Reply with just the word ready.'"; wait_log "reply:" 240; sleep 3; shot 174-request-A-fallback
$A logcat -d -s SEVZ-TEST:I | grep -E "reply:|fallback|model|refused|tool" > /workspace/sevz/test-shots/t13-model-log-A.txt; $A logcat -c
echo "--- pick Gemma, restart, privacy OFF"
openbrain; stap "Model:*"; sleep 4; uit "Gemma 4 31B*"; sleep 4; shot 175-picked-gemma
restart; shot 176-after-restart-gemma-status
openbrain; sfind "Only use providers that don't train on my data"; sleep 1; shot 177-privacy-toggle-before
stap "Only use providers that don't train on my data"; sleep 4; shot 178-privacy-toggle-off
restart
echo "--- request B (real): Gemma + privacy OFF, 1 try"
hook --ez real true; sleep 4; setup "pref:maxModelTries=1"; sleep 3
hook --ez real true --es say "'Reply with just the word ready.'"; wait_log "reply:" 240; sleep 3; shot 179-request-B
echo "--- privacy back ON"
openbrain; stap "Only use providers that don't train on my data"; sleep 4; shot 180-privacy-back-on
setup "pref:maxModelTries=3"; sleep 2
$A shell run-as com.sourceai.sevz cat files/test-bodies.log > /workspace/sevz/test-shots/t13-request-bodies.log
$A shell run-as com.sourceai.sevz cat shared_prefs/sevz.xml | grep -E '"model"|noTraining|denyFail' > /workspace/sevz/test-shots/t13-prefs.txt
$A logcat -d -s SEVZ-TEST:I | grep -E "reply:|fallback|model|refused" > /workspace/sevz/test-shots/t13-model-log-B.txt
echo T13DONE
