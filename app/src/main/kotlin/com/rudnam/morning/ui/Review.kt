package com.rudnam.morning.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rudnam.morning.model.Morning
import com.rudnam.morning.model.RoutineItem
import com.rudnam.morning.model.TimeSpent
import com.rudnam.morning.model.words
import java.time.LocalDate

private val LabelColors = listOf(
    Color(0xFFFF9473),
    Color(0xFFE3B08E),
    Color(0xFF9CC9B4),
    Color(0xFF8DA7B8),
    Color(0xFF5E727C),
)

private val MoodDots = listOf(
    Color(0xFF7B8A96),
    Color(0xFF8EA2AD),
    Color(0xFFB6B9A6),
    Color(0xFF9CC9B4),
    Color(0xFFFF9473),
)

/**
 * Unmixed Review screen: one timeframe (This week | This month) and one concept at a time (Focus | Habits | Mood).
 */
@Composable
fun ReviewScreen(mornings: List<Morning>, items: List<RoutineItem>, today: LocalDate) {
    var isMonth by rememberSaveable { mutableStateOf(false) }
    var tab by rememberSaveable { mutableIntStateOf(1) } // 0 = Focus, 1 = Habits, 2 = Mood
    var selectedLabel by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedMoodDay by rememberSaveable { mutableStateOf(today.toString()) }

    val from = if (isMonth) today.withDayOfMonth(1) else today.minusDays(6)
    val rangeDays = buildList {
        var d = from
        while (!d.isAfter(today)) {
            add(d)
            d = d.plusDays(1)
        }
    }
    val byDay = mornings.associateBy { LocalDate.parse(it.day) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(words.review, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            Row(
                Modifier.clip(MaterialTheme.shapes.small).background(Palette.Card).padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                SmallSegment(words.thisWeek, !isMonth) { isMonth = false }
                SmallSegment(words.thisMonth, isMonth) { isMonth = true }
            }
        }

        Column {
            Row(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                listOf(words.focus, words.habits, words.mood).forEachIndexed { idx, title ->
                    val on = tab == idx
                    Text(
                        title,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium),
                        color = if (on) Palette.Ink else Palette.Dim,
                        modifier = Modifier.clickable { tab = idx },
                    )
                }
            }
            HorizontalDivider(color = Palette.Line)
        }

        when (tab) {
            0 -> FocusReview(mornings, byDay, from, rangeDays, selectedLabel) { key ->
                selectedLabel = if (selectedLabel == key) null else key
            }
            1 -> HabitsReview(items, byDay, rangeDays, isMonth)
            else -> MoodReview(byDay, from, rangeDays, isMonth, selectedMoodDay) { selectedMoodDay = it }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun SmallSegment(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(8.dp))
            .background(if (selected) Palette.Edge else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium),
            color = if (selected) Palette.Ink else Palette.Dim,
        )
    }
}

@Composable
private fun FocusReview(
    mornings: List<Morning>,
    byDay: Map<LocalDate, Morning>,
    from: LocalDate,
    rangeDays: List<LocalDate>,
    selectedLabel: String?,
    onSelect: (String) -> Unit,
) {
    val totals = TimeSpent.totals(mornings, from)
    val totalMinutes = totals.sumOf { it.minutes }
    val activeDays = rangeDays.count { d -> byDay[d]?.pomodoros?.any { it.end != null && it.counts } == true }

    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Column {
            Text(TimeSpent.format(totalMinutes), style = MaterialTheme.typography.headlineMedium, color = Palette.Ink)
            Text(words.activeDaysOf(activeDays, rangeDays.size), style = MaterialTheme.typography.labelSmall, color = Palette.Faint)
        }
        if (totals.isEmpty()) {
            Text(words.noPomodorosYet, style = MaterialTheme.typography.bodyMedium, color = Palette.Dim)
            return@Column
        }
        Row(
            Modifier.fillMaxWidth().height(10.dp).clip(CircleShape),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            totals.forEachIndexed { i, t ->
                val key = t.label.orEmpty()
                val dimmed = selectedLabel != null && selectedLabel != key
                val weight = t.minutes.toFloat().coerceAtLeast(0.01f)
                Box(
                    Modifier.weight(weight).fillMaxHeight()
                        .background(LabelColors[i % LabelColors.size].copy(alpha = if (dimmed) 0.2f else 1f))
                        .clickable { onSelect(key) },
                )
            }
        }
        Column {
            totals.forEachIndexed { i, t ->
                val key = t.label.orEmpty()
                val dimmed = selectedLabel != null && selectedLabel != key
                val alpha = if (dimmed) 0.45f else 1f
                Row(
                    Modifier.fillMaxWidth().clickable { onSelect(key) }.padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(LabelColors[i % LabelColors.size].copy(alpha = alpha)))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        t.label ?: words.noLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = (if (t.label == null) Palette.Dim else Palette.Ink).copy(alpha = alpha),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(TimeSpent.format(t.minutes), style = MaterialTheme.typography.labelMedium, color = Palette.Dim.copy(alpha = alpha))
                }
                HorizontalDivider(color = Palette.Line)
            }
        }
    }
}

