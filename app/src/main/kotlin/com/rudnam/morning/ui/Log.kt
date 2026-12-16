package com.rudnam.morning.ui

import com.rudnam.morning.model.words
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.rudnam.morning.model.Days
import com.rudnam.morning.model.LogRow
import com.rudnam.morning.model.Morning
import com.rudnam.morning.model.Span
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import java.time.LocalDate
import java.time.ZoneId

private sealed interface LogItem {
    val key: String
    data class Month(val name: String) : LogItem { override val key get() = "m$name" }
    data class Day(val row: LogRow) : LogItem { override val key get() = row.date.toString() }
}

private fun items(rows: List<LogRow>, today: LocalDate): List<LogItem> = buildList {
    var month: String? = null
    for (r in rows) {
        val name = words.month(r.date, withYear = r.date.year != today.year)
        if (name != month) add(LogItem.Month(name)).also { month = name }
        add(LogItem.Day(r))
    }
}

/** One plain row per morning, newest first. Tap a row to fix its times. */
@Composable
fun LogScreen(rows: List<LogRow>, today: LocalDate, onTimeSpent: () -> Unit = {}, onTap: (LocalDate) -> Unit) {
    if (rows.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Text(
                "Each morning gets one row here, starting with your first walk, pomodoro or alarm.",
                style = MaterialTheme.typography.bodyMedium, color = Palette.Dim, textAlign = TextAlign.Center,
            )
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp)) {
        val list = items(rows, today)
        items(list, key = { it.key }) { item ->
            when (item) {
                is LogItem.Month -> Column(Modifier.animateItem()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(item.name, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f).padding(top = 8.dp, bottom = 10.dp))
                        // Only beside the newest month: one way in is enough.
                        if (item == list.first()) Box(Modifier.offset(x = 8.dp)) { OpenLink(words.timeSpent, onTimeSpent) }
                    }
                    Axis()
                }
                is LogItem.Day -> DayRow(item.row, Modifier.animateItem()) { onTap(item.row.date) }
            }
        }
    }
}

/** The timeline's span: 5:00 to 7:30, where mornings happen. */
private const val FROM = 5 * 60
private const val SPAN = 150f

/** The hours over the timelines, once per month. */
@Composable
private fun Axis() {
    Row(Modifier.fillMaxWidth().padding(start = 56.dp, bottom = 4.dp)) {
        listOf("5:00", "6:00", "7:00").forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = Palette.Faint, modifier = Modifier.weight(if (it == "7:00") 0.2f else 0.4f)) }
        Text("7:30", style = MaterialTheme.typography.labelSmall, color = Palette.Faint)
    }
}

/** A morning as a bar: the walk in green, finished pomodoros in orange. */
@Composable
private fun Timeline(spans: List<Span>, modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxWidth().height(8.dp)) {
        val r = CornerRadius(4.dp.toPx())
        drawRoundRect(Color(0xFF131B1F), cornerRadius = r)
        for (s in spans) {
            val l = ((s.from - FROM) / SPAN).coerceIn(0f, 1f)
            val w = ((s.to - FROM) / SPAN).coerceIn(0f, 1f) - l
            if (w <= 0f) continue
            val c = when (s.kind) { Span.Kind.Walk -> Palette.Done; Span.Kind.Pomodoro -> Palette.Accent }
            drawRoundRect(c, topLeft = Offset(l * size.width, 0f), size = Size(maxOf(w * size.width, 3.dp.toPx()), size.height), cornerRadius = r)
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
private fun DayRow(r: LogRow, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                words.logDay(r.date),
                style = MaterialTheme.typography.titleSmall, modifier = Modifier.width(56.dp),
            )
            Timeline(r.spans, Modifier.weight(1f))
        }
        val text = listOf(r.walk, r.focus).filter { it.isNotEmpty() }.joinToString(" · ")
        Row(Modifier.padding(start = 56.dp, top = 4.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, style = MaterialTheme.typography.bodySmall, color = if (text == "—") Palette.Faint else Palette.Dim, modifier = Modifier.weight(1f))
            r.label?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Palette.Accent, modifier = Modifier.padding(start = 8.dp)) }
        }
        HorizontalDivider(color = Palette.Line)
    }
}

/** Minutes after midnight, read back as millis on [day] (a day runs 04:00 to 04:00). */
fun atDay(day: LocalDate, minutes: Int, zone: ZoneId = ZoneId.systemDefault()): Long {
    val date = if (minutes < Days.START_HOUR * 60) day.plusDays(1) else day
    return date.atTime(minutes / 60, minutes % 60).atZone(zone).toInstant().toEpochMilli()
}

