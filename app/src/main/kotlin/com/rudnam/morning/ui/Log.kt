package com.rudnam.morning.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.rudnam.morning.model.Days
import com.rudnam.morning.model.Habit
import com.rudnam.morning.model.LogRow
import com.rudnam.morning.model.LogRows
import com.rudnam.morning.model.Morning
import com.rudnam.morning.model.Pomodoro
import com.rudnam.morning.model.Span
import com.rudnam.morning.model.Tick
import com.rudnam.morning.model.TimelineWindow
import com.rudnam.morning.model.words
import java.time.LocalDate

private sealed interface LogItem {
    val key: String
    data class Month(val name: String, val window: TimelineWindow) : LogItem { override val key get() = "m$name" }
    data class Day(val row: LogRow, val window: TimelineWindow) : LogItem { override val key get() = row.date.toString() }
}

private fun items(rows: List<LogRow>, today: LocalDate): List<LogItem> = buildList {
    val groups = LinkedHashMap<String, MutableList<LogRow>>()
    for (r in rows) {
        val name = words.month(r.date, withYear = r.date.year != today.year)
        groups.getOrPut(name) { mutableListOf() }.add(r)
    }
    for ((name, monthRows) in groups) {
        val window = LogRows.window(monthRows.flatMap { it.spans })
        add(LogItem.Month(name, window))
        for (r in monthRows) add(LogItem.Day(r, window))
    }
}

/** One plain row per morning, newest first. Tap a row to fix it. */
@Composable
fun LogScreen(rows: List<LogRow>, today: LocalDate, state: LazyListState = rememberLazyListState(), onTimeSpent: () -> Unit = {}, onTap: (LocalDate) -> Unit) {
    if (rows.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Text(
                words.logEmpty,
                style = MaterialTheme.typography.bodyMedium, color = Palette.Dim, textAlign = TextAlign.Center,
            )
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize(), state, contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp)) {
        val list = items(rows, today)
        items(list, key = { it.key }) { item ->
            when (item) {
                is LogItem.Month -> Column(Modifier.animateItem()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            item.name,
                            style = MaterialTheme.typography.headlineSmall,
                            modifier = Modifier.weight(1f).padding(top = if (item == list.first()) 10.dp else 24.dp, bottom = 10.dp),
                        )
                        // Only beside the newest month: one way in is enough.
                        if (item == list.first()) Box(Modifier.offset(x = 8.dp)) { OpenLink(words.review, onTimeSpent) }
                    }
                    Axis(item.window)
                }
                is LogItem.Day -> DayRow(item.row, item.window, Modifier.animateItem()) { onTap(item.row.date) }
            }
        }
    }
}

/** The hours over the timelines, once per month. */
@Composable
private fun Axis(window: TimelineWindow) {
    if (window == LogRows.DEFAULT_WINDOW) {
        Row(Modifier.fillMaxWidth().padding(start = 56.dp, bottom = 4.dp)) {
            listOf("5:00", "6:00", "7:00").forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = Palette.Faint, modifier = Modifier.weight(if (it == "7:00") 0.2f else 0.4f)) }
            Text("7:30", style = MaterialTheme.typography.labelSmall, color = Palette.Faint)
        }
    } else {
        Row(Modifier.fillMaxWidth().padding(start = 56.dp, bottom = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            window.ticks.forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = Palette.Faint) }
        }
    }
}

/** A morning as a bar: finished pomodoros in orange. */
@Composable
private fun Timeline(spans: List<Span>, window: TimelineWindow, modifier: Modifier = Modifier) {
    val span = (window.to - window.from).toFloat().coerceAtLeast(1f)
    Canvas(modifier.fillMaxWidth().height(8.dp)) {
        val r = CornerRadius(4.dp.toPx())
        drawRoundRect(Color(0xFF131B1F), cornerRadius = r)
        for (s in spans) {
            val l = ((s.from - window.from) / span).coerceIn(0f, 1f)
            val w = ((s.to - window.from) / span).coerceIn(0f, 1f) - l
            if (w <= 0f) continue
            drawRoundRect(Palette.Accent, topLeft = Offset(l * size.width, 0f), size = Size(maxOf(w * size.width, 3.dp.toPx()), size.height), cornerRadius = r)
        }
    }
}

/** A quiet link to another screen: its name and an arrow. */
@Composable
private fun OpenLink(text: String, onClick: () -> Unit) {
    Row(
        Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp)).clickable(onClick = onClick)
            .heightIn(min = 44.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = Palette.Dim)
        Box(Modifier.rotate(-90f)) { Chevron() }
    }
}

