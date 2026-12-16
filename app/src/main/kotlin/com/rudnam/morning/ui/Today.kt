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
import androidx.compose.foundation.background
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
import com.rudnam.morning.model.Morning
import com.rudnam.morning.model.Settings
import java.time.LocalDate

enum class Walk { Ready, Walking, Done, Skipped }

fun walkOf(m: Morning?): Walk = when {
    m == null -> Walk.Ready
    m.walkSkipped -> Walk.Skipped
    m.walkStart != null && m.walkEnd != null -> Walk.Done
    m.walkStart != null -> Walk.Walking
    else -> Walk.Ready
}

/** Everything the Today screen shows; the screen itself keeps no state. */
data class TodayState(
    val today: LocalDate,
    val morning: Morning?,
    val settings: Settings,
    val focus: FocusState,
    val now: Long,
    /** "Alarm 5:00" today, or "Next alarm We 5:00". */
    val alarm: String?,
    val issues: List<Issue> = emptyList(),
    /** The version Play can update to ("1.4"), when it's worth offering now. */
    val update: String? = null,
    /** A pomodoro running in the web app: shown here, controlled there. */
    val web: FocusState? = null,
)

class TodayActions(
    val walkStart: () -> Unit = {},
    val walkDone: () -> Unit = {},
    val walkSkip: () -> Unit = {},
    val walkUndo: () -> Unit = {},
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
)

@Composable
fun TodayScreen(s: TodayState, a: TodayActions) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(Days.label(s.today), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            s.alarm?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.Dim) }
        }
        for (issue in Issue.entries) {
            AnimatedVisibility(issue in s.issues, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                IssueCard(issue) { a.fix(issue) }
            }
        }
        WalkCard(s, a)
        FocusCard(s, a)
        // Below the morning, not above it: an update can wait, the walk can't.
        // Remembers the last version while it leaves, so the card doesn't empty as it shrinks.
        var shown by remember { mutableStateOf(s.update) }
        if (s.update != null) shown = s.update
        AnimatedVisibility(s.update != null, enter = fadeIn(Motion.enter()) + expandVertically(Motion.enter()), exit = fadeOut() + shrinkVertically()) {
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
    Panel(Modifier.border(BorderStroke(1.dp, Palette.Accent.copy(alpha = 0.6f)), MaterialTheme.shapes.large)) {
        Text(issue.title, style = MaterialTheme.typography.titleMedium)
        Text(issue.text, style = MaterialTheme.typography.bodySmall, color = Palette.Dim, modifier = Modifier.padding(top = 2.dp))
        Text(
            words.openSettings,
            style = MaterialTheme.typography.labelLarge, color = Palette.Accent,
            modifier = Modifier.padding(top = 10.dp).clickable(onClick = onFix).padding(vertical = 4.dp),
        )
    }
}

/** Fades and lifts slightly between states, so a tap visibly lands without anything jumping. */
private fun <S> stateChange(): androidx.compose.animation.AnimatedContentTransitionScope<S>.() -> androidx.compose.animation.ContentTransform = {
    (fadeIn(Motion.enter(280)) + slideInVertically(Motion.slide) { it / 6 }) togetherWith
        (fadeOut(Motion.exit(120)) + slideOutVertically(Motion.slide) { -it / 8 })
}

@Composable
private fun WalkCard(s: TodayState, a: TodayActions) {
    val m = s.morning
    val walk = walkOf(m)
    // Once it's done, the walk folds into one quiet line: the morning has moved on to focus.
    if (walk == Walk.Done) {
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(words.walk, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(
                    "${Days.time(m!!.walkStart!!)} – ${Days.time(m.walkEnd!!)} · ${minutes(m.walkEnd - m.walkStart)}",
                    style = MaterialTheme.typography.bodySmall, color = Palette.Dim,
                )
            }
        }
        return
    }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(words.walk, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            AnimatedContent(walk, transitionSpec = stateChange(), label = "walkTag") { w ->
                when (w) {
                    Walk.Done -> Tag(words.done, Palette.Done)
                    Walk.Walking -> Tag(words.walking, Palette.Accent)
                    Walk.Skipped -> Tag(words.skipped)
                    Walk.Ready -> Spacer(Modifier)
                }
            }
        }
        AnimatedContent(walk, transitionSpec = stateChange(), label = "walk") { w ->
            Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                when (w) {
                    Walk.Ready -> Row(verticalAlignment = Alignment.CenterVertically) {
                        MainButton(words.start, Modifier.weight(1f), a.walkStart)
                        Spacer(Modifier.padding(4.dp))
                        QuietButton(words.skipToday, onClick = a.walkSkip)
                    }
                    Walk.Walking -> {
                        val start = m!!.walkStart!!
                        Text(
                            words.sinceFor(Days.time(start), minutes(s.now - start)),
                            style = MaterialTheme.typography.bodySmall, color = Palette.Dim,
                        )
                        MainButton(words.done, Modifier.fillMaxWidth().padding(top = 12.dp), a.walkDone)
                    }
                    Walk.Done -> Text(
                        "${Days.time(m!!.walkStart!!)} – ${Days.time(m.walkEnd!!)} · ${minutes(m.walkEnd - m.walkStart)}",
                        style = MaterialTheme.typography.bodySmall, color = Palette.Dim,
                    )
                    Walk.Skipped -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(words.noWalkToday, style = MaterialTheme.typography.bodySmall, color = Palette.Dim, modifier = Modifier.weight(1f))
                        QuietButton(words.undo, onClick = a.walkUndo)
                    }
                }
            }
        }
    }
}

private fun minutes(ms: Long): String {
    val m = (ms / 60_000).coerceAtLeast(0)
    return words.duration(m)
}

@Composable
private fun FocusCard(s: TodayState, a: TodayActions) {
    val web = s.web?.takeIf { s.focus.phase == Phase.Idle }
    val f = web ?: s.focus
    val running = f.phase != Phase.Idle
    val finished = s.morning?.finished ?: 0
    Panel(if (running && web == null) Modifier.clickable(onClick = a.open) else Modifier) {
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
        if (!running) LabelChip(s.settings.label, Modifier.padding(top = 10.dp), a.choose)
        else if (s.settings.label.isNotBlank()) Text(s.settings.label, style = MaterialTheme.typography.bodySmall, color = Palette.Dim, modifier = Modifier.padding(top = 2.dp))
        val left = if (running) f.remaining(s.now) else s.settings.focusMinutes * 60_000L
        RollingText(
            FocusService.clock(left),
            style = MaterialTheme.typography.displayLarge,
            color = if (running) Palette.Ink else Palette.Faint,
            modifier = Modifier.padding(top = 6.dp),
        )
        AnimatedVisibility(running, enter = fadeIn(Motion.enter()) + expandVertically(Motion.enter()), exit = fadeOut() + shrinkVertically()) {
            val fraction = if (f.length > 0) 1f - left.toFloat() / f.length else 0f
            Progress(fraction, if (f.phase == Phase.Break) Palette.Done else Palette.Accent, Modifier.padding(top = 10.dp))
        }
        if (web == null) {
            AnimatedContent(running to f.paused, transitionSpec = stateChange(), label = "focusButtons") { (on, paused) ->
                Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!on) {
                        // Orange once the walk is behind you: then it's the next thing to do.
                        val next = finished == 0 && walkOf(s.morning).let { it == Walk.Done || it == Walk.Skipped }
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
    Row(
        modifier
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(Palette.CardHigh)
            .border(1.dp, Palette.Edge, androidx.compose.foundation.shape.CircleShape)
            .clickable(onClick = onClick)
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
