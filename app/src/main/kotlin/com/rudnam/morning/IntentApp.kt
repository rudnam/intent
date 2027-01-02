package com.rudnam.morning

import com.rudnam.morning.model.words
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.media.AudioAttributes
import android.net.Uri
import com.rudnam.morning.data.Store
import com.rudnam.morning.focus.FocusService
import com.rudnam.morning.model.Settings
import com.rudnam.morning.sync.Sync
import com.rudnam.morning.update.Updates
import com.rudnam.morning.weather.WeatherRepo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import com.rudnam.morning.widget.Widgets

/** The app's few long-lived objects (no DI framework: there are four). */
class IntentApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val store by lazy { Store(this) }
    val updates by lazy { Updates(this) }
    val sync by lazy { Sync(this) }
    val weather by lazy { WeatherRepo(this) }

    /** The settings as last read, for code that can't wait for DataStore (starting the timer). */
    val settings: StateFlow<Settings> by lazy { store.settings.stateIn(scope, SharingStarted.Eagerly, Settings()) }

    override fun onCreate() {
        super.onCreate()
        channels()
        settings
        sync.start()
        cancelOldAlarm()
        // The widgets show the habits, the week and the timer: redraw them whenever any changes,
        // from the app, a widget, or a sync that brought in the web's.
        scope.launch {
            combine(store.settings.map { it.routine }, store.mornings, FocusService.current) { habits, mornings, focus -> Triple(habits, mornings, focus) }
                .distinctUntilChanged().drop(1).collect { Widgets.update(this@IntentApp) }
        }
        Widgets.scheduleDayStart(this)
    }

    /** Versions before the alarm was removed may have left one set, which would still show in the status bar. */
    private fun cancelOldAlarm() {
        val old = Intent().setClassName(this, "com.rudnam.morning.alarm.AlarmReceiver")
        getSystemService(AlarmManager::class.java).cancel(PendingIntent.getBroadcast(this, 0, old, PendingIntent.FLAG_IMMUTABLE))
    }

    private fun channels() {
        val nm = getSystemService(NotificationManager::class.java)
        val focus = NotificationChannel(FOCUS_CHANNEL, words.channelFocus, NotificationManager.IMPORTANCE_LOW)
        // A channel's sound is fixed once made, so the two sounds get channels of their own.
        // High importance with public visibility: they sound, buzz and show on a locked phone.
        fun bell(id: String, name: String, sound: Int, buzz: LongArray) = NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(
                Uri.parse("android.resource://$packageName/$sound"),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
            )
            enableVibration(true)
            vibrationPattern = buzz
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        val starts = bell(START_CHANNEL, words.channelStart, R.raw.start, longArrayOf(0, 120))
        val ends = bell(END_CHANNEL, words.channelEnd, R.raw.end, longArrayOf(0, 120, 110, 120))
        nm.deleteNotificationChannel("chime") // the old single sound
        nm.deleteNotificationChannel("walk") // the walk's, from before the routine replaced it
        nm.deleteNotificationChannel("alarm") // the morning alarm's, from before it was removed
        nm.createNotificationChannels(listOf(focus, starts, ends))
    }

    companion object {
        const val FOCUS_CHANNEL = "focus"
        const val START_CHANNEL = "pomodoro_start"
        const val END_CHANNEL = "pomodoro_end"
    }
}
