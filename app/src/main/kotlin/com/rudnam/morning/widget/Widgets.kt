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
import android.os.Bundle
import android.os.SystemClock
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import androidx.core.widget.RemoteViewsCompat
import com.rudnam.morning.IntentApp
import com.rudnam.morning.R
import com.rudnam.morning.focus.FocusService
import com.rudnam.morning.focus.FocusState
import com.rudnam.morning.focus.Phase
import com.rudnam.morning.model.Days
import com.rudnam.morning.model.Habit
import com.rudnam.morning.model.HabitDays
import com.rudnam.morning.model.Mark
import com.rudnam.morning.model.words
import com.rudnam.morning.ui.MainActivity
import java.time.LocalDate
import java.time.ZonedDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/*
 * The habits on the home screen, in two sizes: all of today's with their week, or just the next
 * one. Plain RemoteViews, not Glance, for what makes a tick feel like one there:
 *
 *  - A list row you tick is a checkbox (Android 12 and later), so the launcher ticks it the
 *    moment it's touched and plays the tick drawing itself in, before the app hears of it.
 *  - The small widget's tick and name are in flippers: a tap fills the tick (it pops in), then
 *    the next habit rolls up as the ticked one goes.
 *  - A habit done by pomodoros has a start button instead, and shows until when it runs.
 *
 * A tick writes the same store the app does, so it syncs like any other.
 */

