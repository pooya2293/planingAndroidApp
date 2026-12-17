package com.example.calendar

import java.time.LocalDate

enum class DateCompletionStatus {
    COMPLETED,
    IN_PROGRESS,
    EMPTY,
    PLANNED_FUTURE,
    FUTURE
}

data class DaySummary(
    val dateKey: String,
    val totalActivities: Int = 0,
    val completedActivities: Int = 0,
    val totalBlocks: Int = 0,
    val completedBlocks: Int = 0
) {
    val hasPlan: Boolean get() = totalActivities > 0 || totalBlocks > 0

    fun computeStatus(date: LocalDate, today: LocalDate): DateCompletionStatus {
        if (date.isAfter(today)) {
            return if (hasPlan) DateCompletionStatus.PLANNED_FUTURE else DateCompletionStatus.FUTURE
        }
        if (!hasPlan) return DateCompletionStatus.EMPTY

        val allActivitiesDone = if (totalActivities > 0) completedActivities == totalActivities else true
        val allBlocksDone = if (totalBlocks > 0) completedBlocks == totalBlocks else true
        val allDone = allActivitiesDone && (totalActivities > 0 || allBlocksDone)

        return if (allDone) DateCompletionStatus.COMPLETED else DateCompletionStatus.IN_PROGRESS
    }
}

data class WeekProgressSummary(
    val weekId: String,
    val jalaliYear: Int,
    val jalaliMonth: Int,
    val weekNumber: Int,
    val startDay: Int,
    val endDay: Int,
    val plannedDays: Int,
    val completedDays: Int,
    val totalTasks: Int,
    val completedTasks: Int,
    val milestoneUnlocked: Boolean,
    val endJalaliMonth: Int = jalaliMonth,
    val firstWorkingDayLabel: String = ""
) {
    val progressFraction: Float
        get() = if (totalTasks > 0) (completedTasks.toFloat() / totalTasks.toFloat()).coerceIn(0f, 1f) else 0f

    fun formatPillTitle(): String = "هفته ${JalaliCalendar.toPersianDigits(weekNumber)}"

    fun formatDateSpan(): String {
        val mStart = JalaliCalendar.persianMonthName(jalaliMonth)
        return if (endJalaliMonth == jalaliMonth) {
            "${JalaliCalendar.toPersianDigits(startDay)} - ${JalaliCalendar.toPersianDigits(endDay)} $mStart"
        } else {
            val mEnd = JalaliCalendar.persianMonthName(endJalaliMonth)
            "${JalaliCalendar.toPersianDigits(startDay)} $mStart - ${JalaliCalendar.toPersianDigits(endDay)} $mEnd"
        }
    }
}

sealed interface CalendarPathEntry {
    val key: String

    data class SeasonTransitionBanner(
        override val key: String,
        val season: CalendarSeason,
        val jalaliYear: Int
    ) : CalendarPathEntry

    data class MonthTransitionBanner(
        override val key: String,
        val jalaliYear: Int,
        val jalaliMonth: Int,
        val season: CalendarSeason
    ) : CalendarPathEntry

    data class WeekHeaderItem(
        override val key: String,
        val progress: WeekProgressSummary
    ) : CalendarPathEntry

    data class DayNodeItem(
        override val key: String,
        val localDate: LocalDate,
        val dateKey: String,
        val jalaliDate: JalaliDate,
        val isToday: Boolean,
        val isHoliday: Boolean = false,
        val status: DateCompletionStatus,
        val summary: DaySummary,
        val horizontalBias: Float,
        val weekProgress: WeekProgressSummary?,
        val decorationKind: PathSideDecoration?
    ) : CalendarPathEntry

    data class NewYearContinuationFooter(
        override val key: String,
        val nextJalaliYear: Int
    ) : CalendarPathEntry
}

sealed interface PathSideDecoration {
    data class StickyQuote(val text: String, val isLeftSide: Boolean) : PathSideDecoration
    data class SeasonalPolaroid(val season: CalendarSeason, val isLeftSide: Boolean) : PathSideDecoration
    data class SeasonalSticker(val season: CalendarSeason, val variant: Int, val isLeftSide: Boolean) : PathSideDecoration
}

