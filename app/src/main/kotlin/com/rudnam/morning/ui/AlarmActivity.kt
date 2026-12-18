package com.rudnam.morning.ui

import com.rudnam.morning.model.words
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import kotlin.math.sin
import kotlin.random.Random
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.rudnam.morning.IntentApp
import com.rudnam.morning.alarm.RingService
import com.rudnam.morning.model.Days
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The alarm, over the lock screen: the time and one button. No snooze. Dismiss stops the
 * ringing and opens the morning screen. Back does nothing; the alarm can't be waved away.
 */
class AlarmActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        enableEdgeToEdge()
        setContent {
            MorningTheme {
                val ringing by RingService.isRinging.collectAsStateWithLifecycle()
                // Closes itself when the ringing stops another way (the notification's Dismiss, or the 10-minute limit).
                LaunchedEffect(ringing) { if (!ringing) { delay(400); finish() } }
                BackHandler {}
                AlarmScreen { dismiss() }
            }
        }
    }

    private fun dismiss() {
        val app = application as IntentApp
        RingService.dismiss(app)
        startActivity(
            Intent(this, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_FROM_ALARM, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        )
        lifecycleScope.launch { finish() }
    }
}

/** Night to dawn: the sky the alarm opens on, the blue hour, and the sunrise it ends on. */
private object Sky {
    val stops = floatArrayOf(0f, 0.55f, 0.86f, 1f)
    val night = listOf(Color(0xFF070B12), Color(0xFF0B1220), Color(0xFF131A2B), Color(0xFF1B2132))
    val blue = listOf(Color(0xFF0E1C44), Color(0xFF1D3C82), Color(0xFF6E4B7E), Color(0xFFB8706E))
    val dawn = listOf(Color(0xFF142C66), Color(0xFF2F5FB0), Color(0xFFFF9A5C), Color(0xFFFFC06A))
    val text = Color(0xFF142C66)

    /** The sky at [p], 0 (night) to 1 (sunrise), through the blue hour so the horizon never turns muddy. */
    fun at(p: Float): List<Color> =
        if (p < 0.5f) night.zip(blue) { a, b -> lerp(a, b, p * 2) }
        else blue.zip(dawn) { a, b -> lerp(a, b, (p - 0.5f) * 2) }
}

/** Faint stars in the upper sky, the same every time. */
private class Star(val x: Float, val y: Float, val r: Float, val phase: Float, val speed: Float, val bright: Float)

private val stars = Random(5).let { rnd ->
    List(48) {
        Star(rnd.nextFloat(), rnd.nextFloat() * 0.62f, 0.5f + rnd.nextFloat() * 1.1f, rnd.nextFloat() * 6.28f, 0.6f + rnd.nextFloat() * 1.2f, 0.35f + rnd.nextFloat() * 0.6f)
    }
}

/** How long the sun takes to come up once the alarm screen opens. */
const val SUNRISE_MS = 10_000

/**
 * The alarm: a sunrise played in ten seconds. It opens on a dark sky with stars; the sky warms
 * through the blue hour, the stars fade, and the sun comes up at the bottom with its glow
 * breathing. Over it, only the time, the date and one button.
 */
@Composable
fun AlarmScreen(clock: () -> Long = System::currentTimeMillis, onDismiss: () -> Unit) {
    val now by produceState(clock()) {
        while (true) {
            value = clock()
            delay(1_000 - value % 1_000)
        }
    }
    val dawn = remember { Animatable(0f) }
    LaunchedEffect(Unit) { dawn.animateTo(1f, tween(SUNRISE_MS, easing = CubicBezierEasing(0.35f, 0f, 0.25f, 1f))) }
    // The time and the button rise in once, gently, as the screen appears.
    val rise = remember { Animatable(0f) }
    LaunchedEffect(Unit) { rise.animateTo(1f, tween(900, easing = Motion.Settle)) }
    val loop = rememberInfiniteTransition(label = "sky")
    val glow by loop.animateFloat(0.9f, 1f, infiniteRepeatable(tween(3_200), RepeatMode.Reverse), label = "glow")
    val twinkle by loop.animateFloat(0f, 6.2832f, infiniteRepeatable(tween(4_000, easing = LinearEasing)), label = "twinkle")

    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val p = dawn.value
            val sky = Sky.at(p)
            drawRect(Brush.verticalGradient(*Array(4) { Sky.stops[it] to sky[it] }))

            val fade = (1f - p / 0.7f).coerceIn(0f, 1f)
            if (fade > 0f) for (st in stars) {
                val a = st.bright * fade * (0.6f + 0.4f * sin(twinkle * st.speed + st.phase))
                drawCircle(Color.White.copy(alpha = a.coerceIn(0f, 1f)), st.r.dp.toPx(), Offset(st.x * size.width, st.y * size.height))
            }

            // The sun climbs from well below the edge to just above it, and its light spreads as it does.
            val c = Offset(size.width / 2, size.height * (1.30f - 0.28f * p))
            val r = size.width * 0.34f * glow
            val light = (0.25f + 0.75f * p)
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFFE9A8).copy(alpha = 0.53f * light), Color.Transparent), c, r * 2.6f), r * 2.6f, c)
            drawCircle(Color(0xFFFFF4C4).copy(alpha = 0.14f * light), r * 1.6f, c)
            drawCircle(Color(0xFFFFF4C4).copy(alpha = 0.20f * light), r * 1.25f, c)
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFFFEF6), Color(0xFFFFF6CC), Color(0xFFFFE48A)), c, r), r, c)
        }
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(28.dp)
                .graphicsLayer { alpha = rise.value; translationY = (1 - rise.value) * 24.dp.toPx() },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(0.7f))
            RollingText(Days.time(now), MaterialTheme.typography.displayLarge.copy(fontSize = 88.sp, lineHeight = 92.sp), Color.White)
            Text(Days.label(Days.of(now)), style = MaterialTheme.typography.bodyLarge, color = Color.White.copy(alpha = 0.75f), modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.weight(1.7f))
            // Light on the sunrise, so it reads at a glance with sleepy eyes.
            MainButton(words.dismiss, Modifier.fillMaxWidth().heightIn(min = 54.dp), onDismiss, color = Color.White.copy(alpha = 0.94f), textColor = Sky.text)
            Text(words.opensMorning, style = MaterialTheme.typography.bodySmall, color = lerp(Color.White.copy(alpha = 0.7f), Sky.text.copy(alpha = 0.8f), ((dawn.value - 0.7f) / 0.15f).coerceIn(0f, 1f)), modifier = Modifier.padding(top = 12.dp, bottom = 16.dp))
        }
    }
}
