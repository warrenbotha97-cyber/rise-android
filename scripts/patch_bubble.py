#!/usr/bin/env python3
"""Adds the opt-in floating check-in bubble to the generated Android project.

Run after patch_android.py (which edits MainActivity) and before `cap sync`.
- copies the native classes into the app package
- writes the avatar drawable
- adds the manifest entries: overlay + foreground-service permissions, the service and the receiver
- registers the RiseBubble plugin in MainActivity
Safe to run twice. Stops loudly if something expected is missing.
"""
import os
import re
import shutil
import sys

SRC = "scripts/bubble"
JAVA_DIR = "android/app/src/main/java/com/rise/dailypeak"
MANIFEST = "android/app/src/main/AndroidManifest.xml"
ACTIVITY = os.path.join(JAVA_DIR, "MainActivity.java")
RES = "android/app/src/main/res"
FILES = ["BubblePrefs.java", "BubbleScheduler.java", "BubbleReceiver.java", "BubbleService.java", "RiseBubblePlugin.java"]

for f in FILES:
    if not os.path.isfile(os.path.join(SRC, f)):
        sys.exit("missing " + f)
if not os.path.isdir(JAVA_DIR):
    sys.exit("missing " + JAVA_DIR)
for f in FILES:
    shutil.copyfile(os.path.join(SRC, f), os.path.join(JAVA_DIR, f))

os.makedirs(os.path.join(RES, "drawable-nodpi"), exist_ok=True)
shutil.copyfile("assets/avatar.png", os.path.join(RES, "drawable-nodpi", "rise_avatar.png"))

m = open(MANIFEST).read()
for name in ("android.permission.SYSTEM_ALERT_WINDOW",
             "android.permission.FOREGROUND_SERVICE",
             "android.permission.FOREGROUND_SERVICE_SPECIAL_USE"):
    if name not in m:
        m = m.replace("</manifest>", '    <uses-permission android:name="%s" />\n</manifest>' % name)

if "BubbleService" not in m:
    block = """
        <service
            android:name=".BubbleService"
            android:exported="false"
            android:foregroundServiceType="specialUse">
            <property
                android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"
                android:value="Optional daily check-in bubble that the user turns on in RISE settings and that is shown only while it is on screen" />
        </service>
        <receiver
            android:name=".BubbleReceiver"
            android:exported="false">
            <intent-filter>
                <action android:name="com.rise.dailypeak.BUBBLE_SHOW" />
                <action android:name="android.intent.action.BOOT_COMPLETED" />
                <action android:name="android.intent.action.MY_PACKAGE_REPLACED" />
            </intent-filter>
        </receiver>
"""
    if "</application>" not in m:
        sys.exit("</application> not found in the manifest")
    m = m.replace("    </application>", block + "    </application>", 1)
open(MANIFEST, "w").write(m)

a = open(ACTIVITY).read()
if "RiseBubblePlugin" not in a:
    call = "super.onCreate(savedInstanceState);"
    if call not in a:
        sys.exit("onCreate super call not found in MainActivity")
    a = a.replace(call, "registerPlugin(RiseBubblePlugin.class);\n        " + call, 1)
    open(ACTIVITY, "w").write(a)
if "registerPlugin(RiseBubblePlugin.class)" not in open(ACTIVITY).read():
    sys.exit("plugin not registered")
print("patched bubble")
