#!/usr/bin/env bash
# Runs inside the Wear OS emulator: installs the app, walks through the screens, saves screenshots.
set -x
OUT=wear-shots
mkdir -p "$OUT"
APK=$(find wearos-apk -path "*app/build*" -name "*.apk" | head -1)
FACEAPK=$(find wearos-apk -path "*face/build*" -name "*.apk" | head -1)
adb install -r "$APK"
adb shell dumpsys battery unplug
adb shell dumpsys battery set level 80
sleep 3
adb shell input keyevent KEYCODE_WAKEUP
adb shell am start -W -n app.rise.wear/.MainActivity
for i in $(seq 1 40); do
  if adb shell dumpsys window | grep -E "mCurrentFocus" | grep -q "app.rise.wear"; then break; fi
  sleep 3
done
adb shell dumpsys window | grep -E "mCurrentFocus|mFocusedApp" > "$OUT/focus.txt"
adb logcat -d -s AndroidRuntime:E ActivityManager:W > "$OUT/log.txt" 2>&1
sleep 5

shot() { adb exec-out screencap -p > "$OUT/$1.png"; }

tap_text() {
  adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1
  adb pull /sdcard/u.xml "$OUT/u.xml" >/dev/null 2>&1
  python3 - "$1" <<'PY'
import re, subprocess, sys
want = sys.argv[1].lower()
xml = open("wear-shots/u.xml", encoding="utf-8", errors="ignore").read()
for m in re.finditer(r'<node[^>]*?>', xml):
    n = m.group(0)
    t = re.search(r' text="([^"]*)"', n)
    d = re.search(r' content-desc="([^"]*)"', n)
    label = ((t.group(1) if t else "") + " " + (d.group(1) if d else "")).lower()
    b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
    if want in label and b:
        l, tp, r, bt = map(int, b.groups())
        x, y = (l + r) // 2, (tp + bt) // 2
        print("tap", x, y)
        subprocess.run(["adb", "shell", "input", "tap", str(x), str(y)])
        sys.exit(0)
print("NOT FOUND:", want)
PY
}

shot 1_face
tap_text "push-ups"
sleep 2
shot 2_detail
tap_text "MARK DONE"
sleep 1
shot 3_done
sleep 3
shot 4_face_after
adb shell wm size > "$OUT/size.txt"

# ---- Watch face ----
adb install -r "$FACEAPK" > "$OUT/face_install.txt" 2>&1
adb shell pm list packages | grep rise > "$OUT/packages.txt"
adb shell cmd package resolve-activity --brief app.rise.wear.face.digital > "$OUT/face_resolve.txt" 2>&1
DBG="com.google.android.wearable.app.DEBUG_SURFACE"
for OP in list-watchfaces help get-watchface; do
  echo "== op $OP" >> "$OUT/face_set.txt"
  adb shell am broadcast -a $DBG --es operation $OP >> "$OUT/face_set.txt" 2>&1
done
n=0
for COMP in \
  "app.rise.wear.face.digital/com.google.wear.watchface.runtime.DeclarativeWatchFaceRuntime0" \
  "app.rise.wear.face.digital/com.google.wear.watchface.runtime.DeclarativeWatchFaceRuntime1" \
  "com.google.wear.watchface.runtime/com.google.wear.watchface.runtime.DeclarativeWatchFaceRuntime0" \
  "com.google.wear.watchface.runtime/com.google.wear.watchface.runtime.DeclarativeWatchFaceRuntime1"; do
  n=$((n+1))
  echo "== $COMP" >> "$OUT/face_set.txt"
  adb shell am broadcast -a $DBG --es operation set-watchface --ecn component "$COMP" >> "$OUT/face_set.txt" 2>&1
  adb shell am broadcast -a $DBG --es operation set-watchface --es package app.rise.wear.face.digital --ecn component "$COMP" >> "$OUT/face_set.txt" 2>&1
  sleep 3
  adb shell input keyevent KEYCODE_HOME
  sleep 3
  shot 5_watchface_$n
done
adb logcat -d | grep -iE "face.digital|DeclarativeWatchFace|FavoriteOperation" | tail -60 > "$OUT/face_log.txt"
