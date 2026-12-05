. ./lib.sh
utter() { $A shell am broadcast -n com.sourceai.sevz/.TestReceiver --es utter "'$1'" >/dev/null; }
uit() { python3 -c "import drive,sys; drive.tap(sys.argv[1])" "$1"; }
$A install -r ../app/build/outputs/apk/debug/app-debug.apk
$A logcat -c
hook; sleep 8; setup "svcstop"; sleep 4
setup "pinwidget"; sleep 8; shot 130-pin-widget-dialog
uit "Add automatically"; sleep 6
$A shell input keyevent 3; sleep 6; shot 131-widget-on-home-not-listening
uit "Talk"; sleep 15; shot 132-talk-opened-sevz-listening
$A shell input keyevent 3; sleep 6; shot 133-widget-listening
uit "Mute"; sleep 6; shot 134-widget-muted
uit "Unmute"; sleep 5
utter "Sevz, open the clock app"; sleep 10
$A shell input keyevent 3; sleep 6; shot 135-widget-last-reply
uit "Stop"; sleep 6; shot 136-widget-stopped
hook; sleep 6; setup "pintalk"; sleep 8; uit "Add automatically"; sleep 6
$A shell input keyevent 3; sleep 6; shot 137-talk-widget-on-home
python3 -c "import drive; drive.tap('Talk to Sevz')"; sleep 15; shot 138-talk-widget-opened-listening
$A shell input keyevent 3; sleep 4
$A shell cmd statusbar add-tile com.sourceai.sevz/.SevzTile; sleep 4
$A shell cmd statusbar click-tile com.sourceai.sevz/.SevzTile; sleep 8; shot 139-tile-click-when-on
$A shell cmd statusbar expand-settings; sleep 5; shot 140-qs-tile-off
$A shell cmd statusbar collapse; sleep 2
$A shell cmd statusbar click-tile com.sourceai.sevz/.SevzTile; sleep 15; shot 141-tile-click-opens-sevz-listening
$A shell input keyevent 3; sleep 3; $A shell cmd statusbar expand-settings; sleep 5; shot 142-qs-tile-on; $A shell cmd statusbar collapse
$A logcat -d -s SEVZ-TEST:I | grep -E "widget|tile|talk intent|service (started|stopped|muted|reply)|pin request" > /workspace/sevz/test-shots/t11-widgets-log.txt
echo T11DONE
