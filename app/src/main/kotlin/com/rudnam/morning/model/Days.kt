package com.rudnam.morning.model

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Days run from 04:00 to 04:00, like RudRoutine: a pomodoro at 00:30 belongs to the day before. */
object Days {
    const val START_HOUR = 4L

    fun of(millis: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate =
        Instant.ofEpochMilli(millis).atZone(zone).minusHours(START_HOUR).toLocalDate()

    /** Index into the Su–Sa week (Sunday 0). */
    fun weekdayIndex(date: LocalDate): Int = date.dayOfWeek.value % 7

    /** Su–Sa, or 日–土. */
    val WEEKDAYS: List<String> get() = words.weekdays

    /** "Tu 15 Dec", or "12月15日(火)" */
    fun label(date: LocalDate): String = words.dayLabel(date)

    private val clock = DateTimeFormatter.ofPattern("H:mm")

    /** "5:08", in [zone]. */
    fun time(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(millis).atZone(zone).format(clock)

    /** "5:00" from minutes after midnight. */
    fun minutes(m: Int): String = "%d:%02d".format(m / 60, m % 60)
}
