package com.rudnam.morning.ui

import com.rudnam.morning.model.words
import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.rudnam.morning.IntentApp
import com.rudnam.morning.alarm.AlarmSounds
import com.rudnam.morning.alarm.Alarms
import com.rudnam.morning.alarm.RingService
import com.rudnam.morning.focus.FocusService
import com.rudnam.morning.focus.Phase
import com.rudnam.morning.model.Days
import com.rudnam.morning.model.LogRows
import com.rudnam.morning.model.Schedule
import com.rudnam.morning.model.Settings
import com.rudnam.morning.update.Updates
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZonedDateTime

class MainActivity : ComponentActivity() {
    private val app get() = application as IntentApp
    private val openToday = MutableStateFlow(0)
    private val openTodayFlow = openToday.asStateFlow()
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
    private val askLocation = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        app.weather.refresh(force = true)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handle(intent)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            MorningTheme {
                Main(
                    app = app,
                    openToday = openTodayFlow,
                    onRequestLocation = { askLocation.launch(Manifest.permission.ACCESS_COARSE_LOCATION) },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        if (intent?.action == ACTION_DISMISS) RingService.dismiss(app)
        if (intent?.action == ACTION_DISMISS || intent?.getBooleanExtra(EXTRA_FROM_ALARM, false) == true) {
            openToday.value += 1
        }
        intent?.data?.takeIf { it.scheme == packageName && it.host == "auth" }?.let { app.sync.finishSignIn(it) }
    }

    companion object {
        const val ACTION_DISMISS = "com.rudnam.morning.DISMISS"
        const val EXTRA_FROM_ALARM = "com.rudnam.morning.FROM_ALARM"
    }
}

private enum class Tab {
    Today, Log, Settings;

    val title: String get() = when (this) { Today -> words.today; Log -> words.log; Settings -> words.settings }
}

/** The settings with one weekday's alarm changed, and the alarm set again. */
private fun IntentApp.saveSettings(change: (Settings) -> Settings) {
    scope.launch { Alarms.schedule(this@saveSettings, store.updateSettings(change)) }
}

@Composable
private fun Main(app: IntentApp, openToday: StateFlow<Int>, onRequestLocation: () -> Unit) {
    val settings by app.settings.collectAsStateWithLifecycle()
    val mornings by app.store.mornings.collectAsStateWithLifecycle(emptyList())
    val focus by FocusService.current.collectAsStateWithLifecycle()
    val webFocus by app.sync.web.collectAsStateWithLifecycle()
    val email by app.sync.email.collectAsStateWithLifecycle()
    val weather by app.weather.state.collectAsStateWithLifecycle()
    val openCount by openToday.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var choosing by remember { mutableStateOf(false) }
    var timeSpent by rememberSaveable { mutableStateOf(false) }
    // The running pomodoro opens full screen; back (or "Today") goes to the tabs, the card opens it again.
    var focusOpen by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf<LocalDate?>(null) }

    LaunchedEffect(openCount) {
        if (openCount > 0) {
            tab = 0
            focusOpen = false
            app.weather.refresh(force = true)
        }
    }

