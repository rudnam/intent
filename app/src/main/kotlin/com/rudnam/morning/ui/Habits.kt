package com.rudnam.morning.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rudnam.morning.model.Habit
import com.rudnam.morning.model.HabitDays
import com.rudnam.morning.model.Mark
import com.rudnam.morning.model.words

/** The width of one day in a habit's week. */
private val DayWidth = 20.dp

/**
 * Today's habits, each with its week beside it. Tick one, or start its pomodoro; its name opens
 * its history. The list stays as it is when all are done.
 */
@Composable
fun HabitsCard(habits: List<Habit>, days: HabitDays, onTick: (String, Boolean) -> Unit, onStart: (Habit) -> Unit, onOpen: (Habit) -> Unit, onAdd: () -> Unit) {
    Panel(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 26.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text(words.habits, style = MaterialTheme.typography.titleMedium)
                if (days.skipped(days.today)) Text(" · ${words.skipped}", style = MaterialTheme.typography.bodySmall, color = Palette.Done, maxLines = 1)
            }
            if (habits.isNotEmpty()) {
                Row(Modifier.clearAndSetSemantics {}) {
                    days.week.forEachIndexed { i, d ->
                        Text(
                            words.weekdays[i], style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp), textAlign = TextAlign.Center, softWrap = false,
                            color = if (d == days.today) Palette.Ink else Palette.Faint, modifier = Modifier.width(DayWidth),
                        )
                    }
                }
            }
        }
        val shown = habits.filter { it.isDueOn(days.today) }
        shown.forEachIndexed { i, h ->
            key(h.id) {
                if (i > 0) HorizontalDivider(color = Palette.CardLine)
                HabitRow(h, days, { onTick(h.id, it) }, { onStart(h) }, { onOpen(h) })
            }
        }
        if (habits.isEmpty()) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onAdd), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Plus()
                Text(words.addHabit, style = MaterialTheme.typography.labelLarge, color = Palette.Dim)
            }
        }
    }
}

@Composable
private fun HabitRow(h: Habit, days: HabitDays, onTick: (Boolean) -> Unit, onStart: () -> Unit, onOpen: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val done = days.done(h, days.today)
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        val source = remember { MutableInteractionSource() }
        val press = pressScale(source, 0.88f)
        Box(
            Modifier.size(width = 38.dp, height = 52.dp).then(
                if (h.pomodoro) {
                    Modifier.clickable(source, null, enabled = !done, role = Role.Button, onClick = onStart)
                        .semantics { contentDescription = if (done) "${h.name}: ${words.done}" else words.startOn(h.name) }
                } else {
                    Modifier.toggleable(done, source, null, role = Role.Checkbox) {
                        haptics.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                        onTick(it)
                    }.semantics { contentDescription = h.name }
                },
            ),
            contentAlignment = Alignment.CenterStart,
        ) { Box(press) { Check(done, 24.dp, play = h.pomodoro) } }
        Column(
            Modifier.weight(1f).clickable(onClick = onOpen).heightIn(min = 52.dp).padding(vertical = 6.dp).padding(end = 8.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(h.name, style = MaterialTheme.typography.bodyMedium)
            if (h.times > 0) RollingText(words.nOf(days.thisWeek(h), h.times), MaterialTheme.typography.bodySmall, Palette.Dim)
        }
        HabitDots(days.marks(h), Modifier.semantics { contentDescription = "${words.thisWeek}: ${words.nDays(days.thisWeek(h))}" })
    }
}

/** A habit's days as dots, [width] each. */
@Composable
fun HabitDots(marks: List<Mark>, modifier: Modifier = Modifier, width: Dp = DayWidth) {
    Row(modifier) { marks.forEach { Box(Modifier.width(width), contentAlignment = Alignment.Center) { Dot(it) } } }
}

/**
 * One day of a habit: filled when done, a ring when it was due, a fainter one when it's still
 * to come, a speck when it wasn't asked for. It fills just after the tick that did it lands.
 */
@Composable
private fun Dot(mark: Mark) {
    val fill by animateFloatAsState(
        if (mark == Mark.Done) 1f else 0f,
        if (mark == Mark.Done) tween(220, delayMillis = 80, easing = Motion.Settle) else Motion.effectsFast(),
        label = "dot",
    )
    Canvas(Modifier.size(11.dp).alpha(if (mark == Mark.Later) 0.45f else 1f)) {
        val r = size.minDimension / 2
        val stroke = 1.5.dp.toPx()
        if (mark == Mark.Off) drawCircle(Palette.Edge, 2.dp.toPx())
        else if (fill < 1f) drawCircle(lerp(Palette.Edge, Palette.Done, fill), r - stroke / 2, style = Stroke(stroke))
        if (fill > 0f) drawCircle(Palette.Done, r * fill)
    }
}

/** A habit to tick for another day. [fixed]: a finished pomodoro did it, so only deleting that takes it back. */
@Composable
fun HabitTick(name: String, done: Boolean, modifier: Modifier = Modifier, fixed: Boolean = false, onToggle: (Boolean) -> Unit) {
    val haptics = LocalHapticFeedback.current
    Row(
        modifier.fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = done || fixed, enabled = !fixed, role = Role.Checkbox) {
                haptics.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                onToggle(it)
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Check(done || fixed)
        Spacer(Modifier.width(12.dp))
        Text(name, style = MaterialTheme.typography.bodyMedium, color = Palette.Ink)
    }
}

/**
 * A round check: the ring fills green from the centre as it's ticked, then the mark draws
 * itself in. Unticking runs it back, quicker. With [play], a start button until it's done.
 */
@Composable
fun Check(done: Boolean, size: Dp = 22.dp, play: Boolean = false) {
    val fill by animateFloatAsState(
        if (done) 1f else 0f,
        if (done) spring(dampingRatio = 0.9f, stiffness = 520f) else Motion.effectsFast(),
        label = "fill",
    )
    val mark by animateFloatAsState(if (done) 1f else 0f, if (done) tween(200, delayMillis = 80, easing = Motion.Settle) else tween(100), label = "mark")
    val path = remember { Path() }
    val measure = remember { PathMeasure() }
    val part = remember { Path() }
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val r = this.size.minDimension / 2
        val stroke = 1.5.dp.toPx()
        drawCircle(lerp(if (play) Palette.Accent else Palette.Edge, Palette.Done, fill.coerceIn(0f, 1f)), radius = r - stroke / 2, style = Stroke(stroke))
        if (play && fill < 1f) {
            path.reset()
            path.moveTo(w * 0.40f, w * 0.33f)
            path.lineTo(w * 0.40f, w * 0.67f)
            path.lineTo(w * 0.67f, w * 0.50f)
            path.close()
            drawPath(path, Palette.Accent)
        }
        if (fill > 0f) drawCircle(Palette.Done, radius = r * fill)
        if (mark > 0f) {
            path.reset()
            path.moveTo(w * 0.29f, w * 0.52f)
            path.lineTo(w * 0.44f, w * 0.67f)
            path.lineTo(w * 0.72f, w * 0.37f)
            measure.setPath(path, false)
            part.reset()
            measure.getSegment(0f, measure.length * mark, part, true)
            drawPath(part, Palette.Ground, style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
