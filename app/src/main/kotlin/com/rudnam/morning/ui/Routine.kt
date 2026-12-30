package com.rudnam.morning.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rudnam.morning.model.Morning
import com.rudnam.morning.model.RoutineItem
import com.rudnam.morning.model.words
import kotlinx.coroutines.delay

/**
 * The morning checklist on Today. A ticked item is checked and struck through. It never takes the orange: that stays on the next thing to
 * start. Once everything is ticked it folds to one line with a Done tag, as the morning moves
 * on; tapping that line opens the list again so a tick can still be undone.
 */
@Composable
fun RoutineCard(items: List<RoutineItem>, morning: Morning?, onTick: (String, Boolean) -> Unit) {
    val all = morning?.allDone(items) == true
    var folded by remember(morning?.day) { mutableStateOf(all) }
    LaunchedEffect(all) {
        if (all && !folded) {
            delay(FOLD_AFTER_MS) // the last check lands first, then the card folds
            folded = true
        } else if (!all) folded = false
    }
    Panel {
        AnimatedContent(
            folded,
            transitionSpec = { fadeIn(Motion.effects()) togetherWith fadeOut(Motion.effectsFast()) },
            label = "routine",
        ) { isFolded ->
            if (isFolded) {
                Row(
                    Modifier.fillMaxWidth()
                        .heightIn(min = 22.dp)
                        .semantics(mergeDescendants = true) { contentDescription = words.routineDoneShowList }
                        .toggleable(value = false, role = Role.Button, onValueChange = { folded = false }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(words.routine, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Tag(words.done, Palette.Done)
                }
            } else {
                val doneCount = items.count { morning?.done(it) == true }
                Column(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(words.routine, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Text("$doneCount / ${items.size}", style = MaterialTheme.typography.labelMedium, color = Palette.Dim)
                    }
                    items.forEachIndexed { i, item ->
                        if (i > 0) HorizontalDivider(color = Palette.CardLine)
                        RoutineRow(item.name, morning?.done(item) == true) { onTick(item.id, it) }
                    }
                }
            }
        }
    }
}

/** How long a just-finished routine stays open, so the last check is seen landing. */
const val FOLD_AFTER_MS = 550L

/** One item: a check and its name. The whole row is the target. */
@Composable
fun RoutineRow(name: String, done: Boolean, modifier: Modifier = Modifier, onToggle: (Boolean) -> Unit) {
    val haptics = LocalHapticFeedback.current
    val ink by animateColorAsState(if (done) Palette.Dim else Palette.Ink, Motion.effects(), label = "ink")
    Row(
        modifier.fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = done, role = Role.Checkbox) {
                haptics.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                onToggle(it)
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Check(done)
        Spacer(Modifier.width(12.dp))
        Struck(name, done, ink)
    }
}

/**
 * An item's name, struck through when it's done: the line draws across the words just after
 * the check lands, line by line for a long name, and runs back quicker when unticked.
 */
@Composable
private fun Struck(name: String, done: Boolean, color: androidx.compose.ui.graphics.Color) {
    val strike by animateFloatAsState(
        if (done) 1f else 0f,
        if (done) tween(320, delayMillis = 200, easing = Motion.Settle) else tween(140),
        label = "strike",
    )
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        name,
        style = MaterialTheme.typography.bodyMedium,
        color = color,
        onTextLayout = { layout = it },
        modifier = Modifier.drawWithContent {
            drawContent()
            val l = layout ?: return@drawWithContent
            if (strike <= 0f) return@drawWithContent
            val widths = (0 until l.lineCount).map { l.getLineRight(it) - l.getLineLeft(it) }
            var left = widths.sum() * strike
            for (i in 0 until l.lineCount) {
                if (left <= 0f) break
                val w = minOf(widths[i], left)
                val y = (l.getLineTop(i) + l.getLineBottom(i)) / 2 + 0.5.dp.toPx()
                val x = l.getLineLeft(i)
                drawLine(Palette.Dim, androidx.compose.ui.geometry.Offset(x, y), androidx.compose.ui.geometry.Offset(x + w, y), 1.4.dp.toPx(), StrokeCap.Round)
                left -= widths[i]
            }
        },
    )
}

/**
 * A round check: the ring fills green from the centre as it's ticked, then the mark draws
 * itself in. Unticking runs it back, quicker.
 */
@Composable
fun Check(done: Boolean, size: Dp = 22.dp) {
    val fill by animateFloatAsState(
        if (done) 1f else 0f,
        if (done) spring(dampingRatio = 0.72f, stiffness = 520f) else Motion.effectsFast(),
        label = "fill",
    )
    val mark by animateFloatAsState(if (done) 1f else 0f, if (done) tween(260, delayMillis = 110, easing = Motion.Settle) else tween(100), label = "mark")
    val path = remember { Path() }
    val measure = remember { PathMeasure() }
    val part = remember { Path() }
    Canvas(Modifier.size(size)) {
        val r = this.size.minDimension / 2
        val stroke = 1.5.dp.toPx()
        drawCircle(lerp(Palette.Edge, Palette.Done, fill), radius = r - stroke / 2, style = Stroke(stroke))
        if (fill > 0f) drawCircle(Palette.Done, radius = r * fill)
        if (mark > 0f) {
            val w = this.size.width
            path.reset()
            path.moveTo(w * 0.29f, w * 0.52f)
            path.lineTo(w * 0.44f, w * 0.67f)
            path.lineTo(w * 0.72f, w * 0.37f)
            measure.setPath(path, false)
            part.reset()
            measure.getSegment(0f, measure.length * mark, part, true)
            drawPath(part, Palette.Ground, style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
