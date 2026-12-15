package com.rudnam.morning.model

import java.time.LocalDate
import java.time.ZoneId

/** A stretch of a morning's timeline, in minutes after midnight. */
data class Span(val from: Int, val to: Int, val kind: Kind) {
    enum class Kind { Walk, Pomodoro, Stopped }
}

/** One row of the log: a morning as plain text and a timeline. Empty strings mean nothing to show. */
data class LogRow(val date: LocalDate, val walk: String, val focus: String, val label: String?, val spans: List<Span> = emptyList())

object LogRows {
    /**
     * Every day from the first morning on record to [today], newest first. A day with
     * nothing in it shows a dash. The focus label shows only where it changed.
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
            rows += LogRow(d, walk(m, d == today, zone), focus(m, zone), label?.takeIf { it != lastLabel }, spans(m, zone))
            if (label != null) lastLabel = label
            d = d.plusDays(1)
        }
        return rows.asReversed()
    }

    fun spans(m: Morning?, zone: ZoneId): List<Span> {
        if (m == null) return emptyList()
        fun min(t: Long) = java.time.Instant.ofEpochMilli(t).atZone(zone).let { z -> z.hour * 60 + z.minute + if (z.hour < Days.START_HOUR) 24 * 60 else 0 }
        val out = ArrayList<Span>()
        if (m.walkStart != null && m.walkEnd != null) out += Span(min(m.walkStart), min(m.walkEnd), Span.Kind.Walk)
        for (p in m.pomodoros) if (p.end != null) out += Span(min(p.start), min(p.end), if (p.done) Span.Kind.Pomodoro else Span.Kind.Stopped)
        return out
    }

    fun walk(m: Morning?, today: Boolean, zone: ZoneId): String = when {
        m == null -> "—"
        m.walkSkipped -> "No walk"
        m.walkStart != null -> "Walk ${Days.time(m.walkStart, zone)}–${m.walkEnd?.let { Days.time(it, zone) } ?: if (today) "…" else "?"}"
        m.pomodoros.isEmpty() -> "—"
        else -> ""
    }

    fun focus(m: Morning?, zone: ZoneId): String {
        val p = m?.pomodoros.orEmpty()
        if (p.isEmpty()) return ""
        val end = p.last().end?.let { Days.time(it, zone) } ?: "…"
        val count = if (m!!.finished == 0) "not finished" else m.finished.toString()
        return "Focus ${Days.time(p.first().start, zone)}–$end · $count"
    }
}
