package com.rudnam.morning.ui

import android.app.Application
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.rudnam.morning.R
import com.rudnam.morning.focus.FocusState
import com.rudnam.morning.focus.Phase
import com.rudnam.morning.model.HabitDays
import com.rudnam.morning.model.Tick
import com.rudnam.morning.model.Morning
import com.rudnam.morning.model.Pomodoro
import com.rudnam.morning.model.Habit
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.performScrollTo
import androidx.compose.runtime.setValue
import com.rudnam.morning.model.Settings
import com.rudnam.morning.model.WeatherSnapshot
import com.rudnam.morning.weather.WeatherState
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.TimeZone

/** The screens drawn on the JVM, for looking at without a phone: ./gradlew recordRoborazziDebug. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w400dp-h860dp-xxhdpi")
class ScreensTest {
    @get:Rule val compose = createComposeRule()

    private val zone = ZoneId.of("Asia/Tokyo")
    private val today = LocalDate.of(2026, 12, 15)
    private fun t(day: Int, h: Int, m: Int, s: Int = 0) = ZonedDateTime.of(2026, 12, day, h, m, s, 0, zone).toInstant().toEpochMilli()
    private val items = listOf(
        Habit("anki", "Anki"), Habit("fe", "FE exam", pomodoro = true), Habit("gym", "Gym", times = 3),
        Habit("read", "Read before bed"), Habit("run", "Strength training at home", days = listOf(2, 4)),
    )
    private val settings = Settings(label = "Full Stack Open", routine = items)

    /** A morning with the first [n] habits ticked. */
    private fun Morning.ticked(n: Int) = items.take(n).fold(this) { m, it -> m.tick(it.id, true, 1) }

    @Before fun tz() = TimeZone.setDefault(TimeZone.getTimeZone(zone))

    /** The same screen with the phone in Japanese. */
    private fun shotJa(name: String, content: @Composable () -> Unit) {
        val was = java.util.Locale.getDefault()
        java.util.Locale.setDefault(java.util.Locale.JAPAN)
        try { shot(name, content) } finally { java.util.Locale.setDefault(was) }
    }

    private fun shot(name: String, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        // Only the window's colour behind it, as in the app: a Surface would also set the text colour.
        compose.setContent { MorningTheme { Box(Modifier.background(Palette.Ground), propagateMinConstraints = true) { content() } } }
        compose.mainClock.advanceTimeBy(2_000)
        captureScreenRoboImage("build/outputs/roborazzi/$name.png")
    }

    /** Twelve weeks of days with something done, up to yesterday. */
    private val past = (1L..90L).map { back ->
        val day = today.minusDays(back)
        var m = Morning(day.toString())
        if (back % 7 != 3L) m = m.tick("anki", true, 1)
        if (back % 3 == 1L) m = m.tick("gym", true, 1)
        if (back % 5 < 2 && back < 60) m = m.tick("read", true, 1)
        if (back % 4 != 2L) m = m.copy(pomodoros = listOf(Pomodoro(0, 25 * 60_000, true, "FE exam")))
        m
    }

    @Composable
    private fun today(
        morning: Morning?,
        focus: FocusState = FocusState(),
        now: Long = t(15, 5, 2),
        issues: List<Issue> = emptyList(),
        update: String? = null,
        weather: WeatherState? = clear,
        settings: Settings = this.settings,
    ) = TodayScreen(TodayState(today, morning, settings, focus, now, issues, update, weather = weather, days = HabitDays(today, past + listOfNotNull(morning))), TodayActions())

    private val clear = WeatherState.Ready(WeatherSnapshot(14.0, 14.0, 1, 0.0, 8.0, 10, t(15, 5, 0)))

    @Test fun todayFresh() = shot("1-today-fresh") { today(Morning("2026-12-15")) }

    @Test fun todayNoHabits() = shot("1d-today-no-habits") { today(null, settings = Settings(), weather = WeatherState.NeedsPermission) }

    @Test fun todayWeatherIndoors() = shot("1c-today-weather-indoors") {
        today(
            Morning("2026-12-15"),
            weather = WeatherState.Ready(WeatherSnapshot(7.0, 5.0, 61, 1.4, 22.0, 80, t(15, 5, 0))),
        )
    }

    @Test fun jaToday() = shotJa("ja-1-today") { today(Morning("2026-12-15").ticked(3)) }

    @Test fun jaSettings() = shotJa("ja-3-settings") { SettingsScreen(settings, a = SettingsActions(), email = "you@example.com") }

    @Test fun todayHabits() = shot("2-today-habits") { today(Morning("2026-12-15").ticked(1), now = t(15, 6, 16)) }

    @Test fun todayHabitsDone() = shot("2b-today-habits-done") {
        today(Morning("2026-12-15", pomodoros = listOf(Pomodoro(t(15, 6, 37), t(15, 7, 2), true))).ticked(5), now = t(15, 7, 58))
    }

    /** A tick landing, frame by frame: the check fills, the mark draws, today's dot fills just after. */
    @Test fun tickFrames() {
        compose.mainClock.autoAdvance = false
        var done by mutableStateOf(false)
        compose.setContent {
            MorningTheme {
                val m = Morning(today.toString()).tick("anki", done, 1)
                Box(Modifier.background(Palette.Ground)) { HabitsCard(items.take(3), HabitDays(today, past + m), { _, _ -> }, {}, {}, {}) }
            }
        }
        compose.mainClock.advanceTimeBy(500)
        done = true
        var at = 0L
        for ((i, ms) in listOf(0L, 80L, 160L, 240L, 340L, 440L, 600L).withIndex()) {
            compose.mainClock.advanceTimeBy(ms - at)
            at = ms
            captureScreenRoboImage("build/outputs/roborazzi/tick/%02d.png".format(i))
        }
    }

    @Test fun todayFocus() = shot("3-today-focus") {
        val start = t(15, 5, 58)
        today(
            Morning("2026-12-15", label = "Full Stack Open",
                pomodoros = listOf(Pomodoro(t(15, 5, 31), t(15, 5, 56), true), Pomodoro(start))).ticked(5),
            focus = FocusState(Phase.Focus, startedAt = start, endsAt = start + 25 * 60_000, number = 2, length = 25 * 60_000, label = "Full Stack Open"),
            now = t(15, 6, 9, 18),
        )
    }

    @Test fun todayBreak() = shot("4-today-break") {
        val start = t(15, 5, 56)
        today(
            Morning("2026-12-15", pomodoros = listOf(Pomodoro(t(15, 5, 31), start, true))),
            focus = FocusState(Phase.Break, startedAt = start, endsAt = start + 5 * 60_000, number = 1, length = 5 * 60_000),
            now = t(15, 5, 58, 40),
        )
    }

    @Test fun todayIssues() = shot("5-today-issues") { today(null, issues = listOf(Issue.Notifications)) }

    @Test fun todayUpdate() = shot("10-today-update") {
        today(Morning("2026-12-15", pomodoros = listOf(Pomodoro(t(15, 5, 31), t(15, 5, 56), true))), now = t(15, 6, 2), update = "1.4")
    }

    private val withPomodoros = listOf(
        Pomodoro(t(15, 5, 30), t(15, 5, 55), true, "FE exam"),
        Pomodoro(t(15, 6, 0), t(15, 6, 25), true, "Full Stack Open"),
    )

    @Composable
    private fun progress(mornings: List<Morning> = past + Morning("2026-12-15", pomodoros = withPomodoros).ticked(1)) =
        ProgressScreen(mornings.map { if (it.day in listOf("2026-12-05", "2026-12-06")) Morning(it.day).skip() else it }, items, today, { _, _, _ -> }, { _, _ -> }, { _, _ -> })

    @Test fun progressMonth() = shot("6-progress") { progress() }

    @Test fun progressEmpty() = shot("6b-progress-empty") { ProgressScreen(emptyList(), emptyList(), today, { _, _, _ -> }, { _, _ -> }, { _, _ -> }) }

    @Test fun jaProgress() = shotJa("ja-2-progress") { progress() }

    /** A day's habits are ticked there and then; one done by a pomodoro is taken back by deleting that. */
    @Test fun aDayIsPutRight() {
        val p = withPomodoros[0]
        var m by mutableStateOf(Morning("2026-12-15", pomodoros = listOf(p)))
        val did = mutableListOf<String>()
        compose.setContent {
            MorningTheme {
                ProgressScreen(
                    past + m, items, today,
                    onTick = { d, id, on -> did += "$d $id $on"; m = m.tick(id, on, 1) },
                    onSkip = { d, on -> did += "$d skip $on"; m = m.copy(skip = Tick(on, 1)) },
                    onDelete = { d, q -> did += "$d delete ${q.start == p.start}"; m = m.delete(setOf(q.start)) },
                )
            }
        }
        compose.onNodeWithText("Anki").performScrollTo().performClick()
        compose.onNodeWithText("Anki").assertIsOn()
        compose.onNode(hasText("FE exam") and isToggleable()).assertIsOn().assertIsNotEnabled()
        compose.onNodeWithText("5:30–5:55").performScrollTo().performClick()
        compose.onNodeWithText("Delete").performClick()
        compose.onNodeWithText("FE exam").assertIsOff().assertIsEnabled()
        compose.onNodeWithText("Skip day").performScrollTo().performClick()
        compose.onNodeWithText("Undo skip").performClick()
        // Another day, then another month.
        compose.onNodeWithContentDescription("Mo 14 Dec", substring = true).performScrollTo().performClick()
        compose.onNodeWithText("Gym").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Earlier month").performScrollTo().performClick()
        compose.onNodeWithText("November").assertExists()
        compose.onNodeWithText("Mo 30").assertExists()
        assertEquals(
            listOf("2026-12-15 anki true", "2026-12-15 delete true", "2026-12-15 skip true", "2026-12-15 skip false", "2026-12-14 gym false"), did,
        )
    }

    @Test fun todaysHabitsAreTickedStartedAndOpened() {
        val did = mutableListOf<String>()
        compose.setContent {
            MorningTheme {
                TodayScreen(
                    TodayState(today, Morning("2026-12-15"), settings, FocusState(), t(15, 5, 2)),
                    TodayActions(tick = { id, on -> did += "$id $on" }, startHabit = { did += "start ${it.id}" }, openHabit = { did += "open ${it.id}" }),
                )
            }
        }
        compose.onNodeWithContentDescription("Anki").performClick()
        compose.onNodeWithContentDescription("Start FE exam").performClick()
        compose.onNodeWithText("FE exam").performClick()
        assertEquals(listOf("anki true", "start fe", "open fe"), did)
    }

    @Test fun aHabitIsAdded() {
        var saved: Habit? = null
        compose.setContent { MorningTheme { HabitSheet(null, { saved = it }, {}, {}) } }
        compose.onNodeWithContentDescription("Name").performTextInput("Gym")
        compose.onNodeWithText("A pomodoro ends").performClick()
        compose.onNodeWithText("Times a week").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("4").performClick()
        compose.onNodeWithText("Save").performScrollTo().performClick()
        assertEquals(Habit("", "Gym", times = 4, pomodoro = true), saved?.copy(id = ""))
    }

    private fun Morning.skip() = copy(skip = Tick(true, 1))

    @Test fun todaySkipped() = shot("2c-today-skipped") { today(Morning("2026-12-15").skip()) }

    @Test fun skipToday() = shot("15-skip-day") { Ask("Tu 15 Dec", null, "Skip day", {}, {}) }

    @Test fun habitHistorySkipped() = shot("16c-habit-skipped") {
        HabitScreen(items[0], past.map { if (it.day in listOf("2026-12-12", "2026-12-05", "2026-12-04")) Morning(it.day).skip() else it }, today, {}, {})
    }

    @Test fun habitHistory() = shot("16-habit") { HabitScreen(items[1], past, today, {}, {}) }

    @Test fun habitHistoryWeekly() = shot("16b-habit-weekly") { HabitScreen(items[2], past, today, {}, {}) }

    @Test fun jaHabitHistory() = shotJa("ja-5-habit") { HabitScreen(items[2], past, today, {}, {}) }

    @Test fun habitSheet() = shot("17-habit-sheet") { HabitSheet(items[2], {}, {}, {}) }

    @Test fun habitSheetDays() = shot("17b-habit-sheet-days") { HabitSheet(items[4], {}, {}, {}) }

    @Test fun jaHabitSheet() = shotJa("ja-6-habit-sheet") { HabitSheet(items[2], {}, {}, {}) }

    @Test fun settings() = shot("7-settings") { SettingsScreen(settings, a = SettingsActions(), email = "you@example.com") }

    @Test fun focusing() = shot("11-focusing") {
        val start = t(15, 6, 12)
        FocusingScreen(FocusState(Phase.Focus, startedAt = start, endsAt = start + 25 * 60_000, number = 2, length = 25 * 60_000), settings.label, t(15, 6, 18, 18), TodayActions()) {}
    }

    @Test fun todayWeb() = shot("12-today-web") {
        val start = t(15, 6, 12)
        TodayScreen(
            TodayState(today, Morning("2026-12-15").ticked(4), settings, FocusState(), t(15, 6, 20),
                web = FocusState(Phase.Focus, startedAt = start, endsAt = start + 25 * 60_000, number = 1, length = 25 * 60_000)),
            TodayActions(),
        )
    }

    @Test fun start() = shot("13-start") {
        today(Morning("2026-12-15"), now = t(15, 5, 40))
        StartSheet("Full Stack Open", 25, listOf("Full Stack Open", "CS50x", "Anki"), {}, {}, {}, {})
    }

    @Test fun icon() = shot("9-icon") {
        @Composable fun Icon(size: Int, shape: androidx.compose.ui.graphics.Shape) = Box(Modifier.size(size.dp).clip(shape)) {
            // The adaptive icon's 108dp canvas shows its middle 72dp.
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.ic_launcher_background), null, Modifier.requiredSize((size * 1.5f).dp))
                Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.requiredSize((size * 1.5f).dp))
            }
        }
        Column(Modifier.fillMaxSize().background(Color(0xFF202124)), verticalArrangement = Arrangement.spacedBy(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(24.dp))
            Icon(240, CircleShape)
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(96, RoundedCornerShape(24.dp))
                Icon(64, CircleShape)
                Icon(48, CircleShape)
                Box(Modifier.size(64.dp).clip(CircleShape).background(Color(0xFFD7E3FF)), contentAlignment = Alignment.Center) {
                    Image(painterResource(R.drawable.ic_launcher_monochrome), null, Modifier.size(96.dp), colorFilter = ColorFilter.tint(Color(0xFF1B3A7A)))
                }
            }
        }
    }
}
