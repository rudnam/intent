package com.rudnam.morning.focus

import com.rudnam.morning.model.words
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.rudnam.morning.IntentApp
import com.rudnam.morning.R
import com.rudnam.morning.model.Days
import com.rudnam.morning.model.Pomodoro
import com.rudnam.morning.ui.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class Phase { Idle, Focus, Break }

/** The running timer. [number] counts the pomodoros of this session, from 1. Times are epoch millis. */
data class FocusState(
    val phase: Phase = Phase.Idle,
    val startedAt: Long = 0,
    val endsAt: Long = 0,
    val paused: Boolean = false,
    /** Time left when paused. */
    val left: Long = 0,
    val number: Int = 0,
    val length: Long = 0,
    /** When the session's first pomodoro started: the same until Stop. */
    val run: Long = 0,
    /** What the current pomodoro is on. */
    val label: String = "",
) {
    /** Never more than the length: a screen clock a moment behind would otherwise show 25:01. */
    fun remaining(now: Long): Long = (if (paused) left else endsAt - now).coerceIn(0, length)
}

/**
 * Pomodoros: focus, a break, focus again, until Stop. Runs as a foreground service so the
 * timer keeps going with the screen off, holding a partial wake lock for one phase at a
 * time so the end of each phase chimes on time. Each pomodoro is written to today's
 * morning when it starts and when it ends.
 */
