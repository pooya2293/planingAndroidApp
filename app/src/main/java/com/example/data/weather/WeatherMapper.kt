package com.example.data.weather

import com.example.data.model.ClockPeriod
import com.example.data.model.WeatherCondition
import com.example.data.model.WeatherSlot
import kotlin.math.roundToInt

data class DailyWeatherForecast(
    val dateKey: String,
    val amSlots: List<WeatherSlot>,
    val pmSlots: List<WeatherSlot>,
    val fetchedAtEpochMs: Long
) {
    fun slotsFor(period: ClockPeriod): List<WeatherSlot> =
        if (period == ClockPeriod.AM) amSlots else pmSlots
}

object WeatherMapper {

    private data class HourlySample(
        val hour: Int,
        val tempC: Double?,
        val weatherCode: Int?,
        val isDay: Boolean
    )

    private val AM_WINDOWS = listOf(
        0 to 2, 2 to 4, 4 to 6, 6 to 8, 8 to 10, 10 to 12
    )
    private val PM_WINDOWS = listOf(
        12 to 14, 14 to 16, 16 to 18, 18 to 20, 20 to 22, 22 to 24
    )

    fun mapWmoCode(code: Int, isDay: Boolean): Pair<WeatherCondition, String> = when (code) {
        0 -> if (isDay) WeatherCondition.SUNNY to "Sunny" else WeatherCondition.CLEAR_NIGHT to "Clear Night"
        1 -> if (isDay) WeatherCondition.PARTLY to "Mainly Clear" else WeatherCondition.PARTLY_NIGHT to "Mostly Clear"
        2 -> if (isDay) WeatherCondition.PARTLY to "Partly Cloudy" else WeatherCondition.PARTLY_NIGHT to "Partly Cloudy"
        3 -> WeatherCondition.CLOUDY to "Cloudy"
        45, 48 -> WeatherCondition.FOG to "Foggy"
        51, 53, 55 -> WeatherCondition.RAIN to "Drizzle"
        56, 57 -> WeatherCondition.RAIN to "Freezing Drizzle"
        61 -> WeatherCondition.RAIN to "Light Rain"
        63 -> WeatherCondition.RAIN to "Rainy"
        65 -> WeatherCondition.RAIN to "Heavy Rain"
        66, 67 -> WeatherCondition.RAIN to "Freezing Rain"
        71, 77 -> WeatherCondition.SNOW to "Light Snow"
        73 -> WeatherCondition.SNOW to "Snowy"
        75 -> WeatherCondition.SNOW to "Heavy Snow"
        80, 81, 82 -> WeatherCondition.RAIN to "Rain Showers"
        85, 86 -> WeatherCondition.SNOW to "Snow Showers"
        95 -> WeatherCondition.THUNDERSTORM to "Thunderstorm"
        96, 99 -> WeatherCondition.THUNDERSTORM to "Storm & Hail"
        else -> WeatherCondition.UNKNOWN to "Weather unavailable"
    }

    fun fillHexForCondition(condition: WeatherCondition): Long = when (condition) {
        WeatherCondition.SUNNY,
        WeatherCondition.PARTLY -> 0xFFE5BC63L
        WeatherCondition.CLOUDY,
        WeatherCondition.FOG,
        WeatherCondition.UNKNOWN -> 0xFF9CC3E6L
        WeatherCondition.RAIN -> 0xFF8ABCE2L
        WeatherCondition.THUNDERSTORM,
        WeatherCondition.SNOW,
        WeatherCondition.CLEAR_NIGHT,
        WeatherCondition.PARTLY_NIGHT -> 0xFF8DA4D0L
    }

    fun severityPriority(condition: WeatherCondition): Int = when (condition) {
        WeatherCondition.THUNDERSTORM -> 7
        WeatherCondition.SNOW -> 6
        WeatherCondition.RAIN -> 5
        WeatherCondition.FOG -> 4
        WeatherCondition.CLOUDY -> 3
        WeatherCondition.PARTLY,
        WeatherCondition.PARTLY_NIGHT -> 2
        WeatherCondition.SUNNY,
        WeatherCondition.CLEAR_NIGHT -> 1
        WeatherCondition.UNKNOWN -> 0
    }

