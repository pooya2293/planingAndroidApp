package com.example.data.sleep

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Lifecycle phase of the daily automatic sleep tracking cycle.
 *
 * Cycle rule (default start time 22:00 / 10:00 PM):
 * - [WAITING_FOR_START]: before the configured start time or outside the overnight lock window.
 * - [ACTIVE_NO_LOCK]: past start time; waiting for a genuine OS lock/screen-off event.
 * - [ACTIVE_LOCKED]: phone is locked/screen-off during the active tracking window; waiting for unlock.
 * - [COMPLETED_FOR_CYCLE]: wake unlock completed this night's sleep session; stays deactivated
 *   for the rest of the morning/day until the next configured start time arrives.
 */
enum class SleepTrackingPhase {
    WAITING_FOR_START,
    ACTIVE_NO_LOCK,
    ACTIVE_LOCKED,
    COMPLETED_FOR_CYCLE;

    companion object {
        fun fromNameOrDefault(raw: String?): SleepTrackingPhase =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
                ?: WAITING_FOR_START
    }
}

enum class SleepSystemEventType {
    LOCK,
    UNLOCK,
    BOOT,
    SHUTDOWN
}

/**
 * A genuine Android OS lock, unlock, boot, or shutdown event.
 * App open/close/pause/resume events are NEVER represented as [SleepSystemEvent].
 */
data class SleepSystemEvent(
    val type: SleepSystemEventType,
    val epochMs: Long
)

data class SleepCycleWindow(
    val cycleKey: String,
    val cycleStartEpochMs: Long,
    val nextCycleStartEpochMs: Long
)

/**
 * Persisted lightweight state used by [SleepDetectionEngine] to survive process kills
 * and device reboots. Tracks genuine OS lock/unlock events only.
 */
data class SleepTrackerState(
    val trackingStartMins: Int = SleepDetectionEngine.DEFAULT_SLEEP_TRACKING_START_MINS,
    val phase: SleepTrackingPhase = SleepTrackingPhase.WAITING_FOR_START,
    val activeCycleKey: String? = null,
    val lastCompletedCycleKey: String? = null,
    val lastLockEpochMs: Long? = null,
    val lastUnlockEpochMs: Long? = null,
    val preWindowLockEpochMs: Long? = null,
    val pendingAlarmEpochMs: Long? = null,
    val rebootedDuringSleep: Boolean = false,
    val lastBootEpochMs: Long? = null,
    val lastProcessedWakeDateKey: String? = null,
    val lastProcessedEventEpochMs: Long = 0L,
    val lastUsageEventsSyncEpochMs: Long = 0L,
    val lastZoneId: String? = null
)

data class SleepDetectionResult(
    val state: SleepTrackerState,
    val detectedRecord: SleepRecord? = null
)

data class SleepReplayResult(
    val state: SleepTrackerState,
    val detectedRecords: List<SleepRecord>
)

data class SleepTrackerStatus(
    val trackingStartMins: Int,
    val phase: SleepTrackingPhase,
    val activeCycleKey: String?,
    val activeLockEpochMs: Long?,
    val lastUnlockEpochMs: Long?,
    val pendingAlarmEpochMs: Long?,
    val rebootedDuringSleep: Boolean,
    val lastProcessedWakeDateKey: String?,
    val usageAccessGranted: Boolean = false,
    val lastUsageEventsSyncEpochMs: Long = 0L
) {
    val hasActiveLockAnchor: Boolean get() = phase == SleepTrackingPhase.ACTIVE_LOCKED && activeLockEpochMs != null
}

/**
 * Pure, deterministic state machine that estimates sleep strictly from genuine OS
 * phone lock/screen-off and unlock timestamps inside a configurable daily tracking cycle.
 *
 * Opening or closing the app NEVER creates or modifies lock/unlock timestamps.
 */
