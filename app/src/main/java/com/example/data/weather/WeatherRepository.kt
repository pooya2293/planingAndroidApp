package com.example.data.weather

import android.content.Context
import com.example.data.model.ClockPeriod
import com.example.data.model.WeatherSlot
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

data class CachedWeatherSnapshot(
    val latitude: Double? = null,
    val longitude: Double? = null,
    val cityName: String? = null,
    val lastFetchedEpochMs: Long = 0L,
    val forecastsByDate: Map<String, DailyWeatherForecast> = emptyMap()
)

interface WeatherCacheStore {
    fun load(): CachedWeatherSnapshot
    fun save(snapshot: CachedWeatherSnapshot)
}

class SharedPreferencesWeatherCacheStore(
    context: Context
) : WeatherCacheStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val adapter = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()
        .adapter(CachedWeatherSnapshot::class.java)

    override fun load(): CachedWeatherSnapshot {
        val raw = prefs.getString(KEY_SNAPSHOT, null) ?: return CachedWeatherSnapshot()
        return runCatching { adapter.fromJson(raw) }.getOrNull() ?: CachedWeatherSnapshot()
    }

    override fun save(snapshot: CachedWeatherSnapshot) {
        val json = runCatching { adapter.toJson(snapshot) }.getOrNull() ?: return
        prefs.edit().putString(KEY_SNAPSHOT, json).apply()
    }

    companion object {
        private const val PREFS_NAME = "weather_cache_prefs"
        private const val KEY_SNAPSHOT = "snapshot_v1"
    }
}

data class WeatherState(
    val forecastsByDate: Map<String, DailyWeatherForecast> = emptyMap(),
    val locationLabel: String? = null,
    val isLoading: Boolean = false,
    val lastUpdatedEpochMs: Long? = null,
    val errorMessage: String? = null,
    val permissionDenied: Boolean = false
) {
    fun slotsFor(dateKey: String, period: ClockPeriod): List<WeatherSlot> {
        val cached = forecastsByDate[dateKey]
        if (cached != null) return cached.slotsFor(period)
        val fallbackLabel = when {
            isLoading -> "Loading..."
            permissionDenied -> "Location needed"
            !errorMessage.isNullOrBlank() -> "Offline"
            else -> "No forecast"
        }
        return WeatherMapper.unavailableWeatherSlots(period, fallbackLabel)
    }
}

