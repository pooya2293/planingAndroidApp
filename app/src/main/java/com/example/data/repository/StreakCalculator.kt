package com.example.data.repository

import com.example.data.local.ScheduleBlockEntity
import com.example.data.local.UpcomingActivityEntity
import com.example.data.model.BlockExecutionStatus
import java.time.LocalDate

data class StreakCalculationResult(
    val streakDays: Int,
    val todayCompletedCount: Int,
    val completedCountsByDate: Map<String, Int>
)

/**
 * Computes consecutive daily streaks strictly from genuinely completed qualifying activities
 * per local calendar day. Linked UpcomingActivity + ScheduleBlock pairs (and -am/-pm split
 * halves sharing one base ID) are deduplicated so an activity is counted at most once.
 * Missed, unstarted, skipped, or postponed activities never contribute to streak.
 */
object StreakCalculator {

    fun completedQualifyingCountForDate(
        activities: List<UpcomingActivityEntity>,
        blocks: List<ScheduleBlockEntity>
    ): Int {
        val actsByKey = mutableMapOf<String, MutableList<UpcomingActivityEntity>>()
        val blocksByKey = mutableMapOf<String, MutableList<ScheduleBlockEntity>>()
        val keys = linkedSetOf<String>()

        activities.forEach { act ->
            val key = act.linkedBlockId
                ?.removeSuffix("-am")
                ?.removeSuffix("-pm")
                ?: "act:${act.id}"
            keys += key
            actsByKey.getOrPut(key) { mutableListOf() }.add(act)
        }

        blocks.forEach { blk ->
            val key = blk.id.removeSuffix("-am").removeSuffix("-pm")
            keys += key
            blocksByKey.getOrPut(key) { mutableListOf() }.add(blk)
        }

        var count = 0
        for (key in keys) {
            val groupActs = actsByKey[key].orEmpty()
            val groupBlocks = blocksByKey[key].orEmpty()
            val actDone = groupActs.any { it.isCompleted }
            val blockDone = groupBlocks.isNotEmpty() && groupBlocks.all { b ->
                b.isCompleted || b.executionStatus == BlockExecutionStatus.COMPLETED.name
            }
            if (actDone || blockDone) {
                count++
            }
        }
        return count
    }

    fun computeCompletedCountsByDate(
        allActivities: List<UpcomingActivityEntity>,
        allBlocks: List<ScheduleBlockEntity>
    ): Map<String, Int> {
        val actsByDate = allActivities.groupBy { it.dateKey }
        val blocksByDate = allBlocks.groupBy { it.dateKey }
        val allDateKeys = (actsByDate.keys + blocksByDate.keys)
        return allDateKeys.associateWith { dk ->
            completedQualifyingCountForDate(
                activities = actsByDate[dk].orEmpty(),
                blocks = blocksByDate[dk].orEmpty()
            )
        }
    }

    fun calculateStreak(
        today: LocalDate,
        allActivities: List<UpcomingActivityEntity>,
        allBlocks: List<ScheduleBlockEntity>,
        dailyRequirement: Int
    ): StreakCalculationResult {
        val countsByDate = computeCompletedCountsByDate(allActivities, allBlocks)
        return calculateStreakFromCounts(
            today = today,
            countsByDate = countsByDate,
            dailyRequirement = dailyRequirement
        )
    }

    fun calculateStreakFromCounts(
        today: LocalDate,
        countsByDate: Map<String, Int>,
        dailyRequirement: Int
    ): StreakCalculationResult {
        val req = dailyRequirement.coerceAtLeast(1)
        val todayCount = countsByDate[today.toString()] ?: 0

        // While today is still in progress (< req), an established streak from yesterday stays alive
        // until midnight rolls over without hitting today's requirement.
        var cursor = if (todayCount >= req) today else today.minusDays(1)
        var streak = 0
        while (true) {
            val doneOnDay = countsByDate[cursor.toString()] ?: 0
            if (doneOnDay >= req) {
                streak++
                cursor = cursor.minusDays(1)
            } else {
                break
            }
        }
        return StreakCalculationResult(
            streakDays = streak,
            todayCompletedCount = todayCount,
            completedCountsByDate = countsByDate
        )
    }
}