class FocusService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val tick = Any()
    private var wake: PowerManager.WakeLock? = null
    private val app get() = application as IntentApp

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            START -> begin(intent.getStringExtra(LABEL))
            PAUSE -> pause()
            RESUME -> resume()
            STOP -> finish(intent.getLongExtra(ENDED, 0))
        }
        if (state.value.phase == Phase.Idle) stopSelf()
        return START_NOT_STICKY
    }

    /** Starts a session, on [label] when given, which the next ones are on too. */
    private fun begin(label: String?) {
        if (state.value.phase != Phase.Idle) return
        if (label != null) app.scope.launch { app.store.updateSettings { it.copy(label = label) } }
        startFocus(1, label ?: app.settings.value.label)
        chime(IntentApp.START_CHANNEL, words.pomodoro(1), words.until(Days.time(state.value.endsAt)))
    }

    private fun startFocus(number: Int, label: String = app.settings.value.label) {
        val now = System.currentTimeMillis()
        val s = app.settings.value
        val length = s.focusMinutes * MINUTE
        state.value = FocusState(Phase.Focus, startedAt = now, endsAt = now + length, number = number, length = length, run = if (number == 1) now else state.value.run, label = label.trim())
        show()
        app.scope.launch {
            val lbl = label.trim().ifBlank { null }
            app.store.updateMorningAt(now) { m ->
                m.copy(label = m.label ?: lbl, pomodoros = m.pomodoros + Pomodoro(now, label = lbl))
            }
        }
        arm()
    }

    private fun startBreak() {
        val now = System.currentTimeMillis()
        val length = app.settings.value.breakMinutes * MINUTE
        state.value = state.value.copy(phase = Phase.Break, startedAt = now, endsAt = now + length, length = length)
        show()
        arm()
    }

    /** The current phase ran its full length. */
    private fun phaseEnded() {
        val s = state.value
        val now = System.currentTimeMillis()
        if (s.phase == Phase.Focus) {
            endPomodoro(s.startedAt, now, done = true)
            startBreak()
            chime(IntentApp.END_CHANNEL, words.pomodoroDone(s.number), words.breakUntil(Days.time(state.value.endsAt)))
        } else if (s.phase == Phase.Break) {
            startFocus(s.number + 1)
            chime(IntentApp.START_CHANNEL, words.pomodoro(s.number + 1), words.until(Days.time(state.value.endsAt)))
        }
    }

    private fun pause() {
        val s = state.value
        if (s.phase == Phase.Idle || s.paused) return
        main.removeCallbacksAndMessages(tick)
        release()
        state.value = s.copy(paused = true, left = s.remaining(System.currentTimeMillis()))
        show()
    }

    private fun resume() {
        val s = state.value
        if (!s.paused) return
        state.value = s.copy(paused = false, endsAt = System.currentTimeMillis() + s.left)
        show()
        arm()
    }

    /**
     * Stop: a pomodoro cut short stays in the log as unfinished. The one that started at
     * [ended] was already ended elsewhere, so its end there stands.
     */
    private fun finish(ended: Long) {
        val s = state.value
        if (s.phase == Phase.Focus && s.startedAt != ended) endPomodoro(s.startedAt, System.currentTimeMillis(), done = false)
        main.removeCallbacksAndMessages(tick)
        release()
        state.value = FocusState()
        app.sync.focus(state.value, "")
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    private fun endPomodoro(start: Long, end: Long, done: Boolean) {
        app.scope.launch {
            app.store.updateMorningAt(start) { m ->
                m.copy(pomodoros = m.pomodoros.map { if (it.start == start) it.copy(end = end, done = done) else it })
            }
        }
    }

    /** Wakes up at the end of the phase, holding the CPU awake until then. */
    private fun arm() {
        main.removeCallbacksAndMessages(tick)
        val left = state.value.remaining(System.currentTimeMillis())
        release()
        wake = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "morning:focus")
            .apply { acquire(left + 60_000) }
        main.postAtTime({ phaseEnded() }, tick, SystemClock.uptimeMillis() + left)
    }

    private fun release() {
        wake?.takeIf { it.isHeld }?.release()
        wake = null
    }

    private fun action(name: String, what: String, code: Int) = Notification.Action.Builder(
        null, name, PendingIntent.getService(this, code, Intent(this, FocusService::class.java).setAction(what), PendingIntent.FLAG_IMMUTABLE),
    ).build()

    private fun show() {
        val s = state.value
        app.sync.focus(s, s.label)
        val open = PendingIntent.getActivity(
            this, 20, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val label = s.label.ifBlank { null }
        val title = if (s.phase == Phase.Break) words.focusBreak else listOfNotNull(words.focus, label).joinToString(" · ")
        val text = when {
            s.paused -> words.pausedLeft(clock(s.left))
            s.phase == Phase.Break -> words.nextPomodoroAt(s.number + 1, Days.time(s.endsAt))
            else -> words.pomodoroUntil(s.number, Days.time(s.endsAt))
        }
        val n = Notification.Builder(this, IntentApp.FOCUS_CHANNEL)
            // A cup in a break, the sun in focus: the status-bar chip shows only the icon and the time.
            .setSmallIcon(if (s.phase == Phase.Break) R.drawable.ic_stat_break else R.drawable.ic_stat_sun)
            .setColor(if (s.phase == Phase.Break) 0xFF9CC9B4.toInt() else 0xFFFF9473.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(!s.paused)
            .setUsesChronometer(!s.paused)
            .setChronometerCountDown(true)
            .setWhen(s.endsAt)
            .setContentIntent(open)
            .addAction(if (s.paused) action(words.resume, RESUME, 21) else action(words.pause, PAUSE, 22))
            .addAction(action(words.stop, STOP, 23))
            .liveUpdate(chip = if (s.paused) words.paused else null) // the countdown in the status bar
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION, n)
        }
    }

    /** The start or end sound, as a short notice that shows on the lock screen too. */
    private fun chime(channel: String, title: String, text: String) {
        val n = Notification.Builder(this, channel)
            .setSmallIcon(R.drawable.ic_stat_sun)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentTitle(title)
            .setContentText(text)
            .setTimeoutAfter(60_000)
            .setAutoCancel(true)
            .build()
        getSystemService(NotificationManager::class.java).notify(CHIME, n)
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        release()
        super.onDestroy()
    }

    companion object {
        private const val NOTIFICATION = 2
        private const val CHIME = 3
        private const val MINUTE = 60_000L
        private const val START = "com.rudnam.morning.FOCUS_START"
        private const val PAUSE = "com.rudnam.morning.FOCUS_PAUSE"
        private const val RESUME = "com.rudnam.morning.FOCUS_RESUME"
        private const val STOP = "com.rudnam.morning.FOCUS_STOP"
        private const val ENDED = "ended"
        private const val LABEL = "label"

        private val state = MutableStateFlow(FocusState())
        val current: StateFlow<FocusState> = state.asStateFlow()

        /** Starts a pomodoro, on [label] or else on what the settings say; nothing when one is running. */
        fun start(c: Context, label: String? = null) =
            ContextCompat.startForegroundService(c, Intent(c, FocusService::class.java).setAction(START).putExtra(LABEL, label))
        fun pause(c: Context) = c.startService(Intent(c, FocusService::class.java).setAction(PAUSE))
        fun resume(c: Context) = c.startService(Intent(c, FocusService::class.java).setAction(RESUME))
        fun stop(c: Context) = c.startService(Intent(c, FocusService::class.java).setAction(STOP))

        /** Stops a timer the server says was stopped elsewhere, during the phase that began at [startedAt]. */
        fun stoppedElsewhere(c: Context, startedAt: Long) =
            c.startService(Intent(c, FocusService::class.java).setAction(STOP).putExtra(ENDED, startedAt))

        /** "13:42", rounded down: a fresh 25-minute pomodoro reads 25:00, then 24:59. */
        fun clock(ms: Long): String {
            val s = ms.coerceAtLeast(0) / 1000
            return "%d:%02d".format(s / 60, s % 60)
        }
    }
}