@Composable
private fun DayRow(r: LogRow, window: TimelineWindow, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                words.logDay(r.date),
                style = MaterialTheme.typography.titleSmall, modifier = Modifier.width(56.dp),
            )
            Timeline(r.spans, window, Modifier.weight(1f))
        }
        val text = r.focus.ifEmpty { if (r.skipped) words.skipped else "—" }
        Row(Modifier.padding(start = 56.dp, top = 6.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, style = MaterialTheme.typography.bodySmall, color = if (text == "—") Palette.Faint else Palette.Dim, modifier = Modifier.weight(1f))
            r.label?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Palette.Accent, modifier = Modifier.padding(start = 8.dp)) }
        }
        HorizontalDivider(color = Palette.Line)
    }
}

/**
 * A day's details, opened by tapping its row in the log: whether it's skipped, pomodoros to delete, and the
 * habits to tick what was done but not recorded. Saving sends only what changed here, so
 * nothing else on that day is overwritten.
 */
@Composable
fun EditDay(
    day: LocalDate, morning: Morning?, items: List<Habit>,
    onSave: (ticks: Map<String, Tick>, deleted: Set<Long>, skip: Tick?) -> Unit, onDismiss: () -> Unit,
) {
    var changed by remember { mutableStateOf(emptyMap<String, Tick>()) }
    var deleted by remember { mutableStateOf(emptySet<Long>()) }
    var skip by remember { mutableStateOf(morning?.skipped == true) }
    val pomodoros = morning?.pomodoros.orEmpty().filter { it.counts }
    val left = morning?.delete(deleted)
    fun done(h: Habit) = changed[h.id]?.done ?: (morning?.routine?.get(h.id)?.done == true)
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = Palette.CardHigh,
        title = { Text(Days.label(day)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SkipSwitch(skip) { skip = it }
                if (pomodoros.isNotEmpty()) DetailSection(words.pomodoros, Modifier.padding(top = 4.dp))
                for (p in pomodoros) {
                    PomodoroRow(p, p.start in deleted) { deleted = if (it) deleted + p.start else deleted - p.start }
                }
                if (items.isNotEmpty()) DetailSection(words.habits, Modifier.padding(top = if (pomodoros.isEmpty()) 4.dp else 16.dp))
                for (item in items) {
                    HabitTick(item.name, done(item), Modifier.heightIn(min = 44.dp), fixed = left?.finished(item) == true) {
                        changed = changed + (item.id to Tick(it, System.currentTimeMillis()))
                    }
                }
            }
        },
        confirmButton = { QuietButton(words.save, Palette.Accent) { onSave(changed, deleted, if (skip == (morning?.skipped == true)) null else Tick(skip, System.currentTimeMillis())) } },
        dismissButton = { QuietButton(words.cancel, onClick = onDismiss) },
    )
}

/** Skips the day, so that no habit is due on it. */
@Composable
private fun SkipSwitch(on: Boolean, onChange: (Boolean) -> Unit) {
    val haptics = LocalHapticFeedback.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(on, role = Role.Switch) {
            haptics.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
            onChange(it)
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(words.skipDay, style = MaterialTheme.typography.bodyMedium, color = Palette.Ink, modifier = Modifier.weight(1f))
        Switch(
            on, onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Palette.Ground, checkedTrackColor = Palette.Done, checkedBorderColor = Palette.Done,
                uncheckedThumbColor = Palette.Dim, uncheckedTrackColor = Palette.Card, uncheckedBorderColor = Palette.Edge,
            ),
        )
    }
}

/** One pomodoro in [EditDay]: when it ran, for how long, and Delete, which Undo takes back until Save. */
@Composable
private fun PomodoroRow(p: Pomodoro, deleted: Boolean, onDelete: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "${Days.time(p.start)}–${p.end?.let { Days.time(it) } ?: "…"}", style = MaterialTheme.typography.bodyMedium, color = if (deleted) Palette.Faint else Palette.Ink,
            textDecoration = if (deleted) TextDecoration.LineThrough else null, modifier = Modifier.weight(1f),
        )
        if (p.end != null && !deleted) {
            Text(words.duration((p.end - p.start + 30_000) / 60_000), style = MaterialTheme.typography.bodySmall, color = Palette.Dim)
        }
        QuietButton(if (deleted) words.undo else words.delete) { onDelete(!deleted) }
    }
}

/** The heading of one detail in [EditDay], e.g. "Habits". */
@Composable
private fun DetailSection(name: String, modifier: Modifier = Modifier) {
    Text(name, style = MaterialTheme.typography.labelMedium, color = Palette.Dim, modifier = modifier.padding(bottom = 2.dp))
}