object SleepDetectionEngine {
    const val DEFAULT_SLEEP_TRACKING_START_MINS = 22 * 60 // 22:00 (10:00 PM)
    const val MIN_SLEEP_DURATION_MS = 3L * 60L * 60L * 1000L // 3 hours
    const val MAX_SLEEP_DURATION_MS = 16L * 60L * 60L * 1000L // 16 hours
    const val PRE_WINDOW_LOCK_LOOKBACK_MS = 3L * 60L * 60L * 1000L // 3 hours before start time
    const val LOCK_ACCEPTANCE_WINDOW_MS = 14L * 60L * 60L * 1000L // 14 hours from cycle start (e.g., 22:00–12:00)
    const val ALARM_EARLY_WAKE_TOLERANCE_MS = 15L * 60L * 1000L // 15 mins before alarm
    const val ALARM_ON_TIME_GRACE_MS = 45L * 60L * 1000L // 45 mins after alarm
    const val MIN_ALARM_AFTER_BEDTIME_MS = 60L * 60L * 1000L // 1 hour after bedtime

    fun normalizeStartMins(mins: Int): Int = ((mins % 1440) + 1440) % 1440

    /**
     * Resolves the tracking cycle containing [epochMs] in [zoneId].
     * Example (startMins = 22:00):
     * - Dec 21 21:59 -> cycleKey "2026-12-20"
     * - Dec 21 22:00 -> cycleKey "2026-12-21"
     * - Dec 22 07:00 -> cycleKey "2026-12-21"
     * - Dec 22 21:59 -> cycleKey "2026-12-21"
     * - Dec 22 22:00 -> cycleKey "2026-12-22"
     */
    fun cycleWindowForInstant(
        epochMs: Long,
        startMins: Int,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): SleepCycleWindow {
        val norm = normalizeStartMins(startMins)
        val startTime = LocalTime.of(norm / 60, norm % 60)
        val zdt = Instant.ofEpochMilli(epochMs).atZone(zoneId)
        val todayStart = ZonedDateTime.of(zdt.toLocalDate(), startTime, zoneId)
        val startZdt = if (!zdt.isBefore(todayStart)) {
            todayStart
        } else {
            ZonedDateTime.of(zdt.toLocalDate().minusDays(1), startTime, zoneId)
        }
        val nextStartZdt = ZonedDateTime.of(startZdt.toLocalDate().plusDays(1), startTime, zoneId)
        return SleepCycleWindow(
            cycleKey = startZdt.toLocalDate().toString(),
            cycleStartEpochMs = startZdt.toInstant().toEpochMilli(),
            nextCycleStartEpochMs = nextStartZdt.toInstant().toEpochMilli()
        )
    }

