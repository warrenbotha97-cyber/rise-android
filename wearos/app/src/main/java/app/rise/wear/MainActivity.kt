package app.rise.wear

import android.os.Bundle
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.Text
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter

// RISE brand colours
private val Neon = Color(0xFF52F700)
private val Black = Color(0xFF000000)
private val White = Color(0xFFFFFFFF)
private val Grey = Color(0xFF8C928A)
private val PillFill = Color(0xFF0C1A08)

// What the watch shows, filled from the RISE servers.
private class Data(
    val title: String, val pillar: String, val description: String, val xp: Int,
    val missionId: String, val completed: Boolean,
    val streak: Int, val totalXp: Int, val name: String,
)

private fun parse(j: JSONObject): Data? {
    val c = j.optJSONObject("challenge") ?: return null
    return Data(
        title = c.optString("title"), pillar = c.optString("pillar"),
        description = c.optString("description"), xp = c.optInt("xp"),
        missionId = c.optString("id"), completed = c.optBoolean("completed"),
        streak = j.optInt("streak"), totalXp = j.optInt("xp"), name = j.optString("name"),
    )
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val need = mutableListOf<String>()
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) need.add(android.Manifest.permission.POST_NOTIFICATIONS)
        if (need.isNotEmpty()) requestPermissions(need.toTypedArray(), 1)
        askFullScreenOnce()
        Alerts.schedule(applicationContext)
        setContent { RiseWatchApp() }
    }

    // Android 14+ lets people switch the full-screen flash off. Ask once; if they say no,
    // reminders still arrive as a normal notification with vibration.
    private fun askFullScreenOnce() {
        if (android.os.Build.VERSION.SDK_INT < 34) return
        val nm = getSystemService(android.app.NotificationManager::class.java)
        val prefs = getSharedPreferences("rise_prefs", MODE_PRIVATE)
        if (nm.canUseFullScreenIntent() || prefs.getBoolean("asked_fsi", false)) return
        prefs.edit().putBoolean("asked_fsi", true).apply()
        try {
            startActivity(
                android.content.Intent(android.provider.Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)
                    .setData(android.net.Uri.parse("package:$packageName"))
            )
        } catch (_: Exception) { }
    }
}

private enum class Screen { Face, Detail, Done }

@Composable
private fun RiseWatchApp() {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    var token by remember { mutableStateOf(store.token) }
    var data by remember { mutableStateOf<Data?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var screen by remember { mutableStateOf(Screen.Face) }
    var tick by remember { mutableStateOf(0) }
    var gained by remember { mutableStateOf(0) }
    BackHandler(enabled = screen == Screen.Detail) { screen = Screen.Face }

    // Pairing: get a code, show it, wait until the person approves it on their phone.
    var code by remember { mutableStateOf(store.code) }
    LaunchedEffect(token, tick) {
        if (token != null) return@LaunchedEffect
        while (token == null) {
            if (store.code == null || store.secret == null) {
                val r = withContext(Dispatchers.IO) { Api.post("watchLinkStart", JSONObject()) }
                val j = r.json
                if (r.code == 200 && j != null) {
                    store.code = j.optString("code"); store.secret = j.optString("device_secret"); code = store.code; message = null
                } else { message = "No connection"; delay(5000L); continue }
            }
            val r = withContext(Dispatchers.IO) {
                Api.post("watchLinkPoll", JSONObject().put("code", store.code).put("device_secret", store.secret))
            }
            when (r.json?.optString("status")) {
                "linked" -> { store.token = r.json.optString("token"); store.code = null; store.secret = null; token = store.token; message = null }
                "expired", "invalid", "already_linked" -> { store.code = null; store.secret = null; code = null }
            }
            delay(3000L)
        }
    }

    // Signed in: send any waiting Mark done, then fetch today's challenge. Repeats every 15 minutes.
    LaunchedEffect(token, tick) {
        val t = token ?: return@LaunchedEffect
        while (true) {
            val pid = store.pendingId
            if (pid != null) {
                val r = withContext(Dispatchers.IO) {
                    Api.post("watchComplete", JSONObject().put("token", t).put("missionId", pid).put("localDate", store.pendingDate ?: Api.today()))
                }
                if (r.code == 200 || r.code == 404) store.pendingId = null
            }
            val r = withContext(Dispatchers.IO) {
                Api.post("watchToday", JSONObject().put("token", t).put("localDate", Api.today()))
            }
            val j = r.json
            if (r.code == 401) { store.clearLink(); token = null; code = null; data = null; break }
            if (r.code == 200 && j != null) {
                store.cache = j.toString(); store.cacheDate = Api.today(); ChallengeComplicationService.refresh(ctx)
                data = parse(j); message = if (j.optBoolean("needs_setup")) "Open RISE on your phone to pick your goals" else null
            } else if (data == null && store.cacheDate == Api.today() && store.cache != null) {
                data = parse(JSONObject(store.cache!!))
            }
            delay(15 * 60_000L)
        }
    }

    Box(Modifier.fillMaxSize().background(Black), contentAlignment = Alignment.Center) {
        val d = data
        when {
            token == null -> PairScreen(code, message)
            d == null -> Center(message ?: "Loading…")
            else -> {
                val pendingDone = store.pendingId == d.missionId
                val isDone = d.completed || pendingDone
                when (screen) {
                    Screen.Face -> FaceScreen(d, isDone) { screen = Screen.Detail }
                    Screen.Detail -> DetailScreen(d, isDone) {
                        gained = d.xp
                        store.pendingId = d.missionId; store.pendingDate = Api.today(); ChallengeComplicationService.refresh(ctx)
                        screen = Screen.Done
                        tick++
                    }
                    Screen.Done -> DoneScreen(gained) { screen = Screen.Face }
                }
            }
        }
    }
}

@Composable
private fun Center(text: String) {
    Text(text, color = Grey, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(32.dp))
}

@Composable
private fun PairScreen(code: String?, message: String?) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text("LINK TO RISE", color = Neon, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
        Text(code?.let { it.take(3) + " " + it.drop(3) } ?: "······", color = White, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(4.dp))
        Text(message ?: "On your phone open\npetite-rise-daily-peak\n.base44.app/watch-link", color = Grey, fontSize = 12.sp, textAlign = TextAlign.Center)
    }
}

