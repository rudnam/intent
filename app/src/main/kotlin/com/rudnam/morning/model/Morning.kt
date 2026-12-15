package com.rudnam.morning.model

import kotlinx.serialization.Serializable

/** One pomodoro: [done] when it ran its full length, unfinished when stopped early. Times are epoch millis. */
@Serializable
data class Pomodoro(val start: Long, val end: Long? = null, val done: Boolean = false)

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
    val finished: Int get() = pomodoros.count { it.done }
}
