#!/usr/bin/env bash
# Runs inside the CI emulator. Results are reported as annotations so they can be read from the run.
set -u
PKG=com.kezmo.home
API=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
bad=0

encode() { sed -e 's/%/%25/g' | awk '{printf "%s%%0A", $0}'; }
note() { echo "::notice title=API $API $1::$(printf '%s\n' "$2" | encode)"; }
err() { echo "::error title=API $API $1::$(printf '%s\n' "$2" | encode)"; bad=1; }

crashes() {
    local found
    found=$(adb logcat -d | tr -d '\r' | grep -A30 -E "FATAL EXCEPTION|ANR in $PKG" | head -60)
    if echo "$found" | grep -q "$PKG"; then err "crash in $1" "$found"; fi
}

adb shell input keyevent 82
adb shell settings put system screen_off_timeout 600000

smoke() {
    adb shell pm clear $PKG >/dev/null
    adb shell appwidget grantbind --package $PKG --user 0 >/dev/null 2>&1 || true
    adb logcat -c
    local out
    local began=$SECONDS
    out=$(timeout 420 adb shell am instrument -w $PKG.test/$PKG.Smoke | tr -d '\r')
    echo "$out"
    if echo "$out" | grep -q "SMOKE ALL PASS"; then note "$1" "$(echo "$out" | tail -12)
took $((SECONDS - began))s"
    else err "$1" "took $((SECONDS - began))s, last steps:
$(adb logcat -d -s Smoke | tr -d '\r' | uniq | tail -12)
$(echo "$out" | head -80)"; fi
    crashes "$1"
}

adb install -r apks/app-debug.apk || err install "debug APK did not install"
adb install -r apks/app-debug-androidTest.apk || err install "test APK did not install"
smoke "normal screen"

# a small, low resolution screen like old budget phones
adb shell wm size 480x800
adb shell wm density 240
sleep 4
smoke "small screen 480x800"
adb shell wm size reset
adb shell wm density reset
sleep 4

# the APK the user will actually install
adb uninstall $PKG.test >/dev/null
adb uninstall $PKG >/dev/null
adb install apks/app-release.apk || err release "release APK did not install"
adb shell cmd package set-home-activity $PKG/.HomeActivity >/dev/null 2>&1 || true
adb logcat -c
# no "am start -W": on old Android it can wait forever for an already running activity
timeout 60 adb shell am start -n $PKG/.HomeActivity
sleep 12
adb shell input keyevent 3
sleep 6
top=$(adb shell dumpsys activity activities | tr -d '\r' | grep -E "mResumedActivity|topResumedActivity|mFocusedActivity" | head -3)
note "home button" "$top"

# how much is drawn while nobody touches the screen (Lite mode, default theme)
adb shell input keyevent 4   # closes the home app chooser that old Android shows
timeout 60 adb shell am start -n $PKG/.HomeActivity >/dev/null
sleep 8
adb shell dumpsys gfxinfo $PKG reset >/dev/null
sleep 20
frames=$(adb shell dumpsys gfxinfo $PKG | tr -d '\r' | grep -m1 "Total frames rendered")
memory=$(adb shell dumpsys meminfo $PKG | tr -d '\r' | grep -m1 -E "TOTAL")
note "idle" "20 seconds idle: $frames
memory: $memory
APK bytes: $(stat -c %s apks/app-release.apk)"
count=$(echo "$frames" | grep -oE "[0-9]+" | head -1)
if [ -n "$count" ] && [ "$count" -gt 40 ]; then err idle "home keeps redrawing while idle: $frames"; fi

# random taps and swipes
began=$SECONDS
monkey=$(timeout 300 adb shell monkey -p $PKG -s 7 --throttle 80 --pct-syskeys 0 -v 700 2>&1 | tr -d '\r')
if echo "$monkey" | grep -qE "// CRASH|// NOT RESPONDING"; then
    err monkey "$(echo "$monkey" | grep -A30 -E "// CRASH|// NOT RESPONDING" | head -50)"
else
    note monkey "$(echo "$monkey" | tail -3)
took $((SECONDS - began))s"
fi
crashes "release run"
exit $bad
