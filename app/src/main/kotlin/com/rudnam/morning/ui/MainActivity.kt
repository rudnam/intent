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
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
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
import com.rudnam.morning.focus.FocusService
import com.rudnam.morning.focus.Phase
import com.rudnam.morning.model.Days
import com.rudnam.morning.model.LogRows
import com.rudnam.morning.model.Settings
import com.rudnam.morning.update.Updates
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    private val app get() = application as IntentApp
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
        intent?.data?.takeIf { it.scheme == packageName && it.host == "auth" }?.let { app.sync.finishSignIn(it) }
    }
}

private enum class Tab {
    Today, Log, Review, Settings;

    val title: String get() = when (this) { Today -> words.today; Log -> words.log; Review -> words.review; Settings -> words.settings }
}

private sealed interface RootView {
    data object Tabs : RootView
    data class Journal(val day: String) : RootView
    data object Focusing : RootView
}

private fun IntentApp.saveSettings(change: (Settings) -> Settings) {
    scope.launch { store.updateSettings(change) }
}

@Composable
private fun Main(app: IntentApp, onRequestLocation: () -> Unit) {
    val settings by app.settings.collectAsStateWithLifecycle()
    val mornings by app.store.mornings.collectAsStateWithLifecycle(null)
    val days = mornings.orEmpty()
    val focus by FocusService.current.collectAsStateWithLifecycle()
    val webFocus by app.sync.web.collectAsStateWithLifecycle()
    val email by app.sync.email.collectAsStateWithLifecycle()
    val weather by app.weather.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var choosing by remember { mutableStateOf(false) }
    var timeSpent by rememberSaveable { mutableStateOf(false) }
    // The running pomodoro opens full screen; back (or "Today") goes to the tabs, the card opens it again.
    var focusOpen by rememberSaveable { mutableStateOf(false) }
    // The day open in the log, still open on the way back from its journal page, with the log where it was.
    var editing by remember { mutableStateOf<LocalDate?>(null) }
    val logList = rememberLazyListState()
    // The day being written about: the one it was opened on, even when 04:00 passes meanwhile.
    var writing by rememberSaveable { mutableStateOf<String?>(null) }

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
        journal = { writing = today.toString() },
        updateNow = { activity?.let { a -> app.scope.launch { if (!app.updates.start(a)) a.openPlayPage() } } },
    )

    val rootView = when {
        writing != null && mornings != null -> RootView.Journal(writing!!)
        focus.phase != Phase.Idle && focusOpen -> RootView.Focusing
        else -> RootView.Tabs
    }

    AnimatedContent(
        targetState = rootView,
        transitionSpec = {
            (slideInVertically(Motion.spatialSlow()) { it / 18 } + fadeIn(Motion.effects())) togetherWith
                fadeOut(Motion.effectsFast())
        },
        label = "root",
    ) { view ->
        when (view) {
            is RootView.Journal -> {
                val stored = mornings ?: emptyList()
                val m = stored.firstOrNull { it.day == view.day }
                JournalScreen(
                    LocalDate.parse(view.day), m?.journal,
                    onWrite = { text, mood -> app.scope.launch { app.store.write(view.day, text, mood) } },
                    onClose = { writing = null },
                    morning = m,
                    routine = settings.routine,
                )
            }
            RootView.Focusing -> FocusingScreen(focus, settings.label, now, actions) { focusOpen = false }
            RootView.Tabs -> Scaffold(
                containerColor = Palette.Ground,
                bottomBar = { Tabs(Tab.entries.map { it.title }, tab) { tab = it } },
            ) { pad ->
                Box(Modifier.fillMaxSize().padding(pad)) {
                    AnimatedContent(
                        targetState = tab,
                        transitionSpec = {
                            // Slides a short way in the direction of the tab, fading through: you see where you went without a big swoosh.
                            val dir = if (targetState > initialState) 1 else -1
                            (slideInHorizontally(Motion.slide) { dir * it / 10 } + fadeIn(Motion.effects())) togetherWith
                                (slideOutHorizontally(Motion.slide) { -dir * it / 14 } + fadeOut(Motion.effectsFast()))
                        },
                        label = "tab",
                    ) { t ->
                        when (Tab.entries[t]) {
                            Tab.Today -> TodayScreen(
                                TodayState(
                                    today = today,
                                    morning = days.firstOrNull { it.day == today.toString() },
                                    yesterday = days.firstOrNull { it.day == today.minusDays(1).toString() },
                                    settings = settings,
                                    focus = focus,
                                    now = now,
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
                                transitionSpec = { (fadeIn(Motion.effects()) + slideInHorizontally(Motion.slide) { (if (targetState) 1 else -1) * it / 12 }) togetherWith fadeOut(Motion.effectsFast()) },
                                label = "timeSpent",
                            ) { open ->
                                if (open) TimeSpentScreen(days, today) { timeSpent = false }
                                else LogScreen(LogRows.build(days, today), today, logList, onTimeSpent = { tab = Tab.Review.ordinal }) { editing = it }
                            }
                            Tab.Review -> ReviewScreen(days, settings.routine, today)
                            Tab.Settings -> SettingsScreen(
                                settings,
                                a = SettingsActions(
                                    label = { l -> app.saveSettings { it.copy(label = l) } },
                                    focusMinutes = { m -> app.saveSettings { it.copy(focusMinutes = m) } },
                                    breakMinutes = { m -> app.saveSettings { it.copy(breakMinutes = m) } },
                                    routine = { items -> app.saveSettings { it.copy(routine = items) } },
                                    signIn = { activity?.let { app.sync.signIn(it) } },
                                    signOut = { app.sync.signOut() },
                                ),
                                email = email,
                            )
                        }
                    }
                }
            }
        }
    }

    if (choosing) {
        StartSheet(
            label = settings.label,
            minutes = settings.focusMinutes,
            recent = recentLabels(days),
            onLabel = { l -> app.saveSettings { it.copy(label = l) } },
            onMinutes = { m -> app.saveSettings { it.copy(focusMinutes = m) } },
            onStart = { choosing = false; actions.focusStart() },
            onDismiss = { choosing = false },
        )
    }

    editing?.let { day ->
        EditDay(
            day, days.firstOrNull { it.day == day.toString() }, settings.routine,
            onSave = { ticks, deleted ->
                if (ticks.isNotEmpty() || deleted.isNotEmpty()) {
                    app.scope.launch { app.store.updateMorning(day.toString()) { it.copy(routine = it.routine + ticks).delete(deleted) } }
                }
                // Deleting the pomodoro that is running stops the timer too.
                val running = FocusService.current.value
                if (running.phase == Phase.Focus && running.startedAt in deleted) FocusService.stop(app)
                editing = null
            },
            onJournal = { ticks ->
                // Ticks made so far are kept; pomodoros are only ever deleted by Save.
                if (ticks.isNotEmpty()) app.scope.launch { app.store.updateMorning(day.toString()) { it.copy(routine = it.routine + ticks) } }
                writing = day.toString()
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
    journal: () -> Unit,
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
        journal = journal,
        refreshWeather = { app.weather.refresh(force = true) },
    )
}
