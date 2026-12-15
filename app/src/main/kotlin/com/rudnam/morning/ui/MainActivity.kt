package com.rudnam.morning.ui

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
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.rudnam.morning.MorningApp
import com.rudnam.morning.R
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
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZonedDateTime

class MainActivity : ComponentActivity() {
    private val app get() = application as MorningApp
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handle(intent)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent { MorningTheme { Main(app) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        if (intent?.action == ACTION_DISMISS) RingService.dismiss(app)
    }

    companion object {
        const val ACTION_DISMISS = "com.rudnam.morning.DISMISS"
    }
}

private enum class Tab(val title: String, val icon: Int) {
    Today("Today", R.drawable.ic_tab_today),
    Log("Log", R.drawable.ic_tab_log),
    Settings("Settings", R.drawable.ic_tab_settings),
}

/** The settings with one weekday's alarm changed, and the alarm set again. */
private fun MorningApp.saveSettings(change: (Settings) -> Settings) {
    scope.launch { Alarms.schedule(this@saveSettings, store.updateSettings(change)) }
}

@Composable
private fun Main(app: MorningApp) {
    val settings by app.settings.collectAsStateWithLifecycle()
    val mornings by app.store.mornings.collectAsStateWithLifecycle(emptyList())
    val focus by FocusService.current.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<LocalDate?>(null) }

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
            launch { app.updates.check() }
            Alarms.schedule(app, app.store.settingsNow())
        }
    }
    val available by app.updates.available.collectAsStateWithLifecycle()
    val activity = LocalActivity.current

    val today = Days.of(now)
    val zNow = ZonedDateTime.now()
    val next = Schedule.next(settings, zNow)

    Scaffold(
        containerColor = Palette.Ground,
        bottomBar = {
            NavigationBar(containerColor = Palette.Ground, tonalElevation = 0.dp) {
                Tab.entries.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Icon(painterResource(t.icon), null, Modifier.size(24.dp)) },
                        label = { Text(t.title) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Palette.Accent,
                            selectedTextColor = Palette.Ink,
                            indicatorColor = Palette.Accent.copy(alpha = 0.14f),
                            unselectedIconColor = Palette.Dim,
                            unselectedTextColor = Palette.Dim,
                        ),
                    )
                }
            }
        },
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
                                if (Days.of(it.toInstant().toEpochMilli()) == today) "Alarm ${Days.time(it.toInstant().toEpochMilli())}"
                                else "Next alarm ${Days.WEEKDAYS[Days.weekdayIndex(it.toLocalDate())]} ${Days.time(it.toInstant().toEpochMilli())}"
                            },
                            issues = issues,
                            // Not during a pomodoro: the update restarts the app, which would end it.
                            update = available
                                ?.takeIf { it > settings.updateLater && focus.phase == Phase.Idle }
                                ?.let(Updates::name),
                        ),
                        todayActions(app, today, openSettings = { tab = Tab.Settings.ordinal }) {
                            activity?.let { a -> app.scope.launch { if (!app.updates.start(a)) a.openPlayPage() } }
                        },
                    )
                    Tab.Log -> LogScreen(LogRows.build(mornings, today), today) { editing = it }
                    Tab.Settings -> SettingsScreen(
                        settings,
                        next = next?.let { "${Days.label(it.toLocalDate())}, ${Days.time(it.toInstant().toEpochMilli())}" },
                        skipping = settings.skip?.let { Days.label(LocalDate.parse(it)) },
                        a = SettingsActions(
                            alarm = { i, m -> app.saveSettings { s -> s.copy(alarms = s.alarms.toMutableList().also { it[i] = m }, skip = null) } },
                            label = { l -> app.saveSettings { it.copy(label = l) } },
                            focusMinutes = { m -> app.saveSettings { it.copy(focusMinutes = m) } },
                            breakMinutes = { m -> app.saveSettings { it.copy(breakMinutes = m) } },
                            skipNext = { on -> app.saveSettings { Schedule.skipNext(it, ZonedDateTime.now(), on) } },
                        ),
                    )
                }
            }
        }
    }

    editing?.let { day ->
        EditDay(
            day, mornings.firstOrNull { it.day == day.toString() },
            onSave = { m -> app.scope.launch { app.store.updateMorning(day.toString()) { m } }; editing = null },
            onDismiss = { editing = null },
        )
    }
}

/** Morning's Play Store page, for when Play's update screen has nothing to offer after all. */
private fun Activity.openPlayPage() {
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, "https://play.google.com/store/apps/details?id=$packageName".toUri())) }
}

private fun todayActions(app: MorningApp, today: LocalDate, openSettings: () -> Unit, updateNow: () -> Unit): TodayActions {
    val day = today.toString()
    fun update(change: (com.rudnam.morning.model.Morning) -> com.rudnam.morning.model.Morning) =
        app.scope.launch { app.store.updateMorning(day, change) }
    return TodayActions(
        walkStart = { val t = System.currentTimeMillis(); update { it.copy(walkStart = t, walkEnd = null, walkSkipped = false) } },
        walkDone = { val t = System.currentTimeMillis(); update { it.copy(walkEnd = t) } },
        walkSkip = { update { it.copy(walkSkipped = true, walkStart = null, walkEnd = null) } },
        walkUndo = { update { it.copy(walkSkipped = false) } },
        focusStart = { FocusService.start(app) },
        pause = { FocusService.pause(app) },
        resume = { FocusService.resume(app) },
        stop = { FocusService.stop(app) },
        fix = { Issue.fix(app, it) },
        setLabel = openSettings,
        updateNow = updateNow,
        updateLater = {
            val version = app.updates.available.value ?: 0
            app.scope.launch { app.store.updateSettings { it.copy(updateLater = version) } }
        },
    )
}