class WeatherRepository(
    private val apiService: WeatherApiService,
    private val locationProvider: WeatherLocationProvider,
    private val cacheStore: WeatherCacheStore,
    private val clockNowMs: () -> Long = { System.currentTimeMillis() },
    private val todayProvider: () -> LocalDate = { LocalDate.now() },
    private val zoneIdProvider: () -> ZoneId = { ZoneId.systemDefault() }
) {
    constructor(context: Context) : this(
        apiService = WeatherApiService.createDefault(),
        locationProvider = AndroidWeatherLocationProvider(context),
        cacheStore = SharedPreferencesWeatherCacheStore(context)
    )

    private val refreshMutex = Mutex()
    private var cachedCoords: Pair<Double, Double>? = null

    private val _weatherStateFlow: MutableStateFlow<WeatherState>
    val weatherStateFlow: StateFlow<WeatherState>

    init {
        val saved = cacheStore.load()
        if (saved.latitude != null && saved.longitude != null) {
            cachedCoords = saved.latitude to saved.longitude
        }
        _weatherStateFlow = MutableStateFlow(
            WeatherState(
                forecastsByDate = saved.forecastsByDate,
                locationLabel = saved.cityName,
                isLoading = false,
                lastUpdatedEpochMs = saved.lastFetchedEpochMs.takeIf { it > 0L },
                permissionDenied = false
            )
        )
        weatherStateFlow = _weatherStateFlow.asStateFlow()
    }

    suspend fun refreshIfNeeded(
        targetDate: LocalDate = todayProvider(),
        force: Boolean = false
    ) {
        refreshMutex.withLock {
            val today = todayProvider()
            val nowMs = clockNowMs()
            val cur = _weatherStateFlow.value
            val targetKey = targetDate.toString()
            val isTargetSupported = !targetDate.isBefore(today.minusDays(MAX_PAST_DAYS)) &&
                !targetDate.isAfter(today.plusDays(MAX_FORECAST_DAYS))
            val hasTarget = cur.forecastsByDate.containsKey(targetKey)
            val isStale = cur.lastUpdatedEpochMs == null || (nowMs - cur.lastUpdatedEpochMs) >= REFRESH_INTERVAL_MS

            if (!force && hasTarget && !isStale) {
                return
            }
            if (!isTargetSupported && !isStale && !force) {
                return
            }

            val hasPerm = locationProvider.hasPermission()
            val freshCoords = if (hasPerm) {
                runCatching { locationProvider.getCurrentCoordinates() }.getOrNull()
            } else {
                null
            }
            val coords = freshCoords?.let { it.latitude to it.longitude } ?: cachedCoords
            if (coords == null) {
                _weatherStateFlow.value = cur.copy(
                    isLoading = false,
                    permissionDenied = !hasPerm,
                    errorMessage = if (hasPerm) "Location unavailable" else "Location permission required"
                )
                return
            }

            val movedSignificantly = cachedCoords?.let { (oldLat, oldLon) ->
                abs(oldLat - coords.first) > COORD_CHANGE_THRESHOLD ||
                    abs(oldLon - coords.second) > COORD_CHANGE_THRESHOLD
            } ?: true

            if (!force && !movedSignificantly && hasTarget && !isStale) {
                return
            }

            _weatherStateFlow.value = cur.copy(
                isLoading = true,
                permissionDenied = !hasPerm && cachedCoords == null,
                errorMessage = null
            )

            val startDate = if (isTargetSupported && targetDate.isBefore(today.minusDays(1))) {
                targetDate
            } else {
                today.minusDays(1)
            }
            val endDate = if (isTargetSupported && targetDate.isAfter(today.plusDays(6))) {
                targetDate
            } else {
                today.plusDays(6)
            }

            val tzId = zoneIdProvider().id
            val responseResult = withContext(Dispatchers.IO) {
                runCatching {
                    apiService.getHourlyForecast(
                        latitude = coords.first,
                        longitude = coords.second,
                        startDate = startDate.toString(),
                        endDate = endDate.toString(),
                        timezone = tzId
                    )
                }
            }

            responseResult.onSuccess { response ->
                val hourly = response.hourly
                if (hourly == null || hourly.time.isEmpty()) {
                    _weatherStateFlow.value = _weatherStateFlow.value.copy(
                        isLoading = false,
                        errorMessage = "Empty weather response"
                    )
                    return@onSuccess
                }
                val newForecasts = WeatherMapper.buildDailyForecasts(hourly, nowMs)
                val merged = LinkedHashMap<String, DailyWeatherForecast>(_weatherStateFlow.value.forecastsByDate)
                merged.putAll(newForecasts)
                val pruned = pruneForecasts(merged, today)

                val cityName = if (movedSignificantly || _weatherStateFlow.value.locationLabel.isNullOrBlank()) {
                    locationProvider.resolveCityName(coords.first, coords.second)
                        ?: _weatherStateFlow.value.locationLabel
                } else {
                    _weatherStateFlow.value.locationLabel
                }

                cachedCoords = coords
                val snapshot = CachedWeatherSnapshot(
                    latitude = coords.first,
                    longitude = coords.second,
                    cityName = cityName,
                    lastFetchedEpochMs = nowMs,
                    forecastsByDate = pruned
                )
                cacheStore.save(snapshot)
                _weatherStateFlow.value = WeatherState(
                    forecastsByDate = pruned,
                    locationLabel = cityName,
                    isLoading = false,
                    lastUpdatedEpochMs = nowMs,
                    errorMessage = null,
                    permissionDenied = false
                )
            }.onFailure { err ->
                // Retain cached forecast on failure; only surface unavailable slots for uncached dates.
                _weatherStateFlow.value = _weatherStateFlow.value.copy(
                    isLoading = false,
                    errorMessage = err.message ?: "Unable to fetch weather",
                    permissionDenied = !hasPerm && cachedCoords == null
                )
            }
        }
    }

    private fun pruneForecasts(
        all: Map<String, DailyWeatherForecast>,
        today: LocalDate
    ): Map<String, DailyWeatherForecast> {
        val minKeep = today.minusDays(14)
        val maxKeep = today.plusDays(16)
        return all.filterKeys { key ->
            val d = runCatching { LocalDate.parse(key) }.getOrNull() ?: return@filterKeys false
            !d.isBefore(minKeep) && !d.isAfter(maxKeep)
        }
    }

    companion object {
        const val REFRESH_INTERVAL_MS = 30L * 60L * 1_000L
        private const val COORD_CHANGE_THRESHOLD = 0.08 // ~9 km
        private const val MAX_PAST_DAYS = 90L
        private const val MAX_FORECAST_DAYS = 15L
    }
}
