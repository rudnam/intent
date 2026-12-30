package com.rudnam.morning.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StrikethroughSpan
import android.view.View
import android.widget.RemoteViews
import androidx.core.widget.RemoteViewsCompat
import com.rudnam.morning.IntentApp
import com.rudnam.morning.R
import com.rudnam.morning.model.Days
import com.rudnam.morning.model.Morning
import com.rudnam.morning.model.RoutineItem
import com.rudnam.morning.model.words
import com.rudnam.morning.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.ZonedDateTime

/*
 * The routine on the home screen, in two sizes: the whole list, or just the next item. Plain
 * RemoteViews, not Glance, for what makes a tick feel like one there:
 *
 *  - The list's rows are checkboxes (Android 12 and later), so the launcher ticks a row the
 *    moment it's touched and plays the tick drawing itself in, before the app hears of it.
 *  - The small widget's tick and name are in flippers: a tap fills the tick (it pops in), then
 *    the next item rolls up as the ticked one goes.
 *  - Both fold to Routine · Done when everything is ticked, fading across.
 *
 * Widgets can't animate text, so a ticked item's name is struck through and dimmed at once.
 * A tick writes the same store the app does, so it syncs like any other.
 */

/** Both widgets' receiver: draws them when asked, and takes their taps. */
abstract class IntentWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        // Asked to draw (placed, the phone restarted, the app updated): drawn even if nothing changed.
        whileReceiving { Widgets.update(context, force = true) }
    }

    override fun onEnabled(context: Context) = Widgets.scheduleDayStart(context)

    override fun onDeleted(context: Context, ids: IntArray) = ids.forEach { Widgets.forget(context, it) }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Widgets.ACTION_TICK -> {
                val item = intent.getStringExtra(Widgets.EXTRA_ITEM) ?: return
                // A checkbox row (Android 12 and later) says what it was toggled to; a tapped row, what it asks for.
                val done = if (intent.hasExtra(RemoteViews.EXTRA_CHECKED)) {
                    intent.getBooleanExtra(RemoteViews.EXTRA_CHECKED, true)
                } else {
                    intent.getBooleanExtra(Widgets.EXTRA_DONE, true)
                }
                val fromNext = intent.getBooleanExtra(Widgets.EXTRA_FROM_NEXT, false)
                whileReceiving { Widgets.tick(context, item, done, fromNext) }
            }
            Widgets.ACTION_OPEN -> {
                val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
                whileReceiving { Widgets.openList(context, id) }
            }
            else -> super.onReceive(context, intent)
        }
    }

    /** Runs [block] after onReceive returns, keeping the broadcast alive until it's done. */
    private fun whileReceiving(block: suspend () -> Unit) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                block()
            } finally {
                pending.finish()
            }
        }
    }
}

/** The list size: Routine and the date, then every item. */
class RoutineWidgetReceiver : IntentWidget()

/** The small size: only the first item not yet ticked. */
class NextWidgetReceiver : IntentWidget()

private enum class Look(val provider: Class<out AppWidgetProvider>) {
    LIST(RoutineWidgetReceiver::class.java),
    NEXT(NextWidgetReceiver::class.java),
}

object Widgets {
    const val ACTION_TICK = "com.rudnam.morning.widget.TICK"
    const val ACTION_OPEN = "com.rudnam.morning.widget.OPEN"
    const val EXTRA_ITEM = "item"
    const val EXTRA_DONE = "done"
    const val EXTRA_FROM_NEXT = "from_next"

    /** How long the small widget shows its tick filled before the next item comes. */
    private const val TICKED_MS = 220L

    /** How long a finished list stays open before it folds, so the last tick is seen landing (as in the app). */
    private const val FOLD_AFTER_MS = 650L

    /** Until when the list widget holds off folding: the last tick's animation is playing. */
    @Volatile private var foldAfter = 0L

    private val lock = Mutex()

    /**
     * What each widget was last drawn from. A tick reaches the widgets twice, from the tick
     * itself and from the app seeing the store change, moments apart; a draw of what a widget
     * already shows isn't sent, or the launcher would apply it again and replay its flippers.
     */
    private val lastDrawn = HashMap<Int, String>()

