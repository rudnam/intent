package com.rudnam.morning.weather

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import com.rudnam.morning.IntentApp
import com.rudnam.morning.model.WeatherRules
import com.rudnam.morning.model.WeatherSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.coroutines.resume

sealed interface WeatherState {
    data object NeedsPermission : WeatherState
    data object Loading : WeatherState
    data class Ready(val snapshot: WeatherSnapshot) : WeatherState
    data object Unavailable : WeatherState
}

/**
 * Fetches morning weather from Open-Meteo using the phone's coarse location and caches the
 * last snapshot and coordinates so the Today screen shows weather immediately after dismissal.
 */
class WeatherRepo(private val app: IntentApp) {
    private val prefs = app.getSharedPreferences("weather", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()

    private val _state = MutableStateFlow(initialState())
    val state: StateFlow<WeatherState> = _state.asStateFlow()

    private fun initialState(): WeatherState {
        if (!hasPermission()) return WeatherState.NeedsPermission
        val cached = readCachedSnapshot()
        val now = System.currentTimeMillis()
        if (cached != null && now - cached.fetchedAt in 0L..MAX_CACHE_AGE_MS) {
            return WeatherState.Ready(cached)
        }
        return WeatherState.Loading
    }

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun refresh(force: Boolean = false) {
        if (!hasPermission()) {
            _state.value = WeatherState.NeedsPermission
            return
        }
        app.scope.launch {
            lock.withLock {
                if (!hasPermission()) {
                    _state.value = WeatherState.NeedsPermission
                    return@withLock
                }
                val current = _state.value
                val now = System.currentTimeMillis()
                if (!force && current is WeatherState.Ready && current.snapshot.isFresh(now)) {
                    return@withLock
                }
                if (current !is WeatherState.Ready) {
                    _state.value = WeatherState.Loading
                }

                val snapshot = withContext(Dispatchers.IO) {
                    val coords = resolveCoordinates(now) ?: return@withContext null
                    fetchOpenMeteo(coords.first, coords.second, System.currentTimeMillis())
                }

                if (snapshot != null) {
                    saveSnapshot(snapshot)
                    _state.value = WeatherState.Ready(snapshot)
                } else if (_state.value !is WeatherState.Ready) {
                    _state.value = WeatherState.Unavailable
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun resolveCoordinates(now: Long): Pair<Double, Double>? {
        val lm = app.getSystemService(LocationManager::class.java) ?: return readSavedCoordinates()
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
            add(LocationManager.PASSIVE_PROVIDER)
            add(LocationManager.GPS_PROVIDER)
        }

        val lastKnown = providers
            .mapNotNull { provider -> runCatching { lm.getLastKnownLocation(provider) }.getOrNull() }
            .maxByOrNull { it.time }

        if (lastKnown != null && now - lastKnown.time <= TWO_HOURS_MS) {
            saveCoordinates(lastKnown.latitude, lastKnown.longitude)
            return lastKnown.latitude to lastKnown.longitude
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val activeProvider = providers.firstOrNull { p ->
                p != LocationManager.PASSIVE_PROVIDER && runCatching { lm.isProviderEnabled(p) }.getOrDefault(false)
            }
            if (activeProvider != null) {
                val fresh = withTimeoutOrNull(5_000L) {
                    currentLocation(lm, activeProvider)
                }
                if (fresh != null) {
                    saveCoordinates(fresh.latitude, fresh.longitude)
                    return fresh.latitude to fresh.longitude
                }
            }
        }

        if (lastKnown != null) {
            saveCoordinates(lastKnown.latitude, lastKnown.longitude)
            return lastKnown.latitude to lastKnown.longitude
        }

        return readSavedCoordinates()
    }

    @SuppressLint("MissingPermission")
    private suspend fun currentLocation(lm: LocationManager, provider: String): Location? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return suspendCancellableCoroutine { cont ->
            val signal = CancellationSignal()
            cont.invokeOnCancellation { signal.cancel() }
            runCatching {
                lm.getCurrentLocation(provider, signal, app.mainExecutor) { loc ->
                    if (cont.isActive) cont.resume(loc)
                }
            }.onFailure {
                if (cont.isActive) cont.resume(null)
            }
        }
    }

    private fun fetchOpenMeteo(lat: Double, lon: Double, fetchedAt: Long): WeatherSnapshot? {
        val url = String.format(
            Locale.US,
            "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m,apparent_temperature,precipitation,weather_code,wind_speed_10m&hourly=precipitation_probability&forecast_hours=3&timezone=auto",
            lat,
            lon,
        )
        val conn = runCatching { URL(url).openConnection() as HttpURLConnection }.getOrNull() ?: return null
        return try {
            conn.requestMethod = "GET"
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            if (conn.responseCode !in 200..299) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            WeatherRules.parseOpenMeteo(body, fetchedAt)
        } catch (_: Exception) {
            null
        } finally {
            conn.disconnect()
        }
    }

    private fun readCachedSnapshot(): WeatherSnapshot? =
        prefs.getString(KEY_SNAPSHOT, null)?.let { runCatching { json.decodeFromString<WeatherSnapshot>(it) }.getOrNull() }

    private fun saveSnapshot(snapshot: WeatherSnapshot) {
        prefs.edit().putString(KEY_SNAPSHOT, json.encodeToString(snapshot)).apply()
    }

    private fun readSavedCoordinates(): Pair<Double, Double>? {
        if (!prefs.contains(KEY_LAT) || !prefs.contains(KEY_LON)) return null
        val lat = Double.fromBits(prefs.getLong(KEY_LAT, 0L))
        val lon = Double.fromBits(prefs.getLong(KEY_LON, 0L))
        return lat to lon
    }

    private fun saveCoordinates(lat: Double, lon: Double) {
        prefs.edit()
            .putLong(KEY_LAT, lat.toRawBits())
            .putLong(KEY_LON, lon.toRawBits())
            .apply()
    }

    companion object {
        private const val KEY_LAT = "lat"
        private const val KEY_LON = "lon"
        private const val KEY_SNAPSHOT = "snapshot"
        private const val TWO_HOURS_MS = 2 * 60 * 60_000L
        private const val MAX_CACHE_AGE_MS = 3 * 60 * 60_000L
    }
}
