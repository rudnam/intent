package com.rudnam.morning.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.rudnam.morning.model.Days
import com.rudnam.morning.model.Habit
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
            val synced = next.label != before.label || next.focusMinutes != before.focusMinutes ||
                next.breakMinutes != before.breakMinutes || next.routine != before.routine
            if (next.routine != before.routine) next = next.copy(v = HABITS)
            if (synced && next.updatedAt == before.updatedAt) next = next.copy(updatedAt = System.currentTimeMillis())
            p[settingsKey] = json.encodeToString(next)
        }
        return next
    }

    /** Changes the morning of [day] (yyyy-MM-dd), creating it when there is none yet. */
    suspend fun updateMorning(day: String, change: (Morning) -> Morning) {
        context.store.edit { p ->
            val list = morningsOf(p)
            val current = list.firstOrNull { it.day == day } ?: Morning(day)
            val next = change(current)
            if (next == current) return@edit
            val rest = list.filterNot { it.day == day }
            p[morningsKey] = json.encodeToString((rest + next).sortedBy { it.day })
            p[dirtyKey] = p[dirtyKey].orEmpty() + day
        }
    }

    // ---------- For Sync ----------

    data class Pending(val mornings: List<Morning>, val settings: Settings?, val rev: Long)

    /** What to send: the changed mornings, the settings if they changed, and the last rev seen. */
    suspend fun pending(): Pending {
        val p = context.store.data.first()
        val dirty = p[dirtyKey].orEmpty()
        val s = settingsOf(p)
        return Pending(
            morningsOf(p).filter { it.day in dirty },
            s.takeIf { it.updatedAt > (p[settingsSentKey] ?: 0) },
            // A phone updated from before habits or skipped days dropped what it didn't know of them: it asks for everything again, once.
            if (s.v < HABITS) 0 else p[revKey] ?: 0,
        )
    }

    /** The server's merged copy of a morning that was sent; still to send if it changed here meanwhile. */
    suspend fun sent(sent: Morning, merged: Morning) = context.store.edit { p ->
        val list = morningsOf(p)
        val mine = list.firstOrNull { it.day == sent.day } ?: return@edit
        val next = if (mine == sent) merged else mine.since(merged)
        p[morningsKey] = json.encodeToString((list - mine + next).sortedBy { it.day })
        if (mine == sent) p[dirtyKey] = p[dirtyKey].orEmpty() - sent.day
    }

    suspend fun settingsSent(updatedAt: Long) = context.store.edit { it[settingsSentKey] = updatedAt }

    /**
     * Takes in what the server has, except days changed here that are still to send. The
     * settings' routine is null when the server has none yet: the phone's then stays.
     */
    suspend fun received(rev: Long, mornings: List<Morning>, settings: Settings?, routine: List<Habit>?) = context.store.edit { p ->
        val dirty = p[dirtyKey].orEmpty()
        val theirs = mornings.filter { it.day !in dirty }.associateBy { it.day }
        if (theirs.isNotEmpty()) {
            val list = morningsOf(p).filterNot { it.day in theirs } + theirs.values
            p[morningsKey] = json.encodeToString(list.sortedBy { it.day })
        }
        val mine = settingsOf(p)
        if (settings != null && (settings.updatedAt > mine.updatedAt || (mine.v < HABITS && settings.updatedAt == mine.updatedAt))) {
            p[settingsKey] = json.encodeToString(
                mine.copy(
                    label = settings.label, focusMinutes = settings.focusMinutes, breakMinutes = settings.breakMinutes,
                    routine = routine ?: mine.routine, v = HABITS, updatedAt = settings.updatedAt,
                ),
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
    }

    /** Ticks or unticks habit [id] on [day], now. */
    suspend fun tick(day: String, id: String, done: Boolean) =
        updateMorning(day) { it.tick(id, done, System.currentTimeMillis()) }

    /** Changes the morning that [millis] falls in. */
    suspend fun updateMorningAt(millis: Long, change: (Morning) -> Morning) =
        updateMorning(Days.of(millis).toString(), change)

    private companion object {
        /** [Settings.v] of a phone that has the habits whole (their times, pomodoros and former names: 2) and the skipped days (3). */
        const val HABITS = 3
    }
}
