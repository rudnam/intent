package com.rudnam.morning.model

import kotlinx.serialization.Serializable
import java.time.ZonedDateTime

@Serializable
data class Settings(
    /** The alarm for each weekday, Su to Sa, in minutes after midnight; null when that day is off. */
    val alarms: List<Int?> = List(7) { 5 * 60 },
    /** What the focus is on, e.g. "Full Stack Open". */
    val label: String = "",
    val focusMinutes: Int = 25,
    val breakMinutes: Int = 5,
    /** The morning checklist, in order. */
    val routine: List<RoutineItem> = emptyList(),
    /** When the label, the pomodoro length or the routine last changed: these sync with the web, newest wins. */
    val updatedAt: Long = 0,
    /** The date (yyyy-MM-dd) whose alarm is skipped once, or null. */
    val skip: String? = null,
    /** What the alarm rings with: one of [AlarmSound.ALL]. */
    val alarmSound: String = AlarmSound.PHONE,
    /** When the alarms, the skip or the sound last changed, here or on the web: they sync too, newest wins. */
    val alarmsAt: Long = 0,
    /** The versionCode "Later" was chosen for: its update isn't offered again, a newer one is. */
    val updateLater: Int = 0,
)

/** The alarm's sounds: the phone's own alarm sound, or one of Intent's (sounds/make.py), which the web plays too. */
object AlarmSound {
    const val PHONE = "phone"
    val ALL = listOf(PHONE, "marimba", "bell", "pulse")

    /** A sound from the server, or the phone's own for one this version doesn't know. */
    fun of(name: String?): String = name?.takeIf { it in ALL } ?: PHONE
}

object Schedule {
    /** When the alarm rings next, strictly after [now]; null when every day is off. */
    fun next(s: Settings, now: ZonedDateTime): ZonedDateTime? {
        for (i in 0L..7L) {
            val date = now.toLocalDate().plusDays(i)
            val m = s.alarms[Days.weekdayIndex(date)] ?: continue
            if (s.skip == date.toString()) continue
            val at = date.atTime(m / 60, m % 60).atZone(now.zone)
            if (at.isAfter(now)) return at
        }
        return null
    }

    /** The settings with the next alarm skipped, or with the skip undone. */
    fun skipNext(s: Settings, now: ZonedDateTime, skip: Boolean): Settings =
        if (!skip) s.copy(skip = null)
        else next(s.copy(skip = null), now)?.let { s.copy(skip = it.toLocalDate().toString()) } ?: s
}
