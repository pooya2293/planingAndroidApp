package com.example.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.example.data.focus.FocusSession
import com.example.data.focus.FocusSessionEngine
import com.example.data.focus.FocusSessionStatus
import com.example.data.local.WellnessDao
import com.example.data.local.WellnessDatabase
import com.example.data.model.BlockExecutionStatus
import com.example.data.model.ScheduleBlock
import com.example.data.repository.FirestoreWellnessRepository
import com.example.data.repository.NoOpFirestoreWellnessDataSource
import com.example.data.repository.WellnessRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class AlarmSpecKind {
    START_PROMPT,
    END_WARNING,
    END_AUTO_FINISH_TIMEOUT
}

data class ScheduledAlarmSpec(
    val kind: AlarmSpecKind,
    val blockId: String,
    val dateKey: String,
    val triggerAtEpochMillis: Long,
    val blockLabel: String,
    val startTime: String,
    val endTime: String
)

object ScheduleNotificationScheduler {

    private const val PREFS_NAME = "schedule_alarm_registry"
    private const val KEY_ACTIVE_KEYS = "active_alarm_keys"
    private const val KEY_LAST_ACTIVE_OWNER = "last_active_owner_key"
    private const val KEY_END_DEADLINE_PREFIX = "end_deadline|"
    const val TOP_ALERT_LEAD_MS = 60_000L
    const val END_WARNING_LEAD_MS = 15_000L
    const val END_AUTO_FINISH_TIMEOUT_MS = 15_000L

    suspend fun resolveActiveOwnerKey(dao: WellnessDao): String? {
        val session = dao.getAuthSessionOnce()
        val fbUser = runCatching { Firebase.auth.currentUser }.getOrNull()
        return when {
            session?.mode == "LOCAL" && !session.activeLocalAccountId.isNullOrBlank() ->
                "local:${session.activeLocalAccountId}"
            fbUser != null && session?.mode != "NONE" ->
                "google:${fbUser.uid}"
            else -> null
        }
    }

    fun clearAllOnSignOut(context: Context) {
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        val previousOwner = prefs.getString(KEY_LAST_ACTIVE_OWNER, null)
        val previousKeys = prefs.getStringSet(KEY_ACTIVE_KEYS, emptySet()).orEmpty()
        if (alarmManager != null) {
            for (oldKey in previousKeys) {
                val parts = oldKey.split("|", limit = 3)
                if (parts.size == 3) {
                    val kind = runCatching { AlarmSpecKind.valueOf(parts[0]) }.getOrNull() ?: continue
                    val pi = buildAlarmPendingIntent(
                        context = appCtx,
                        kind = kind,
                        blockId = parts[2],
                        dateKey = parts[1],
                        blockLabel = "",
                        startTime = "",
                        endTime = "",
                        ownerKey = previousOwner
                    )
                    alarmManager.cancel(pi)
                }
            }
        }
        prefs.edit().clear().apply()
    }

    /**
     * Pure calculation of upcoming exact alarm triggers for scheduled start prompts and
     * 15-second-before-end warnings across today and tomorrow.
     *
     * For blocks with an active [FocusSession], END_WARNING is dynamically derived from
     * [FocusSessionEngine.computeMetrics] (Current Time + Remaining Focus Duration), and
     * is suppressed while the session is PAUSED so paused time always extends the end time.
     */
    fun computeNextAlarmSpecs(
        nowMillis: Long,
        zoneId: ZoneId,
        todayKey: String,
        tomorrowKey: String,
        blocksByDate: Map<String, List<ScheduleBlock>>,
        focusSessionsByBlockId: Map<String, FocusSession> = emptyMap(),
        nowElapsedRealtimeMs: Long? = null,
        currentBootCount: Int? = null
    ): List<ScheduledAlarmSpec> {
        val specs = mutableListOf<ScheduledAlarmSpec>()
        val targetDates = listOf(todayKey, tomorrowKey).distinct()
        val timeFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.US)

