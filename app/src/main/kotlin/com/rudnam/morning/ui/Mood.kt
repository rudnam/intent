package com.rudnam.morning.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rudnam.morning.model.words
import kotlin.math.abs
import kotlin.math.asin

/** A mood's colour, and how far its mouth bends on a 24 grid. */
private class Look(val color: Color, val bend: Float)

/** From the night's blue to the accent. */
private val Looks = listOf(
    Look(Color(0xFF8FA3DC), -2.5f),
    Look(Color(0xFF93B7CC), -1.2f),
    Look(Color(0xFFC9CCC4), 0f),
    Look(Color(0xFFF2C091), 1.5f),
    Look(Palette.Accent, 3.3f),
)
private val Outline = Color(0xFF7C919B)

fun moodColor(mood: Int): Color = Looks[(mood - 1).coerceIn(Looks.indices)].color

/** One face, 1 (awful) to 5 (great): the same circle and eyes, only the mouth changes. */
@Composable
fun Face(mood: Int, on: Boolean, size: Dp, modifier: Modifier = Modifier) {
    val look = Looks[mood - 1]
    val disc by animateColorAsState(if (on) look.color else look.color.copy(alpha = 0f), Motion.effects(), label = "disc")
    val rim by animateColorAsState(if (on) look.color else Outline, Motion.effects(), label = "rim")
    val ink by animateColorAsState(if (on) Palette.Ground else Outline, Motion.effects(), label = "ink")
    Canvas(modifier.size(size)) {
        val u = this.size.width / 24
        val line = Stroke(1.35f * u, cap = StrokeCap.Round)
        drawCircle(disc, 10.3f * u)
        drawCircle(rim, 10.3f * u, style = line)
        drawCircle(ink, 1.05f * u, Offset(8.9f * u, 9.9f * u))
        drawCircle(ink, 1.05f * u, Offset(15.1f * u, 9.9f * u))
        val bend = look.bend
        val half = 3.7f + abs(bend) * 0.2f
        val y = 15.5f - bend * 0.5f
        if (bend == 0f) {
            drawLine(ink, Offset((12 - half) * u, y * u), Offset((12 + half) * u, y * u), line.width, StrokeCap.Round)
        } else {
            // The arc through both corners that dips (or rises) by the bend.
            val r = (half * half + bend * bend) / (2 * abs(bend))
            val center = if (bend > 0) y + bend - r else y + bend + r
            val angle = Math.toDegrees(asin(half / r).toDouble()).toFloat()
            drawArc(
                ink, (if (bend > 0) 90f else 270f) - angle, 2 * angle, useCenter = false,
                topLeft = Offset((12 - r) * u, (center - r) * u), size = Size(2 * r * u, 2 * r * u), style = line,
            )
        }
    }
}

/** The five faces; choosing the chosen one again takes it back (0). */
@Composable
fun MoodPicker(mood: Int, modifier: Modifier = Modifier, onChange: (Int) -> Unit) {
    val haptics = LocalHapticFeedback.current
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(words.mood, style = MaterialTheme.typography.bodySmall, color = Palette.Dim, modifier = Modifier.weight(1f))
        // The last touch target reaches past the edge, so its face lines up with the rest.
        Row(Modifier.offset(x = 10.dp)) {
            words.moods.forEachIndexed { i, name ->
                val on = mood == i + 1
                val scale by animateFloatAsState(if (on) 1.10f else 1f, Motion.spatialSnappy(), label = "face")
                Box(
                    Modifier.size(48.dp).clip(CircleShape)
                        .selectable(on, role = Role.RadioButton) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onChange(if (on) 0 else i + 1)
                        }
                        .semantics { contentDescription = name },
                    contentAlignment = Alignment.Center,
                ) {
                    Face(i + 1, on, 30.dp, Modifier.graphicsLayer { scaleX = scale; scaleY = scale })
                }
            }
        }
    }
}
