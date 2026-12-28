package com.rise.dailypeak;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;

/** Fires when the daily alarm goes off, and after a reboot or app update to re-arm it. */
public class BubbleReceiver extends BroadcastReceiver {
    private static final String TAG = "RiseBubble";

    @Override
    public void onReceive(Context c, Intent intent) {
        String a = intent == null ? null : intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(a) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) {
            BubbleScheduler.scheduleNext(c);
            return;
        }
        if (!BubbleScheduler.ACTION_SHOW.equals(a)) return;
        if (!BubblePrefs.enabled(c)) return;
        boolean snoozed = intent.getBooleanExtra("snoozed", false);
        if (BubblePrefs.answeredToday(c)) { BubbleScheduler.scheduleNext(c); return; }
        boolean due = snoozed || BubbleScheduler.takeDueSlot(c) >= 0;
        boolean canDraw = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(c);
        if (due && canDraw) {
            try {
                Intent s = new Intent(c, BubbleService.class);
                if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(s); else c.startService(s);
            } catch (Throwable t) {
                Log.w(TAG, "could not start bubble service", t);
            }
        }
        BubbleScheduler.scheduleNext(c);
    }
}
