package com.example.notifications

import android.content.Context
import com.example.data.model.ScheduleBlock

interface SchedulePromptBridge {
    fun onEndWarningTriggered(dateKey: String, block: ScheduleBlock, deadlineEpochMillis: Long) {}
    fun onEndPromptResolved(dateKey: String, blockId: String) {}
    fun onStartPromptResolved(blockId: String) {}
    fun getActiveEndPromptDeadline(dateKey: String, blockId: String): Long? = null
}

object NoOpSchedulePromptBridge : SchedulePromptBridge

class AndroidSchedulePromptBridge(context: Context) : SchedulePromptBridge {
    private val appCtx = context.applicationContext

    override fun onEndWarningTriggered(dateKey: String, block: ScheduleBlock, deadlineEpochMillis: Long) {
        ScheduleNotificationScheduler.scheduleEndTimeoutAutoFinish(
            context = appCtx,
            blockId = block.id,
            dateKey = dateKey,
            deadlineEpochMillis = deadlineEpochMillis
        )
        ScheduleNotificationChannels.showActivityEndNotification(
            context = appCtx,
            blockId = block.id,
            blockLabel = block.label,
            startTime = block.start,
            endTime = block.end,
            dateKey = dateKey
        )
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
