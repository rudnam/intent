package com.rudnam.morning.model

import java.time.LocalDate
import java.time.ZoneId

/** A finished pomodoro on a morning's timeline, in minutes after midnight. */
data class Span(val from: Int, val to: Int)

/** One row of the log: a morning as plain text and a timeline. An empty [focus] means nothing to show. */
data class LogRow(val date: LocalDate, val focus: String, val label: String?, val spans: List<Span> = emptyList())

object LogRows {
    /**
     * Every day from the first morning on record to [today], newest first. A day with
     * no focus shows a dash. The focus label shows only where it changed.
     */
    fun build(mornings: List<Morning>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<LogRow> {
        val byDay = mornings.associateBy { LocalDate.parse(it.day) }
        val first = byDay.keys.minOrNull() ?: return emptyList()
        val rows = ArrayList<LogRow>()
        var lastLabel: String? = null
        var d = first
        while (!d.isAfter(today)) {
            val m = byDay[d]
            val label = m?.label?.takeIf { it.isNotBlank() && m.pomodoros.isNotEmpty() }
            rows += LogRow(d, focus(m, zone), label?.takeIf { it != lastLabel }, spans(m, zone))
            if (label != null) lastLabel = label
            d = d.plusDays(1)
        }
        return rows.asReversed()
    }

    fun spans(m: Morning?, zone: ZoneId): List<Span> {
        if (m == null) return emptyList()
        fun min(t: Long) = java.time.Instant.ofEpochMilli(t).atZone(zone).let { z -> z.hour * 60 + z.minute + if (z.hour < Days.START_HOUR) 24 * 60 else 0 }
        return m.pomodoros.filter { it.end != null && it.counts }.map { Span(min(it.start), min(it.end!!)) }
    }

    fun focus(m: Morning?, zone: ZoneId): String {
        val p = m?.pomodoros.orEmpty().filter { it.counts }
        if (p.isEmpty()) return ""
        val end = p.last().end?.let { Days.time(it, zone) } ?: "…"
        return words.focusSpan(Days.time(p.first().start, zone), end, p.count { it.end != null })
    }
}
