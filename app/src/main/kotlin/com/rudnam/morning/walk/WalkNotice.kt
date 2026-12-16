package com.rudnam.morning.walk

import com.rudnam.morning.model.words
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.rudnam.morning.IntentApp
import com.rudnam.morning.R
import com.rudnam.morning.model.Days
import com.rudnam.morning.ui.MainActivity
import kotlinx.coroutines.launch

/**
 * Asks Android 16 (QPR2, API 36.1) to show an ongoing notification as a Live Update: a chip in the
 * status bar, as Maps shows a route. [chip] replaces the timer in it. The phone decides, and the
 * user can turn it off per app; older phones show the notification as before.
 */
fun Notification.Builder.liveUpdate(chip: String? = null): Notification.Builder = apply {
    if (Build.VERSION.SDK_INT >= 36 && Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.BAKLAVA_1) {
        setRequestPromotedOngoing(true)
        chip?.let { setShortCriticalText(it) }
    }
}

/**
 * The walk while it lasts: an ongoing notification counting up from Start, with Done on it, so the
 * walk can end without unlocking the phone. Nothing runs in the background; the clock is Android's.
 */
object WalkNotice {
    private const val ID = 4
    const val DONE = "com.rudnam.morning.WALK_DONE"
    private const val DAY = "day"

    fun show(context: Context, day: String, start: Long) {
        val open = PendingIntent.getActivity(
            context, 30, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val done = PendingIntent.getBroadcast(
            context, 31, Intent(context, WalkReceiver::class.java).setAction(DONE).putExtra(DAY, day),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = Notification.Builder(context, IntentApp.WALK_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_sun)
            .setContentTitle(words.walk)
            .setContentText(words.since(Days.time(start)))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setWhen(start)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, words.done, done).build())
            .liveUpdate()
            .build()
        runCatching { context.getSystemService(NotificationManager::class.java).notify(ID, n) }
    }

    fun hide(context: Context) = context.getSystemService(NotificationManager::class.java).cancel(ID)

    internal fun day(intent: Intent): String? = intent.getStringExtra(DAY)
}

/** Done on the walk's notification: stamps the end, as the button in the app does. */
class WalkReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != WalkNotice.DONE) return
        val day = WalkNotice.day(intent) ?: return
        val app = context.applicationContext as IntentApp
        val end = System.currentTimeMillis()
        WalkNotice.hide(context)
        val pending = goAsync()
        app.scope.launch {
            try {
                app.store.updateMorning(day) { if (it.walkStart != null && it.walkEnd == null) it.copy(walkEnd = end) else it }
            } finally {
                pending.finish()
            }
        }
    }
}
