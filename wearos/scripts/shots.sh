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

# ---- Watch face is inside the app (one APK) ----
adb shell pm grant app.rise.wear android.permission.ACTIVITY_RECOGNITION > "$OUT/grant_ar.txt" 2>&1
# ---- Seed what the app would have saved, so the complication has a challenge to show ----
TODAY=$(adb shell date +%F | tr -d '\r')
seed_prefs() {  # $1 = style to force (digital, classic, fitness)
  adb shell am force-stop app.rise.wear
  cat > /tmp/prefs.xml <<XML
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
<string name="token">0123456789abcdef0123456789abcdef0123456789abcdef</string>
<string name="cacheDate">$TODAY</string>
<string name="forceStyle">$1</string>
<int name="steps" value="4200" />
<string name="stepsDate">$TODAY</string>
<string name="cache">{&quot;challenge&quot;:{&quot;id&quot;:&quot;m1&quot;,&quot;title&quot;:&quot;10 push-ups&quot;,&quot;pillar&quot;:&quot;Body&quot;,&quot;description&quot;:&quot;x&quot;,&quot;xp&quot;:15,&quot;completed&quot;:false},&quot;streak&quot;:12,&quot;xp&quot;:240,&quot;done_count&quot;:2,&quot;total_count&quot;:5}</string>
</map>
XML
  adb push /tmp/prefs.xml /data/local/tmp/prefs.xml > /dev/null
  adb shell "run-as app.rise.wear sh -c 'mkdir -p shared_prefs && cp /data/local/tmp/prefs.xml shared_prefs/rise.xml'" > "$OUT/seed_$1.txt" 2>&1
}
seed_prefs digital
# ---- Drive the on-screen watch face picker ----
cat > /tmp/pick.py <<'PY'
import re, subprocess, sys
want = sys.argv[1]
xml = open("wear-shots/u.xml", encoding="utf-8", errors="ignore").read()
pri = [want, r"add watch face", r"add new"]
nodes = []
for m in re.finditer(r'<node[^>]*?>', xml):
    n = m.group(0)
    t = re.search(r' text="([^"]*)"', n); d = re.search(r' content-desc="([^"]*)"', n)
    b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
    label = ((t.group(1) if t else "") + " " + (d.group(1) if d else "")).strip().lower()
    if label and b: nodes.append((label, tuple(map(int, b.groups()))))
print("LABELS:", [l for l, _ in nodes][:25])
for pat in pri:
    for label, (l, tp, r, bt) in nodes:
        if re.search(pat, label):
            x, y = (l + r) // 2, (tp + bt) // 2
            if x > 330 or x < 50 or y > 340 or y < 30:
                continue
            print("TAP", pat, label, x, y)
            subprocess.run(["adb", "shell", "input", "tap", str(x), str(y)])
            sys.exit(0)
print("NOMATCH")
sys.exit(1)
PY

pick_face() {  # $1 = face name (lowercase), $2 = file prefix
  LOG="$OUT/pick_$2.txt"; : > "$LOG"
  adb shell input keyevent KEYCODE_BACK
  sleep 2
  adb shell am start -a android.intent.action.MAIN -c android.intent.category.HOME > /dev/null 2>&1
  sleep 4
  adb shell input swipe 192 192 192 192 2500
  sleep 3
  for i in $(seq 1 30); do
    adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1
    adb pull /sdcard/u.xml "$OUT/u.xml" >/dev/null 2>&1
    echo "--- step $i" >> "$LOG"
    if python3 /tmp/pick.py "$1" >> "$LOG" 2>&1; then
      :
    else
      if tail -3 "$LOG" | grep -q "'add'"; then adb shell input swipe 192 320 192 80 400; else adb shell input swipe 330 192 60 192 300; fi
    fi
    sleep 2
    if [ "$(grep -c "TAP $1" "$LOG")" -ge 2 ]; then
      sleep 4; shot "$2_awake"
      adb shell input keyevent KEYCODE_SLEEP; sleep 6; shot "$2_dim"; sleep 4; shot "$2_dim_b"; sleep 4; shot "$2_dim_c"; sleep 4; shot "$2_dim_d"
      adb shell input keyevent KEYCODE_WAKEUP; sleep 3
      return 0
    fi
  done
  shot "$2_notfound"
}
adb shell pm query-services -a android.service.wallpaper.WallpaperService > "$OUT/diag_services.txt" 2>&1
adb shell dumpsys package app.rise.wear | grep -iE "RiseWatchFace|Service|permission" | head -40 > "$OUT/diag_pkg.txt" 2>&1
setface() {  # $1 = style, $2 = file prefix
  seed_prefs $1
  adb shell am broadcast -a com.google.android.wearable.app.DEBUG_SURFACE --es operation set-watchface --ecn component app.rise.wear/app.rise.wear.RiseWatchFaceService > "$OUT/set_$2.txt" 2>&1
  sleep 3; adb shell input keyevent KEYCODE_WAKEUP; adb shell am start -a android.intent.action.MAIN -c android.intent.category.HOME > /dev/null 2>&1
  sleep 6; shot "$2_awake"
  adb shell input keyevent KEYCODE_SLEEP; sleep 6; shot "$2_dim"; sleep 4; shot "$2_dim_b"
  adb shell input keyevent KEYCODE_WAKEUP; sleep 3
}
setface digital 7_digital
setface classic 8_classic
setface fitness 9_fitness
adb logcat -d | grep -iE "RiseWatchFace|RiseRenderer|AndroidRuntime|FATAL" | tail -60 > "$OUT/face_log.txt"
# ---- Alerts: fire each nudge once from the saved challenge and record what was posted ----
adb root > "$OUT/alerts_root.txt" 2>&1; sleep 3
adb shell pm grant app.rise.wear android.permission.POST_NOTIFICATIONS >> "$OUT/alerts_root.txt" 2>&1
for n in 1 2 3; do
  adb shell am broadcast -n app.rise.wear/.AlertReceiver --ei slot $n --ez test true >> "$OUT/alerts_root.txt" 2>&1
  sleep 4
done
adb shell dumpsys notification --noredact | grep -E "pkg=app.rise.wear|android.title|android.text|vibrat|channel=|importance" | head -60 > "$OUT/alerts_dump.txt"
adb shell cmd statusbar expand-notifications > /dev/null 2>&1; sleep 3; shot "10_alerts"
# ---- Flash: start the flash screen directly and capture the neon pulse, then the message ----
adb shell input keyevent KEYCODE_WAKEUP; sleep 2
adb shell am start -n app.rise.wear/.FlashActivity --es head "Time to rise." --es body "Today: 10 push-ups. Nobody is coming." --ela pattern 0,1500 > "$OUT/flash_start.txt" 2>&1
sleep 0.5; shot "11_flash_on"; sleep 3; shot "11_flash_msg"
# ---- Daily sync slot: must run without posting a new alert ----
adb shell cmd notification cancel_all > /dev/null 2>&1
adb shell am broadcast -n app.rise.wear/.AlertReceiver --ei slot 4 --ez test true > "$OUT/sync_test.txt" 2>&1; sleep 4
adb shell dumpsys notification --noredact | grep -c "pkg=app.rise.wear.*id=[1-4] " >> "$OUT/sync_test.txt"
adb shell dumpsys alarm | grep -A3 "app.rise.wear" | head -30 > "$OUT/alarms.txt"
