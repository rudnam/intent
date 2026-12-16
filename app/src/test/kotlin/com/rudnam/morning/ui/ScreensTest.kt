package com.rudnam.morning.ui

import com.rudnam.morning.model.words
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
import androidx.compose.ui.test.junit4.createComposeRule
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.rudnam.morning.R
import com.rudnam.morning.focus.FocusState
import com.rudnam.morning.focus.Phase
import com.rudnam.morning.model.LogRows
import com.rudnam.morning.model.Morning
import com.rudnam.morning.model.Pomodoro
import com.rudnam.morning.model.Settings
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
    private val settings = Settings(label = "Full Stack Open", alarms = listOf(null, 300, 300, 300, 300, 300, 420))

    @Before fun tz() = TimeZone.setDefault(TimeZone.getTimeZone(zone))

    /** The same screen with the phone in Japanese. */
    private fun shotJa(name: String, content: @Composable () -> Unit) {
        val was = java.util.Locale.getDefault()
        java.util.Locale.setDefault(java.util.Locale.JAPAN)
        try { shot(name, content) } finally { java.util.Locale.setDefault(was) }
    }

    private fun shot(name: String, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent { MorningTheme { Surface(color = Palette.Ground) { content() } } }
        compose.mainClock.advanceTimeBy(2_000)
        captureScreenRoboImage("build/outputs/roborazzi/$name.png")
    }

    @Composable
    private fun today(morning: Morning?, focus: FocusState = FocusState(), now: Long = t(15, 5, 2), issues: List<Issue> = emptyList(), update: String? = null) =
        TodayScreen(TodayState(today, morning, settings, focus, now, words.alarmAt("5:00"), issues, update), TodayActions())

    @Test fun todayFresh() = shot("1-today-fresh") { today(Morning("2026-12-15", alarmAt = t(15, 5, 0))) }

    @Test fun jaToday() = shotJa("ja-1-today") { today(Morning("2026-12-15", alarmAt = t(15, 5, 0), walkStart = t(15, 5, 4), walkEnd = t(15, 5, 27), walkAt = 1)) }

    @Test fun jaSettings() = shotJa("ja-3-settings") { SettingsScreen(settings, next = "12月16日(水), 5:00", skipping = null, a = SettingsActions(), email = "you@example.com") }

    @Test fun todayWalking() = shot("2-today-walking") { today(Morning("2026-12-15", walkStart = t(15, 5, 4)), now = t(15, 5, 21)) }

    @Test fun todayFocus() = shot("3-today-focus") {
        val start = t(15, 5, 58)
        today(
            Morning("2026-12-15", walkStart = t(15, 5, 4), walkEnd = t(15, 5, 27), label = "Full Stack Open",
                pomodoros = listOf(Pomodoro(t(15, 5, 31), t(15, 5, 56), true), Pomodoro(start))),
            focus = FocusState(Phase.Focus, startedAt = start, endsAt = start + 25 * 60_000, number = 2, length = 25 * 60_000),
            now = t(15, 6, 9, 18),
        )
    }

    @Test fun todayBreak() = shot("4-today-break") {
        val start = t(15, 5, 56)
        today(
            Morning("2026-12-15", walkSkipped = true, pomodoros = listOf(Pomodoro(t(15, 5, 31), start, true))),
            focus = FocusState(Phase.Break, startedAt = start, endsAt = start + 5 * 60_000, number = 1, length = 5 * 60_000),
            now = t(15, 5, 58, 40),
        )
    }

    @Test fun todayIssues() = shot("5-today-issues") { today(null, issues = listOf(Issue.ExactAlarms, Issue.FullScreen)) }

    @Test fun todayUpdate() = shot("10-today-update") {
        today(Morning("2026-12-15", walkStart = t(15, 5, 4), walkEnd = t(15, 5, 27), pomodoros = listOf(Pomodoro(t(15, 5, 31), t(15, 5, 56), true))), now = t(15, 6, 2), update = "1.4")
    }

    @Test fun log() = shot("6-log") { logScreen() }

    private val editDay = LocalDate.of(2026, 12, 15)

    @Test fun editDetails() = shot("15-edit-details") {
        EditDay(editDay, com.rudnam.morning.model.Morning(editDay.toString(), walkStart = atDay(editDay, 5 * 60 + 4), walkEnd = atDay(editDay, 5 * 60 + 27)), {}, {})
    }

    @Test fun jaLog() = shotJa("ja-2-log") { logScreen() }

    @Test fun jaEditDetails() = shotJa("ja-4-edit-details") {
        EditDay(editDay, com.rudnam.morning.model.Morning(editDay.toString()), {}, {})
    }

    @Composable
    private fun logScreen() {
        fun p(d: Int, h: Int, m: Int, done: Boolean = true) = Pomodoro(t(d, h, m), t(d, h, m) + 25 * 60_000, done)
        val mornings = listOf(
            Morning("2026-11-27", walkStart = t(27, 5, 6), walkEnd = t(27, 5, 30), label = "CS50 AI", pomodoros = listOf(p(27, 5, 35))),
            Morning("2026-11-30", walkStart = t(30, 5, 2), walkEnd = t(30, 5, 26), label = "CS50 AI", pomodoros = listOf(p(30, 5, 30), p(30, 6, 0))),
            Morning("2026-12-10", walkStart = t(10, 5, 8), walkEnd = t(10, 5, 31), label = "Full Stack Open", pomodoros = listOf(p(10, 5, 36), p(10, 6, 6), p(10, 6, 36))),
            Morning("2026-12-11", walkSkipped = true, label = "Full Stack Open", pomodoros = listOf(p(11, 5, 12))),
            Morning("2026-12-13", walkStart = t(13, 6, 40), walkEnd = t(13, 7, 15)),
            Morning("2026-12-14", walkStart = t(14, 5, 5), walkEnd = t(14, 5, 29), label = "Full Stack Open", pomodoros = listOf(p(14, 5, 33), p(14, 6, 3, done = false))),
            Morning("2026-12-15", walkStart = t(15, 5, 4), walkEnd = t(15, 5, 27), label = "Full Stack Open", pomodoros = listOf(p(15, 5, 31))),
        ) // the log shows times only (H:mm), so November rows can borrow December timestamps
        LogScreen(LogRows.build(mornings, today, zone), today) {}
    }

    @Test fun settings() = shot("7-settings") { SettingsScreen(settings, next = "We 16 Dec, 5:00", skipping = null, a = SettingsActions(), email = "you@example.com") }

    @Test fun alarmSound() = shot("7b-alarm-sound") { EditSound("bell", SettingsActions()) {} }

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
            TodayState(today, Morning("2026-12-15", walkStart = t(15, 5, 4), walkEnd = t(15, 5, 27)), settings, FocusState(), t(15, 6, 20), "Alarm 5:00",
                web = FocusState(Phase.Focus, startedAt = start, endsAt = start + 25 * 60_000, number = 1, length = 25 * 60_000)),
            TodayActions(),
        )
    }

    @Test fun start() = shot("13-start") {
        today(Morning("2026-12-15", walkStart = t(15, 5, 4), walkEnd = t(15, 5, 27)), now = t(15, 5, 40))
        StartSheet("Full Stack Open", 25, listOf("Full Stack Open", "CS50x", "Anki"), {}, {}, {}, {})
    }

    /** The alarm once the sun is up. */
    @Test fun alarm() {
        compose.mainClock.autoAdvance = false
        compose.setContent { MorningTheme { AlarmScreen({ t(15, 5, 0) }) {} } }
        compose.mainClock.advanceTimeBy(SUNRISE_MS + 2_000L)
        captureScreenRoboImage("build/outputs/roborazzi/8-alarm.png")
    }

    /** The sunrise frame by frame, for checking the animation: build/outputs/roborazzi/sunrise. */
    @Test fun sunrise() {
        compose.mainClock.autoAdvance = false
        compose.setContent { MorningTheme { AlarmScreen({ t(15, 5, 0) }) {} } }
        var at = 0L
        for ((i, ms) in listOf(0L, 400L, 900L, 1_600L, 2_500L, 3_500L, 4_600L, 5_800L, 7_000L, 8_500L, 10_000L, 11_600L).withIndex()) {
            compose.mainClock.advanceTimeBy(ms - at)
            at = ms
            captureScreenRoboImage("build/outputs/roborazzi/sunrise/%02d.png".format(i))
        }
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