private fun minutesOf(millis: Long, zone: ZoneId = ZoneId.systemDefault()): Int =
    java.time.Instant.ofEpochMilli(millis).atZone(zone).let { it.hour * 60 + it.minute }

/**
 * A morning's details, opened by tapping its row in the log. Each detail is a
 * [DetailSection]; the walk (its start and end, or no walk) is the first.
 */
@Composable
fun EditDay(day: LocalDate, morning: Morning?, onSave: (Morning) -> Unit, onDismiss: () -> Unit) {
    var m by remember { mutableStateOf(morning ?: Morning(day.toString())) }
    var picking by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.CardHigh,
        title = {
            Column {
                Text(words.editDetails)
                Text(Days.label(day), style = MaterialTheme.typography.bodyMedium, color = Palette.Dim, modifier = Modifier.padding(top = 2.dp))
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(words.editDetailsHint, style = MaterialTheme.typography.bodyMedium, color = Palette.Dim, modifier = Modifier.padding(bottom = 12.dp))
                DetailSection(words.walk)
                TimeRow(words.start, m.walkStart?.let { Days.time(it) } ?: words.notSet, enabled = !m.walkSkipped) { picking = "start" }
                TimeRow(words.end, m.walkEnd?.let { Days.time(it) } ?: words.notSet, enabled = !m.walkSkipped) { picking = "end" }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { m = m.copy(walkSkipped = !m.walkSkipped) }) {
                    Checkbox(
                        m.walkSkipped, onCheckedChange = { m = m.copy(walkSkipped = it) },
                        colors = CheckboxDefaults.colors(checkedColor = Palette.Accent, checkmarkColor = Palette.OnAccent),
                    )
                    Text(words.noWalk, style = MaterialTheme.typography.bodyLarge)
                }
            }
        },
        confirmButton = { QuietButton(words.save, Palette.Accent) { onSave(if (m.walkSkipped) m.copy(walkStart = null, walkEnd = null) else m) } },
        dismissButton = { QuietButton(words.cancel, onClick = onDismiss) },
    )
    picking?.let { which ->
        val current = if (which == "start") m.walkStart else m.walkEnd
        PickTime(
            title = if (which == "start") words.walkStart else words.walkEnd,
            initial = current?.let { minutesOf(it) } ?: (m.walkStart?.let { minutesOf(it) + 20 } ?: 5 * 60 + 10),
            onPick = { min ->
                if (min != null) {
                    val at = atDay(day, min)
                    m = if (which == "start") m.copy(walkStart = at) else m.copy(walkEnd = at)
                }
                picking = null
            },
            onDismiss = { picking = null },
        )
    }
}

/** The heading of one detail in [EditDay], e.g. "Walk". */
@Composable
private fun DetailSection(name: String) {
    Text(name, style = MaterialTheme.typography.labelMedium, color = Palette.Dim, modifier = Modifier.padding(bottom = 2.dp))
}

@Composable
private fun TimeRow(name: String, value: String, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, style = MaterialTheme.typography.bodyLarge, color = if (enabled) Palette.Ink else Palette.Faint, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyLarge, color = if (enabled) Palette.Accent else Palette.Faint)
    }
}

/** A 24-hour time picker. With [offLabel], it also offers turning the time off (onPick(null)). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickTime(title: String, initial: Int, onPick: (Int?) -> Unit, onDismiss: () -> Unit, offLabel: String? = null) {
    val state = rememberTimePickerState(initialHour = initial / 60 % 24, initialMinute = initial % 60, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.CardHigh,
        title = { Text(title) },
        text = {
            TimePicker(
                state,
                colors = TimePickerDefaults.colors(
                    clockDialColor = Palette.Card,
                    selectorColor = Palette.Accent,
                    timeSelectorSelectedContainerColor = Palette.Accent.copy(alpha = 0.22f),
                    timeSelectorSelectedContentColor = Palette.Accent,
                    timeSelectorUnselectedContainerColor = Palette.Card,
                ),
            )
        },
        confirmButton = { QuietButton(words.set, Palette.Accent) { onPick(state.hour * 60 + state.minute) } },
        dismissButton = {
            Row {
                offLabel?.let { QuietButton(it) { onPick(null) } }
                QuietButton(words.cancel, onClick = onDismiss)
            }
        },
    )
}
