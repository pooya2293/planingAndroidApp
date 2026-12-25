package com.example.data.model

import androidx.compose.ui.graphics.Color

enum class DashboardTab(val label: String) {
    STATS("Statistics"),
    HOME("Home"),
    HABITS("Your Goals")
}

enum class ClockPeriod(val shortLabel: String, val pillLabel: String) {
    AM("AM", "AM • Morning"),
    PM("PM", "PM • Afternoon")
}

data class BlockIcon(val key: String) {
    val isIconify: Boolean get() = key.startsWith(ICONIFY_PREFIX)
    val iconifyId: String? get() = if (isIconify) key.removePrefix(ICONIFY_PREFIX) else null

    val displayName: String
        get() = if (isIconify) {
            key.removePrefix(ICONIFY_PREFIX)
                .substringAfter(':')
                .split('-', '_')
                .filter { it.isNotBlank() }
                .joinToString(" ") { part -> part.replaceFirstChar { it.uppercase() } }
        } else {
            key.replaceFirstChar { it.uppercase() }
        }

    companion object {
        const val ICONIFY_PREFIX = "iconify:"

        val SLEEP = BlockIcon("sleep")
        val BOOK = BlockIcon("book")
        val CODE = BlockIcon("code")
        val COFFEE = BlockIcon("coffee")
        val DUMBBELL = BlockIcon("dumbbell")
        val UTENSILS = BlockIcon("utensils")
        val MUSIC = BlockIcon("music")
        val GAMEPAD = BlockIcon("gamepad")

        val entries: List<BlockIcon> = listOf(
            SLEEP, BOOK, CODE, COFFEE, DUMBBELL, UTENSILS, MUSIC, GAMEPAD
        )

        fun iconify(fullIconId: String): BlockIcon {
            val normalized = fullIconId.removePrefix(ICONIFY_PREFIX)
            return BlockIcon("$ICONIFY_PREFIX$normalized")
        }

        fun fromKey(key: String): BlockIcon {
            if (key.startsWith(ICONIFY_PREFIX)) return BlockIcon(key)
            if (key.contains(':') && !key.contains(' ')) return iconify(key)
            return entries.firstOrNull { it.key == key } ?: BOOK
        }
    }
}

enum class WeatherCondition {
    SUNNY,
    PARTLY,
    CLOUDY,
    FOG,
    RAIN,
    THUNDERSTORM,
    SNOW,
    CLEAR_NIGHT,
    PARTLY_NIGHT,
    UNKNOWN
}

data class WeatherSlot(
    val startTime: String,
    val endTime: String,
    val condition: WeatherCondition,
    val label: String,
    val temp: String,
    val fillHex: Long
)

enum class BlockExecutionStatus {
    SCHEDULED,
    IN_PROGRESS,
    COMPLETED,
    MISSED,
    POSTPONED,
    SKIPPED
}

data class ScheduleBlock(
    val id: String,
    val period: ClockPeriod,
    val start: String,
    val end: String,
    val label: String,
    val fillHex: Long,
    val icon: BlockIcon,
    val isCompleted: Boolean = false,
    val executionStatus: BlockExecutionStatus = if (isCompleted) BlockExecutionStatus.COMPLETED else BlockExecutionStatus.SCHEDULED,
    val focusStartedAtEpochMillis: Long? = null,
    val focusElapsedMs: Long = 0L,
    val isFocusPaused: Boolean = false,
    val startPromptSent: Boolean = false,
    val endPromptSent: Boolean = false,
    val isManualFocus: Boolean = false,
    val activityId: String? = null,
    val goalId: String? = null,
    val scheduledActivityId: String? = null,
    val dateKey: String? = null
) {
    val startMins: Int get() = toMins24(start)
    val endMins: Int get() = toMins24(end)
    val durationMins: Int get() = (endMins - startMins).coerceAtLeast(0)
    val fillColor: Color get() = Color(fillHex)
    val effectiveStatus: BlockExecutionStatus
        get() = if (isCompleted) BlockExecutionStatus.COMPLETED else executionStatus
}

data class ScheduleImpact(
    val shifted: Int = 0,
    val trimmed: Int = 0,
    val dropped: Int = 0,
    val overlappingCount: Int = 0,
    val modified: Boolean = false
)

data class UpcomingActivity(
    val id: String,
    val title: String,
    val durationLabel: String,
    val progressFraction: Float,
    val fillHex: Long,
    val icon: BlockIcon,
    val isCompleted: Boolean,
    val linkedBlockId: String? = null,
    val activityId: String? = null,
    val goalId: String? = null,
    val scheduledActivityId: String? = null
)

data class GoalItem(
    val id: String,
    val title: String,
    val percent: Int,
    val fillHex: Long,
    val icon: BlockIcon
)

enum class GoalActivityStatus(val label: String) {
    ACTIVE("Active"),
    IN_PROGRESS("In Progress"),
    COMPLETED("Completed");

    companion object {
        fun fromKey(raw: String): GoalActivityStatus =
            entries.firstOrNull { it.name == raw } ?: ACTIVE
    }
}

