package com.rudnam.morning.model

import java.time.LocalDate

/** Minutes of pomodoros per label (those that [Pomodoro.counts], as long as they ran), most first. */
object TimeSpent {
    data class Total(val label: String?, val minutes: Long)

    /** Totals over the mornings from [from] on (all of them when null). */
    fun totals(mornings: List<Morning>, from: LocalDate? = null): List<Total> {
        val by = LinkedHashMap<String?, Long>()
        for (m in mornings) {
            if (from != null && LocalDate.parse(m.day).isBefore(from)) continue
            for (p in m.pomodoros) {
                if (p.end == null || !p.counts) continue
                val ms = (p.end - p.start).coerceAtLeast(0)
                val key = m.pomodoroLabel(p)
                by[key] = (by[key] ?: 0L) + ms
            }
        }
        return by.entries
            .map { (label, ms) -> Total(label, ms / 60_000) }
            .filter { it.minutes > 0 }
            .sortedByDescending { it.minutes }
    }

    /** "9 h 10", "45 min" (or "9時間10分", "45分") */
    fun format(minutes: Long): String = words.minutesLong(minutes)
}
