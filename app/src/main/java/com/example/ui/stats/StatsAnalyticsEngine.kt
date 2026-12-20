package com.example.ui.stats

import com.example.calendar.JalaliCalendar
import com.example.calendar.JalaliDate
import com.example.data.model.BlockExecutionStatus
import com.example.data.model.BlockIcon
import com.example.data.model.GoalActivity
import com.example.data.model.GoalNode
import com.example.data.model.ScheduleBlock
import com.example.data.model.UpcomingActivity
import com.example.data.repository.ScheduleDecisionEngine
import com.example.ui.components.cleanActivityTitleForEdit
import com.example.ui.components.parseDurationMinutesFallback
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

enum class StatsReportPeriod {
    DAILY,
    WEEKLY,
    MONTHLY
}

enum class StatsSliceMode {
    ACTIVITIES,
    GOALS
}

enum class StatsChartType {
    PERCENT_BAR,
    PIE,
    COLUMN
}

data class StatsWeekdayEntry(
    val date: LocalDate,
    val dateKey: String,
    val jalaliDate: JalaliDate,
    val persianWeekday: String,
    val jalaliDayDigits: String,
    val isSelected: Boolean,
    val isToday: Boolean,
    val totalMinutes: Int
)

data class StatsTrendPoint(
    val id: String,
    val dateKey: String,
    val label: String,
    val shortLabel: String,
    val totalMinutes: Int,
    val goalMinutes: Int,
    val isToday: Boolean,
    val isHighlighted: Boolean
) {
    fun minutesForMode(mode: StatsSliceMode): Int = when (mode) {
        StatsSliceMode.ACTIVITIES -> totalMinutes
        StatsSliceMode.GOALS -> goalMinutes
    }
}

data class StatsWeekBucket(
    val weekIndex: Int,
    val label: String,
    val rangeLabel: String,
    val totalMinutes: Int,
    val goalMinutes: Int,
    val activeDaysCount: Int
) {
    fun minutesForMode(mode: StatsSliceMode): Int = when (mode) {
        StatsSliceMode.ACTIVITIES -> totalMinutes
        StatsSliceMode.GOALS -> goalMinutes
    }
}

data class StatsSliceItem(
    val id: String,
    val label: String,
    val minutes: Int,
    /** Percentage share of the active slice mode's total tracked minutes (0..100). */
    val percentOfTotal: Float,
    /** Percentage share of the reporting period's full time capacity (periodDays * 1440m, 0..100). */
    val percentOfDay: Float,
    val fillHex: Long,
    val icon: BlockIcon,
    val entryCount: Int,
    val completedCount: Int,
    val goalNode: GoalNode? = null
)

