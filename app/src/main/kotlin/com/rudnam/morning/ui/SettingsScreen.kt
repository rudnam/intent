package com.rudnam.morning.ui

import com.rudnam.morning.model.words
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rudnam.morning.model.AlarmSound
import com.rudnam.morning.model.Days
import com.rudnam.morning.model.RoutineItem
import com.rudnam.morning.model.Settings

class SettingsActions(
    val alarm: (weekday: Int, minutes: Int?) -> Unit = { _, _ -> },
    val label: (String) -> Unit = {},
    val focusMinutes: (Int) -> Unit = {},
    val breakMinutes: (Int) -> Unit = {},
    val skipNext: (Boolean) -> Unit = {},
    val routine: (List<RoutineItem>) -> Unit = {},
    val sound: (String) -> Unit = {},
    /** Loops a sound until stopped; null stops it. */
    val preview: (String?) -> Unit = {},
    val signIn: () -> Unit = {},
    val signOut: () -> Unit = {},
)

private sealed interface Editing {
    data object Label : Editing
    data object Pomodoro : Editing
    data object Sound : Editing
    /** A routine item; null [item] for a new one. */
    data class Item(val item: RoutineItem?) : Editing
}

/**
 * The week's alarms as seven tiles, then one row per setting: what it is, and what it's set to.
 * A tap opens the one thing to change. [next]: "We 17 Dec, 5:00", or null when no alarm is set.
 * [skipping]: the date the next alarm is skipped on, as shown ("We 17 Dec"), or null.
 */
@Composable
fun SettingsScreen(s: Settings, next: String?, skipping: String?, a: SettingsActions, email: String? = null) {
    var day by remember { mutableStateOf<Int?>(null) }
    var editing by remember { mutableStateOf<Editing?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp)) {
        Text(words.settings, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 8.dp, bottom = 18.dp))

        SectionLabel(words.alarm)
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            s.alarms.forEachIndexed { i, m -> DayTile(Days.WEEKDAYS[i], m, Modifier.weight(1f)) { day = i } }
        }
        Text(
            next?.let { words.next(it) } ?: words.noAlarmSet,
            style = MaterialTheme.typography.bodySmall, color = Palette.Dim, modifier = Modifier.padding(top = 10.dp, bottom = 10.dp),
        )

        Panel(Modifier.padding(top = 6.dp)) {
            ListRow(words.focusOn, onClick = { editing = Editing.Label }) {
                Value(s.label.ifBlank { words.set }, on = s.label.isBlank())
            }
            ListRow(words.pomodoroSetting, onClick = { editing = Editing.Pomodoro }) {
                Value(words.lengths(s.focusMinutes, s.breakMinutes))
            }
            ListRow(words.skipNextAlarm, onClick = { a.skipNext(skipping == null) }) {
                Value(skipping?.let { words.offOn(it) } ?: words.no, on = skipping != null)
            }
            ListRow(words.alarmSound, onClick = { editing = Editing.Sound }, last = true) { Value(words.soundName(s.alarmSound)) }
        }

        SectionLabel(words.routine, Modifier.padding(top = 28.dp))
        Panel(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp)) {
            RoutineList(s.routine, a.routine, onEdit = { editing = Editing.Item(it) }, onAdd = { editing = Editing.Item(null) })
        }

        SectionLabel(words.sync, Modifier.padding(top = 28.dp))
        Panel {
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (email != null) {
                    Column(Modifier.weight(1f)) {
                        Text(words.signedIn, style = MaterialTheme.typography.bodyMedium)
                        Text(email, style = MaterialTheme.typography.bodySmall, color = Palette.Dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    QuietButton(words.signOut, onClick = a.signOut)
                } else {
                    Text(words.useOnWeb, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    QuietButton(words.signIn, Palette.Accent, a.signIn)
                }
            }
        }
    }

    day?.let { i ->
        PickTime(
            title = words.weekdayAlarm(Days.WEEKDAYS[i]),
            initial = s.alarms[i] ?: (5 * 60),
            onPick = { a.alarm(i, it); day = null },
            onDismiss = { day = null },
            offLabel = words.off,
        )
    }
    when (val e = editing) {
        Editing.Label -> EditLabel(s.label, onSave = { a.label(it); editing = null }, onDismiss = { editing = null })
        Editing.Pomodoro -> EditPomodoro(s, a) { editing = null }
        Editing.Sound -> EditSound(s.alarmSound, a) { a.preview(null); editing = null }
        is Editing.Item -> {
            val item = e.item
            EditRoutineItem(
                item,
                onSave = { name ->
                    a.routine(if (item == null) s.routine + RoutineItem.new(name) else s.routine.map { if (it.id == item.id) it.copy(name = name) else it })
                    editing = null
                },
                onRemove = { a.routine(s.routine.filterNot { it.id == item?.id }); editing = null },
                onDismiss = { editing = null },
            )
        }
        null -> {}
    }
}

