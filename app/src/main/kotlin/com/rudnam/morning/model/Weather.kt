package com.rudnam.morning.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class WalkVerdict { Good, Indoors }

enum class IndoorsReason { Precipitation, RainSoon, Wind, Cold, Hot }

enum class WeatherCondition {
    Clear,
    PartlyCloudy,
    Cloudy,
    Fog,
    Drizzle,
    Rain,
    FreezingRain,
    Snow,
    Showers,
    Thunderstorm,
}

data class WalkAdvice(val verdict: WalkVerdict, val reason: IndoorsReason? = null)

@Serializable
data class WeatherSnapshot(
    val tempC: Double,
    val feelsLikeC: Double,
    val weatherCode: Int,
    val precipitationMm: Double,
    val windSpeedKmh: Double,
    val nextHourPrecipProb: Int? = null,
    val fetchedAt: Long,
) {
    fun isFresh(now: Long, maxAgeMs: Long = 30 * 60_000L): Boolean = now - fetchedAt in 0L..maxAgeMs
}

object WeatherRules {
    private val json = Json { ignoreUnknownKeys = true }

    fun condition(code: Int): WeatherCondition = when (code) {
        0 -> WeatherCondition.Clear
        1, 2 -> WeatherCondition.PartlyCloudy
        3 -> WeatherCondition.Cloudy
        45, 48 -> WeatherCondition.Fog
        51, 53, 55 -> WeatherCondition.Drizzle
        56, 57, 66, 67 -> WeatherCondition.FreezingRain
        61, 63, 65 -> WeatherCondition.Rain
        71, 73, 75, 77, 85, 86 -> WeatherCondition.Snow
        80, 81, 82 -> WeatherCondition.Showers
        95, 96, 99 -> WeatherCondition.Thunderstorm
        else -> WeatherCondition.Cloudy
    }

    fun advice(w: WeatherSnapshot): WalkAdvice = when {
        w.weatherCode >= 51 || w.precipitationMm >= 0.2 -> WalkAdvice(WalkVerdict.Indoors, IndoorsReason.Precipitation)
        (w.nextHourPrecipProb ?: 0) >= 60 -> WalkAdvice(WalkVerdict.Indoors, IndoorsReason.RainSoon)
        w.windSpeedKmh >= 35.0 -> WalkAdvice(WalkVerdict.Indoors, IndoorsReason.Wind)
        w.feelsLikeC < 0.0 || w.tempC < 0.0 -> WalkAdvice(WalkVerdict.Indoors, IndoorsReason.Cold)
        w.feelsLikeC >= 33.0 || w.tempC >= 33.0 -> WalkAdvice(WalkVerdict.Indoors, IndoorsReason.Hot)
        else -> WalkAdvice(WalkVerdict.Good)
    }

    fun parseOpenMeteo(body: String, fetchedAt: Long): WeatherSnapshot? {
        val resp = runCatching { json.decodeFromString<OpenMeteoResponse>(body) }.getOrNull() ?: return null
        val c = resp.current ?: return null
        val tempC = c.temperature2m ?: return null
        val feelsLikeC = c.apparentTemperature ?: tempC
        val weatherCode = c.weatherCode ?: return null
        val precipitationMm = c.precipitation ?: 0.0
        val windSpeedKmh = c.windSpeed10m ?: 0.0
        val nextHourPrecipProb = resp.hourly?.precipitationProbability?.take(2)?.filterNotNull()?.maxOrNull()
        return WeatherSnapshot(
            tempC = tempC,
            feelsLikeC = feelsLikeC,
            weatherCode = weatherCode,
            precipitationMm = precipitationMm,
            windSpeedKmh = windSpeedKmh,
            nextHourPrecipProb = nextHourPrecipProb,
            fetchedAt = fetchedAt,
        )
    }

    @Serializable
    private data class OpenMeteoResponse(
        val current: OpenMeteoCurrent? = null,
        val hourly: OpenMeteoHourly? = null,
    )

    @Serializable
    private data class OpenMeteoCurrent(
        @SerialName("temperature_2m") val temperature2m: Double? = null,
        @SerialName("apparent_temperature") val apparentTemperature: Double? = null,
        val precipitation: Double? = null,
        @SerialName("weather_code") val weatherCode: Int? = null,
        @SerialName("wind_speed_10m") val windSpeed10m: Double? = null,
    )

    @Serializable
    private data class OpenMeteoHourly(
        @SerialName("precipitation_probability") val precipitationProbability: List<Int?> = emptyList(),
    )
}
