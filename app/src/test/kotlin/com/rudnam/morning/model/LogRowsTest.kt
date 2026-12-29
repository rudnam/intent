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

    @Test fun rowsRunNewestFirstWithBlanksForEmptyDays() {
        val mornings = listOf(
            Morning("2026-12-12", label = "Full Stack Open", pomodoros = pomos(12, 5 to 36, 6 to 6)),
            Morning("2026-12-14", label = "Full Stack Open", pomodoros = pomos(14, 5 to 20)),
            Morning("2026-12-15", label = "CS50 AI", pomodoros = pomos(15, 5 to 40)),
        )
        val rows = LogRows.build(mornings, LocalDate.of(2026, 12, 15), zone)
        assertEquals(listOf("2026-12-15", "2026-12-14", "2026-12-13", "2026-12-12"), rows.map { it.date.toString() })

        assertEquals("Focus 5:40–6:05 · 1", rows[0].focus)
        assertEquals("CS50 AI", rows[0].label)

        assertEquals("Full Stack Open", rows[1].label) // shown again, though the morning before it had it too

        assertEquals("", rows[2].focus)

        assertEquals("Focus 5:36–6:31 · 2", rows[3].focus)
        assertEquals("Full Stack Open", rows[3].label)
    }

    @Test fun aMorningWithOnlyTicksHasNoFocus() {
        val ticked = Morning("2026-12-15").tick("a", true, t(15, 5, 10))
        val rows = LogRows.build(listOf(ticked), LocalDate.of(2026, 12, 15), zone)
        assertEquals("", rows[0].focus)
        assertEquals(emptyList<Span>(), rows[0].spans)
    }

    @Test fun aStoppedPomodoroShowsAsAnyOtherJustShorter() {
        val stopped = Pomodoro(t(15, 5, 0), t(15, 5, 10), done = false)
        val rows = LogRows.build(listOf(Morning("2026-12-15", pomodoros = listOf(stopped))), LocalDate.of(2026, 12, 15), zone)
        assertEquals(words.focusSpan("5:00", "5:10", 1), rows[0].focus)
        assertEquals(listOf(Span(300, 310)), rows[0].spans)
    }

    @Test fun aStopWithinAMinuteIsLeftOut() {
        val slip = Pomodoro(t(15, 5, 0), t(15, 5, 0) + 30_000, done = false)
        val rows = LogRows.build(listOf(Morning("2026-12-15", pomodoros = listOf(slip))), LocalDate.of(2026, 12, 15), zone)
        assertEquals("", rows[0].focus)
        assertEquals(emptyList<Span>(), rows[0].spans)
    }

    @Test fun adaptiveWindowFitsMorningAfternoonMixedAndPostMidnight() {
        assertEquals(LogRows.DEFAULT_WINDOW, LogRows.window(emptyList()))
        assertEquals(LogRows.DEFAULT_WINDOW, LogRows.window(listOf(Span(5 * 60 + 10, 5 * 60 + 35))))
        assertEquals(
            TimelineWindow(14 * 60, 17 * 60, listOf("14:00", "15:00", "16:00", "17:00")),
            LogRows.window(listOf(Span(14 * 60 + 10, 14 * 60 + 35), Span(16 * 60, 16 * 60 + 25))),
        )
        assertEquals(
            TimelineWindow(5 * 60, 23 * 60, listOf("5:00", "11:00", "17:00", "23:00")),
            LogRows.window(listOf(Span(5 * 60 + 30, 5 * 60 + 55), Span(21 * 60, 21 * 60 + 25))),
        )
        assertEquals(
            TimelineWindow(24 * 60, 27 * 60, listOf("0:00", "1:00", "2:00", "3:00")),
            LogRows.window(listOf(Span(24 * 60 + 30, 24 * 60 + 55))),
        )
    }

    @Test fun spansHandleFourAmCrossing() {
        val crossing = Pomodoro(t(16, 3, 50), t(16, 4, 15), done = true)
        val rows = LogRows.build(listOf(Morning("2026-12-15", pomodoros = listOf(crossing))), LocalDate.of(2026, 12, 15), zone)
        assertEquals(listOf(Span(27 * 60 + 50, 28 * 60)), rows[0].spans)
    }

    @Test fun noMorningsNoRows() = assertEquals(0, LogRows.build(emptyList(), LocalDate.of(2026, 12, 15), zone).size)
}

class RoutineTest {
    private val items = listOf(RoutineItem("a", "Stretch"), RoutineItem("b", "Shower"))

    @Test fun allDoneOnlyWhenEveryItemIsTicked() {
        val m = Morning("2026-12-15").tick("a", true, 1)
        assertEquals(false, m.allDone(items))
        assertEquals(true, m.tick("b", true, 2).allDone(items))
        assertEquals(false, m.tick("b", true, 2).tick("a", false, 3).allDone(items))
        assertEquals(false, Morning("2026-12-15").allDone(emptyList()))
    }

    @Test fun newItemsGetDistinctIdsAndTrimmedNames() {
        val a = RoutineItem.new("  Stretch ")
        val b = RoutineItem.new("Stretch")
        assertEquals("Stretch", a.name)
        assertEquals(10, a.id.length)
        assertEquals(false, a.id == b.id)
    }

    @Test fun isDueOnRespectsWeekdayCadence() {
        val tuesday = LocalDate.of(2026, 12, 29) // Tue = 2
        val monday = LocalDate.of(2026, 12, 28) // Mon = 1
        val item = RoutineItem("s", "Strength", part = "day", days = listOf(2, 4, 6))
        assertEquals(true, item.isDueOn(tuesday))
        assertEquals(false, item.isDueOn(monday))
        assertEquals("day", item.partOrMorning)
        assertEquals(true, RoutineItem("m", "Stretch").isDueOn(monday))
    }

    @Test fun logRowsIncludeDistinctLabelsAndMood() {
        val zone = ZoneId.of("Asia/Tokyo")
        val s1 = ZonedDateTime.of(2026, 12, 29, 7, 0, 0, 0, zone).toInstant().toEpochMilli()
        val s2 = ZonedDateTime.of(2026, 12, 29, 14, 0, 0, 0, zone).toInstant().toEpochMilli()
        val m = Morning(
            "2026-12-29",
            label = "Intent app",
            pomodoros = listOf(
                Pomodoro(s1, s1 + 25 * 60_000, done = true, label = "Intent app"),
                Pomodoro(s2, s2 + 25 * 60_000, done = true, label = "Japanese study"),
            ),
            journal = Journal(text = "Good day", mood = 4, at = s2),
        )
        val rows = LogRows.build(listOf(m), LocalDate.of(2026, 12, 29), zone)
        assertEquals("Intent app · Japanese study", rows[0].label)
        assertEquals(4, rows[0].mood)
    }
}