// Digital RISE face (first version): time, activity numbers, and the challenge underneath.
@Composable
private fun FaceScreen(d: Data, completed: Boolean, onChallengeTap: () -> Unit) {
    // Redraws once a minute to save battery.
    val time by produceState(initialValue = nowText()) {
        while (true) {
            value = nowText()
            delay(60_000L)
        }
    }
    Column(
        Modifier.fillMaxSize().padding(start = 30.dp, end = 30.dp, top = 6.dp, bottom = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.rise_logo),
            contentDescription = "RISE",
            contentScale = ContentScale.Fit,
            modifier = Modifier.height(20.dp),
        )
        Text(time, color = White, fontSize = 36.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(2.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            Stat("${d.streak}", "streak", Neon)
            Stat("${d.totalXp}", "XP", White)
        }
        Spacer(Modifier.height(6.dp))
        val shape = RoundedCornerShape(50)
        Box(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onChallengeTap)
                .background(if (completed) Neon else PillFill, shape)
                .border(BorderStroke(1.5.dp, Neon), shape)
                .heightIn(min = 48.dp)
                .padding(vertical = 8.dp, horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (completed) {
                Text("Done today", color = Black, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
            } else {
                Text(d.title, color = White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Stat(value: String, label: String, color: Color) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(value, color = color, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
        Text(" $label", color = Grey, fontSize = 12.sp)
    }
}

@Composable
private fun DetailScreen(d: Data, completed: Boolean, onDone: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 30.dp, end = 30.dp, top = 28.dp, bottom = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("${d.pillar.uppercase()} · +${d.xp} XP", color = Neon, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
        Text(d.title, color = White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Text(
            d.description,
            color = Color(0xFFC9CEC4), fontSize = 12.sp, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        if (!completed) {
            Button(
                onClick = onDone,
                colors = ButtonDefaults.buttonColors(backgroundColor = Neon, contentColor = Black),
                modifier = Modifier.fillMaxWidth(0.9f).heightIn(min = 48.dp),
            ) {
                Text("MARK DONE", color = Black, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
            }
        }
    }
}

@Composable
private fun DoneScreen(xp: Int, onFinished: () -> Unit) {
    LaunchedEffect(Unit) {
        delay(1800L)
        onFinished()
    }
    Box(Modifier.fillMaxSize().background(Neon), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("✓", color = Black, fontSize = 64.sp, fontWeight = FontWeight.ExtraBold)
            Text("+$xp XP", color = Black, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

private fun nowText(): String = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