    /**
     * Advances or reactivates the tracking cycle at [nowEpochMs] when a new configured start time
     * arrives or after a timezone change. Never re-opens a cycle already completed by an unlock.
     */
    fun advanceCycleIfNeeded(
        state: SleepTrackerState,
        nowEpochMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): SleepTrackerState {
        val startMins = normalizeStartMins(state.trackingStartMins)
        val zoneChanged = state.lastZoneId != null && state.lastZoneId != zoneId.id
        val window = cycleWindowForInstant(nowEpochMs, startMins, zoneId)
        val base = state.copy(trackingStartMins = startMins, lastZoneId = zoneId.id)

        // Already completed for this cycle -> remain deactivated until next start time arrives.
        if (base.lastCompletedCycleKey == window.cycleKey) {
            return base.copy(
                phase = SleepTrackingPhase.COMPLETED_FOR_CYCLE,
                activeCycleKey = window.cycleKey,
                lastLockEpochMs = null
            )
        }

        // Preserve an active in-progress lock across midnight or minor cycle start edits.
        if (base.phase == SleepTrackingPhase.ACTIVE_LOCKED && base.lastLockEpochMs != null) {
            val ageMs = nowEpochMs - base.lastLockEpochMs
            if (ageMs in 0L..MAX_SLEEP_DURATION_MS) {
                return if (base.activeCycleKey == window.cycleKey) {
                    base
                } else {
                    base.copy(activeCycleKey = window.cycleKey)
                }
            }
        }

        // Still inside the same active cycle? Keep waiting/active state unless past lock acceptance.
        if (base.activeCycleKey == window.cycleKey &&
            (base.phase == SleepTrackingPhase.ACTIVE_NO_LOCK || base.phase == SleepTrackingPhase.WAITING_FOR_START)
        ) {
            val insideLockWindow = nowEpochMs in window.cycleStartEpochMs..(window.cycleStartEpochMs + LOCK_ACCEPTANCE_WINDOW_MS)
            val promotedPreLock = promotePreWindowLockIfEligible(base, window, allowPostStartOnZoneChange = zoneChanged)
            if (promotedPreLock != null) return promotedPreLock
            return base.copy(
                phase = if (insideLockWindow) SleepTrackingPhase.ACTIVE_NO_LOCK else SleepTrackingPhase.WAITING_FOR_START
            )
        }

        // Entering a brand-new cycle! Promote a recent pre-window lock (e.g. locked at 21:30 and
        // still locked at 22:00) so early bedtime isn't missed.
        val promoted = promotePreWindowLockIfEligible(base, window, allowPostStartOnZoneChange = zoneChanged)
        if (promoted != null) return promoted

        val insideLockWindow = nowEpochMs in window.cycleStartEpochMs..(window.cycleStartEpochMs + LOCK_ACCEPTANCE_WINDOW_MS)
        return base.copy(
            phase = if (insideLockWindow) SleepTrackingPhase.ACTIVE_NO_LOCK else SleepTrackingPhase.WAITING_FOR_START,
            activeCycleKey = window.cycleKey,
            lastLockEpochMs = null,
            rebootedDuringSleep = false
        )
    }

    private fun promotePreWindowLockIfEligible(
        state: SleepTrackerState,
        window: SleepCycleWindow,
        allowPostStartOnZoneChange: Boolean = false
    ): SleepTrackerState? {
        val preLock = state.preWindowLockEpochMs ?: return null
        val upperBound = if (allowPostStartOnZoneChange) {
            window.cycleStartEpochMs + LOCK_ACCEPTANCE_WINDOW_MS
        } else {
            window.cycleStartEpochMs
        }
        val withinLookback = preLock >= window.cycleStartEpochMs - PRE_WINDOW_LOCK_LOOKBACK_MS &&
            preLock <= upperBound
        if (!withinLookback) return null
        return state.copy(
            phase = SleepTrackingPhase.ACTIVE_LOCKED,
            activeCycleKey = window.cycleKey,
            lastLockEpochMs = preLock,
            preWindowLockEpochMs = null
        )
    }

    fun onTrackingStartTimeChanged(
        state: SleepTrackerState,
        newStartMins: Int,
        nowEpochMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): SleepTrackerState {
        val updated = state.copy(trackingStartMins = normalizeStartMins(newStartMins))
        return advanceCycleIfNeeded(updated, nowEpochMs, zoneId)
    }