object CalendarPathBuilder {

    /**
     * S-curve horizontal biases mirroring the winding Duolingo path in the reference image.
     */
    private val curveBiases = listOf(0.0f, -0.34f, 0.08f, -0.26f, 0.24f, -0.14f, 0.30f)

    private val seasonalQuotes = mapOf(
        CalendarSeason.AUTUMN to listOf(
            "قدم‌های کوچک هر روز، تغییرهای بزرگ می‌سازند. ♡",
            "همین طور ادامه بده! :)",
            "با هر برگ پاییزی، عادت‌هایت را ریشه‌دارتر کن."
        ),
        CalendarSeason.WINTER to listOf(
            "روزهای سرد زمستان بهترین زمان ساختن نظم درونی است. ❄️",
            "یک قدم کوچک امروز، گرمای فرداست!",
            "استمرار تو از سرمای زمستان قوی‌تر است."
        ),
        CalendarSeason.SPRING to listOf(
            "بهار تازه، شروعی تازه برای برنامه‌هایت! 🌸",
            "هر روز مثل یک شکوفه رشد کن.",
            "با انرژی بهاری مسیرت را بساز!"
        ),
        CalendarSeason.SUMMER to listOf(
            "روزهای بلند تابستان را با تمرکز و شادی پر کن! ☀️",
            "قدم‌به‌قدم به هدف‌هایت نزدیک‌تر شو.",
            "انرژی خورشید را در برنامه‌ات جاری کن!"
        )
    )

