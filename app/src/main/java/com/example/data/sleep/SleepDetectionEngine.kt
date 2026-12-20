package com.example.data.sleep

import java.time.Instant
import java.time.ZoneId

/**
 * Persisted lightweight state used by [SleepDetectionEngine] to survive process restarts
 * and device reboots without requiring a foreground service or manual schedule input.
 */
data class SleepTrackerState(
    val lastScreenOffEpochMs: Long? = null,
    val lastUserInteractionEpochMs: Long? = null,
    val pendingAlarmEpochMs: Long? = null,
    val rebootedDuringSleep: Boolean = false,
    val lastBootEpochMs: Long? = null,
    val lastProcessedWakeDateKey: String? = null
) {
    val bedtimeAnchorEpochMs: Long?
        get() = when {
            lastScreenOffEpochMs != null && lastUserInteractionEpochMs != null ->
                maxOf(lastScreenOffEpochMs, lastUserInteractionEpochMs)
            else -> lastScreenOffEpochMs ?: lastUserInteractionEpochMs
        }
}

data class SleepDetectionResult(
    val state: SleepTrackerState,
    val detectedRecord: SleepRecord? = null
)

/**
 * Pure, deterministic state machine that infers sleep sessions from screen-off timestamps,
 * user interaction events, system wake-up alarms (`AlarmManager.nextAlarmClock`), and
 * device reboot events.
 */
object SleepDetectionEngine {
    const val MIN_SLEEP_DURATION_MS = 3L * 60L * 60L * 1000L // 3 hours
    const val MAX_SLEEP_DURATION_MS = 16L * 60L * 60L * 1000L // 16 hours
    const val ALARM_EARLY_WAKE_TOLERANCE_MS = 15L * 60L * 1000L // 15 mins before alarm
    const val ALARM_ON_TIME_GRACE_MS = 45L * 60L * 1000L // 45 mins after alarm
    const val MIN_ALARM_AFTER_BEDTIME_MS = 60L * 60L * 1000L // 1 hour after bedtime
    const val LONG_SLEEP_ANY_TIME_MS = 5L * 60L * 60L * 1000L // 5 hours

    fun onScreenOff(
        state: SleepTrackerState,
        eventEpochMs: Long,
        currentNextAlarmEpochMs: Long? = state.pendingAlarmEpochMs
    ): SleepTrackerState {
        return state.copy(
            lastScreenOffEpochMs = eventEpochMs,
            pendingAlarmEpochMs = selectPendingAlarm(
                existingAlarmMs = state.pendingAlarmEpochMs,
                reportedAlarmMs = currentNextAlarmEpochMs,
                nowEpochMs = eventEpochMs
            )
        )
    }

    fun onNextAlarmChanged(
        state: SleepTrackerState,
        reportedAlarmEpochMs: Long?,
        nowEpochMs: Long
    ): SleepTrackerState {
        // Changing an alarm never finalizes a sleep record prematurely.
        // If the user explicitly updates or clears their next alarm, honor the new target.
        val nextAlarm = reportedAlarmEpochMs?.takeIf { it > nowEpochMs - ALARM_ON_TIME_GRACE_MS }
        return state.copy(pendingAlarmEpochMs = nextAlarm)
    }

    fun onBootCompleted(
        state: SleepTrackerState,
        bootEpochMs: Long,
        reportedAlarmEpochMs: Long?
    ): SleepTrackerState {
        val hasOngoingSleepCandidate = state.bedtimeAnchorEpochMs?.let { anchor ->
            bootEpochMs > anchor
        } == true
        return state.copy(
            pendingAlarmEpochMs = selectPendingAlarm(
                existingAlarmMs = state.pendingAlarmEpochMs,
                reportedAlarmMs = reportedAlarmEpochMs,
                nowEpochMs = bootEpochMs
            ),
            rebootedDuringSleep = hasOngoingSleepCandidate,
            lastBootEpochMs = bootEpochMs
        )
    }

