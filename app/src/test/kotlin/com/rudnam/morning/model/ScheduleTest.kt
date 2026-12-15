package com.rudnam.morning.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class ScheduleTest {
    private val zone = ZoneId.of("Asia/Tokyo")
    // Tue 15 Dec 2026
    private fun at(day: Int, h: Int, m: Int = 0) = ZonedDateTime.of(2026, 12, day, h, m, 0, 0, zone)

    @Test fun ringsLaterToday() = assertEquals(at(15, 5), Schedule.next(Settings(), at(15, 4, 30)))

    @Test fun afterTheAlarmItIsTomorrows() = assertEquals(at(16, 5), Schedule.next(Settings(), at(15, 5)))

    @Test fun skipsDaysThatAreOff() {
        // Wednesday (index 3) off
        val s = Settings(alarms = List(7) { if (it == 3) null else 6 * 60 + 30 })
        assertEquals(at(17, 6, 30), Schedule.next(s, at(15, 7)))
    }

    @Test fun noAlarmWhenEveryDayIsOff() = assertNull(Schedule.next(Settings(alarms = List(7) { null }), at(15, 7)))

    @Test fun onlyOneDayOnRingsNextWeek() {
        val s = Settings(alarms = List(7) { if (it == 2) 300 else null }) // Tuesdays only
        assertEquals(at(22, 5), Schedule.next(s, at(15, 6)))
    }

    @Test fun skipNextSkipsOneDayOnly() {
        val s = Schedule.skipNext(Settings(), at(15, 6), skip = true)
        assertEquals("2026-12-16", s.skip)
        assertEquals(at(17, 5), Schedule.next(s, at(15, 6)))
        assertEquals(null, Schedule.skipNext(s, at(15, 6), skip = false).skip)
    }

    @Test fun aSkipInThePastDoesNothing() {
        val s = Settings(skip = "2026-12-14")
        assertEquals(at(16, 5), Schedule.next(s, at(15, 6)))
    }

    @Test fun dayStartsAtFour() {
        fun day(h: Int, m: Int) = Days.of(at(16, h, m).toInstant().toEpochMilli(), zone)
        assertEquals(LocalDate.of(2026, 12, 15), day(0, 30))
        assertEquals(LocalDate.of(2026, 12, 15), day(3, 59))
        assertEquals(LocalDate.of(2026, 12, 16), day(4, 0))
    }

    @Test fun labels() {
        assertEquals("Tu 15 Dec", Days.label(LocalDate.of(2026, 12, 15)))
        assertEquals("5:08", Days.time(at(15, 5, 8).toInstant().toEpochMilli(), zone))
        assertEquals("21:45", Days.minutes(21 * 60 + 45))
    }
}