    fun buildPathEntries(
        loadedDates: List<LocalDate>,
        today: LocalDate,
        summaries: Map<String, DaySummary>,
        hasReachedNewYearBoundary: Boolean,
        nextJalaliYear: Int,
        holidays: Set<java.time.DayOfWeek> = com.example.data.repository.WeekScheduleConfig.DEFAULT_HOLIDAYS
    ): List<CalendarPathEntry> {
        if (loadedDates.isEmpty()) return emptyList()

        val cleanHolidays = com.example.data.repository.WeekScheduleConfig.sanitizeHolidays(holidays)
        val firstWorkingDay = com.example.data.repository.WeekScheduleConfig.determineFirstWorkingDay(cleanHolidays)
        val firstWorkingLabel = com.example.data.repository.WeekScheduleConfig.shortPersianWeekdayLabel(firstWorkingDay)

        // Group loaded dates into working weeks starting on the dynamically resolved first working day
        val weekBuckets = linkedMapOf<String, MutableList<Pair<LocalDate, JalaliDate>>>()
        val weekStartByKey = mutableMapOf<String, LocalDate>()
        val datePairs = loadedDates.map { it to JalaliCalendar.gregorianToJalali(it) }
        datePairs.forEach { (loc, j) ->
            val wkStart = com.example.data.repository.WeekScheduleConfig.weekStartDateFor(loc, firstWorkingDay)
            val wkId = "wk-$wkStart-${firstWorkingDay.name}"
            weekStartByKey[wkId] = wkStart
            weekBuckets.getOrPut(wkId) { mutableListOf() }.add(loc to j)
        }

        val weekSummaryMap = mutableMapOf<String, WeekProgressSummary>()
        weekBuckets.forEach { (wkId, items) ->
            val wkStart = weekStartByKey[wkId] ?: items.first().first
            val wkEnd = wkStart.plusDays(6)
            val wkStartJ = JalaliCalendar.gregorianToJalali(wkStart)
            val wkEndJ = JalaliCalendar.gregorianToJalali(wkEnd)
            val anchorJ = items.first().second
            var plannedDays = 0
            var completedDays = 0
            var totalTasks = 0
            var completedTasks = 0

            items.forEach { (loc, _) ->
                val dk = loc.toString()
                val sum = summaries[dk] ?: DaySummary(dk)
                val status = sum.computeStatus(loc, today)
                if (sum.hasPlan) plannedDays++
                if (status == DateCompletionStatus.COMPLETED) completedDays++
                val dayItems = if (sum.totalActivities > 0) sum.totalActivities else sum.totalBlocks
                val dayDone = if (sum.totalActivities > 0) sum.completedActivities else sum.completedBlocks
                totalTasks += dayItems
                completedTasks += dayDone
            }

            // Milestone unlocked strictly by actual completed tasks/days (never merely by elapsed dates)
            val unlocked = (completedDays >= 3) || (totalTasks >= 3 && completedTasks == totalTasks)
            weekSummaryMap[wkId] = WeekProgressSummary(
                weekId = wkId,
                jalaliYear = anchorJ.year,
                jalaliMonth = wkStartJ.month,
                weekNumber = anchorJ.weekOfMonth,
                startDay = wkStartJ.day,
                endDay = wkEndJ.day,
                plannedDays = plannedDays,
                completedDays = completedDays,
                totalTasks = totalTasks,
                completedTasks = completedTasks,
                milestoneUnlocked = unlocked,
                endJalaliMonth = wkEndJ.month,
                firstWorkingDayLabel = firstWorkingLabel
            )
        }

        val entries = mutableListOf<CalendarPathEntry>()
        var prevMonthKey: String? = null
        var prevSeason: CalendarSeason? = null
        var prevWeekId: String? = null

        datePairs.forEachIndexed { idx, (loc, j) ->
            val dk = loc.toString()
            val monthKey = "${j.year}-${j.month}"
            val season = j.season
            val wkStart = com.example.data.repository.WeekScheduleConfig.weekStartDateFor(loc, firstWorkingDay)
            val wkId = "wk-$wkStart-${firstWorkingDay.name}"

            if (prevSeason != null && prevSeason != season) {
                entries += CalendarPathEntry.SeasonTransitionBanner(
                    key = "season-${j.year}-${season.name}-$idx",
                    season = season,
                    jalaliYear = j.year
                )
            }
            if (prevMonthKey != null && prevMonthKey != monthKey) {
                entries += CalendarPathEntry.MonthTransitionBanner(
                    key = "month-$monthKey",
                    jalaliYear = j.year,
                    jalaliMonth = j.month,
                    season = season
                )
            }

            val weekSummary = weekSummaryMap[wkId]
            val isNewWeek = prevWeekId != wkId
            if (isNewWeek && weekSummary != null && idx > 0) {
                entries += CalendarPathEntry.WeekHeaderItem(
                    key = "week-header-$wkId",
                    progress = weekSummary
                )
            }

            val sum = summaries[dk] ?: DaySummary(dk)
            val status = sum.computeStatus(loc, today)
            val bias = curveBiases[idx % curveBiases.size]
            val isLeftFree = bias >= 0f
            val decoration = pickSideDecoration(idx, season, isLeftFree)

            entries += CalendarPathEntry.DayNodeItem(
                key = "day-$dk",
                localDate = loc,
                dateKey = dk,
                jalaliDate = j,
                isToday = loc == today,
                isHoliday = loc.dayOfWeek in cleanHolidays,
                status = status,
                summary = sum,
                horizontalBias = bias,
                weekProgress = if (isNewWeek) weekSummary else null,
                decorationKind = decoration
            )

            prevMonthKey = monthKey
            prevSeason = season
            prevWeekId = wkId
        }

        if (hasReachedNewYearBoundary) {
            entries += CalendarPathEntry.NewYearContinuationFooter(
                key = "new-year-footer-$nextJalaliYear",
                nextJalaliYear = nextJalaliYear
            )
        }

        return entries
    }

    private fun pickSideDecoration(
        index: Int,
        season: CalendarSeason,
        preferRight: Boolean
    ): PathSideDecoration? {
        val quotes = seasonalQuotes[season].orEmpty()
        return when (index % 6) {
            0 -> if (quotes.isNotEmpty()) {
                PathSideDecoration.StickyQuote(quotes[(index / 6) % quotes.size], isLeftSide = false)
            } else null
            1 -> PathSideDecoration.SeasonalPolaroid(season, isLeftSide = false)
            2 -> PathSideDecoration.SeasonalSticker(season, variant = 0, isLeftSide = true)
            4 -> PathSideDecoration.SeasonalSticker(season, variant = 1, isLeftSide = true)
            5 -> if (quotes.size > 1) {
                PathSideDecoration.StickyQuote(quotes[1], isLeftSide = preferRight)
            } else null
            else -> null
        }
    }
}
