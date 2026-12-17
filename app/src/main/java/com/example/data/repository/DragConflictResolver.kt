package com.example.data.repository

import com.example.data.model.ClockPeriod
import com.example.data.model.ScheduleBlock
import com.example.data.model.ScheduleImpact
import com.example.data.model.formatDurationShort
import com.example.data.model.minsToHHMM
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

const val MIN_DRAG_BLOCK_MINS = 1

enum class DropConflictResolution {
    SPLIT_UNDERLYING,
    MOVE_UNDERLYING
}

data class PendingDropConflict(
    val period: ClockPeriod,
    val draggedBlock: ScheduleBlock,
    val targetStartMins: Int,
    val targetEndMins: Int,
    val overlappedBlocks: List<ScheduleBlock>
)

data class FreeDragResult(
    val previewBlocks: List<ScheduleBlock>,
    val impact: ScheduleImpact,
    val overlappingCount: Int
)

object DragConflictResolver {

    /**
     * Moves only [editedId] freely to [newStartM]..[newStartM + origDuration] so it can pass
     * cleanly over any other block without pushing neighbors mid-drag.
     */
    fun applyFreeDragPosition(
        baseList: List<ScheduleBlock>,
        editedId: String,
        newStartM: Int,
        minBound: Int,
        maxBound: Int
    ): FreeDragResult {
        val orig = baseList.firstOrNull { it.id == editedId }
            ?: return FreeDragResult(baseList, ScheduleImpact(), 0)
        val duration = orig.durationMins.coerceAtLeast(MIN_DRAG_BLOCK_MINS)
        val clampedStart = newStartM.coerceIn(minBound, (maxBound - duration).coerceAtLeast(minBound))
        val clampedEnd = (clampedStart + duration).coerceAtMost(maxBound)

        val updated = baseList.map { block ->
            if (block.id == editedId) {
                block.copy(
                    start = minsToHHMM(clampedStart),
                    end = minsToHHMM(clampedEnd)
                )
            } else {
                block
            }
        }
        val overlapCount = findOverlappingBlocks(baseList, editedId, clampedStart, clampedEnd).size
        return FreeDragResult(
            previewBlocks = updated,
            impact = ScheduleImpact(
                shifted = 0,
                trimmed = 0,
                dropped = 0,
                overlappingCount = overlapCount,
                modified = clampedStart != orig.startMins || clampedEnd != orig.endMins
            ),
            overlappingCount = overlapCount
        )
    }

    fun findOverlappingBlocks(
        blocks: List<ScheduleBlock>,
        draggedId: String,
        targetStartMins: Int,
        targetEndMins: Int
    ): List<ScheduleBlock> {
        return blocks
            .filter { b ->
                b.id != draggedId &&
                    b.startMins < targetEndMins &&
                    b.endMins > targetStartMins
            }
            .sortedBy { it.startMins }
    }

    /**
     * Places the dragged block cleanly at [targetStartMins..targetEndMins] and splits/trims
     * any underlying blocks around it (producing up to two halves if the dragged block lands
     * strictly inside a longer underlying block).
     */
    fun resolveDropWithSplit(
        baseBlocks: List<ScheduleBlock>,
        conflict: PendingDropConflict,
        minBound: Int,
        maxBound: Int
    ): List<ScheduleBlock> {
        val dropStart = conflict.targetStartMins.coerceIn(minBound, maxBound - MIN_DRAG_BLOCK_MINS)
        val dropEnd = conflict.targetEndMins.coerceIn(dropStart + MIN_DRAG_BLOCK_MINS, maxBound)
        val placedDragged = conflict.draggedBlock.copy(
            start = minsToHHMM(dropStart),
            end = minsToHHMM(dropEnd)
        )

        val usedIds = baseBlocks.map { it.id }.toMutableSet()
        val result = mutableListOf<ScheduleBlock>(placedDragged)

        for (b in baseBlocks) {
            if (b.id == conflict.draggedBlock.id) continue
            if (b.endMins <= dropStart || b.startMins >= dropEnd) {
                result += b
                continue
            }

            val leftStart = b.startMins
            val leftEnd = dropStart
            val leftDur = leftEnd - leftStart

            val rightStart = dropEnd
            val rightEnd = b.endMins
            val rightDur = rightEnd - rightStart

            val hasLeft = leftDur >= MIN_DRAG_BLOCK_MINS
            val hasRight = rightDur >= MIN_DRAG_BLOCK_MINS

            when {
                hasLeft && hasRight -> {
                    result += b.copy(
                        start = minsToHHMM(leftStart),
                        end = minsToHHMM(leftEnd)
                    )
                    val splitId = nextUniqueSplitId(b.id, usedIds)
                    usedIds += splitId
                    result += b.copy(
                        id = splitId,
                        start = minsToHHMM(rightStart),
                        end = minsToHHMM(rightEnd)
                    )
                }
                hasLeft -> {
                    result += b.copy(
                        start = minsToHHMM(leftStart),
                        end = minsToHHMM(leftEnd)
                    )
                }
                hasRight -> {
                    result += b.copy(
                        start = minsToHHMM(rightStart),
                        end = minsToHHMM(rightEnd)
                    )
                }
                // Else: underlying block was completely covered (< MIN_DRAG_BLOCK_MINS outside drop)
            }
        }

        return result.sortedBy { it.startMins }
    }

