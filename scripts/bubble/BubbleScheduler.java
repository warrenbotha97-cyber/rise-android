package com.rise.dailypeak;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;
import java.util.Random;

/**
 * Two check-ins a day, each at a random moment inside its own window:
 *   morning   09:00 - 12:00
 *   afternoon 14:00 - 21:00
 * The day's two moments are chosen once and stored, so rescheduling never re-rolls them.
 * Inexact alarms only.
 */
final class BubbleScheduler {
    static final String ACTION_SHOW = "com.rise.dailypeak.BUBBLE_SHOW";
    private static final int[][] WINDOWS = { {9, 12}, {14, 21} };   // [startHour, endHour)
    private static final long LATE_LIMIT_MS = 3L * 60L * 60L * 1000L;
    private BubbleScheduler() {}

    private static PendingIntent pending(Context c, boolean snoozed) {
        Intent i = new Intent(c, BubbleReceiver.class).setAction(ACTION_SHOW);
        if (snoozed) i.putExtra("snoozed", true);
        return PendingIntent.getBroadcast(c, 4711, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void set(Context c, long at, boolean snoozed) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(c, snoozed));
    }

    private static String dateOf(Calendar cal) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.getTime());
    }

    /** Picks and stores the two random moments for the given day (once per day). */
    private static void ensurePlan(Context c, Calendar day) {
        SharedPreferences p = BubblePrefs.p(c);
        String d = dateOf(day);
        if (d.equals(p.getString("plan_date", ""))) return;
        Random r = new Random();
        SharedPreferences.Editor e = p.edit().putString("plan_date", d);
        for (int i = 0; i < WINDOWS.length; i++) {
            Calendar t = (Calendar) day.clone();
            t.set(Calendar.SECOND, 0);
            t.set(Calendar.MILLISECOND, 0);
            int minutes = (WINDOWS[i][1] - WINDOWS[i][0]) * 60;
            int off = r.nextInt(minutes);
            t.set(Calendar.HOUR_OF_DAY, WINDOWS[i][0] + off / 60);
            t.set(Calendar.MINUTE, off % 60);
            e.putLong("t" + i, t.getTimeInMillis()).putBoolean("f" + i, false);
        }
        e.apply();
    }

    /** Arms the alarm for the next check-in that has not happened yet. */
    static void scheduleNext(Context c) {
        if (!BubblePrefs.enabled(c)) { cancel(c); return; }
        long now = System.currentTimeMillis();
        Calendar today = Calendar.getInstance();
        ensurePlan(c, today);
        SharedPreferences p = BubblePrefs.p(c);
        if (!BubblePrefs.answeredToday(c)) {
            for (int i = 0; i < WINDOWS.length; i++) {
                if (p.getBoolean("f" + i, false)) continue;
                long t = p.getLong("t" + i, 0);
                if (t > now + 60_000L) { set(c, t, false); return; }
                if (t > now - LATE_LIMIT_MS) { set(c, now + 60_000L, false); return; } // due, or just missed: show it shortly
                p.edit().putBoolean("f" + i, true).apply();                              // far too late: skip it
            }
        }
        // nothing left today: first slot tomorrow
        Calendar tomorrow = Calendar.getInstance();
        tomorrow.add(Calendar.DAY_OF_YEAR, 1);
        ensurePlan(c, tomorrow);
        set(c, p.getLong("t0", now + 3_600_000L), false);
    }

    /** Which slot is due right now? Marks it as used. Returns -1 if none. */
    static int takeDueSlot(Context c) {
        SharedPreferences p = BubblePrefs.p(c);
        long now = System.currentTimeMillis();
        if (!dateOf(Calendar.getInstance()).equals(p.getString("plan_date", ""))) return -1;
        for (int i = 0; i < WINDOWS.length; i++) {
            if (p.getBoolean("f" + i, false)) continue;
            if (p.getLong("t" + i, Long.MAX_VALUE) <= now + 120_000L) {
                p.edit().putBoolean("f" + i, true).apply();
                return i;
            }
        }
        return -1;
    }

    static void snooze(Context c, int minutes) {
        set(c, System.currentTimeMillis() + minutes * 60_000L, true);
    }

    static void cancel(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.cancel(pending(c, false));
    }
}
