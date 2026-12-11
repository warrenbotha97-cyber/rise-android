package app.rise.wear

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.BatteryManager
import android.view.SurfaceHolder
import androidx.wear.watchface.CanvasType
import androidx.wear.watchface.ComplicationSlot
import androidx.wear.watchface.ComplicationSlotsManager
import androidx.wear.watchface.DrawMode
import androidx.wear.watchface.RenderParameters
import androidx.wear.watchface.Renderer
import androidx.wear.watchface.WatchFace
import androidx.wear.watchface.WatchFaceService
import androidx.wear.watchface.WatchFaceType
import androidx.wear.watchface.WatchState
import androidx.wear.watchface.complications.ComplicationSlotBounds
import androidx.wear.watchface.complications.DefaultComplicationDataSourcePolicy
import androidx.wear.watchface.complications.SystemDataSources
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.EmptyComplicationData
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.CanvasComplication
import java.time.Instant
import androidx.wear.watchface.style.CurrentUserStyleRepository
import androidx.wear.watchface.style.UserStyleSchema
import androidx.wear.watchface.style.UserStyleSetting
import androidx.wear.watchface.style.WatchFaceLayer
import org.json.JSONObject
import java.time.ZonedDateTime

private const val NEON = 0xFF52F700.toInt()
private const val STYLE_ID = "style"
private const val DIM_ID = "dim"

// One watch face with three looks (Digital, Classic, Fitness), inside the RISE watch app.
// Dim mode: only the logo, very low brightness. Redraws once a minute to save battery.
class RiseWatchFaceService : WatchFaceService() {

    private val styleSetting by lazy {
        UserStyleSetting.ListUserStyleSetting(
            UserStyleSetting.Id(STYLE_ID), resources, R.string.setting_style, R.string.setting_style_desc, null,
            listOf(
                opt("digital", R.string.style_digital), opt("classic", R.string.style_classic), opt("fitness", R.string.style_fitness),
            ),
            listOf(WatchFaceLayer.BASE),
        )
    }
    private val dimSetting by lazy {
        val low = opt("low", R.string.dim_low); val med = opt("medium", R.string.dim_medium); val high = opt("high", R.string.dim_high)
        UserStyleSetting.ListUserStyleSetting(
            UserStyleSetting.Id(DIM_ID), resources, R.string.setting_dim, R.string.setting_dim_desc, null,
            listOf(low, med, high), listOf(WatchFaceLayer.BASE), med,
        )
    }

    private fun opt(id: String, name: Int) =
        UserStyleSetting.ListUserStyleSetting.ListOption(UserStyleSetting.Option.Id(id), resources, name, name, null)

    override fun createUserStyleSchema() = UserStyleSchema(listOf(styleSetting, dimSetting))

    override fun createComplicationSlotsManager(currentUserStyleRepository: CurrentUserStyleRepository): ComplicationSlotsManager {
        val factory = object : androidx.wear.watchface.CanvasComplicationFactory {
            override fun create(watchState: WatchState, listener: androidx.wear.watchface.CanvasComplication.InvalidateCallback): androidx.wear.watchface.CanvasComplication =
                PillComplication(this@RiseWatchFaceService, listener)
        }
        val slot = ComplicationSlot.createRoundRectComplicationSlotBuilder(
            id = 100,
            canvasComplicationFactory = factory,
            supportedTypes = listOf(ComplicationType.LONG_TEXT, ComplicationType.SHORT_TEXT),
            defaultDataSourcePolicy = DefaultComplicationDataSourcePolicy(
                ComponentName(this, ChallengeComplicationService::class.java), ComplicationType.LONG_TEXT,
                SystemDataSources.NO_DATA_SOURCE, ComplicationType.LONG_TEXT,
            ),
            bounds = ComplicationSlotBounds(RectF(0.233f, 0.667f, 0.767f, 0.818f)),
        ).build()
        return ComplicationSlotsManager(listOf(slot), currentUserStyleRepository)
    }

    override suspend fun createWatchFace(
        surfaceHolder: SurfaceHolder, watchState: WatchState,
        complicationSlotsManager: ComplicationSlotsManager, currentUserStyleRepository: CurrentUserStyleRepository,
    ): WatchFace {
        Steps.register(applicationContext)
        val renderer = RiseRenderer(this, surfaceHolder, currentUserStyleRepository, watchState, complicationSlotsManager, styleSetting, dimSetting)
        return WatchFace(WatchFaceType.DIGITAL, renderer)
    }
}

