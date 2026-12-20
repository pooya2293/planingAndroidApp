package com.example.data.sleep

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class SleepDetectionSource(val label: String, val shortBadge: String) {
    ALARM_AND_INTERACTION("Alarm & Screen Activity", "Alarm + Activity"),
    SCREEN_INACTIVITY_FALLBACK("Screen Inactivity Fallback", "Inactivity"),
    MISSED_ALARM_FALLBACK("Missed Alarm Fallback", "Missed Alarm"),
    POST_REBOOT_ESTIMATE("Post-Reboot Estimate", "After Restart"),
    USER_EDITED("Reviewed by You", "Edited");

    companion object {
        fun fromNameOrDefault(raw: String?): SleepDetectionSource =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
                ?: SCREEN_INACTIVITY_FALLBACK
    }
}

enum class SleepConfidence(val label: String) {
    HIGH("High confidence"),
    MEDIUM("Estimated"),
    LOW("Low confidence");

    companion object {
        fun fromNameOrDefault(raw: String?): SleepConfidence =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
                ?: MEDIUM
    }
}

/**
 * Domain model for an isolated sleep record. Never converted into a ScheduleBlock,
 * UpcomingActivity, GoalNode, or GoalActivity.
 *
 * [dateKey] is always the wake-up local date (YYYY-MM-DD), and [id] is deterministic
 * (`"sleep_$dateKey"`) to guarantee at most one primary sleep record per wake day.
 */
data class SleepRecord(
    val id: String,
    val dateKey: String,
    val bedtimeEpochMs: Long,
    val wakeEpochMs: Long,
    val durationMinutes: Int = computeSleepDurationMinutes(bedtimeEpochMs, wakeEpochMs),
    val source: SleepDetectionSource = SleepDetectionSource.SCREEN_INACTIVITY_FALLBACK,
    val confidence: SleepConfidence = SleepConfidence.MEDIUM,
    val detectedAlarmEpochMs: Long? = null,
    val isUserEdited: Boolean = false,
    val updatedAtEpochMs: Long = System.currentTimeMillis()
) {
    companion object {
        const val ID_PREFIX = "sleep_"

        fun deterministicIdForDate(dateKey: String): String = "$ID_PREFIX$dateKey"

        fun computeSleepDurationMinutes(bedtimeEpochMs: Long, wakeEpochMs: Long): Int {
            if (wakeEpochMs <= bedtimeEpochMs) return 0
            return ((wakeEpochMs - bedtimeEpochMs) / 60_000L).toInt().coerceIn(0, 24 * 60)
        }
    }
}

/**
 * Portion of a [SleepRecord] that falls within a single local calendar day `[0, 1440]` mins.
 * Overnight sleep produces two segments: `bedtime..1440` on the prior date and `0..wake` on wake date.
 */
data class SleepClockArc(
    val recordId: String,
    val dateKey: String,
    val startMins24: Int,
    val endMins24: Int,
    val startsPrevNight: Boolean,
    val endsNextMorning: Boolean,
    val isUserEdited: Boolean,
    val source: SleepDetectionSource,
    val totalDurationMinutes: Int
) {
    val spanMins: Int get() = (endMins24 - startMins24).coerceAtLeast(0)
}

data class SleepDayComparison(
    val dateKey: String,
    val shortLabel: String,
    val dayNumberLabel: String,
    val durationMinutes: Int,
    val hasRecord: Boolean,
    val isToday: Boolean,
    val isSelected: Boolean,
    val isFuture: Boolean,
    val record: SleepRecord?
)

data class SleepPeriodReport(
    val periodLabel: String,
    val trackedDaysCount: Int,
    val totalDaysInPeriod: Int,
    val averageDurationMinutes: Int,
    val shortestDurationMinutes: Int,
    val longestDurationMinutes: Int,
    val averageBedtimeMinutesFromMidnightWrapped: Int?, // e.g., 23:30 = -30, 00:45 = +45
    val averageWakeMinutesFromMidnight: Int?,
    val dayComparisons: List<SleepDayComparison>
) {
    val hasData: Boolean get() = trackedDaysCount > 0
}

/**
 * Splits any [records] overlapping local calendar date [dateKey] into drawable [SleepClockArc] bands.
 * Handles midnight boundaries cleanly using the given [zoneId].
 */
