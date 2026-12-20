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

/**
 * Persists [SleepTrackerState] in SharedPreferences so detection context survives app restarts
 * and device reboots, without requesting any restricted background or alarm permissions.
 */
object SleepTrackerStateStore {
    private const val PREFS_NAME = "sleep_tracker_state_prefs"
    private const val KEY_LAST_SCREEN_OFF = "last_screen_off_epoch_ms"
    private const val KEY_LAST_INTERACTION = "last_user_interaction_epoch_ms"
    private const val KEY_PENDING_ALARM = "pending_alarm_epoch_ms"
    private const val KEY_REBOOTED_DURING_SLEEP = "rebooted_during_sleep"
    private const val KEY_LAST_BOOT = "last_boot_epoch_ms"
    private const val KEY_LAST_WAKE_DATE = "last_processed_wake_date_key"
    private const val UNSET = -1L

    fun load(context: Context): SleepTrackerState {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return SleepTrackerState(
            lastScreenOffEpochMs = prefs.getLong(KEY_LAST_SCREEN_OFF, UNSET).takeIf { it > 0L },
            lastUserInteractionEpochMs = prefs.getLong(KEY_LAST_INTERACTION, UNSET).takeIf { it > 0L },
            pendingAlarmEpochMs = prefs.getLong(KEY_PENDING_ALARM, UNSET).takeIf { it > 0L },
            rebootedDuringSleep = prefs.getBoolean(KEY_REBOOTED_DURING_SLEEP, false),
            lastBootEpochMs = prefs.getLong(KEY_LAST_BOOT, UNSET).takeIf { it > 0L },
            lastProcessedWakeDateKey = prefs.getString(KEY_LAST_WAKE_DATE, null)
        )
    }

    fun save(context: Context, state: SleepTrackerState) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().apply {
            if (state.lastScreenOffEpochMs != null) putLong(KEY_LAST_SCREEN_OFF, state.lastScreenOffEpochMs)
            else remove(KEY_LAST_SCREEN_OFF)

            if (state.lastUserInteractionEpochMs != null) putLong(KEY_LAST_INTERACTION, state.lastUserInteractionEpochMs)
            else remove(KEY_LAST_INTERACTION)

            if (state.pendingAlarmEpochMs != null) putLong(KEY_PENDING_ALARM, state.pendingAlarmEpochMs)
            else remove(KEY_PENDING_ALARM)

            putBoolean(KEY_REBOOTED_DURING_SLEEP, state.rebootedDuringSleep)

            if (state.lastBootEpochMs != null) putLong(KEY_LAST_BOOT, state.lastBootEpochMs)
            else remove(KEY_LAST_BOOT)

            if (state.lastProcessedWakeDateKey != null) putString(KEY_LAST_WAKE_DATE, state.lastProcessedWakeDateKey)
            else remove(KEY_LAST_WAKE_DATE)

            apply()
        }
    }
}

/**
 * Monitors Android screen activity (`ACTION_SCREEN_OFF`, `ACTION_SCREEN_ON`, `ACTION_USER_PRESENT`)
 * and system wake-up alarms (`AlarmManager.nextAlarmClock` / `ACTION_NEXT_ALARM_CLOCK_CHANGED`)
 * using dynamic broadcast registration (zero extra permissions required).
 *
 * Note: Android 8.0+ restricts static manifest receivers for implicit screen broadcasts, so screen
 * events are captured while the app process is active and complemented by lifecycle/interaction hooks
 * plus `BOOT_COMPLETED` recovery via [handleBootCompleted].
 */