    fun onUserInteractionOrUnlock(
        state: SleepTrackerState,
        wakeEpochMs: Long,
        reportedAlarmEpochMs: Long? = null,
        zoneId: ZoneId = ZoneId.systemDefault(),
        isPassiveScreenOnOnly: Boolean = false
    ): SleepDetectionResult {
        val effectiveAlarmMs = selectPendingAlarm(
            existingAlarmMs = state.pendingAlarmEpochMs,
            reportedAlarmMs = reportedAlarmEpochMs,
            nowEpochMs = wakeEpochMs
        )

        val anchorMs = state.bedtimeAnchorEpochMs
        if (anchorMs != null && wakeEpochMs > anchorMs) {
            val gapMs = wakeEpochMs - anchorMs
            val isQualifyingDuration = gapMs in MIN_SLEEP_DURATION_MS..MAX_SLEEP_DURATION_MS
            val isOvernightWindow = isLikelySleepWindow(
                bedtimeEpochMs = anchorMs,
                wakeEpochMs = wakeEpochMs,
                gapMs = gapMs,
                zoneId = zoneId
            )

            if (isQualifyingDuration && isOvernightWindow && !isPassiveScreenOnOnly) {
                val (source, confidence, usedAlarmMs) = classifyWakeSource(
                    bedtimeEpochMs = anchorMs,
                    wakeEpochMs = wakeEpochMs,
                    alarmEpochMs = effectiveAlarmMs,
                    rebootedDuringSleep = state.rebootedDuringSleep
                )
                val wakeDateKey = Instant.ofEpochMilli(wakeEpochMs)
                    .atZone(zoneId)
                    .toLocalDate()
                    .toString()

                val record = SleepRecord(
                    id = SleepRecord.deterministicIdForDate(wakeDateKey),
                    dateKey = wakeDateKey,
                    bedtimeEpochMs = anchorMs,
                    wakeEpochMs = wakeEpochMs,
                    durationMinutes = SleepRecord.computeSleepDurationMinutes(anchorMs, wakeEpochMs),
                    source = source,
                    confidence = confidence,
                    detectedAlarmEpochMs = usedAlarmMs,
                    isUserEdited = false,
                    updatedAtEpochMs = wakeEpochMs
                )

                // Consume the pending sleep anchor & alarm if it was already used for this wake
                val remainingAlarm = if (usedAlarmMs != null && wakeEpochMs >= usedAlarmMs - ALARM_EARLY_WAKE_TOLERANCE_MS) {
                    reportedAlarmEpochMs?.takeIf { it > wakeEpochMs }
                } else {
                    effectiveAlarmMs?.takeIf { it > wakeEpochMs }
                }

                return SleepDetectionResult(
                    state = state.copy(
                        lastScreenOffEpochMs = null,
                        lastUserInteractionEpochMs = wakeEpochMs,
                        pendingAlarmEpochMs = remainingAlarm,
                        rebootedDuringSleep = false,
                        lastProcessedWakeDateKey = wakeDateKey
                    ),
                    detectedRecord = record
                )
            }
        }

        // Not a qualifying wake yet (e.g., short glance, brief screen-on, or daytime tap).
        // Update interaction timestamp only when user actually interacted/unlocked.
        val nextState = if (isPassiveScreenOnOnly) {
            state.copy(pendingAlarmEpochMs = effectiveAlarmMs)
        } else {
            state.copy(
                lastUserInteractionEpochMs = wakeEpochMs,
                lastScreenOffEpochMs = if (anchorMs != null && wakeEpochMs - anchorMs > MAX_SLEEP_DURATION_MS) {
                    null
                } else {
                    state.lastScreenOffEpochMs
                },
                pendingAlarmEpochMs = effectiveAlarmMs,
                rebootedDuringSleep = if (anchorMs != null && wakeEpochMs - anchorMs > MAX_SLEEP_DURATION_MS) {
                    false
                } else {
                    state.rebootedDuringSleep
                }
            )
        }
        return SleepDetectionResult(state = nextState, detectedRecord = null)
    }

    /**
     * Checks whether a newly auto-detected [candidate] should replace an [existing] record
     * stored for the same wake date. User-edited records are NEVER overwritten.
     */
    fun shouldReplaceExisting(existing: SleepRecord?, candidate: SleepRecord): Boolean {
        if (existing == null) return true
        if (existing.isUserEdited) return false
        // Avoid replacing a full night's record with a shorter duplicate session on the same day
        return candidate.durationMinutes >= existing.durationMinutes
    }

    private fun selectPendingAlarm(
        existingAlarmMs: Long?,
        reportedAlarmMs: Long?,
        nowEpochMs: Long
    ): Long? {
        // Keep an existing alarm that already rang recently (within this sleep session)
        // when AlarmManager immediately advances `nextAlarmClock` to tomorrow's alarm!
        val keepRecentlyPassedExisting = existingAlarmMs != null &&
            existingAlarmMs <= nowEpochMs &&
            (nowEpochMs - existingAlarmMs) <= MAX_SLEEP_DURATION_MS

        if (keepRecentlyPassedExisting) {
            return existingAlarmMs
        }
        return reportedAlarmMs?.takeIf { it > 0L } ?: existingAlarmMs?.takeIf { it > nowEpochMs - MAX_SLEEP_DURATION_MS }
    }

    private fun isLikelySleepWindow(
        bedtimeEpochMs: Long,
        wakeEpochMs: Long,
        gapMs: Long,
        zoneId: ZoneId
    ): Boolean {
        if (gapMs >= LONG_SLEEP_ANY_TIME_MS) return true
        val bedHour = Instant.ofEpochMilli(bedtimeEpochMs).atZone(zoneId).hour
        val wakeHour = Instant.ofEpochMilli(wakeEpochMs).atZone(zoneId).hour
        val bedAtNight = bedHour >= 18 || bedHour < 6
        val wakeInMorning = wakeHour in 4..13
        return bedAtNight || wakeInMorning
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