    /**
     * Places the dragged block at [targetStartMins..targetEndMins] and relocates collided block(s)
     * immediately adjacent to the dropped slot (right after [targetEndMins] or right before
     * [targetStartMins]), never throwing them across the clock face.
     */
    fun resolveDropWithMove(
        baseBlocks: List<ScheduleBlock>,
        conflict: PendingDropConflict,
        minBound: Int,
        maxBound: Int
    ): List<ScheduleBlock> {
        val dropStart = conflict.targetStartMins.coerceIn(minBound, maxBound - MIN_DRAG_BLOCK_MINS)
        val dropEnd = conflict.targetEndMins.coerceIn(dropStart + MIN_DRAG_BLOCK_MINS, maxBound)
        val placedDragged = conflict.draggedBlock.copy(
            start = minsToHHMM(dropStart),
            end = minsToHHMM(dropEnd)
        )

        val others = baseBlocks
            .filter { it.id != conflict.draggedBlock.id }
            .sortedBy { it.startMins }
        val overlapped = others.filter { it.startMins < dropEnd && it.endMins > dropStart }
        if (overlapped.isEmpty()) {
            return (others + placedDragged).sortedBy { it.startMins }
        }

        val nonOverlapped = others.filterNot { it.startMins < dropEnd && it.endMins > dropStart }
        val beforeNeighbors = nonOverlapped.filter { it.endMins <= dropStart }.sortedBy { it.startMins }
        val afterNeighbors = nonOverlapped.filter { it.startMins >= dropEnd }.sortedBy { it.startMins }

        val afterAttempt = placeOverlappedAfterDrop(
            dropEnd = dropEnd,
            overlapped = overlapped,
            afterNeighbors = afterNeighbors,
            maxBound = maxBound
        )
        val beforeAttempt = placeOverlappedBeforeDrop(
            dropStart = dropStart,
            overlapped = overlapped,
            beforeNeighbors = beforeNeighbors,
            minBound = minBound
        )

        return when {
            afterAttempt != null && beforeAttempt != null -> {
                if (beforeAttempt.neighborShifts < afterAttempt.neighborShifts) {
                    (beforeAttempt.blocks + placedDragged + afterNeighbors).sortedBy { it.startMins }
                } else {
                    (beforeNeighbors + placedDragged + afterAttempt.blocks).sortedBy { it.startMins }
                }
            }
            afterAttempt != null -> {
                (beforeNeighbors + placedDragged + afterAttempt.blocks).sortedBy { it.startMins }
            }
            beforeAttempt != null -> {
                (beforeAttempt.blocks + placedDragged + afterNeighbors).sortedBy { it.startMins }
            }
            else -> {
                packAdjacentLockedDrop(
                    placedDragged = placedDragged,
                    overlapped = overlapped,
                    beforeNeighbors = beforeNeighbors,
                    afterNeighbors = afterNeighbors,
                    minBound = minBound,
                    maxBound = maxBound
                )
            }
        }
    }

    private data class AdjacentAttempt(
        val blocks: List<ScheduleBlock>,
        val neighborShifts: Int
    )

