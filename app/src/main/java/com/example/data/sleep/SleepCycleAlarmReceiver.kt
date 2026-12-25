package com.example.data.sleep

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.data.local.WellnessDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Triggers daily sleep tracking cycle activation at the user's configured
 * Sleep Tracking Start Time (default 22:00 / 10:00 PM) and confirmation check at
 * Minimum Sleep Confirmation Time (default 03:00 AM), even if the app UI is closed.
 */
class SleepCycleAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != ACTION_SLEEP_CYCLE_START && action != ACTION_SLEEP_CONFIRM) return
        val pendingResult = goAsync()
        val appCtx = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val nowMs = System.currentTimeMillis()
                if (action == ACTION_SLEEP_CONFIRM) {
                    SleepActivityMonitor.handleConfirmationAlarm(appCtx, nowMs)
                } else {
                    SleepActivityMonitor.handleCycleStartAlarm(appCtx, nowMs)
                }
                val session = WellnessDatabase.getInstance(appCtx).wellnessDao().getAuthSessionOnce()
                val ownerKey = when (session?.mode) {
                    "GOOGLE" -> session.activeGoogleUid?.let { "google:$it" }
                    "LOCAL" -> session.activeLocalAccountId?.let { "local:$it" }
                    else -> null
                }
                if (ownerKey != null) {
                    SleepActivityMonitor.syncUsageEventsAndPersist(appCtx, ownerKey, nowMs)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Error handling sleep alarm action=$action", e)
            } finally {
                SleepCycleScheduler.scheduleAll(appCtx)
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_SLEEP_CYCLE_START = "com.example.action.SLEEP_CYCLE_START"
        const val ACTION_SLEEP_CONFIRM = "com.example.action.SLEEP_CONFIRM"
        private const val TAG = "SleepCycleAlarmReceiver"
    }
}

/**
 * Schedules lightweight, battery-friendly AlarmManager wakeups for the next occurrence of
 * both the Sleep Tracking Start Time (default 22:00) and Minimum Sleep Confirmation Time (default 03:00).
 */
object SleepCycleScheduler {
    private const val REQUEST_CODE_CYCLE_START = 92_410
    private const val REQUEST_CODE_CONFIRM = 92_411
    private const val TAG = "SleepCycleScheduler"

    fun computeNextStartEpochMs(
        nowEpochMs: Long,
        startMins: Int,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long {
        val norm = SleepDetectionEngine.normalizeStartMins(startMins)
        val targetTime = LocalTime.of(norm / 60, norm % 60)
        val nowZdt = Instant.ofEpochMilli(nowEpochMs).atZone(zoneId)
        val todayTarget = ZonedDateTime.of(nowZdt.toLocalDate(), targetTime, zoneId)
        val nextTarget = if (todayTarget.isAfter(nowZdt.plusSeconds(1))) {
            todayTarget
        } else {
            ZonedDateTime.of(nowZdt.toLocalDate().plusDays(1), targetTime, zoneId)
        }
        return nextTarget.toInstant().toEpochMilli()
    }

    fun scheduleAll(
        context: Context,
        startMinsOverride: Int? = null,
        confirmMinsOverride: Int? = null,
        nowEpochMs: Long = System.currentTimeMillis()
    ) {
        val appCtx = context.applicationContext
        val stored = SleepTrackerStateStore.load(appCtx)
        val startMins = startMinsOverride ?: stored.trackingStartMins
        val confirmMins = confirmMinsOverride ?: stored.confirmationMins
        scheduleAlarm(
            appCtx = appCtx,
            action = SleepCycleAlarmReceiver.ACTION_SLEEP_CYCLE_START,
            requestCode = REQUEST_CODE_CYCLE_START,
            triggerMs = computeNextStartEpochMs(nowEpochMs, startMins)
        )
        scheduleAlarm(
            appCtx = appCtx,
            action = SleepCycleAlarmReceiver.ACTION_SLEEP_CONFIRM,
            requestCode = REQUEST_CODE_CONFIRM,
            triggerMs = computeNextStartEpochMs(nowEpochMs, confirmMins)
        )
    }

    fun scheduleNextCycleStart(
        context: Context,
        startMinsOverride: Int? = null,
        nowEpochMs: Long = System.currentTimeMillis()
    ) {
        scheduleAll(context = context, startMinsOverride = startMinsOverride, nowEpochMs = nowEpochMs)
    }

    private fun scheduleAlarm(
        appCtx: Context,
        action: String,
        requestCode: Int,
        triggerMs: Long
    ) {
        runCatching {
            val am = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val intent = Intent(appCtx, SleepCycleAlarmReceiver::class.java).apply {
                this.action = action
            }
            val pendingIntent = PendingIntent.getBroadcast(
                appCtx,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pendingIntent)
            } else {
                am.set(AlarmManager.RTC_WAKEUP, triggerMs, pendingIntent)
            }
            Log.d(TAG, "Scheduled sleep alarm action=$action at $triggerMs")
        }.onFailure { err ->
            Log.w(TAG, "Unable to schedule sleep alarm action=$action", err)
        }
    }
}
