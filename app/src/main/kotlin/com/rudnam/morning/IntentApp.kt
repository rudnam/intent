package com.rudnam.morning

import com.rudnam.morning.model.words
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Notification
import android.media.AudioAttributes
import android.net.Uri
import com.rudnam.morning.alarm.Alarms
import com.rudnam.morning.data.Store
import com.rudnam.morning.model.Settings
import com.rudnam.morning.sync.Sync
import com.rudnam.morning.update.Updates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The app's few long-lived objects (no DI framework: there are four). */
class IntentApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val store by lazy { Store(this) }
    val updates by lazy { Updates(this) }
    val sync by lazy { Sync(this) }

    /** The settings as last read, for code that can't wait for DataStore (starting the timer). */
    val settings: StateFlow<Settings> by lazy { store.settings.stateIn(scope, SharingStarted.Eagerly, Settings()) }

    override fun onCreate() {
        super.onCreate()
        channels()
        settings
        sync.start()
        // Cheap and idempotent: puts back the alarm after an update, a crash or a restore.
        scope.launch { Alarms.schedule(this@IntentApp, store.settingsNow()) }
    }

    private fun channels() {
        val nm = getSystemService(NotificationManager::class.java)
        val alarm = NotificationChannel(ALARM_CHANNEL, words.alarm, NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(null, null) // the ring service plays the sound, rising, as an alarm
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        val focus = NotificationChannel(FOCUS_CHANNEL, words.channelFocus, NotificationManager.IMPORTANCE_LOW)
        val walk = NotificationChannel(WALK_CHANNEL, words.walk, NotificationManager.IMPORTANCE_LOW)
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
        nm.createNotificationChannels(listOf(alarm, focus, starts, ends, walk))
    }

    companion object {
        const val ALARM_CHANNEL = "alarm"
        const val FOCUS_CHANNEL = "focus"
        const val START_CHANNEL = "pomodoro_start"
        const val END_CHANNEL = "pomodoro_end"
        const val WALK_CHANNEL = "walk"
    }
}
