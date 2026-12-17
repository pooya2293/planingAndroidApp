package com.example.calendar

import java.time.DayOfWeek
import java.time.LocalDate

enum class CalendarSeason(
    val persianTitle: String,
    val englishTitle: String
) {
    SPRING("بهار", "Spring"),
    SUMMER("تابستان", "Summer"),
    AUTUMN("پاییز", "Autumn"),
    WINTER("زمستان", "Winter");

    companion object {
        fun fromJalaliMonth(month: Int): CalendarSeason = when (month) {
            in 1..3 -> SPRING
            in 4..6 -> SUMMER
            in 7..9 -> AUTUMN
            else -> WINTER
        }
    }
}

data class JalaliDate(
    val year: Int,
    val month: Int,
    val day: Int
) : Comparable<JalaliDate> {

    val season: CalendarSeason get() = CalendarSeason.fromJalaliMonth(month)

    /**
     * Week index within the Jalali month matching the 1-7, 8-14, 15-21, 22-end structure.
     */
    val weekOfMonth: Int get() = ((day - 1) / 7) + 1

    fun monthLength(): Int = JalaliCalendar.monthLength(year, month)

    fun toLocalDate(): LocalDate = JalaliCalendar.jalaliToGregorian(year, month, day)

    fun dayOfWeek(): DayOfWeek = toLocalDate().dayOfWeek

    fun persianWeekdayName(): String = JalaliCalendar.persianWeekdayName(dayOfWeek())

    fun persianMonthName(): String = JalaliCalendar.persianMonthName(month)

    fun formatPersianHeader(): String {
        val wd = persianWeekdayName()
        val d = JalaliCalendar.toPersianDigits(day)
        val m = persianMonthName()
        val y = JalaliCalendar.toPersianDigits(year)
        return "$wd $d $m $y"
    }

    fun formatMonthYearPersian(): String =
        "${persianMonthName()} ${JalaliCalendar.toPersianDigits(year)}"

    override fun compareTo(other: JalaliDate): Int =
        compareValuesBy(this, other, { it.year }, { it.month }, { it.day })
}

/**
 * Exact Jalali (Solar Hijri) <-> Gregorian LocalDate converter verified across modern leap years
 * (including 1403 leap year, 1404-1407 common years, and Gregorian leap years).
 */
object JalaliCalendar {

    private val persianMonths = listOf(
        "فروردین", "اردیبهشت", "خرداد",
        "تیر", "مرداد", "شهریور",
        "مهر", "آبان", "آذر",
        "دی", "بهمن", "اسفند"
    )

    private val leapRemainders33 = setOf(1, 5, 9, 13, 17, 22, 26, 30)

    fun isJalaliLeapYear(jy: Int): Boolean {
        val mod = ((jy % 33) + 33) % 33
        return mod in leapRemainders33
    }

    fun monthLength(jy: Int, jm: Int): Int = when {
        jm in 1..6 -> 31
        jm in 7..11 -> 30
        jm == 12 -> if (isJalaliLeapYear(jy)) 30 else 29
        else -> 30
    }

    fun persianMonthName(month: Int): String =
        persianMonths.getOrElse(month - 1) { "فروردین" }

    fun persianWeekdayName(dayOfWeek: DayOfWeek): String = when (dayOfWeek) {
        DayOfWeek.SATURDAY -> "شنبه"
        DayOfWeek.SUNDAY -> "یکشنبه"
        DayOfWeek.MONDAY -> "دوشنبه"
        DayOfWeek.TUESDAY -> "سه‌شنبه"
        DayOfWeek.WEDNESDAY -> "چهارشنبه"
        DayOfWeek.THURSDAY -> "پنج‌شنبه"
        DayOfWeek.FRIDAY -> "جمعه"
    }

    fun toPersianDigits(number: Int): String = toPersianDigits(number.toString())

    fun toPersianDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            if (ch in '0'..'9') {
                sb.append(('۰'.code + (ch - '0')).toChar())
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun gregorianToJalali(date: LocalDate): JalaliDate {
        val gy = date.year
        val gm = date.monthValue
        val gd = date.dayOfMonth

        val gdm = intArrayOf(0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334)
        val gy2 = if (gm > 2) gy + 1 else gy
        var days = 355666 +
            (365 * gy) +
            ((gy2 + 3) / 4) -
            ((gy2 + 99) / 100) +
            ((gy2 + 399) / 400) +
            gd +
            gdm[gm - 1]
        var jy = -1595 + (33 * (days / 12053))
        days %= 12053
        jy += 4 * (days / 1461)
        days %= 1461
        if (days > 365) {
            jy += (days - 1) / 365
            days = (days - 1) % 365
        }
        val jm: Int
        val jd: Int
        if (days < 186) {
            jm = 1 + (days / 31)
            jd = 1 + (days % 31)
        } else {
            jm = 7 + ((days - 186) / 30)
            jd = 1 + ((days - 186) % 30)
        }
        return JalaliDate(jy, jm, jd)
    }

    fun jalaliToGregorian(jy: Int, jm: Int, jd: Int): LocalDate {
        val jyAdj = jy + 1595
        var days = -355668 +
            (365 * jyAdj) +
            ((jyAdj / 33) * 8) +
            (((jyAdj % 33) + 3) / 4) +
            jd +
            (if (jm < 7) (jm - 1) * 31 else ((jm - 7) * 30) + 186)
        var gy = 400 * (days / 146097)
        days %= 146097
        if (days > 36524) {
            gy += 100 * (--days / 36524)
            days %= 36524
            if (days >= 365) days++
        }
        gy += 4 * (days / 1461)
        days %= 1461
        if (days > 365) {
            gy += (days - 1) / 365
            days = (days - 1) % 365
        }
        var gd = days + 1
        val salA = intArrayOf(
            0, 31, if ((gy % 4 == 0 && gy % 100 != 0) || (gy % 400 == 0)) 29 else 28,
            31, 30, 31, 30, 31, 31, 30, 31, 30, 31
        )
        var gm = 0
        while (gm < 13 && gd > salA[gm]) {
            gd -= salA[gm]
            gm++
        }
        return LocalDate.of(gy, gm, gd)
    }

    /**
     * Returns the next Persian New Year (1 Farvardin) strictly after [fromDate]
     * (or the upcoming year's 1 Farvardin if [fromDate] is already 1 Farvardin).
     */
    fun nextPersianNewYearAfter(fromDate: LocalDate): LocalDate {
        val j = gregorianToJalali(fromDate)
        return jalaliToGregorian(j.year + 1, 1, 1)
    }

    fun addJalaliMonths(year: Int, month: Int, deltaMonths: Int): Pair<Int, Int> {
        val total = (year * 12 + (month - 1)) + deltaMonths
        val nextYear = Math.floorDiv(total, 12)
        val nextMonth = Math.floorMod(total, 12) + 1
        return nextYear to nextMonth
    }

    fun weekRangeForJalaliDate(j: JalaliDate): Pair<Int, Int> {
        val len = j.monthLength()
        val start = ((j.weekOfMonth - 1) * 7) + 1
        val end = minOf(start + 6, len)
        return start to end
    }
}
