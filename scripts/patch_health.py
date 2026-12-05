#!/usr/bin/env python3
"""Prepares the generated Android project for Health Connect (steps).

- minSdk 26 (Health Connect needs Android 8+)
- <queries> entry for the Health Connect app (Android 13 and older)
- the two entries Android requires so the app is shown in Health Connect's permission screen:
  the permissions-rationale intent filter and the view-permission-usage alias (Android 14+)
Safe to run twice. Stops loudly if the expected files are missing.
"""
import re
import sys

MANIFEST = "android/app/src/main/AndroidManifest.xml"
VARIABLES = "android/variables.gradle"

s = open(VARIABLES).read()
new, n = re.subn(r"minSdkVersion\s*=\s*\d+", "minSdkVersion = 26", s)
if n != 1:
    sys.exit("minSdkVersion not found in variables.gradle")
open(VARIABLES, "w").write(new)

m = open(MANIFEST).read()

if "android.permission.health.READ_STEPS" not in m:
    perm = '    <uses-permission android:name="android.permission.health.READ_STEPS" />\n'
    m = m.replace("</manifest>", perm + "</manifest>")

if "com.google.android.apps.healthdata" not in m:
    q = '    <queries>\n        <package android:name="com.google.android.apps.healthdata" />\n    </queries>\n'
    m = m.replace("</manifest>", q + "</manifest>")

if "ACTION_SHOW_PERMISSIONS_RATIONALE" not in m:
    rationale = """
            <intent-filter>
                <action android:name="androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE" />
            </intent-filter>
"""
    # put it inside the MainActivity element, right before its closing tag
    mm = re.search(r'(<activity[^>]*android:name="[^"]*MainActivity"[^>]*>)(.*?)(</activity>)', m, re.S)
    if not mm:
        sys.exit("MainActivity element not found in the manifest")
    m = m[:mm.start(3)] + rationale + "        " + m[mm.start(3):]

if "VIEW_PERMISSION_USAGE" not in m:
    alias = """
        <activity-alias
            android:name="ViewPermissionUsageActivity"
            android:exported="true"
            android:permission="android.permission.START_VIEW_PERMISSION_USAGE"
            android:targetActivity=".MainActivity">
            <intent-filter>
                <action android:name="android.intent.action.VIEW_PERMISSION_USAGE" />
                <category android:name="android.intent.category.HEALTH_PERMISSIONS" />
            </intent-filter>
        </activity-alias>
"""
    m = m.replace("    </application>", alias + "    </application>", 1)
    if "VIEW_PERMISSION_USAGE" not in m:
        sys.exit("</application> not found in the manifest")

open(MANIFEST, "w").write(m)
print("Health Connect manifest entries and minSdk 26 applied")