@Composable
private fun HabitsReview(
    items: List<RoutineItem>,
    byDay: Map<LocalDate, Morning>,
    rangeDays: List<LocalDate>,
    isMonth: Boolean,
) {
    if (items.isEmpty()) {
        Text(words.noHabitsYet, style = MaterialTheme.typography.bodyMedium, color = Palette.Dim)
        return
    }
    if (!isMonth) {
        Column {
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                Row(Modifier.width(154.dp)) {
                    rangeDays.forEachIndexed { i, d ->
                        Text(
                            words.weekdays[d.dayOfWeek.value % 7].take(1),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (i == rangeDays.lastIndex) FontWeight.SemiBold else FontWeight.Normal),
                            color = if (i == rangeDays.lastIndex) Palette.Ink else Palette.Faint,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Spacer(Modifier.width(38.dp))
            }
            items.forEach { item ->
                val dueDays = rangeDays.filter { item.isDueOn(it) }
                val doneCount = dueDays.count { byDay[it]?.done(item) == true }
                Row(Modifier.fillMaxWidth().padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(item.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                    Row(Modifier.width(154.dp), verticalAlignment = Alignment.CenterVertically) {
                        rangeDays.forEach { d ->
                            val due = item.isDueOn(d)
                            val done = byDay[d]?.done(item) == true
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                when {
                                    !due -> Box(Modifier.size(4.dp).clip(CircleShape).background(Palette.Faint.copy(alpha = 0.45f)))
                                    done -> Box(Modifier.size(10.dp).clip(CircleShape).background(Palette.Done))
                                    else -> Box(Modifier.size(10.dp).border(1.dp, Palette.Edge, CircleShape))
                                }
                            }
                        }
                    }
                    Text("$doneCount/${dueDays.size}", style = MaterialTheme.typography.labelSmall, color = Palette.Dim, textAlign = TextAlign.End, modifier = Modifier.width(38.dp))
                }
                HorizontalDivider(color = Palette.Line)
            }
        }
    } else {
        Column {
            items.forEach { item ->
                val dueDays = rangeDays.filter { item.isDueOn(it) }
                val doneCount = dueDays.count { byDay[it]?.done(item) == true }
                val fraction = if (dueDays.isNotEmpty()) doneCount.toFloat() / dueDays.size else 0f
                Column(Modifier.fillMaxWidth().padding(vertical = 13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(item.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text("$doneCount/${dueDays.size}", style = MaterialTheme.typography.labelSmall, color = Palette.Dim)
                    }
                    Progress(fraction, Palette.Done)
                }
                HorizontalDivider(color = Palette.Line)
            }
        }
    }
}

@Composable
private fun MoodReview(
    byDay: Map<LocalDate, Morning>,
    from: LocalDate,
    rangeDays: List<LocalDate>,
    isMonth: Boolean,
    selectedDay: String,
    onSelect: (String) -> Unit,
) {
    if (!isMonth) {
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            rangeDays.forEachIndexed { i, d ->
                val mood = byDay[d]?.journal?.mood?.takeIf { it in 1..5 }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        words.weekdays[d.dayOfWeek.value % 7],
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (i == rangeDays.lastIndex) FontWeight.SemiBold else FontWeight.Normal),
                        color = if (i == rangeDays.lastIndex) Palette.Ink else Palette.Faint,
                    )
                    if (mood != null) Face(mood, on = true, 24.dp)
                    else Box(Modifier.size(24.dp).border(1.dp, Palette.Line, CircleShape))
                    Text(mood?.let { words.moods[it - 1] } ?: "—", style = MaterialTheme.typography.labelSmall, color = Palette.Dim, maxLines = 1)
                }
            }
        }
    } else {
        val offset = (from.dayOfWeek.value - 1) // Mon=0 .. Sun=6
        val cells: List<LocalDate?> = List(offset) { null } + rangeDays
        val weeks = cells.chunked(7)
        val selDate = runCatching { LocalDate.parse(selectedDay) }.getOrNull()?.takeIf { !it.isBefore(from) && !it.isAfter(rangeDays.last()) } ?: rangeDays.last()
        val selMood = byDay[selDate]?.journal?.mood?.takeIf { it in 1..5 }

        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth()) {
                listOf(1, 2, 3, 4, 5, 6, 0).forEach { wd ->
                    Text(words.weekdays[wd].take(1), style = MaterialTheme.typography.labelSmall, color = Palette.Faint, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                weeks.forEach { week ->
                    Row(Modifier.fillMaxWidth()) {
                        for (i in 0..6) {
                            val d = week.getOrNull(i)
                            if (d == null) {
                                Spacer(Modifier.weight(1f))
                            } else {
                                val mood = byDay[d]?.journal?.mood?.takeIf { it in 1..5 }
                                val active = d == selDate
                                Column(
                                    Modifier.weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (active) Palette.Card else Color.Transparent)
                                        .clickable { onSelect(d.toString()) }
                                        .padding(vertical = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Text(
                                        "${d.dayOfMonth}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal),
                                        color = if (active) Palette.Ink else Palette.Dim,
                                    )
                                    Box(
                                        Modifier.size(8.dp).clip(CircleShape)
                                            .then(if (mood != null) Modifier.background(MoodDots[mood - 1]) else Modifier.border(1.dp, Palette.Line, CircleShape)),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = Palette.Line)
            Text(
                buildString {
                    append(words.logDay(selDate))
                    append(" · ")
                    append(selMood?.let { words.moods[it - 1] } ?: "—")
                },
                style = MaterialTheme.typography.bodyMedium,
                color = Palette.Dim,
            )
        }
    }
}
