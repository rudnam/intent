package com.rudnam.morning.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherTest {
    private fun snapshot(
        tempC: Double = 16.0,
        feelsLikeC: Double = 16.0,
        weatherCode: Int = 1,
        precipitationMm: Double = 0.0,
        windSpeedKmh: Double = 10.0,
        nextHourPrecipProb: Int? = 10,
        fetchedAt: Long = 1_000L,
    ) = WeatherSnapshot(
        tempC = tempC,
        feelsLikeC = feelsLikeC,
        weatherCode = weatherCode,
        precipitationMm = precipitationMm,
        windSpeedKmh = windSpeedKmh,
        nextHourPrecipProb = nextHourPrecipProb,
        fetchedAt = fetchedAt,
    )

    @Test
    fun conditionMapsWmoCodes() {
        assertEquals(WeatherCondition.Clear, WeatherRules.condition(0))
        assertEquals(WeatherCondition.PartlyCloudy, WeatherRules.condition(2))
        assertEquals(WeatherCondition.Cloudy, WeatherRules.condition(3))
        assertEquals(WeatherCondition.Fog, WeatherRules.condition(45))
        assertEquals(WeatherCondition.Drizzle, WeatherRules.condition(53))
        assertEquals(WeatherCondition.FreezingRain, WeatherRules.condition(66))
        assertEquals(WeatherCondition.Rain, WeatherRules.condition(63))
        assertEquals(WeatherCondition.Snow, WeatherRules.condition(73))
        assertEquals(WeatherCondition.Showers, WeatherRules.condition(80))
        assertEquals(WeatherCondition.Thunderstorm, WeatherRules.condition(95))
        assertEquals(WeatherCondition.Cloudy, WeatherRules.condition(999))
    }

    @Test
    fun adviceIsGoodWhenMildAndDry() {
        assertEquals(WalkAdvice(WalkVerdict.Good), WeatherRules.advice(snapshot()))
    }

    @Test
    fun adviceIsIndoorsForPrecipitation() {
        assertEquals(
            WalkAdvice(WalkVerdict.Indoors, IndoorsReason.Precipitation),
            WeatherRules.advice(snapshot(weatherCode = 61)),
        )
        assertEquals(
            WalkAdvice(WalkVerdict.Indoors, IndoorsReason.Precipitation),
            WeatherRules.advice(snapshot(weatherCode = 3, precipitationMm = 0.4)),
        )
    }

    @Test
    fun adviceIsIndoorsWhenRainSoon() {
        assertEquals(
            WalkAdvice(WalkVerdict.Indoors, IndoorsReason.RainSoon),
            WeatherRules.advice(snapshot(nextHourPrecipProb = 70)),
        )
    }

    @Test
    fun adviceIsIndoorsForStrongWind() {
        assertEquals(
            WalkAdvice(WalkVerdict.Indoors, IndoorsReason.Wind),
            WeatherRules.advice(snapshot(windSpeedKmh = 38.0)),
        )
    }

    @Test
    fun adviceIsIndoorsForColdAndHot() {
        assertEquals(
            WalkAdvice(WalkVerdict.Indoors, IndoorsReason.Cold),
            WeatherRules.advice(snapshot(tempC = 1.0, feelsLikeC = -1.5)),
        )
        assertEquals(
            WalkAdvice(WalkVerdict.Indoors, IndoorsReason.Hot),
            WeatherRules.advice(snapshot(tempC = 34.0, feelsLikeC = 35.0)),
        )
    }

    @Test
    fun parseOpenMeteoHandlesValidMissingHourlyAndInvalid() {
        val valid = """
            {
              "current": {
                "temperature_2m": 12.4,
                "apparent_temperature": 11.1,
                "precipitation": 0.0,
                "weather_code": 2,
                "wind_speed_10m": 14.5
              },
              "hourly": {
                "precipitation_probability": [10, 45, 80]
              }
            }
        """.trimIndent()
        val parsed = WeatherRules.parseOpenMeteo(valid, fetchedAt = 5_000L)
        assertNotNull(parsed)
        assertEquals(12.4, parsed!!.tempC, 0.001)
        assertEquals(11.1, parsed.feelsLikeC, 0.001)
        assertEquals(2, parsed.weatherCode)
        assertEquals(14.5, parsed.windSpeedKmh, 0.001)
        assertEquals(45, parsed.nextHourPrecipProb)
        assertEquals(5_000L, parsed.fetchedAt)

        val noHourly = """
            {
              "current": {
                "temperature_2m": 9.0,
                "weather_code": 0
              }
            }
        """.trimIndent()
        val parsedNoHourly = WeatherRules.parseOpenMeteo(noHourly, fetchedAt = 6_000L)
        assertNotNull(parsedNoHourly)
        assertEquals(9.0, parsedNoHourly!!.feelsLikeC, 0.001)
        assertNull(parsedNoHourly.nextHourPrecipProb)

        assertNull(WeatherRules.parseOpenMeteo("{bad json", fetchedAt = 7_000L))
        assertNull(WeatherRules.parseOpenMeteo("{}", fetchedAt = 7_000L))
    }

    @Test
    fun isFreshChecksAgeBounds() {
        val w = snapshot(fetchedAt = 10_000L)
        assertTrue(w.isFresh(10_000L))
        assertTrue(w.isFresh(10_000L + 30 * 60_000L))
        assertFalse(w.isFresh(10_000L + 30 * 60_000L + 1L))
        assertFalse(w.isFresh(9_999L))
    }
}
