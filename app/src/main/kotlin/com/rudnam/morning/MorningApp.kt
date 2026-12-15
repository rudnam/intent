package com.rudnam.morning

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Notification
import com.rudnam.morning.alarm.Alarms
import com.rudnam.morning.data.Store
import com.rudnam.morning.model.Settings
import com.rudnam.morning.update.Updates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The app's few long-lived objects (no DI framework: there are three). */
class MorningApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val store by lazy { Store(this) }
    val updates by lazy { Updates(this) }

    /** The settings as last read, for code that can't wait for DataStore (starting the timer). */
    val settings: StateFlow<Settings> by lazy { store.settings.stateIn(scope, SharingStarted.Eagerly, Settings()) }

    override fun onCreate() {
        super.onCreate()
        channels()
        settings
        // Cheap and idempotent: puts back the alarm after an update, a crash or a restore.
        scope.launch { Alarms.schedule(this@MorningApp, store.settingsNow()) }
    }

    private fun channels() {
        val nm = getSystemService(NotificationManager::class.java)
        val alarm = NotificationChannel(ALARM_CHANNEL, "Alarm", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(null, null) // the ring service plays the sound, rising, as an alarm
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        val focus = NotificationChannel(FOCUS_CHANNEL, "Focus timer", NotificationManager.IMPORTANCE_LOW)
        val chime = NotificationChannel(CHIME_CHANNEL, "End of a pomodoro or break", NotificationManager.IMPORTANCE_HIGH)
        val walk = NotificationChannel(WALK_CHANNEL, "Walk", NotificationManager.IMPORTANCE_LOW)
        nm.createNotificationChannels(listOf(alarm, focus, chime, walk))
    }

    companion object {
        const val ALARM_CHANNEL = "alarm"
        const val FOCUS_CHANNEL = "focus"
        const val CHIME_CHANNEL = "chime"
        const val WALK_CHANNEL = "walk"
    }
}
