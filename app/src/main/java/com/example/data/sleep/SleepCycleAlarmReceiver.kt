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
 * Sleep Tracking Start Time (default 22:00 / 10:00 PM), even if the app UI is closed.
 *
 * Also schedules the next day's alarm automatically and replays any OS lock/unlock
 * events available through [SleepUsageEventsReader].
 */
class SleepCycleAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_SLEEP_CYCLE_START) return
        val pendingResult = goAsync()
        val appCtx = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val nowMs = System.currentTimeMillis()
                SleepActivityMonitor.handleCycleStartAlarm(appCtx, nowMs)
                // Persist any detected sleep records for the active owner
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
                Log.w(TAG, "Error handling sleep cycle start alarm", e)
            } finally {
                SleepCycleScheduler.scheduleNextCycleStart(appCtx)
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_SLEEP_CYCLE_START = "com.example.action.SLEEP_CYCLE_START"
        private const val TAG = "SleepCycleAlarmReceiver"
    }
}

/**
 * Schedules a lightweight, battery-friendly AlarmManager wakeup for the next occurrence of
 * the user's configured Sleep Tracking Start Time (default 22:00).
 */
object SleepCycleScheduler {
    private const val REQUEST_CODE_CYCLE_START = 92_410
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

    fun scheduleNextCycleStart(
        context: Context,
        startMinsOverride: Int? = null,
        nowEpochMs: Long = System.currentTimeMillis()
    ) {
        val appCtx = context.applicationContext
        val startMins = startMinsOverride ?: SleepTrackerStateStore.load(appCtx).trackingStartMins
        val triggerMs = computeNextStartEpochMs(nowEpochMs, startMins)

        runCatching {
            val am = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val intent = Intent(appCtx, SleepCycleAlarmReceiver::class.java).apply {
                action = SleepCycleAlarmReceiver.ACTION_SLEEP_CYCLE_START
            }
            val pendingIntent = PendingIntent.getBroadcast(
                appCtx,
                REQUEST_CODE_CYCLE_START,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            // Use setAndAllowWhileIdle (zero exact-alarm permission required) so the cycle rolls
            // over reliably in Doze without crashing if SCHEDULE_EXACT_ALARM isn't granted.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pendingIntent)
            } else {
                am.set(AlarmManager.RTC_WAKEUP, triggerMs, pendingIntent)
            }
            Log.d(TAG, "Scheduled next sleep cycle start for startMins=$startMins at $triggerMs")
        }.onFailure { err ->
            Log.w(TAG, "Unable to schedule sleep cycle start alarm", err)
        }
    }
}
