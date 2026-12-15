package com.rudnam.morning.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.rudnam.morning.model.Days
import com.rudnam.morning.model.Settings

class SettingsActions(
    val alarm: (weekday: Int, minutes: Int?) -> Unit = { _, _ -> },
    val label: (String) -> Unit = {},
    val focusMinutes: (Int) -> Unit = {},
    val breakMinutes: (Int) -> Unit = {},
    val skipNext: (Boolean) -> Unit = {},
)

/**
 * [next]: "We 17 Dec, 5:00", or null when no alarm is set.
 * [skipping]: the date the next alarm is skipped on, as shown ("We 17 Dec"), or null.
 */
@Composable
fun SettingsScreen(s: Settings, next: String?, skipping: String?, a: SettingsActions) {
    var editing by remember { mutableStateOf<Int?>(null) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))

        Panel {
            SectionLabel("Alarm")
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                s.alarms.forEachIndexed { i, m ->
                    DayTile(Days.WEEKDAYS[i], m, Modifier.weight(1f)) { editing = i }
                }
            }
            Text(
                next?.let { "Next: $it" } ?: "No alarm set",
                style = MaterialTheme.typography.bodyMedium, color = Palette.Dim, modifier = Modifier.padding(top = 12.dp),
            )
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Skip the next alarm", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        skipping?.let { "Off on $it, back on after" } ?: "For a holiday, travel or a sick day",
                        style = MaterialTheme.typography.bodySmall, color = Palette.Dim,
                    )
                }
                Switch(
                    skipping != null, onCheckedChange = a.skipNext,
                    colors = SwitchDefaults.colors(checkedTrackColor = Palette.Accent, checkedThumbColor = Palette.OnAccent),
                )
            }
        }

        Panel {
            SectionLabel("Focus")
            var label by remember { mutableStateOf(s.label) }
            OutlinedTextField(
                value = label,
                onValueChange = { label = it; a.label(it.trim()) },
                placeholder = { Text("What you're working on, e.g. Full Stack Open") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Palette.Accent, cursorColor = Palette.Accent, unfocusedBorderColor = Palette.Line),
                shape = MaterialTheme.shapes.medium,
            )
            Text("Pomodoro", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 16.dp, bottom = 6.dp))
            Choices(listOf(25, 30, 45, 50), s.focusMinutes, a.focusMinutes)
            Text("Break", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
            Choices(listOf(5, 10, 15), s.breakMinutes, a.breakMinutes)
        }

        Panel {
            SectionLabel("Alarm sound")
            Text(
                "Your phone's default alarm sound, rising from quiet over 30 seconds, with vibration. Change the sound in Settings › Sound & vibration.",
                style = MaterialTheme.typography.bodyMedium, color = Palette.Dim,
            )
        }
    }
    editing?.let { i ->
        PickTime(
            title = "${Days.WEEKDAYS[i]} alarm",
            initial = s.alarms[i] ?: (5 * 60),
            onPick = { a.alarm(i, it); editing = null },
            onDismiss = { editing = null },
            offLabel = "Off",
        )
    }
}

@Composable
private fun DayTile(day: String, minutes: Int?, modifier: Modifier, onClick: () -> Unit) {
    val bg by animateColorAsState(if (minutes != null) Palette.CardHigh else Palette.Card, Motion.enter(), label = "tile")
    Column(
        modifier.clip(MaterialTheme.shapes.small).background(bg).clickable(onClick = onClick).padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(day, style = MaterialTheme.typography.labelLarge, color = if (minutes != null) Palette.Ink else Palette.Faint)
        Text(
            minutes?.let { Days.minutes(it) } ?: "Off",
            style = MaterialTheme.typography.bodySmall, color = if (minutes != null) Palette.Dim else Palette.Faint,
        )
    }
}

@Composable
private fun Choices(options: List<Int>, selected: Int, onPick: (Int) -> Unit) {
    // A segmented control: the choices share the row, and the highlight fades from one to the next.
    Row(
        Modifier.fillMaxWidth().clip(CircleShape).background(Palette.Ground).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (o in options) {
            val on = o == selected
            val bg by animateColorAsState(if (on) Palette.Accent else Palette.Ground, Motion.enter(), label = "choice")
            val fg by animateColorAsState(if (on) Palette.OnAccent else Palette.Ink, Motion.enter(), label = "choiceText")
            Box(
                Modifier.weight(1f).clip(CircleShape).background(bg).clickable { onPick(o) }.padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) { Text("$o min", style = MaterialTheme.typography.labelLarge, color = fg) }
        }
    }
}
