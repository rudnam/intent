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
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.rudnam.morning.R
import com.rudnam.morning.focus.FocusState
import com.rudnam.morning.focus.Phase
import com.rudnam.morning.model.LogRows
import com.rudnam.morning.model.Journal
import com.rudnam.morning.model.Morning
import com.rudnam.morning.model.Pomodoro
import com.rudnam.morning.model.RoutineItem
import androidx.compose.runtime.getValue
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
        RoutineItem("toilet", "Toilet"), RoutineItem("weigh", "Weigh in"), RoutineItem("stretch", "Stretch"),
        RoutineItem("tidy", "Tidy up a bit"), RoutineItem("shower", "Shower"), RoutineItem("teeth", "Brush teeth"),
        RoutineItem("bag", "Bring power bank, gym clothes"), RoutineItem("shake", "Protein shake"),
    )
    private val settings = Settings(label = "Full Stack Open", routine = items)

    /** A morning with the first [n] routine items ticked. */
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

    @Composable
    private fun today(
        morning: Morning?,
        focus: FocusState = FocusState(),
        now: Long = t(15, 5, 2),
        issues: List<Issue> = emptyList(),
        update: String? = null,
        weather: WeatherState? = null,
    ) = TodayScreen(TodayState(today, morning, settings, focus, now, issues, update, weather = weather), TodayActions())

    @Test fun todayFresh() = shot("1-today-fresh") { today(Morning("2026-12-15")) }

    @Test fun todayJournalFilled() = shot("1d-today-journal-filled") {
        today(Morning("2026-12-15", journal = entry).ticked(3))
    }

    private val entry = Journal(
        "Got through the forms part and finally saw why the state kept resetting. Long walk after lunch, cold but clear.\n\nCalled in the evening. Should sleep earlier than yesterday.",
        mood = 4,
    )

    @Test fun journal() = shot("16-journal") { JournalScreen(today, entry, { _, _ -> }, {}) }

    @Test fun jaJournal() = shotJa("ja-5-journal") { JournalScreen(today, null, { _, _ -> }, {}) }

    @Test fun journalSavesAsYouType() {
        val written = mutableListOf<Pair<String, Int>>()
        var stored by androidx.compose.runtime.mutableStateOf<Journal?>(null)
        compose.setContent { MorningTheme { JournalScreen(today, stored, { t, f -> written += t to f; stored = Journal(t, mood = f) }, {}) } }
        val page = compose.onNodeWithContentDescription("Journal")
        page.performTextInput("Forms")
        compose.waitUntil(5_000) { written.isNotEmpty() }
        assertEquals(listOf("Forms" to 0), written)
        // The web's text comes in under what is typed on here.
        stored = Journal("From the web\n\nForms")
        compose.waitForIdle()
        page.assertTextContains("From the web\n\nForms")
        compose.onNodeWithContentDescription("Good").performClick()
        compose.waitUntil(5_000) { written.size == 2 }
        assertEquals("From the web\n\nForms" to 4, written.last())
        // The chosen face again takes it back.
        compose.onNodeWithContentDescription("Good").performClick()
        compose.waitUntil(5_000) { written.size == 3 }
        assertEquals(0, written.last().second)
    }

    @Test fun todayWeatherWalk() = shot("1b-today-weather-walk") {
        today(
            Morning("2026-12-15"),
            weather = WeatherState.Ready(WeatherSnapshot(14.0, 14.0, 1, 0.0, 8.0, 10, t(15, 5, 0))),
        )
    }

    @Test fun todayWeatherIndoors() = shot("1c-today-weather-indoors") {
        today(
            Morning("2026-12-15"),
            weather = WeatherState.Ready(WeatherSnapshot(7.0, 5.0, 61, 1.4, 22.0, 80, t(15, 5, 0))),
        )
    }

    @Test fun jaToday() = shotJa("ja-1-today") { today(Morning("2026-12-15").ticked(3)) }

    @Test fun jaSettings() = shotJa("ja-3-settings") { SettingsScreen(settings, a = SettingsActions(), email = "you@example.com") }

    @Test fun todayRoutine() = shot("2-today-routine") { today(Morning("2026-12-15").ticked(3), now = t(15, 6, 16)) }

    @Test fun todayRoutineDone() = shot("2b-today-routine-done") {
        today(Morning("2026-12-15", pomodoros = listOf(Pomodoro(t(15, 6, 37), t(15, 7, 2), true))).ticked(8), now = t(15, 7, 58))
    }

    /** A tick landing, frame by frame: the check fills, the mark draws, the line strikes through. */
    @Test fun tickFrames() {
        compose.mainClock.autoAdvance = false
        var done by androidx.compose.runtime.mutableStateOf(false)
        compose.setContent { MorningTheme { Surface(color = Palette.Card) { RoutineRow("Bring power bank, gym clothes", done) {} } } }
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
            focus = FocusState(Phase.Focus, startedAt = start, endsAt = start + 25 * 60_000, number = 2, length = 25 * 60_000),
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

    @Test fun log() = shot("6-log") { logScreen() }

    private val editDay = LocalDate.of(2026, 12, 15)

    @Test fun editDetails() = shot("15-edit-details") {
        fun p(h: Int, m: Int) = Pomodoro(t(15, h, m), t(15, h, m) + 25 * 60_000, true)
        EditDay(editDay, Morning(editDay.toString(), pomodoros = listOf(p(5, 30), p(6, 0), p(6, 30)), journal = entry).ticked(2), items, { _, _ -> }, {}, {})
    }

    @Test fun aDaysJournalOpensFromTheLog() {
        var sent: Map<String, com.rudnam.morning.model.Tick>? = null
        var saved = false
        compose.setContent { MorningTheme { EditDay(editDay, null, items, { _, _ -> saved = true }, { sent = it }, {}) } }
        // Nothing recorded that day: it can still be written, with the ticks made so far kept.
        compose.onNodeWithText(items.first().name).performClick()
        compose.onNodeWithText("Write").performClick()
        assertEquals(mapOf(items.first().id to true), sent?.mapValues { it.value.done })
        assertEquals(false, saved)
    }

    @Test fun jaLog() = shotJa("ja-2-log") { logScreen() }

    @Test fun jaEditDetails() = shotJa("ja-4-edit-details") {
        EditDay(editDay, Morning(editDay.toString()), items, { _, _ -> }, {}, {})
    }

    @Composable
    private fun logScreen() {
        fun p(d: Int, h: Int, m: Int, done: Boolean = true) = Pomodoro(t(d, h, m), t(d, h, m) + 25 * 60_000, done)
        val mornings = listOf(
            Morning("2026-11-27", label = "CS50 AI", pomodoros = listOf(p(27, 5, 35))),
            Morning("2026-11-30", label = "CS50 AI", pomodoros = listOf(p(30, 5, 30), p(30, 6, 0))),
            Morning("2026-12-10", label = "Full Stack Open", pomodoros = listOf(p(10, 5, 36), p(10, 6, 6), p(10, 6, 36))),
            Morning("2026-12-11", label = "Full Stack Open", pomodoros = listOf(p(11, 5, 12))),
            Morning("2026-12-13").ticked(8),
            Morning("2026-12-14", label = "Full Stack Open", pomodoros = listOf(p(14, 5, 33), p(14, 6, 3, done = false))),
            Morning("2026-12-15", label = "Full Stack Open", pomodoros = listOf(p(15, 5, 31))),
        ) // the log shows times only (H:mm), so November rows can borrow December timestamps
        LogScreen(LogRows.build(mornings, today, zone), today) {}
    }

    @Test fun settings() = shot("7-settings") { SettingsScreen(settings, a = SettingsActions(), email = "you@example.com") }

    @Test fun timeSpent() = shot("14-time-spent") {
        fun p(d: Int, h: Int, m: Int) = Pomodoro(t(d, h, m), t(d, h, m) + 25 * 60_000, true)
        TimeSpentScreen(
            listOf(
                Morning("2026-12-10", label = "Full Stack Open", pomodoros = listOf(p(10, 5, 36), p(10, 6, 6), p(10, 6, 36))),
                Morning("2026-12-11", label = "CS50x", pomodoros = listOf(p(11, 5, 12))),
                Morning("2026-12-14", label = "Full Stack Open", pomodoros = listOf(p(14, 5, 33), p(14, 6, 3))),
                Morning("2026-12-15", label = "Anki", pomodoros = listOf(Pomodoro(t(15, 5, 31), t(15, 5, 46), false))),
            ),
            today,
        ) {}
    }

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
