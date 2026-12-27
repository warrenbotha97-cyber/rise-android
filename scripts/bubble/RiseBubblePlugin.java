package com.rise.dailypeak;

import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

/** Lets the RISE web app switch the floating check-in bubble on and off. Opt-in, off by default. */
@CapacitorPlugin(name = "RiseBubble")
public class RiseBubblePlugin extends Plugin {

    private boolean overlayGranted() {
        return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(getContext());
    }

    private JSObject state() {
        JSObject o = new JSObject();
        o.put("supported", true);
        o.put("overlay", overlayGranted());
        o.put("enabled", BubblePrefs.enabled(getContext()));
        return o;
    }

    @PluginMethod
    public void status(PluginCall call) { call.resolve(state()); }

    /** Opens Android's "Display over other apps" screen for RISE. The person flips the switch themselves. */
    @PluginMethod
    public void requestOverlay(PluginCall call) {
        if (!overlayGranted()) {
            Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getContext().getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(i);
        }
        call.resolve(state());
    }

    @PluginMethod
    public void enable(PluginCall call) {
        Integer day = call.getInt("day");
        BubblePrefs.p(getContext()).edit().putBoolean("enabled", true)
                .putInt("day", day == null ? 0 : day).apply();
        BubbleScheduler.scheduleNext(getContext());
        call.resolve(state());
    }

    @PluginMethod
    public void disable(PluginCall call) {
        BubblePrefs.p(getContext()).edit().putBoolean("enabled", false).apply();
        BubbleScheduler.cancel(getContext());
        call.resolve(state());
    }

    /** Keeps the "Day N" on the card current. */
    @PluginMethod
    public void setDay(PluginCall call) {
        Integer day = call.getInt("day");
        if (day != null) BubblePrefs.p(getContext()).edit().putInt("day", day).apply();
        call.resolve(state());
    }

    /** "Try it now": shows the bubble straight away so the person can see what it does. */
    @PluginMethod
    public void showNow(PluginCall call) {
        if (!overlayGranted()) { call.reject("overlay permission not granted"); return; }
        Intent s = new Intent(getContext(), BubbleService.class);
        if (Build.VERSION.SDK_INT >= 26) getContext().startForegroundService(s); else getContext().startService(s);
        call.resolve(state());
    }
}
