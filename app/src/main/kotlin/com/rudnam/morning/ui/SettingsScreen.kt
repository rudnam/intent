package com.rudnam.morning.ui

import com.rudnam.morning.model.words
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rudnam.morning.model.RoutineItem
import com.rudnam.morning.model.Settings

class SettingsActions(
    val label: (String) -> Unit = {},
    val focusMinutes: (Int) -> Unit = {},
    val breakMinutes: (Int) -> Unit = {},
    val routine: (List<RoutineItem>) -> Unit = {},
    val signIn: () -> Unit = {},
    val signOut: () -> Unit = {},
)

private sealed interface Editing {
    data object Label : Editing
    data object Pomodoro : Editing
    /** A routine item; null [item] for a new one. */
    data class Item(val item: RoutineItem?) : Editing
}

/** One row per setting: what it is, and what it's set to. A tap opens the one thing to change. */
@Composable
fun SettingsScreen(s: Settings, a: SettingsActions, email: String? = null) {
    var editing by remember { mutableStateOf<Editing?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp)) {
        Text(words.settings, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 10.dp, bottom = 18.dp))

        Panel(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp)) {
            ListRow(words.focusOn, onClick = { editing = Editing.Label }) {
                Value(s.label.ifBlank { words.set }, on = s.label.isBlank())
            }
            ListRow(words.pomodoroSetting, onClick = { editing = Editing.Pomodoro }, last = true) {
                Value(words.lengths(s.focusMinutes, s.breakMinutes))
            }
        }

        SectionLabel(words.routine, Modifier.padding(top = 26.dp))
        Panel(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp)) {
            RoutineList(s.routine, a.routine, onEdit = { editing = Editing.Item(it) }, onAdd = { editing = Editing.Item(null) })
        }

        SectionLabel(words.sync, Modifier.padding(top = 26.dp))
        Panel(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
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

    when (val e = editing) {
        Editing.Label -> EditLabel(s.label, onSave = { a.label(it); editing = null }, onDismiss = { editing = null })
        Editing.Pomodoro -> EditPomodoro(s, a) { editing = null }
        is Editing.Item -> {
            val item = e.item
            EditRoutineItem(
                item,
                onSave = { name, part, days ->
                    a.routine(
                        if (item == null) s.routine + RoutineItem.new(name).copy(part = part, days = days)
                        else s.routine.map { if (it.id == item.id) it.copy(name = name, part = part, days = days) else it },
                    )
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

@Composable
private fun EditLabel(initial: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var label by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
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
        shape = MaterialTheme.shapes.extraLarge,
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

/** Small outlined choices; the chosen one is filled in quietly, not in orange. */
@Composable
private fun Choices(options: List<Int>, selected: Int, onPick: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (o in options) {
            val on = o == selected
            val bg by animateColorAsState(if (on) Palette.Ink else Palette.CardHigh, Motion.effects(), label = "choice")
            val fg by animateColorAsState(if (on) Palette.Ground else Palette.Ink, Motion.effects(), label = "choiceText")
            Box(
                Modifier.weight(1f).clip(CircleShape).background(bg)
                    .drawBehind { if (!on) drawRoundRect(Palette.Edge, cornerRadius = CornerRadius(size.height / 2), style = Stroke(1.dp.toPx())) }
                    .clickable { onPick(o) }.padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) { Text("$o", style = MaterialTheme.typography.labelLarge, color = fg) }
        }
    }
}