    private fun placeOverlappedAfterDrop(
        dropEnd: Int,
        overlapped: List<ScheduleBlock>,
        afterNeighbors: List<ScheduleBlock>,
        maxBound: Int
    ): AdjacentAttempt? {
        val placed = mutableListOf<ScheduleBlock>()
        var cursor = dropEnd
        for (b in overlapped) {
            val dur = b.durationMins.coerceAtLeast(MIN_DRAG_BLOCK_MINS)
            val s = cursor
            val e = s + dur
            if (e > maxBound) return null
            placed += b.copy(start = minsToHHMM(s), end = minsToHHMM(e))
            cursor = e
        }
        var shifts = 0
        for (n in afterNeighbors) {
            val dur = n.durationMins.coerceAtLeast(MIN_DRAG_BLOCK_MINS)
            val s = max(cursor, n.startMins)
            val e = s + dur
            if (e > maxBound) return null
            if (s != n.startMins) shifts++
            placed += n.copy(start = minsToHHMM(s), end = minsToHHMM(e))
            cursor = e
        }
        return AdjacentAttempt(blocks = placed, neighborShifts = shifts)
    }

    private fun placeOverlappedBeforeDrop(
        dropStart: Int,
        overlapped: List<ScheduleBlock>,
        beforeNeighbors: List<ScheduleBlock>,
        minBound: Int
    ): AdjacentAttempt? {
        val placedReversed = mutableListOf<ScheduleBlock>()
        var cursor = dropStart
        for (b in overlapped.reversed()) {
            val dur = b.durationMins.coerceAtLeast(MIN_DRAG_BLOCK_MINS)
            val e = cursor
            val s = e - dur
            if (s < minBound) return null
            placedReversed += b.copy(start = minsToHHMM(s), end = minsToHHMM(e))
            cursor = s
        }
        var shifts = 0
        for (n in beforeNeighbors.reversed()) {
            val dur = n.durationMins.coerceAtLeast(MIN_DRAG_BLOCK_MINS)
            val e = min(cursor, n.endMins)
            val s = e - dur
            if (s < minBound) return null
            if (e != n.endMins) shifts++
            placedReversed += n.copy(start = minsToHHMM(s), end = minsToHHMM(e))
            cursor = s
        }
        return AdjacentAttempt(blocks = placedReversed.reversed(), neighborShifts = shifts)
    }

    private fun packAdjacentLockedDrop(
        placedDragged: ScheduleBlock,
        overlapped: List<ScheduleBlock>,
        beforeNeighbors: List<ScheduleBlock>,
        afterNeighbors: List<ScheduleBlock>,
        minBound: Int,
        maxBound: Int
    ): List<ScheduleBlock> {
        val dropStart = placedDragged.startMins
        val dropEnd = placedDragged.endMins
        val leftSpace = max(0, dropStart - minBound)
        val rightSpace = max(0, maxBound - dropEnd)

        val putAfter = rightSpace >= overlapped.size * MIN_DRAG_BLOCK_MINS &&
            (rightSpace >= leftSpace || rightSpace >= overlapped.sumOf { it.durationMins.coerceAtLeast(MIN_DRAG_BLOCK_MINS) })

        return if (putAfter) {
            val packedLeft = fitBlocksInWindow(beforeNeighbors, minBound, dropStart)
            val packedRight = fitBlocksInWindow(overlapped + afterNeighbors, dropEnd, maxBound)
            (packedLeft + placedDragged + packedRight).sortedBy { it.startMins }
        } else {
            val packedLeft = fitBlocksInWindow(beforeNeighbors + overlapped, minBound, dropStart)
            val packedRight = fitBlocksInWindow(afterNeighbors, dropEnd, maxBound)
            (packedLeft + placedDragged + packedRight).sortedBy { it.startMins }
        }
    }

