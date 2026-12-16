package com.rudnam.morning.model

import java.time.LocalDate

/** Minutes of finished pomodoros per label, most first. */
object TimeSpent {
    data class Total(val label: String?, val minutes: Long)

    /** Totals over the mornings from [from] on (all of them when null). */
    fun totals(mornings: List<Morning>, from: LocalDate? = null): List<Total> =
        mornings
            .filter { from == null || !LocalDate.parse(it.day).isBefore(from) }
            .groupBy { it.label?.takeIf(String::isNotBlank) }
            .map { (label, ms) -> Total(label, ms.sumOf { m -> m.pomodoros.filter { it.done }.sumOf { p -> p.end?.let { (it - p.start).coerceAtLeast(0) } ?: 0 } } / 60_000) }
            .filter { it.minutes > 0 }
            .sortedByDescending { it.minutes }

    /** "9 h 10", "45 min" (or "9時間10分", "45分") */
    fun format(minutes: Long): String = words.minutesLong(minutes)
}
