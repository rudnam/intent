package com.rudnam.morning.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.BorderStroke

/** A rounded card that resizes smoothly when what's inside changes. */
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
    color: Color = Palette.Card,
    border: BorderStroke? = BorderStroke(1.dp, Palette.CardBorder),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(color)
            .then(if (border != null) Modifier.border(border, MaterialTheme.shapes.large) else Modifier)
            .animateContentSize(Motion.size)
            .padding(contentPadding),
        content = content,
    )
}

/** Sinks slightly while pressed. */
@Composable
fun pressScale(source: MutableInteractionSource, pressedScale: Float = 0.96f): Modifier {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) pressedScale else 1f, Motion.spatialSnappy(), label = "press")
    return Modifier.graphicsLayer { scaleX = scale; scaleY = scale }
}

@Composable
fun MainButton(
    text: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    color: Color = Palette.Accent,
    textColor: Color = Palette.OnAccent,
) {
    val source = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp).then(pressScale(source)),
        interactionSource = source,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = textColor),
        contentPadding = PaddingValues(horizontal = 22.dp),
    ) { Text(text, style = MaterialTheme.typography.labelLarge) }
}

/** The outlined button: everything that isn't the one thing to do next. */
@Composable
fun SideButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp).then(pressScale(source)),
        interactionSource = source,
        shape = CircleShape,
        border = BorderStroke(1.dp, Palette.Edge),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Palette.Ink),
        contentPadding = PaddingValues(horizontal = 22.dp),
    ) { Text(text, style = MaterialTheme.typography.labelLarge) }
}

/** Orange when it's the next thing to do, outlined otherwise. */
@Composable
fun ActionButton(text: String, next: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) =
    if (next) MainButton(text, modifier, onClick) else SideButton(text, modifier, onClick)

@Composable
fun QuietButton(text: String, color: Color = Palette.Dim, onClick: () -> Unit) {
    TextButton(onClick = onClick, colors = ButtonDefaults.textButtonColors(contentColor = color)) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

/** A small outlined label: "Done", "Pomodoro 2". */
@Composable
fun Tag(text: String, color: Color = Palette.Dim) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        modifier = Modifier
            .border(1.dp, if (color == Palette.Dim) Palette.Edge else color.copy(alpha = 0.35f), CircleShape)
            .padding(horizontal = 10.dp, vertical = 3.dp),
    )
}

/** A settings row: what it is on the left, dim; its value on the right; a hairline under it. */
@Composable
fun ListRow(name: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, last: Boolean = false, value: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(name, style = MaterialTheme.typography.bodyMedium, color = Palette.Dim, modifier = Modifier.padding(end = 16.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { value() }
        }
        if (!last) HorizontalDivider(color = Palette.CardLine)
    }
}

/** The tabs: three words over a hairline, the current one in bold with a subtle dot. */
@Composable
fun Tabs(titles: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Palette.Ground).navigationBarsPadding()) {
        HorizontalDivider(color = Palette.Line)
        Row(Modifier.fillMaxWidth()) {
            titles.forEachIndexed { i, title ->
                val on = i == selected
                val color by animateColorAsState(if (on) Palette.Ink else Palette.Faint, Motion.effects(), label = "tab")
                val dotScale by animateFloatAsState(if (on) 1f else 0f, Motion.spatialSnappy(), label = "tabDot")
                Box(
                    Modifier.weight(1f).heightIn(min = 56.dp)
                        .selectable(on, role = Role.Tab, onClick = { onSelect(i) }),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            title, color = color,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium),
                        )
                        Box(
                            Modifier.size(4.dp)
                                .graphicsLayer { scaleX = dotScale; scaleY = dotScale }
                                .clip(CircleShape)
                                .background(Palette.Accent),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Text whose characters change softly: a changed digit fades through, drifting a few pixels
 * down as it settles. Enough to see the countdown is alive, too little to pull the eye.
 */
@Composable
fun RollingText(text: String, style: TextStyle, color: Color = Color.Unspecified, modifier: Modifier = Modifier) {
    Row(modifier) {
        text.forEachIndexed { i, ch ->
            AnimatedContent(
                targetState = ch,
                transitionSpec = {
                    (slideInVertically(Motion.slide) { -it / 14 } + fadeIn(Motion.effects())) togetherWith
                        fadeOut(Motion.effectsFast())
                },
                label = "char$i",
            ) { c -> Text(c.toString(), style = style, color = color) }
        }
    }
}

/** A thin bar that glides to [fraction] rather than jumping. */
@Composable
fun Progress(fraction: Float, color: Color, modifier: Modifier = Modifier) {
    val f by animateFloatAsState(fraction.coerceIn(0f, 1f), Motion.spatial(), label = "progress")
    val c by animateColorAsState(color, Motion.effects(), label = "progressColor")
    Box(
        modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(Palette.CardLine),
    ) {
        Box(Modifier.fillMaxWidth(f).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(c))
    }
}

/** A small dim heading over a group: "Routine". */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = Palette.Dim, modifier = modifier.padding(start = 4.dp, bottom = 8.dp))
}

/**
 * An outlined button that acts only when held, filling from the left as it goes, so a stray
 * tap can't end a pomodoro. Lets go early and it empties again.
 */
@Composable
fun HoldButton(text: String, modifier: Modifier = Modifier, holdMillis: Int = 900, onDone: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val fill by animateFloatAsState(
        if (pressed) 1f else 0f,
        if (pressed) androidx.compose.animation.core.tween(holdMillis, easing = androidx.compose.animation.core.LinearEasing) else Motion.spatial(),
        label = "hold",
        finishedListener = { if (it == 1f) onDone() },
    )
    Box(
        modifier
            .heightIn(min = 48.dp)
            .then(pressScale(source))
            .clip(CircleShape)
            .border(1.dp, Palette.Edge, CircleShape)
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClickLabel = text) {},
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.matchParentSize().drawBehind { drawRect(Palette.Accent.copy(alpha = 0.22f), size = size.copy(width = size.width * fill)) })
        Text(text, style = MaterialTheme.typography.labelLarge, color = Palette.Ink, modifier = Modifier.padding(horizontal = 22.dp))
    }
}
