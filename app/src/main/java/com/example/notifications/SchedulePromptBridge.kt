package com.example.notifications

import android.content.Context
import com.example.data.model.ScheduleBlock

interface SchedulePromptBridge {
    fun onEndWarningTriggered(dateKey: String, block: ScheduleBlock, deadlineEpochMillis: Long) {}
    fun onEndWarningTriggered(
        dateKey: String,
        block: ScheduleBlock,
        deadlineEpochMillis: Long,
        remainingFocusMs: Long?,
        targetEndWallMs: Long?,
        isPaused: Boolean
    ) {
        onEndWarningTriggered(dateKey, block, deadlineEpochMillis)
    }
    fun onEndNotificationCountdownUpdated(
        dateKey: String,
        block: ScheduleBlock,
        remainingFocusMs: Long,
        targetEndWallMs: Long?,
        isPaused: Boolean,
        endTimeLabel: String = block.end
    ) {}
    fun onEndAutoFinishPaused(dateKey: String, blockId: String) {}
    fun onEndPromptResolved(dateKey: String, blockId: String) {}
    fun onStartPromptResolved(blockId: String) {}
    fun getActiveEndPromptDeadline(dateKey: String, blockId: String): Long? = null
}

object NoOpSchedulePromptBridge : SchedulePromptBridge

class AndroidSchedulePromptBridge(context: Context) : SchedulePromptBridge {
    private val appCtx = context.applicationContext

    override fun onEndWarningTriggered(dateKey: String, block: ScheduleBlock, deadlineEpochMillis: Long) {
        onEndWarningTriggered(
            dateKey = dateKey,
            block = block,
            deadlineEpochMillis = deadlineEpochMillis,
            remainingFocusMs = null,
            targetEndWallMs = deadlineEpochMillis,
            isPaused = false
        )
    }

    override fun onEndWarningTriggered(
        dateKey: String,
        block: ScheduleBlock,
        deadlineEpochMillis: Long,
        remainingFocusMs: Long?,
        targetEndWallMs: Long?,
        isPaused: Boolean
    ) {
        ScheduleNotificationScheduler.scheduleEndTimeoutAutoFinish(
            context = appCtx,
            blockId = block.id,
            dateKey = dateKey,
            deadlineEpochMillis = deadlineEpochMillis
        )
        val nowMs = System.currentTimeMillis()
        val effectiveRemainingMs = (remainingFocusMs ?: (deadlineEpochMillis - nowMs)).coerceAtLeast(0L)
        ScheduleNotificationChannels.showActivityEndNotification(
            context = appCtx,
            blockId = block.id,
            blockLabel = block.label,
            startTime = block.start,
            endTime = block.end,
            dateKey = dateKey,
            remainingFocusMs = effectiveRemainingMs,
            targetEndWallMs = targetEndWallMs ?: deadlineEpochMillis,
            isPaused = isPaused,
            nowWallMs = nowMs
        )
    }

    override fun onEndNotificationCountdownUpdated(
        dateKey: String,
        block: ScheduleBlock,
        remainingFocusMs: Long,
        targetEndWallMs: Long?,
        isPaused: Boolean,
        endTimeLabel: String
    ) {
        ScheduleNotificationChannels.updateActivityEndNotificationIfActive(
            context = appCtx,
            blockId = block.id,
            blockLabel = block.label,
            startTime = block.start,
            endTime = endTimeLabel,
            dateKey = dateKey,
            remainingFocusMs = remainingFocusMs.coerceAtLeast(0L),
            targetEndWallMs = targetEndWallMs,
            isPaused = isPaused
        )
    }

    override fun onEndAutoFinishPaused(dateKey: String, blockId: String) {
        ScheduleNotificationScheduler.cancelEndTimeoutAutoFinish(appCtx, dateKey, blockId)
    }

    override fun onEndPromptResolved(dateKey: String, blockId: String) {
        ScheduleNotificationScheduler.cancelEndTimeoutAutoFinish(appCtx, dateKey, blockId)
        ScheduleNotificationChannels.cancelEndNotificationForBlock(appCtx, blockId)
    }

    override fun onStartPromptResolved(blockId: String) {
        ScheduleNotificationChannels.cancelStartNotificationForBlock(appCtx, blockId)
    }

    override fun getActiveEndPromptDeadline(dateKey: String, blockId: String): Long? =
        ScheduleNotificationScheduler.getEndPromptDeadline(appCtx, dateKey, blockId)
}
