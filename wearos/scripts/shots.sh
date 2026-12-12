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
adb shell pm grant com.rise.dailypeak android.permission.POST_NOTIFICATIONS || true
adb shell am start -W -n com.rise.dailypeak/app.rise.wear.MainActivity
for i in $(seq 1 40); do
  if adb shell dumpsys window | grep -E "mCurrentFocus" | grep -q "com.rise.dailypeak"; then break; fi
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
CLASSICAPK=$(find wearos-apk -path "*face-classic/build*" -name "*.apk" | head -1)
adb install -r "$CLASSICAPK" > "$OUT/classic_install.txt" 2>&1
FITAPK=$(find wearos-apk -path "*face-fitness/build*" -name "*.apk" | head -1)
adb install -r "$FITAPK" > "$OUT/fitness_install.txt" 2>&1
adb shell pm grant app.rise.wear.face.fitness android.permission.BODY_SENSORS > "$OUT/fitness_grant.txt" 2>&1
adb shell pm list packages | grep rise > "$OUT/packages.txt"
adb shell cmd package resolve-activity --brief app.rise.wear.face.digital > "$OUT/face_resolve.txt" 2>&1
# ---- Seed what the app would have saved, so the complication has a challenge to show ----
adb shell am force-stop com.rise.dailypeak
TODAY=$(adb shell date +%F | tr -d '\r')
cat > /tmp/prefs.xml <<XML
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
<string name="token">0123456789abcdef0123456789abcdef0123456789abcdef</string>
<string name="cacheDate">$TODAY</string>
<string name="cache">{&quot;challenge&quot;:{&quot;id&quot;:&quot;m1&quot;,&quot;title&quot;:&quot;10 push-ups&quot;,&quot;pillar&quot;:&quot;Body&quot;,&quot;description&quot;:&quot;x&quot;,&quot;xp&quot;:15,&quot;completed&quot;:false},&quot;streak&quot;:12,&quot;xp&quot;:240}</string>
</map>
XML
adb push /tmp/prefs.xml /data/local/tmp/prefs.xml
adb shell "run-as com.rise.dailypeak sh -c 'mkdir -p shared_prefs && cp /data/local/tmp/prefs.xml shared_prefs/rise.xml'" > "$OUT/seed.txt" 2>&1
# ---- App screens with the seeded data (offline, so the fake token is not rejected) ----
adb shell svc wifi disable > /dev/null 2>&1; adb shell svc data disable > /dev/null 2>&1
adb shell input keyevent KEYCODE_WAKEUP
adb shell am start -W -n com.rise.dailypeak/app.rise.wear.MainActivity > /dev/null 2>&1
sleep 6
shot app_1_face
tap_text "push-ups"
sleep 2
shot app_2_detail
adb shell input swipe 190 300 190 80 300
sleep 1
shot app_2b_detail_scrolled
tap_text "MARK DONE"
sleep 1
shot app_3_done
sleep 3
shot app_4_after
adb shell am force-stop com.rise.dailypeak
adb shell svc wifi enable > /dev/null 2>&1; adb shell svc data enable > /dev/null 2>&1
adb shell "run-as com.rise.dailypeak sh -c 'cp /data/local/tmp/prefs.xml shared_prefs/rise.xml'" > /dev/null 2>&1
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
pick_face "rise digital" 7_digital
pick_face "rise classic" 8_classic
pick_face "rise fitness" 9_fitness
adb logcat -d | grep -iE "face.digital|face.classic|DeclarativeWatchFace|FavoriteOperation" | tail -60 > "$OUT/face_log.txt"
# ---- Alerts: fire each nudge once from the saved challenge and record what was posted ----
adb root > "$OUT/alerts_root.txt" 2>&1; sleep 3
adb shell pm grant com.rise.dailypeak android.permission.POST_NOTIFICATIONS >> "$OUT/alerts_root.txt" 2>&1
for n in 1 2 3; do
  adb shell am broadcast -n com.rise.dailypeak/app.rise.wear.AlertReceiver --ei slot $n --ez test true >> "$OUT/alerts_root.txt" 2>&1
  sleep 4
done
adb shell dumpsys notification --noredact | grep -E "pkg=com.rise.dailypeak|android.title|android.text|vibrat|channel=|importance" | head -60 > "$OUT/alerts_dump.txt"
adb shell cmd statusbar expand-notifications > /dev/null 2>&1; sleep 3; shot "10_alerts"
# ---- Flash: start the flash screen directly and capture the neon pulse, then the message ----
adb shell input keyevent KEYCODE_WAKEUP; sleep 2
adb shell am start -n com.rise.dailypeak/app.rise.wear.FlashActivity --es head "Time to rise." --es body "Today: 10 push-ups. Nobody is coming." --ela pattern 0,1500 > "$OUT/flash_start.txt" 2>&1
sleep 0.5; shot "11_flash_on"; sleep 3; shot "11_flash_msg"
# ---- Daily sync slot: must run without posting a new alert ----
adb shell cmd notification cancel_all > /dev/null 2>&1
adb shell am broadcast -n com.rise.dailypeak/app.rise.wear.AlertReceiver --ei slot 4 --ez test true > "$OUT/sync_test.txt" 2>&1; sleep 4
adb shell dumpsys notification --noredact | grep -c "pkg=com.rise.dailypeak.*id=[1-4] " >> "$OUT/sync_test.txt"
adb shell dumpsys alarm | grep -A3 "com.rise.dailypeak" | head -30 > "$OUT/alarms.txt"
