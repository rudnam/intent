package com.rudnam.morning.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class TimeSpentTest {
    private val m = 60_000L
    private fun p(start: Long, minutes: Long, done: Boolean = true) = Pomodoro(start, start + minutes * m, done)

    @Test fun totalsPerLabelMostFirst() {
        val mornings = listOf(
            Morning("2026-11-30", label = "CS50x", pomodoros = listOf(p(0, 25))),
            Morning("2026-12-01", label = "Full Stack Open", pomodoros = listOf(p(0, 25), p(30 * m, 10, done = false))),
            Morning("2026-12-02", label = "Full Stack Open", pomodoros = listOf(p(0, 25), Pomodoro(60 * m), Pomodoro(90 * m, 90 * m + 30_000))),
        )
        // The pomodoro stopped at 10 minutes counts; the 30-second slip and the running one don't.
        assertEquals(listOf(TimeSpent.Total("Full Stack Open", 60), TimeSpent.Total("CS50x", 25)), TimeSpent.totals(mornings))
        assertEquals(listOf(TimeSpent.Total("Full Stack Open", 60)), TimeSpent.totals(mornings, LocalDate.of(2026, 12, 1)))
    }

    @Test fun format() {
        assertEquals("45 min", TimeSpent.format(45))
        assertEquals("9 h 05", TimeSpent.format(545))
    }

    @Test fun totalsSplitPerPomodoroLabelWithDayFallback() {
        val mornings = listOf(
            Morning(
                "2026-12-29",
                label = "Intent app",
                pomodoros = listOf(
                    Pomodoro(0, 25 * m, done = true, label = "Intent app"),
                    Pomodoro(30 * m, 55 * m, done = true), // fallback to day label
                    Pomodoro(60 * m, 85 * m, done = true, label = "Japanese study"),
                ),
            ),
        )
        assertEquals(
            listOf(TimeSpent.Total("Intent app", 50), TimeSpent.Total("Japanese study", 25)),
            TimeSpent.totals(mornings),
        )
    }
}