    private fun app(context: Context) = context.applicationContext as IntentApp
    private fun today(): LocalDate = Days.of(System.currentTimeMillis())

    /** A tick from a widget: the small one shows its tick filled first, then the store changes. */
    suspend fun tick(context: Context, id: String, done: Boolean, fromNext: Boolean) {
        val store = app(context).store
        val day = today()
        if (fromNext) {
            draw(context, force = false, ticking = true)
            delay(TICKED_MS)
        }
        val allItems = store.settingsNow().routine
        val items = allItems.filter { it.isDueOn(day) }
        val morning = store.mornings.first().firstOrNull { it.day == day.toString() }
        val finishing = done && items.isNotEmpty() && items.all { it.id == id || morning?.done(it) == true }
        if (finishing) {
            // Ticking the last item folds the list again, even if it was opened; after its tick has played.
            if (!fromNext) foldAfter = System.currentTimeMillis() + FOLD_AFTER_MS
            opened(context).edit().clear().apply()
        }
        store.tick(day.toString(), id, done)
        update(context)
        if (finishing && !fromNext) {
            delay(FOLD_AFTER_MS)
            update(context)
        }
    }

    /** Opens the folded list widget's list again, for today, to untick something. */
    suspend fun openList(context: Context, widgetId: Int) {
        opened(context).edit().putString(widgetId.toString(), today().toString()).apply()
        update(context)
    }

    /** Redraws both widgets: after any change to the routine or today's ticks, and at 04:00. */
    suspend fun update(context: Context, force: Boolean = false) = draw(context, force, ticking = false)

    private suspend fun draw(context: Context, force: Boolean, ticking: Boolean) = lock.withLock {
        val store = app(context).store
        val day = today()
        val items = store.settingsNow().routine.filter { it.isDueOn(day) }
        val morning = store.mornings.first().firstOrNull { it.day == day.toString() }
        val manager = AppWidgetManager.getInstance(context)
        for (look in Look.entries) {
            for (id in manager.getAppWidgetIds(ComponentName(context, look.provider))) {
                if (ticking && look != Look.NEXT) continue
                val folded = folded(context, look, id, day, items, morning)
                val ticks = items.map { morning?.done(it) == true }
                val what = listOf(look, day, items, ticks, folded, ticking).toString()
                if (!force && lastDrawn[id] == what) continue
                lastDrawn[id] = what
                val drawn = Drawn(context, id)
                val views = when (look) {
                    Look.LIST -> listViews(context, id, day, items, morning, folded, drawn)
                    Look.NEXT -> nextViews(context, items, morning, folded, ticking, drawn)
                }
                manager.updateAppWidget(id, views)
            }
        }
    }

    private fun folded(context: Context, look: Look, id: Int, day: LocalDate, items: List<RoutineItem>, m: Morning?): Boolean {
        if (m?.allDone(items) != true) return false
        if (look == Look.NEXT) return true
        return System.currentTimeMillis() >= foldAfter && opened(context).getString(id.toString(), null) != day.toString()
    }

    /** Which list widgets were opened again after folding, and for which day. */
    private fun opened(context: Context) = context.getSharedPreferences("widget_opened", Context.MODE_PRIVATE)

    fun forget(context: Context, widgetId: Int) {
        lastDrawn.remove(widgetId)
        opened(context).edit().remove(widgetId.toString()).apply()
        Drawn(context, widgetId).forget()
    }

