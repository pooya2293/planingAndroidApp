package com.example.notifications

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import com.example.data.local.WellnessDatabase
import com.example.data.model.BlockExecutionStatus
import com.example.data.repository.FirestoreWellnessRepository
import com.example.data.repository.NoOpFirestoreWellnessDataSource
import com.example.data.repository.WellnessRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class ScheduleAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val blockId = intent.getStringExtra(ScheduleNotificationChannels.EXTRA_BLOCK_ID) ?: return
        val dateKey = intent.getStringExtra(ScheduleNotificationChannels.EXTRA_DATE_KEY) ?: return
        val intentOwnerKey = intent.getStringExtra(ScheduleNotificationChannels.EXTRA_OWNER_KEY)

        val pendingResult = goAsync()
        val appCtx = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val db = WellnessDatabase.getInstance(appCtx)
                val activeOwnerKey = ScheduleNotificationScheduler.resolveActiveOwnerKey(db.wellnessDao())
                if (activeOwnerKey == null) {
                    ScheduleNotificationChannels.cancelNotificationsForBlock(appCtx, blockId)
                    ScheduleNotificationScheduler.clearAllOnSignOut(appCtx)
                    return@launch
                }
                if (!intentOwnerKey.isNullOrBlank() && intentOwnerKey != activeOwnerKey) {
                    ScheduleNotificationChannels.cancelNotificationsForBlock(appCtx, blockId)
                    return@launch
                }
                val remoteDataSource = if (activeOwnerKey.startsWith("google:")) {
                    FirestoreWellnessRepository(appCtx)
                } else {
                    NoOpFirestoreWellnessDataSource
                }
                val repo = WellnessRepository(
                    dao = db.wellnessDao(),
                    goalDao = db.goalTreeDao(),
                    syncOutboxDao = db.syncOutboxDao(),
                    ownerKey = activeOwnerKey,
                    remoteDataSource = remoteDataSource,
                    database = db,
                    focusClock = com.example.data.focus.SystemFocusTimeClock(appCtx)
                )
                handleAction(
                    appCtx = appCtx,
                    repo = repo,
                    action = action,
                    blockId = blockId,
                    dateKey = dateKey,
                    intent = intent,
                    nowMillis = System.currentTimeMillis()
                )
            } finally {
                pendingResult.finish()
            }
        }
    }

    internal suspend fun handleAction(
        appCtx: Context,
        repo: WellnessRepository,
        action: String,
        blockId: String,
        dateKey: String,
        intent: Intent,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val ownerKey = repo.currentOwnerKey
        when (action) {
            ScheduleNotificationChannels.ACTION_TRIGGER_START -> {
                val block = repo.getBlockOnce(blockId)
                if (block != null &&
                    !block.isManualFocus &&
                    block.effectiveStatus == BlockExecutionStatus.SCHEDULED &&
                    !block.startPromptSent
                ) {
                    repo.markStartPromptSent(blockId)
                    if (isLockedOrScreenOff(appCtx)) {
                        acquireShortWakeLock(appCtx)
                    }
                    ScheduleNotificationChannels.showActivityStartNotification(
                        context = appCtx,
                        blockId = block.id,
                        blockLabel = block.label,
                        startTime = block.start,
                        endTime = block.end,
                        dateKey = dateKey,
                        ownerKey = ownerKey
                    )
                    ScheduleNotificationScheduler.syncFromDatabase(appCtx)
                }
            }

            ScheduleNotificationChannels.ACTION_TRIGGER_END -> {
                val block = repo.getBlockOnce(blockId)
                val existingDeadline = ScheduleNotificationScheduler.getEndPromptDeadline(appCtx, dateKey, blockId)
                if (block != null &&
                    !block.isCompleted &&
                    !block.isFocusPaused &&
                    block.effectiveStatus == BlockExecutionStatus.IN_PROGRESS &&
                    !block.endPromptSent &&
                    existingDeadline == null
                ) {
                    if (isLockedOrScreenOff(appCtx)) {
                        acquireShortWakeLock(appCtx)
                    }
                    val deadlineMillis = nowMillis + ScheduleNotificationScheduler.END_AUTO_FINISH_TIMEOUT_MS
                    repo.markEndPromptSent(blockId)
                    ScheduleNotificationChannels.showActivityEndNotification(
                        context = appCtx,
                        blockId = block.id,
                        blockLabel = block.label,
                        startTime = block.start,
                        endTime = block.end,
                        dateKey = dateKey,
                        ownerKey = ownerKey
                    )
                    ScheduleNotificationScheduler.scheduleEndTimeoutAutoFinish(
                        context = appCtx,
                        blockId = block.id,
                        dateKey = dateKey,
                        deadlineEpochMillis = deadlineMillis,
                        ownerKey = ownerKey
                    )
                }
            }

            ScheduleNotificationChannels.ACTION_START_NOW -> {
                repo.startFocusSession(blockId, nowMillis)
                ScheduleNotificationChannels.cancelNotificationsForBlock(appCtx, blockId)
                ScheduleNotificationScheduler.syncFromDatabase(appCtx)
                val openIntent = ScheduleNotificationChannels.buildMainActivityIntent(
                    context = appCtx,
                    promptType = ScheduleNotificationChannels.PROMPT_FOCUS,
                    blockId = blockId,
                    dateKey = dateKey,
                    ownerKey = ownerKey
                )
                runCatching { appCtx.startActivity(openIntent) }
            }

            ScheduleNotificationChannels.ACTION_FINISH_NOW -> {
                ScheduleNotificationScheduler.cancelEndTimeoutAutoFinish(appCtx, dateKey, blockId, ownerKey = ownerKey)
                repo.completeScheduleBlock(dateKey, blockId)
                ScheduleNotificationChannels.cancelNotificationsForBlock(appCtx, blockId)
                ScheduleNotificationScheduler.syncFromDatabase(appCtx)
            }

            ScheduleNotificationChannels.ACTION_EXTEND_ACTIVITY -> {
                val addMinutes = intent.getIntExtra(ScheduleNotificationChannels.EXTRA_EXTEND_MINUTES, 0)
                if (addMinutes > 0) {
                    ScheduleNotificationScheduler.cancelEndTimeoutAutoFinish(appCtx, dateKey, blockId, ownerKey = ownerKey)
                    val block = repo.getBlockOnce(blockId)
                    if (block != null &&
                        !block.isCompleted &&
                        block.effectiveStatus == BlockExecutionStatus.IN_PROGRESS
                    ) {
                        repo.extendScheduleBlock(dateKey, blockId, addMinutes)
                    }
                    ScheduleNotificationChannels.cancelEndNotificationForBlock(appCtx, blockId)
                    ScheduleNotificationScheduler.syncFromDatabase(appCtx)
                }
            }

            ScheduleNotificationChannels.ACTION_END_TIMEOUT_AUTO_FINISH -> {
                val block = repo.getBlockOnce(blockId)
                ScheduleNotificationScheduler.cancelEndTimeoutAutoFinish(appCtx, dateKey, blockId, ownerKey = ownerKey)
                if (block != null &&
                    !block.isCompleted &&
                    block.effectiveStatus == BlockExecutionStatus.IN_PROGRESS &&
                    block.endPromptSent
                ) {
                    repo.completeScheduleBlock(dateKey, blockId)
                }
                ScheduleNotificationChannels.cancelNotificationsForBlock(appCtx, blockId)
                ScheduleNotificationScheduler.syncFromDatabase(appCtx)
            }

            ScheduleNotificationChannels.ACTION_END_NOTIFICATION_DISMISSED -> {
                val block = repo.getBlockOnce(blockId)
                val deadline = ScheduleNotificationScheduler.getEndPromptDeadline(appCtx, dateKey, blockId)
                if (block != null &&
                    !block.isCompleted &&
                    block.effectiveStatus == BlockExecutionStatus.IN_PROGRESS &&
                    block.endPromptSent &&
                    deadline != null
                ) {
                    if (nowMillis >= deadline) {
                        ScheduleNotificationScheduler.cancelEndTimeoutAutoFinish(appCtx, dateKey, blockId, ownerKey = ownerKey)
                        repo.completeScheduleBlock(dateKey, blockId)
                        ScheduleNotificationChannels.cancelEndNotificationForBlock(appCtx, blockId)
                        ScheduleNotificationScheduler.syncFromDatabase(appCtx)
                    } else {
                        ScheduleNotificationChannels.showActivityEndNotification(
                            context = appCtx,
                            blockId = block.id,
                            blockLabel = block.label,
                            startTime = block.start,
                            endTime = block.end,
                            dateKey = dateKey,
                            allowFullScreenIntent = false,
                            ownerKey = ownerKey
                        )
                    }
                }
            }
        }
    }

    private fun isLockedOrScreenOff(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val screenOff = pm?.isInteractive == false
        val locked = km?.isKeyguardLocked == true
        return screenOff || locked
    }

    @Suppress("DEPRECATION")
    private fun acquireShortWakeLock(context: Context) {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        runCatching {
            val wakeLock = pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                "Sketchbook:ScheduleWake"
            )
            wakeLock.acquire(8_000L)
        }
    }
}
