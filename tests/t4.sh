. ./lib.sh
$A logcat -c; hook; sleep 4; setup "pref:maxSteps=40@@pref:speakReplies=false@@freeze:1000@@chat@@clearBodies"; sleep 3
run_script t4 t4-hands.json "Hands test"
wait_log "hands: tap 'Sign in'" 200; sleep 3; shot 40-hands-demoshop-signin-tapped
wait_log "hands: tap 'Display'" 200; sleep 4; shot 42-hands-settings-display
wait_log "reply:" 200; sleep 2; shot 43-hands-flow-done
$A logcat -d -s SEVZ-TEST:I SEVZ-SAMPLE:I | grep -v "orb fps" > /workspace/sevz/test-shots/t4-hands-log.txt
