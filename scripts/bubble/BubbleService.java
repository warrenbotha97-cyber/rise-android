package com.rise.dailypeak;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import java.io.File;
import android.graphics.Outline;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The floating RISE check-in bubble. It only runs while the bubble is on screen:
 * the daily alarm starts it, and it stops itself when the person answers, taps
 * "not yet", or ignores it for 30 minutes.
 */
public class BubbleService extends Service {
    private static final String CHANNEL = "rise_bubble";
    private static final int NOTIF_ID = 7301;
    private static final int GREEN = Color.parseColor("#52F700");
    private static final long TIMEOUT_MS = 30L * 60L * 1000L;
    private static final String[] LINES = {
        "Nobody's coming to push you.",
        "Discipline is a decision. Make it now.",
        "You said you'd rise. Prove it.",
        "Motivation left. Habit stays.",
        "One more day you can't get back."
    };

    private WindowManager wm;
    private View bubble;
    private WindowManager.LayoutParams bubbleLp;
    private View dimmer;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable timeout = this::finish;
    private boolean started;

    @Override public IBinder onBind(Intent i) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startAsForeground();
        if (started) return START_NOT_STICKY;
        started = true;
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY; }
        wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        try {
            addBubble();
        } catch (Throwable t) {
            stopSelf();
            return START_NOT_STICKY;
        }
        handler.postDelayed(timeout, TIMEOUT_MS);
        return START_NOT_STICKY;
    }

    private void startAsForeground() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm != null && nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Check-in bubble", NotificationManager.IMPORTANCE_MIN);
            ch.setDescription("Shown only while the RISE check-in bubble is on screen");
            nm.createNotificationChannel(ch);
        }
        Intent open = getPackageManager().getLaunchIntentForPackage(getPackageName());
        PendingIntent pi = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        b.setContentTitle("RISE check-in")
         .setContentText("Tap the bubble to check in.")
         .setSmallIcon(getApplicationInfo().icon)
         .setContentIntent(pi)
         .setOngoing(true);
        Notification n = b.build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIF_ID, n);
        }
    }

    private int dp(int v) {
        DisplayMetrics m = getResources().getDisplayMetrics();
        return Math.round(v * m.density);
    }

    private static int overlayType() {
        return Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
    }

    private View avatar(int sizeDp, boolean ring) {
        ImageView iv = new ImageView(this);
        Bitmap own = null;
        try {
            File f = new File(getFilesDir(), "bubble_avatar.png");
            if (f.isFile()) own = BitmapFactory.decodeFile(f.getAbsolutePath());
        } catch (Throwable ignored) {}
        if (own != null) {
            iv.setImageBitmap(own);
        } else {
            int id = getResources().getIdentifier("rise_avatar", "drawable", getPackageName());
            if (id != 0) iv.setImageResource(id);
        }
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        final int size = dp(sizeDp);
        iv.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setOval(0, 0, v.getWidth(), v.getHeight()); }
        });
        iv.setClipToOutline(true);
        FrameLayout box = new FrameLayout(this);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(Color.parseColor("#7A1B1B"));
        if (ring) g.setStroke(dp(3), GREEN);
        box.setBackground(g);
        int pad = ring ? dp(3) : 0;
        box.setPadding(pad, pad, pad, pad);
        box.addView(iv, new FrameLayout.LayoutParams(size - 2 * pad, size - 2 * pad));
        box.setLayoutParams(new ViewGroup.LayoutParams(size, size));
        return box;
    }

    private void addBubble() {
        FrameLayout root = new FrameLayout(this);
        int size = dp(64);
        View av = avatar(64, true);
        root.addView(av, new FrameLayout.LayoutParams(size, size));
        TextView badge = new TextView(this);
        badge.setText("1");
        badge.setTextColor(Color.WHITE);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setTextSize(12);
        badge.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(Color.parseColor("#FF3B30"));
        badge.setBackground(bg);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.TOP | Gravity.END);
        root.addView(badge, blp);
        root.setContentDescription("RISE check-in. Tap to open.");
        root.setElevation(dp(8));

        bubbleLp = new WindowManager.LayoutParams(size, size, overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        bubbleLp.gravity = Gravity.TOP | Gravity.START;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        bubbleLp.x = dm.widthPixels - size - dp(8);
        bubbleLp.y = dm.heightPixels / 3;
        root.setOnTouchListener(new View.OnTouchListener() {
            float dx, dy; int sx, sy; boolean moved;
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        dx = e.getRawX(); dy = e.getRawY(); sx = bubbleLp.x; sy = bubbleLp.y; moved = false; return true;
                    case MotionEvent.ACTION_MOVE:
                        float mx = e.getRawX() - dx, my = e.getRawY() - dy;
                        if (Math.abs(mx) > dp(6) || Math.abs(my) > dp(6)) moved = true;
                        if (moved) {
                            bubbleLp.x = (int) (sx + mx); bubbleLp.y = (int) (sy + my);
                            try { wm.updateViewLayout(bubble, bubbleLp); } catch (Throwable ignored) {}
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!moved) showCard();
                        return true;
                }
                return false;
            }
        });
        bubble = root;
        wm.addView(bubble, bubbleLp);
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private TextView button(String label, boolean filled) {
        TextView b = text(label, 15, filled ? Color.BLACK : Color.WHITE, true);
        b.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(26));
        if (filled) g.setColor(GREEN); else { g.setColor(Color.TRANSPARENT); g.setStroke(dp(2), Color.WHITE); }
        b.setBackground(g);
        b.setPadding(dp(8), dp(14), dp(8), dp(14));
        return b;
    }

    private void showCard() {
        if (dimmer != null) return;
        FrameLayout shade = new FrameLayout(this);
        shade.setBackgroundColor(Color.argb(150, 0, 0, 0));
        shade.setOnClickListener(v -> hideCard());

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(20), dp(20), dp(20));
        GradientDrawable cg = new GradientDrawable();
        cg.setCornerRadius(dp(24));
        cg.setColor(Color.parseColor("#121214"));
        cg.setStroke(dp(3), GREEN);
        card.setBackground(cg);
        card.setOnClickListener(v -> { /* swallow taps on the card */ });

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(avatar(56, false), new LinearLayout.LayoutParams(dp(56), dp(56)));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(dp(14), 0, 0, 0);
        titles.addView(text("CHECK IN.", 24, GREEN, true));
        int day = BubblePrefs.day(this);
        titles.addView(text(day > 0 ? "Day " + day + ". Still showing up?" : "Still showing up?", 14, Color.WHITE, false));
        head.addView(titles);
        card.addView(head);

        String line = LINES[(int) ((System.currentTimeMillis() / 86400000L) % LINES.length)];
        TextView body = text(line + "\nDid you do today's missions?", 17, Color.WHITE, true);
        body.setPadding(0, dp(18), 0, dp(18));
        card.addView(body);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        TextView done = button("DONE", true);
        TextView notYet = button("NOT YET", false);
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        l1.rightMargin = dp(6);
        LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        l2.leftMargin = dp(6);
        row.addView(done, l1);
        row.addView(notYet, l2);
        card.addView(row);

        TextView open = text("Open RISE", 14, GREEN, true);
        open.setGravity(Gravity.CENTER);
        open.setPadding(0, dp(14), 0, 0);
        card.addView(open);

        done.setOnClickListener(v -> {
            BubblePrefs.p(this).edit().putString("done_date", BubblePrefs.today()).apply();
            BubbleScheduler.scheduleNext(this);
            finish();
        });
        notYet.setOnClickListener(v -> { BubbleScheduler.snooze(this, 60); finish(); });
        open.setOnClickListener(v -> {
            Intent i = getPackageManager().getLaunchIntentForPackage(getPackageName());
            if (i != null) { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i); }
            finish();
        });

        int w = Math.min(getResources().getDisplayMetrics().widthPixels - dp(40), dp(360));
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(w, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        shade.addView(card, clp);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, overlayType(),
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT);
        dimmer = shade;
        try { wm.addView(dimmer, lp); } catch (Throwable t) { dimmer = null; }
    }

    private void hideCard() {
        if (dimmer == null) return;
        try { wm.removeView(dimmer); } catch (Throwable ignored) {}
        dimmer = null;
    }

    private void finish() {
        hideCard();
        if (bubble != null) { try { wm.removeView(bubble); } catch (Throwable ignored) {} bubble = null; }
        handler.removeCallbacks(timeout);
        stopForeground(true);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        hideCard();
        if (bubble != null) { try { wm.removeView(bubble); } catch (Throwable ignored) {} bubble = null; }
        handler.removeCallbacks(timeout);
        super.onDestroy();
    }
}
