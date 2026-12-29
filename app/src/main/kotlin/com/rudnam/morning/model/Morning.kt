package com.rudnam.morning.model

import kotlinx.serialization.Serializable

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
    /** The routine's ticks, by [RoutineItem.id]. */
    val routine: Map<String, Tick> = emptyMap(),
    /** Start times of the pomodoros deleted from this day, so another device can't bring them back. */
    val deleted: List<Long> = emptyList(),
    /** What was written about the day, if anything ever was. */
    val journal: Journal? = null,
) {
    /** Pomodoros that ended and count, stopped-early ones included. */
    val finished: Int get() = pomodoros.count { it.end != null && it.counts }

    /** The label [p] belongs to, falling back to the morning's legacy [label]. */
    fun pomodoroLabel(p: Pomodoro): String? = p.label?.takeIf(String::isNotBlank) ?: label?.takeIf(String::isNotBlank)

    fun done(item: RoutineItem): Boolean = routine[item.id]?.done == true

    /** Whether every item of [items] is ticked; false for an empty routine. */
    fun allDone(items: List<RoutineItem>): Boolean = items.isNotEmpty() && items.all(::done)

    /** The morning without the pomodoros that started at [starts]. */
    fun delete(starts: Set<Long>): Morning =
        if (starts.isEmpty()) this
        else copy(pomodoros = pomodoros.filterNot { it.start in starts }, deleted = (deleted + starts).distinct().sorted())

    /** The morning with its journal entry changed at [now]; the same when nothing did. */
    fun write(text: String, mood: Int, now: Long): Morning =
        if (text == journal?.text.orEmpty() && mood == (journal?.mood ?: 0)) this
        else copy(journal = Journal.edit(journal, text, mood, now))

    /** This morning, changed since [sent] went to the server, which answered [kept]: still to send, but from there. */
    fun since(sent: Morning, kept: Morning): Morning {
        val theirs = kept.journal ?: return this
        return when {
            journal == sent.journal -> copy(journal = theirs)
            journal == null || sent.journal == null -> this
            else -> copy(journal = journal.onto(theirs, sent.journal))
        }
    }

    /** The morning with [id] ticked or unticked at [at]. */
    fun tick(id: String, done: Boolean, at: Long): Morning = copy(routine = routine + (id to Tick(done, at)))
}

/**
 * One routine item on one morning: ticked or not, and when that last changed, so the
 * later change wins when the phone and the web both changed it.
 */
@Serializable
data class Tick(val done: Boolean, val at: Long)

/**
 * One thing on the routine checklist. [id] never changes, so renaming keeps its ticks.
 * [part] is optional ("morning", "day", "evening"); [days] is optional weekdays (0=Sun..6=Sat), empty = every day.
 */
@Serializable
data class RoutineItem(
    val id: String,
    val name: String,
    val part: String? = null,
    val days: List<Int> = emptyList(),
) {
    /** Whether this item is scheduled on [date] (empty [days] means every day). */
    fun isDueOn(date: java.time.LocalDate): Boolean {
        if (days.isEmpty()) return true
        return (date.dayOfWeek.value % 7) in days
    }

    /** Normalized part of day, defaulting to "morning". */
    val partOrMorning: String get() = part?.takeIf { it in PARTS } ?: "morning"

    companion object {
        val PARTS = listOf("morning", "day", "evening")
        private val chars = "abcdefghijklmnopqrstuvwxyz0123456789"

        /** A new item with a random id, so two devices adding items offline can't collide. */
        fun new(name: String, random: java.util.Random = java.security.SecureRandom()) =
            RoutineItem(String(CharArray(10) { chars[random.nextInt(chars.length)] }), name.trim())
    }
}
