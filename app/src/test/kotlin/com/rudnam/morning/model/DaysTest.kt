package com.rudnam.morning.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class DaysTest {
    private val zone = ZoneId.of("Asia/Tokyo")
    private fun at(day: Int, h: Int, m: Int = 0) = ZonedDateTime.of(2026, 12, day, h, m, 0, 0, zone)

    @Test fun dayStartsAtFour() {
        fun day(h: Int, m: Int) = Days.of(at(16, h, m).toInstant().toEpochMilli(), zone)
        assertEquals(LocalDate.of(2026, 12, 15), day(0, 30))
        assertEquals(LocalDate.of(2026, 12, 15), day(3, 59))
        assertEquals(LocalDate.of(2026, 12, 16), day(4, 0))
    }

    @Test fun labels() {
        assertEquals("Tu 15 Dec", Days.label(LocalDate.of(2026, 12, 15)))
        assertEquals("5:08", Days.time(at(15, 5, 8).toInstant().toEpochMilli(), zone))
    }
}
