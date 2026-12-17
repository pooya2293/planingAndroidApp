package com.example

import com.example.data.model.BlockIcon
import com.example.data.model.ClockPeriod
import com.example.data.model.ScheduleBlock
import com.example.data.repository.DragConflictResolver
import com.example.data.repository.PendingDropConflict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DragConflictResolverTest {

    private fun block(
        id: String,
        start: String,
        end: String,
        label: String = id
    ) = ScheduleBlock(
        id = id,
        period = ClockPeriod.PM,
        start = start,
        end = end,
        label = label,
        fillHex = 0xFFE5BC63,
        icon = BlockIcon.CODE
    )

    @Test
    fun freeDrag_movesOnlyDraggedBlockWithoutPushingOthers() {
        val b1 = block("b1", "12:00", "12:30", "Read")
        val b2 = block("b2", "13:00", "14:00", "Work")
        val b3 = block("b3", "14:30", "15:30", "Study")
        val base = listOf(b1, b2, b3)

        // Drag b1 directly over b2 (13:15..13:45)
        val res = DragConflictResolver.applyFreeDragPosition(
            baseList = base,
            editedId = "b1",
            newStartM = 13 * 60 + 15,
            minBound = 720,
            maxBound = 1440
        )

        val draggedPreview = res.previewBlocks.first { it.id == "b1" }
        val untouchedB2 = res.previewBlocks.first { it.id == "b2" }
        val untouchedB3 = res.previewBlocks.first { it.id == "b3" }

        assertEquals("13:15", draggedPreview.start)
        assertEquals("13:45", draggedPreview.end)
        // Other blocks stay completely unshifted mid-drag
        assertEquals("13:00", untouchedB2.start)
        assertEquals("14:00", untouchedB2.end)
        assertEquals("14:30", untouchedB3.start)
        assertEquals("15:30", untouchedB3.end)
        assertEquals(1, res.overlappingCount)
        assertTrue(res.impact.modified)
    }

    @Test
    fun findOverlappingBlocks_ignoresTouchingBoundariesAndCatchesTrueOverlaps() {
        val b1 = block("b1", "12:00", "12:30")
        val b2 = block("b2", "13:00", "14:00")
        val b3 = block("b3", "14:30", "15:00")
        val base = listOf(b1, b2, b3)

        // Adjacent end == start (12:30..13:00) is NOT an overlap
        val adjacent = DragConflictResolver.findOverlappingBlocks(
            blocks = base,
            draggedId = "b1",
            targetStartMins = 12 * 60 + 30,
            targetEndMins = 13 * 60
        )
        assertTrue(adjacent.isEmpty())

        // Overlapping both b2 and b3
        val multi = DragConflictResolver.findOverlappingBlocks(
            blocks = base,
            draggedId = "b1",
            targetStartMins = 13 * 60 + 45,
            targetEndMins = 14 * 60 + 45
        )
        assertEquals(listOf("b2", "b3"), multi.map { it.id })
    }

    @Test
    fun resolveDropWithSplit_cutsEnclosingBlockIntoTwoHalves() {
        val dragged = block("b1", "12:00", "12:20", "Coffee")
        val longWork = block("b2", "13:00", "15:00", "Deep Work")
        val conflict = PendingDropConflict(
            period = ClockPeriod.PM,
            draggedBlock = dragged,
            targetStartMins = 13 * 60 + 40,
            targetEndMins = 14 * 60,
            overlappedBlocks = listOf(longWork)
        )

        val resolved = DragConflictResolver.resolveDropWithSplit(
            baseBlocks = listOf(dragged, longWork),
            conflict = conflict,
            minBound = 720,
            maxBound = 1440
        )

        assertEquals(3, resolved.size)
        assertEquals("13:00" to "13:40", resolved[0].start to resolved[0].end)
        assertEquals("b1", resolved[1].id)
        assertEquals("13:40" to "14:00", resolved[1].start to resolved[1].end)
        assertEquals("14:00" to "15:00", resolved[2].start to resolved[2].end)
        assertEquals("Deep Work", resolved[2].label)
        assertTrue(resolved[0].id != resolved[2].id)
        assertNoOverlaps(resolved)
    }

    @Test
    fun resolveDropWithSplit_trimsEdgeOverlapCleanly() {
        val dragged = block("b1", "12:00", "12:30", "Lunch")
        val work = block("b2", "13:00", "14:00", "Deep Work")
        val conflict = PendingDropConflict(
            period = ClockPeriod.PM,
            draggedBlock = dragged,
            targetStartMins = 13 * 60 + 30,
            targetEndMins = 14 * 60,
            overlappedBlocks = listOf(work)
        )

        val resolved = DragConflictResolver.resolveDropWithSplit(
            baseBlocks = listOf(dragged, work),
            conflict = conflict,
            minBound = 720,
            maxBound = 1440
        )

        assertEquals(2, resolved.size)
        assertEquals("13:00" to "13:30", resolved[0].start to resolved[0].end)
        assertEquals("13:30" to "14:00", resolved[1].start to resolved[1].end)
        assertNoOverlaps(resolved)
    }

    @Test
    fun resolveDropWithMove_placesDisplacedBlockDirectlyNextToDroppedBlock() {
        val dragged = block("b1", "12:00", "12:45", "Lunch")
        val work = block("b2", "14:00", "14:45", "Deep Work")
        val conflict = PendingDropConflict(
            period = ClockPeriod.PM,
            draggedBlock = dragged,
            targetStartMins = 14 * 60,
            targetEndMins = 14 * 60 + 45,
            overlappedBlocks = listOf(work)
        )

        val resolved = DragConflictResolver.resolveDropWithMove(
            baseBlocks = listOf(dragged, work),
            conflict = conflict,
            minBound = 720,
            maxBound = 1440
        )

        assertEquals(2, resolved.size)
        val movedLunch = resolved.first { it.id == "b1" }
        val movedWork = resolved.first { it.id == "b2" }
        // Lunch stays at 14:00-14:45 and Deep Work slides right next to it (14:45-15:30), NOT back to 12:00!
        assertEquals("14:00" to "14:45", movedLunch.start to movedLunch.end)
        assertEquals("14:45" to "15:30", movedWork.start to movedWork.end)
        assertNoOverlaps(resolved)
    }

    @Test
    fun resolveDropWithMove_nearBedtimePlacesDisplacedBlockDirectlyBeforeDroppedBlock() {
        val dragged = block("b1", "18:00", "19:00", "Dinner")
        val reading = block("b2", "23:10", "23:50", "Reading")
        val conflict = PendingDropConflict(
            period = ClockPeriod.PM,
            draggedBlock = dragged,
            targetStartMins = 23 * 60,
            targetEndMins = 24 * 60,
            overlappedBlocks = listOf(reading)
        )

        val resolved = DragConflictResolver.resolveDropWithMove(
            baseBlocks = listOf(dragged, reading),
            conflict = conflict,
            minBound = 720,
            maxBound = 1440
        )

        assertEquals(2, resolved.size)
        val movedReading = resolved.first { it.id == "b2" }
        val movedDinner = resolved.first { it.id == "b1" }
        // Cannot fit after 24:00, so Reading lands immediately before Dinner (22:20-23:00)
        assertEquals("22:20" to "23:00", movedReading.start to movedReading.end)
        assertEquals("23:00" to "24:00", movedDinner.start to movedDinner.end)
        assertNoOverlaps(resolved)
    }

    @Test
    fun resolveDropWithMove_multiBlockCollisionPlacesDirectlyNextToDroppedAndAvoidsOverlaps() {
        val dragged = block("b1", "12:00", "13:00", "Read")
        val b2 = block("b2", "15:00", "15:40", "Call")
        val b3 = block("b3", "15:45", "16:30", "Workout")
        val conflict = PendingDropConflict(
            period = ClockPeriod.PM,
            draggedBlock = dragged,
            targetStartMins = 15 * 60 + 15,
            targetEndMins = 16 * 60 + 15,
            overlappedBlocks = listOf(b2, b3)
        )

        val resolved = DragConflictResolver.resolveDropWithMove(
            baseBlocks = listOf(dragged, b2, b3),
            conflict = conflict,
            minBound = 720,
            maxBound = 1440
        )

        assertEquals(3, resolved.size)
        val placedDragged = resolved.first { it.id == "b1" }
        val placedB2 = resolved.first { it.id == "b2" }
        val placedB3 = resolved.first { it.id == "b3" }
        assertEquals("15:15" to "16:15", placedDragged.start to placedDragged.end)
        assertEquals("16:15" to "16:55", placedB2.start to placedB2.end)
        assertEquals("16:55" to "17:40", placedB3.start to placedB3.end)
        assertNoOverlaps(resolved)
        assertTrue(resolved.all { it.startMins >= 720 && it.endMins <= 1440 })
    }

    @Test
    fun reorderBlocksByDragOrder_dragsItemUpAcrossMultipleBlocksAndPreservesSliceWindow() {
        val b1 = block("b1", "13:00", "13:50", "Lunch")    // 50m
        val b2 = block("b2", "14:00", "14:30", "Call")     // 30m (10m gap before)
        val b3 = block("b3", "15:00", "16:00", "Deep Work") // 60m (30m gap before)
        val b4 = block("b4", "17:00", "18:00", "Workout")  // outside slice

        // Drag Deep Work (b3) to top above Lunch (b1): [b3, b1, b2, b4]
        val reordered = DragConflictResolver.reorderBlocksByDragOrder(
            originalChronological = listOf(b1, b2, b3, b4),
            draggedId = "b3",
            orderedIds = listOf("b3", "b1", "b2", "b4")
        )

        assertEquals(listOf("b3", "b1", "b2", "b4"), reordered.map { it.id })
        assertEquals("13:00" to "14:00", reordered[0].start to reordered[0].end)
        assertEquals("14:10" to "15:00", reordered[1].start to reordered[1].end)
        assertEquals("15:30" to "16:00", reordered[2].start to reordered[2].end)
        assertEquals("17:00" to "18:00", reordered[3].start to reordered[3].end)
        assertNoOverlaps(reordered)
    }

    @Test
    fun reorderBlocksByDragOrder_dragsItemDownAcrossBlocksCleanly() {
        val b1 = block("b1", "13:00", "13:30", "Snack")
        val b2 = block("b2", "13:45", "14:45", "Code")
        val b3 = block("b3", "15:00", "16:00", "Gym")

        // Drag Snack (b1) down to the end: [b2, b3, b1]
        val reordered = DragConflictResolver.reorderBlocksByDragOrder(
            originalChronological = listOf(b1, b2, b3),
            draggedId = "b1",
            orderedIds = listOf("b2", "b3", "b1")
        )

        assertEquals(listOf("b2", "b3", "b1"), reordered.map { it.id })
        assertEquals("13:00" to "14:00", reordered[0].start to reordered[0].end)
        assertEquals("14:15" to "15:15", reordered[1].start to reordered[1].end)
        assertEquals("15:30" to "16:00", reordered[2].start to reordered[2].end)
        assertNoOverlaps(reordered)
    }

    private fun assertNoOverlaps(blocks: List<ScheduleBlock>) {
        val sorted = blocks.sortedBy { it.startMins }
        for (i in 0 until sorted.lastIndex) {
            assertTrue(
                "Overlap between ${sorted[i]} and ${sorted[i + 1]}",
                sorted[i].endMins <= sorted[i + 1].startMins
            )
        }
    }
}
