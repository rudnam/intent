package com.rudnam.morning.model

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * One habit (an item of the routine, in the API). [id] never changes, so renaming keeps its
 * ticks. It is due every day, on [days] (weekdays, 0=Sun..6=Sat), or [times] a week (1 to 6)
 * on any days.
 */
@Serializable
data class Habit(
    val id: String,
    val name: String,
    /** From before habits: kept, not shown. */
    val part: String? = null,
    val days: List<Int> = emptyList(),
    val times: Int = 0,
    /** Done by finishing a pomodoro on it, rather than by ticking it. */
    val pomodoro: Boolean = false,
    /** Former names, which older pomodoros carry. */
    val was: List<String> = emptyList(),
) {
    /** Whether it belongs on [date]'s list: one that is a number of times a week always does. */
    fun isDueOn(date: LocalDate): Boolean = times > 0 || days.isEmpty() || date.dayOfWeek.value % 7 in days

    /** Whether not doing it on [date] is a miss: never for one that is a number of times a week. */
    fun isOwedOn(date: LocalDate): Boolean = times == 0 && isDueOn(date)

    fun isNamed(label: String?): Boolean = label != null && (was + name).any { it.trim().equals(label.trim(), ignoreCase = true) }

    /** Changed, its name so far kept among its former ones. */
    fun edited(name: String, pomodoro: Boolean, days: List<Int>, times: Int): Habit {
        val new = name.trim()
        return copy(
            name = new,
            was = if (new == this.name) was else (was.filterNot { it.equals(new, true) || it.equals(this.name, true) } + this.name).takeLast(20),
            pomodoro = pomodoro,
            days = if (times > 0 || days.distinct().size == 7) emptyList() else days.distinct().sorted(),
            times = times,
        )
    }

    companion object {
        private const val CHARS = "abcdefghijklmnopqrstuvwxyz0123456789"

        /** A new habit with a random id, so two devices adding one offline can't collide. */
        fun new(name: String, random: java.util.Random = java.security.SecureRandom()) =
            Habit(String(CharArray(10) { CHARS[random.nextInt(CHARS.length)] }), name.trim())
    }
}

/** How one day of a habit shows: done, missed (or still to do today), to come, or not asked for. */
enum class Mark { Done, Open, Later, Off }

/** The seven days of [day]'s week, Su to Sa. */
fun weekOf(day: LocalDate): List<LocalDate> = (0L..6L).map { day.minusDays(day.dayOfWeek.value % 7L).plusDays(it) }

/** What was done on which day, as the habits' dots ask for it. */
class HabitDays(val today: LocalDate, mornings: List<Morning>) {
    private val byDay = mornings.associateBy { it.day }
    val week: List<LocalDate> = weekOf(today)

    fun done(h: Habit, day: LocalDate): Boolean = byDay[day.toString()]?.done(h) == true

    fun skipped(day: LocalDate): Boolean = byDay[day.toString()]?.skipped == true

    /** Whether [day] goes into the count: it was due, and not skipped unless it was done anyway. */
    fun counted(h: Habit, day: LocalDate): Boolean = h.isOwedOn(day) && (!skipped(day) || done(h, day))

    fun mark(h: Habit, day: LocalDate): Mark = when {
        done(h, day) -> Mark.Done
        !h.isOwedOn(day) || skipped(day) -> Mark.Off
        day > today -> Mark.Later
        else -> Mark.Open
    }

    fun marks(h: Habit): List<Mark> = week.map { mark(h, it) }

    /** How many days it was done this week. */
    fun thisWeek(h: Habit): Int = week.count { done(h, it) }

    /** Whether there is nothing left to do of it today: done, or done often enough this week. */
    fun settled(h: Habit): Boolean = done(h, today) || (h.times > 0 && thisWeek(h) >= h.times)

    /** Done and due over [days], for Review. */
    fun tally(h: Habit, days: List<LocalDate>): Pair<Int, Int> =
        if (h.times > 0) days.count { done(h, it) } to maxOf(1, Math.round(days.size * h.times / 7f))
        else days.filter { counted(h, it) }.let { due -> due.count { done(h, it) } to due.size }
}

/** A habit's last twelve weeks. */
data class History(
    /** Oldest first, each Su to Sa. */
    val weeks: List<Week>,
    /** The figure on top: [n] of [of] days it was due, or of weeks that reached the number of times. */
    val n: Int,
    val of: Int,
    /** Days done in the last six weeks, and in the six before. */
    val recent: Int,
    val before: Int,
    val thisWeek: Int,
    /** Time spent on it in pomodoros, ever. */
    val minutes: Long,
) {
    data class Week(val days: List<LocalDate>, val done: List<Boolean>, val skipped: List<Boolean>)

    companion object {
        const val WEEKS = 12

        fun of(h: Habit, mornings: List<Morning>, today: LocalDate): History {
            val all = HabitDays(today, mornings)
            val weeks = (WEEKS - 1 downTo 0).map { back ->
                val days = weekOf(today.minus(back.toLong(), ChronoUnit.WEEKS))
                Week(days, days.map { it <= today && all.done(h, it) }, days.map(all::skipped))
            }
            val counts = weeks.map { w -> w.done.count { it } }
            val due = (0L until 30L).map(today::minusDays).filter { all.counted(h, it) }
            return History(
                weeks,
                n = if (h.times > 0) counts.count { it >= h.times } else due.count { all.done(h, it) },
                of = if (h.times > 0) WEEKS else due.size,
                recent = counts.takeLast(WEEKS / 2).sum(),
                before = counts.take(WEEKS / 2).sum(),
                thisWeek = counts.last(),
                minutes = mornings.sumOf { m ->
                    m.pomodoros.filter { it.end != null && it.counts && h.isNamed(m.pomodoroLabel(it)) }.sumOf { it.end!! - it.start }
                } / 60_000,
            )
        }
    }
}