    // A clock for the screen: every second while visible, which also moves the day on at 04:00.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val now by produceState(System.currentTimeMillis()) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                value = System.currentTimeMillis()
                delay(1_000 - value % 1_000)
            }
        }
    }
    var issues by remember { mutableStateOf(Issue.check(app)) }
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            issues = Issue.check(app)
            app.weather.refresh()
            launch { app.updates.check() }
            // While the app is open, it shows what the web did within seconds.
            launch { while (true) { app.sync.now(); delay(15_000) } }
            Alarms.schedule(app, app.store.settingsNow())
        }
    }
    val available by app.updates.available.collectAsStateWithLifecycle()
    val activity = LocalActivity.current

    val today = Days.of(now)
    val web = webFocus?.toState()?.takeIf { it.paused || it.endsAt > now - 120_000 }
    val actions = todayActions(
        app, today,
        choose = { choosing = true },
        open = { focusOpen = true },
        started = { focusOpen = true },
        allowLocation = onRequestLocation,
        updateNow = { activity?.let { a -> app.scope.launch { if (!app.updates.start(a)) a.openPlayPage() } } },
    )

    if (focus.phase != Phase.Idle && focusOpen) {
        FocusingScreen(focus, settings.label, now, actions) { focusOpen = false }
        return
    }
    val zNow = ZonedDateTime.now()
    val next = Schedule.next(settings, zNow)

    Scaffold(
        containerColor = Palette.Ground,
        bottomBar = { Tabs(Tab.entries.map { it.title }, tab) { tab = it } },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            AnimatedContent(
                targetState = tab,
                transitionSpec = {
                    // Slides a short way in the direction of the tab, fading through: you see where you went without a big swoosh.
                    val dir = if (targetState > initialState) 1 else -1
                    (slideInHorizontally(Motion.slide) { dir * it / 10 } + fadeIn(Motion.enter(260))) togetherWith
                        (slideOutHorizontally(Motion.slide) { -dir * it / 14 } + fadeOut(Motion.exit(120)))
                },
                label = "tab",
            ) { t ->
                when (Tab.entries[t]) {
                    Tab.Today -> TodayScreen(
                        TodayState(
                            today = today,
                            morning = mornings.firstOrNull { it.day == today.toString() },
                            settings = settings,
                            focus = focus,
                            now = now,
                            alarm = next?.let {
                                if (Days.of(it.toInstant().toEpochMilli()) == today) words.alarmAt(Days.time(it.toInstant().toEpochMilli()))
                                else words.nextAlarm(Days.WEEKDAYS[Days.weekdayIndex(it.toLocalDate())], Days.time(it.toInstant().toEpochMilli()))
                            },
                            issues = issues,
                            // Not during a pomodoro: the update restarts the app, which would end it.
                            update = available
                                ?.takeIf { it > settings.updateLater && focus.phase == Phase.Idle }
                                ?.let(Updates::name),
                            web = web,
                            weather = weather,
                        ),
                        actions,
                    )
                    Tab.Log -> AnimatedContent(
                        timeSpent,
                        transitionSpec = { (fadeIn(Motion.enter(260)) + slideInHorizontally(Motion.slide) { (if (targetState) 1 else -1) * it / 12 }) togetherWith fadeOut(Motion.exit(110)) },
                        label = "timeSpent",
                    ) { open ->
                        if (open) TimeSpentScreen(mornings, today) { timeSpent = false }
                        else LogScreen(LogRows.build(mornings, today), today, onTimeSpent = { timeSpent = true }) { editing = it }
                    }
                    Tab.Settings -> SettingsScreen(
                        settings,
                        next = next?.let { words.dayAt(Days.label(it.toLocalDate()), Days.time(it.toInstant().toEpochMilli())) },
                        skipping = settings.skip?.let { Days.label(LocalDate.parse(it)) },
                        a = SettingsActions(
                            alarm = { i, m -> app.saveSettings { s -> s.copy(alarms = s.alarms.toMutableList().also { it[i] = m }, skip = null) } },
                            label = { l -> app.saveSettings { it.copy(label = l) } },
                            focusMinutes = { m -> app.saveSettings { it.copy(focusMinutes = m) } },
                            breakMinutes = { m -> app.saveSettings { it.copy(breakMinutes = m) } },
                            skipNext = { on -> app.saveSettings { Schedule.skipNext(it, ZonedDateTime.now(), on) } },
                            routine = { items -> app.saveSettings { it.copy(routine = items) } },
                            sound = { sound -> app.saveSettings { it.copy(alarmSound = sound) } },
                            preview = { sound -> if (sound == null) AlarmSounds.stopPreview() else AlarmSounds.preview(app, sound) },
                            signIn = { activity?.let { app.sync.signIn(it) } },
                            signOut = { app.sync.signOut() },
                        ),
                        email = email,
                    )
                }
            }
        }
    }

    if (choosing) {
        StartSheet(
            label = settings.label,
            minutes = settings.focusMinutes,
            recent = recentLabels(mornings),
            onLabel = { l -> app.saveSettings { it.copy(label = l) } },
            onMinutes = { m -> app.saveSettings { it.copy(focusMinutes = m) } },
            onStart = { choosing = false; actions.focusStart() },
            onDismiss = { choosing = false },
        )
    }

    editing?.let { day ->
        EditDay(
            day, mornings.firstOrNull { it.day == day.toString() }, settings.routine,
            onSave = { ticks, deleted ->
                if (ticks.isNotEmpty() || deleted.isNotEmpty()) {
                    app.scope.launch { app.store.updateMorning(day.toString()) { it.copy(routine = it.routine + ticks).delete(deleted) } }
                }
                // Deleting the pomodoro that is running stops the timer too.
                val running = FocusService.current.value
                if (running.phase == Phase.Focus && running.startedAt in deleted) FocusService.stop(app)
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
}

/** Morning's Play Store page, for when Play's update screen has nothing to offer after all. */
private fun Activity.openPlayPage() {
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, "https://play.google.com/store/apps/details?id=$packageName".toUri())) }
}

private fun todayActions(
    app: IntentApp,
    today: LocalDate,
    choose: () -> Unit,
    open: () -> Unit,
    started: () -> Unit,
    allowLocation: () -> Unit,
    updateNow: () -> Unit,
): TodayActions {
    val day = today.toString()
    return TodayActions(
        tick = { id, done -> app.scope.launch { app.store.tick(day, id, done) } },
        focusStart = { FocusService.start(app); started() },
        pause = { FocusService.pause(app) },
        resume = { FocusService.resume(app) },
        stop = { FocusService.stop(app) },
        fix = { Issue.fix(app, it) },
        choose = choose,
        open = open,
        updateNow = updateNow,
        updateLater = {
            val version = app.updates.available.value ?: 0
            app.scope.launch { app.store.updateSettings { it.copy(updateLater = version) } }
        },
        allowLocation = allowLocation,
        refreshWeather = { app.weather.refresh(force = true) },
    )
}
