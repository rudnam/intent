package com.rudnam.morning.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class HabitTest {
    private val min = 60_000L
    private fun full(label: String) = Pomodoro(0, 25 * min, true, label)
    private val tuesday = LocalDate.of(2026, 12, 29)
    private val monday = LocalDate.of(2026, 12, 28)

    @Test fun newHabitsGetDistinctIdsAndTrimmedNames() {
        val a = Habit.new("  Stretch ")
        val b = Habit.new("Stretch")
        assertEquals("Stretch", a.name)
        assertEquals(10, a.id.length)
        assertEquals(false, a.id == b.id)
    }

    @Test fun dueEveryDayOnWeekdaysOrSomeTimesAWeek() {
        val habits = listOf(Habit("a", "Anki"), Habit("s", "Strength", part = "day", days = listOf(2, 4, 6)), Habit("g", "Gym", times = 3))
        assertEquals(listOf(true, true, true), habits.map { it.isDueOn(tuesday) })
        assertEquals(listOf(true, false, true), habits.map { it.isDueOn(monday) })
        assertEquals(listOf(true, true, false), habits.map { it.isOwedOn(tuesday) })
    }

    @Test fun editingKeepsTheIdAndFormerNames() {
        val h = Habit("e", "Exam", part = "morning", days = listOf(1))
        val e = h.edited(" FE exam ", pomodoro = true, days = listOf(5, 1, 1), times = 0)
        assertEquals(Habit("e", "FE exam", part = "morning", days = listOf(1, 5), pomodoro = true, was = listOf("Exam")), e)
        assertEquals(listOf("FE exam"), e.edited("Exam", true, emptyList(), 0).was)
        assertEquals(h.copy(days = emptyList(), times = 3), h.edited("Exam", false, listOf(1), 3))
        assertEquals(emptyList<Int>(), h.edited("Exam", false, (0..6).toList(), 0).days)
    }

    @Test fun aFullPomodoroOnItDoesIt() {
        val h = Habit("e", "FE exam", pomodoro = true, was = listOf("Exam"))
        fun on(vararg p: Pomodoro) = Morning(tuesday.toString(), pomodoros = p.toList())
        assertEquals(true, on(full(" fe EXAM ")).done(h))
        assertEquals(true, on(full("Exam")).done(h))
        assertEquals(false, on(full("Reading")).done(h))
        // One stopped early, or still running, doesn't.
        assertEquals(false, on(Pomodoro(0, 24 * min, false, "Exam"), Pomodoro(30 * min, label = "Exam")).done(h))
        // One that is ticked isn't done by a pomodoro with its name; a tick counts either way.
        assertEquals(false, on(full("FE exam")).done(h.copy(pomodoro = false)))
        assertEquals(true, on().tick("e", true, 1).done(h))
        // Deleting the pomodoro takes it back.
        assertEquals(false, on(full("Exam")).delete(setOf(0)).done(h))
    }

    @Test fun aSkippedDayAsksForNothingButWhatWasDoneCounts() {
        val today = LocalDate.of(2026, 12, 30) // a Wednesday
        val skip = Tick(true, 1)
        val anki = Habit("a", "Anki")
        val mornings = listOf(Morning("2026-12-27", skip = skip).tick("a", true, 1), Morning("2026-12-28", skip = skip), Morning("2026-12-31", skip = skip))
        val days = HabitDays(today, mornings)
        assertEquals(listOf(Mark.Done, Mark.Off, Mark.Open, Mark.Open, Mark.Off, Mark.Later, Mark.Later), days.marks(anki))
        val h = History.of(anki, mornings, today)
        assertEquals(1 to 29, h.n to h.of)
        assertEquals(listOf(true, true, false), h.weeks.last().skipped.take(3))
        assertEquals(Mark.Open, HabitDays(today, listOf(mornings[1].copy(skip = Tick(false, 2)))).mark(anki, LocalDate.of(2026, 12, 28)))
    }

    @Test fun marksAndHistory() {
        val today = LocalDate.of(2026, 12, 30) // a Wednesday
        fun ticked(day: String, vararg ids: String) = ids.fold(Morning(day)) { m, id -> m.tick(id, true, 1) }
        val mornings = listOf(ticked("2026-11-01", "a"), ticked("2026-12-28", "a", "g"), ticked("2026-12-29", "g"), ticked("2026-12-30", "g"))
        val anki = Habit("a", "Anki")
        val gym = Habit("g", "Gym", times = 3)
        val days = HabitDays(today, mornings)
        assertEquals(listOf(Mark.Open, Mark.Done, Mark.Open, Mark.Open, Mark.Later, Mark.Later, Mark.Later), days.marks(anki))
        assertEquals(listOf(Mark.Off, Mark.Done, Mark.Done, Mark.Done, Mark.Off, Mark.Off, Mark.Off), days.marks(gym))
        assertEquals(false to true, days.settled(anki) to HabitDays(today.plusDays(1), mornings).settled(gym))

        val a = History.of(anki, mornings, today)
        assertEquals(12, a.weeks.size)
        assertEquals(LocalDate.of(2026, 10, 11), a.weeks[0].days[0])
        assertEquals(listOf(1, 30, 1, 1, 1), listOf(a.n, a.of, a.recent, a.before, a.thisWeek))
        val g = History.of(gym, mornings, today)
        assertEquals(listOf(1, 12, 3), listOf(g.n, g.of, g.thisWeek))
    }

    @Test fun aDaysShareCountsWhatWasDueOrDoneAnyway() {
        val habits = listOf(Habit("a", "Anki"), Habit("g", "Gym", times = 3), Habit("m", "Guitar", days = listOf(1)))
        fun share(day: LocalDate, vararg ids: String) =
            HabitDays(tuesday, listOf(ids.fold(Morning(day.toString())) { m, id -> m.tick(id, true, 1) })).share(habits, day)
        // A Tuesday: Guitar isn't due, and Gym never is.
        assertEquals(0 to 1, share(tuesday))
        assertEquals(1 to 2, share(tuesday, "g"))
        assertEquals(3 to 3, share(tuesday, "a", "g", "m"))
        assertEquals(1 to 2, share(monday, "a"))
        assertEquals(monday, HabitDays(tuesday, listOf(Morning("2026-12-29"), Morning("2026-12-28"))).first)
        assertEquals(tuesday, HabitDays(tuesday, emptyList()).first)
    }

    @Test fun minutesOnAHabitFollowItsNamesAndTheDaysLabel() {
        val exam = Habit("e", "FE exam", was = listOf("Exam"))
        // One stopped at 10 minutes counts; another label, a 30-second slip and the running one don't.
        val m = Morning(
            tuesday.toString(), label = "exam",
            pomodoros = listOf(
                Pomodoro(0, 25 * min, true), Pomodoro(30 * min, 40 * min, label = "FE exam"), Pomodoro(50 * min, 75 * min, true, "Japanese"),
                Pomodoro(80 * min, 80 * min + 30_000), Pomodoro(90 * min),
            ),
        )
        assertEquals(35L, m.minutesOn(exam))
        assertEquals(35L, History.of(exam, listOf(m), tuesday).minutes)
    }

    @Test fun minutesReadAsHoursAndMinutes() {
        assertEquals("45 min", En.minutesLong(45))
        assertEquals("9 h 05", En.minutesLong(545))
    }
}