    /**
     * Handles a genuine OS phone lock / screen-off event (`KEYGUARD_SHOWN` or `ACTION_SCREEN_OFF`).
     */
    fun onPhoneLocked(
        state: SleepTrackerState,
        lockEpochMs: Long,
        reportedAlarmEpochMs: Long? = state.pendingAlarmEpochMs,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): SleepTrackerState {
        val advanced = advanceCycleIfNeeded(state, lockEpochMs, zoneId)
        val window = cycleWindowForInstant(lockEpochMs, advanced.trackingStartMins, zoneId)
        val nextAlarm = selectPendingAlarm(
            existingAlarmMs = advanced.pendingAlarmEpochMs,
            reportedAlarmMs = reportedAlarmEpochMs,
            nowEpochMs = lockEpochMs,
            bedtimeAnchorEpochMs = lockEpochMs
        )
        val processedTs = maxOf(advanced.lastProcessedEventEpochMs, lockEpochMs)

        // If this cycle already completed (e.g., user woke at 7 AM and locks phone during the day),
        // do NOT start another sleep session! Only retain preWindowLockEpochMs so if the user locks
        // shortly before the next start time (e.g. 21:30 for 22:00) it can be promoted at 22:00.
        if (advanced.phase == SleepTrackingPhase.COMPLETED_FOR_CYCLE ||
            advanced.phase == SleepTrackingPhase.WAITING_FOR_START
        ) {
            return advanced.copy(
                preWindowLockEpochMs = lockEpochMs,
                pendingAlarmEpochMs = nextAlarm,
                lastProcessedEventEpochMs = processedTs
            )
        }

        val insideLockWindow = lockEpochMs in window.cycleStartEpochMs..(window.cycleStartEpochMs + LOCK_ACCEPTANCE_WINDOW_MS)
        if (!insideLockWindow && advanced.phase != SleepTrackingPhase.ACTIVE_LOCKED) {
            return advanced.copy(
                phase = SleepTrackingPhase.WAITING_FOR_START,
                preWindowLockEpochMs = lockEpochMs,
                pendingAlarmEpochMs = nextAlarm,
                lastProcessedEventEpochMs = processedTs
            )
        }

        // Preserve existing active lock if two consecutive LOCK events arrive back-to-back
        // (e.g. SCREEN_NON_INTERACTIVE immediately followed by KEYGUARD_SHOWN within 60 seconds).
        val existingLock = advanced.lastLockEpochMs
        val effectiveLockMs = if (
            advanced.phase == SleepTrackingPhase.ACTIVE_LOCKED &&
            existingLock != null &&
            lockEpochMs - existingLock in 0L..120_000L
        ) {
            existingLock
        } else {
            lockEpochMs
        }

        return advanced.copy(
            phase = SleepTrackingPhase.ACTIVE_LOCKED,
            activeCycleKey = window.cycleKey,
            lastLockEpochMs = effectiveLockMs,
            preWindowLockEpochMs = null,
            pendingAlarmEpochMs = nextAlarm,
            lastProcessedEventEpochMs = processedTs
        )
    }

