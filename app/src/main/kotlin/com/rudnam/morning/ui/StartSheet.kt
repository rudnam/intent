package com.rudnam.morning.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.rudnam.morning.model.Morning
import com.rudnam.morning.model.words

/** Labels used lately, newest first, for one-tap picking. */
fun recentLabels(mornings: List<Morning>): List<String> =
    mornings.sortedByDescending { it.day }.mapNotNull { it.label?.takeIf(String::isNotBlank) }.distinct().take(6)

private val LENGTHS = listOf(25, 50)

/** What to focus on and for how long, then Start. Changes are kept even without starting. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StartSheet(
    label: String,
    minutes: Int,
    recent: List<String>,
    onLabel: (String) -> Unit,
    onMinutes: (Int) -> Unit,
    /** Starts on this label. */
    onStart: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(label) }
    var other by remember { mutableStateOf(minutes !in LENGTHS) }
    var otherText by remember { mutableStateOf(minutes.toString()) }
    val save = { if (text.trim() != label) onLabel(text.trim()) }
    ModalBottomSheet(
        onDismissRequest = { save(); onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = Palette.CardHigh,
        dragHandle = { SheetHandle() },
    ) {
        Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 24.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel(words.focusOn, Modifier.padding(bottom = 0.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(200) },
                    placeholder = { Text(words.focusOnHint) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { save() }),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Palette.Accent, cursorColor = Palette.Accent, unfocusedBorderColor = Palette.Edge),
                    shape = MaterialTheme.shapes.small,
                )
            }
            if (recent.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionLabel(words.recent, Modifier.padding(bottom = 0.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (r in recent) Pill(r, on = r == text.trim()) { text = r }
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel(words.length, Modifier.padding(bottom = 0.dp))
                Segments {
                    for (n in LENGTHS) Segment(words.minutesShort(n.toLong()), !other && minutes == n, Modifier.weight(1f)) { other = false; onMinutes(n) }
                    Segment(words.other, other, Modifier.weight(1f)) { other = true }
                }
                if (other) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = otherText,
                            onValueChange = { v ->
                                otherText = v.filter(Char::isDigit).take(3)
                                otherText.toIntOrNull()?.takeIf { it in 1..180 }?.let(onMinutes)
                            },
                            singleLine = true,
                            modifier = Modifier.width(96.dp),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Palette.Accent, cursorColor = Palette.Accent, unfocusedBorderColor = Palette.Edge),
                            shape = MaterialTheme.shapes.small,
                        )
                        Text("minutes", style = MaterialTheme.typography.bodyMedium, color = Palette.Dim)
                    }
                }
            }
            MainButton(words.startMinutes(minutes), Modifier.fillMaxWidth().padding(top = 4.dp), onClick = { save(); onStart(text.trim()) })
        }
    }
}

@Composable
private fun Pill(text: String, on: Boolean, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val bg by animateColorAsState(if (on) Palette.Accent.copy(alpha = 0.16f) else Palette.CardHigh, Motion.effects(), label = "pill")
    val edge by animateColorAsState(if (on) Palette.Accent.copy(alpha = 0.5f) else Palette.Edge, Motion.effects(), label = "pillEdge")
    Box(
        Modifier.then(pressScale(source, 0.97f)).clip(CircleShape).background(bg).border(1.dp, edge, CircleShape)
            .clickable(interactionSource = source, indication = LocalIndication.current, onClick = onClick)
            .heightIn(min = 36.dp).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = MaterialTheme.typography.labelLarge, color = if (on) Palette.Accent else Palette.Ink) }
}

/** The bar a bottom sheet is dragged by. */
@Composable
fun SheetHandle() {
    Box(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(36.dp, 4.dp).clip(CircleShape).background(Palette.Edge))
    }
}

/** A few choices side by side, each a [Segment]. */
@Composable
fun Segments(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(Palette.Card).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp), content = content,
    )
}

@Composable
fun Segment(text: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val bg by animateColorAsState(if (on) Palette.Edge else Palette.Card, Motion.effects(), label = "seg")
    Box(
        modifier.then(pressScale(source, 0.97f)).clip(MaterialTheme.shapes.extraSmall).background(bg)
            .selectable(on, source, LocalIndication.current, role = Role.Button, onClick = onClick)
            .heightIn(min = 40.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = MaterialTheme.typography.labelLarge, color = if (on) Palette.Ink else Palette.Dim, maxLines = 1) }
}
