package com.rise.dailypeak;

import android.content.Context;
import android.content.SharedPreferences;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Small settings store for the floating check-in bubble. Everything stays on the phone. */
final class BubblePrefs {
    private static final String FILE = "rise_bubble";
    private BubblePrefs() {}

    static SharedPreferences p(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    static String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    static boolean enabled(Context c) { return p(c).getBoolean("enabled", false); }
    static int day(Context c) { return p(c).getInt("day", 0); }
    static boolean answeredToday(Context c) { return today().equals(p(c).getString("done_date", "")); }
    static boolean shownToday(Context c) { return today().equals(p(c).getString("shown_date", "")); }
}