    private fun fitBlocksInWindow(
        blocks: List<ScheduleBlock>,
        winStart: Int,
        winEnd: Int
    ): List<ScheduleBlock> {
        if (blocks.isEmpty()) return emptyList()
        val avail = max(0, winEnd - winStart)
        val maxBlocks = avail / MIN_DRAG_BLOCK_MINS
        if (maxBlocks <= 0) return emptyList()

        val survivors = if (blocks.size > maxBlocks) blocks.take(maxBlocks) else blocks
        val totalOrigDur = survivors.sumOf { it.durationMins.coerceAtLeast(MIN_DRAG_BLOCK_MINS) }

        if (totalOrigDur <= avail) {
            val starts = IntArray(survivors.size)
            val ends = IntArray(survivors.size)
            var cursor = winStart
            for (i in survivors.indices) {
                val dur = survivors[i].durationMins.coerceAtLeast(MIN_DRAG_BLOCK_MINS)
                val remainingDur = survivors.drop(i + 1)
                    .sumOf { it.durationMins.coerceAtLeast(MIN_DRAG_BLOCK_MINS) }
                val maxStart = winEnd - remainingDur - dur
                val desiredStart = survivors[i].startMins.coerceIn(cursor, max(cursor, maxStart))
                starts[i] = desiredStart
                ends[i] = desiredStart + dur
                cursor = ends[i]
            }
            return survivors.mapIndexed { i, b ->
                b.copy(start = minsToHHMM(starts[i]), end = minsToHHMM(ends[i]))
            }
        }

        val remainingAvail = max(0, avail - survivors.size * MIN_DRAG_BLOCK_MINS)
        val totalExtra = survivors.sumOf { max(0, it.durationMins - MIN_DRAG_BLOCK_MINS) }
        val extras = IntArray(survivors.size)
        val fracs = DoubleArray(survivors.size)
        var used = 0
        survivors.forEachIndexed { i, b ->
            if (totalExtra > 0) {
                val share = remainingAvail.toDouble() * max(0, b.durationMins - MIN_DRAG_BLOCK_MINS) / totalExtra
                val fl = floor(share).toInt()
                extras[i] = fl
                fracs[i] = share - fl
                used += fl
            }
        }
        val leftover = remainingAvail - used
        val order = survivors.indices.sortedByDescending { fracs[it] }
        for (k in 0 until leftover) {
            extras[order[k % order.size]] += 1
        }
        var cursor = winStart
        return survivors.mapIndexed { i, b ->
            val dur = MIN_DRAG_BLOCK_MINS + extras[i]
            val s = cursor
            val e = cursor + dur
            cursor = e
            b.copy(start = minsToHHMM(s), end = minsToHHMM(e))
        }
    }

    private fun nextUniqueSplitId(baseId: String, usedIds: Set<String>): String {
        var idx = 2
        while (true) {
            val candidate = "$baseId-split-$idx"
            if (candidate !in usedIds) return candidate
            idx++
        }
    }

    /**
     * Generates concrete, human-readable descriptions of what Split vs Move will do
     * for the collided block(s), for display inside the conflict resolution dialog.
     */
    fun describeSplitOutcome(conflict: PendingDropConflict): String {
        val dropS = minsToHHMM(conflict.targetStartMins)
        val dropE = minsToHHMM(conflict.targetEndMins)
        val firstUnder = conflict.overlappedBlocks.firstOrNull() ?: return ""
        return if (conflict.overlappedBlocks.size == 1) {
            val hasLeft = (conflict.targetStartMins - firstUnder.startMins) >= MIN_DRAG_BLOCK_MINS
            val hasRight = (firstUnder.endMins - conflict.targetEndMins) >= MIN_DRAG_BLOCK_MINS
            when {
                hasLeft && hasRight ->
                    "\"${conflict.draggedBlock.label}\" ($dropS–$dropE) cuts into \"${firstUnder.label}\", splitting it into ${firstUnder.start}–$dropS and $dropE–${firstUnder.end}."
                hasLeft ->
                    "\"${conflict.draggedBlock.label}\" ($dropS–$dropE) trims \"${firstUnder.label}\" to ${firstUnder.start}–$dropS."
                hasRight ->
                    "\"${conflict.draggedBlock.label}\" ($dropS–$dropE) trims \"${firstUnder.label}\" to $dropE–${firstUnder.end}."
                else ->
                    "\"${conflict.draggedBlock.label}\" ($dropS–$dropE) replaces the overlapped span of \"${firstUnder.label}\"."
            }
        } else {
            val names = conflict.overlappedBlocks.joinToString(", ") { "\"${it.label}\"" }
            "\"${conflict.draggedBlock.label}\" ($dropS–$dropE) keeps its dropped slot and slices/trims $names around it."
        }
    }

