. ./lib.sh
$A logcat -c; hook; sleep 4
setup "pref:dailyCap=200.0@@clearTrusted@@code:2468@@dumpTrusted"; wait_log "setup: approval code set" 120; sleep 2
run_script t6a t6a.json "Cap test"
python3 drive.py t6a-plan.json 300
# revoke through the Command Center UI (hands not in use here, so uiautomator is fine)
$A shell am start -n com.sourceai.sevz/.CommandCenterActivity >/dev/null; sleep 10
for i in 1 2 3 4 5 6; do $A shell input swipe 540 1500 540 500 300; sleep 1; done; sleep 2
python3 -c "import drive; drive.act('shot:82-trusted-actions-list'); drive.tap('pay · Demo Shop*'); import time; time.sleep(4); drive.act('shot:83-revoke-dialog'); drive.tap('Revoke'); time.sleep(5); drive.act('shot:84-after-revoke')"
setup "dumpTrusted"; sleep 4
run_script t6b t6b.json "Revoke and lockout test"
python3 drive.py t6b-plan.json 400
$A logcat -d -s SEVZ-TEST:I SEVZ-SAMPLE:I | grep -v "orb fps" | grep -v "gate ui" > /workspace/sevz/test-shots/t6-cap-revoke-lockout-log.txt
echo T6DONE