class SleepActivityMonitor(
    private val context: Context,
    private val onSleepDetected: (SleepRecord) -> Unit
) {
    private val appContext = context.applicationContext
    private val monitorScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var receiver: BroadcastReceiver? = null
    private var isRegistered = false
    private var lastInteractionRecordedMs = 0L

    fun start() {
        if (isRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED)
        }
        val dynamicReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val action = intent?.action ?: return
                val nowMs = System.currentTimeMillis()
                when (action) {
                    Intent.ACTION_SCREEN_OFF -> handleScreenOff(nowMs)
                    Intent.ACTION_SCREEN_ON -> handleScreenOn(nowMs)
                    Intent.ACTION_USER_PRESENT -> handleUserWakeOrInteraction(nowMs)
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
        // Snapshot the current next scheduled alarm immediately on startup
        handleAlarmChanged(System.currentTimeMillis())
    }

    fun stop() {
        if (!isRegistered) return
        receiver?.let { r -> runCatching { appContext.unregisterReceiver(r) } }
        receiver = null
        isRegistered = false
    }

    fun recordUserInteraction(nowEpochMs: Long = System.currentTimeMillis()) {
        // Throttle frequent touch callbacks to once every 30 seconds
        if (nowEpochMs - lastInteractionRecordedMs < INTERACTION_THROTTLE_MS) return
        lastInteractionRecordedMs = nowEpochMs
        handleUserWakeOrInteraction(nowEpochMs)
    }

    fun recordAppResumed(nowEpochMs: Long = System.currentTimeMillis()) {
        handleUserWakeOrInteraction(nowEpochMs)
    }

    fun recordAppPaused(nowEpochMs: Long = System.currentTimeMillis()) {
        // Refresh alarm target and preserve latest interaction timestamp when leaving foreground
        handleAlarmChanged(nowEpochMs)
    }

    private fun handleScreenOff(nowEpochMs: Long) {
        val nextAlarmMs = readNextSystemAlarmEpochMs(appContext)
        val current = SleepTrackerStateStore.load(appContext)
        val updated = SleepDetectionEngine.onScreenOff(current, nowEpochMs, nextAlarmMs)
        SleepTrackerStateStore.save(appContext, updated)
    }

    private fun handleScreenOn(nowEpochMs: Long) {
        val nextAlarmMs = readNextSystemAlarmEpochMs(appContext)
        val current = SleepTrackerStateStore.load(appContext)
        val result = SleepDetectionEngine.onUserInteractionOrUnlock(
            state = current,
            wakeEpochMs = nowEpochMs,
            reportedAlarmEpochMs = nextAlarmMs,
            isPassiveScreenOnOnly = true
        )
        SleepTrackerStateStore.save(appContext, result.state)
    }

    private fun handleAlarmChanged(nowEpochMs: Long) {
        val nextAlarmMs = readNextSystemAlarmEpochMs(appContext)
        val current = SleepTrackerStateStore.load(appContext)
        val updated = SleepDetectionEngine.onNextAlarmChanged(current, nextAlarmMs, nowEpochMs)
        SleepTrackerStateStore.save(appContext, updated)
    }

    private fun handleUserWakeOrInteraction(nowEpochMs: Long) {
        val nextAlarmMs = readNextSystemAlarmEpochMs(appContext)
        val current = SleepTrackerStateStore.load(appContext)
        val result = SleepDetectionEngine.onUserInteractionOrUnlock(
            state = current,
            wakeEpochMs = nowEpochMs,
            reportedAlarmEpochMs = nextAlarmMs,
            isPassiveScreenOnOnly = false
        )
        SleepTrackerStateStore.save(appContext, result.state)
        val detected = result.detectedRecord
        if (detected != null) {
            monitorScope.launch {
                onSleepDetected(detected)
            }
        }
    }

    companion object {
        private const val TAG = "SleepActivityMonitor"
        private const val INTERACTION_THROTTLE_MS = 30_000L

        /**
         * Reads the next scheduled alarm clock trigger time from the device's default Clock app.
         * Returns `null` if unavailable or no alarm is set. Requires NO special permission on API 21+.
         */
        fun readNextSystemAlarmEpochMs(context: Context): Long? {
            return runCatching {
                val alarmManager = context.applicationContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
                alarmManager?.nextAlarmClock?.triggerTime?.takeIf { it > 0L }
            }.getOrNull()
        }

        /**
         * Called from [com.example.notifications.BootCompletedReceiver] to preserve any pre-reboot
         * bedtime anchor and refresh the next wake alarm after restart or time changes.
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
            SleepTrackerStateStore.save(appCtx, updated)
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