data class StatsDayAnalytics(
    val dateKey: String,
    val totalTrackedMins: Int,
    val totalGoalTrackedMins: Int,
    val unlinkedMinutes: Int,
    val unlinkedEntriesCount: Int,
    val percentOfDayAllocated: Float,
    val totalEntries: Int,
    val completedEntries: Int,
    val activityItems: List<StatsSliceItem>,
    val goalItems: List<StatsSliceItem>,
    val period: StatsReportPeriod = StatsReportPeriod.DAILY,
    val periodDaysCount: Int = 1,
    val activeDaysCount: Int = if (totalTrackedMins > 0) 1 else 0,
    val goalActiveDaysCount: Int = if (totalGoalTrackedMins > 0) 1 else 0,
    val dailyTrendPoints: List<StatsTrendPoint> = emptyList(),
    val monthWeekBuckets: List<StatsWeekBucket> = emptyList()
) {
    val topActivity: StatsSliceItem? get() = activityItems.firstOrNull()
    val topGoal: StatsSliceItem? get() = goalItems.firstOrNull()

    fun itemsForMode(mode: StatsSliceMode): List<StatsSliceItem> = when (mode) {
        StatsSliceMode.ACTIVITIES -> activityItems
        StatsSliceMode.GOALS -> goalItems
    }

    fun totalMinsForMode(mode: StatsSliceMode): Int = when (mode) {
        StatsSliceMode.ACTIVITIES -> totalTrackedMins
        StatsSliceMode.GOALS -> totalGoalTrackedMins
    }

    fun topItemForMode(mode: StatsSliceMode): StatsSliceItem? = when (mode) {
        StatsSliceMode.ACTIVITIES -> topActivity
        StatsSliceMode.GOALS -> topGoal
    }

    fun activeDaysForMode(mode: StatsSliceMode): Int = when (mode) {
        StatsSliceMode.ACTIVITIES -> activeDaysCount
        StatsSliceMode.GOALS -> goalActiveDaysCount
    }

    fun averageMinutesPerPeriodDay(mode: StatsSliceMode): Int {
        val total = totalMinsForMode(mode)
        if (total <= 0 || periodDaysCount <= 0) return 0
        return (total.toFloat() / periodDaysCount.toFloat()).roundToInt()
    }

    fun averageMinutesPerActiveDay(mode: StatsSliceMode): Int {
        val total = totalMinsForMode(mode)
        val active = activeDaysForMode(mode)
        if (total <= 0 || active <= 0) return 0
        return (total.toFloat() / active.toFloat()).roundToInt()
    }

    fun peakTrendPointForMode(mode: StatsSliceMode): StatsTrendPoint? =
        dailyTrendPoints
            .filter { it.minutesForMode(mode) > 0 }
            .maxByOrNull { it.minutesForMode(mode) }
}

private data class LogicalTrackedEntry(
    val key: String,
    val title: String,
    val minutes: Int,
    val fillHex: Long,
    val icon: BlockIcon,
    val isCompleted: Boolean,
    val directGoal: GoalNode?
)

object StatsAnalyticsEngine {

    const val FULL_DAY_MINUTES = 1440f

    /**
     * Returns the 7 days of the Jalali week (Saturday through Friday) containing [anchorDate].
     */
    fun jalaliWeekDays(
        anchorDate: LocalDate,
        selectedDate: LocalDate,
        today: LocalDate,
        dayMinutesMap: Map<String, Int>
    ): List<StatsWeekdayEntry> {
        val diffFromSaturday = (anchorDate.dayOfWeek.value - DayOfWeek.SATURDAY.value + 7) % 7
        val saturday = anchorDate.minusDays(diffFromSaturday.toLong())
        return (0 until 7).map { offset ->
            val date = saturday.plusDays(offset.toLong())
            val key = date.toString()
            val jalali = JalaliCalendar.gregorianToJalali(date)
            StatsWeekdayEntry(
                date = date,
                dateKey = key,
                jalaliDate = jalali,
                persianWeekday = JalaliCalendar.persianWeekdayName(date.dayOfWeek),
                jalaliDayDigits = JalaliCalendar.toPersianDigits(jalali.day),
                isSelected = date == selectedDate,
                isToday = date == today,
                totalMinutes = dayMinutesMap[key] ?: 0
            )
        }
    }

    /**
     * Returns all Gregorian LocalDates belonging to the Jalali month containing [anchorDate].
     */
    fun jalaliMonthDates(anchorDate: LocalDate): List<LocalDate> {
        val j = JalaliCalendar.gregorianToJalali(anchorDate)
        val length = JalaliCalendar.monthLength(j.year, j.month)
        return (1..length).map { day ->
            JalaliCalendar.jalaliToGregorian(j.year, j.month, day)
        }
    }

    /**
     * Formats the Jalali month & year header in Persian, e.g. "آذر ۱۴۰۵".
     */
    fun formatJalaliMonthHeader(anchorDate: LocalDate): String =
        JalaliCalendar.gregorianToJalali(anchorDate).formatMonthYearPersian()