private class RiseRenderer(
    private val ctx: Context, surfaceHolder: SurfaceHolder, private val styleRepo: CurrentUserStyleRepository,
    watchState: WatchState, private val slots: ComplicationSlotsManager,
    private val styleSetting: UserStyleSetting, private val dimSetting: UserStyleSetting,
) : Renderer.CanvasRenderer2<Renderer.SharedAssets>(
    surfaceHolder, styleRepo, watchState, CanvasType.HARDWARE, 60_000L, false,
) {
    private class Assets : SharedAssets { override fun onDestroy() {} }

    private val logo: Bitmap = BitmapFactory.decodeResource(ctx.resources, R.drawable.rise_logo)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val store = Store(ctx)

    override suspend fun createSharedAssets(): SharedAssets = Assets()

    private fun styleId(setting: UserStyleSetting): String {
        val o = styleRepo.userStyle.value[setting] as? UserStyleSetting.ListUserStyleSetting.ListOption
        return o?.id?.value?.decodeToString() ?: ""
    }

    private fun txt(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean = false, scale: Float) {
        p.style = Paint.Style.FILL; p.color = color; p.textSize = size * scale; p.textAlign = Paint.Align.CENTER
        p.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        c.drawText(s, x * scale, y * scale, p)
    }

    private fun drawLogo(c: Canvas, x: Float, y: Float, w: Float, h: Float, sc: Float, alpha: Int = 255) {
        p.alpha = alpha
        c.drawBitmap(logo, null, RectF(x * sc, y * sc, (x + w) * sc, (y + h) * sc), p)
        p.alpha = 255
    }

    private fun json(): JSONObject? = try {
        if (store.cacheDate == Api.today()) store.cache?.let { JSONObject(it) } else null
    } catch (_: Exception) { null }

    override fun render(canvas: Canvas, bounds: Rect, zonedDateTime: ZonedDateTime, sharedAssets: SharedAssets) {
        canvas.drawColor(Color.BLACK)
        val sc = bounds.width() / 450f
        val ambient = renderParameters.drawMode == DrawMode.AMBIENT

        if (ambient) {
            // Dim: only the logo, very low brightness. Level comes from the user's setting.
            val a = when (styleId(dimSetting)) { "low" -> 30; "high" -> 110; else -> 60 }
            drawLogo(canvas, 125f, 113f, 200f, 164f, sc, a)
            return
        }

        val style = store.forceStyle ?: styleId(styleSetting)
        val j = json()
        val steps = Steps.today(ctx)
        when (style) {
            "classic" -> classic(canvas, sc, zonedDateTime)
            "fitness" -> fitness(canvas, sc, zonedDateTime, steps, j)
            else -> digital(canvas, sc, zonedDateTime, steps)
        }
        for ((_, slot) in slots.complicationSlots) if (slot.enabled) slot.render(canvas, zonedDateTime, renderParameters)
    }

    private fun hhmm(t: ZonedDateTime) = "%02d:%02d".format(t.hour, t.minute)

    private fun digital(c: Canvas, sc: Float, t: ZonedDateTime, steps: Int) {
        drawLogo(c, 180f, 36f, 90f, 74f, sc)
        txt(c, hhmm(t), 225f, 215f, 112f, Color.WHITE, true, sc)
        txt(c, "$steps steps", 225f, 268f, 30f, NEON, false, sc)
    }

    private fun classic(c: Canvas, sc: Float, t: ZonedDateTime) {
        val cx = 225f * sc; val cy = 225f * sc
        for (i in 0 until 60) {
            val major = i % 5 == 0
            p.color = if (major) Color.WHITE else 0xFF6B706A.toInt()
            p.strokeWidth = (if (major) 6f else 3f) * sc; p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
            c.save(); c.rotate(i * 6f, cx, cy)
            c.drawLine(cx, (12f) * sc, cx, (if (major) 36f else 24f) * sc, p); c.restore()
        }
        drawLogo(c, 177f, 82f, 96f, 79f, sc)
        val min = t.minute + t.second / 60f
        val hr = (t.hour % 12) + min / 60f
        hand(c, cx, cy, hr * 30f, 108f * sc, 14f * sc, Color.WHITE)
        hand(c, cx, cy, min * 6f, 165f * sc, 10f * sc, Color.WHITE)
        p.style = Paint.Style.FILL; p.color = NEON; c.drawCircle(cx, cy, 11f * sc, p)
    }

    private fun hand(c: Canvas, cx: Float, cy: Float, deg: Float, len: Float, w: Float, color: Int) {
        c.save(); c.rotate(deg, cx, cy)
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = w; p.color = color
        c.drawLine(cx, cy, cx, cy - len, p); c.restore()
    }

    private fun ring(c: Canvas, sc: Float, r: Float, track: Int, color: Int, frac: Float) {
        val rect = RectF((225f - r) * sc, (225f - r) * sc, (225f + r) * sc, (225f + r) * sc)
        p.style = Paint.Style.STROKE; p.strokeWidth = 11f * sc; p.strokeCap = Paint.Cap.ROUND
        p.color = track; c.drawArc(rect, 0f, 360f, false, p)
        val f = frac.coerceIn(0f, 1f)
        if (f > 0.005f) { p.color = color; c.drawArc(rect, -90f, 360f * f, false, p) }
    }

    private fun fitness(c: Canvas, sc: Float, t: ZonedDateTime, steps: Int, j: JSONObject?) {
        val done = j?.optInt("done_count") ?: 0
        val total = j?.optInt("total_count") ?: 0
        val streak = j?.optInt("streak") ?: 0
        ring(c, sc, 199f, 0xFF10290A.toInt(), NEON, steps / 10000f)                          // steps toward 10,000
        ring(c, sc, 182f, 0xFF2A2D2A.toInt(), Color.WHITE, if (total > 0) done / total.toFloat() else 0f) // missions done today
        ring(c, sc, 165f, 0xFF10290A.toInt(), 0xFF8BD600.toInt(), streak / 30f)              // streak toward 30 days
        drawLogo(c, 202f, 62f, 46f, 38f, sc)
        txt(c, hhmm(t), 225f, 178f, 78f, Color.WHITE, true, sc)
        val bm = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val lvl = bm?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scl = bm?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batt = if (lvl >= 0) "${lvl * 100 / scl}%" else "--"
        val cols = listOf(Triple(135f, "$steps", "STEPS"), Triple(225f, "$streak", "STREAK"), Triple(315f, batt, "BATTERY"))
        for ((x, v, l) in cols) { txt(c, v, x, 244f, 28f, if (l == "STEPS") NEON else Color.WHITE, true, sc); txt(c, l, x, 266f, 13f, 0xFF8C928A.toInt(), false, sc) }
    }

    override fun renderHighlightLayer(canvas: Canvas, bounds: Rect, zonedDateTime: ZonedDateTime, sharedAssets: SharedAssets) {
        canvas.drawColor(renderParameters.highlightLayer!!.backgroundTint)
    }
}


