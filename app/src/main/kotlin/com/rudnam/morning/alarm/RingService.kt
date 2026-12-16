package com.rudnam.morning.alarm

import com.rudnam.morning.model.words
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.content.ContextCompat
import com.rudnam.morning.IntentApp
import com.rudnam.morning.R
import com.rudnam.morning.ui.AlarmActivity
import com.rudnam.morning.ui.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Rings the alarm: the phone's alarm sound as an alarm (so it plays in silent mode and
 * Do Not Disturb), rising from quiet over 30 seconds, with vibration, and a full-screen
 * notification that opens [AlarmActivity] over the lock screen. There's no snooze.
 * Dismiss stops it; otherwise it stops by itself after 10 minutes.
 */
class RingService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var wake: PowerManager.WakeLock? = null
    private var startedAt = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stop()
            return START_NOT_STICKY
        }
        startForeground(NOTIFICATION, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        if (!ringing.value) ring()
        return START_NOT_STICKY
    }

    private fun notification(): Notification {
        val full = PendingIntent.getActivity(
            this, 10, Intent(this, AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val dismiss = PendingIntent.getActivity(
            this, 11, Intent(this, MainActivity::class.java).setAction(MainActivity.ACTION_DISMISS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Builder(this, IntentApp.ALARM_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_sun)
            .setContentTitle(words.alarm)
            .setContentText(words.dismissOpens)
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setFullScreenIntent(full, true)
            .setContentIntent(full)
            .addAction(Notification.Action.Builder(null, words.dismiss, dismiss).build())
            .build()
    }

    private fun ring() {
        ringing.value = true
        startedAt = SystemClock.uptimeMillis()
        wake = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "morning:alarm")
            .apply { acquire(MAX_MS + 5_000) }
        vibrate()
        sound()
        main.postDelayed({ stop() }, MAX_MS)
    }

    private fun vibrator(): Vibrator =
        if (Build.VERSION.SDK_INT >= 31) {
            getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }

    private fun vibrate() {
        val pattern = VibrationEffect.createWaveform(longArrayOf(0, 700, 900), 0)
        if (Build.VERSION.SDK_INT >= 33) {
            vibrator().vibrate(pattern, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            vibrator().vibrate(pattern, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        }
    }

    private fun sound() {
        val uri = RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: return
        player = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                setDataSource(this@RingService, uri)
                isLooping = true
                setVolume(QUIET, QUIET)
                prepare()
                start()
            }
        }.getOrNull()
        rise()
    }

    /** Raises the volume from [QUIET] to full over [RISE_MS], once a second. */
    private fun rise() {
        val p = player ?: return
        val t = (SystemClock.uptimeMillis() - startedAt).toFloat() / RISE_MS
        val v = (QUIET + (1 - QUIET) * t).coerceAtMost(1f)
        runCatching { p.setVolume(v, v) }
        if (v < 1f) main.postDelayed({ rise() }, 1_000)
    }

    private fun stop() {
        main.removeCallbacksAndMessages(null)
        player?.let { runCatching { it.stop() }; it.release() }
        player = null
        vibrator().cancel()
        wake?.takeIf { it.isHeld }?.release()
        wake = null
        ringing.value = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (ringing.value) stop()
        super.onDestroy()
    }

    companion object {
        private const val NOTIFICATION = 1
        private const val MAX_MS = 10 * 60 * 1000L
        private const val RISE_MS = 30_000L
        private const val QUIET = 0.08f
        private const val ACTION_STOP = "com.rudnam.morning.STOP_RING"

        private val ringing = MutableStateFlow(false)
        val isRinging: StateFlow<Boolean> = ringing.asStateFlow()

        fun start(c: Context) = ContextCompat.startForegroundService(c, Intent(c, RingService::class.java))

        /** Dismiss: stops the ringing and notes the time on today's morning. Only from the app in the foreground. */
        fun dismiss(app: IntentApp) {
            if (!ringing.value) return
            val now = System.currentTimeMillis()
            app.startService(Intent(app, RingService::class.java).setAction(ACTION_STOP))
            app.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION)
            app.scope.launch { app.store.updateMorningAt(now) { it.copy(dismissedAt = it.dismissedAt ?: now) } }
        }
    }
}
