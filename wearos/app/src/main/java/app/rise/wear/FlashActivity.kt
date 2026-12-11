package app.rise.wear

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

// Full-screen RISE flash: the screen wakes and pulses neon green / black in time with the buzzes,
// then settles on the message. Tap to open RISE. Closes itself after a few seconds.
class FlashActivity : Activity() {
    private val h = Handler(Looper.getMainLooper())
    private lateinit var root: LinearLayout
    private lateinit var title: TextView
    private lateinit var body: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true); setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val neon = Color.parseColor("#52F700")
        title = TextView(this).apply { setTextColor(neon); textSize = 24f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER }
        body = TextView(this).apply { setTextColor(Color.WHITE); textSize = 17f; gravity = Gravity.CENTER; setPadding(0, 12, 0, 0) }
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(40, 40, 40, 40)
            setBackgroundColor(neon)
            addView(title); addView(body)
            setOnClickListener { startActivity(Intent(this@FlashActivity, MainActivity::class.java)); finish() }
        }
        setContentView(root)
        title.text = intent.getStringExtra("head") ?: "RISE"
        body.text = intent.getStringExtra("body") ?: ""
        title.visibility = android.view.View.INVISIBLE; body.visibility = android.view.View.INVISIBLE

        // Flash on during each buzz, black between buzzes. pattern = [wait, buzz, gap, buzz, ...]
        val pattern = intent.getLongArrayExtra("pattern") ?: longArrayOf(0, 450)
        var t = 0L
        for (i in pattern.indices) {
            t += pattern[i]
            if (i % 2 == 1) {
                h.postDelayed({ root.setBackgroundColor(neon) }, t - pattern[i])
                h.postDelayed({ root.setBackgroundColor(Color.BLACK) }, t)
            }
        }
        root.setBackgroundColor(if (pattern.size > 1 && pattern[0] == 0L) neon else Color.BLACK)
        h.postDelayed({
            root.setBackgroundColor(Color.BLACK)
            title.visibility = android.view.View.VISIBLE; body.visibility = android.view.View.VISIBLE
        }, t + 150)
        h.postDelayed({ finish() }, t + 8000)
    }

    override fun onDestroy() { h.removeCallbacksAndMessages(null); super.onDestroy() }
}