@Composable
private fun Value(text: String, on: Boolean = false) {
    Text(
        text, style = MaterialTheme.typography.bodyMedium, color = if (on) Palette.Accent else Palette.Ink,
        maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}

/** A weekday: its time on a card, or a dashed outline when it has no alarm. */
@Composable
private fun DayTile(day: String, minutes: Int?, modifier: Modifier, onClick: () -> Unit) {
    val on = minutes != null
    val bg by animateColorAsState(if (on) Palette.Card else Palette.Ground, Motion.enter(), label = "tile")
    Column(
        modifier
            .clip(MaterialTheme.shapes.small)
            .background(bg)
            .drawBehind {
                if (!on) drawRoundRect(
                    Palette.Edge, cornerRadius = CornerRadius(12.dp.toPx()),
                    style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))),
                )
            }
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(day, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = if (on) Palette.Ink else Palette.Faint)
        Text(minutes?.let { Days.minutes(it) } ?: words.off, style = MaterialTheme.typography.labelSmall, color = if (on) Palette.Dim else Palette.Faint)
    }
}

@Composable
private fun EditLabel(initial: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var label by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.CardHigh,
        title = { Text(words.focusOn) },
        text = {
            OutlinedTextField(
                value = label,
                onValueChange = { label = it },
                placeholder = { Text(words.focusOnExample) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onSave(label.trim()) }),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Palette.Accent, cursorColor = Palette.Accent, unfocusedBorderColor = Palette.Edge),
                shape = MaterialTheme.shapes.small,
            )
        },
        confirmButton = { QuietButton(words.save, Palette.Accent) { onSave(label.trim()) } },
        dismissButton = { QuietButton(words.cancel, onClick = onDismiss) },
    )
}

@Composable
private fun EditPomodoro(s: Settings, a: SettingsActions, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.CardHigh,
        title = { Text(words.pomodoroSetting) },
        text = {
            Column {
                SectionLabel(words.focusMinutes)
                Choices(listOf(25, 30, 45, 50), s.focusMinutes, a.focusMinutes)
                SectionLabel(words.breakMinutes, Modifier.padding(top = 16.dp))
                Choices(listOf(5, 10, 15), s.breakMinutes, a.breakMinutes)
            }
        },
        confirmButton = { QuietButton(words.done, Palette.Accent, onDismiss) },
    )
}

/** The alarm's sounds, one per row; tapping one chooses it and loops it, tapping it again stops it. */
@Composable
internal fun EditSound(selected: String, a: SettingsActions, onDismiss: () -> Unit) {
    var playing by remember { mutableStateOf<String?>(null) }
    // Never left playing: not when the dialog closes, nor when the app goes to the background.
    DisposableEffect(Unit) { onDispose { a.preview(null) } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { a.preview(null); playing = null }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.CardHigh,
        title = { Text(words.alarmSound) },
        text = {
            Column {
                Text(words.alarmSoundHint, style = MaterialTheme.typography.bodySmall, color = Palette.Dim, modifier = Modifier.padding(bottom = 8.dp))
                AlarmSound.ALL.forEachIndexed { i, sound ->
                    val onClick = {
                        a.sound(sound)
                        playing = if (playing == sound) null else sound
                        a.preview(playing)
                    }
                    ListRow(words.soundName(sound), onClick = onClick, last = i == AlarmSound.ALL.lastIndex) {
                        val on = sound == selected
                        val dot by animateColorAsState(if (on) Palette.Accent else Palette.Edge, Motion.enter(), label = "sound")
                        // The sound playing breathes gently until it stops.
                        val breath = if (sound == playing) {
                            rememberInfiniteTransition(label = "playing").animateFloat(
                                1f, 1.5f, infiniteRepeatable(tween(800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breath",
                            ).value
                        } else 1f
                        Box(Modifier.size(10.dp).scale(breath).clip(CircleShape).background(dot))
                    }
                }
            }
        },
        confirmButton = { QuietButton(words.done, Palette.Accent, onDismiss) },
    )
}

/** Small outlined choices; the chosen one is filled in quietly, not in orange. */
@Composable
private fun Choices(options: List<Int>, selected: Int, onPick: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (o in options) {
            val on = o == selected
            val bg by animateColorAsState(if (on) Palette.Ink else Palette.CardHigh, Motion.enter(), label = "choice")
            val fg by animateColorAsState(if (on) Palette.Ground else Palette.Ink, Motion.enter(), label = "choiceText")
            Box(
                Modifier.weight(1f).clip(CircleShape).background(bg)
                    .drawBehind { if (!on) drawRoundRect(Palette.Edge, cornerRadius = CornerRadius(size.height / 2), style = Stroke(1.dp.toPx())) }
                    .clickable { onPick(o) }.padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) { Text("$o", style = MaterialTheme.typography.labelLarge, color = fg) }
        }
    }
}
