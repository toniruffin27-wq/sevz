. ./lib.sh
$A logcat -c; hook; sleep 4
setup 'pref:howToRespond=HOWTO-MARKER-7731: keep replies under three sentences.@@pref:rulesAlways=RULE-ALWAYS-5512: always call me Kate.@@pref:rulesNever=RULE-NEVER-8840: never use emoji.@@clearJobs@@job:Morning brief|good morning sevz|1. device_info for battery. 2. auto-send to Seller in Demo Shop: Good morning!@@clearTrusted@@clearBodies'; sleep 6
run_script t7 t7-job.json "Good morning Sevz"
python3 drive.py t7-plan.json 300
$A logcat -d -s SEVZ-TEST:I SEVZ-SAMPLE:I | grep -v "orb fps" > /workspace/sevz/test-shots/t7-job-log.txt
$A shell run-as com.sourceai.sevz cat files/test-bodies.log > /workspace/sevz/test-shots/t7-request-bodies.log
echo T7DONE; true
# auto-send master switch OFF -> every send needs a tap (trusted recipient or not)
$A logcat -c; setup "pref:autoSend=false"; sleep 4
run_script t8 t8-off.json "Auto-send off test"
python3 drive.py t8-plan.json 300
$A logcat -d -s SEVZ-TEST:I SEVZ-SAMPLE:I | grep -v "orb fps" | grep -v "gate ui" > /workspace/sevz/test-shots/t8-autosend-off-log.txt
setup "pref:autoSend=true"; sleep 3
echo T8DONE