    /**
     * Handles a genuine OS phone unlock event (`KEYGUARD_HIDDEN` or `ACTION_USER_PRESENT`).
     * Never triggered by opening/resuming/tapping our app.
     */
    fun onPhoneUnlocked(
        state: SleepTrackerState,
        unlockEpochMs: Long,
        reportedAlarmEpochMs: Long? = null,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): SleepDetectionResult {
        val advanced = advanceCycleIfNeeded(state, unlockEpochMs, zoneId)
        val window = cycleWindowForInstant(unlockEpochMs, advanced.trackingStartMins, zoneId)
        val effectiveAlarmMs = selectPendingAlarm(
            existingAlarmMs = advanced.pendingAlarmEpochMs,
            reportedAlarmMs = reportedAlarmEpochMs,
            nowEpochMs = unlockEpochMs,
            bedtimeAnchorEpochMs = advanced.lastLockEpochMs
        )
        val processedTs = maxOf(advanced.lastProcessedEventEpochMs, unlockEpochMs)

        val lockMs = advanced.lastLockEpochMs
        if (advanced.phase == SleepTrackingPhase.ACTIVE_LOCKED && lockMs != null && unlockEpochMs > lockMs) {
            val gapMs = unlockEpochMs - lockMs
            if (gapMs in MIN_SLEEP_DURATION_MS..MAX_SLEEP_DURATION_MS) {
                val (source, confidence, usedAlarmMs) = classifyWakeSource(
                    bedtimeEpochMs = lockMs,
                    wakeEpochMs = unlockEpochMs,
                    alarmEpochMs = effectiveAlarmMs,
                    rebootedDuringSleep = advanced.rebootedDuringSleep
                )
                val wakeDateKey = Instant.ofEpochMilli(unlockEpochMs)
                    .atZone(zoneId)
                    .toLocalDate()
                    .toString()

                val record = SleepRecord(
                    id = SleepRecord.deterministicIdForDate(wakeDateKey),
                    dateKey = wakeDateKey,
                    bedtimeEpochMs = lockMs,
                    wakeEpochMs = unlockEpochMs,
                    durationMinutes = SleepRecord.computeSleepDurationMinutes(lockMs, unlockEpochMs),
                    source = source,
                    confidence = confidence,
                    detectedAlarmEpochMs = usedAlarmMs,
                    isUserEdited = false,
                    updatedAtEpochMs = unlockEpochMs
                )

                val remainingAlarm = if (usedAlarmMs != null && unlockEpochMs >= usedAlarmMs - ALARM_EARLY_WAKE_TOLERANCE_MS) {
                    reportedAlarmEpochMs?.takeIf { it > unlockEpochMs }
                } else {
                    effectiveAlarmMs?.takeIf { it > unlockEpochMs }
                }

                // End this sleep session and deactivate tracking until the next configured start time.
                return SleepDetectionResult(
                    state = advanced.copy(
                        phase = SleepTrackingPhase.COMPLETED_FOR_CYCLE,
                        activeCycleKey = window.cycleKey,
                        lastCompletedCycleKey = window.cycleKey,
                        lastLockEpochMs = null,
                        lastUnlockEpochMs = unlockEpochMs,
                        preWindowLockEpochMs = null,
                        pendingAlarmEpochMs = remainingAlarm,
                        rebootedDuringSleep = false,
                        lastProcessedWakeDateKey = wakeDateKey,
                        lastProcessedEventEpochMs = processedTs
                    ),
                    detectedRecord = record
                )
            }

            if (gapMs > MAX_SLEEP_DURATION_MS) {
                // Stale lock (>16h, e.g., phone powered off for a day): discard without bogus sleep record.
                val insideLockWindow = unlockEpochMs in window.cycleStartEpochMs..(window.cycleStartEpochMs + LOCK_ACCEPTANCE_WINDOW_MS)
                return SleepDetectionResult(
                    state = advanced.copy(
                        phase = if (insideLockWindow) SleepTrackingPhase.ACTIVE_NO_LOCK else SleepTrackingPhase.COMPLETED_FOR_CYCLE,
                        activeCycleKey = window.cycleKey,
                        lastLockEpochMs = null,
                        lastUnlockEpochMs = unlockEpochMs,
                        preWindowLockEpochMs = null,
                        pendingAlarmEpochMs = effectiveAlarmMs,
                        rebootedDuringSleep = false,
                        lastProcessedEventEpochMs = processedTs
                    ),
                    detectedRecord = null
                )
            }

            // Short unlock (<3h, e.g., briefly checking phone before falling asleep): keep tracking active.
            return SleepDetectionResult(
                state = advanced.copy(
                    phase = SleepTrackingPhase.ACTIVE_NO_LOCK,
                    activeCycleKey = window.cycleKey,
                    lastLockEpochMs = null,
                    lastUnlockEpochMs = unlockEpochMs,
                    preWindowLockEpochMs = null,
                    pendingAlarmEpochMs = effectiveAlarmMs,
                    rebootedDuringSleep = false,
                    lastProcessedEventEpochMs = processedTs
                ),
                detectedRecord = null
            )
        }

        // Unlock outside an active locked sleep session: clear any pre-window lock so it can't leak
        // into the upcoming cycle, and do NOT emit any record.
        return SleepDetectionResult(
            state = advanced.copy(
                lastUnlockEpochMs = unlockEpochMs,
                preWindowLockEpochMs = null,
                pendingAlarmEpochMs = effectiveAlarmMs,
                lastProcessedEventEpochMs = processedTs
            ),
            detectedRecord = null
        )
    }

