package com.example.data.sleep

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.util.Log
import com.example.data.local.SleepRecordEntity
import com.example.data.local.WellnessDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.ZoneId

/**
 * Persists [SleepTrackerState] in SharedPreferences so detection state and the user's
 * configured Sleep Tracking Start Time survive process termination and device reboots.
 */
object SleepTrackerStateStore {
    private const val PREFS_NAME = "sleep_tracker_state_prefs"
    private const val KEY_TRACKING_START_MINS = "tracking_start_mins"
    private const val KEY_PHASE = "tracking_phase"
    private const val KEY_ACTIVE_CYCLE = "active_cycle_key"
    private const val KEY_LAST_COMPLETED_CYCLE = "last_completed_cycle_key"
    private const val KEY_LAST_LOCK = "last_lock_epoch_ms"
    private const val KEY_LAST_UNLOCK = "last_unlock_epoch_ms"
    private const val KEY_PRE_WINDOW_LOCK = "pre_window_lock_epoch_ms"
    private const val KEY_PENDING_ALARM = "pending_alarm_epoch_ms"
    private const val KEY_REBOOTED_DURING_SLEEP = "rebooted_during_sleep"
    private const val KEY_LAST_BOOT = "last_boot_epoch_ms"
    private const val KEY_LAST_WAKE_DATE = "last_processed_wake_date_key"
    private const val KEY_LAST_EVENT_MS = "last_processed_event_epoch_ms"
    private const val KEY_LAST_USAGE_SYNC_MS = "last_usage_events_sync_epoch_ms"
    private const val KEY_LAST_ZONE_ID = "last_zone_id"
    private const val UNSET = -1L

    fun load(context: Context): SleepTrackerState {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return SleepTrackerState(
            trackingStartMins = SleepDetectionEngine.normalizeStartMins(
                prefs.getInt(KEY_TRACKING_START_MINS, SleepDetectionEngine.DEFAULT_SLEEP_TRACKING_START_MINS)
            ),
            phase = SleepTrackingPhase.fromNameOrDefault(prefs.getString(KEY_PHASE, null)),
            activeCycleKey = prefs.getString(KEY_ACTIVE_CYCLE, null),
            lastCompletedCycleKey = prefs.getString(KEY_LAST_COMPLETED_CYCLE, null),
            lastLockEpochMs = prefs.getLong(KEY_LAST_LOCK, UNSET).takeIf { it > 0L },
            lastUnlockEpochMs = prefs.getLong(KEY_LAST_UNLOCK, UNSET).takeIf { it > 0L },
            preWindowLockEpochMs = prefs.getLong(KEY_PRE_WINDOW_LOCK, UNSET).takeIf { it > 0L },
            pendingAlarmEpochMs = prefs.getLong(KEY_PENDING_ALARM, UNSET).takeIf { it > 0L },
            rebootedDuringSleep = prefs.getBoolean(KEY_REBOOTED_DURING_SLEEP, false),
            lastBootEpochMs = prefs.getLong(KEY_LAST_BOOT, UNSET).takeIf { it > 0L },
            lastProcessedWakeDateKey = prefs.getString(KEY_LAST_WAKE_DATE, null),
            lastProcessedEventEpochMs = prefs.getLong(KEY_LAST_EVENT_MS, 0L).coerceAtLeast(0L),
            lastUsageEventsSyncEpochMs = prefs.getLong(KEY_LAST_USAGE_SYNC_MS, 0L).coerceAtLeast(0L),
            lastZoneId = prefs.getString(KEY_LAST_ZONE_ID, null)
        )
    }

