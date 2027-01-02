package com.rudnam.morning.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rudnam.morning.model.Habit
import com.rudnam.morning.model.History
import com.rudnam.morning.model.Morning
import com.rudnam.morning.model.TimeSpent
import com.rudnam.morning.model.words
import java.time.LocalDate

/** A habit's last twelve weeks, a column each, and how the last six compare with the six before. */
@Composable
fun HabitScreen(habit: Habit, mornings: List<Morning>, today: LocalDate, onEdit: () -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val h = remember(habit, mornings, today) { History.of(habit, mornings, today) }
    Column(Modifier.fillMaxSize().background(Palette.Ground).systemBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onBack).heightIn(min = 48.dp).padding(end = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(Modifier.rotate(90f)) { Chevron() }
                Text(words.today, style = MaterialTheme.typography.labelLarge, color = Palette.Dim)
            }
            Spacer(Modifier.weight(1f))
            Box(Modifier.offset(x = 12.dp)) { QuietButton(words.edit, onClick = onEdit) }
        }
        Text(habit.name, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 6.dp, bottom = 14.dp))
        Row(Modifier.padding(bottom = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${h.n}", style = MaterialTheme.typography.displaySmall, modifier = Modifier.alignByBaseline())
            Text(
                if (habit.times > 0) words.ofWeeksWith(h.of, habit.times) else if (habit.days.isNotEmpty()) words.ofSetDays(h.of) else if (h.of < 30) words.ofDays(h.of) else words.ofLastDays(h.of),
                style = MaterialTheme.typography.bodyLarge, color = Palette.Dim, modifier = Modifier.alignByBaseline(),
            )
        }
        Weeks(h, today)
        Spacer(Modifier.height(18.dp))
        Fact(words.last6Weeks, words.nDays(h.recent))
        Fact(words.the6Before, words.nDays(h.before))
        Fact(words.thisWeek, if (habit.times > 0) words.nOf(h.thisWeek, habit.times) else words.nDays(h.thisWeek))
        if (habit.pomodoro) Fact(words.focusTime, TimeSpent.format(h.minutes))
    }
}

@Composable
private fun Fact(name: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
        Text(name, style = MaterialTheme.typography.bodyMedium, color = Palette.Dim, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = Palette.Ink)
    }
    HorizontalDivider(color = Palette.Line)
}

/** How long a week takes to fade in, and how far behind the one before it starts. */
private const val FADE_MS = 200f
private const val STAGGER_MS = 14f

private val DAY_NAME = 22.dp

/** Twelve weeks, a column each, oldest first: they come in one after the other, once. */
@Composable
private fun Weeks(h: History, today: LocalDate) {
    val whole = FADE_MS + STAGGER_MS * (History.WEEKS - 1)
    val clock = remember { Animatable(0f) }
    LaunchedEffect(Unit) { clock.animateTo(whole, tween(whole.toInt(), easing = LinearEasing)) }
    // Read only while drawing, so the fade redraws and nothing is laid out again.
    fun Modifier.column(i: Int) = graphicsLayer { alpha = ((clock.value - i * STAGGER_MS) / FADE_MS).coerceIn(0f, 1f) }
    val months = h.weeks.map { it.days.first().monthValue }
    Column(
        Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "${words.last6Weeks}: ${words.nDays(h.recent)}" },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Spacer(Modifier.width(DAY_NAME))
            h.weeks.forEachIndexed { i, week ->
                // A month is named over the first week that starts in it, unless the next name would run into it.
                val named = if (i == 0) months[0] == months[2] else months[i] != months[i - 1]
                Text(
                    if (named) words.monthShort(week.days.first()) else "", style = MaterialTheme.typography.labelSmall, color = Palette.Dim,
                    softWrap = false, overflow = TextOverflow.Visible, modifier = Modifier.weight(1f).column(i),
                )
            }
        }
        words.weekdays.forEachIndexed { d, name ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(name, style = MaterialTheme.typography.labelSmall, color = Palette.Dim, softWrap = false, modifier = Modifier.width(DAY_NAME))
                h.weeks.forEachIndexed { i, week ->
                    val later = week.days[d] > today
                    // A skipped day is a speck, as in the habit's week.
                    val skipped = week.skipped[d] && !week.done[d] && !later
                    val color = if (week.done[d]) Palette.Done else if (later || skipped) Color.Transparent else Palette.Card
                    Box(Modifier.weight(1f).column(i).aspectRatio(1f).clip(RoundedCornerShape(6.dp)).background(color), contentAlignment = Alignment.Center) {
                        if (skipped) Box(Modifier.size(4.dp).background(Palette.Edge, CircleShape))
                    }
                }
            }
        }
    }
}
