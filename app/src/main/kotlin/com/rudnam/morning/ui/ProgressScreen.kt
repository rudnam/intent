package com.rudnam.morning.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rudnam.morning.model.Days
import com.rudnam.morning.model.Habit
import com.rudnam.morning.model.HabitDays
import com.rudnam.morning.model.Morning
import com.rudnam.morning.model.Pomodoro
import com.rudnam.morning.model.words
import java.time.LocalDate
import java.time.YearMonth

/** A month of days, each a ring that fills with the share of its habits done, and the chosen day under it. */
@Composable
fun ProgressScreen(
    mornings: List<Morning>, habits: List<Habit>, today: LocalDate,
    onTick: (LocalDate, String, Boolean) -> Unit, onSkip: (LocalDate, Boolean) -> Unit, onDelete: (LocalDate, Pomodoro) -> Unit,
) {
    // Null is today, which moves on at 04:00.
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    val day = chosen?.let(LocalDate::parse) ?: today
    val month = YearMonth.from(day)
    val thisMonth = YearMonth.from(today)
    val days = remember(mornings, today) { HabitDays(today, mornings) }
    fun open(d: LocalDate) { chosen = d.toString().takeIf { d != today } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(words.month(day, withYear = day.year != today.year), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            Row(Modifier.offset(x = 12.dp)) {
                MonthButton(words.earlierMonth, 90f, month > YearMonth.from(days.first)) { open(month.minusMonths(1).atEndOfMonth()) }
                MonthButton(words.laterMonth, -90f, month < thisMonth) { open(month.plusMonths(1).let { if (it == thisMonth) today else it.atEndOfMonth() }) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp).clearAndSetSemantics {}) {
            words.weekdays.forEach {
                Text(it, style = MaterialTheme.typography.labelSmall, color = Palette.Faint, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            }
        }
        AnimatedContent(month, transitionSpec = { fadeIn(Motion.effects()) togetherWith fadeOut(Motion.effectsFast()) }, label = "month") { shown ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val blank = shown.atDay(1).dayOfWeek.value % 7
                for (week in 0..(blank + shown.lengthOfMonth() - 1) / 7) {
                    Row(Modifier.fillMaxWidth()) {
                        for (i in 0..6) {
                            val n = week * 7 + i - blank + 1
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                if (n in 1..shown.lengthOfMonth()) {
                                    val d = shown.atDay(n)
                                    DayRing(d, days, habits, d == day) { open(d) }
                                }
                            }
                        }
                    }
                }
            }
        }
        HorizontalDivider(Modifier.padding(top = 18.dp, bottom = 10.dp), color = Palette.Line)
        ChosenDay(day, mornings.firstOrNull { it.day == day.toString() }, habits, { id, done -> onTick(day, id, done) }, { onSkip(day, it) }, { onDelete(day, it) })
    }
}

@Composable
private fun MonthButton(name: String, turn: Float, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable(enabled = enabled, role = Role.Button, onClick = onClick).semantics { contentDescription = name }.alpha(if (enabled) 1f else 0.3f),
        contentAlignment = Alignment.Center,
    ) { Box(Modifier.rotate(turn)) { Chevron() } }
}