    fun save(context: Context, state: SleepTrackerState, commitSync: Boolean = false) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit().apply {
            putInt(KEY_TRACKING_START_MINS, SleepDetectionEngine.normalizeStartMins(state.trackingStartMins))
            putString(KEY_PHASE, state.phase.name)

            if (state.activeCycleKey != null) putString(KEY_ACTIVE_CYCLE, state.activeCycleKey)
            else remove(KEY_ACTIVE_CYCLE)

            if (state.lastCompletedCycleKey != null) putString(KEY_LAST_COMPLETED_CYCLE, state.lastCompletedCycleKey)
            else remove(KEY_LAST_COMPLETED_CYCLE)

            if (state.lastLockEpochMs != null) putLong(KEY_LAST_LOCK, state.lastLockEpochMs)
            else remove(KEY_LAST_LOCK)

            if (state.lastUnlockEpochMs != null) putLong(KEY_LAST_UNLOCK, state.lastUnlockEpochMs)
            else remove(KEY_LAST_UNLOCK)

            if (state.preWindowLockEpochMs != null) putLong(KEY_PRE_WINDOW_LOCK, state.preWindowLockEpochMs)
            else remove(KEY_PRE_WINDOW_LOCK)

            if (state.pendingAlarmEpochMs != null) putLong(KEY_PENDING_ALARM, state.pendingAlarmEpochMs)
            else remove(KEY_PENDING_ALARM)

            putBoolean(KEY_REBOOTED_DURING_SLEEP, state.rebootedDuringSleep)

            if (state.lastBootEpochMs != null) putLong(KEY_LAST_BOOT, state.lastBootEpochMs)
            else remove(KEY_LAST_BOOT)

            if (state.lastProcessedWakeDateKey != null) putString(KEY_LAST_WAKE_DATE, state.lastProcessedWakeDateKey)
            else remove(KEY_LAST_WAKE_DATE)

            putLong(KEY_LAST_EVENT_MS, state.lastProcessedEventEpochMs)
            putLong(KEY_LAST_USAGE_SYNC_MS, state.lastUsageEventsSyncEpochMs)

            if (state.lastZoneId != null) putString(KEY_LAST_ZONE_ID, state.lastZoneId)
            else remove(KEY_LAST_ZONE_ID)
        }
        if (commitSync) {
            editor.commit()
        } else {
            editor.apply()
        }
    }
}

/**
 * Monitors genuine Android OS phone lock/screen-off and unlock events ONLY:
 * 1. When optional **Usage Access** is enabled by the user, replays real OS events
 *    (`KEYGUARD_SHOWN`, `SCREEN_NON_INTERACTIVE`, `KEYGUARD_HIDDEN`, `DEVICE_STARTUP`,
 *    `DEVICE_SHUTDOWN`) from [SleepUsageEventsReader] — working even when the app was
 *    completely closed or killed overnight.
 * 2. While the app process is alive, listens dynamically to `ACTION_SCREEN_OFF`,
 *    `ACTION_USER_PRESENT`, and `ACTION_NEXT_ALARM_CLOCK_CHANGED`.
 * 3. Opening, closing, pausing, resuming, or tapping the app NEVER records bedtime or wake times.
 */
