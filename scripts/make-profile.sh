#!/usr/bin/env bash
# Records the baseline and startup profiles: the list of code Android compiles ahead of time, so Orbit
# is quick from its first launch. Run it after larger UI changes, with one unlocked phone (Android 13+)
# connected. It only ever touches Orbit dev, and leaves it installed with sample data.
#
#   ./gradlew assembleDev assembleDevProfile && scripts/make-profile.sh
set -eu
cd "$(git rev-parse --show-toplevel)"
export MSYS_NO_PATHCONV=1
ADB="${ADB:-${LOCALAPPDATA:-}/Android/Sdk/platform-tools/adb.exe}"
PKG=com.gurnoor.orbit.dev                       # never the real app
ACT=$PKG/com.gurnoor.orbit.MainActivity
OUT=app/src/main/baselineProfiles
APK=app/build/outputs/apk

in_front() { "$ADB" shell dumpsys window | grep mCurrentFocus | grep -q "$PKG/" || { echo "Orbit dev isn't in front (locked?). Stopped."; exit 1; }; }
# Taps the first element whose text or description is exactly $1.
tap() {
  in_front
  local b
  b=$("$ADB" shell "uiautomator dump /sdcard/orbit_ui.xml >/dev/null 2>&1; cat /sdcard/orbit_ui.xml; rm -f /sdcard/orbit_ui.xml" |
    grep -oE "(text|content-desc)=\"$1\"[^>]*bounds=\"[^\"]*\"" | head -1 | sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]"/\1 \2 \3 \4/')
  [ -n "$b" ] || { echo "  (no \"$1\" on screen, skipped)"; return 0; }
  # shellcheck disable=SC2086
  set -- $b
  "$ADB" shell input tap $((($1 + $3) / 2)) $((($2 + $4) / 2)); sleep 1.2
}
scroll() { in_front; "$ADB" shell "for i in 1 2 3; do input swipe 540 1600 540 500 200; sleep 0.5; done; for i in 1 2 3; do input swipe 540 600 540 1700 200; sleep 0.5; done"; }
start() { "$ADB" shell "am force-stop $PKG; am start -W -n $ACT >/dev/null; sleep 3"; }
back() { in_front; "$ADB" shell input keyevent KEYCODE_BACK; sleep 1; }
menu() { tap "Open menu"; tap "$1"; }
dump() {
  "$ADB" shell "am force-stop $PKG; sleep 1; cmd package compile -m speed-profile -f $PKG >/dev/null; pm dump-profiles --dump-classes-and-methods $PKG >/dev/null"
  "$ADB" shell cat "/data/misc/profman/$PKG-primary.prof.txt" | tr -d '\r' | sort -u > "$1"
  echo "$1: $(wc -l < "$1") lines"
}

"$ADB" install -r "$APK/dev/app-dev.apk" >/dev/null
"$ADB" shell "am start -W -n $ACT --ez orbit_seed true >/dev/null; sleep 14"
"$ADB" install -r "$APK/devProfile/app-devProfile.apk" >/dev/null
"$ADB" shell "cmd package compile --reset $PKG" >/dev/null
mkdir -p "$OUT"

echo "Start only"
for _ in 1 2 3; do start; done
dump "$OUT/startup-prof.txt"

echo "Everyday use"
start; scroll
for t in Log Dump Today; do tap $t; scroll; done
for m in "Kept notes" Phone Commitments Decisions Settings "Daily log" "Plan tomorrow"; do menu "$m"; scroll; done
start; tap Plan; start
menu "Kept notes"; tap "New note"; back; back
start; "$ADB" shell "for i in 1 2 3; do input swipe 540 1600 540 500 200; sleep 0.5; done"; tap "Shape your day"; back
dump "$OUT/baseline-prof.txt"
