. ./lib.sh
$A logcat -c; hook; sleep 4
setup "pref:maxSteps=60@@pref:speakReplies=false@@pref:dailyCap=0.0@@pref:autoSend=true@@freeze:1000@@chat@@clearBodies@@clearTrusted@@clearSent@@code:2468@@vaultdemo"; wait_log "setup: vault entry DemoShop" 120; sleep 2
run_script t5 t5-pay-send.json "Payments and sending test"
python3 drive.py t5-plan.json 300
$A logcat -d -s SEVZ-TEST:I SEVZ-SAMPLE:I | grep -v "orb fps" > /workspace/sevz/test-shots/t5-pay-send-log.txt
setup "dumpTrusted@@dumpSent@@vaultcheck"; sleep 5
$A logcat -d -s SEVZ-TEST:I | grep -E "trusted|sent|vaultcheck|Sent" | grep -v "orb fps" > /workspace/sevz/test-shots/t5-dumps-log.txt
echo T5DONE
