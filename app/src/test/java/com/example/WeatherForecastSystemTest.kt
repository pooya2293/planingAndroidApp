package com.example

import androidx.compose.foundation.layout.Row
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.data.model.ClockPeriod
import com.example.data.model.WeatherCondition
import com.example.data.weather.CachedWeatherSnapshot
import com.example.data.weather.OpenMeteoForecastResponse
import com.example.data.weather.OpenMeteoHourly
import com.example.data.weather.WeatherApiService
import com.example.data.weather.WeatherCacheStore
import com.example.data.weather.WeatherCoordinates
import com.example.data.weather.WeatherLocationProvider
import com.example.data.weather.WeatherMapper
import com.example.data.weather.WeatherRepository
import com.example.ui.components.SketchWeatherGlyphView
import com.example.ui.theme.SketchbookTheme
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class WeatherForecastSystemTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private class InMemoryWeatherCache(
        var snapshot: CachedWeatherSnapshot = CachedWeatherSnapshot()
    ) : WeatherCacheStore {
        var saveCount = 0
        override fun load(): CachedWeatherSnapshot = snapshot
        override fun save(snapshot: CachedWeatherSnapshot) {
            this.snapshot = snapshot
            saveCount++
        }
    }

    private class FakeLocationProvider(
        var granted: Boolean = true,
        var coords: WeatherCoordinates? = WeatherCoordinates(35.6892, 51.3890),
        var city: String? = "Tehran, IR"
    ) : WeatherLocationProvider {
        override fun hasPermission(): Boolean = granted
        override suspend fun getCurrentCoordinates(): WeatherCoordinates? = coords
        override suspend fun resolveCityName(latitude: Double, longitude: Double): String? = city
    }

    private class FakeWeatherApi(
        var handler: (Double, Double, String, String, String) -> OpenMeteoForecastResponse
    ) : WeatherApiService {
        var callCount = 0
        var lastStartDate: String? = null
        var lastEndDate: String? = null

        override suspend fun getHourlyForecast(
            latitude: Double,
            longitude: Double,
            startDate: String,
            endDate: String,
            timezone: String,
            hourly: String
        ): OpenMeteoForecastResponse {
            callCount++
            lastStartDate = startDate
            lastEndDate = endDate
            return handler(latitude, longitude, startDate, endDate, timezone)
        }
    }

    private fun buildSampleHourly(dateKey: String): OpenMeteoHourly {
        val times = (0..23).map { h -> "${dateKey}T${h.toString().padStart(2, '0')}:00" }
        val temps = List(24) { h -> 5.0 + h * 0.5 }
        val codes = MutableList(24) { 0 }
        val isDay = List(24) { h -> if (h in 7..17) 1 else 0 }
        // 00:00..02:00 clear night (0, 0)
        // 02:00..04:00 partly cloudy night (2, 0)
        codes[2] = 2
        // 04:00..06:00 fog (45, 0)
        codes[4] = 45
        // 06:00..08:00 cloudy (3, 1)
        codes[6] = 3; codes[7] = 1
        // 08:00..10:00 sunny (0, 0)
        // 10:00..12:00 partly cloudy (2, 0)
        codes[10] = 2
        // 12:00..14:00 rain overrides sunny (0, 61)
        codes[13] = 61
        // 14:00..16:00 thunderstorm overrides rain (61, 95)
        codes[14] = 61; codes[15] = 95
        // 16:00..18:00 snow overrides cloudy (3, 73)
        codes[16] = 3; codes[17] = 73
        // 18:00..20:00 clear night (0, 0)
        // 20:00..22:00 drizzle/rain (51, 0)
        codes[20] = 51
        // 22:00..24:00 clear night (0, 0)
        return OpenMeteoHourly(time = times, temperature2m = temps, weatherCode = codes, isDay = isDay)
    }

    @Test
    fun mapper_selectsRepresentativeConditionAndRespectsDayNightAndSeverity() {
        val forecasts = WeatherMapper.buildDailyForecasts(buildSampleHourly("2026-12-20"), fetchedAtEpochMs = 1000L)
        val day = forecasts["2026-12-20"]
        assertNotNull(day)
        day!!

        assertEquals(6, day.amSlots.size)
        assertEquals(6, day.pmSlots.size)

        // AM slots
        assertEquals(WeatherCondition.CLEAR_NIGHT, day.amSlots[0].condition) // 00-02
        assertEquals(WeatherCondition.PARTLY_NIGHT, day.amSlots[1].condition) // 02-04
        assertEquals(WeatherCondition.FOG, day.amSlots[2].condition) // 04-06
        assertEquals(WeatherCondition.CLOUDY, day.amSlots[3].condition) // 06-08
        assertEquals(WeatherCondition.SUNNY, day.amSlots[4].condition) // 08-10
        assertEquals(WeatherCondition.PARTLY, day.amSlots[5].condition) // 10-12

        // PM slots
        assertEquals(WeatherCondition.RAIN, day.pmSlots[0].condition) // 12-14 (61 beats 0)
        assertEquals(WeatherCondition.THUNDERSTORM, day.pmSlots[1].condition) // 14-16 (95 beats 61)
        assertEquals(WeatherCondition.SNOW, day.pmSlots[2].condition) // 16-18 (73 beats 3)
        assertEquals(WeatherCondition.CLEAR_NIGHT, day.pmSlots[3].condition) // 18-20
        assertEquals(WeatherCondition.RAIN, day.pmSlots[4].condition) // 20-22
        assertEquals(WeatherCondition.CLEAR_NIGHT, day.pmSlots[5].condition) // 22-24

        // Temperature average for 00:00 (5.0) & 01:00 (5.5) -> 5°C
        assertEquals("5°C", day.amSlots[0].temp)
    }

    @Test
    fun repository_cachesForecast_handlesOfflineErrors_andRefreshesSelectedDate() = runTest {
        val today = LocalDate.of(2026, 12, 20)
        var nowMs = 1_000_000L
        var shouldFail = false
        val cache = InMemoryWeatherCache()
        val loc = FakeLocationProvider()
        val api = FakeWeatherApi { _, _, start, _, _ ->
            if (shouldFail) throw IOException("Network down")
            OpenMeteoForecastResponse(hourly = buildSampleHourly(start))
        }
        val repo = WeatherRepository(
            apiService = api,
            locationProvider = loc,
            cacheStore = cache,
            clockNowMs = { nowMs },
            todayProvider = { today },
            zoneIdProvider = { ZoneId.of("UTC") }
        )

        // Initial fetch caches today's forecast
        repo.refreshIfNeeded(targetDate = today)
        assertEquals(1, api.callCount)
        assertEquals(1, cache.saveCount)
        assertEquals("Tehran, IR", repo.weatherStateFlow.value.locationLabel)
        assertEquals(
            WeatherCondition.THUNDERSTORM,
            repo.weatherStateFlow.value.slotsFor("2026-12-19", ClockPeriod.PM)[1].condition
        )

        // Calling again right away reuses cache without hitting network
        repo.refreshIfNeeded(targetDate = LocalDate.of(2026, 12, 19))
        assertEquals(1, api.callCount)

        // Going offline after cache is stale retains cached data and marks uncached dates as UNKNOWN
        nowMs += WeatherRepository.REFRESH_INTERVAL_MS + 1_000L
        shouldFail = true
        repo.refreshIfNeeded(targetDate = today)
        assertEquals(2, api.callCount)
        assertEquals(
            WeatherCondition.THUNDERSTORM,
            repo.weatherStateFlow.value.slotsFor("2026-12-19", ClockPeriod.PM)[1].condition
        )
        assertTrue(
            repo.weatherStateFlow.value.slotsFor("2026-12-25", ClockPeriod.AM)
                .all { it.condition == WeatherCondition.UNKNOWN && it.temp == "--" }
        )

        // Fresh uncached selected date fetches when back online
        shouldFail = false
        api.handler = { _, _, start, _, _ -> OpenMeteoForecastResponse(hourly = buildSampleHourly("2026-12-28")) }
        repo.refreshIfNeeded(targetDate = LocalDate.of(2026, 12, 28))
        assertEquals("2026-12-28", api.lastEndDate)
        assertFalse(
            repo.weatherStateFlow.value.slotsFor("2026-12-28", ClockPeriod.AM)
                .any { it.condition == WeatherCondition.UNKNOWN }
        )
    }

    @Test
    fun repository_withoutPermissionAndNoCache_showsUnknownNeverMisleadingIcons() = runTest {
        val repo = WeatherRepository(
            apiService = FakeWeatherApi { _, _, start, _, _ -> OpenMeteoForecastResponse(hourly = buildSampleHourly(start)) },
            locationProvider = FakeLocationProvider(granted = false, coords = null, city = null),
            cacheStore = InMemoryWeatherCache(),
            todayProvider = { LocalDate.of(2026, 12, 20) }
        )
        repo.refreshIfNeeded(targetDate = LocalDate.of(2026, 12, 20))
        val state = repo.weatherStateFlow.value
        assertTrue(state.permissionDenied)
        val am = state.slotsFor("2026-12-20", ClockPeriod.AM)
        assertEquals(6, am.size)
        assertTrue(am.all { it.condition == WeatherCondition.UNKNOWN && it.temp == "--" && it.label == "Location needed" })
    }

    @Test
    fun cacheSnapshot_roundTripsAllWeatherConditionsViaMoshi() {
        val forecasts = WeatherMapper.buildDailyForecasts(buildSampleHourly("2026-12-20"), fetchedAtEpochMs = 42L)
        val snap = CachedWeatherSnapshot(
            latitude = 35.68,
            longitude = 51.39,
            cityName = "Tehran, IR",
            lastFetchedEpochMs = 42L,
            forecastsByDate = forecasts
        )
        val adapter = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build().adapter(CachedWeatherSnapshot::class.java)
        val json = adapter.toJson(snap)
        val decoded = adapter.fromJson(json)
        assertEquals(snap, decoded)
    }

    @Test
    fun composeGlyphs_renderAllWeatherConditionsWithoutErrors() {
        composeTestRule.setContent {
            SketchbookTheme {
                Row {
                    WeatherCondition.entries.forEach { cond ->
                        SketchWeatherGlyphView(condition = cond)
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
    }
}
