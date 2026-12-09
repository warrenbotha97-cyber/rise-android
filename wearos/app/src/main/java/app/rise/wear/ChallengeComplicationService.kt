package app.rise.wear

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationText
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import org.json.JSONObject

// Gives any watch face (including the RISE faces) today's challenge as text.
// It reads what the watch app last saved, so it never needs the network itself.
class ChallengeComplicationService : SuspendingComplicationDataSourceService() {

    override fun getPreviewData(type: ComplicationType): ComplicationData? = build(type, "10 push-ups", "TODAY'S CHALLENGE")

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val (text, title) = currentText(this)
        return build(request.complicationType, text, title)
    }

    private fun build(type: ComplicationType, text: String, title: String): ComplicationData? {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val desc = PlainComplicationText.Builder("$title: $text").build()
        return when (type) {
            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(PlainComplicationText.Builder(text).build(), desc)
                .setTitle(PlainComplicationText.Builder(title).build()).setTapAction(open).build()
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(PlainComplicationText.Builder(text.take(7)).build(), desc)
                .setTapAction(open).build()
            else -> null
        }
    }

    companion object {
        // Returns (challenge text, small title) for today, from what the app saved.
        fun currentText(ctx: Context): Pair<String, String> {
            val store = Store(ctx)
            val title = "TODAY'S CHALLENGE"
            if (store.token == null) return "Open RISE to link" to "RISE"
            val cache = store.cache
            if (cache == null || store.cacheDate != Api.today()) return "Open RISE" to title
            return try {
                val j = JSONObject(cache)
                val c = j.optJSONObject("challenge") ?: return "Pick goals in RISE" to title
                val done = c.optBoolean("completed") || store.pendingId == c.optString("id")
                if (done) "Done today" to title else c.optString("title") to title
            } catch (e: Exception) {
                "Open RISE" to title
            }
        }

        fun refresh(ctx: Context) {
            try {
                ComplicationDataSourceUpdateRequester
                    .create(ctx, ComponentName(ctx, ChallengeComplicationService::class.java))
                    .requestUpdateAll()
            } catch (e: Exception) {
                // not important
            }
        }
    }
}
