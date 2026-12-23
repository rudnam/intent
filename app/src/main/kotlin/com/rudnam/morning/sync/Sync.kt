package com.rudnam.morning.sync

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import android.util.Log
import com.rudnam.morning.IntentApp
import com.rudnam.morning.alarm.Alarms
import com.rudnam.morning.focus.FocusService
import com.rudnam.morning.focus.FocusState
import com.rudnam.morning.focus.Phase
import com.rudnam.morning.model.AlarmSound
import com.rudnam.morning.model.Morning
import com.rudnam.morning.model.RoutineItem
import com.rudnam.morning.model.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.ZoneId

/**
 * The focus settings and routine the web shares. [routine] is null only in what the server
 * sends, when no device has sent a routine yet.
 */
@Serializable
data class SharedSettings(
    val label: String,
    val focusMinutes: Int,
    val breakMinutes: Int,
    val routine: List<RoutineItem>? = null,
    val timeZone: String? = null,
    val updatedAt: Long,
)

/**
 * The week's alarm as the server keeps it: set here, on the web or by Claude, newest wins.
 * [onPhone]: the phone has this version (it says so once it has set it).
 */
@Serializable
data class SharedAlarm(val alarms: List<Int?>, val skip: String? = null, val sound: String? = null, val updatedAt: Long, val onPhone: Boolean = false)

/** A running pomodoro as the server keeps it, on whichever device runs it. */
@Serializable
data class RemoteFocus(
    val phase: String,
    val startedAt: Long = 0,
    val endsAt: Long = 0,
    val paused: Boolean = false,
    val left: Long = 0,
    val number: Int = 0,
    val length: Long = 0,
    val label: String? = null,
    val device: String = "phone",
    /** When the session's first pomodoro started, the same until Stop. */
    val run: Long = 0,
    /** The last [run] stopped from elsewhere, as the server says. */
    val stopped: Long = 0,
    val updatedAt: Long = 0,
) {
    fun toState() = FocusState(
        phase = when (phase) { "focus" -> Phase.Focus; "break" -> Phase.Break; else -> Phase.Idle },
        startedAt = startedAt, endsAt = endsAt, paused = paused, left = left, number = number, length = length,
    )
}

@Serializable
private data class Changes(
    val rev: Long,
    val mornings: List<Morning> = emptyList(),
    val settings: SharedSettings? = null,
    val alarm: SharedAlarm? = null,
    val focus: RemoteFocus? = null,
)

@Serializable
private data class Received(val updatedAt: Long)

@Serializable
private data class AppToken(val token: String, val email: String)

/**
 * Keeps the phone in step with the web app at [SERVER]: sends each morning changed here
 * (the server merges it with the web's) and takes in what changed there. Signing in is
 * Google in the browser, which comes back to the app with a one-time code; the session
 * token stays in a preferences file left out of backups.
 */
class Sync(private val app: IntentApp) {
    private val prefs = app.getSharedPreferences("account", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }
    private val lock = Mutex()

    private val _email = MutableStateFlow(prefs.getString("email", null))
    /** Who's signed in, or null. */
    val email: StateFlow<String?> = _email.asStateFlow()

    private val _web = MutableStateFlow<RemoteFocus?>(null)
    /** A pomodoro running in the web app, to show here; null when there's none. */
    val web: StateFlow<RemoteFocus?> = _web.asStateFlow()

    private val token get() = prefs.getString("token", null)

    @OptIn(FlowPreview::class)
    fun start() {
        // Each change here goes out a moment later, batched.
        app.scope.launch {
            combine(app.store.mornings, app.store.settings) { _, _ -> }.debounce(800).collect { now() }
        }
        SyncWorker.schedule(app)
    }

    /** Sends what changed here, then takes in what changed there. Quiet when offline. */
    fun now() {
        if (token == null) return
        app.scope.launch { once() }
    }

    /** One sync, waited for; false when it didn't get through. Signed out, there is nothing to do. */
    suspend fun once(): Boolean {
        if (token == null) return true
        return lock.withLock { withContext(Dispatchers.IO) { runCatching { round() }.onFailure { Log.i(TAG, "sync: $it") }.isSuccess } }
    }

    private suspend fun round() {
        val p = app.store.pending()
        for (m in p.mornings) {
            val merged = json.decodeFromString<Morning>(call("PUT", "/api/mornings/${m.day}", json.encodeToString(m)))
            app.store.sent(m, merged)
        }
        p.settings?.let { s ->
            call("PUT", "/api/settings", json.encodeToString(shared(s)))
            app.store.settingsSent(s.updatedAt)
        }
        // The server answers with the alarm it keeps: ours, or a newer one from elsewhere.
        var alarm = p.alarm?.let { s ->
            json.decodeFromString<SharedAlarm>(call("PUT", "/api/alarm", json.encodeToString(SharedAlarm(s.alarms, s.skip, s.alarmSound, s.alarmsAt, onPhone = true))))
        }
        val c = json.decodeFromString<Changes>(call("GET", "/api/sync?after=${p.rev}&tz=${java.net.URLEncoder.encode(ZoneId.systemDefault().id, "UTF-8")}"))
        c.alarm?.let { if (it.updatedAt >= (alarm?.updatedAt ?: Long.MIN_VALUE)) alarm = it }
        // Before the rev moves on, so an alarm the server didn't hear the phone has comes again.
        alarm?.let { a -> takeAlarm(a) }
        app.store.received(
            c.rev, c.mornings,
            c.settings?.let { Settings(label = it.label, focusMinutes = it.focusMinutes, breakMinutes = it.breakMinutes, updatedAt = it.updatedAt) },
            c.settings?.routine,
        )
        c.focus?.let { f ->
            _web.value = f.takeIf { it.device == "web" && it.phase != "idle" }
            heedStop(f)
        }
    }