    fun unavailableWeatherSlots(
        period: ClockPeriod,
        label: String = "Weather unavailable"
    ): List<WeatherSlot> {
        val windows = if (period == ClockPeriod.AM) AM_WINDOWS else PM_WINDOWS
        return windows.map { (startH, endH) ->
            WeatherSlot(
                startTime = formatHour(startH),
                endTime = formatHour(endH),
                condition = WeatherCondition.UNKNOWN,
                label = label,
                temp = "--",
                fillHex = fillHexForCondition(WeatherCondition.UNKNOWN)
            )
        }
    }

    /**
     * Converts Open-Meteo hourly arrays into per-day 6 AM + 6 PM 2-hour [WeatherSlot] forecasts.
     * Picks the most severe/representative condition in each 2-hour window so rain, snow, fog,
     * or thunderstorms are never masked by a single clear hour.
     */
    fun buildDailyForecasts(
        hourly: OpenMeteoHourly,
        fetchedAtEpochMs: Long
    ): Map<String, DailyWeatherForecast> {
        val byDate = LinkedHashMap<String, MutableList<HourlySample>>()
        for (i in hourly.time.indices) {
            val iso = hourly.time[i]
            val tIdx = iso.indexOf('T')
            if (tIdx <= 0 || tIdx >= iso.lastIndex) continue
            val dateKey = iso.substring(0, tIdx)
            val hour = iso.substring(tIdx + 1).substringBefore(':').toIntOrNull() ?: continue
            if (hour !in 0..23) continue
            val tempC = hourly.temperature2m.getOrNull(i)
            val code = hourly.weatherCode.getOrNull(i)
            val isDayFlag = hourly.isDay.getOrNull(i)
            val isDay = if (isDayFlag != null) isDayFlag == 1 else hour in 6..17
            byDate.getOrPut(dateKey) { mutableListOf() }.add(
                HourlySample(hour = hour, tempC = tempC, weatherCode = code, isDay = isDay)
            )
        }

        val result = LinkedHashMap<String, DailyWeatherForecast>()
        byDate.forEach { (dateKey, samples) ->
            val byHour = samples.associateBy { it.hour }
            val amSlots = AM_WINDOWS.map { (startH, endH) -> buildSlot(startH, endH, byHour) }
            val pmSlots = PM_WINDOWS.map { (startH, endH) -> buildSlot(startH, endH, byHour) }
            result[dateKey] = DailyWeatherForecast(
                dateKey = dateKey,
                amSlots = amSlots,
                pmSlots = pmSlots,
                fetchedAtEpochMs = fetchedAtEpochMs
            )
        }
        return result
    }

    private fun buildSlot(
        startHour: Int,
        endHour: Int,
        byHour: Map<Int, HourlySample>
    ): WeatherSlot {
        val windowSamples = (startHour until endHour).mapNotNull { byHour[it] }
        val mapped = windowSamples.mapNotNull { sample ->
            val code = sample.weatherCode ?: return@mapNotNull null
            val (cond, label) = mapWmoCode(code, sample.isDay)
            if (cond == WeatherCondition.UNKNOWN) null else Triple(cond, label, sample.isDay)
        }

        val best = mapped.maxWithOrNull(
            compareBy<Triple<WeatherCondition, String, Boolean>> { severityPriority(it.first) }
                .thenBy { if (it.third) 1 else 0 }
        )

        val condition = best?.first ?: WeatherCondition.UNKNOWN
        val label = best?.second ?: "Weather unavailable"
        val validTemps = windowSamples.mapNotNull { it.tempC }
        val tempLabel = if (validTemps.isNotEmpty()) {
            "${validTemps.average().roundToInt()}°C"
        } else {
            "--"
        }
        return WeatherSlot(
            startTime = formatHour(startHour),
            endTime = formatHour(endHour),
            condition = condition,
            label = label,
            temp = tempLabel,
            fillHex = fillHexForCondition(condition)
        )
    }

    private fun formatHour(hour: Int): String = "${hour.toString().padStart(2, '0')}:00"
}
