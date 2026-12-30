package com.rudnam.morning.ui

import com.rudnam.morning.model.words
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rudnam.morning.focus.FocusState
import com.rudnam.morning.focus.FocusService
import com.rudnam.morning.focus.Phase
import com.rudnam.morning.model.Days
import com.rudnam.morning.model.IndoorsReason
import com.rudnam.morning.model.Morning
import com.rudnam.morning.model.Settings
import com.rudnam.morning.model.WalkVerdict
import com.rudnam.morning.model.WeatherRules
import com.rudnam.morning.weather.WeatherState
import java.time.LocalDate
import kotlin.math.roundToInt

/** Everything the Today screen shows; the screen itself keeps no state. */
data class TodayState(
    val today: LocalDate,
    val morning: Morning?,
    val settings: Settings,
    val focus: FocusState,
    val now: Long,
    val issues: List<Issue> = emptyList(),
    /** The version Play can update to ("1.4"), when it's worth offering now. */
    val update: String? = null,
    /** A pomodoro running in the web app: shown here, controlled there. */
    val web: FocusState? = null,
    val weather: WeatherState? = null,
    val yesterday: Morning? = null,
)

class TodayActions(
    /** Ticks (true) or unticks a routine item, by id. */
    val tick: (String, Boolean) -> Unit = { _, _ -> },
    val focusStart: () -> Unit = {},
    val pause: () -> Unit = {},
    val resume: () -> Unit = {},
    val stop: () -> Unit = {},
    val fix: (Issue) -> Unit = {},
    /** Opens the sheet to change what you focus on and for how long. */
    val choose: () -> Unit = {},
    /** Opens the running pomodoro full screen. */
    val open: () -> Unit = {},
    val updateNow: () -> Unit = {},
    val updateLater: () -> Unit = {},
    val allowLocation: () -> Unit = {},
    val refreshWeather: () -> Unit = {},
    /** Opens today's journal page. */
    val journal: () -> Unit = {},
)

@Composable
fun TodayScreen(s: TodayState, a: TodayActions) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(Days.label(s.today), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 10.dp, bottom = 6.dp))
        for (issue in Issue.entries) {
            AnimatedVisibility(issue in s.issues, enter = fadeIn(Motion.effects()) + expandVertically(Motion.size), exit = fadeOut(Motion.effectsFast()) + shrinkVertically(Motion.size)) {
                IssueCard(issue) { a.fix(issue) }
            }
        }
        WeatherCard(s.weather, a.allowLocation, a.refreshWeather)
        FocusCard(s, a)
        val yesterday = s.morning?.let { m -> s.yesterday } ?: s.yesterday
        AnimatedVisibility(
            s.settings.routine.isNotEmpty(),
            enter = fadeIn(Motion.effects()) + expandVertically(Motion.size), exit = fadeOut(Motion.effectsFast()) + shrinkVertically(Motion.size),
        ) {
            RoutineCard(s.settings.routine, s.morning, a.tick, today = s.today, yesterday = yesterday)
        }
        JournalCard(s.morning?.journal, a.journal)
        // Below the morning, not above it: an update can wait, the morning can't.
        // Remembers the last version while it leaves, so the card doesn't empty as it shrinks.
        var shown by remember { mutableStateOf(s.update) }
        if (s.update != null) shown = s.update
        AnimatedVisibility(s.update != null, enter = fadeIn(Motion.effects()) + expandVertically(Motion.size), exit = fadeOut(Motion.effectsFast()) + shrinkVertically(Motion.size)) {
            shown?.let { UpdateCard(it, a.updateNow, a.updateLater) }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun UpdateCard(version: String, onUpdate: () -> Unit, onLater: () -> Unit) {
    Panel {
        Text(words.updateReady(version), style = MaterialTheme.typography.titleMedium)
        Text(
            words.updateBody,
            style = MaterialTheme.typography.bodySmall, color = Palette.Dim, modifier = Modifier.padding(top = 2.dp),
        )
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            SideButton(words.update, Modifier.weight(1f), onUpdate) // the morning keeps the orange
            Spacer(Modifier.padding(4.dp))
            QuietButton(words.later, onClick = onLater)
        }
    }
}