    /**
     * Formats the Jalali week span header in Persian, e.g. "۲۱ تا ۲۷ آذر ۱۴۰۵".
     */
    fun formatJalaliWeekRange(weekDays: List<StatsWeekdayEntry>): String {
        if (weekDays.isEmpty()) return ""
        val first = weekDays.first().jalaliDate
        val last = weekDays.last().jalaliDate
        return when {
            first.year == last.year && first.month == last.month -> {
                "${JalaliCalendar.toPersianDigits(first.day)} تا ${JalaliCalendar.toPersianDigits(last.day)} ${last.persianMonthName()} ${JalaliCalendar.toPersianDigits(last.year)}"
            }
            first.year == last.year -> {
                "${JalaliCalendar.toPersianDigits(first.day)} ${first.persianMonthName()} تا ${JalaliCalendar.toPersianDigits(last.day)} ${last.persianMonthName()} ${JalaliCalendar.toPersianDigits(last.year)}"
            }
            else -> {
                "${JalaliCalendar.toPersianDigits(first.day)} ${first.persianMonthName()} ${JalaliCalendar.toPersianDigits(first.year)} تا ${JalaliCalendar.toPersianDigits(last.day)} ${last.persianMonthName()} ${JalaliCalendar.toPersianDigits(last.year)}"
            }
        }
    }

    /**
     * Shifts [anchorDate] by [deltaMonths] in the Jalali calendar, clamping the day cleanly
     * to the target month's length (e.g. 31st -> 30th or 29th for Esfand).
     */
    fun shiftJalaliMonth(anchorDate: LocalDate, deltaMonths: Int): LocalDate {
        val j = JalaliCalendar.gregorianToJalali(anchorDate)
        val (targetYear, targetMonth) = JalaliCalendar.addJalaliMonths(j.year, j.month, deltaMonths)
        val clampedDay = j.day.coerceIn(1, JalaliCalendar.monthLength(targetYear, targetMonth))
        return JalaliCalendar.jalaliToGregorian(targetYear, targetMonth, clampedDay)
    }

    private fun extractLogicalEntriesForDate(
        dateKey: String,
        blocks: List<ScheduleBlock>,
        activities: List<UpcomingActivity>,
        goalNodeById: Map<String, GoalNode>,
        goalActivityById: Map<String, GoalActivity>
    ): List<LogicalTrackedEntry> {
        val activityByBaseBlockId = mutableMapOf<String, UpcomingActivity>()
        val activityByScheduledId = mutableMapOf<String, UpcomingActivity>()
        activities.forEach { act ->
            act.linkedBlockId?.takeIf { it.isNotBlank() }?.let { linked ->
                activityByBaseBlockId[ScheduleDecisionEngine.baseIdOf(linked)] = act
            }
            act.scheduledActivityId?.takeIf { it.isNotBlank() }?.let { schedId ->
                activityByScheduledId[schedId] = act
            }
        }

        val entries = mutableListOf<LogicalTrackedEntry>()
        val matchedActivityIds = mutableSetOf<String>()

        // 1. Group split AM/PM ScheduleBlocks by baseId so overnight/noon-spanning tasks count once.
        val groupedBlocks = blocks
            .sortedBy { it.startMins }
            .groupBy { ScheduleDecisionEngine.baseIdOf(it.id) }

        groupedBlocks.forEach { (baseId, segments) ->
            val duration = segments.sumOf { it.durationMins }
            if (duration <= 0) return@forEach

            val primary = segments.first()
            val linkedActivity = activityByBaseBlockId[baseId]
                ?: primary.scheduledActivityId?.let { activityByScheduledId[it] }
                ?: segments.firstNotNullOfOrNull { seg ->
                    seg.scheduledActivityId?.let { activityByScheduledId[it] }
                }
            if (linkedActivity != null) {
                matchedActivityIds += linkedActivity.id
            }

            // Strictly resolve the directly associated goal only (never walk to parent goals).
            val directGoalId = segments.firstNotNullOfOrNull { seg ->
                seg.goalId?.takeIf { it in goalNodeById }
            } ?: linkedActivity?.goalId?.takeIf { it in goalNodeById }
                ?: segments.firstNotNullOfOrNull { seg ->
                    seg.activityId?.let { actId -> goalActivityById[actId]?.goalId }
                        ?.takeIf { it in goalNodeById }
                }
                ?: linkedActivity?.activityId?.let { actId ->
                    goalActivityById[actId]?.goalId?.takeIf { it in goalNodeById }
                }

            val cleanTitle = cleanActivityTitleForEdit(primary.label).ifBlank { primary.label.trim() }
            val completed = segments.all { it.effectiveStatus == BlockExecutionStatus.COMPLETED } ||
                (linkedActivity?.isCompleted == true)

            entries += LogicalTrackedEntry(
                key = "$dateKey::blk:$baseId",
                title = cleanTitle.ifBlank { "Activity" },
                minutes = duration,
                fillHex = primary.fillHex,
                icon = primary.icon,
                isCompleted = completed,
                directGoal = directGoalId?.let { goalNodeById[it] }
            )
        }

        // 2. Include unscheduled UpcomingActivities that have no corresponding block on this date.
        activities.forEach { act ->
            if (act.id in matchedActivityIds) return@forEach
            val parsedMins = parseDurationMinutesFallback(act.durationLabel).coerceAtLeast(0)
            if (parsedMins <= 0) return@forEach

            val directGoalId = act.goalId?.takeIf { it in goalNodeById }
                ?: act.activityId?.let { actId ->
                    goalActivityById[actId]?.goalId?.takeIf { it in goalNodeById }
                }

            val cleanTitle = cleanActivityTitleForEdit(act.title).ifBlank { act.title.trim() }
            entries += LogicalTrackedEntry(
                key = "$dateKey::act:${act.id}",
                title = cleanTitle.ifBlank { "Activity" },
                minutes = parsedMins,
                fillHex = act.fillHex,
                icon = act.icon,
                isCompleted = act.isCompleted,
                directGoal = directGoalId?.let { goalNodeById[it] }
            )
        }

        return entries
    }

