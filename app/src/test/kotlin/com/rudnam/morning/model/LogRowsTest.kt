package com.rudnam.morning.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import com.rudnam.morning.model.words

class LogRowsTest {
    private val zone = ZoneId.of("Asia/Tokyo")
    private fun t(day: Int, h: Int, m: Int) = ZonedDateTime.of(2026, 12, day, h, m, 0, 0, zone).toInstant().toEpochMilli()
    private fun pomos(day: Int, vararg starts: Pair<Int, Int>, done: Boolean = true) =
        starts.map { (h, m) -> Pomodoro(t(day, h, m), t(day, h, m) + 25 * 60_000, done) }

    @Test fun rowsRunNewestFirstWithDashesForEmptyDays() {
        val mornings = listOf(
            Morning("2026-12-12", walkStart = t(12, 5, 8), walkEnd = t(12, 5, 31), label = "Full Stack Open", pomodoros = pomos(12, 5 to 36, 6 to 6)),
            Morning("2026-12-14", walkSkipped = true, label = "Full Stack Open", pomodoros = pomos(14, 5 to 20)),
            Morning("2026-12-15", walkStart = t(15, 5, 4), label = "CS50 AI", pomodoros = pomos(15, 5 to 40)),
        )
        val rows = LogRows.build(mornings, LocalDate.of(2026, 12, 15), zone)
        assertEquals(listOf("2026-12-15", "2026-12-14", "2026-12-13", "2026-12-12"), rows.map { it.date.toString() })

        assertEquals("Walk 5:04–…", rows[0].walk)
        assertEquals("Focus 5:40–6:05 · 1", rows[0].focus)
        assertEquals("CS50 AI", rows[0].label)

        assertEquals("No walk", rows[1].walk)
        assertEquals(null, rows[1].label) // same label as the morning before it

        assertEquals("—", rows[2].walk)
        assertEquals("", rows[2].focus)

        assertEquals("Walk 5:08–5:31", rows[3].walk)
        assertEquals("Focus 5:36–6:31 · 2", rows[3].focus)
        assertEquals("Full Stack Open", rows[3].label)
    }

    @Test fun anUnendedWalkOnAPastDayShowsAQuestionMark() {
        val rows = LogRows.build(listOf(Morning("2026-12-14", walkStart = t(14, 5, 10))), LocalDate.of(2026, 12, 15), zone)
        assertEquals("Walk 5:10–?", rows[1].walk)
    }

    @Test fun focusWithoutAWalkLeavesTheWalkLineOut() {
        val rows = LogRows.build(listOf(Morning("2026-12-15", pomodoros = pomos(15, 5 to 0))), LocalDate.of(2026, 12, 15), zone)
        assertEquals("", rows[0].walk)
    }

    @Test fun aStoppedPomodoroShowsAsAnyOtherJustShorter() {
        val stopped = Pomodoro(t(15, 5, 0), t(15, 5, 10), done = false)
        val rows = LogRows.build(listOf(Morning("2026-12-15", pomodoros = listOf(stopped))), LocalDate.of(2026, 12, 15), zone)
        assertEquals(words.focusSpan("5:00", "5:10", 1), rows[0].focus)
        assertEquals(listOf(Span(300, 310, Span.Kind.Pomodoro)), rows[0].spans)
    }

    @Test fun aStopWithinAMinuteIsLeftOut() {
        val slip = Pomodoro(t(15, 5, 0), t(15, 5, 0) + 30_000, done = false)
        val rows = LogRows.build(listOf(Morning("2026-12-15", pomodoros = listOf(slip))), LocalDate.of(2026, 12, 15), zone)
        assertEquals("", rows[0].focus)
        assertEquals(emptyList<Span>(), rows[0].spans)
    }

    @Test fun noMorningsNoRows() = assertEquals(0, LogRows.build(emptyList(), LocalDate.of(2026, 12, 15), zone).size)
}
