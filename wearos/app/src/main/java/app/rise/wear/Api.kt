package app.rise.wear

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate

// Talks to the RISE servers. All calls are blocking: run them off the main thread.
object Api {
    private const val BASE = "https://petite-rise-daily-peak.base44.app/functions/"

    class Result(val code: Int, val json: JSONObject?)

    fun post(fn: String, body: JSONObject): Result {
        return try {
            val c = URL(BASE + fn).openConnection() as HttpURLConnection
            c.requestMethod = "POST"
            c.connectTimeout = 15000
            c.readTimeout = 20000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            Result(code, try { JSONObject(text) } catch (e: Exception) { null })
        } catch (e: Exception) {
            Result(-1, null)
        }
    }

    fun today(): String = LocalDate.now().toString()
}

// Small on-watch storage: the sign-in token, the pairing code being shown, the last challenge,
// and a Mark done that has not reached the server yet.
class Store(ctx: Context) {
    private val p = ctx.getSharedPreferences("rise", Context.MODE_PRIVATE)
    var token: String? get() = p.getString("token", null); set(v) = p.edit().putString("token", v).apply()
    var code: String? get() = p.getString("code", null); set(v) = p.edit().putString("code", v).apply()
    var secret: String? get() = p.getString("secret", null); set(v) = p.edit().putString("secret", v).apply()
    var cache: String? get() = p.getString("cache", null); set(v) = p.edit().putString("cache", v).apply()
    var cacheDate: String? get() = p.getString("cacheDate", null); set(v) = p.edit().putString("cacheDate", v).apply()
    var pendingId: String? get() = p.getString("pendingId", null); set(v) = p.edit().putString("pendingId", v).apply()
    var pendingDate: String? get() = p.getString("pendingDate", null); set(v) = p.edit().putString("pendingDate", v).apply()
    var steps: Int get() = p.getInt("steps", 0); set(v) = p.edit().putInt("steps", v).apply()
    var stepsDate: String? get() = p.getString("stepsDate", null); set(v) = p.edit().putString("stepsDate", v).apply()
    var forceStyle: String? get() = p.getString("forceStyle", null); set(v) = p.edit().putString("forceStyle", v).apply()
    fun clearLink() = p.edit().clear().apply()
}
