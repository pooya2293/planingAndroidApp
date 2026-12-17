package com.example.data.repository

import com.example.data.model.BlockExecutionStatus
import com.example.data.model.ClockPeriod
import com.example.data.model.ScheduleBlock
import com.example.data.model.minsToHHMM
import kotlin.math.max

/**
 * Pure conflict-free schedule operations for start/decline/postpone/replace/extend flows.
 */
object ScheduleDecisionEngine {

    /**
     * Returns up to [limit] chronological non-sleep scheduled activities occurring after
     * [currentBlock], excluding skipped/missed/completed blocks and any -am/-pm sibling of [currentBlock].
     */
    fun nextNonSleepAlternatives(
        allBlocks: List<ScheduleBlock>,
        currentBlock: ScheduleBlock,
        limit: Int = 3
    ): List<ScheduleBlock> {
        val currentBaseId = baseIdOf(currentBlock.id)
        val seenBases = hashSetOf(currentBaseId)
        val sorted = allBlocks.sortedBy { it.startMins }
        val result = mutableListOf<ScheduleBlock>()

        for (blk in sorted) {
            if (blk.isManualFocus) continue
            val base = baseIdOf(blk.id)
            if (base in seenBases) continue
            if (blk.startMins < currentBlock.startMins) continue
            if (blk.effectiveStatus == BlockExecutionStatus.COMPLETED ||
                blk.effectiveStatus == BlockExecutionStatus.MISSED ||
                blk.effectiveStatus == BlockExecutionStatus.SKIPPED
            ) continue
            if (NighttimeSleepResolver.classifySleepRole(blk.label, blk.icon) != SleepSemanticRole.NONE) continue

            seenBases += base
            result += blk
            if (result.size >= limit) break
        }
        return result
    }

    /**
     * Finds the earliest conflict-free time range `[start, start + duration]` on the same day
     * starting at or after [earliestCandidateStartMins], preserving duration and avoiding overlaps
     * with existing non-skipped blocks (as well as nighttime sleep boundary when applicable).
     */
    fun findNextFreeSlot(
        allBlocks: List<ScheduleBlock>,
        movingBlock: ScheduleBlock,
        earliestCandidateStartMins: Int
    ): Pair<Int, Int>? {
        val duration = movingBlock.durationMins.coerceAtLeast(MIN_DRAG_BLOCK_MINS)
        val movingBase = baseIdOf(movingBlock.id)
        val isSleep = NighttimeSleepResolver.isNighttimeSleepCandidate(movingBlock)
        val sleepWall = if (isSleep) 1440 else NighttimeSleepResolver.resolve(
            allBlocks.filterNot { baseIdOf(it.id) == movingBase }
        ).pmScheduleWallMins

        val others = allBlocks
            .filter { baseIdOf(it.id) != movingBase && it.effectiveStatus != BlockExecutionStatus.SKIPPED }
            .sortedBy { it.startMins }

        var cursor = earliestCandidateStartMins.coerceAtLeast(movingBlock.startMins + 5)
        // Round up to nearest 5 minutes cleanly if not already a multiple
        val rem = cursor % 5
        if (rem != 0) cursor += (5 - rem)

        for (other in others) {
            if (other.endMins <= cursor) continue
            if (cursor + duration <= other.startMins) {
                break
            }
            cursor = max(cursor, other.endMins)
        }

        // Check bounds: if it crosses 12:00 (720) inside a single-period block, keep clean or allow up to sleepWall/1440
        val maxLimit = if (isSleep) 1440 else sleepWall
        if (cursor + duration <= maxLimit) {
            return cursor to (cursor + duration)
        }
        // Fallback: allow up to 1440 if before midnight still has space after others
        if (cursor + duration <= 1440 && !isSleep) {
            return cursor to (cursor + duration)
        }
        return null
    }

    /**
     * Extends [targetBlock] by [addMinutes] (e.g., 10, 15, or 30), clamping safely to 1440 and
     * shifting any overlapping subsequent blocks cleanly forward without creating duplicates.
     */
    fun extendBlockAndResolveNeighbors(
        allBlocks: List<ScheduleBlock>,
        targetBlockId: String,
        addMinutes: Int
    ): List<ScheduleBlock> {
        val sorted = allBlocks.sortedBy { it.startMins }
        val idx = sorted.indexOfFirst { it.id == targetBlockId }
        if (idx == -1 || addMinutes <= 0) return sorted

        val target = sorted[idx]
        val newEnd = (target.endMins + addMinutes).coerceAtMost(1440)
        if (newEnd <= target.endMins) return sorted

        val before = sorted.take(idx)
        val extendedPeriod = when {
            target.startMins < 720 && newEnd > 720 -> target.period // preserve id/slot or cap below; wait: keep period consistent if possible
            target.startMins >= 720 -> ClockPeriod.PM
            else -> ClockPeriod.AM
        }
        val extended = target.copy(
            period = if (target.startMins < 720 && newEnd <= 720) ClockPeriod.AM else if (target.startMins >= 720) ClockPeriod.PM else extendedPeriod,
            end = minsToHHMM(newEnd),
            isCompleted = false,
            executionStatus = BlockExecutionStatus.IN_PROGRESS,
            endPromptSent = false
        )

        val after = mutableListOf<ScheduleBlock>()
        var cursor = newEnd
        for (blk in sorted.drop(idx + 1)) {
            if (blk.effectiveStatus == BlockExecutionStatus.SKIPPED) {
                after += blk
                continue
            }
            val dur = blk.durationMins.coerceAtLeast(MIN_DRAG_BLOCK_MINS)
            val s = max(blk.startMins, cursor).coerceAtMost((1440 - dur).coerceAtLeast(0))
            val e = (s + dur).coerceAtMost(1440)
            if (e > s) {
                val p = if (s < 720 && e <= 720) ClockPeriod.AM else ClockPeriod.PM
                after += blk.copy(
                    period = p,
                    start = minsToHHMM(s),
                    end = minsToHHMM(e)
                )
                cursor = e
            }
        }
        return (before + extended + after).sortedBy { it.startMins }
    }

    fun baseIdOf(blockId: String): String =
        blockId.removeSuffix("-am").removeSuffix("-pm")
}
