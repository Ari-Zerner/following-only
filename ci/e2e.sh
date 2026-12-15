#!/bin/bash
# Runs on GitHub's throwaway emulator only. Installs the app and a stand-in for X's home screen (fixture, package
# com.twitter.android), turns the service on, and checks each case. Usage: e2e.sh APP_APK FIXTURE_APK OUTDIR
set -uo pipefail
APP=$1; FIX=$2; OUT=$3; mkdir -p "$OUT"; FAILED=0
case "$(adb get-serialno)" in emulator-*) ;; *) echo "not an emulator, refusing" >&2; exit 2 ;; esac
PKG=com.arizerner.followingonly
ok() { echo "ok   $1"; }
bad() { echo "FAIL $1"; FAILED=1; }
ui() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml; }
feed() { ui | grep -oE 'FEED: [A-Za-z ]+ presses=[0-9]+' | head -1; }
want() { local k s=""; for ((k = 0; k < $3; k++)); do s=$(feed); [[ $s =~ $2 ]] && { ok "$1"; return; }; sleep 1; done; bad "$1: $s"; adb exec-out screencap -p > "$OUT/fail-$(date +%s).png"; }
hold() { local k s=""; for ((k = 0; k < $3; k++)); do s=$(feed); [[ $s =~ $2 ]] || { bad "$1: $s"; return; }; sleep 1; done; ok "$1"; }
tap() {
    local b; b=$(ui | grep -oE "text=\"$1\"[^>]*bounds=\"[^\"]*\"" | head -1 | grep -oE '[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+' | tr -c '0-9\n' ' ')
    [ -n "$b" ] || { bad "no \"$1\" on screen"; return; }
    set -- $b; adb shell input tap $((($1 + $3) / 2)) $((($2 + $4) / 2))
}
home() { adb shell am start -W -S -n com.twitter.android/.Home --es mode "$1" >/dev/null; }

adb install -r "$APP" >/dev/null && adb install -r "$FIX" >/dev/null || { echo "install failed"; exit 1; }
adb shell settings put secure enabled_accessibility_services $PKG/$PKG.FollowingService
adb shell settings put secure accessibility_enabled 1
sleep 3

echo "== X's home opens on For you"
home normal; want "switches to Following" "FEED: Following" 8
adb exec-out screencap -p > "$OUT/home.png"
echo "== tapping For you"
tap "For you"; want "switches back to Following" "FEED: Following" 8
hold "stays on Following" "FEED: Following" 4

echo "== tabs that don't say which is selected"
home noselect; want "presses Following once" "FEED: Following presses=1" 8
hold "doesn't keep pressing" "presses=1" 4

echo "== Following can't be pressed (fail open)"
home stuck; want "tries" "presses=[1-9]" 8
sleep 8; s=$(feed); n=${s##*presses=}
[ "${n:-0}" -le 6 ] && ok "gives up after a few presses ($n)" || bad "kept pressing: $s"
sleep 20; s2=$(feed); [ "${s2##*presses=}" = "$n" ] && ok "leaves X alone during the back-off" || bad "pressed during back-off: $s2"

echo "== Explore's For You"
home explore; hold "is left alone" "FEED: For You" 6

echo "== app screen"
adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 2
ui > "$OUT/main.xml"; adb exec-out screencap -p > "$OUT/main.png"
grep -q "On. X" "$OUT/main.xml" && ok "shows On" || bad "status not On"
grep -q "Switched to Following" "$OUT/main.xml" && ok "shows the log" || bad "no log"
adb shell run-as $PKG cat files/log.txt > "$OUT/log.txt" 2>/dev/null

adb shell settings put secure enabled_accessibility_services '""'
adb shell am start -W -S -n $PKG/.MainActivity >/dev/null; sleep 2
ui | grep -q 'text="Off"' && ok "shows Off when turned off" || bad "status not Off"
adb exec-out screencap -p > "$OUT/main-off.png"
exit $FAILED
