package com.rudnam.morning.model

import java.time.LocalDate
import java.time.ZoneId

/** One row of the log: a morning as plain text. Empty strings mean nothing to show. */
data class LogRow(val date: LocalDate, val walk: String, val focus: String, val label: String?)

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
            rows += LogRow(d, walk(m, d == today, zone), focus(m, zone), label?.takeIf { it != lastLabel })
            if (label != null) lastLabel = label
            d = d.plusDays(1)
        }
        return rows.asReversed()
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