data class GoalNode(
    val id: String,
    val title: String,
    val parentGoalId: String?,
    val level: Int,
    val fillHex: Long = 0xFF8ABCE2L,
    val icon: BlockIcon = BlockIcon.BOOK,
    val sortOrder: Int = 0
)

data class GoalActivity(
    val id: String,
    val title: String,
    val goalId: String,
    val description: String = "",
    val status: GoalActivityStatus = GoalActivityStatus.ACTIVE,
    val fillHex: Long = 0xFFE5BC63L,
    val icon: BlockIcon = BlockIcon.BOOK,
    val defaultDurationMins: Int = 30,
    val isArchived: Boolean = false,
    val sortOrder: Int = 0
)

data class ScheduledActivity(
    val id: String,
    val activityId: String,
    val date: String,
    val startTime: String,
    val endTime: String,
    val linkedBlockBaseId: String? = null
)

enum class QuickLogKind(
    val id: String,
    val label: String,
    val description: String,
    val unitLabel: String,
    val quickIncrement: Int = 1
) {
    WATER("water", "Water", "Log +0.25L water", "L"),
    CIG("cig", "Cigarette", "Log 1 cigarette", "cig"),
    CAFFEINE("caffeine", "Coffee", "Log 1 caffeine cup", "cup"),
    PILLS("pills", "Vitamins", "Log 1 vitamin / pill", "tab"),
    VEGGIES("veggies", "Veggies", "Log 1 veggie serving", "srv"),
    FRUIT("fruit", "Fruit", "Log 1 fruit", "pcs"),
    NUTS("nuts", "Nuts", "Log 30g nuts", "g", quickIncrement = 30),
    TEA("tea", "Green Tea", "Log 1 cup green tea", "cup"),
    MEDITATION("meditation", "Meditate", "Log 10 min meditation", "min", quickIncrement = 10);

    companion object {
        fun fromId(id: String): QuickLogKind? = entries.firstOrNull { it.id == id }
    }
}

fun formatHabitCapsuleValue(
    kind: QuickLogKind,
    metrics: DailyMetrics,
    extraHabitCounts: Map<QuickLogKind, Int>
): String = when (kind) {
    QuickLogKind.WATER -> String.format(java.util.Locale.US, "%.1f/%.1fL", metrics.waterLiters, metrics.waterMaxLiters)
        .replace(".0/", "/")
    QuickLogKind.CAFFEINE -> "${metrics.caffeineCount}/${metrics.caffeineMax} cup"
    QuickLogKind.CIG -> "${metrics.cigCount}/${metrics.cigMax} cig"
    else -> "${extraHabitCounts[kind] ?: 0} ${kind.unitLabel}"
}

fun formatHabitLedgerValue(
    kind: QuickLogKind,
    metrics: DailyMetrics,
    extraHabitCounts: Map<QuickLogKind, Int>
): String = when (kind) {
    QuickLogKind.WATER -> "${metrics.waterLiters} / ${metrics.waterMaxLiters} L"
    QuickLogKind.CAFFEINE -> "${metrics.caffeineCount} / ${metrics.caffeineMax} cups"
    QuickLogKind.CIG -> "${metrics.cigCount} / ${metrics.cigMax} cigs"
    else -> "${extraHabitCounts[kind] ?: 0} ${kind.unitLabel}"
}

data class DailyMetrics(
    val calories: Int = 420,
    val proteinGrams: Int = 32,
    val waterLiters: Float = 1.2f,
    val waterMaxLiters: Float = 2.5f,
    val caffeineCount: Int = 2,
    val caffeineMax: Int = 4,
    val cigCount: Int = 1,
    val cigMax: Int = 5,
    val streakDays: Int = 0,
    val streakDailyRequirement: Int = 3,
    val todayCompletedQualifyingCount: Int = 0,
    val weeklyHolidays: Set<java.time.DayOfWeek> = setOf(java.time.DayOfWeek.FRIDAY),
    val earnedUsd: Double = 12.50,
    val bedtimeMins: Int = 1440,
    val sleepTrackingStartMins: Int = 1320,
    val sleepConfirmMins: Int = 180,
    val locationName: String = "Tehran, IR"
)

data class ChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val isPlaceholderNotice: Boolean = false
)

fun toMins24(hhmm: String): Int {
    val parts = hhmm.split(":")
    if (parts.size != 2) return 0
    val h = parts[0].toIntOrNull() ?: 0
    val m = parts[1].toIntOrNull() ?: 0
    return (h * 60 + m).coerceIn(0, 1440)
}

fun minsToHHMM(totalMins: Int): String {
    val clamped = totalMins.coerceIn(0, 1440)
    val hh = (clamped / 60).toString().padStart(2, '0')
    val mm = (clamped % 60).toString().padStart(2, '0')
    return "$hh:$mm"
}

fun formatDurationShort(mins: Int): String {
    val safe = mins.coerceAtLeast(0)
    val h = safe / 60
    val m = safe % 60
    return when {
        h > 0 && m > 0 -> "${h}h ${m}m"
        h > 0 -> "${h}h"
        else -> "${m}m"
    }
}
