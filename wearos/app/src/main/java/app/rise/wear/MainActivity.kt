package app.rise.wear

import android.os.Bundle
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

// Sample challenge. Later this comes from the RISE servers.
private const val CHALLENGE_TITLE = "10 push-ups"
private const val CHALLENGE_XP = 15

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { RiseWatchApp() }
    }
}

private enum class Screen { Face, Detail, Done }

@Composable
private fun RiseWatchApp() {
    var screen by remember { mutableStateOf(Screen.Face) }
    var completed by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Black), contentAlignment = Alignment.Center) {
        when (screen) {
            Screen.Face -> FaceScreen(completed) { screen = Screen.Detail }
            Screen.Detail -> DetailScreen(completed) {
                completed = true
                screen = Screen.Done
            }
            Screen.Done -> DoneScreen { screen = Screen.Face }
        }
    }
}

// Digital RISE face (first version): time, activity numbers, and the challenge underneath.
@Composable
private fun FaceScreen(completed: Boolean, onChallengeTap: () -> Unit) {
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
            modifier = Modifier.height(26.dp),
        )
        Text(time, color = White, fontSize = 40.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(2.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            Stat("3,420", "STEPS", White)
            Stat("12", "STREAK", Neon)
            Stat("240", "XP", White)
        }
        Spacer(Modifier.height(6.dp))
        val shape = RoundedCornerShape(50)
        Box(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onChallengeTap)
                .background(if (completed) Neon else PillFill, shape)
                .border(BorderStroke(1.5.dp, Neon), shape)
                .padding(vertical = 8.dp, horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (completed) {
                Text("Done today", color = Black, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("TODAY'S CHALLENGE", color = Neon, fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Text(CHALLENGE_TITLE, color = White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun Stat(value: String, label: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = color, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
        Text(label, color = Grey, fontSize = 7.sp, letterSpacing = 1.sp)
    }
}

@Composable
private fun DetailScreen(completed: Boolean, onDone: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(start = 34.dp, end = 34.dp, top = 14.dp, bottom = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("BODY · +$CHALLENGE_XP XP", color = Neon, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
        Text(CHALLENGE_TITLE, color = White, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Text(
            "Before noon.\nChest to the floor.\nNo half reps.",
            color = Color(0xFFC9CEC4), fontSize = 12.sp, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        if (!completed) {
            Button(
                onClick = onDone,
                colors = ButtonDefaults.buttonColors(backgroundColor = Neon, contentColor = Black),
                modifier = Modifier.fillMaxWidth(0.9f).height(34.dp),
            ) {
                Text("MARK DONE", color = Black, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
            }
        }
    }
}

@Composable
private fun DoneScreen(onFinished: () -> Unit) {
    LaunchedEffect(Unit) {
        delay(1800L)
        onFinished()
    }
    Box(Modifier.fillMaxSize().background(Neon), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("✓", color = Black, fontSize = 64.sp, fontWeight = FontWeight.ExtraBold)
            Text("+$CHALLENGE_XP XP", color = Black, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

private fun nowText(): String = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
