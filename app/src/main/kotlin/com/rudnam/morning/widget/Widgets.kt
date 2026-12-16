package com.rudnam.morning.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.itemsIndexed
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.rudnam.morning.IntentApp
import com.rudnam.morning.R
import com.rudnam.morning.model.Days
import com.rudnam.morning.model.Morning
import com.rudnam.morning.model.RoutineItem
import com.rudnam.morning.model.Settings
import com.rudnam.morning.model.words
import com.rudnam.morning.ui.MainActivity
import kotlinx.coroutines.launch
import java.time.ZonedDateTime

/*
 * The routine on the home screen, in two sizes: the whole list, or just the next item.
 * Both tick without opening the app, write the same store the app does (so a tick syncs
 * like any other) and fold to Done when everything is ticked. Widgets can't animate, so a
 * ticked item simply shows checked and struck through.
 */

private val Card = Color(0xFF1A2429)
private val Ink = ColorProvider(Color(0xFFE8EEF0))
private val Dim = ColorProvider(Color(0xFF8FA2AB))
private val Done = ColorProvider(Color(0xFF9CC9B4))
private val Line = Color(0xFF1D282D)

/** The list size: Routine and the date, then every item. */
class RoutineWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Single
    override val stateDefinition = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val store = (context.applicationContext as IntentApp).store
        provideContent {
            val settings by store.settings.collectAsState(Settings())
            val mornings by store.mornings.collectAsState(emptyList())
            val open = currentState(OPEN) == true
            ListContent(settings.routine, today(mornings), open)
        }
    }
}

/** The small size: only the first item not yet ticked. */
class NextWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Single

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val store = (context.applicationContext as IntentApp).store
        provideContent {
            val settings by store.settings.collectAsState(Settings())
            val mornings by store.mornings.collectAsState(emptyList())
            NextContent(settings.routine, today(mornings))
        }
    }
}

class RoutineWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = RoutineWidget()
    override fun onEnabled(context: Context) = Widgets.scheduleDayStart(context)
}

class NextWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = NextWidget()
    override fun onEnabled(context: Context) = Widgets.scheduleDayStart(context)
}

private fun today(mornings: List<Morning>): Morning? {
    val day = Days.of(System.currentTimeMillis()).toString()
    return mornings.firstOrNull { it.day == day }
}

/** In the list widget's own state: the list opened again after everything was ticked. */
private val OPEN = booleanPreferencesKey("open")
private val ITEM = ActionParameters.Key<String>("item")
private val DONE = ActionParameters.Key<Boolean>("done")

@Composable
private fun ListContent(items: List<RoutineItem>, m: Morning?, open: Boolean) {
    val card = GlanceModifier.fillMaxSize().background(ImageProvider(R.drawable.widget_card))
    when {
        items.isEmpty() -> Empty(card)
        m?.allDone(items) == true && !open -> Folded(card.clickable(actionRunCallback<OpenList>()))
        else -> Column(card.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp)) {
            Row(
                GlanceModifier.fillMaxWidth().padding(bottom = 4.dp).clickable(actionStartActivity<MainActivity>()),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(words.routine, GlanceModifier.defaultWeight(), TextStyle(Ink, 15.sp, FontWeight.Medium))
                Text(words.dayLabel(Days.of(System.currentTimeMillis())), style = TextStyle(Dim, 12.sp))
            }
            LazyColumn {
                itemsIndexed(items, itemId = { i, _ -> i.toLong() }) { i, item ->
                    Column {
                        if (i > 0) Spacer(GlanceModifier.fillMaxWidth().height(1.dp).background(Line))
                        ItemRow(item, m?.done(item) == true)
                    }
                }
            }
        }
    }
}

@Composable
private fun ItemRow(item: RoutineItem, done: Boolean) {
    Row(
        GlanceModifier.fillMaxWidth().height(40.dp)
            .clickable(actionRunCallback<Tick>(actionParametersOf(ITEM to item.id, DONE to !done))),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(ImageProvider(if (done) R.drawable.widget_check_on else R.drawable.widget_check_off), null, GlanceModifier.size(20.dp))
        Spacer(GlanceModifier.width(12.dp))
        Text(
            item.name,
            style = TextStyle(if (done) Dim else Ink, 14.sp, textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None),
            maxLines = 1,
        )
    }
}