// The challenge pill: neon outline, small "TODAY'S CHALLENGE" title, challenge text in white.
private class PillComplication(
    private val ctx: Context, private val invalidate: CanvasComplication.InvalidateCallback,
) : CanvasComplication {
    private var data: ComplicationData = EmptyComplicationData()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun render(canvas: Canvas, bounds: Rect, zonedDateTime: ZonedDateTime, renderParameters: RenderParameters, slotId: Int) {
        if (renderParameters.drawMode == DrawMode.AMBIENT) return
        var title = ""; var text = ""
        val now = Instant.now()
        when (val d = data) {
            is LongTextComplicationData -> { text = d.text.getTextAt(ctx.resources, now).toString(); title = d.title?.getTextAt(ctx.resources, now)?.toString() ?: "" }
            is ShortTextComplicationData -> text = d.text.getTextAt(ctx.resources, now).toString()
            else -> return
        }
        val h = bounds.height().toFloat()
        val r = RectF(bounds)
        r.inset(2f, 2f)
        p.style = Paint.Style.FILL; p.color = 0xFF0C1A08.toInt(); canvas.drawRoundRect(r, h / 2, h / 2, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = h * 0.045f; p.color = NEON; canvas.drawRoundRect(r, h / 2, h / 2, p)
        p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER
        if (title.isNotEmpty()) {
            p.color = NEON; p.typeface = Typeface.DEFAULT_BOLD; p.textSize = h * 0.17f
            canvas.drawText(title, bounds.exactCenterX(), bounds.top + h * 0.33f, p)
        }
        p.color = Color.WHITE; p.typeface = Typeface.DEFAULT_BOLD; p.textSize = h * 0.30f
        val maxW = bounds.width() * 0.82f
        while (p.measureText(text) > maxW && p.textSize > h * 0.14f) p.textSize -= 1f
        canvas.drawText(text, bounds.exactCenterX(), bounds.top + h * (if (title.isNotEmpty()) 0.72f else 0.62f), p)
    }

    override fun drawHighlight(canvas: Canvas, bounds: Rect, boundsType: Int, zonedDateTime: ZonedDateTime, color: Int) {
        p.style = Paint.Style.STROKE; p.strokeWidth = 4f; p.color = color
        canvas.drawRoundRect(RectF(bounds), bounds.height() / 2f, bounds.height() / 2f, p)
    }

    override fun getData(): ComplicationData = data

    override fun loadData(complicationData: ComplicationData, loadDrawablesAsynchronous: Boolean) {
        data = complicationData
        invalidate.onInvalidate()
    }
}