        for (dk in targetDates) {
            val localDate = runCatching { LocalDate.parse(dk) }.getOrNull() ?: continue
            val blocks = blocksByDate[dk].orEmpty()
            for (blk in blocks) {
                val startMillis = blockMinsToEpochMillis(localDate, blk.startMins, zoneId)
                val endMillis = blockMinsToEpochMillis(localDate, blk.endMins, zoneId)
                val status = blk.effectiveStatus

                if (!blk.isManualFocus && status == BlockExecutionStatus.SCHEDULED && !blk.startPromptSent) {
                    if (nowMillis < endMillis && startMillis >= nowMillis - 60_000L) {
                        val triggerAt = maxOf(nowMillis, startMillis)
                        specs += ScheduledAlarmSpec(
                            kind = AlarmSpecKind.START_PROMPT,
                            blockId = blk.id,
                            dateKey = dk,
                            triggerAtEpochMillis = triggerAt,
                            blockLabel = blk.label,
                            startTime = blk.start,
                            endTime = blk.end
                        )
                    }
                }

                if (status == BlockExecutionStatus.IN_PROGRESS && !blk.isCompleted && !blk.isFocusPaused && !blk.endPromptSent) {
                    val session = focusSessionsByBlockId[blk.id]
                    if (session != null && session.status != FocusSessionStatus.NOT_STARTED) {
                        if (session.isPaused || session.isTerminal) continue
                        val metrics = FocusSessionEngine.computeMetrics(
                            session = session,
                            nowWallMs = nowMillis,
                            nowElapsedRealtimeMs = nowElapsedRealtimeMs,
                            currentBootCount = currentBootCount
                        )
                        val dynamicEndMs = metrics.displayEndWallMs ?: endMillis
                        val warningAt = dynamicEndMs - END_WARNING_LEAD_MS
                        val triggerAt = maxOf(nowMillis, warningAt)
                        val dynamicEndLabel = Instant.ofEpochMilli(dynamicEndMs).atZone(zoneId).toLocalTime().format(timeFmt)
                        specs += ScheduledAlarmSpec(
                            kind = AlarmSpecKind.END_WARNING,
                            blockId = blk.id,
                            dateKey = dk,
                            triggerAtEpochMillis = triggerAt,
                            blockLabel = blk.label,
                            startTime = blk.start,
                            endTime = dynamicEndLabel
                        )
                    } else {
                        val warningAt = endMillis - END_WARNING_LEAD_MS
                        val triggerAt = maxOf(nowMillis, warningAt)
                        specs += ScheduledAlarmSpec(
                            kind = AlarmSpecKind.END_WARNING,
                            blockId = blk.id,
                            dateKey = dk,
                            triggerAtEpochMillis = triggerAt,
                            blockLabel = blk.label,
                            startTime = blk.start,
                            endTime = blk.end
                        )
                    }
                }
            }
        }
        return specs.sortedBy { it.triggerAtEpochMillis }
    }

    fun blockMinsToEpochMillis(
        date: LocalDate,
        minsFromMidnight: Int,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long {
        val clamped = minsFromMidnight.coerceIn(0, 1440)
        val dt = if (clamped >= 1440) {
            date.plusDays(1).atStartOfDay()
        } else {
            date.atTime(LocalTime.of(clamped / 60, clamped % 60))
        }
        return dt.atZone(zoneId).toInstant().toEpochMilli()
    }

    fun recordEndPromptDeadline(
        context: Context,
        dateKey: String,
        blockId: String,
        deadlineEpochMillis: Long
    ) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putLong(deadlinePrefKey(dateKey, blockId), deadlineEpochMillis).apply()
    }

    fun getEndPromptDeadline(
        context: Context,
        dateKey: String,
        blockId: String
    ): Long? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val key = deadlinePrefKey(dateKey, blockId)
        return if (prefs.contains(key)) prefs.getLong(key, 0L).takeIf { it > 0L } else null
    }

    fun clearEndPromptDeadline(
        context: Context,
        dateKey: String,
        blockId: String
    ) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(deadlinePrefKey(dateKey, blockId)).apply()
    }

    fun getAllEndPromptDeadlines(context: Context): Map<Pair<String, String>, Long> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val result = LinkedHashMap<Pair<String, String>, Long>()
        for ((k, v) in prefs.all) {
            if (k.startsWith(KEY_END_DEADLINE_PREFIX) && v is Long && v > 0L) {
                val remainder = k.removePrefix(KEY_END_DEADLINE_PREFIX)
                val parts = remainder.split("|", limit = 2)
                if (parts.size == 2) {
                    result[parts[0] to parts[1]] = v
                }
            }
        }
        return result
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    suspend fun syncFromDatabase(context: Context) {
        val appCtx = context.applicationContext
        val db = WellnessDatabase.getInstance(appCtx)
        val activeOwnerKey = resolveActiveOwnerKey(db.wellnessDao())
        if (activeOwnerKey == null) {
            clearAllOnSignOut(appCtx)
            ScheduleNotificationChannels.cancelAllNotifications(appCtx)
            return
        }

        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val previousOwner = prefs.getString(KEY_LAST_ACTIVE_OWNER, null)
        if (previousOwner != null && previousOwner != activeOwnerKey) {
            clearAllOnSignOut(appCtx)
            ScheduleNotificationChannels.cancelAllNotifications(appCtx)
        }
        prefs.edit().putString(KEY_LAST_ACTIVE_OWNER, activeOwnerKey).apply()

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
        val focusClock = com.example.data.focus.SystemFocusTimeClock(appCtx)
        val nowMillis = focusClock.wallTimeMs()
        val nowElapsedMs = focusClock.elapsedRealtimeMs()
        val bootCount = focusClock.bootCount()
        val zoneId = ZoneId.systemDefault()

        // 1. Reconcile any persisted active 15s end-prompt deadlines (survives app kill and device reboot)
        val deadlines = getAllEndPromptDeadlines(appCtx)
        for ((pair, deadlineMillis) in deadlines) {
            val (dk, blockId) = pair
            val block = repo.getBlockOnce(blockId)
            val session = repo.getFocusSessionForBlockOnce(blockId)
            val sessionBlocksEarlyFinish = session != null &&
                session.status != FocusSessionStatus.NOT_STARTED &&
                (session.isPaused || (session.isRunning && FocusSessionEngine.computeMetrics(
                    session = session,
                    nowWallMs = nowMillis,
                    nowElapsedRealtimeMs = nowElapsedMs,
                    currentBootCount = bootCount
                ).remainingFocusMs > END_WARNING_LEAD_MS))

            if (block == null ||
                block.isCompleted ||
                block.isFocusPaused ||
                block.effectiveStatus != BlockExecutionStatus.IN_PROGRESS ||
                !block.endPromptSent ||
                sessionBlocksEarlyFinish
            ) {
                cancelEndTimeoutAutoFinish(appCtx, dk, blockId, ownerKey = activeOwnerKey)
                ScheduleNotificationChannels.cancelEndNotificationForBlock(appCtx, blockId)
            } else if (nowMillis >= deadlineMillis) {
                repo.completeScheduleBlock(dk, blockId)
                cancelEndTimeoutAutoFinish(appCtx, dk, blockId, ownerKey = activeOwnerKey)
                ScheduleNotificationChannels.cancelEndNotificationForBlock(appCtx, blockId)
            } else {
                scheduleEndTimeoutAutoFinish(appCtx, block.id, dk, deadlineMillis, ownerKey = activeOwnerKey)
                val restoredRemainingMs = if (session != null && session.status != FocusSessionStatus.NOT_STARTED) {
                    FocusSessionEngine.computeMetrics(
                        session = session,
                        nowWallMs = nowMillis,
                        nowElapsedRealtimeMs = nowElapsedMs,
                        currentBootCount = bootCount
                    ).remainingFocusMs.coerceAtLeast(0L)
                } else {
                    (deadlineMillis - nowMillis).coerceAtLeast(0L)
                }
                if (!ScheduleNotificationChannels.isEndNotificationActive(appCtx, block.id)) {
                    ScheduleNotificationChannels.showActivityEndNotification(
                        context = appCtx,
                        blockId = block.id,
                        blockLabel = block.label,
                        startTime = block.start,
                        endTime = block.end,
                        dateKey = dk,
                        allowFullScreenIntent = false,
                        ownerKey = activeOwnerKey,
                        remainingFocusMs = restoredRemainingMs,
                        targetEndWallMs = deadlineMillis,
                        isPaused = false,
                        elapsedRealtimeMs = nowElapsedMs,
                        nowWallMs = nowMillis
                    )
                }
            }
        }

        val today = LocalDate.now()
        val todayKey = today.toString()
        val tomorrowKey = today.plusDays(1).toString()
        var blocksByDate = repo.getScheduleBlocksForDatesOnce(listOf(todayKey, tomorrowKey))

        val focusSessionsByBlockId = LinkedHashMap<String, FocusSession>()
        for (dk in listOf(todayKey, tomorrowKey).distinct()) {
            focusSessionsByBlockId.putAll(repo.observeFocusSessionsForDate(dk).first())
        }

        // 2. Fallback recovery if an active block already has endPromptSent=true without a stored deadline
        var mutatedFallback = false
        for ((dk, list) in blocksByDate) {
            val localDate = runCatching { LocalDate.parse(dk) }.getOrNull() ?: continue
            for (blk in list) {
                if (blk.effectiveStatus == BlockExecutionStatus.IN_PROGRESS &&
                    !blk.isCompleted &&
                    !blk.isFocusPaused &&
                    blk.endPromptSent &&
                    getEndPromptDeadline(appCtx, dk, blk.id) == null
                ) {
                    val session = focusSessionsByBlockId[blk.id]
                    val dynamicEndMs = if (session != null && session.status != FocusSessionStatus.NOT_STARTED) {
                        if (session.isPaused || session.isTerminal) continue
                        val metrics = FocusSessionEngine.computeMetrics(
                            session = session,
                            nowWallMs = nowMillis,
                            nowElapsedRealtimeMs = nowElapsedMs,
                            currentBootCount = bootCount
                        )
                        if (metrics.remainingFocusMs > END_WARNING_LEAD_MS) continue
                        metrics.displayEndWallMs ?: blockMinsToEpochMillis(localDate, blk.endMins, zoneId)
                    } else {
                        blockMinsToEpochMillis(localDate, blk.endMins, zoneId)
                    }
                    val fallbackDeadline = (dynamicEndMs - END_WARNING_LEAD_MS) + END_AUTO_FINISH_TIMEOUT_MS
                    if (nowMillis >= fallbackDeadline) {
                        repo.completeScheduleBlock(dk, blk.id)
                        ScheduleNotificationChannels.cancelEndNotificationForBlock(appCtx, blk.id)
                        mutatedFallback = true
                    } else {
                        scheduleEndTimeoutAutoFinish(appCtx, blk.id, dk, fallbackDeadline, ownerKey = activeOwnerKey)
                        val restoredRemainingMs = (fallbackDeadline - nowMillis).coerceAtLeast(0L)
                        if (!ScheduleNotificationChannels.isEndNotificationActive(appCtx, blk.id)) {
                            ScheduleNotificationChannels.showActivityEndNotification(
                                context = appCtx,
                                blockId = blk.id,
                                blockLabel = blk.label,
                                startTime = blk.start,
                                endTime = blk.end,
                                dateKey = dk,
                                allowFullScreenIntent = false,
                                ownerKey = activeOwnerKey,
                                remainingFocusMs = restoredRemainingMs,
                                targetEndWallMs = fallbackDeadline,
                                isPaused = false,
                                elapsedRealtimeMs = nowElapsedMs,
                                nowWallMs = nowMillis
                            )
                        }
                    }
                }
            }
        }
        if (mutatedFallback) {
            blocksByDate = repo.getScheduleBlocksForDatesOnce(listOf(todayKey, tomorrowKey))
        }

        syncForBlocks(
            context = appCtx,
            todayKey = todayKey,
            tomorrowKey = tomorrowKey,
            blocksByDate = blocksByDate,
            nowMillis = nowMillis,
            ownerKey = activeOwnerKey,
            focusSessionsByBlockId = focusSessionsByBlockId,
            nowElapsedRealtimeMs = nowElapsedMs,
            currentBootCount = bootCount
        )
    }

    fun syncForBlocks(
        context: Context,
        todayKey: String,
        tomorrowKey: String,
        blocksByDate: Map<String, List<ScheduleBlock>>,
        nowMillis: Long = System.currentTimeMillis(),
        ownerKey: String? = null,
        focusSessionsByBlockId: Map<String, FocusSession> = emptyMap(),
        nowElapsedRealtimeMs: Long? = null,
        currentBootCount: Int? = null
    ) {
        val appCtx = context.applicationContext
        ScheduleNotificationChannels.ensureChannels(appCtx)
        val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return

        val specs = computeNextAlarmSpecs(
            nowMillis = nowMillis,
            zoneId = ZoneId.systemDefault(),
            todayKey = todayKey,
            tomorrowKey = tomorrowKey,
            blocksByDate = blocksByDate,
            focusSessionsByBlockId = focusSessionsByBlockId,
            nowElapsedRealtimeMs = nowElapsedRealtimeMs,
            currentBootCount = currentBootCount
        )

        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val effectiveOwner = ownerKey ?: prefs.getString(KEY_LAST_ACTIVE_OWNER, null)
        val previousKeys = prefs.getStringSet(KEY_ACTIVE_KEYS, emptySet()).orEmpty()
        val nextKeys = HashSet<String>()

        for (spec in specs) {
            val key = alarmKey(spec.kind, spec.dateKey, spec.blockId)
            nextKeys += key
            val pi = buildAlarmPendingIntent(
                context = appCtx,
                kind = spec.kind,
                blockId = spec.blockId,
                dateKey = spec.dateKey,
                blockLabel = spec.blockLabel,
                startTime = spec.startTime,
                endTime = spec.endTime,
                ownerKey = effectiveOwner
            )
            scheduleExactOrInexact(alarmManager, spec.triggerAtEpochMillis, pi)
        }

        val allBlocksByKey = blocksByDate.flatMap { (dk, list) -> list.map { (dk to it.id) to it } }.toMap()
        val keptTimeouts = HashSet<String>()

        // Cancel stale alarms that are no longer needed
        for (oldKey in previousKeys) {
            if (oldKey.startsWith(AlarmSpecKind.END_AUTO_FINISH_TIMEOUT.name)) {
                val parts = oldKey.split("|", limit = 3)
                if (parts.size == 3) {
                    val dk = parts[1]
                    val blockId = parts[2]
                    val matchingBlock = allBlocksByKey[dk to blockId]
                    val activeDeadline = getEndPromptDeadline(appCtx, dk, blockId)
                    val stillValid = activeDeadline != null &&
                        activeDeadline > nowMillis &&
                        (matchingBlock == null ||
                            (matchingBlock.effectiveStatus == BlockExecutionStatus.IN_PROGRESS &&
                                !matchingBlock.isCompleted &&
                                matchingBlock.endPromptSent))
                    if (stillValid) {
                        keptTimeouts += oldKey
                    } else {
                        clearEndPromptDeadline(appCtx, dk, blockId)
                        val pi = buildAlarmPendingIntent(
                            context = appCtx,
                            kind = AlarmSpecKind.END_AUTO_FINISH_TIMEOUT,
                            blockId = blockId,
                            dateKey = dk,
                            blockLabel = "",
                            startTime = "",
                            endTime = "",
                            ownerKey = effectiveOwner
                        )
                        alarmManager.cancel(pi)
                    }
                }
            } else if (oldKey !in nextKeys) {
                val parts = oldKey.split("|", limit = 3)
                if (parts.size == 3) {
                    val kind = runCatching { AlarmSpecKind.valueOf(parts[0]) }.getOrNull() ?: continue
                    val pi = buildAlarmPendingIntent(
                        context = appCtx,
                        kind = kind,
                        blockId = parts[2],
                        dateKey = parts[1],
                        blockLabel = "",
                        startTime = "",
                        endTime = "",
                        ownerKey = effectiveOwner
                    )
                    alarmManager.cancel(pi)
                }
            }
        }
        prefs.edit().putStringSet(KEY_ACTIVE_KEYS, nextKeys + keptTimeouts).apply()
    }

    fun scheduleEndTimeoutAutoFinish(
        context: Context,
        blockId: String,
        dateKey: String,
        deadlineEpochMillis: Long = System.currentTimeMillis() + END_AUTO_FINISH_TIMEOUT_MS,
        ownerKey: String? = null
    ) {
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val effectiveOwner = ownerKey ?: prefs.getString(KEY_LAST_ACTIVE_OWNER, null)
        recordEndPromptDeadline(appCtx, dateKey, blockId, deadlineEpochMillis)
        val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = buildAlarmPendingIntent(
            context = appCtx,
            kind = AlarmSpecKind.END_AUTO_FINISH_TIMEOUT,
            blockId = blockId,
            dateKey = dateKey,
            blockLabel = "",
            startTime = "",
            endTime = "",
            ownerKey = effectiveOwner
        )
        scheduleExactOrInexact(alarmManager, deadlineEpochMillis, pi)
        val current = prefs.getStringSet(KEY_ACTIVE_KEYS, emptySet()).orEmpty().toMutableSet()
        current += alarmKey(AlarmSpecKind.END_AUTO_FINISH_TIMEOUT, dateKey, blockId)
        prefs.edit().putStringSet(KEY_ACTIVE_KEYS, current).apply()
    }

    fun cancelEndTimeoutAutoFinish(
        context: Context,
        dateKey: String,
        blockId: String,
        ownerKey: String? = null
    ) {
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val effectiveOwner = ownerKey ?: prefs.getString(KEY_LAST_ACTIVE_OWNER, null)
        clearEndPromptDeadline(appCtx, dateKey, blockId)
        val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = buildAlarmPendingIntent(
            context = appCtx,
            kind = AlarmSpecKind.END_AUTO_FINISH_TIMEOUT,
            blockId = blockId,
            dateKey = dateKey,
            blockLabel = "",
            startTime = "",
            endTime = "",
            ownerKey = effectiveOwner
        )
        alarmManager.cancel(pi)
        val current = prefs.getStringSet(KEY_ACTIVE_KEYS, emptySet()).orEmpty().toMutableSet()
        current.remove(alarmKey(AlarmSpecKind.END_AUTO_FINISH_TIMEOUT, dateKey, blockId))
        prefs.edit().putStringSet(KEY_ACTIVE_KEYS, current).apply()
    }

    private fun scheduleExactOrInexact(
        alarmManager: AlarmManager,
        triggerAtMillis: Long,
        pendingIntent: PendingIntent
    ) {
        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
        runCatching {
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            }
        }
    }

    private fun alarmKey(kind: AlarmSpecKind, dateKey: String, blockId: String): String =
        "${kind.name}|$dateKey|$blockId"

    private fun deadlinePrefKey(dateKey: String, blockId: String): String =
        "$KEY_END_DEADLINE_PREFIX$dateKey|$blockId"

    private fun buildAlarmPendingIntent(
        context: Context,
        kind: AlarmSpecKind,
        blockId: String,
        dateKey: String,
        blockLabel: String,
        startTime: String,
        endTime: String,
        ownerKey: String? = null
    ): PendingIntent {
        val actionName = when (kind) {
            AlarmSpecKind.START_PROMPT -> ScheduleNotificationChannels.ACTION_TRIGGER_START
            AlarmSpecKind.END_WARNING -> ScheduleNotificationChannels.ACTION_TRIGGER_END
            AlarmSpecKind.END_AUTO_FINISH_TIMEOUT -> ScheduleNotificationChannels.ACTION_END_TIMEOUT_AUTO_FINISH
        }
        val intent = Intent(context, ScheduleAlarmReceiver::class.java).apply {
            action = actionName
            data = Uri.parse("sketchbook://schedule/alarm/${kind.name}/$dateKey/$blockId")
            putExtra(ScheduleNotificationChannels.EXTRA_BLOCK_ID, blockId)
            putExtra(ScheduleNotificationChannels.EXTRA_DATE_KEY, dateKey)
            putExtra("extra_label", blockLabel)
            putExtra("extra_start", startTime)
            putExtra("extra_end", endTime)
            if (!ownerKey.isNullOrBlank()) {
                putExtra(ScheduleNotificationChannels.EXTRA_OWNER_KEY, ownerKey)
            }
        }
        val reqCode = "${kind.name}|$dateKey|$blockId|${ownerKey.orEmpty()}".hashCode()
        return PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
