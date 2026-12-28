#!/usr/bin/env bash
# Runs inside the emulator. Proves the floating bubble works the way a real phone would use it:
# the app is NOT in the foreground, the daily alarm path starts the service, the bubble sits over
# another app, a tap opens the card, DONE closes everything.
APK=${1:-RISE.apk}
PKG=com.rise.dailypeak
OUT=bubble-shots
mkdir -p $OUT
FAIL=0
ok()   { echo "PASS: $1"; }
bad()  { echo "FAIL: $1"; FAIL=1; }
shot() { adb exec-out screencap -p > "$OUT/$1.png"; }


setprefs() {  # $1 = extra xml lines; writes the setting the Profile switch would write
  NOWMS=$(adb shell date +%s%3N | tr -d '\r'); DAY=$(adb shell date +%F | tr -d '\r')
  PLAN="    <string name=\"plan_date\">$DAY</string>\n    <long name=\"t0\" value=\"$((NOWMS+${T0OFF:--60000}))\" />\n    <long name=\"t1\" value=\"$((NOWMS+7200000))\" />\n    <boolean name=\"f0\" value=\"false\" />\n    <boolean name=\"f1\" value=\"false\" />\n"
  printf "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n    <boolean name=\"enabled\" value=\"true\" />\n    <int name=\"day\" value=\"76\" />\n%b%b</map>\n" "$PLAN" "$1" > /tmp/rise_prefs.xml
  adb push /tmp/rise_prefs.xml /data/local/tmp/rise_prefs.xml >/dev/null
  adb shell chmod 644 /data/local/tmp/rise_prefs.xml
  adb shell am force-stop $PKG
  adb shell "run-as $PKG sh -c 'mkdir -p shared_prefs && cp /data/local/tmp/rise_prefs.xml shared_prefs/rise_bubble.xml'"
}

adb install -r -g "$APK" || { echo "install failed"; exit 1; }
adb logcat -c
adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow
adb shell settings put global window_animation_scale 0

# 1. app starts with the new plugin registered, no crash
adb shell am start -n $PKG/.MainActivity
sleep 12
shot 0_app_started
if adb shell pidof $PKG >/dev/null; then ok "app is running with the bubble plugin"; else bad "app crashed on start"; fi
adb logcat -d | grep -i "RiseBubble" | head -5
if adb logcat -d | grep -q "FATAL EXCEPTION"; then bad "fatal exception at start"; adb logcat -d | grep -A15 "FATAL EXCEPTION" | head -40; fi

# 2. turn the setting on (what the Profile switch will do) and move the app to the background
setprefs ""
adb shell input keyevent KEYCODE_HOME
sleep 2
adb shell input keyevent KEYCODE_HOME
sleep 2

# 2b. a person's own avatar: a solid blue square stands in for it; the bubble must show blue, not the default picture
python3 - <<'PY'
import struct, zlib
def png(w,h,rgb):
    raw=b''.join(b'\x00'+bytes(rgb)*w for _ in range(h))
    def ch(t,d): 
        c=struct.pack('>I',len(d))+t+d
        return c+struct.pack('>I',zlib.crc32(t+d)&0xffffffff)
    return b'\x89PNG\r\n\x1a\n'+ch(b'IHDR',struct.pack('>IIBBBBB',w,h,8,2,0,0,0))+ch(b'IDAT',zlib.compress(raw))+ch(b'IEND',b'')
open('/tmp/own_avatar.png','wb').write(png(128,128,(0,0,255)))
PY
adb push /tmp/own_avatar.png /data/local/tmp/own_avatar.png >/dev/null
adb shell chmod 644 /data/local/tmp/own_avatar.png
adb shell "run-as $PKG sh -c 'mkdir -p files && cp /data/local/tmp/own_avatar.png files/bubble_avatar.png'"

# 3. the alarm path: broadcast exactly what AlarmManager sends
adb shell run-as $PKG am broadcast --user 0 -a com.rise.dailypeak.BUBBLE_SHOW -n $PKG/.BubbleReceiver
sleep 4
shot 1_bubble_over_settings
if adb shell dumpsys activity services $PKG | grep -q BubbleService; then ok "bubble service is running"; else bad "bubble service not running"; fi
if adb shell dumpsys window windows | grep -q "$PKG"; then ok "bubble window exists"; else bad "no bubble window"; fi

