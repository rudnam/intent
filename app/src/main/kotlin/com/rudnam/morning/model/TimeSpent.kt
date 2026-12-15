package com.rudnam.morning.model

import java.time.LocalDate

/** Minutes of pomodoros per label, most first. Stopped pomodoros count for the time they ran. */
object TimeSpent {
    data class Total(val label: String?, val minutes: Long)

    /** Totals over the mornings from [from] on (all of them when null). */
    fun totals(mornings: List<Morning>, from: LocalDate? = null): List<Total> =
        mornings
            .filter { from == null || !LocalDate.parse(it.day).isBefore(from) }
            .groupBy { it.label?.takeIf(String::isNotBlank) }
            .map { (label, ms) -> Total(label, ms.sumOf { m -> m.pomodoros.sumOf { p -> p.end?.let { (it - p.start).coerceAtLeast(0) } ?: 0 } } / 60_000) }
            .filter { it.minutes > 0 }
            .sortedByDescending { it.minutes }

    /** "9 h 10", "45 min" */
    fun format(minutes: Long): String = if (minutes < 60) "$minutes min" else "${minutes / 60} h %02d".format(minutes % 60)
}