fun computeSleepArcsForDate(
    records: List<SleepRecord>,
    dateKey: String,
    zoneId: ZoneId = ZoneId.systemDefault()
): List<SleepClockArc> {
    val date = runCatching { LocalDate.parse(dateKey) }.getOrNull() ?: return emptyList()
    val dayStartMs = date.atStartOfDay(zoneId).toInstant().toEpochMilli()
    val dayEndMs = date.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()

    return records.mapNotNull { record ->
        if (record.wakeEpochMs <= record.bedtimeEpochMs) return@mapNotNull null
        val overlapStart = max(record.bedtimeEpochMs, dayStartMs)
        val overlapEnd = min(record.wakeEpochMs, dayEndMs)
        if (overlapEnd <= overlapStart) return@mapNotNull null

        val startMins = ((overlapStart - dayStartMs) / 60_000L).toInt().coerceIn(0, 1440)
        val endMins = ((overlapEnd - dayStartMs) / 60_000L).toInt().coerceIn(0, 1440)
        if (endMins <= startMins) return@mapNotNull null

        SleepClockArc(
            recordId = record.id,
            dateKey = dateKey,
            startMins24 = startMins,
            endMins24 = endMins,
            startsPrevNight = record.bedtimeEpochMs < dayStartMs,
            endsNextMorning = record.wakeEpochMs > dayEndMs,
            isUserEdited = record.isUserEdited,
            source = record.source,
            totalDurationMinutes = record.durationMinutes
        )
    }.sortedBy { it.startMins24 }
}

fun formatSleepDuration(minutes: Int): String {
    if (minutes <= 0) return "0m"
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h > 0 && m > 0 -> "${h}h ${m}m"
        h > 0 -> "${h}h"
        else -> "${m}m"
    }
}

fun formatEpochToTimeLabel(
    epochMs: Long,
    zoneId: ZoneId = ZoneId.systemDefault()
): String {
    val formatter = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    return Instant.ofEpochMilli(epochMs).atZone(zoneId).format(formatter)
}

fun formatWrappedBedtimeMinutes(wrappedMins: Int): String {
    val normalized = ((wrappedMins % 1440) + 1440) % 1440
    val h = normalized / 60
    val m = normalized % 60
    return String.format(Locale.US, "%02d:%02d", h, m)
}

fun formatMinutesOfDay(mins: Int): String {
    val normalized = ((mins % 1440) + 1440) % 1440
    val h = normalized / 60
    val m = normalized % 60
    return String.format(Locale.US, "%02d:%02d", h, m)
}

/**
 * Computes aggregated statistics for a period of dates (e.g., Jalali week or month).
 */
fun computeSleepPeriodReport(
    periodLabel: String,
    dates: List<LocalDate>,
    recordsByDateKey: Map<String, SleepRecord>,
    selectedDate: LocalDate,
    today: LocalDate,
    shortLabelForDate: (LocalDate) -> String,
    dayNumberForDate: (LocalDate) -> String,
    zoneId: ZoneId = ZoneId.systemDefault()
): SleepPeriodReport {
    val comparisons = dates.map { date ->
        val key = date.toString()
        val rec = recordsByDateKey[key]
        SleepDayComparison(
            dateKey = key,
            shortLabel = shortLabelForDate(date),
            dayNumberLabel = dayNumberForDate(date),
            durationMinutes = rec?.durationMinutes ?: 0,
            hasRecord = rec != null && rec.durationMinutes > 0,
            isToday = date == today,
            isSelected = date == selectedDate,
            isFuture = date.isAfter(today),
            record = rec
        )
    }

    val tracked = comparisons.mapNotNull { it.record }.filter { it.durationMinutes > 0 }
    val avgDuration = if (tracked.isNotEmpty()) {
        tracked.map { it.durationMinutes }.average().roundToInt()
    } else 0
    val minDuration = tracked.minOfOrNull { it.durationMinutes } ?: 0
    val maxDuration = tracked.maxOfOrNull { it.durationMinutes } ?: 0

    // Wrap bedtimes around midnight so 23:00 (-60) and 01:00 (+60) average cleanly to 00:00 (0)
    val avgBedtimeWrapped = if (tracked.isNotEmpty()) {
        tracked.map { rec ->
            val zdt = Instant.ofEpochMilli(rec.bedtimeEpochMs).atZone(zoneId)
            val mins = zdt.hour * 60 + zdt.minute
            if (mins >= 12 * 60) mins - 24 * 60 else mins
        }.average().roundToInt()
    } else null

    val avgWakeMins = if (tracked.isNotEmpty()) {
        tracked.map { rec ->
            val zdt = Instant.ofEpochMilli(rec.wakeEpochMs).atZone(zoneId)
            zdt.hour * 60 + zdt.minute
        }.average().roundToInt()
    } else null

    return SleepPeriodReport(
        periodLabel = periodLabel,
        trackedDaysCount = tracked.size,
        totalDaysInPeriod = dates.size,
        averageDurationMinutes = avgDuration,
        shortestDurationMinutes = minDuration,
        longestDurationMinutes = maxDuration,
        averageBedtimeMinutesFromMidnightWrapped = avgBedtimeWrapped,
        averageWakeMinutesFromMidnight = avgWakeMins,
        dayComparisons = comparisons
    )
}
