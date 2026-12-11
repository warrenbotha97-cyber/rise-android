package app.rise.wear

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

// RISE nudges: morning, midday, evening. Each has its own vibration pattern.
// Only sent when today's challenge is not done; the evening one only when a streak is at risk.
// Quiet hours (22:00 to 07:00) post silently, with no vibration.
object Alerts {
    private enum class Slot(val code: Int, val hour: Int, val minute: Int, val channel: String, val pattern: LongArray) {
        MORNING(1, 8, 0, "rise_morning", longArrayOf(0, 450)),
        MIDDAY(2, 13, 0, "rise_midday", longArrayOf(0, 160, 130, 160)),
        EVENING(3, 19, 30, "rise_evening", longArrayOf(0, 120, 100, 220, 100, 380)),
        SYNC(4, 0, 5, "", longArrayOf()), // quiet daily sync after midnight: new challenge, no alert
    }
    private const val QUIET = "rise_quiet"
    private const val EXTRA = "slot"

    private fun channels(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        for (s in Slot.values()) {
            if (s == Slot.SYNC) continue
            val c = NotificationChannel(s.channel, "RISE " + s.name.lowercase(), NotificationManager.IMPORTANCE_HIGH)
            c.enableVibration(true); c.vibrationPattern = s.pattern
            nm.createNotificationChannel(c)
        }
        val q = NotificationChannel(QUIET, "RISE quiet hours", NotificationManager.IMPORTANCE_LOW)
        q.enableVibration(false)
        nm.createNotificationChannel(q)
    }

    private fun nextTime(s: Slot): Long {
        val now = LocalDateTime.now()
        var t = LocalDate.now().atTime(s.hour, s.minute)
        if (!t.isAfter(now.plusSeconds(30))) t = t.plusDays(1)
        return t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    private fun pending(ctx: Context, s: Slot): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, s.code, Intent(ctx, AlertReceiver::class.java).putExtra(EXTRA, s.code),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    // Sets the next alarm for each slot. Safe to call often (app open, after boot, after a firing).
    fun schedule(ctx: Context) {
        channels(ctx)
        val am = ctx.getSystemService(AlarmManager::class.java)
        for (s in Slot.values()) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextTime(s), pending(ctx, s))
    }

    private fun quietNow(): Boolean {
        val h = LocalTime.now().hour
        return h >= 22 || h < 7
    }

    // Sends a Mark done that was queued while offline.
    private fun flushPending(store: Store, token: String) {
        val pid = store.pendingId ?: return
        val r = Api.post("watchComplete", JSONObject().put("token", token).put("missionId", pid).put("localDate", store.pendingDate ?: Api.today()))
        if (r.code == 200 || r.code == 404) store.pendingId = null
    }

    // Runs off the main thread (called from the receiver).
    fun fire(ctx: Context, code: Int, test: Boolean = false) {
        val slot = Slot.values().firstOrNull { it.code == code } ?: return
        val store = Store(ctx)
        val token = store.token ?: return
        // test = used by the automatic emulator check: use the saved challenge, skip the network
        if (!test) flushPending(store, token)
        val r = if (test) Api.Result(-1, null) else Api.post("watchToday", JSONObject().put("token", token).put("localDate", Api.today()))
        if (r.code == 401) { store.clearLink(); return }
        val j = if (r.code == 200) r.json else if (store.cacheDate == Api.today()) store.cache?.let { JSONObject(it) } else null
        j ?: return
        if (r.code == 200) { store.cache = j.toString(); store.cacheDate = Api.today(); ChallengeComplicationService.refresh(ctx) }
        if (slot == Slot.SYNC) return
        val ch = j.optJSONObject("challenge") ?: return
        if (ch.optBoolean("completed")) return
        val title = ch.optString("title")
        val streak = j.optInt("streak")
        val (head, body) = when (slot) {
            Slot.SYNC -> return
            Slot.MORNING -> "Time to rise." to "Today: $title.\nNobody is coming."
            Slot.MIDDAY -> "Still waiting." to "$title. 2 minutes.\nDo it now."
            Slot.EVENING -> {
                if (streak <= 0) return
                "Finish strong." to "Your $streak day streak ends\nat midnight."
            }
        }
        val open = PendingIntent.getActivity(
            ctx, 10 + slot.code, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        // Flash: wake the screen, then pulse neon in time with the buzzes (full-screen alert)
        val flash = PendingIntent.getActivity(
            ctx, 20 + slot.code,
            Intent(ctx, FlashActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                .putExtra("head", head).putExtra("body", body).putExtra("pattern", slot.pattern),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        @Suppress("DEPRECATION")
        try {
            val pm = ctx.getSystemService(android.os.PowerManager::class.java)
            pm.newWakeLock(android.os.PowerManager.SCREEN_BRIGHT_WAKE_LOCK or android.os.PowerManager.ACQUIRE_CAUSES_WAKEUP, "rise:flash")
                .acquire(6000)
        } catch (_: Exception) {}
        val quiet = quietNow()
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(ctx, if (quiet) QUIET else slot.channel)
        else Notification.Builder(ctx)
        b.setSmallIcon(R.drawable.ic_notify).setContentTitle(head).setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body)).setContentIntent(open).setAutoCancel(true)
            .setFullScreenIntent(flash, true).setCategory(Notification.CATEGORY_ALARM)
        if (Build.VERSION.SDK_INT < 26 && !quiet) b.setVibrate(slot.pattern)
        ctx.getSystemService(NotificationManager::class.java).notify(slot.code, b.build())
    }
}

class AlertReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val pr = goAsync()
        val app = ctx.applicationContext
        val code = intent.getIntExtra("slot", 0)
        Thread {
            try { Alerts.schedule(app); if (code != 0) Alerts.fire(app, code, intent.getBooleanExtra("test", false)) } catch (_: Exception) {} finally { pr.finish() }
        }.start()
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) { Alerts.schedule(ctx.applicationContext) }
}
