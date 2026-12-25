package com.example.data.sleep

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Lifecycle phase of the daily automatic sleep tracking cycle.
 *
 * Cycle rule (default start 22:00 / 10:00 PM, default confirmation 03:00 AM):
 * - [WAITING_FOR_START]: before the configured start time; sleep tracking is inactive.
 * - [ACTIVE_NO_LOCK]: at or after start time; monitoring for a genuine OS lock event.
 * - [ACTIVE_LOCKED]: phone is locked/screen-off with a potential sleep start timestamp.
 *   Remains unconfirmed until the configured Minimum Sleep Confirmation Time is reached;
 *   confirming never replaces [SleepTrackerState.lastLockEpochMs].
 * - [COMPLETED_FOR_CYCLE]: first unlock after confirmation ended this night's sleep session;
 *   remains deactivated for the rest of the day until the next configured start time arrives.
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
    val confirmationEpochMs: Long,
    val nextCycleStartEpochMs: Long
)

/**
 * Persisted lightweight state used by [SleepDetectionEngine] to survive process kills
 * and device reboots. Tracks genuine OS lock/unlock events only.
 */
data class SleepTrackerState(
    val trackingStartMins: Int = SleepDetectionEngine.DEFAULT_SLEEP_TRACKING_START_MINS,
    val confirmationMins: Int = SleepDetectionEngine.DEFAULT_SLEEP_CONFIRM_MINS,
    val phase: SleepTrackingPhase = SleepTrackingPhase.WAITING_FOR_START,
    val activeCycleKey: String? = null,
    val lastCompletedCycleKey: String? = null,
    val lastLockEpochMs: Long? = null,
    val isConfirmedForCycle: Boolean = false,
    val lastUnlockEpochMs: Long? = null,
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
    val confirmationMins: Int = SleepDetectionEngine.DEFAULT_SLEEP_CONFIRM_MINS,
    val phase: SleepTrackingPhase,
    val isConfirmedForCycle: Boolean = false,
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
 * phone lock/screen-off and unlock timestamps inside a configurable daily cycle:
 *
 * 1. Tracking only activates at [SleepTrackerState.trackingStartMins] (default 22:00).
 *    Locks before this time NEVER start sleep tracking.
 * 2. The last genuine lock event while tracking is recorded as potential sleep start
 *    ([SleepTrackerState.lastLockEpochMs]). Duplicate lock events without an intervening
 *    unlock (e.g. notification screen wake timeouts) preserve the original bedtime.
 * 3. Unlocking before [SleepTrackerState.confirmationMins] (default 03:00 AM) clears the
 *    potential sleep start without creating a sleep record and keeps monitoring active.
 * 4. Once [SleepTrackerState.confirmationMins] is reached while still locked, sleep is
 *    confirmed while preserving [SleepTrackerState.lastLockEpochMs] as bedtime.
 * 5. The first unlock after confirmation emits the [SleepRecord] and deactivates tracking
 *    until the next day's [SleepTrackerState.trackingStartMins].
 *
 * Opening or closing the app NEVER creates or modifies lock/unlock timestamps.
 */
object SleepDetectionEngine {
    const val DEFAULT_SLEEP_TRACKING_START_MINS = 22 * 60 // 22:00 (10:00 PM)
    const val DEFAULT_SLEEP_CONFIRM_MINS = 3 * 60 // 03:00 (3:00 AM)
    const val MIN_POST_CONFIRM_SLEEP_MS = 2L * 60L * 60L * 1000L // 2h guard for locks placed after confirm time
    const val MAX_SLEEP_DURATION_MS = 16L * 60L * 60L * 1000L // 16 hours
    const val LOCK_ACCEPTANCE_WINDOW_MS = 14L * 60L * 60L * 1000L // 14 hours from cycle start (e.g., 22:00–12:00)
    const val ALARM_EARLY_WAKE_TOLERANCE_MS = 15L * 60L * 1000L // 15 mins before alarm
    const val ALARM_ON_TIME_GRACE_MS = 45L * 60L * 1000L // 45 mins after alarm
    const val MIN_ALARM_AFTER_BEDTIME_MS = 60L * 60L * 1000L // 1 hour after bedtime

    fun normalizeStartMins(mins: Int): Int = ((mins % 1440) + 1440) % 1440

    /**
     * Resolves the tracking cycle containing [epochMs] in [zoneId], including the first
     * occurrence of [confirmMins] strictly after `cycleStartEpochMs`.
     *
     * Example (startMins = 22:00, confirmMins = 03:00):
     * - Dec 22 21:59 -> cycleKey "2026-12-21", confirm Dec 22 03:00, nextStart Dec 22 22:00
     * - Dec 22 22:00 -> cycleKey "2026-12-22", confirm Dec 23 03:00, nextStart Dec 23 22:00
     * - Dec 23 02:00 -> cycleKey "2026-12-22", confirm Dec 23 03:00, nextStart Dec 23 22:00
     * - Dec 23 07:00 -> cycleKey "2026-12-22", confirm Dec 23 03:00, nextStart Dec 23 22:00
     */
    fun cycleWindowForInstant(
        epochMs: Long,
        startMins: Int,
        confirmMins: Int = DEFAULT_SLEEP_CONFIRM_MINS,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): SleepCycleWindow {
        val normStart = normalizeStartMins(startMins)
        val normConfirm = normalizeStartMins(confirmMins)
        val startTime = LocalTime.of(normStart / 60, normStart % 60)
        val confirmTime = LocalTime.of(normConfirm / 60, normConfirm % 60)
        val zdt = Instant.ofEpochMilli(epochMs).atZone(zoneId)
        val todayStart = ZonedDateTime.of(zdt.toLocalDate(), startTime, zoneId)
        val startZdt = if (!zdt.isBefore(todayStart)) {
            todayStart
        } else {
            ZonedDateTime.of(zdt.toLocalDate().minusDays(1), startTime, zoneId)
        }
        val nextStartZdt = ZonedDateTime.of(startZdt.toLocalDate().plusDays(1), startTime, zoneId)

        val sameDayConfirm = ZonedDateTime.of(startZdt.toLocalDate(), confirmTime, zoneId)
        val confirmZdt = if (sameDayConfirm.isAfter(startZdt)) {
            sameDayConfirm
        } else {
            ZonedDateTime.of(startZdt.toLocalDate().plusDays(1), confirmTime, zoneId)
        }
        val startMs = startZdt.toInstant().toEpochMilli()
        val nextStartMs = nextStartZdt.toInstant().toEpochMilli()
        val confirmMs = confirmZdt.toInstant().toEpochMilli().coerceIn(startMs, nextStartMs)
        return SleepCycleWindow(
            cycleKey = startZdt.toLocalDate().toString(),
            cycleStartEpochMs = startMs,
            confirmationEpochMs = confirmMs,
            nextCycleStartEpochMs = nextStartMs
        )
    }

    /**
     * Advances or reactivates the tracking cycle at [nowEpochMs] when a new configured start time
     * arrives, updates [SleepTrackerState.isConfirmedForCycle] once confirmation time passes,
     * and NEVER re-opens a cycle already completed by an unlock.
     */
    fun advanceCycleIfNeeded(
        state: SleepTrackerState,
        nowEpochMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): SleepTrackerState {
        val startMins = normalizeStartMins(state.trackingStartMins)
        val confirmMins = normalizeStartMins(state.confirmationMins)
        val window = cycleWindowForInstant(nowEpochMs, startMins, confirmMins, zoneId)
        val base = state.copy(
            trackingStartMins = startMins,
            confirmationMins = confirmMins,
            lastZoneId = zoneId.id
        )

        // Already completed for this cycle -> remain deactivated until next start time arrives.
        if (base.lastCompletedCycleKey == window.cycleKey) {
            return base.copy(
                phase = SleepTrackingPhase.COMPLETED_FOR_CYCLE,
                activeCycleKey = window.cycleKey,
                lastLockEpochMs = null,
                isConfirmedForCycle = false
            )
        }

        // Preserve an active in-progress lock (never altering bedtime) while checking confirmation.
        if (base.phase == SleepTrackingPhase.ACTIVE_LOCKED && base.lastLockEpochMs != null) {
            val ageMs = nowEpochMs - base.lastLockEpochMs
            if (ageMs in 0L..MAX_SLEEP_DURATION_MS) {
                val lockWindow = cycleWindowForInstant(base.lastLockEpochMs, startMins, confirmMins, zoneId)
                val confirmedNow = base.lastLockEpochMs < lockWindow.confirmationEpochMs &&
                    nowEpochMs >= lockWindow.confirmationEpochMs
                return base.copy(
                    activeCycleKey = lockWindow.cycleKey,
                    isConfirmedForCycle = base.isConfirmedForCycle || confirmedNow
                )
            }
        }

        val insideLockWindow = nowEpochMs in window.cycleStartEpochMs..(window.cycleStartEpochMs + LOCK_ACCEPTANCE_WINDOW_MS)
        if (base.activeCycleKey == window.cycleKey &&
            (base.phase == SleepTrackingPhase.ACTIVE_NO_LOCK || base.phase == SleepTrackingPhase.WAITING_FOR_START)
        ) {
            return base.copy(
                phase = if (insideLockWindow) SleepTrackingPhase.ACTIVE_NO_LOCK else SleepTrackingPhase.WAITING_FOR_START,
                isConfirmedForCycle = false
            )
        }

        // Entering a brand-new cycle: start clean with NO pre-window lock promotion.
        return base.copy(
            phase = if (insideLockWindow) SleepTrackingPhase.ACTIVE_NO_LOCK else SleepTrackingPhase.WAITING_FOR_START,
            activeCycleKey = window.cycleKey,
            lastLockEpochMs = null,
            isConfirmedForCycle = false,
            rebootedDuringSleep = false
        )
    }

    fun onTrackingStartTimeChanged(
        state: SleepTrackerState,
        newStartMins: Int,
        nowEpochMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): SleepTrackerState = onTrackingSettingsChanged(
        state = state,
        newStartMins = newStartMins,
        newConfirmMins = state.confirmationMins,
        nowEpochMs = nowEpochMs,
        zoneId = zoneId
    )

    fun onConfirmationTimeChanged(
        state: SleepTrackerState,
        newConfirmMins: Int,
        nowEpochMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): SleepTrackerState = onTrackingSettingsChanged(
        state = state,
        newStartMins = state.trackingStartMins,
        newConfirmMins = newConfirmMins,
        nowEpochMs = nowEpochMs,
        zoneId = zoneId
    )

    fun onTrackingSettingsChanged(
        state: SleepTrackerState,
        newStartMins: Int,
        newConfirmMins: Int,
        nowEpochMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): SleepTrackerState {
        val normStart = normalizeStartMins(newStartMins)
        val normConfirm = normalizeStartMins(newConfirmMins)
        val recomputeConfirmed = if (state.phase == SleepTrackingPhase.ACTIVE_LOCKED && state.lastLockEpochMs != null) {
            val lockWindow = cycleWindowForInstant(state.lastLockEpochMs, normStart, normConfirm, zoneId)
            state.lastLockEpochMs < lockWindow.confirmationEpochMs && nowEpochMs >= lockWindow.confirmationEpochMs
        } else {
            false
        }
        val updated = state.copy(
            trackingStartMins = normStart,
            confirmationMins = normConfirm,
            isConfirmedForCycle = recomputeConfirmed
        )
        return advanceCycleIfNeeded(updated, nowEpochMs, zoneId)
    }

    /**
     * Evaluates whether the Minimum Sleep Confirmation Time has arrived for an active lock,
     * setting [SleepTrackerState.isConfirmedForCycle] without altering bedtime.
     */
    fun onConfirmationTimeReached(
        state: SleepTrackerState,
        nowEpochMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): SleepTrackerState = advanceCycleIfNeeded(state, nowEpochMs, zoneId)

    /**
     * Handles a genuine OS phone lock / screen-off event (`KEYGUARD_SHOWN` or `ACTION_SCREEN_OFF`).
     *
     * Rules:
     * - Locks before [trackingStartMins] or after the cycle is already completed are ignored.
     * - If already in [SleepTrackingPhase.ACTIVE_LOCKED] without an intervening unlock, the
     *   original [lastLockEpochMs] is preserved so notification wake timeouts never shift bedtime.
     */
    fun onPhoneLocked(
        state: SleepTrackerState,
        lockEpochMs: Long,
        reportedAlarmEpochMs: Long? = state.pendingAlarmEpochMs,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): SleepTrackerState {
        val advanced = advanceCycleIfNeeded(state, lockEpochMs, zoneId)
        val window = cycleWindowForInstant(lockEpochMs, advanced.trackingStartMins, advanced.confirmationMins, zoneId)
        val nextAlarm = selectPendingAlarm(
            existingAlarmMs = advanced.pendingAlarmEpochMs,
            reportedAlarmMs = reportedAlarmEpochMs,
            nowEpochMs = lockEpochMs,
            bedtimeAnchorEpochMs = lockEpochMs
        )
        val processedTs = maxOf(advanced.lastProcessedEventEpochMs, lockEpochMs)

        // Completed for the day or before tracking starts -> strictly ignore.
        if (advanced.phase == SleepTrackingPhase.COMPLETED_FOR_CYCLE ||
            advanced.phase == SleepTrackingPhase.WAITING_FOR_START
        ) {
            return advanced.copy(
                pendingAlarmEpochMs = nextAlarm,
                lastProcessedEventEpochMs = processedTs
            )
        }

        // Already locked with no intervening unlock -> keep the original lock timestamp!
        if (advanced.phase == SleepTrackingPhase.ACTIVE_LOCKED && advanced.lastLockEpochMs != null) {
            return advanced.copy(
                pendingAlarmEpochMs = nextAlarm,
                lastProcessedEventEpochMs = processedTs
            )
        }

        val insideLockWindow = lockEpochMs in window.cycleStartEpochMs..(window.cycleStartEpochMs + LOCK_ACCEPTANCE_WINDOW_MS)
        if (!insideLockWindow) {
            return advanced.copy(
                phase = SleepTrackingPhase.WAITING_FOR_START,
                lastLockEpochMs = null,
                isConfirmedForCycle = false,
                pendingAlarmEpochMs = nextAlarm,
                lastProcessedEventEpochMs = processedTs
            )
        }

        return advanced.copy(
            phase = SleepTrackingPhase.ACTIVE_LOCKED,
            activeCycleKey = window.cycleKey,
            lastLockEpochMs = lockEpochMs,
            isConfirmedForCycle = false,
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
        val unlockWindow = cycleWindowForInstant(unlockEpochMs, advanced.trackingStartMins, advanced.confirmationMins, zoneId)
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
            val lockWindow = cycleWindowForInstant(lockMs, advanced.trackingStartMins, advanced.confirmationMins, zoneId)

            if (gapMs > MAX_SLEEP_DURATION_MS) {
                // Stale lock (>16h, e.g., phone powered off for a day): discard without bogus sleep record.
                val insideLockWindow = unlockEpochMs in unlockWindow.cycleStartEpochMs..(unlockWindow.cycleStartEpochMs + LOCK_ACCEPTANCE_WINDOW_MS)
                return SleepDetectionResult(
                    state = advanced.copy(
                        phase = if (insideLockWindow) SleepTrackingPhase.ACTIVE_NO_LOCK else SleepTrackingPhase.COMPLETED_FOR_CYCLE,
                        activeCycleKey = unlockWindow.cycleKey,
                        lastLockEpochMs = null,
                        isConfirmedForCycle = false,
                        lastUnlockEpochMs = unlockEpochMs,
                        pendingAlarmEpochMs = effectiveAlarmMs,
                        rebootedDuringSleep = false,
                        lastProcessedEventEpochMs = processedTs
                    ),
                    detectedRecord = null
                )
            }

            val crossedConfirmation = lockMs < lockWindow.confirmationEpochMs &&
                unlockEpochMs >= lockWindow.confirmationEpochMs
            val postConfirmQualifies = lockMs >= lockWindow.confirmationEpochMs &&
                gapMs >= MIN_POST_CONFIRM_SLEEP_MS

            if (crossedConfirmation || postConfirmQualifies) {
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

                // Sleep start ALWAYS remains the original lock timestamp (never confirmationEpochMs).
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

                // End this sleep session and stop tracking for the rest of the day until next start time.
                return SleepDetectionResult(
                    state = advanced.copy(
                        phase = SleepTrackingPhase.COMPLETED_FOR_CYCLE,
                        activeCycleKey = lockWindow.cycleKey,
                        lastCompletedCycleKey = lockWindow.cycleKey,
                        lastLockEpochMs = null,
                        isConfirmedForCycle = false,
                        lastUnlockEpochMs = unlockEpochMs,
                        pendingAlarmEpochMs = remainingAlarm,
                        rebootedDuringSleep = false,
                        lastProcessedWakeDateKey = wakeDateKey,
                        lastProcessedEventEpochMs = processedTs
                    ),
                    detectedRecord = record
                )
            }

            // Unlocked before Minimum Sleep Confirmation Time (Scenario A / Scenario C) or brief
            // post-confirmation check: discard potential lock, emit NO record, keep tracking active!
            val insideLockWindow = unlockEpochMs in unlockWindow.cycleStartEpochMs..(unlockWindow.cycleStartEpochMs + LOCK_ACCEPTANCE_WINDOW_MS)
            return SleepDetectionResult(
                state = advanced.copy(
                    phase = if (insideLockWindow) SleepTrackingPhase.ACTIVE_NO_LOCK else SleepTrackingPhase.WAITING_FOR_START,
                    activeCycleKey = unlockWindow.cycleKey,
                    lastLockEpochMs = null,
                    isConfirmedForCycle = false,
                    lastUnlockEpochMs = unlockEpochMs,
                    pendingAlarmEpochMs = effectiveAlarmMs,
                    rebootedDuringSleep = false,
                    lastProcessedEventEpochMs = processedTs
                ),
                detectedRecord = null
            )
        }

        // Unlock outside an active locked session: never emit a record.
        return SleepDetectionResult(
            state = advanced.copy(
                lastUnlockEpochMs = unlockEpochMs,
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
            confirmationMins = normalizeStartMins(state.confirmationMins),
            phase = state.phase,
            isConfirmedForCycle = state.isConfirmedForCycle,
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
