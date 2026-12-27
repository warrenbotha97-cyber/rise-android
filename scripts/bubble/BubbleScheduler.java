package com.rise.dailypeak;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import java.util.Calendar;
import java.util.Random;

/** Picks a random time each day and asks Android to wake the app then. Inexact alarms only. */
final class BubbleScheduler {
    static final String ACTION_SHOW = "com.rise.dailypeak.BUBBLE_SHOW";
    private static final int WINDOW_START_HOUR = 10;
    private static final int WINDOW_END_HOUR = 19;
    private BubbleScheduler() {}

    private static PendingIntent pending(Context c) {
        Intent i = new Intent(c, BubbleReceiver.class).setAction(ACTION_SHOW);
        return PendingIntent.getBroadcast(c, 4711, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void set(Context c, long at) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(c));
    }

    /** Next random moment in the 10:00-19:00 window: today if it is still ahead and not yet shown, else tomorrow. */
    static void scheduleNext(Context c) {
        if (!BubblePrefs.enabled(c)) { cancel(c); return; }
        Random r = new Random();
        Calendar now = Calendar.getInstance();
        Calendar t = Calendar.getInstance();
        t.set(Calendar.SECOND, 0);
        t.set(Calendar.MILLISECOND, 0);
        int minutes = (WINDOW_END_HOUR - WINDOW_START_HOUR) * 60;
        int offset = r.nextInt(minutes);
        t.set(Calendar.HOUR_OF_DAY, WINDOW_START_HOUR + offset / 60);
        t.set(Calendar.MINUTE, offset % 60);
        boolean skipToday = BubblePrefs.shownToday(c) || BubblePrefs.answeredToday(c);
        if (skipToday || t.getTimeInMillis() <= now.getTimeInMillis() + 60_000L) {
            // tomorrow, at a fresh random time
            t.add(Calendar.DAY_OF_YEAR, 1);
            offset = r.nextInt(minutes);
            t.set(Calendar.HOUR_OF_DAY, WINDOW_START_HOUR + offset / 60);
            t.set(Calendar.MINUTE, offset % 60);
        }
        set(c, t.getTimeInMillis());
    }

    static void snooze(Context c, int minutes) {
        set(c, System.currentTimeMillis() + minutes * 60_000L);
    }

    static void cancel(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.cancel(pending(c));
    }
}