/** One day: its ring, filled in when everything was done. None when it's skipped, still to come, or from before the first day on record. */
@Composable
private fun DayRing(day: LocalDate, days: HabitDays, habits: List<Habit>, chosen: Boolean, onClick: () -> Unit) {
    val later = day > days.today
    val skipped = days.skipped(day)
    val asked = !later && !skipped && day >= days.first
    val (done, of) = days.share(habits, day)
    val share by animateFloatAsState(if (of == 0) 0f else done.toFloat() / of, Motion.effects(), label = "share")
    val full by animateFloatAsState(if (asked && of > 0 && done == of) 1f else 0f, Motion.effects(), label = "full")
    val line by animateFloatAsState(if (chosen) 1f else 0f, Motion.effectsFast(), label = "chosen")
    Box(
        Modifier.size(width = 44.dp, height = 46.dp).selectable(chosen, remember { MutableInteractionSource() }, null, enabled = !later, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = words.dayLabel(day) + if (skipped) ", ${words.skipped}" else if (asked && of > 0) ", ${words.nOf(done, of)}" else ""
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 2.5.dp.toPx()
            val r = 17.dp.toPx()
            if (asked) {
                drawCircle(Palette.CardHigh, r, style = Stroke(stroke))
                if (full > 0f) drawCircle(Palette.Done, r, alpha = full)
                if (share > 0f) {
                    drawArc(Palette.Done, -90f, 360f * share, false, Offset(center.x - r, center.y - r), Size(r * 2, r * 2), style = Stroke(stroke, cap = StrokeCap.Round))
                }
            }
            if (line > 0f) {
                val w = 14.dp.toPx() * line
                val h = 2.dp.toPx()
                drawRoundRect(Palette.Ink, Offset(center.x - w / 2, size.height - h), Size(w, h), CornerRadius(h / 2))
            }
        }
        Text(
            "${day.dayOfMonth}", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
            color = if (later) Palette.Edge else if (!asked) Palette.Faint else lerp(Palette.Ink, Palette.Ground, full), modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

/** What was done on a day, to put right: its habits, its pomodoros, and whether it's skipped. */
@Composable
private fun ChosenDay(day: LocalDate, m: Morning?, habits: List<Habit>, onTick: (String, Boolean) -> Unit, onSkip: (Boolean) -> Unit, onDelete: (Pomodoro) -> Unit) {
    var asking by remember(day) { mutableStateOf<Pomodoro?>(null) }
    val skipped = m?.skipped == true
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(words.logDay(day), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Box(Modifier.offset(x = 12.dp)) { QuietButton(if (skipped) words.undoSkip else words.skipDay) { onSkip(!skipped) } }
    }
    if (skipped || habits.isEmpty()) {
        Text(if (skipped) words.skipped else words.noHabitsYet, style = MaterialTheme.typography.bodyMedium, color = Palette.Dim, modifier = Modifier.padding(vertical = 12.dp))
    }
    for (h in habits) {
        val done = m?.done(h) == true
        if (!done && (skipped || !h.isDueOn(day))) continue
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            // A finished pomodoro did it: deleting that is how to take it back.
            HabitTick(h.name, done, Modifier.weight(1f), fixed = m?.finished(h) == true) { onTick(h.id, it) }
            val minutes = m?.minutesOn(h) ?: 0
            if (minutes > 0) Text(words.minutesLong(minutes), style = MaterialTheme.typography.bodySmall, color = Palette.Dim, modifier = Modifier.padding(start = 12.dp))
        }
    }
    val pomodoros = m?.pomodoros.orEmpty().filter { it.counts }
    if (pomodoros.isNotEmpty()) Text(words.pomodoros, style = MaterialTheme.typography.labelMedium, color = Palette.Dim, modifier = Modifier.padding(top = 18.dp, bottom = 2.dp))
    for (p in pomodoros) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { asking = p }.heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(span(p), style = MaterialTheme.typography.bodyMedium, color = Palette.Ink)
            Text(
                m?.pomodoroLabel(p).orEmpty(), style = MaterialTheme.typography.bodySmall, color = Palette.Dim, textAlign = TextAlign.End,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
        }
    }
    Spacer(Modifier.height(12.dp))
    asking?.let { p -> Ask(words.deletePomodoro, span(p), words.delete, { onDelete(p) }) { asking = null } }
}

private fun span(p: Pomodoro) = "${Days.time(p.start)}–${p.end?.let { Days.time(it) } ?: "…"}"

/** A question with one thing to do, or not. */
@Composable
fun Ask(title: String, body: String?, action: String, onYes: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = Palette.CardHigh,
        title = { Text(title) },
        text = body?.let { { Text(it, style = MaterialTheme.typography.bodyMedium, color = Palette.Dim) } },
        confirmButton = { QuietButton(action, Palette.Accent) { onYes(); onDismiss() } },
        dismissButton = { QuietButton(words.cancel, onClick = onDismiss) },
    )
}