    /**
     * Computes accurate day-level duration analytics across both individual Activities and
     * directly linked Goals without double-counting AM/PM split ScheduleBlocks or matching
     * UpcomingActivity rows.
     */
    fun computeDayAnalytics(
        dateKey: String,
        blocks: List<ScheduleBlock>,
        activities: List<UpcomingActivity>,
        goalNodes: List<GoalNode>,
        goalActivities: List<GoalActivity> = emptyList()
    ): StatsDayAnalytics {
        val date = runCatching { LocalDate.parse(dateKey) }.getOrNull() ?: LocalDate.now()
        return computePeriodAnalytics(
            period = StatsReportPeriod.DAILY,
            dates = listOf(date),
            selectedDate = date,
            today = date,
            blocksByDate = mapOf(dateKey to blocks),
            activitiesByDate = mapOf(dateKey to activities),
            goalNodes = goalNodes,
            goalActivities = goalActivities
        )
    }

    /**
     * Computes accurate aggregated analytics across any reporting period (Daily, Weekly, or Monthly)
     * with per-day trend series and Jalali week-of-month rollups for monthly reports.
     */
    fun computePeriodAnalytics(
        period: StatsReportPeriod,
        dates: List<LocalDate>,
        selectedDate: LocalDate,
        today: LocalDate,
        blocksByDate: Map<String, List<ScheduleBlock>>,
        activitiesByDate: Map<String, List<UpcomingActivity>>,
        goalNodes: List<GoalNode>,
        goalActivities: List<GoalActivity> = emptyList()
    ): StatsDayAnalytics {
        val goalNodeById = goalNodes.associateBy { it.id }
        val goalActivityById = goalActivities.associateBy { it.id }
        val periodDaysCount = dates.size.coerceAtLeast(1)
        val capacityMinutes = FULL_DAY_MINUTES * periodDaysCount.toFloat()

        val allEntries = mutableListOf<LogicalTrackedEntry>()
        val trendPoints = mutableListOf<StatsTrendPoint>()
        var activeDaysCount = 0
        var goalActiveDaysCount = 0

        val bucketTotals = LinkedHashMap<Int, Pair<Int, Int>>() // weekIndex -> (totalMins, goalMins)
        val bucketActiveDays = LinkedHashMap<Int, Int>()
        val bucketDayRanges = LinkedHashMap<Int, Pair<Int, Int>>() // weekIndex -> (minDay, maxDay)

        dates.forEach { date ->
            val key = date.toString()
            val jalali = JalaliCalendar.gregorianToJalali(date)
            val dayEntries = extractLogicalEntriesForDate(
                dateKey = key,
                blocks = blocksByDate[key].orEmpty(),
                activities = activitiesByDate[key].orEmpty(),
                goalNodeById = goalNodeById,
                goalActivityById = goalActivityById
            )
            allEntries += dayEntries

            val dayTotalMins = dayEntries.sumOf { it.minutes }
            val dayGoalMins = dayEntries.filter { it.directGoal != null }.sumOf { it.minutes }
            if (dayTotalMins > 0) activeDaysCount += 1
            if (dayGoalMins > 0) goalActiveDaysCount += 1

            val weekdayName = JalaliCalendar.persianWeekdayName(date.dayOfWeek)
            val dayDigits = JalaliCalendar.toPersianDigits(jalali.day)
            trendPoints += StatsTrendPoint(
                id = key,
                dateKey = key,
                label = if (period == StatsReportPeriod.MONTHLY) {
                    "$dayDigits ${jalali.persianMonthName()}"
                } else {
                    "$weekdayName $dayDigits ${jalali.persianMonthName()}"
                },
                shortLabel = if (period == StatsReportPeriod.WEEKLY) weekdayName else dayDigits,
                totalMinutes = dayTotalMins,
                goalMinutes = dayGoalMins,
                isToday = date == today,
                isHighlighted = date == selectedDate
            )

            if (period == StatsReportPeriod.MONTHLY) {
                val weekIdx = ((jalali.day - 1) / 7) + 1
                val prev = bucketTotals[weekIdx] ?: (0 to 0)
                bucketTotals[weekIdx] = (prev.first + dayTotalMins) to (prev.second + dayGoalMins)
                if (dayTotalMins > 0) {
                    bucketActiveDays[weekIdx] = (bucketActiveDays[weekIdx] ?: 0) + 1
                }
                val prevRange = bucketDayRanges[weekIdx]
                bucketDayRanges[weekIdx] = if (prevRange == null) {
                    jalali.day to jalali.day
                } else {
                    minOf(prevRange.first, jalali.day) to maxOf(prevRange.second, jalali.day)
                }
            }
        }

        val monthWeekBuckets = if (period == StatsReportPeriod.MONTHLY) {
            bucketTotals.entries.sortedBy { it.key }.map { (weekIdx, totals) ->
                val range = bucketDayRanges[weekIdx] ?: (1 to 7)
                val rangeStr = if (range.first == range.second) {
                    JalaliCalendar.toPersianDigits(range.first)
                } else {
                    "${JalaliCalendar.toPersianDigits(range.first)}–${JalaliCalendar.toPersianDigits(range.second)}"
                }
                StatsWeekBucket(
                    weekIndex = weekIdx,
                    label = "هفته ${JalaliCalendar.toPersianDigits(weekIdx)}",
                    rangeLabel = rangeStr,
                    totalMinutes = totals.first,
                    goalMinutes = totals.second,
                    activeDaysCount = bucketActiveDays[weekIdx] ?: 0
                )
            }
        } else {
            emptyList()
        }

        val totalTrackedMins = allEntries.sumOf { it.minutes }
        val completedEntries = allEntries.count { it.isCompleted }

        // Mode A: Aggregate identical activity names across the selected reporting period.
        val activityItems = if (totalTrackedMins <= 0) {
            emptyList()
        } else {
            allEntries
                .groupBy { it.title.lowercase(Locale.ROOT) }
                .map { (normalizedKey, group) ->
                    val minutes = group.sumOf { it.minutes }
                    val representative = group.maxByOrNull { it.minutes } ?: group.first()
                    StatsSliceItem(
                        id = "activity:$normalizedKey",
                        label = representative.title,
                        minutes = minutes,
                        percentOfTotal = (minutes.toFloat() / totalTrackedMins.toFloat()) * 100f,
                        percentOfDay = (minutes.toFloat() / capacityMinutes) * 100f,
                        fillHex = representative.fillHex,
                        icon = representative.icon,
                        entryCount = group.size,
                        completedCount = group.count { it.isCompleted },
                        goalNode = null
                    )
                }
                .sortedWith(compareByDescending<StatsSliceItem> { it.minutes }.thenBy { it.label.lowercase(Locale.ROOT) })
        }

        // Mode B: Aggregate strictly by directly associated existing GoalNode. Unlinked activities are excluded.
        val linkedEntries = allEntries.filter { it.directGoal != null }
        val unlinkedEntries = allEntries.filter { it.directGoal == null }
        val totalGoalTrackedMins = linkedEntries.sumOf { it.minutes }
        val unlinkedMinutes = unlinkedEntries.sumOf { it.minutes }

        val goalItems = if (totalGoalTrackedMins <= 0) {
            emptyList()
        } else {
            linkedEntries
                .groupBy { it.directGoal!!.id }
                .map { (goalId, group) ->
                    val goal = group.first().directGoal!!
                    val minutes = group.sumOf { it.minutes }
                    StatsSliceItem(
                        id = "goal:$goalId",
                        label = goal.title,
                        minutes = minutes,
                        percentOfTotal = (minutes.toFloat() / totalGoalTrackedMins.toFloat()) * 100f,
                        percentOfDay = (minutes.toFloat() / capacityMinutes) * 100f,
                        fillHex = goal.fillHex,
                        icon = goal.icon,
                        entryCount = group.size,
                        completedCount = group.count { it.isCompleted },
                        goalNode = goal
                    )
                }
                .sortedWith(compareByDescending<StatsSliceItem> { it.minutes }.thenBy { it.label.lowercase(Locale.ROOT) })
        }

        return StatsDayAnalytics(
            dateKey = dates.firstOrNull()?.toString() ?: selectedDate.toString(),
            totalTrackedMins = totalTrackedMins,
            totalGoalTrackedMins = totalGoalTrackedMins,
            unlinkedMinutes = unlinkedMinutes,
            unlinkedEntriesCount = unlinkedEntries.size,
            percentOfDayAllocated = ((totalTrackedMins.toFloat() / capacityMinutes) * 100f).coerceIn(0f, 100f),
            totalEntries = allEntries.size,
            completedEntries = completedEntries,
            activityItems = activityItems,
            goalItems = goalItems,
            period = period,
            periodDaysCount = periodDaysCount,
            activeDaysCount = activeDaysCount,
            goalActiveDaysCount = goalActiveDaysCount,
            dailyTrendPoints = trendPoints,
            monthWeekBuckets = monthWeekBuckets
        )
    }

    /**
     * Computes total tracked minutes per dateKey for dot indicators on the weekday selector.
     */
    fun computeDayMinutesMap(
        blocksByDate: Map<String, List<ScheduleBlock>>,
        activitiesByDate: Map<String, List<UpcomingActivity>>
    ): Map<String, Int> {
        val allDates = (blocksByDate.keys + activitiesByDate.keys).distinct()
        return allDates.associateWith { dateKey ->
            val analytics = computeDayAnalytics(
                dateKey = dateKey,
                blocks = blocksByDate[dateKey].orEmpty(),
                activities = activitiesByDate[dateKey].orEmpty(),
                goalNodes = emptyList(),
                goalActivities = emptyList()
            )
            analytics.totalTrackedMins
        }
    }

    fun formatPercent(value: Float): String {
        val rounded = value.roundToInt()
        return when {
            value <= 0f -> "0%"
            value < 1f -> "<1%"
            else -> "${rounded.coerceIn(0, 100)}%"
        }
    }
}
