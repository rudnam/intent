package com.rudnam.morning.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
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
import com.rudnam.morning.model.RoutineItem
import com.rudnam.morning.model.words
import kotlinx.coroutines.launch

/**
 * The routine in Settings: one row per item, in order. Drag a row by its handle to move it
 * (the others slide out of its way), tap it to rename or remove it, and add new ones last.
 */
@Composable
fun RoutineList(items: List<RoutineItem>, onChange: (List<RoutineItem>) -> Unit, onEdit: (RoutineItem) -> Unit, onAdd: () -> Unit) {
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
                        Text(
                            item.name,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f).clickable { onEdit(item) }.padding(vertical = 13.dp),
                        )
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
            Text(words.addItem, style = MaterialTheme.typography.labelLarge, color = Palette.Dim)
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
private fun Plus() {
    Canvas(Modifier.size(16.dp)) {
        val s = 1.6.dp.toPx()
        val c = size.width / 2
        drawLine(Palette.Dim, androidx.compose.ui.geometry.Offset(c, size.height * .19f), androidx.compose.ui.geometry.Offset(c, size.height * .81f), s, StrokeCap.Round)
        drawLine(Palette.Dim, androidx.compose.ui.geometry.Offset(size.width * .19f, c), androidx.compose.ui.geometry.Offset(size.width * .81f, c), s, StrokeCap.Round)
    }
}

/**
 * Names a new routine item, or renames or removes one ([item] not null). Saving an empty
 * name does nothing.
 */
@Composable
fun EditRoutineItem(item: RoutineItem?, onSave: (String) -> Unit, onRemove: () -> Unit, onDismiss: () -> Unit) {
    val start = item?.name.orEmpty()
    var name by remember { mutableStateOf(TextFieldValue(start, TextRange(start.length))) }
    val focus = remember { FocusRequester() }
    val save = { if (name.text.isNotBlank()) onSave(name.text.trim()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = Palette.CardHigh,
        title = { Text(if (item == null) words.newRoutineItem else words.routineItem) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { if (it.text.length <= 100) name = it },
                label = { Text(words.name) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Palette.Accent, cursorColor = Palette.Accent, unfocusedBorderColor = Palette.Edge,
                    focusedLabelColor = Palette.Dim,
                ),
                shape = MaterialTheme.shapes.small,
            )
            androidx.compose.runtime.LaunchedEffect(Unit) { focus.requestFocus() }
        },
        confirmButton = { QuietButton(words.save, Palette.Accent) { save() } },
        dismissButton = {
            Row {
                if (item != null) QuietButton(words.remove, onClick = onRemove)
                QuietButton(words.cancel, onClick = onDismiss)
            }
        },
    )
}