    fun describeMoveOutcome(
        conflict: PendingDropConflict,
        minBound: Int,
        maxBound: Int,
        allBlocksInPeriod: List<ScheduleBlock>
    ): String {
        val resolved = resolveDropWithMove(allBlocksInPeriod, conflict, minBound, maxBound)
        val dropS = minsToHHMM(conflict.targetStartMins)
        val dropE = minsToHHMM(conflict.targetEndMins)
        val firstUnder = conflict.overlappedBlocks.firstOrNull() ?: return ""
        val movedUnder = resolved.firstOrNull { it.id == firstUnder.id }
        return if (conflict.overlappedBlocks.size == 1 && movedUnder != null) {
            val durLabel = formatDurationShort(movedUnder.durationMins)
            "\"${conflict.draggedBlock.label}\" takes $dropS–$dropE, and \"${firstUnder.label}\" ($durLabel) moves right next to it at ${movedUnder.start}–${movedUnder.end}."
        } else {
            val names = conflict.overlappedBlocks.joinToString(", ") { "\"${it.label}\"" }
            "\"${conflict.draggedBlock.label}\" takes $dropS–$dropE, and $names shift right next to it without splitting."
        }
    }

    /**
     * Re-flows Clock Blocks after dragging [draggedId] into a new vertical list position
     * [orderedIds], preserving the slice's time boundaries and inter-block gaps smoothly.
     */
    fun reorderBlocksByDragOrder(
        originalChronological: List<ScheduleBlock>,
        draggedId: String,
        orderedIds: List<String>
    ): List<ScheduleBlock> {
        val orig = originalChronological.sortedBy { it.startMins }
        if (orig.size < 2 || orig.size != orderedIds.size) return orig
        val fromIdx = orig.indexOfFirst { it.id == draggedId }
        val toIdx = orderedIds.indexOf(draggedId)
        if (fromIdx == -1 || toIdx == -1 || fromIdx == toIdx) return orig

        val startIdx = min(fromIdx, toIdx)
        val endIdx = max(fromIdx, toIdx)
        val byId = orig.associateBy { it.id }
        val origSlice = orig.subList(startIdx, endIdx + 1)
        val reorderedSlice = orderedIds.subList(startIdx, endIdx + 1).mapNotNull { byId[it] }
        if (reorderedSlice.size != origSlice.size) return orig

        val gaps = (0 until origSlice.lastIndex).map { k ->
            (origSlice[k + 1].startMins - origSlice[k].endMins).coerceAtLeast(0)
        }

        val updatedSlice = mutableListOf<ScheduleBlock>()
        var cursor = origSlice.first().startMins
        for (k in reorderedSlice.indices) {
            val blk = reorderedSlice[k]
            val dur = blk.durationMins.coerceAtLeast(MIN_DRAG_BLOCK_MINS)
            var s = cursor.coerceIn(0, (1440 - dur).coerceAtLeast(0))
            var e = (s + dur).coerceAtMost(1440)
            if (s < 720 && e > 720) {
                s = 720
                e = (s + dur).coerceAtMost(1440)
            }
            val nextPeriod = if (e <= 720) ClockPeriod.AM else ClockPeriod.PM
            updatedSlice += blk.copy(
                period = nextPeriod,
                start = minsToHHMM(s),
                end = minsToHHMM(e)
            )
            cursor = if (k < gaps.size) e + gaps[k] else e
        }

        val tailBlocks = mutableListOf<ScheduleBlock>()
        var tailCursor = updatedSlice.lastOrNull()?.endMins ?: 0
        for (tail in orig.drop(endIdx + 1)) {
            val dur = tail.durationMins.coerceAtLeast(MIN_DRAG_BLOCK_MINS)
            val s = max(tail.startMins, tailCursor).coerceIn(0, (1440 - dur).coerceAtLeast(0))
            val e = (s + dur).coerceAtMost(1440)
            val p = if (e <= 720) ClockPeriod.AM else ClockPeriod.PM
            tailBlocks += tail.copy(period = p, start = minsToHHMM(s), end = minsToHHMM(e))
            tailCursor = e
        }

        return (orig.take(startIdx) + updatedSlice + tailBlocks).sortedBy { it.startMins }
    }
}
