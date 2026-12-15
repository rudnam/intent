package com.rudnam.morning.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.rudnam.morning.MorningApp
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
        val app = application as MorningApp
        RingService.dismiss(app)
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        lifecycleScope.launch { finish() }
    }
}

/** The pre-dawn sky from the icon, with the sun's glow breathing slowly at the bottom. */
@Composable
fun AlarmScreen(clock: () -> Long = System::currentTimeMillis, onDismiss: () -> Unit) {
    val now by produceState(clock()) {
        while (true) {
            value = clock()
            delay(1_000 - value % 1_000)
        }
    }
    val breathe = rememberInfiniteTransition(label = "glow")
    val glow by breathe.animateFloat(0.82f, 1f, infiniteRepeatable(tween(3_200), RepeatMode.Reverse), label = "glow")
    // Everything rises in once, gently, when the screen appears.
    val rise = remember { Animatable(0f) }
    LaunchedEffect(Unit) { rise.animateTo(1f, tween(900, easing = Motion.Settle)) }

    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(0f to Palette.Sky, 0.55f to Color(0xFF2F5FB0), 0.86f to Color(0xFFFF9A5C), 1f to Color(0xFFFFC06A)),
        ),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2, size.height * (1.02f + 0.08f * (1 - rise.value)))
            val r = size.width * 0.34f * glow
            drawCircle(Brush.radialGradient(listOf(Color(0x88FFE9A8), Color.Transparent), c, r * 2.6f), r * 2.6f, c)
            drawCircle(Color(0x24FFF4C4), r * 1.6f, c)
            drawCircle(Color(0x33FFF4C4), r * 1.25f, c)
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFFFEF6), Color(0xFFFFF6CC), Color(0xFFFFE48A)), c, r), r, c)
        }
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(28.dp)
                .graphicsLayer { alpha = rise.value; translationY = (1 - rise.value) * 40.dp.toPx() },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.padding(top = 64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                RollingText(Days.time(now), MaterialTheme.typography.displayLarge.copy(fontSize = MaterialTheme.typography.displayLarge.fontSize * 1.5f), Color.White)
                Text(Days.label(Days.of(now)), style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.75f))
            }
            // Light on the sunrise, so it reads at a glance with sleepy eyes.
            MainButton("Dismiss", Modifier.fillMaxWidth().padding(bottom = 24.dp), onDismiss, color = Color.White.copy(alpha = 0.94f), textColor = Palette.Sky)
        }
    }
}