    fun onNextAlarmChanged(
        state: SleepTrackerState,
        reportedAlarmEpochMs: Long?,
        nowEpochMs: Long
    ): SleepTrackerState {
        val nextAlarm = selectPendingAlarm(
            existingAlarmMs = state.pendingAlarmEpochMs,
            reportedAlarmMs = reportedAlarmEpochMs?.takeIf { it > nowEpochMs - ALARM_ON_TIME_GRACE_MS },
            nowEpochMs = nowEpochMs,
            bedtimeAnchorEpochMs = state.lastLockEpochMs
        )
        return state.copy(pendingAlarmEpochMs = nextAlarm)
    }

    fun onBootCompleted(
        state: SleepTrackerState,
        bootEpochMs: Long,
        reportedAlarmEpochMs: Long?,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): SleepTrackerState {
        val hadActiveLock = state.phase == SleepTrackingPhase.ACTIVE_LOCKED &&
            state.lastLockEpochMs != null &&
            bootEpochMs > state.lastLockEpochMs
        val updated = state.copy(
            pendingAlarmEpochMs = selectPendingAlarm(
                existingAlarmMs = state.pendingAlarmEpochMs,
                reportedAlarmMs = reportedAlarmEpochMs,
                nowEpochMs = bootEpochMs,
                bedtimeAnchorEpochMs = state.lastLockEpochMs
            ),
            rebootedDuringSleep = state.rebootedDuringSleep || hadActiveLock,
            lastBootEpochMs = bootEpochMs,
            lastZoneId = zoneId.id
        )
        return advanceCycleIfNeeded(updated, bootEpochMs, zoneId)
    }

    /**
     * Replays chronological genuine OS lock/unlock/boot/shutdown events retrieved from
     * `UsageStatsManager.queryEvents()`. Events at or before [SleepTrackerState.lastProcessedEventEpochMs]
     * are ignored so replays are strictly idempotent.
     */
    fun replaySystemEvents(
        state: SleepTrackerState,
        events: List<SleepSystemEvent>,
        reportedAlarmEpochMs: Long? = state.pendingAlarmEpochMs,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): SleepReplayResult {
        if (events.isEmpty()) return SleepReplayResult(state, emptyList())
        var current = state
        val emittedByDate = linkedMapOf<String, SleepRecord>()
        val sorted = events.sortedBy { it.epochMs }
        for (ev in sorted) {
            if (ev.epochMs <= current.lastProcessedEventEpochMs) continue
            when (ev.type) {
                SleepSystemEventType.LOCK -> {
                    current = onPhoneLocked(current, ev.epochMs, reportedAlarmEpochMs, zoneId)
                }
                SleepSystemEventType.UNLOCK -> {
                    val res = onPhoneUnlocked(current, ev.epochMs, reportedAlarmEpochMs, zoneId)
                    current = res.state
                    res.detectedRecord?.let { rec ->
                        val prev = emittedByDate[rec.dateKey]
                        if (shouldReplaceExisting(prev, rec)) {
                            emittedByDate[rec.dateKey] = rec
                        }
                    }
                }
                SleepSystemEventType.BOOT -> {
                    current = onBootCompleted(current, ev.epochMs, reportedAlarmEpochMs, zoneId)
                        .copy(lastProcessedEventEpochMs = maxOf(current.lastProcessedEventEpochMs, ev.epochMs))
                }
                SleepSystemEventType.SHUTDOWN -> {
                    val hadActiveLock = current.phase == SleepTrackingPhase.ACTIVE_LOCKED &&
                        current.lastLockEpochMs != null
                    current = current.copy(
                        rebootedDuringSleep = current.rebootedDuringSleep || hadActiveLock,
                        lastProcessedEventEpochMs = maxOf(current.lastProcessedEventEpochMs, ev.epochMs)
                    )
                }
            }
        }
        return SleepReplayResult(current, emittedByDate.values.toList())
    }

