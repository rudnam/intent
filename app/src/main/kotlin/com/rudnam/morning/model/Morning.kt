package com.rudnam.morning.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** One pomodoro: [done] when it ran its full length, unfinished when stopped early. Times are epoch millis. */
@Serializable
data class Pomodoro(val start: Long, val end: Long? = null, val done: Boolean = false, val label: String? = null) {
    /**
     * Whether it counts: running, finished, or stopped after at least a minute. One stopped
     * early counts for the time it ran and looks like any other, just shorter; a stop within
     * the first minute is taken as a slip and left out.
     */
    val counts: Boolean get() = end == null || done || end - start >= MIN_COUNTED_MS

    companion object {
        const val MIN_COUNTED_MS = 60_000L
    }
}

/**
 * What happened on one morning. [day] is the local date of the day it belongs to
 * (days start at 04:00, see [Days]). Times are epoch millis.
 */
@Serializable
data class Morning(
    val day: String,
    /** What the focus was on that morning: the label in Settings when the first pomodoro started. */
    val label: String? = null,
    val pomodoros: List<Pomodoro> = emptyList(),
    /** The habits ticked, by [Habit.id]. */
    val routine: Map<String, Tick> = emptyMap(),
    /** Start times of the pomodoros deleted from this day, so another device can't bring them back. */
    val deleted: List<Long> = emptyList(),
    /** Whether the day is skipped, so no habit is due on it, and when that last changed. */
    val skip: Tick? = null,
    /** What was once written about the day. No longer shown; kept as it came. */
    val journal: JsonObject? = null,
) {
    val skipped: Boolean get() = skip?.done == true

    /** Pomodoros that ended and count, stopped-early ones included. */
    val finished: Int get() = pomodoros.count { it.end != null && it.counts }

    /** The label [p] belongs to, falling back to the morning's legacy [label]. */
    fun pomodoroLabel(p: Pomodoro): String? = p.label?.takeIf(String::isNotBlank) ?: label?.takeIf(String::isNotBlank)

    /** Whether a pomodoro on [habit] ran its full length, for one that is done by that. */
    fun finished(habit: Habit): Boolean = habit.pomodoro && pomodoros.any { it.done && it.end != null && habit.isNamed(pomodoroLabel(it)) }

    fun done(habit: Habit): Boolean = routine[habit.id]?.done == true || finished(habit)

    /** Whole minutes of pomodoros on [habit]: those that count, for as long as they ran. */
    fun minutesOn(habit: Habit): Long =
        pomodoros.filter { it.end != null && it.counts && habit.isNamed(pomodoroLabel(it)) }.sumOf { it.end!! - it.start } / 60_000

    /** The morning without the pomodoros that started at [starts]. */
    fun delete(starts: Set<Long>): Morning =
        if (starts.isEmpty()) this
        else copy(pomodoros = pomodoros.filterNot { it.start in starts }, deleted = (deleted + starts).distinct().sorted())

    /** This morning, changed since it went to the server, which answered [kept]: still to send. */
    fun since(kept: Morning): Morning = copy(journal = kept.journal ?: journal)

    /** The morning with [id] ticked or unticked at [at]. */
    fun tick(id: String, done: Boolean, at: Long): Morning = copy(routine = routine + (id to Tick(done, at)))
}

/**
 * One habit on one day: ticked or not, and when that last changed, so the
 * later change wins when the phone and the web both changed it.
 */
@Serializable
data class Tick(val done: Boolean, val at: Long)
