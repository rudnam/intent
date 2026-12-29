package com.rudnam.morning.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.rudnam.morning.model.Days
import com.rudnam.morning.model.Journal
import com.rudnam.morning.model.Morning
import com.rudnam.morning.model.RoutineItem
import com.rudnam.morning.model.words
import kotlinx.coroutines.delay
import java.time.LocalDate

/** The way in on Today: a quiet row that opens the page. */
@Composable
fun JournalCard(journal: Journal?, onOpen: () -> Unit) {
    Panel(Modifier.clickable(onClick = onOpen)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(words.journal, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text(
                if (journal == null || journal.isBlank) words.write else words.edit,
                style = MaterialTheme.typography.bodySmall, color = Palette.Dim,
            )
        }
    }
}

private const val SAVE_MS = 600L

/** The day's entry on a blank page, with an optional quiet summary line of that day's activity. It saves as you type. */
@Composable
fun JournalScreen(
    day: LocalDate,
    journal: Journal?,
    onWrite: (text: String, mood: Int) -> Unit,
    onClose: () -> Unit,
    morning: Morning? = null,
    routine: List<RoutineItem> = emptyList(),
) {
    val theirs = (journal?.text ?: "") to (journal?.mood ?: 0)
    var text by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(theirs.first, TextRange(theirs.first.length))) }
    var mood by rememberSaveable { mutableIntStateOf(theirs.second) }
    // What the store has, to tell a change made elsewhere from our own.
    var savedText by rememberSaveable { mutableStateOf(theirs.first) }
    var savedMood by rememberSaveable { mutableIntStateOf(theirs.second) }
    val write by rememberUpdatedState(onWrite)

    fun save() {
        if (text.text == savedText && mood == savedMood) return
        savedText = text.text
        savedMood = mood
        write(savedText, savedMood)
    }

    LaunchedEffect(theirs) {
        if (theirs.first != savedText) {
            val next = Journal.rebase(savedText, theirs.first, text.text, "\n\n")
            if (next != text.text) text = TextFieldValue(next, TextRange(minOf(text.selection.end, next.length)))
            savedText = theirs.first
        }
        if (theirs.second != savedMood) {
            if (mood == savedMood) mood = theirs.second
            savedMood = theirs.second
        }
    }
    LaunchedEffect(text.text, mood) { delay(SAVE_MS); save() }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { save() }
    DisposableEffect(Unit) { onDispose { save() } }

    BackHandler(onBack = onClose)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val body = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 27.sp, color = Palette.Ink)
    val sentences = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp).padding(top = 16.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(Days.label(day), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            // The text button's own padding would indent it; line its word up with the rest.
            Box(Modifier.offset(x = 12.dp)) { QuietButton(words.close, onClick = onClose) }
        }
        val counted = morning?.pomodoros.orEmpty().filter { it.counts }
        val labels = counted.mapNotNull { morning?.pomodoroLabel(it) }.distinct()
        val due = routine.filter { it.isDueOn(day) }
        val doneCount = due.count { morning?.done(it) == true }
        if (counted.isNotEmpty() || doneCount > 0) {
            val parts = buildList {
                if (counted.isNotEmpty()) {
                    val base = "${counted.size} ${words.pomodoros.lowercase()}"
                    add(if (labels.isNotEmpty()) "$base · ${labels.joinToString(", ")}" else base)
                }
                if (due.isNotEmpty()) add(words.routineDoneCount(doneCount, due.size))
            }
            Text(
                parts.joinToString("  ·  "),
                style = MaterialTheme.typography.bodySmall,
                color = Palette.Faint,
                modifier = Modifier.padding(top = 6.dp, bottom = 10.dp),
            )
            HorizontalDivider(color = Palette.Line)
        }
        BasicTextField(
            text,
            { if (it.text.length <= maxOf(Journal.MAX_TEXT, text.text.length)) text = it },
            textStyle = body, cursorBrush = SolidColor(Palette.Accent), keyboardOptions = sentences,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp).focusRequester(focus)
                .semantics { contentDescription = words.journal },
        )
        HorizontalDivider(color = Palette.Line)
        MoodPicker(mood, Modifier.padding(vertical = 6.dp)) { mood = it }
    }
}
