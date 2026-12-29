package com.rudnam.morning.model

import java.time.LocalDate
import java.time.ZoneId

/** A finished pomodoro on a morning's timeline, in minutes after midnight. */
data class Span(val from: Int, val to: Int)

/** The visible time range and 4 axis labels for a group of timeline rows. */
data class TimelineWindow(val from: Int, val to: Int, val ticks: List<String>)

/** One row of the log: a morning as plain text and a timeline. An empty [focus] means nothing to show. */
data class LogRow(val date: LocalDate, val focus: String, val label: String?, val spans: List<Span> = emptyList(), val mood: Int? = null)

object LogRows {
    /**
     * Every day from the first morning on record to [today], newest first. A day with
     * no focus shows a dash. Every day with pomodoros shows what they were on.
     */
    fun build(mornings: List<Morning>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<LogRow> {
        val byDay = mornings.associateBy { LocalDate.parse(it.day) }
        val first = byDay.keys.minOrNull() ?: return emptyList()
        val rows = ArrayList<LogRow>()
        var d = first
        while (!d.isAfter(today)) {
            val m = byDay[d]
            val counted = m?.pomodoros.orEmpty().filter { it.counts }
            val distinct = counted.mapNotNull { m?.pomodoroLabel(it) }.distinct()
            val label = when {
                distinct.isNotEmpty() -> distinct.joinToString(" · ")
                else -> m?.label?.takeIf { it.isNotBlank() && m.pomodoros.isNotEmpty() }
            }
            val mood = m?.journal?.mood?.takeIf { it in 1..5 }
            rows += LogRow(d, focus(m, zone), label, spans(m, zone), mood)
            d = d.plusDays(1)
        }
        return rows.asReversed()
    }

    private val DAY_FROM = Days.START_HOUR.toInt() * 60
    private val DAY_TO = DAY_FROM + 24 * 60
    private const val DEFAULT_FROM = 5 * 60
    private const val DEFAULT_TO = 7 * 60 + 30
    val DEFAULT_WINDOW = TimelineWindow(DEFAULT_FROM, DEFAULT_TO, listOf("5:00", "6:00", "7:00", "7:30"))

    fun window(spans: List<Span>): TimelineWindow {
        if (spans.isEmpty()) return DEFAULT_WINDOW
        val minStart = spans.minOf { it.from }
        val maxEnd = spans.maxOf { it.to }
        if (minStart >= DEFAULT_FROM && maxEnd <= DEFAULT_TO) return DEFAULT_WINDOW

        var from = maxOf(DAY_FROM, (minStart / 60) * 60)
        var to = minOf(DAY_TO, ((maxEnd + 59) / 60) * 60)
        var span = maxOf(180, to - from)
        span = minOf(24 * 60, ((span + 179) / 180) * 180)
        to = minOf(DAY_TO, from + span)
        from = maxOf(DAY_FROM, to - span)

        val step = (to - from) / 3
        val ticks = (0..3).map { i ->
            val m = from + i * step
            "%d:%02d".format((m / 60) % 24, m % 60)
        }
        return TimelineWindow(from, to, ticks)
    }

    fun spans(m: Morning?, zone: ZoneId): List<Span> {
        if (m == null) return emptyList()
        fun min(t: Long) = java.time.Instant.ofEpochMilli(t).atZone(zone).let { z -> z.hour * 60 + z.minute + if (z.hour < Days.START_HOUR) 24 * 60 else 0 }
        return m.pomodoros.filter { it.end != null && it.counts }.mapNotNull {
            val from = min(it.start)
            val toRaw = min(it.end!!)
            val to = minOf(DAY_TO, if (toRaw < from && it.end > it.start) toRaw + 24 * 60 else toRaw)
            if (to > from) Span(from, to) else null
        }
    }

    fun focus(m: Morning?, zone: ZoneId): String {
        val p = m?.pomodoros.orEmpty().filter { it.counts }
        if (p.isEmpty()) return ""
        val end = p.last().end?.let { Days.time(it, zone) } ?: "…"
        return words.focusSpan(Days.time(p.first().start, zone), end, p.count { it.end != null })
    }
}
