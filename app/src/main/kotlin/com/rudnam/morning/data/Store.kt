package com.rudnam.morning.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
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
            next = change(settingsOf(p))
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
            val rest = list.filterNot { it.day == day }
            p[morningsKey] = json.encodeToString((rest + next).sortedBy { it.day })
        }
    }

    /** Changes the morning that [millis] falls in. */
    suspend fun updateMorningAt(millis: Long, change: (Morning) -> Morning) =
        updateMorning(Days.of(millis).toString(), change)
}
