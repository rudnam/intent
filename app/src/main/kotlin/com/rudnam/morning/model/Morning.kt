package com.rudnam.morning.model

import kotlinx.serialization.Serializable

/** One pomodoro: [done] when it ran its full length, unfinished when stopped early. Times are epoch millis. */
@Serializable
data class Pomodoro(val start: Long, val end: Long? = null, val done: Boolean = false) {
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
    val alarmAt: Long? = null,
    val dismissedAt: Long? = null,
    val walkStart: Long? = null,
    val walkEnd: Long? = null,
    val walkSkipped: Boolean = false,
    /** When the walk was last changed, so the newer of two devices' walks wins a sync. */
    val walkAt: Long = 0,
    /** What the focus was on that morning: the label in Settings when the first pomodoro started. */
    val label: String? = null,
    val pomodoros: List<Pomodoro> = emptyList(),
) {
    /** Pomodoros that ended and count, stopped-early ones included. */
    val finished: Int get() = pomodoros.count { it.end != null && it.counts }
}
