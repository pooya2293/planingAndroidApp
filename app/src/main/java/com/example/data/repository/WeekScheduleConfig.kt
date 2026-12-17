package com.example.data.repository

import java.time.DayOfWeek
import java.time.LocalDate

/**
 * Computes weekly holiday validation and derives the dynamic first working day of the week
 * from the user's selected weekly holiday(s), without hardcoding any fixed start day.
 */
object WeekScheduleConfig {

    val DEFAULT_HOLIDAYS: Set<DayOfWeek> = setOf(DayOfWeek.FRIDAY)

    /**
     * Ordered cycle starting from Saturday (standard Persian/Jalali week display order).
     */
    val ORDERED_WEEKDAYS: List<DayOfWeek> = listOf(
        DayOfWeek.SATURDAY,
        DayOfWeek.SUNDAY,
        DayOfWeek.MONDAY,
        DayOfWeek.TUESDAY,
        DayOfWeek.WEDNESDAY,
        DayOfWeek.THURSDAY,
        DayOfWeek.FRIDAY
    )

    fun sanitizeHolidays(raw: Set<DayOfWeek>): Set<DayOfWeek> {
        if (raw.size < 7) return raw
        // Ensure at least one working day remains (drop the last weekday in order)
        return raw - DayOfWeek.FRIDAY
    }

    /**
     * Dynamically determines the first working day of the week as the working day immediately
     * following the primary (longest) contiguous weekly holiday cluster.
     *
     * Examples:
     * - {FRIDAY} -> SATURDAY
     * - {THURSDAY, FRIDAY} -> SATURDAY
     * - {SATURDAY, SUNDAY} -> MONDAY
     * - {FRIDAY, SATURDAY} -> SUNDAY
     * - {SUNDAY} -> MONDAY
     * - {} -> SATURDAY (when no holidays exist, defaults cleanly to Sat..Fri cycle start)
     */
    fun determineFirstWorkingDay(holidays: Set<DayOfWeek>): DayOfWeek {
        val clean = sanitizeHolidays(holidays)
        if (clean.isEmpty()) return DayOfWeek.SATURDAY

        val n = ORDERED_WEEKDAYS.size
        val isHoliday = BooleanArray(n) { idx -> ORDERED_WEEKDAYS[idx] in clean }

        // Find all maximal contiguous holiday runs around the 7-day cycle
        data class HolidayRun(val startIdx: Int, val endIdx: Int, val length: Int) {
            fun contains(day: DayOfWeek): Boolean {
                val targetIdx = ORDERED_WEEKDAYS.indexOf(day)
                for (offset in 0 until length) {
                    if ((startIdx + offset) % n == targetIdx) return true
                }
                return false
            }
        }

        val runs = mutableListOf<HolidayRun>()
        for (i in 0 until n) {
            val prev = (i - 1 + n) % n
            if (isHoliday[i] && !isHoliday[prev]) {
                var len = 0
                var cursor = i
                while (len < n && isHoliday[cursor]) {
                    len++
                    cursor = (cursor + 1) % n
                }
                val endIdx = (i + len - 1) % n
                runs += HolidayRun(startIdx = i, endIdx = endIdx, length = len)
            }
        }

        val bestRun = runs.maxWithOrNull(
            compareBy<HolidayRun> { it.length }
                .thenBy { if (it.contains(DayOfWeek.FRIDAY)) 1 else 0 }
                .thenBy { if (it.contains(DayOfWeek.SUNDAY)) 1 else 0 }
                .thenBy { if (it.contains(DayOfWeek.SATURDAY)) 1 else 0 }
                .thenByDescending { it.startIdx }
        ) ?: return DayOfWeek.SATURDAY

        return ORDERED_WEEKDAYS[(bestRun.endIdx + 1) % n]
    }

    /**
     * Returns the first date (<= [date]) whose dayOfWeek matches [firstWorkingDay].
     */
    fun weekStartDateFor(date: LocalDate, firstWorkingDay: DayOfWeek): LocalDate {
        val diff = (date.dayOfWeek.value - firstWorkingDay.value + 7) % 7
        return date.minusDays(diff.toLong())
    }

    fun parseHolidaysCsv(csv: String): Set<DayOfWeek> {
        if (csv.isBlank()) return emptySet()
        val parsed = csv.split(",")
            .mapNotNull { token ->
                runCatching { DayOfWeek.valueOf(token.trim().uppercase()) }.getOrNull()
            }
            .toSet()
        return sanitizeHolidays(parsed)
    }

    fun serializeHolidaysCsv(holidays: Set<DayOfWeek>): String =
        sanitizeHolidays(holidays)
            .sortedBy { ORDERED_WEEKDAYS.indexOf(it) }
            .joinToString(",") { it.name }

    fun shortPersianWeekdayLabel(day: DayOfWeek): String = when (day) {
        DayOfWeek.SATURDAY -> "شنبه"
        DayOfWeek.SUNDAY -> "یک‌شنبه"
        DayOfWeek.MONDAY -> "دوشنبه"
        DayOfWeek.TUESDAY -> "سه‌شنبه"
        DayOfWeek.WEDNESDAY -> "چهارشنبه"
        DayOfWeek.THURSDAY -> "پنج‌شنبه"
        DayOfWeek.FRIDAY -> "جمعه"
    }

    fun englishWeekdayLabel(day: DayOfWeek): String = when (day) {
        DayOfWeek.SATURDAY -> "Saturday"
        DayOfWeek.SUNDAY -> "Sunday"
        DayOfWeek.MONDAY -> "Monday"
        DayOfWeek.TUESDAY -> "Tuesday"
        DayOfWeek.WEDNESDAY -> "Wednesday"
        DayOfWeek.THURSDAY -> "Thursday"
        DayOfWeek.FRIDAY -> "Friday"
    }
}
