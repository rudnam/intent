package com.rudnam.morning.ui

import com.rudnam.morning.model.words
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import com.rudnam.morning.focus.FocusService
import com.rudnam.morning.focus.FocusState
import com.rudnam.morning.focus.Phase
import com.rudnam.morning.model.Days

/** The running pomodoro, full screen and nothing else: which one, the time, a thin bar, two buttons. */
@Composable
fun FocusingScreen(f: FocusState, label: String, now: Long, a: TodayActions, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val left = f.remaining(now)
    val brk = f.phase == Phase.Break
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp, vertical = 24.dp)) {
        // The text button's own padding would indent it; line its word up with the rest.
        androidx.compose.foundation.layout.Box(Modifier.offset(x = (-12).dp)) { QuietButton(words.today, onClick = onBack) }
        Spacer(Modifier.weight(1f))
        Text(if (brk) words.focusBreak else words.pomodoro(f.number), style = MaterialTheme.typography.titleMedium, color = Palette.Dim)
        if (label.isNotBlank() && !brk) Text(label, style = MaterialTheme.typography.titleMedium, color = Palette.Ink, modifier = Modifier.padding(top = 2.dp))
        RollingText(
            FocusService.clock(left),
            style = MaterialTheme.typography.displayLarge.merge(TextStyle(fontSize = 96.sp, lineHeight = 100.sp)),
            color = Palette.Ink,
            modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
        )
        Progress(if (f.length > 0) 1f - left.toFloat() / f.length else 0f, if (brk) Palette.Done else Palette.Accent, Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Text(words.started(Days.time(f.startedAt)), style = MaterialTheme.typography.labelSmall, color = Palette.Dim, modifier = Modifier.weight(1f))
            Text(if (f.paused) words.paused else words.ends(Days.time(f.endsAt)), style = MaterialTheme.typography.labelSmall, color = if (f.paused) Palette.Accent else Palette.Dim)
        }
        Spacer(Modifier.weight(1.3f))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SideButton(if (f.paused) words.resume else words.pause, Modifier.weight(1f), if (f.paused) a.resume else a.pause)
            HoldButton(words.holdToStop, Modifier.weight(1f), onDone = a.stop)
        }
    }
}