class SleepActivityMonitor(
    private val context: Context,
    private val onSleepDetected: (SleepRecord) -> Unit
) {
    private val appContext = context.applicationContext
    private val monitorScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var receiver: BroadcastReceiver? = null
    private var isRegistered = false

    fun start() {
        if (isRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED)
        }
        val dynamicReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val action = intent?.action ?: return
                val nowMs = System.currentTimeMillis()
                when (action) {
                    Intent.ACTION_SCREEN_OFF -> handlePhoneLocked(nowMs)
                    Intent.ACTION_USER_PRESENT -> handlePhoneUnlocked(nowMs)
                    AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED -> handleAlarmChanged(nowMs)
                }
            }
        }
        receiver = dynamicReceiver
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.registerReceiver(dynamicReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                appContext.registerReceiver(dynamicReceiver, filter)
            }
            isRegistered = true
        }.onFailure { err ->
            Log.w(TAG, "Unable to register SleepActivityMonitor receiver", err)
        }

        val nowMs = System.currentTimeMillis()
        // Keep the daily cycle alarm scheduled at the user's configured start time (default 22:00)
        SleepCycleScheduler.scheduleNextCycleStart(appContext, nowEpochMs = nowMs)
        // Refresh alarm snapshot without creating any fake lock/unlock event
        handleAlarmChanged(nowMs)
        // Sync genuine OS lock/unlock history from UsageStatsManager if Usage Access is granted
        syncFromUsageEventsAsync(nowMs)
    }

    fun stop() {
        if (!isRegistered) return
        receiver?.let { r -> runCatching { appContext.unregisterReceiver(r) } }
        receiver = null
        isRegistered = false
    }

    /**
     * Called when the app returns to foreground. NEVER treats app-open as a wake-up/unlock event!
     * Only refreshes the tracking cycle and replays real OS lock/unlock events from UsageStatsManager
     * when Usage Access has been granted.
     */
    fun onAppForegrounded(nowEpochMs: Long = System.currentTimeMillis()) {
        val current = SleepTrackerStateStore.load(appContext)
        val advanced = SleepDetectionEngine.advanceCycleIfNeeded(current, nowEpochMs)
        if (advanced != current) {
            SleepTrackerStateStore.save(appContext, advanced)
        }
        syncFromUsageEventsAsync(nowEpochMs)
    }

    /**
     * Called when the user changes Sleep Tracking Start Time in Settings.
     */
    fun updateTrackingStartMins(newStartMins: Int, nowEpochMs: Long = System.currentTimeMillis()) {
        val current = SleepTrackerStateStore.load(appContext)
        val updated = SleepDetectionEngine.onTrackingStartTimeChanged(current, newStartMins, nowEpochMs)
        SleepTrackerStateStore.save(appContext, updated, commitSync = true)
        SleepCycleScheduler.scheduleNextCycleStart(appContext, startMinsOverride = updated.trackingStartMins, nowEpochMs = nowEpochMs)
        Log.i(TAG, "Updated sleep tracking start time: ${updated.trackingStartMins}m, phase=${updated.phase}")
    }

    fun handlePhoneLocked(lockEpochMs: Long = System.currentTimeMillis(), zoneId: ZoneId = ZoneId.systemDefault()) {
        val nextAlarmMs = readNextSystemAlarmEpochMs(appContext)
        val current = SleepTrackerStateStore.load(appContext)
        val updated = SleepDetectionEngine.onPhoneLocked(
            state = current,
            lockEpochMs = lockEpochMs,
            reportedAlarmEpochMs = nextAlarmMs,
            zoneId = zoneId
        )
        SleepTrackerStateStore.save(appContext, updated, commitSync = true)
        Log.d(TAG, "OS LOCK recorded: phase=${updated.phase}, lock=${updated.lastLockEpochMs}, pre=${updated.preWindowLockEpochMs}")
    }

    fun handlePhoneUnlocked(unlockEpochMs: Long = System.currentTimeMillis(), zoneId: ZoneId = ZoneId.systemDefault()) {
        val nextAlarmMs = readNextSystemAlarmEpochMs(appContext)
        val current = SleepTrackerStateStore.load(appContext)
        val result = SleepDetectionEngine.onPhoneUnlocked(
            state = current,
            unlockEpochMs = unlockEpochMs,
            reportedAlarmEpochMs = nextAlarmMs,
            zoneId = zoneId
        )
        val detected = result.detectedRecord
        SleepTrackerStateStore.save(appContext, result.state, commitSync = detected != null)
        if (detected != null) {
            Log.i(TAG, "Sleep detected from OS lock/unlock: date=${detected.dateKey}, durationMins=${detected.durationMinutes}, source=${detected.source}")
            monitorScope.launch {
                onSleepDetected(detected)
            }
        }
    }

    private fun handleAlarmChanged(nowEpochMs: Long) {
        val nextAlarmMs = readNextSystemAlarmEpochMs(appContext)
        val current = SleepTrackerStateStore.load(appContext)
        val advanced = SleepDetectionEngine.advanceCycleIfNeeded(current, nowEpochMs)
        val updated = SleepDetectionEngine.onNextAlarmChanged(advanced, nextAlarmMs, nowEpochMs)
        SleepTrackerStateStore.save(appContext, updated)
    }

    private fun syncFromUsageEventsAsync(nowEpochMs: Long) {
        if (!SleepUsageEventsReader.hasUsageAccess(appContext)) return
        monitorScope.launch {
            val detectedRecords = replayUsageEventsNow(appContext, nowEpochMs)
            detectedRecords.forEach { rec -> onSleepDetected(rec) }
        }
    }

    companion object {
        private const val TAG = "SleepActivityMonitor"
        private const val USAGE_LOOKBACK_MS = 48L * 60L * 60L * 1000L // 48 hours

        /**
         * Reads the next scheduled alarm clock trigger time from the device's default Clock app.
         * Returns `null` if unavailable or no alarm is set.
         */
        fun readNextSystemAlarmEpochMs(context: Context): Long? {
            return runCatching {
                val alarmManager = context.applicationContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
                alarmManager?.nextAlarmClock?.triggerTime?.takeIf { it > 0L }
            }.getOrNull()
        }

        /**
         * Queries real OS lock/unlock events from UsageStatsManager (when Usage Access is granted)
         * and replays them idempotently through [SleepDetectionEngine].
         */
        fun replayUsageEventsNow(
            context: Context,
            nowEpochMs: Long = System.currentTimeMillis(),
            zoneId: ZoneId = ZoneId.systemDefault()
        ): List<SleepRecord> {
            val appCtx = context.applicationContext
            if (!SleepUsageEventsReader.hasUsageAccess(appCtx)) return emptyList()

            val current = SleepTrackerStateStore.load(appCtx)
            val queryFromMs = if (current.lastProcessedEventEpochMs > 0L) {
                (current.lastProcessedEventEpochMs - 60_000L).coerceAtLeast(nowEpochMs - USAGE_LOOKBACK_MS)
            } else {
                nowEpochMs - USAGE_LOOKBACK_MS
            }
            val events = SleepUsageEventsReader.queryLockUnlockEvents(appCtx, queryFromMs, nowEpochMs)
            val nextAlarmMs = readNextSystemAlarmEpochMs(appCtx)
            val replay = SleepDetectionEngine.replaySystemEvents(
                state = current,
                events = events,
                reportedAlarmEpochMs = nextAlarmMs,
                zoneId = zoneId
            )
            val advanced = SleepDetectionEngine.advanceCycleIfNeeded(replay.state, nowEpochMs, zoneId)
                .copy(lastUsageEventsSyncEpochMs = nowEpochMs)
            SleepTrackerStateStore.save(appCtx, advanced, commitSync = replay.detectedRecords.isNotEmpty())
            if (replay.detectedRecords.isNotEmpty()) {
                Log.i(TAG, "Replayed ${events.size} OS events -> ${replay.detectedRecords.size} sleep record(s)")
            }
            return replay.detectedRecords
        }

        fun syncUsageEventsAndPersist(
            context: Context,
            ownerKey: String,
            nowEpochMs: Long = System.currentTimeMillis()
        ) {
            val appCtx = context.applicationContext
            val detected = replayUsageEventsNow(appCtx, nowEpochMs)
            if (detected.isEmpty()) return
            kotlinx.coroutines.runBlocking {
                detected.forEach { rec -> persistDetectedRecordIfNeeded(appCtx, ownerKey, rec) }
            }
        }

        fun handleCycleStartAlarm(context: Context, nowEpochMs: Long = System.currentTimeMillis()) {
            val appCtx = context.applicationContext
            val current = SleepTrackerStateStore.load(appCtx)
            val advanced = SleepDetectionEngine.advanceCycleIfNeeded(current, nowEpochMs)
            SleepTrackerStateStore.save(appCtx, advanced, commitSync = true)
            Log.i(TAG, "Cycle start alarm processed: cycle=${advanced.activeCycleKey}, phase=${advanced.phase}")
        }

        /**
         * Syncs the user's configured Sleep Tracking Start Time into [SleepTrackerStateStore]
         * and reschedules the daily cycle-start alarm without requiring an active monitor instance.
         */
        fun syncTrackingStartMins(
            context: Context,
            newStartMins: Int,
            nowEpochMs: Long = System.currentTimeMillis()
        ) {
            val appCtx = context.applicationContext
            val current = SleepTrackerStateStore.load(appCtx)
            val normalized = SleepDetectionEngine.normalizeStartMins(newStartMins)
            val updated = if (current.trackingStartMins == normalized) {
                SleepDetectionEngine.advanceCycleIfNeeded(current, nowEpochMs)
            } else {
                SleepDetectionEngine.onTrackingStartTimeChanged(current, normalized, nowEpochMs)
            }
            if (updated != current) {
                SleepTrackerStateStore.save(appCtx, updated, commitSync = true)
            }
            SleepCycleScheduler.scheduleNextCycleStart(
                context = appCtx,
                startMinsOverride = updated.trackingStartMins,
                nowEpochMs = nowEpochMs
            )
        }

        /**
         * Called from [com.example.notifications.BootCompletedReceiver] to preserve pre-reboot
         * lock anchor, handle timezone changes, replay any UsageStats events, and reschedule
         * the daily cycle-start alarm.
         */
        fun handleBootCompleted(context: Context, nowEpochMs: Long = System.currentTimeMillis()) {
            val appCtx = context.applicationContext
            val nextAlarmMs = readNextSystemAlarmEpochMs(appCtx)
            val current = SleepTrackerStateStore.load(appCtx)
            val updated = SleepDetectionEngine.onBootCompleted(
                state = current,
                bootEpochMs = nowEpochMs,
                reportedAlarmEpochMs = nextAlarmMs
            )
            SleepTrackerStateStore.save(appCtx, updated, commitSync = true)
            replayUsageEventsNow(appCtx, nowEpochMs)
            SleepCycleScheduler.scheduleNextCycleStart(appCtx, startMinsOverride = updated.trackingStartMins, nowEpochMs = nowEpochMs)
            Log.d(TAG, "BOOT/TIME update saved: phase=${updated.phase}, lock=${updated.lastLockEpochMs}, rebooted=${updated.rebootedDuringSleep}")
        }

        fun loadStatusSummary(context: Context): SleepTrackerStatus {
            val appCtx = context.applicationContext
            val state = SleepDetectionEngine.advanceCycleIfNeeded(
                SleepTrackerStateStore.load(appCtx),
                System.currentTimeMillis()
            )
            val liveAlarm = readNextSystemAlarmEpochMs(appCtx)
            val merged = if (state.pendingAlarmEpochMs == null && liveAlarm != null) {
                state.copy(pendingAlarmEpochMs = liveAlarm)
            } else {
                state
            }
            return SleepDetectionEngine.buildStatusSummary(
                state = merged,
                usageAccessGranted = SleepUsageEventsReader.hasUsageAccess(appCtx)
            )
        }

        /**
         * Persists a detected sleep record directly into Room for the given ownerKey if desired.
         */
        suspend fun persistDetectedRecordIfNeeded(
            context: Context,
            ownerKey: String,
            detected: SleepRecord
        ): Boolean {
            val dao = WellnessDatabase.getInstance(context.applicationContext).sleepRecordDao()
            val existingEntity = dao.getSleepRecordByDateKey(ownerKey, detected.dateKey)
            val existing = existingEntity?.let {
                SleepRecord(
                    id = it.id,
                    dateKey = it.dateKey,
                    bedtimeEpochMs = it.bedtimeEpochMs,
                    wakeEpochMs = it.wakeEpochMs,
                    durationMinutes = it.durationMinutes,
                    source = SleepDetectionSource.fromNameOrDefault(it.source),
                    confidence = SleepConfidence.fromNameOrDefault(it.confidence),
                    detectedAlarmEpochMs = it.detectedAlarmEpochMs,
                    isUserEdited = it.isUserEdited,
                    updatedAtEpochMs = it.updatedAtEpochMs
                )
            }
            if (!SleepDetectionEngine.shouldReplaceExisting(existing, detected)) {
                return false
            }
            dao.upsertSleepRecord(
                SleepRecordEntity(
                    id = detected.id,
                    dateKey = detected.dateKey,
                    bedtimeEpochMs = detected.bedtimeEpochMs,
                    wakeEpochMs = detected.wakeEpochMs,
                    durationMinutes = detected.durationMinutes,
                    source = detected.source.name,
                    confidence = detected.confidence.name,
                    detectedAlarmEpochMs = detected.detectedAlarmEpochMs,
                    isUserEdited = false,
                    updatedAtEpochMs = detected.updatedAtEpochMs,
                    ownerKey = ownerKey
                )
            )
            return true
        }
    }
}