@Composable
private fun NextContent(items: List<RoutineItem>, m: Morning?) {
    val card = GlanceModifier.fillMaxSize().background(ImageProvider(R.drawable.widget_card))
    val next = items.firstOrNull { m?.done(it) != true }
    when {
        items.isEmpty() -> Empty(card)
        next == null -> Folded(card.clickable(actionStartActivity<MainActivity>()))
        else -> Row(
            card.padding(horizontal = 18.dp).clickable(actionRunCallback<Tick>(actionParametersOf(ITEM to next.id, DONE to true))),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The name first, the circle at the right edge, where a thumb lands.
            Text(next.name, GlanceModifier.defaultWeight(), TextStyle(Ink, 16.sp, FontWeight.Medium), maxLines = 1)
            Spacer(GlanceModifier.width(14.dp))
            Image(ImageProvider(R.drawable.widget_check_off), null, GlanceModifier.size(24.dp))
        }
    }
}

/** Everything ticked: Routine with a Done tag. */
@Composable
private fun Folded(modifier: GlanceModifier) {
    Row(modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(words.routine, GlanceModifier.defaultWeight(), TextStyle(Ink, 15.sp, FontWeight.Medium))
        Box(GlanceModifier.background(ImageProvider(R.drawable.widget_tag)).padding(horizontal = 9.dp, vertical = 2.dp)) {
            Text(words.done, style = TextStyle(Done, 12.sp, FontWeight.Medium))
        }
    }
}

@Composable
private fun Empty(modifier: GlanceModifier) {
    Box(modifier.padding(16.dp).clickable(actionStartActivity<MainActivity>()), contentAlignment = Alignment.CenterStart) {
        Text(words.widgetEmpty, style = TextStyle(Dim, 13.sp))
    }
}

/** Ticks or unticks an item from a widget, today, as the app would. */
class Tick : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[ITEM] ?: return
        val done = parameters[DONE] ?: return
        val app = context.applicationContext as IntentApp
        app.store.tick(Days.of(System.currentTimeMillis()).toString(), id, done)
        // Ticking the last item folds the list again, even if it was opened.
        if (done) updateAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId) { it.toMutablePreferences().apply { remove(OPEN) } }
        Widgets.update(context)
    }
}

/** Opens the folded list widget's list again, to untick something. */
class OpenList : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        updateAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId) { it.toMutablePreferences().apply { this[OPEN] = true } }
        RoutineWidget().update(context, glanceId)
    }
}

object Widgets {
    /** Redraws both widgets: after any change to the routine or today's ticks. */
    suspend fun update(context: Context) {
        RoutineWidget().updateAll(context)
        NextWidget().updateAll(context)
    }

    /**
     * Wakes the widgets at the next 04:00, when a new morning starts with nothing ticked.
     * Inexact is fine: a few minutes late at 4 a.m. is never seen.
     */
    fun scheduleDayStart(context: Context) {
        val next = ZonedDateTime.now().let { now ->
            val start = now.toLocalDate().atTime(Days.START_HOUR.toInt(), 0).atZone(now.zone)
            if (start.isAfter(now)) start else start.plusDays(1)
        }
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(context, 40, Intent(context, DayStartReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        am.set(AlarmManager.RTC, next.toInstant().toEpochMilli(), pi)
    }
}

/** 04:00: the new morning's widgets, and the next day's wake-up. */
class DayStartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as IntentApp
        val done = goAsync()
        app.scope.launch {
            try {
                // A new morning: the list widget folds or opens by today's ticks, not yesterday's.
                androidx.glance.appwidget.GlanceAppWidgetManager(context).getGlanceIds(RoutineWidget::class.java).forEach { id ->
                    updateAppWidgetState(context, PreferencesGlanceStateDefinition, id) { it.toMutablePreferences().apply { remove(OPEN) } }
                }
                Widgets.update(context)
                Widgets.scheduleDayStart(context)
            } finally {
                done.finish()
            }
        }
    }
}
