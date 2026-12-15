package com.rudnam.morning.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.rudnam.morning.MorningApp
import com.rudnam.morning.model.Schedule
import com.rudnam.morning.model.Settings
import com.rudnam.morning.ui.MainActivity
import kotlinx.coroutines.launch
import java.time.ZonedDateTime

/**
 * The 5:00 alarm. It's set with setAlarmClock: the system treats it as the user's alarm
 * clock, so it fires on time in Doze and shows in the status bar. Only the next one is
 * ever set; ringing sets the one after.
 */
object Alarms {
    private fun fire(c: Context) = PendingIntent.getBroadcast(
        c, 0, Intent(c, AlarmReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Whether Android lets the app set exact alarms (always on 33+ with USE_EXACT_ALARM; a setting on 31–32). */
    fun allowed(c: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || c.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    /** Sets the next alarm from [s], replacing any set before. Returns when it rings, or null when none is set. */
    fun schedule(c: Context, s: Settings, now: ZonedDateTime = ZonedDateTime.now()): ZonedDateTime? {
        val am = c.getSystemService(AlarmManager::class.java)
        am.cancel(fire(c))
        val at = Schedule.next(s, now) ?: return null
        if (!allowed(c)) return null
        val show = PendingIntent.getActivity(c, 1, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        am.setAlarmClock(AlarmManager.AlarmClockInfo(at.toInstant().toEpochMilli(), show), fire(c))
        return at
    }
}

/** The alarm going off: rings, notes the time on today's morning, and sets tomorrow's. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as MorningApp
        val now = System.currentTimeMillis()
        RingService.start(app)
        val pending = goAsync()
        app.scope.launch {
            try {
                app.store.updateMorningAt(now) { it.copy(alarmAt = it.alarmAt ?: now) }
                // A minute ahead, so an alarm delivered a moment early can't pick itself again.
                Alarms.schedule(app, app.store.settingsNow(), ZonedDateTime.now().plusMinutes(1))
            } finally {
                pending.finish()
            }
        }
    }
}

/** Puts the alarm back after a restart, an update, a clock or time-zone change, or a permission change. */
class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in ACTIONS) return
        val app = context.applicationContext as MorningApp
        val pending = goAsync()
        app.scope.launch {
            try {
                Alarms.schedule(app, app.store.settingsNow())
            } finally {
                pending.finish()
            }
        }
    }
}

private val ACTIONS = setOf(
    Intent.ACTION_BOOT_COMPLETED,
    Intent.ACTION_MY_PACKAGE_REPLACED,
    Intent.ACTION_TIME_CHANGED,
    Intent.ACTION_TIMEZONE_CHANGED,
    AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
)
