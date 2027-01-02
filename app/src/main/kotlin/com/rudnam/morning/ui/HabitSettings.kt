package com.rudnam.morning.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.zIndex
import com.rudnam.morning.model.Habit
import com.rudnam.morning.model.words
import kotlinx.coroutines.launch

/**
 * The habits in Settings: one row each, in order. Drag a row by its handle to move it
 * (the others slide out of its way), tap it to change or remove it, and add new ones last.
 */
@Composable
fun HabitList(items: List<Habit>, onChange: (List<Habit>) -> Unit, onEdit: (Habit) -> Unit, onAdd: () -> Unit) {
    val order = remember(items) { items.toMutableStateList() }
    val heights = remember { mutableStateMapOf<String, Int>() }
    var dragging by remember { mutableStateOf<String?>(null) }
    var drag by remember { mutableFloatStateOf(0f) }
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val saved by rememberUpdatedState(items)
    val change by rememberUpdatedState(onChange)

    Column(Modifier.fillMaxWidth()) {
        order.forEachIndexed { i, item ->
            key(item.id) {
                val lifted = dragging == item.id
                val lift by animateFloatAsState(if (lifted) 1f else 0f, Motion.spatialSnappy(), label = "lift")
                Column(
                    Modifier
                        .then(if (lifted) Modifier else Modifier.slideIntoPlace())
                        .zIndex(if (lifted) 1f else 0f)
                        .onSizeChanged { heights[item.id] = it.height }
                        .graphicsLayer {
                            translationY = if (lifted) drag else 0f
                            scaleX = 1f + 0.02f * lift
                            scaleY = 1f + 0.02f * lift
                            shadowElevation = 12.dp.toPx() * lift
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)
                            clip = lift > 0f
                        }
                        .background(Palette.Card),
                ) {
                    if (i > 0) HorizontalDivider(color = if (lift > 0f) Palette.Card else Palette.CardLine)
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            Modifier.weight(1f).clickable { onEdit(item) }.padding(vertical = 13.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(item.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).alignByBaseline())
                            Text(howOften(item), style = MaterialTheme.typography.bodySmall, color = Palette.Dim, modifier = Modifier.alignByBaseline())
                        }
                        Grip(
                            Modifier.semantics { contentDescription = words.dragToReorder }.pointerInput(item.id) {
                                detectDragGestures(
                                    onDragStart = {
                                        dragging = item.id
                                        drag = 0f
                                        haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                                    },
                                    onDragEnd = {
                                        val moved = order.toList()
                                        // Settles into its new place, then the order is saved.
                                        scope.launch {
                                            animate(drag, 0f, animationSpec = spring(dampingRatio = 0.9f, stiffness = 500f)) { v, _ -> drag = v }
                                            dragging = null
                                            if (moved != saved) change(moved)
                                        }
                                    },
                                    onDragCancel = {
                                        scope.launch {
                                            animate(drag, 0f, animationSpec = spring(dampingRatio = 0.9f, stiffness = 500f)) { v, _ -> drag = v }
                                            dragging = null
                                            order.clear(); order.addAll(saved)
                                        }
                                    },
                                ) { change, amount ->
                                    change.consume()
                                    drag += amount.y
                                    // Past half of a neighbour, swap with it; the offset moves with the
                                    // row's new place, so it stays under the finger.
                                    val at = order.indexOfFirst { it.id == item.id }
                                    val below = order.getOrNull(at + 1)
                                    val above = order.getOrNull(at - 1)
                                    if (below != null && drag > (heights[below.id] ?: 0) / 2f) {
                                        order.removeAt(at); order.add(at + 1, item)
                                        drag -= heights[below.id] ?: 0
                                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                    } else if (above != null && drag < -(heights[above.id] ?: 0) / 2f) {
                                        order.removeAt(at); order.add(at - 1, item)
                                        drag += heights[above.id] ?: 0
                                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
        if (order.isNotEmpty()) HorizontalDivider(color = Palette.CardLine)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onAdd),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Plus()
            Spacer(Modifier.width(10.dp))
            Text(words.addHabit, style = MaterialTheme.typography.labelLarge, color = Palette.Dim)
        }
    }
}

/**
 * Moves a row to its new place smoothly instead of jumping there, when the rows around it
 * are reordered.
 */
private fun Modifier.slideIntoPlace(): Modifier = composed {
    val scope = rememberCoroutineScope()
    var target by remember { mutableStateOf<IntOffset?>(null) }
    var anim by remember { mutableStateOf<Animatable<IntOffset, AnimationVector2D>?>(null) }
    onPlaced { target = it.positionInParent().round() }.offset {
        val t = target ?: return@offset IntOffset.Zero
        val a = anim ?: Animatable(t, IntOffset.VectorConverter).also { anim = it }
        if (a.targetValue != t) scope.launch { a.animateTo(t, spring(dampingRatio = 0.9f, stiffness = 500f)) }
        a.value - t
    }
}

/** The handle to drag a row by: six dots, with a full-size touch target around them. */
@Composable
private fun Grip(modifier: Modifier) {
    Box(modifier.size(44.dp).offset(x = 12.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(16.dp)) {
            val r = 1.3.dp.toPx()
            for (x in listOf(0.375f, 0.625f)) for (y in listOf(0.25f, 0.5f, 0.75f)) {
                drawCircle(Palette.Faint, r, androidx.compose.ui.geometry.Offset(size.width * x, size.height * y))
            }
        }
    }
}

@Composable
fun Plus() {
    Canvas(Modifier.size(16.dp)) {
        val s = 1.6.dp.toPx()
        val c = size.width / 2
        drawLine(Palette.Dim, androidx.compose.ui.geometry.Offset(c, size.height * .19f), androidx.compose.ui.geometry.Offset(c, size.height * .81f), s, StrokeCap.Round)
        drawLine(Palette.Dim, androidx.compose.ui.geometry.Offset(size.width * .19f, c), androidx.compose.ui.geometry.Offset(size.width * .81f, c), s, StrokeCap.Round)
    }
}

private fun howOften(h: Habit): String = when {
    h.times > 0 -> words.timesAWeek(h.times)
    h.days.isNotEmpty() -> h.days.joinToString(" ") { words.weekdays[it] }
    else -> words.everyDay
}

private enum class Often { Daily, Days, Times }

/**
 * A new habit ([habit] null), or an existing one to change or remove: its name, what does it,
 * and how often. Only Save keeps the changes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HabitSheet(habit: Habit?, onSave: (Habit) -> Unit, onRemove: () -> Unit, onDismiss: () -> Unit) {
    val start = habit?.name.orEmpty()
    var name by remember { mutableStateOf(TextFieldValue(start, TextRange(start.length))) }
    var pomodoro by remember { mutableStateOf(habit?.pomodoro == true) }
    var often by remember { mutableStateOf(if (habit == null) Often.Daily else if (habit.times > 0) Often.Times else if (habit.days.isNotEmpty()) Often.Days else Often.Daily) }
    var days by remember { mutableStateOf(habit?.days?.ifEmpty { null } ?: listOf(1, 2, 3, 4, 5)) }
    var times by remember { mutableIntStateOf(habit?.times?.takeIf { it > 0 } ?: 3) }
    val focus = remember { FocusRequester() }
    val save = {
        if (name.text.isNotBlank()) {
            onSave(
                (habit ?: Habit.new(name.text)).edited(
                    name.text, pomodoro, if (often == Often.Days) days else emptyList(), if (often == Often.Times) times else 0,
                ),
            )
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = Palette.CardHigh,
        dragHandle = { SheetHandle() },
    ) {
        Column(
            Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (habit == null) words.newHabit else words.habit, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                if (habit != null) Box(Modifier.offset(x = 12.dp)) { QuietButton(words.remove, onClick = onRemove) }
            }
            Group(words.name) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.text.toByteArray().size <= MAX_NAME) name = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = words.name },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Palette.Accent, cursorColor = Palette.Accent, unfocusedBorderColor = Palette.Edge),
                    shape = MaterialTheme.shapes.small,
                )
            }
            Group(words.doneWhen) {
                Segments {
                    Segment(words.iTickIt, !pomodoro, Modifier.weight(1f)) { pomodoro = false }
                    Segment(words.aPomodoroEnds, pomodoro, Modifier.weight(1f)) { pomodoro = true }
                }
            }
            Group(words.howOften) {
                Segments {
                    Segment(words.everyDay, often == Often.Daily, Modifier.weight(1f)) { often = Often.Daily }
                    Segment(words.setDays, often == Often.Days, Modifier.weight(1f)) { often = Often.Days }
                    Segment(words.timesAWeek, often == Often.Times, Modifier.weight(1.15f)) { often = Often.Times }
                }
                // Always as high, so the sheet doesn't jump as you choose.
                Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.Center) {
                    AnimatedContent(
                        often, transitionSpec = { fadeIn(Motion.effects()) togetherWith fadeOut(Motion.effectsFast()) }, label = "often",
                    ) { o ->
                        when (o) {
                            Often.Daily -> Spacer(Modifier.fillMaxWidth())
                            Often.Days -> Segments {
                                words.weekdays.forEachIndexed { d, label ->
                                    val on = d in days
                                    // The last one stays: a habit is due on some day.
                                    Segment(label, on, Modifier.weight(1f)) { if (!on) days = days + d else if (days.size > 1) days = days - d }
                                }
                            }
                            Often.Times -> Segments {
                                for (n in 1..6) Segment("$n", times == n, Modifier.weight(1f)) { times = n }
                            }
                        }
                    }
                }
            }
            MainButton(words.save, Modifier.fillMaxWidth(), onClick = { save() })
        }
        if (habit == null) LaunchedEffect(Unit) { focus.requestFocus() }
    }
}

/** What the server takes, in bytes. */
private const val MAX_NAME = 100

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel(title, Modifier.padding(bottom = 0.dp))
        content()
    }
}
