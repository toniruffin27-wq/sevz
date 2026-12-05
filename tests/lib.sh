. /workspace/tools/env.sh
A="$ANDROID_HOME/platform-tools/adb -s emulator-5556"
SHOTS=/workspace/sevz/test-shots
LOG=/workspace/sevz/test-shots/logcat-tests.txt
hook() { $A shell am start -n com.sourceai.sevz/.MainActivity -a com.sourceai.sevz.TEST "$@" >/dev/null; }
setup() { hook --es setup "'$1'"; }
run_script() { # name jsonfile say
  $A push "$2" /sdcard/Download/sevz-test/$1.json >/dev/null
  hook --es scriptFile /sdcard/Download/sevz-test/$1.json --es say "'$3'"
}
wait_log() { # pattern timeout
  local t=${2:-60}; for i in $(seq 1 $t); do if $A logcat -d -s SEVZ-TEST:I SEVZ-SAMPLE:I | grep -q -E "$1"; then return 0; fi; sleep 1; done; echo "TIMEOUT waiting for: $1"; return 1; }
shot() { $A exec-out screencap -p > $SHOTS/$1.png; }
ui_dump() { $A shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; $A shell cat /sdcard/ui.xml; }
tap_text() { # exact text or content-desc ("Foo*" = prefix)
  local xml; xml=$(ui_dump)
  local xy; xy=$(python3 /workspace/sevz/tests/tap.py "$1" "$xml")
  if [ -z "$xy" ]; then echo "NOT FOUND on screen: '$1'"; return 1; fi
  $A shell input tap $xy; echo "tapped '$1' at $xy"
}
type_into_focused() { $A shell input text "$1"; }