    /** Stops the timer here when its run was stopped from elsewhere (Claude); false when it wasn't. */
    private fun heedStop(server: RemoteFocus): Boolean {
        val mine = FocusService.current.value
        if (mine.phase == Phase.Idle || mine.run == 0L || server.stopped != mine.run) return false
        FocusService.stoppedElsewhere(app, server.startedAt)
        return true
    }

    /** Sets an alarm changed elsewhere, then tells the server the phone has it, so the web can say so. */
    private suspend fun takeAlarm(a: SharedAlarm) {
        if (app.store.receivedAlarm(a.alarms, a.skip, AlarmSound.of(a.sound), a.updatedAt)) Alarms.schedule(app, app.store.settingsNow())
        if (!a.onPhone && app.store.settingsNow().alarmsAt == a.updatedAt) {
            call("POST", "/api/alarm/received", json.encodeToString(Received(a.updatedAt)))
        }
    }

    private fun shared(s: Settings) = SharedSettings(s.label, s.focusMinutes, s.breakMinutes, s.routine, ZoneId.systemDefault().id, s.updatedAt)

    /** The phone's own pomodoro, so the web shows it too. */
    fun focus(f: FocusState, label: String) {
        if (token == null) return
        val body = RemoteFocus(
            phase = f.phase.name.lowercase(), startedAt = f.startedAt, endsAt = f.endsAt, paused = f.paused, left = f.left,
            number = f.number, length = f.length, label = label.ifBlank { null }, device = "phone", run = f.run, updatedAt = System.currentTimeMillis(),
        )
        if (f.phase != Phase.Idle) _web.value = null
        app.scope.launch(Dispatchers.IO) {
            runCatching {
                // The server answers with the timer it keeps, which says if this run was stopped meanwhile.
                val kept = json.decodeFromString<RemoteFocus>(call("PUT", "/api/focus", json.encodeToString(body)))
                if (heedStop(kept)) now()
            }.onFailure { Log.i(TAG, "focus: $it") }
        }
    }

    // ---------- Signing in ----------

    /** Opens Google sign-in in the browser; it comes back through [finishSignIn]. */
    fun signIn(c: Context) {
        val verifier = random()
        prefs.edit().putString("verifier", verifier).apply()
        val challenge = b64(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("$SERVER/api/auth/google?app_challenge=$challenge")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** The browser came back to [uri] (com.rudnam.morning://auth?code=…). */
    fun finishSignIn(uri: Uri) {
        val code = uri.getQueryParameter("code") ?: return
        val verifier = prefs.getString("verifier", null) ?: return
        app.scope.launch {
            val t = withContext(Dispatchers.IO) {
                runCatching {
                    json.decodeFromString<AppToken>(call("POST", "/api/auth/app-token", """{"code":${json.encodeToString(code)},"verifier":${json.encodeToString(verifier)}}""", auth = false))
                }.getOrNull()
            } ?: return@launch
            if (prefs.getString("email", null) != t.email) app.store.forgetServer()
            prefs.edit().putString("token", t.token).putString("email", t.email).remove("verifier").apply()
            _email.value = t.email
            now()
        }
    }

    fun signOut() {
        val t = token
        prefs.edit().remove("token").remove("email").apply()
        _email.value = null
        _web.value = null
        app.scope.launch {
            app.store.forgetServer()
            if (t != null) withContext(Dispatchers.IO) { runCatching { call("POST", "/api/auth/signout", null, bearer = t) } }
        }
    }

    // ---------- HTTP ----------

    private fun call(method: String, path: String, body: String? = null, auth: Boolean = true, bearer: String? = token): String {
        val c = URL(SERVER + path).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 10_000
            c.readTimeout = 15_000
            if (auth) c.setRequestProperty("Authorization", "Bearer $bearer")
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = c.responseCode
            if (code == 401 && auth) {
                // The session ended (signed out on the server, or a year old): sign in again.
                prefs.edit().remove("token").apply()
                _email.value = null
            }
            if (code !in 200..299) error("$method $path: HTTP $code")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    companion object {
        const val SERVER = "https://intent.rudnam.com"
        private const val TAG = "Sync"

        private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        private fun random() = ByteArray(32).also { SecureRandom().nextBytes(it) }.let(::b64)
    }
}