    fun buildStatusSummary(
        state: SleepTrackerState,
        usageAccessGranted: Boolean = false
    ): SleepTrackerStatus {
        return SleepTrackerStatus(
            trackingStartMins = normalizeStartMins(state.trackingStartMins),
            phase = state.phase,
            activeCycleKey = state.activeCycleKey,
            activeLockEpochMs = state.lastLockEpochMs,
            lastUnlockEpochMs = state.lastUnlockEpochMs,
            pendingAlarmEpochMs = state.pendingAlarmEpochMs,
            rebootedDuringSleep = state.rebootedDuringSleep,
            lastProcessedWakeDateKey = state.lastProcessedWakeDateKey,
            usageAccessGranted = usageAccessGranted,
            lastUsageEventsSyncEpochMs = state.lastUsageEventsSyncEpochMs
        )
    }

    /**
     * Checks whether a newly auto-detected [candidate] should replace an [existing] record
     * stored for the same wake date. User-edited records are NEVER overwritten.
     */
    fun shouldReplaceExisting(existing: SleepRecord?, candidate: SleepRecord): Boolean {
        if (existing == null) return true
        if (existing.isUserEdited) return false
        return candidate.durationMinutes >= existing.durationMinutes
    }

    private fun selectPendingAlarm(
        existingAlarmMs: Long?,
        reportedAlarmMs: Long?,
        nowEpochMs: Long,
        bedtimeAnchorEpochMs: Long? = null
    ): Long? {
        val afterBedtime = bedtimeAnchorEpochMs == null ||
            (existingAlarmMs != null && existingAlarmMs >= bedtimeAnchorEpochMs + MIN_ALARM_AFTER_BEDTIME_MS)
        val keepRecentlyPassedExisting = existingAlarmMs != null &&
            existingAlarmMs <= nowEpochMs &&
            (nowEpochMs - existingAlarmMs) <= MAX_SLEEP_DURATION_MS &&
            afterBedtime

        if (keepRecentlyPassedExisting) {
            return existingAlarmMs
        }
        return reportedAlarmMs?.takeIf { it > 0L } ?: existingAlarmMs?.takeIf {
            it > nowEpochMs - MAX_SLEEP_DURATION_MS && afterBedtime
        }
    }

    private fun classifyWakeSource(
        bedtimeEpochMs: Long,
        wakeEpochMs: Long,
        alarmEpochMs: Long?,
        rebootedDuringSleep: Boolean
    ): Triple<SleepDetectionSource, SleepConfidence, Long?> {
        if (rebootedDuringSleep) {
            val validAlarm = alarmEpochMs?.takeIf {
                it >= bedtimeEpochMs + MIN_ALARM_AFTER_BEDTIME_MS && it <= wakeEpochMs + ALARM_EARLY_WAKE_TOLERANCE_MS
            }
            return Triple(SleepDetectionSource.POST_REBOOT_ESTIMATE, SleepConfidence.LOW, validAlarm)
        }

        if (alarmEpochMs != null && alarmEpochMs >= bedtimeEpochMs + MIN_ALARM_AFTER_BEDTIME_MS) {
            val deltaAfterAlarm = wakeEpochMs - alarmEpochMs
            if (deltaAfterAlarm in -ALARM_EARLY_WAKE_TOLERANCE_MS..ALARM_ON_TIME_GRACE_MS) {
                return Triple(SleepDetectionSource.ALARM_AND_INTERACTION, SleepConfidence.HIGH, alarmEpochMs)
            }
            if (deltaAfterAlarm > ALARM_ON_TIME_GRACE_MS) {
                return Triple(SleepDetectionSource.MISSED_ALARM_FALLBACK, SleepConfidence.MEDIUM, alarmEpochMs)
            }
        }

        return Triple(SleepDetectionSource.SCREEN_INACTIVITY_FALLBACK, SleepConfidence.MEDIUM, null)
    }
}