@Composable
private fun IssueCard(issue: Issue, onFix: () -> Unit) {
    Panel(border = BorderStroke(1.dp, Palette.Accent.copy(alpha = 0.55f))) {
        Text(issue.title, style = MaterialTheme.typography.titleMedium)
        Text(issue.text, style = MaterialTheme.typography.bodySmall, color = Palette.Dim, modifier = Modifier.padding(top = 2.dp))
        Text(
            words.openSettings,
            style = MaterialTheme.typography.labelLarge, color = Palette.Accent,
            modifier = Modifier.padding(top = 10.dp).clickable(onClick = onFix).padding(vertical = 4.dp),
        )
    }
}

@Composable
private fun WeatherCard(state: WeatherState?, onAllowLocation: () -> Unit, onRefresh: () -> Unit) {
    val showable = state is WeatherState.Ready || state is WeatherState.NeedsPermission
    var shown by remember { mutableStateOf(state.takeIf { showable }) }
    if (showable) shown = state
    AnimatedVisibility(
        visible = showable,
        enter = fadeIn(Motion.effects()) + expandVertically(Motion.size),
        exit = fadeOut(Motion.effectsFast()) + shrinkVertically(Motion.size),
    ) {
        when (val w = shown) {
            is WeatherState.Ready -> {
                val snapshot = w.snapshot
                val condition = words.weatherCondition(WeatherRules.condition(snapshot.weatherCode))
                val advice = WeatherRules.advice(snapshot)
                val source = remember { MutableInteractionSource() }
                Panel(Modifier.then(pressScale(source, 0.985f)).clickable(interactionSource = source, indication = LocalIndication.current, onClick = onRefresh)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(words.weather, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Text(
                            "${snapshot.tempC.roundToInt()}° · $condition",
                            style = MaterialTheme.typography.bodySmall,
                            color = Palette.Dim,
                        )
                    }
                    if (advice.verdict == WalkVerdict.Good) {
                        Text(
                            words.goodForWalk,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Palette.Done,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    } else {
                        val reason = advice.reason
                        val note = if (reason != null && reason != IndoorsReason.Precipitation) {
                            "${words.stayIndoors} · ${words.indoorsReason(reason)}"
                        } else {
                            words.stayIndoors
                        }
                        Text(
                            note,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Palette.Dim,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }
            WeatherState.NeedsPermission -> {
                Panel {
                    Text(words.weather, style = MaterialTheme.typography.titleMedium)
                    Text(
                        words.weatherPermissionHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = Palette.Dim,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    Text(
                        words.allowLocation,
                        style = MaterialTheme.typography.labelLarge,
                        color = Palette.Accent,
                        modifier = Modifier.padding(top = 10.dp).clickable(onClick = onAllowLocation).padding(vertical = 4.dp),
                    )
                }
            }
            else -> {}
        }
    }
}

/** Fades and lifts slightly between states, so a tap visibly lands without anything jumping. */
private fun <S> stateChange(): androidx.compose.animation.AnimatedContentTransitionScope<S>.() -> androidx.compose.animation.ContentTransform = {
    (fadeIn(Motion.effects()) + slideInVertically(Motion.slide) { it / 6 }) togetherWith
        (fadeOut(Motion.effectsFast()) + slideOutVertically(Motion.slide) { -it / 8 })
}

@Composable
private fun FocusCard(s: TodayState, a: TodayActions) {
    val web = s.web?.takeIf { s.focus.phase == Phase.Idle }
    val f = web ?: s.focus
    val running = f.phase != Phase.Idle
    val finished = s.morning?.finished ?: 0
    val focusCardMod = if (running && web == null) Modifier.clickable(onClick = a.open) else Modifier
    val heroGlow = androidx.compose.ui.graphics.Brush.radialGradient(
        colors = listOf(Palette.Accent.copy(alpha = 0.11f), Palette.Accent.copy(alpha = 0.02f), androidx.compose.ui.graphics.Color.Transparent),
        center = androidx.compose.ui.geometry.Offset(500f, -120f),
        radius = 860f,
    )
    Column(
        focusCardMod
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(androidx.compose.ui.graphics.Color(0xFF131C21))
            .background(heroGlow)
            .border(1.dp, androidx.compose.ui.graphics.Color.White.copy(alpha = 0.075f), MaterialTheme.shapes.large)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(words.focus, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            val tag = when {
                web != null -> words.onTheWeb
                f.phase == Phase.Break -> words.focusBreak
                running -> words.pomodoro(f.number)
                finished > 0 -> words.doneToday(finished)
                else -> ""
            }
            AnimatedContent(tag, transitionSpec = stateChange(), label = "focusTag") { t ->
                Text(t, style = MaterialTheme.typography.bodySmall, color = if (t.endsWith("today")) Palette.Done else Palette.Dim)
            }
        }
        if (!running) LabelChip(s.settings.label, Modifier.padding(top = 12.dp), a.choose)
        else if (s.settings.label.isNotBlank()) Text(s.settings.label, style = MaterialTheme.typography.bodySmall, color = Palette.Dim, modifier = Modifier.padding(top = 4.dp))
        val left = if (running) f.remaining(s.now) else s.settings.focusMinutes * 60_000L
        RollingText(
            FocusService.clock(left),
            style = MaterialTheme.typography.displayLarge,
            color = if (running) Palette.Ink else Palette.Faint,
            modifier = Modifier.padding(top = 10.dp),
        )
        AnimatedVisibility(running, enter = fadeIn(Motion.effects()) + expandVertically(Motion.size), exit = fadeOut(Motion.effectsFast()) + shrinkVertically(Motion.size)) {
            val fraction = if (f.length > 0) 1f - left.toFloat() / f.length else 0f
            Progress(fraction, if (f.phase == Phase.Break) Palette.Done else Palette.Accent, Modifier.padding(top = 12.dp))
        }
        if (web == null) {
            AnimatedContent(running to f.paused, transitionSpec = stateChange(), label = "focusButtons") { (on, paused) ->
                Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!on) {
                        // Orange until the first pomodoro of the day: it's the next thing to do.
                        val next = finished == 0
                        ActionButton(if (finished > 0) words.startAnother else words.startFocus, next, Modifier.weight(1f), a.focusStart)
                    } else {
                        SideButton(if (paused) words.resume else words.pause, Modifier.weight(1f), if (paused) a.resume else a.pause)
                        HoldButton(words.holdToStop, Modifier.weight(1f), onDone = a.stop)
                    }
                }
            }
        }
    }
}

/** What you're focusing on, as a chip that opens the start sheet. */
@Composable
fun LabelChip(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Row(
        modifier
            .then(pressScale(source, 0.97f))
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(Palette.CardHigh)
            .border(1.dp, Palette.Edge, androidx.compose.foundation.shape.CircleShape)
            .clickable(interactionSource = source, indication = LocalIndication.current, onClick = onClick)
            .heightIn(min = 36.dp)
            .padding(start = 14.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            label.ifBlank { words.whatAreYouOn },
            style = MaterialTheme.typography.labelLarge,
            color = if (label.isBlank()) Palette.Dim else Palette.Ink,
            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Chevron()
    }
}

/** A small down chevron. */
@Composable
fun Chevron(color: androidx.compose.ui.graphics.Color = Palette.Dim) {
    androidx.compose.foundation.Canvas(Modifier.size(14.dp)) {
        val p = androidx.compose.ui.graphics.Path().apply {
            moveTo(size.width * .25f, size.height * .4f)
            lineTo(size.width * .5f, size.height * .65f)
            lineTo(size.width * .75f, size.height * .4f)
        }
        drawPath(p, color, style = androidx.compose.ui.graphics.drawscope.Stroke(1.6.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
    }
}
