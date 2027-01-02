package com.rudnam.morning.ui

import androidx.compose.foundation.background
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
import com.rudnam.morning.model.Habit
import com.rudnam.morning.model.HabitDays
import com.rudnam.morning.model.Morning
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

/**
 * Unmixed Review screen: one timeframe (This week | This month) and one concept at a time (Focus | Habits).
 */
@Composable
fun ReviewScreen(mornings: List<Morning>, items: List<Habit>, today: LocalDate) {
    var isMonth by rememberSaveable { mutableStateOf(false) }
    var tab by rememberSaveable { mutableIntStateOf(1) } // 0 = Focus, 1 = Habits
    var selectedLabel by rememberSaveable { mutableStateOf<String?>(null) }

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
                listOf(words.focus, words.habits).forEachIndexed { idx, title ->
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
            else -> HabitsReview(items, HabitDays(today, mornings), rangeDays, isMonth)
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
    items: List<Habit>,
    habitDays: HabitDays,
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
                            words.weekdays[d.dayOfWeek.value % 7],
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
                val (done, of) = habitDays.tally(item, rangeDays)
                Row(Modifier.fillMaxWidth().padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(item.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                    HabitDots(rangeDays.map { habitDays.mark(item, it) }, width = 22.dp)
                    Text("$done/$of", style = MaterialTheme.typography.labelSmall, color = Palette.Dim, textAlign = TextAlign.End, modifier = Modifier.width(38.dp))
                }
                HorizontalDivider(color = Palette.Line)
            }
        }
    } else {
        Column {
            items.forEach { item ->
                val (done, of) = habitDays.tally(item, rangeDays)
                val fraction = if (of > 0) done.toFloat() / of else 0f
                Column(Modifier.fillMaxWidth().padding(vertical = 13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(item.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text("$done/$of", style = MaterialTheme.typography.labelSmall, color = Palette.Dim)
                    }
                    Progress(fraction, Palette.Done)
                }
                HorizontalDivider(color = Palette.Line)
            }
        }
    }
}
