package com.rudnam.morning.ui

import com.rudnam.morning.model.words
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rudnam.morning.model.Morning
import com.rudnam.morning.model.TimeSpent
import java.time.LocalDate

/** How long went into each label: this month or all time, as plain rows with a thin bar. */
@Composable
fun TimeSpentScreen(mornings: List<Morning>, today: LocalDate, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    var allTime by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp)) {
        Box(Modifier.offset(x = (-8).dp)) {
            Row(
                Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onBack)
                    .heightIn(min = 44.dp).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Box(Modifier.rotate(90f)) { Chevron() }
                Text(words.log, style = MaterialTheme.typography.labelLarge, color = Palette.Dim)
            }
        }
        Text(words.timeSpent, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 4.dp, bottom = 16.dp))
        Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(Palette.Card).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Segment(words.thisMonth, !allTime, Modifier.weight(1f)) { allTime = false }
            Segment(words.allTime, allTime, Modifier.weight(1f)) { allTime = true }
        }
        AnimatedContent(allTime, transitionSpec = { fadeIn(Motion.effects()) togetherWith fadeOut(Motion.effectsFast()) }, label = "range") { all ->
            val totals = TimeSpent.totals(mornings, if (all) null else today.withDayOfMonth(1))
            Column(Modifier.padding(top = 12.dp)) {
                if (totals.isEmpty()) {
                    Text(words.noPomodorosYet, style = MaterialTheme.typography.bodyMedium, color = Palette.Dim, modifier = Modifier.padding(vertical = 14.dp))
                }
                val max = totals.firstOrNull()?.minutes ?: 1
                for (t in totals) TotalRow(t, t.minutes.toFloat() / max)
            }
        }
    }
}

@Composable
private fun TotalRow(t: TimeSpent.Total, fraction: Float) {
    val f by animateFloatAsState(fraction, Motion.spatial(), label = "total")
    Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                t.label ?: words.noLabel, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = if (t.label == null) Palette.Dim else Palette.Ink, modifier = Modifier.weight(1f),
            )
            Text(TimeSpent.format(t.minutes), style = MaterialTheme.typography.bodyLarge)
        }
        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Palette.Card)) {
            Box(Modifier.fillMaxWidth(f).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(Palette.Accent))
        }
    }
    HorizontalDivider(color = Palette.Line)
}
