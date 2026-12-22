package com.example.data.sleep

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import android.provider.Settings
import android.util.Log

/**
 * Reads genuine system lock/unlock/boot/shutdown events from Android's [UsageStatsManager]
 * ring buffer so sleep tracking works accurately even when the app was completely closed
 * or killed overnight.
 *
 * Requires the user to opt in to **Usage Access** (`Settings.ACTION_USAGE_ACCESS_SETTINGS`).
 * Never fabricates or substitutes app open/close timestamps when permission is missing.
 */
object SleepUsageEventsReader {
    private const val TAG = "SleepUsageEventsReader"

    // UsageEvents.Event constants added in API 28/29; defined explicitly for safe minSdk 24 builds.
    private const val EVENT_SCREEN_INTERACTIVE = 15
    private const val EVENT_SCREEN_NON_INTERACTIVE = 16
    private const val EVENT_KEYGUARD_SHOWN = 17
    private const val EVENT_KEYGUARD_HIDDEN = 18
    private const val EVENT_DEVICE_SHUTDOWN = 26
    private const val EVENT_DEVICE_STARTUP = 27

    /**
     * Returns true if the user has granted Usage Access to this app in system Settings.
     */
    fun hasUsageAccess(context: Context): Boolean {
        val appCtx = context.applicationContext
        return runCatching {
            val appOps = appCtx.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
                ?: return false
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    appCtx.packageName
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    appCtx.packageName
                )
            }
            mode == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)
    }

    /**
     * Opens the Android system screen where the user can toggle Usage Access for this app.
     */
    fun openUsageAccessSettings(context: Context) {
        runCatching {
            val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure { err ->
            Log.w(TAG, "Unable to open Usage Access settings", err)
        }
    }

    /**
     * Queries OS lock/unlock/power events between [fromEpochMs] and [toEpochMs].
     * Returns an empty list if Usage Access is not granted or if no events are available.
     */
    fun queryLockUnlockEvents(
        context: Context,
        fromEpochMs: Long,
        toEpochMs: Long
    ): List<SleepSystemEvent> {
        if (!hasUsageAccess(context)) return emptyList()
        if (toEpochMs <= fromEpochMs) return emptyList()

        return runCatching {
            val usm = context.applicationContext.getSystemService(Context.USAGE_STATS_SERVICE)
                as? UsageStatsManager ?: return emptyList()
            val usageEvents = usm.queryEvents(fromEpochMs, toEpochMs) ?: return emptyList()
            val buffer = UsageEvents.Event()
            val out = mutableListOf<SleepSystemEvent>()
            val supportsKeyguardEvents = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P

            while (usageEvents.hasNextEvent()) {
                usageEvents.getNextEvent(buffer)
                val ts = buffer.timeStamp
                if (ts <= 0L) continue
                val mappedType = when (buffer.eventType) {
                    EVENT_KEYGUARD_SHOWN -> SleepSystemEventType.LOCK
                    EVENT_SCREEN_NON_INTERACTIVE -> SleepSystemEventType.LOCK
                    EVENT_KEYGUARD_HIDDEN -> SleepSystemEventType.UNLOCK
                    EVENT_SCREEN_INTERACTIVE -> if (!supportsKeyguardEvents) SleepSystemEventType.UNLOCK else null
                    EVENT_DEVICE_STARTUP -> SleepSystemEventType.BOOT
                    EVENT_DEVICE_SHUTDOWN -> SleepSystemEventType.SHUTDOWN
                    else -> null
                }
                if (mappedType != null) {
                    out.add(SleepSystemEvent(type = mappedType, epochMs = ts))
                }
            }
            out.sortBy { it.epochMs }
            out
        }.onFailure { err ->
            Log.w(TAG, "Failed querying UsageStatsManager events", err)
        }.getOrDefault(emptyList())
    }
}