echo "--- window frames"; adb shell dumpsys window windows | grep -A40 "Window #.*Window{.*$PKG" | head -60
if adb shell "run-as $PKG cat shared_prefs/rise_bubble.xml" | grep -q 'name="f0" value="true"'; then ok "morning slot marked as used"; else bad "slot not marked used"; fi
if adb shell "run-as $PKG cat shared_prefs/rise_bubble.xml" | grep -q 'name="f1" value="false"'; then ok "afternoon slot still waiting"; else bad "afternoon slot was used too"; fi
python3 - <<'PY' && ok "bubble shows the person's own avatar" || bad "bubble did not show the own avatar"
import sys
from PIL import Image
im=Image.open('bubble-shots/1_bubble_over_settings.png').convert('RGB')
W,H=im.size
# bubble centre: right edge, a third of the way down (see the tap maths below)
import subprocess
x=int(W-0.5*64*W/411-8*W/411*1.0-0)  # approximate; scan a small box for blue
found=0
for yy in range(int(H/3), int(H/3)+int(140*W/411)):
    for xx in range(W-int(80*W/411), W-int(10*W/411)):
        r,g,b=im.getpixel((xx,yy))
        if b>200 and r<60 and g<60: found+=1
print('blue pixels',found)
sys.exit(0 if found>800 else 1)
PY
# 4. tap the bubble: it sits at the right edge, a third of the way down
SIZE=$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1)
W=${SIZE%x*}; H=${SIZE#*x}
DEN=$(adb shell wm density | grep -oE '[0-9]+' | tail -1)
BS=$(( 64 * DEN / 160 )); M=$(( 8 * DEN / 160 ))
TX=$(( W - BS - M + BS / 2 )); TY=$(( H / 3 + BS / 2 ))
adb shell input tap $TX $TY
sleep 2
shot 2_card_open
adb shell uiautomator dump --windows /sdcard/ui.xml >/dev/null 2>&1
adb pull /sdcard/ui.xml $OUT/ui.xml >/dev/null 2>&1
echo "--- ui texts"; grep -oE '(text|package)="[^"]*"' $OUT/ui.xml | sort | uniq -c | sort -rn | head -25
if grep -q "CHECK IN" $OUT/ui.xml 2>/dev/null; then ok "card shows CHECK IN"; else bad "card text not found"; fi
if grep -q "Day 76" $OUT/ui.xml 2>/dev/null; then ok "card shows Day 76"; else bad "day not on card"; fi

# 5. press DONE
BOUNDS=$(grep -oE 'text="DONE"[^>]*bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' $OUT/ui.xml | grep -oE '\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]' | head -1)
if [ -n "$BOUNDS" ]; then
  read X1 Y1 X2 Y2 <<<$(echo "$BOUNDS" | tr -c '0-9\n' ' ')
  adb shell input tap $(( (X1+X2)/2 )) $(( (Y1+Y2)/2 ))
else bad "DONE button not found"; fi
sleep 3
shot 3_after_done
if adb shell dumpsys activity services $PKG | grep -q BubbleService; then bad "service still running after DONE"; else ok "service stopped after DONE"; fi
if adb shell "run-as $PKG cat shared_prefs/rise_bubble.xml" | grep -q done_date; then ok "answer saved for today"; else bad "answer not saved"; fi

# 6. DONE today means the alarm must not show it again today
adb shell run-as $PKG am broadcast --user 0 -a com.rise.dailypeak.BUBBLE_SHOW -n $PKG/.BubbleReceiver
sleep 3
if adb shell dumpsys activity services $PKG | grep -q BubbleService; then bad "bubble came back after DONE"; else ok "no repeat after DONE"; fi

# 7. overlay permission off: nothing is drawn
setprefs ""
adb shell appops set $PKG SYSTEM_ALERT_WINDOW deny
adb shell run-as $PKG am broadcast --user 0 -a com.rise.dailypeak.BUBBLE_SHOW -n $PKG/.BubbleReceiver
sleep 3
if adb shell dumpsys activity services $PKG | grep -q BubbleService; then bad "bubble shown without permission"; else ok "nothing drawn without the permission"; fi

# 8. nothing due (first slot is an hour away, second later): the alarm must not show anything
adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow
T0OFF=3600000 setprefs ""
adb shell run-as $PKG am broadcast --user 0 -a com.rise.dailypeak.BUBBLE_SHOW -n $PKG/.BubbleReceiver
sleep 3
if adb shell dumpsys activity services $PKG | grep -q BubbleService; then bad "bubble shown when nothing was due"; else ok "nothing shown when no slot is due"; fi

# 9. "not yet" comes back as a snoozed alarm: it must show even though no slot is due
adb shell run-as $PKG am broadcast --user 0 -a com.rise.dailypeak.BUBBLE_SHOW --ez snoozed true -n $PKG/.BubbleReceiver
sleep 4
if adb shell dumpsys activity services $PKG | grep -q BubbleService; then ok "snoozed bubble comes back"; else bad "snoozed bubble did not show"; fi

adb logcat -d > $OUT/logcat.txt
if grep -q "FATAL EXCEPTION" $OUT/logcat.txt; then bad "fatal exception during test"; grep -A15 "FATAL EXCEPTION" $OUT/logcat.txt | head -40; fi
echo "RESULT: $([ $FAIL = 0 ] && echo ALL PASS || echo FAILURES)"
exit $FAIL