/** Both widgets' receiver: draws them when asked, and takes their taps. */
abstract class IntentWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        // Asked to draw (placed, the phone restarted, the app updated): drawn even if nothing changed.
        whileReceiving { Widgets.update(context, force = true) }
    }

    override fun onEnabled(context: Context) = Widgets.scheduleDayStart(context)

    /** Resized: the week shows only where there is room for it. */
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        whileReceiving { Widgets.update(context) }

    override fun onDeleted(context: Context, ids: IntArray) = ids.forEach { Widgets.forget(context, it) }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Widgets.ACTION_TAP -> {
                val habit = intent.getStringExtra(Widgets.EXTRA_HABIT) ?: return
                // A checkbox row (Android 12 and later) says what it was toggled to; a tapped row, what it asks for.
                val done = if (intent.hasExtra(RemoteViews.EXTRA_CHECKED)) {
                    intent.getBooleanExtra(RemoteViews.EXTRA_CHECKED, true)
                } else {
                    intent.getBooleanExtra(Widgets.EXTRA_DONE, true)
                }
                val fromNext = intent.getBooleanExtra(Widgets.EXTRA_FROM_NEXT, false)
                val play = intent.getBooleanExtra(Widgets.EXTRA_PLAY, false)
                whileReceiving { if (play) Widgets.play(context, habit) else Widgets.tick(context, habit, done, fromNext) }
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

/** The list size: today's habits, each with its week. */
class RoutineWidgetReceiver : IntentWidget()

/** The small size: the next habit, or the pomodoro that is running. */
class NextWidgetReceiver : IntentWidget()

private enum class Size(val provider: Class<out AppWidgetProvider>) {
    LIST(RoutineWidgetReceiver::class.java),
    NEXT(NextWidgetReceiver::class.java),
}

object Widgets {
    const val ACTION_TAP = "com.rudnam.morning.widget.TAP"
    const val EXTRA_HABIT = "habit"
    const val EXTRA_DONE = "done"
    const val EXTRA_PLAY = "play"
    const val EXTRA_FROM_NEXT = "from_next"

    private val DOTS = intArrayOf(R.id.dot_0, R.id.dot_1, R.id.dot_2, R.id.dot_3, R.id.dot_4, R.id.dot_5, R.id.dot_6)
    private val DAYS = intArrayOf(R.id.day_0, R.id.day_1, R.id.day_2, R.id.day_3, R.id.day_4, R.id.day_5, R.id.day_6)

    /** A list narrower than this (dp) shows the names alone. */
    private const val WIDE_ENOUGH = 250

    /** How long the small widget shows its tick filled before the next habit comes. */
    private const val TICKED_MS = 220L

    private val lock = Mutex()

    /**
     * What each widget was last drawn from. A tick reaches the widgets twice, from the tick
     * itself and from the app seeing the store change, moments apart; a draw of what a widget
     * already shows isn't sent, or the launcher would apply it again and replay its flippers.
     */
    private val lastDrawn = HashMap<Int, String>()

    private fun app(context: Context) = context.applicationContext as IntentApp
    private fun today(): LocalDate = Days.of(System.currentTimeMillis())

    /** What the widgets show. */
    internal data class Look(
        val days: HabitDays,
        /** Today's, in order. */
        val habits: List<Habit>,
        val focus: FocusState,
        /** No habit at all, rather than none today. */
        val none: Boolean,
    ) {
        /** Whether a running pomodoro is on [h]. */
        fun runsOn(h: Habit) = h.pomodoro && focus.phase == Phase.Focus && h.isNamed(focus.label)
    }

    private suspend fun look(context: Context): Look {
        val store = app(context).store
        val day = today()
        val all = store.settingsNow().routine
        return Look(HabitDays(day, store.mornings.first()), all.filter { it.isDueOn(day) }, FocusService.current.value, all.isEmpty())
    }

    /** A tick from a widget: the small one shows its tick filled first, then the store changes. */
    suspend fun tick(context: Context, id: String, done: Boolean, fromNext: Boolean) {
        if (fromNext) {
            draw(context, force = false, ticking = true)
            delay(TICKED_MS)
        }
        app(context).store.tick(today().toString(), id, done)
        update(context)
    }

    /** Starts a pomodoro on the habit [id]; nothing when one is running, or when it's done today. */
    suspend fun play(context: Context, id: String) {
        val look = look(context)
        val habit = look.habits.firstOrNull { it.id == id } ?: return
        if (look.focus.phase != Phase.Idle || look.days.done(habit, look.days.today)) return
        // The app may have just been woken for this: the timer reads its lengths from the settings, so those come first.
        val app = app(context)
        val stored = app.store.settingsNow()
        withTimeoutOrNull(1_000) { app.settings.first { it == stored } }
        // A tap on a widget may start the timer with the app closed.
        runCatching { FocusService.start(context, habit.name) }.onFailure { Log.w("Widgets", "start: $it") }
    }

    /** Redraws both widgets: after any change to the habits, what's done or the timer, and at 04:00. */
    suspend fun update(context: Context, force: Boolean = false) = draw(context, force, ticking = false)

    private suspend fun draw(context: Context, force: Boolean, ticking: Boolean) = lock.withLock {
        val look = look(context)
        val manager = AppWidgetManager.getInstance(context)
        for (size in Size.entries) {
            for (id in manager.getAppWidgetIds(ComponentName(context, size.provider))) {
                if (ticking && size != Size.NEXT) continue
                // Unknown to some launchers: then it's as wide as it was placed.
                val width = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
                val wide = width == 0 || width >= WIDE_ENOUGH
                val marks = look.habits.map(look.days::marks)
                val what = listOf(look.days.today, look.habits, marks, look.days.skipped(look.days.today), look.focus, look.none, ticking, wide).toString()
                if (!force && lastDrawn[id] == what) continue
                lastDrawn[id] = what
                manager.updateAppWidget(
                    id,
                    when (size) {
                        Size.LIST -> listViews(context, id, look, wide)
                        Size.NEXT -> nextViews(context, look, ticking, Drawn(context, id))
                    },
                )
            }
        }
    }

    fun forget(context: Context, widgetId: Int) {
        lastDrawn.remove(widgetId)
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

    private fun tap(context: Context, code: Int, receiver: Class<*>, mutable: Boolean, extras: Intent.() -> Unit = {}) = PendingIntent.getBroadcast(
        context, code, Intent(context, receiver).setAction(ACTION_TAP).apply(extras),
        // Mutable only so each row can fill in its habit: the intent goes only to this app's own receiver.
        PendingIntent.FLAG_UPDATE_CURRENT or if (mutable) PendingIntent.FLAG_MUTABLE else PendingIntent.FLAG_IMMUTABLE,
    )

    internal fun listViews(context: Context, widgetId: Int, look: Look, wide: Boolean): RemoteViews {
        val v = RemoteViews(context.packageName, R.layout.widget_routine)
        val open = openApp(context)
        v.setTextViewText(R.id.title, words.habits)
        v.setOnClickPendingIntent(R.id.header, open)
        v.setViewVisibility(R.id.week, if (wide && look.habits.isNotEmpty()) View.VISIBLE else View.GONE)
        look.days.week.forEachIndexed { i, d ->
            v.setTextViewText(DAYS[i], words.weekdays[i])
            v.setTextColor(DAYS[i], context.getColor(if (d == look.days.today) R.color.widget_ink else R.color.widget_dim))
        }
        val empty = look.habits.isEmpty()
        v.setViewVisibility(R.id.items, if (empty) View.GONE else View.VISIBLE)
        v.setViewVisibility(R.id.empty, if (empty) View.VISIBLE else View.GONE)
        v.setTextViewText(R.id.empty, if (look.none) words.widgetEmpty else words.nothingToday)
        v.setOnClickPendingIntent(R.id.empty, open)

        // One broadcast template for the list, each row filling in which habit and what to.
        v.setPendingIntentTemplate(R.id.items, tap(context, 1, RoutineWidgetReceiver::class.java, mutable = true))
        val rows = RemoteViewsCompat.RemoteCollectionItems.Builder().setHasStableIds(true).setViewTypeCount(2)
        for (h in look.habits) rows.addItem(h.id.hashCode().toLong(), row(context, look, h, wide))
        RemoteViewsCompat.setRemoteAdapter(context, v, widgetId, R.id.items, rows.build())
        return v
    }

    /** One habit of the list: a checkbox, or a start button for one done by pomodoros, and its week. */
    internal fun row(context: Context, look: Look, h: Habit, wide: Boolean): RemoteViews {
        val done = look.days.done(h, look.days.today)
        val dim = context.getColor(R.color.widget_dim)
        // A habit's times this week, or until when its pomodoro runs, beside its name.
        val note = when {
            look.runsOn(h) -> if (look.focus.paused) words.paused else Days.time(look.focus.endsAt)
            h.times > 0 -> "${look.days.thisWeek(h)}/${h.times}"
            else -> null
        }
        val name = SpannableStringBuilder(h.name)
        if (note != null) {
            name.append("  ").append(note)
            name.setSpan(ForegroundColorSpan(if (look.runsOn(h)) context.getColor(R.color.widget_accent) else dim), h.name.length, name.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            name.setSpan(RelativeSizeSpan(0.86f), h.name.length, name.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        val fillIn = Intent().putExtra(EXTRA_HABIT, h.id).putExtra(EXTRA_DONE, !done).putExtra(EXTRA_PLAY, h.pomodoro)
        val row: RemoteViews
        if (!h.pomodoro && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            row = RemoteViews(context.packageName, R.layout.widget_item)
            row.setTextViewText(R.id.item, name)
            row.setCompoundButtonChecked(R.id.item, done)
            row.setOnCheckedChangeResponse(R.id.item, RemoteViews.RemoteResponse.fromFillInIntent(fillIn))
        } else {
            row = RemoteViews(context.packageName, R.layout.widget_item_tap)
            row.setTextViewText(R.id.item_name, name)
            row.setImageViewResource(R.id.item_tick, if (look.runsOn(h)) R.drawable.widget_running else icon(h, done))
            row.setContentDescription(
                R.id.item,
                when {
                    look.runsOn(h) -> "${h.name}: " + if (look.focus.paused) words.paused else words.until(Days.time(look.focus.endsAt))
                    done -> "${h.name}: ${words.done}"
                    h.pomodoro -> words.startOn(h.name)
                    else -> name
                },
            )
            row.setOnClickFillInIntent(R.id.item, fillIn)
        }
        row.setViewVisibility(R.id.week, if (wide) View.VISIBLE else View.GONE)
        look.days.marks(h).forEachIndexed { i, mark ->
            row.setImageViewResource(
                DOTS[i],
                when (mark) {
                    Mark.Done -> R.drawable.widget_dot_done
                    Mark.Open -> R.drawable.widget_dot_open
                    Mark.Later -> R.drawable.widget_dot_later
                    Mark.Off -> R.drawable.widget_dot_off
                },
            )
        }
        // The name ends where the week begins.
        val dp = context.resources.displayMetrics.density
        val end = if (wide) context.resources.getDimensionPixelSize(R.dimen.widget_week) + (12 * dp).toInt() else 0
        row.setViewPadding(R.id.item, (18 * dp).toInt(), 0, (18 * dp).toInt() + end, 0)
        return row
    }

    private fun icon(h: Habit, done: Boolean) = when {
        done -> R.drawable.widget_tick_on
        h.pomodoro -> R.drawable.widget_play
        else -> R.drawable.widget_tick_off
    }

    /**
     * The small widget: the next habit with its tick or start button, or what the timer is on and
     * the time it has left. The name is in one of two views: when it changes, the other one shows
     * the new one, so it rolls up as the old one goes. [ticking]: a tap was just taken, so the
     * tick shows filled before the next habit comes.
     */
    internal fun nextViews(context: Context, look: Look, ticking: Boolean, drawn: Drawn): RemoteViews {
        val v = RemoteViews(context.packageName, R.layout.widget_next)
        val focus = look.focus
        val running = focus.phase != Phase.Idle
        val next = look.habits.firstOrNull { !look.days.settled(it) }
        v.setTextViewText(R.id.next_done_title, words.habits)
        val skipped = look.days.skipped(look.days.today)
        v.setTextViewText(R.id.next_done_tag, if (skipped) words.skipped else words.done)
        v.setOnClickPendingIntent(R.id.next_done, openApp(context))
        fold(v, drawn, folded = !running && (next == null || skipped) && look.habits.isNotEmpty())

        val name = when {
            focus.phase == Phase.Break -> words.focusBreak
            running -> focus.label.ifBlank { words.focus }
            next != null -> next.name
            look.habits.isNotEmpty() -> return v
            look.none -> words.widgetEmpty
            else -> words.nothingToday
        }
        val meta = when {
            running && focus.paused -> words.paused
            running -> words.until(Days.time(focus.endsAt))
            else -> "${words.habits} · ${look.habits.count(look.days::settled)}/${look.habits.size}"
        }
        v.setViewVisibility(R.id.next_meta, if (running || next != null) View.VISIBLE else View.GONE)
        v.setTextViewText(R.id.next_meta, meta)
        val side = drawn.moved("next", name.hashCode())
        if (side != null) {
            v.setTextViewText(if (side == 0) R.id.next_name else R.id.next_name_alt, name)
            v.setDisplayedChild(R.id.next_flip, side)
        } else {
            // Nothing moved on: both views get the name, and the flipper isn't told (it would roll again).
            v.setTextViewText(R.id.next_name, name)
            v.setTextViewText(R.id.next_name_alt, name)
        }

        // The launcher counts down by itself: nothing is redrawn until the phase ends.
        v.setViewVisibility(R.id.next_time, if (running) View.VISIBLE else View.GONE)
        if (running) {
            val left = focus.remaining(System.currentTimeMillis())
            v.setChronometerCountDown(R.id.next_time, true)
            v.setChronometer(R.id.next_time, SystemClock.elapsedRealtime() + left, null, !focus.paused)
            v.setTextColor(R.id.next_time, context.getColor(if (focus.phase == Phase.Break) R.color.widget_done else R.color.widget_ink))
        }
        v.setViewVisibility(R.id.tick_flip, if (!running && next != null) View.VISIBLE else View.GONE)
        if (running || next == null) {
            v.setContentDescription(R.id.next_row, if (running) "$name. $meta" else name)
            v.setOnClickPendingIntent(R.id.next_row, openApp(context))
            return v
        }

        val ticked = if (ticking) 1 else 0
        if (drawn.changed("tick", ticked)) {
            v.setImageViewResource(R.id.tick_off, icon(next, false))
            v.setImageViewResource(R.id.tick_on, R.drawable.widget_tick_on)
            v.setDisplayedChild(R.id.tick_flip, ticked)
        } else {
            // Both views show the tick as it is, so a filled one left in front can't stay on a habit not done.
            v.setImageViewResource(R.id.tick_off, icon(next, ticking))
            v.setImageViewResource(R.id.tick_on, icon(next, ticking))
        }
        v.setContentDescription(R.id.next_row, if (next.pomodoro) words.startOn(name) else name)
        v.setOnClickPendingIntent(
            R.id.next_row,
            tap(context, 2, NextWidgetReceiver::class.java, mutable = false) {
                putExtra(EXTRA_HABIT, next.id).putExtra(EXTRA_DONE, true).putExtra(EXTRA_PLAY, next.pomodoro).putExtra(EXTRA_FROM_NEXT, true)
            },
        )
        return v
    }

    /**
     * Wakes the widgets at the next 04:00, when a new day starts with nothing done.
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