    private fun openApp(context: Context) = PendingIntent.getActivity(
        context, 0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Folds or opens a widget, fading across. Told only on a change, or the flipper would fade again. */
    private fun fold(v: RemoteViews, drawn: Drawn, folded: Boolean) {
        val side = if (folded) 1 else 0
        // A widget the launcher makes anew starts on its first view, the open one: a folded one is told again.
        if (drawn.changed("fold", side) || folded) v.setDisplayedChild(R.id.fold, side)
    }

    internal fun listViews(context: Context, widgetId: Int, day: LocalDate, items: List<RoutineItem>, m: Morning?, folded: Boolean, drawn: Drawn): RemoteViews {
        val v = RemoteViews(context.packageName, R.layout.widget_routine)
        val open = openApp(context)
        val doneCount = items.count { m?.done(it) == true }
        v.setTextViewText(R.id.title, words.routine)
        v.setTextViewText(R.id.date, words.dayLabel(day))
        if (items.isNotEmpty() && doneCount > 0 && doneCount < items.size) {
            v.setTextViewText(R.id.count, "$doneCount/${items.size}")
            v.setViewVisibility(R.id.count, View.VISIBLE)
        } else {
            v.setViewVisibility(R.id.count, View.GONE)
        }
        v.setOnClickPendingIntent(R.id.header, open)
        v.setTextViewText(R.id.folded_title, words.routine)
        v.setTextViewText(R.id.folded_done, words.done)
        v.setContentDescription(R.id.folded, words.routineDoneShowList)
        v.setOnClickPendingIntent(
            R.id.folded,
            PendingIntent.getBroadcast(
                context, 1000 + widgetId,
                Intent(context, RoutineWidgetReceiver::class.java).setAction(ACTION_OPEN).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        )
        val empty = items.isEmpty()
        v.setViewVisibility(R.id.items, if (empty) View.GONE else View.VISIBLE)
        v.setViewVisibility(R.id.empty, if (empty) View.VISIBLE else View.GONE)
        v.setTextViewText(R.id.empty, words.widgetEmpty)
        v.setOnClickPendingIntent(R.id.empty, open)

        // One broadcast template for the list, each row filling in which item and what to.
        val template = PendingIntent.getBroadcast(
            context, 1,
            Intent(context, RoutineWidgetReceiver::class.java).setAction(ACTION_TICK),
            // Mutable, so each row can fill in its item: the intent goes only to this app's own receiver.
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        v.setPendingIntentTemplate(R.id.items, template)
        val rows = RemoteViewsCompat.RemoteCollectionItems.Builder().setHasStableIds(true).setViewTypeCount(1)
        for (item in items) rows.addItem(item.id.hashCode().toLong(), row(context, item, m?.done(item) == true))
        RemoteViewsCompat.setRemoteAdapter(context, v, widgetId, R.id.items, rows.build())

        fold(v, drawn, folded)
        return v
    }

    internal fun row(context: Context, item: RoutineItem, done: Boolean): RemoteViews {
        val row = RemoteViews(context.packageName, R.layout.widget_item)
        val name: CharSequence = if (done) {
            SpannableString(item.name).apply { setSpan(StrikethroughSpan(), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
        } else {
            item.name
        }
        val color = context.getColor(if (done) R.color.widget_dim else R.color.widget_ink)
        val fillIn = Intent().putExtra(EXTRA_ITEM, item.id).putExtra(EXTRA_DONE, !done)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // layout-v31: the row is a checkbox, its tick animated (drawable/widget_tick_check).
            row.setTextViewText(R.id.item, name)
            row.setTextColor(R.id.item, color)
            row.setCompoundButtonChecked(R.id.item, done)
            row.setOnCheckedChangeResponse(R.id.item, RemoteViews.RemoteResponse.fromFillInIntent(fillIn))
        } else {
            row.setTextViewText(R.id.item_name, name)
            row.setTextColor(R.id.item_name, color)
            row.setImageViewResource(R.id.item_tick, if (done) R.drawable.widget_tick_on else R.drawable.widget_tick_off)
            row.setContentDescription(R.id.item, item.name + if (done) " ✓" else "")
            row.setOnClickFillInIntent(R.id.item, fillIn)
        }
        return row
    }

    /**
     * The small widget: the next item's name and its tick. The name is in one of two views: when
     * the next item moves on, the other one shows it, so it rolls up as the old one goes.
     * [ticking]: a tap was just taken, so the tick shows filled before the next item comes.
     */
    internal fun nextViews(context: Context, items: List<RoutineItem>, m: Morning?, folded: Boolean, ticking: Boolean, drawn: Drawn): RemoteViews {
        val v = RemoteViews(context.packageName, R.layout.widget_next)
        v.setTextViewText(R.id.next_done_title, words.routine)
        v.setTextViewText(R.id.next_done_tag, words.done)
        v.setOnClickPendingIntent(R.id.next_done, openApp(context))
        val hour = ZonedDateTime.now().hour
        val activePart = when {
            hour < 12 -> "morning"
            hour < 18 -> "day"
            else -> "evening"
        }
        val at = items.indexOfFirst { it.partOrMorning == activePart && m?.done(it) != true }
            .takeIf { it >= 0 }
            ?: items.indexOfFirst { m?.done(it) != true }
        val next = items.getOrNull(at)
        val doneCount = items.count { m?.done(it) == true }
        if (next == null) {
            if (items.isEmpty()) {
                v.setViewVisibility(R.id.next_meta, View.GONE)
                v.setTextViewText(R.id.next_name, words.widgetEmpty)
                v.setTextColor(R.id.next_name, context.getColor(R.color.widget_dim))
                v.setViewVisibility(R.id.tick_flip, View.GONE)
                v.setOnClickPendingIntent(R.id.next_row, openApp(context))
            }
            fold(v, drawn, folded)
            return v
        }
        v.setViewVisibility(R.id.next_meta, View.VISIBLE)
        v.setTextViewText(R.id.next_meta, "${words.routine} · $doneCount/${items.size}")
        val side = drawn.moved("next", at)
        if (side != null) {
            v.setTextViewText(if (side == 0) R.id.next_name else R.id.next_name_alt, next.name)
            v.setDisplayedChild(R.id.next_flip, side)
        } else {
            // Nothing moved on: both views get the name, and the flipper isn't told (it would roll again).
            v.setTextViewText(R.id.next_name, next.name)
            v.setTextViewText(R.id.next_name_alt, next.name)
        }
        val ticked = if (ticking) 1 else 0
        if (drawn.changed("tick", ticked)) {
            v.setImageViewResource(R.id.tick_off, R.drawable.widget_tick_off)
            v.setImageViewResource(R.id.tick_on, R.drawable.widget_tick_on)
            v.setDisplayedChild(R.id.tick_flip, ticked)
        } else {
            // Both views show the tick as it is, so a filled one left in front can't stay on an item not done.
            val shown = if (ticking) R.drawable.widget_tick_on else R.drawable.widget_tick_off
            v.setImageViewResource(R.id.tick_off, shown)
            v.setImageViewResource(R.id.tick_on, shown)
        }
        v.setContentDescription(R.id.next_row, next.name)
        v.setOnClickPendingIntent(
            R.id.next_row,
            PendingIntent.getBroadcast(
                context, 2,
                Intent(context, NextWidgetReceiver::class.java).setAction(ACTION_TICK)
                    .putExtra(EXTRA_ITEM, next.id).putExtra(EXTRA_DONE, true).putExtra(EXTRA_FROM_NEXT, true),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        )
        fold(v, drawn, folded)
        return v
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
                Widgets.update(context)
                Widgets.scheduleDayStart(context)
            } finally {
                done.finish()
            }
        }
    }
}

/**
 * What a widget last showed in each of its flippers, kept so that a redraw that changes nothing
 * doesn't play a flipper's animation again. Kept on disk: the app's process comes and goes.
 */
internal class Drawn(context: Context, private val widgetId: Int) {
    private val prefs = context.getSharedPreferences("widget_drawn", Context.MODE_PRIVATE)

    /**
     * Whether [flipper] now shows something else than [shown], noting [shown]. Not the first
     * time (a widget just placed, or its note lost): nothing animates then.
     */
    fun changed(flipper: String, shown: Int): Boolean {
        val key = "$widgetId.$flipper"
        val known = prefs.contains(key)
        if (known && prefs.getInt(key, 0) == shown) return false
        prefs.edit().putInt(key, shown).apply()
        return known
    }

    /**
     * When the two-view [flipper] now shows something else than [shown]: the view to show it
     * in, the other one than last time. Null when nothing changed.
     */
    fun moved(flipper: String, shown: Int): Int? {
        val key = "$widgetId.$flipper.side"
        if (!changed(flipper, shown)) {
            if (!prefs.contains(key)) prefs.edit().putInt(key, 0).apply()
            return null
        }
        val side = 1 - prefs.getInt(key, 0)
        prefs.edit().putInt(key, side).apply()
        return side
    }

    fun forget() {
        val edit = prefs.edit()
        prefs.all.keys.filter { it.startsWith("$widgetId.") }.forEach(edit::remove)
        edit.apply()
    }
}
