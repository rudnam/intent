package com.rudnam.morning.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.rudnam.morning.model.Days
import com.rudnam.morning.model.Morning
import com.rudnam.morning.model.Settings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

private val Context.store by preferencesDataStore("morning")

/**
 * Everything the app keeps, on the phone only: the settings and one record per morning.
 * A year of mornings is a few dozen kilobytes of JSON, so it lives in one DataStore file,
 * which Android's Auto Backup copies to the user's Google account.
 */
class Store(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val settingsKey = stringPreferencesKey("settings")
    private val morningsKey = stringPreferencesKey("mornings")
    /** Days changed here and not yet sent to the server. */
    private val dirtyKey = stringSetPreferencesKey("dirty")
    private val revKey = longPreferencesKey("rev")
    private val settingsSentKey = longPreferencesKey("settingsSent")
    /** The alarmsAt last sent to (or taken from) the server; absent until the alarm was first shared. */
    private val alarmSentKey = longPreferencesKey("alarmSent")

    private fun settingsOf(p: Preferences): Settings =
        p[settingsKey]?.let { runCatching { json.decodeFromString<Settings>(it) }.getOrNull() } ?: Settings()

    private fun morningsOf(p: Preferences): List<Morning> =
        p[morningsKey]?.let { runCatching { json.decodeFromString<List<Morning>>(it) }.getOrNull() } ?: emptyList()

    val settings: Flow<Settings> = context.store.data.map(::settingsOf)
    val mornings: Flow<List<Morning>> = context.store.data.map(::morningsOf)

    suspend fun settingsNow(): Settings = settings.first()

    suspend fun updateSettings(change: (Settings) -> Settings): Settings {
        var next = Settings()
        context.store.edit { p ->
            val before = settingsOf(p)
            next = change(before)
            val synced = next.label != before.label || next.focusMinutes != before.focusMinutes || next.breakMinutes != before.breakMinutes
            if (synced && next.updatedAt == before.updatedAt) next = next.copy(updatedAt = System.currentTimeMillis())
            val alarmChanged = next.alarms != before.alarms || next.skip != before.skip || next.alarmSound != before.alarmSound
            if (alarmChanged && next.alarmsAt == before.alarmsAt) next = next.copy(alarmsAt = System.currentTimeMillis())
            p[settingsKey] = json.encodeToString(next)
        }
        return next
    }

    /** Changes the morning of [day] (yyyy-MM-dd), creating it when there is none yet. */
    suspend fun updateMorning(day: String, change: (Morning) -> Morning) {
        context.store.edit { p ->
            val list = morningsOf(p)
            val current = list.firstOrNull { it.day == day } ?: Morning(day)
            var next = change(current)
            if (next == current) return@edit
            val walkChanged = next.walkStart != current.walkStart || next.walkEnd != current.walkEnd || next.walkSkipped != current.walkSkipped
            if (walkChanged) next = next.copy(walkAt = System.currentTimeMillis())
            val rest = list.filterNot { it.day == day }
            p[morningsKey] = json.encodeToString((rest + next).sortedBy { it.day })
            p[dirtyKey] = p[dirtyKey].orEmpty() + day
        }
    }

    // ---------- For Sync ----------

    data class Pending(val mornings: List<Morning>, val settings: Settings?, val alarm: Settings?, val rev: Long)

    /** What to send: the changed mornings, the settings and the alarm if they changed, and the last rev seen. */
    suspend fun pending(): Pending {
        val p = context.store.data.first()
        val dirty = p[dirtyKey].orEmpty()
        val s = settingsOf(p)
        val alarmSent = p[alarmSentKey]
        return Pending(
            morningsOf(p).filter { it.day in dirty },
            s.takeIf { it.updatedAt > (p[settingsSentKey] ?: 0) },
            s.takeIf { alarmSent == null || it.alarmsAt > alarmSent },
            p[revKey] ?: 0,
        )
    }

    /** The server's merged copy of a morning that was sent; still dirty if it changed here meanwhile. */
    suspend fun sent(sent: Morning, merged: Morning) = context.store.edit { p ->
        val list = morningsOf(p)
        if (list.firstOrNull { it.day == sent.day } != sent) return@edit
        // Never let the server's copy drop a walk recorded here.
        val walked = sent.walkStart != null || sent.walkEnd != null || sent.walkSkipped
        val lost = merged.walkStart == null && merged.walkEnd == null && !merged.walkSkipped
        val kept = if (walked && lost) merged.copy(walkStart = sent.walkStart, walkEnd = sent.walkEnd, walkSkipped = sent.walkSkipped, walkAt = sent.walkAt) else merged
        p[morningsKey] = json.encodeToString((list.filterNot { it.day == sent.day } + kept).sortedBy { it.day })
        p[dirtyKey] = p[dirtyKey].orEmpty() - sent.day
    }

    suspend fun settingsSent(updatedAt: Long) = context.store.edit { it[settingsSentKey] = updatedAt }

    /**
     * The alarm as the server keeps it, after sending ours or from another device. Takes it in
     * when it is newer than the one here; returns whether the times or the skip changed, so the
     * caller sets the alarm again (the sound is read when it rings).
     */
    suspend fun receivedAlarm(alarms: List<Int?>, skip: String?, sound: String, alarmsAt: Long): Boolean {
        var changed = false
        context.store.edit { p ->
            val mine = settingsOf(p)
            if (alarms.size == 7 && alarmsAt > mine.alarmsAt) {
                changed = alarms != mine.alarms || skip != mine.skip
                p[settingsKey] = json.encodeToString(mine.copy(alarms = alarms, skip = skip, alarmSound = sound, alarmsAt = alarmsAt))
            }
            // The server has ours (or newer): nothing to send until it changes here again.
            if (alarmsAt >= mine.alarmsAt) p[alarmSentKey] = alarmsAt
        }
        return changed
    }

    /** Takes in what the server has, except days changed here that are still to send. */
    suspend fun received(rev: Long, mornings: List<Morning>, settings: Settings?) = context.store.edit { p ->
        val dirty = p[dirtyKey].orEmpty()
        val theirs = mornings.filter { it.day !in dirty }.associateBy { it.day }
        if (theirs.isNotEmpty()) {
            val list = morningsOf(p).filterNot { it.day in theirs } + theirs.values
            p[morningsKey] = json.encodeToString(list.sortedBy { it.day })
        }
        val mine = settingsOf(p)
        if (settings != null && settings.updatedAt > mine.updatedAt) {
            p[settingsKey] = json.encodeToString(
                mine.copy(label = settings.label, focusMinutes = settings.focusMinutes, breakMinutes = settings.breakMinutes, updatedAt = settings.updatedAt),
            )
            p[settingsSentKey] = settings.updatedAt
        }
        p[revKey] = rev
    }

    /** After signing out, or into another account: everything here is sent again next time. */
    suspend fun forgetServer() = context.store.edit { p ->
        p[dirtyKey] = morningsOf(p).map { it.day }.toSet()
        p[revKey] = 0
        p[settingsSentKey] = 0
        p.remove(alarmSentKey)
    }

    /** Changes the morning that [millis] falls in. */
    suspend fun updateMorningAt(millis: Long, change: (Morning) -> Morning) =
        updateMorning(Days.of(millis).toString(), change)
}
