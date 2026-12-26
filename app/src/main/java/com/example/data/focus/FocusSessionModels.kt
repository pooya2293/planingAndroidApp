package com.example.data.focus

import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.content.Context

/**
 * Lifecycle state for a persisted Focus Mode session.
 */
enum class FocusSessionStatus {
    NOT_STARTED,
    RUNNING,
    PAUSED,
    COMPLETED,
    CANCELLED;

    companion object {
        fun fromKey(raw: String?): FocusSessionStatus =
            entries.firstOrNull { it.name == raw } ?: NOT_STARTED
    }
}

/**
 * Type of chronological segment inside a Focus Mode session.
 */
enum class FocusIntervalKind {
    FOCUS,
    PAUSE;

    companion object {
        fun fromKey(raw: String?): FocusIntervalKind =
            entries.firstOrNull { it.name == raw } ?: FOCUS
    }
}

/**
 * Persisted chronological interval (either active focus or paused gap).
 * An open (currently ongoing) interval has [endWallMs] == null.
 */
data class FocusInterval(
    val id: String,
    val sessionId: String,
    val blockId: String,
    val kind: FocusIntervalKind,
    val startWallMs: Long,
    val endWallMs: Long? = null,
    val startElapsedRealtimeMs: Long? = null,
    val endElapsedRealtimeMs: Long? = null,
    val sequenceOrder: Int = 0
) {
    val isOpen: Boolean get() = endWallMs == null
}

/**
 * Persisted Focus Mode session tracking actual active focus time separately
 * from paused duration and elapsed wall-clock time.
 */
data class FocusSession(
    val sessionId: String,
    val blockId: String,
    val dateKey: String,
    val status: FocusSessionStatus = FocusSessionStatus.NOT_STARTED,
    val plannedDurationMs: Long,
    /**
     * Pre-existing elapsed focus credit applied when a regular scheduled activity
     * is opened after its scheduled start time (0 for live-start Play / manual sessions).
     */
    val initialFocusMs: Long = 0L,
    /**
     * Accumulated active focus time from all CLOSED focus intervals (excluding initialFocusMs and pauses).
     */
    val accumulatedFocusMs: Long = 0L,
    /**
     * Accumulated paused time from all CLOSED pause intervals.
     */
    val totalPausedMs: Long = 0L,
    /**
     * First wall-clock timestamp when the session started. Never overwritten on resume.
     */
    val firstStartWallMs: Long? = null,
    /**
     * Final wall-clock timestamp when the session completed or was cancelled.
     */
    val endWallMs: Long? = null,
    /**
     * Wall-clock start of the currently open FOCUS or PAUSE segment.
     */
    val activeSegmentStartWallMs: Long? = null,
    /**
     * Monotonic [SystemClock.elapsedRealtime] anchor for the currently open segment,
     * used to keep elapsed durations immune to wall-clock adjustments.
     */
    val activeSegmentStartElapsedRealtimeMs: Long? = null,
    /**
     * Device boot count captured when [activeSegmentStartElapsedRealtimeMs] was recorded,
     * so post-reboot recovery falls back cleanly to wall-clock timestamps.
     */
    val activeSegmentBootCount: Int? = null,
    val lastUpdatedWallMs: Long = 0L,
    val intervals: List<FocusInterval> = emptyList()
) {
    val isRunning: Boolean get() = status == FocusSessionStatus.RUNNING
    val isPaused: Boolean get() = status == FocusSessionStatus.PAUSED
    val isCompleted: Boolean get() = status == FocusSessionStatus.COMPLETED
    val isTerminal: Boolean get() = status == FocusSessionStatus.COMPLETED || status == FocusSessionStatus.CANCELLED
}

/**
 * Normalized visual segment for the Focus Mode timeline bar.
 */
data class FocusTimelineSegment(
    val kind: FocusIntervalKind,
    val startWallMs: Long,
    val endWallMs: Long,
    val durationMs: Long,
    val isOngoing: Boolean,
    val fractionStart: Float,
    val fractionEnd: Float
)

/**
 * Derived timing metrics computed from a [FocusSession] at a specific instant.
 */
data class FocusSessionMetrics(
    val status: FocusSessionStatus,
    val plannedDurationMs: Long,
    /** Total focus time actively spent since session start (excluding pauses and initialFocusMs). */
    val trackedActiveFocusMs: Long,
    /** Total credited progress toward planned duration (initialFocusMs + trackedActiveFocusMs), clamped to planned. */
    val effectiveFocusMs: Long,
    /** Remaining planned focus time until completion (always >= 0). */
    val remainingFocusMs: Long,
    /** Total paused time including any currently active pause interval. */
    val totalPausedMs: Long,
    /** Elapsed wall-clock time from firstStartWallMs to now (or endWallMs when completed), including pauses. */
    val elapsedWallMs: Long,
    val firstStartWallMs: Long?,
    /** Final completion timestamp when terminal, or projected completion timestamp while active. */
    val displayEndWallMs: Long?,
    val progressFraction: Float,
    val remainingFraction: Float,
    val percentInt: Int,
    val isTargetReached: Boolean,
    val timelineSegments: List<FocusTimelineSegment>,
    val timelineStartWallMs: Long,
    val timelineEndWallMs: Long
) {
    val totalSeconds: Int get() = (plannedDurationMs / 1000L).toInt().coerceAtLeast(0)
    val elapsedSeconds: Int get() = (effectiveFocusMs / 1000L).toInt().coerceIn(0, totalSeconds)
    val remainingSeconds: Int get() = (totalSeconds - elapsedSeconds).coerceAtLeast(0)
    val pausedSeconds: Int get() = (totalPausedMs / 1000L).toInt().coerceAtLeast(0)
    val wallElapsedSeconds: Int get() = (elapsedWallMs / 1000L).toInt().coerceAtLeast(0)
}

/**
 * Clock abstraction combining wall-clock time (for display & persistence) and
 * monotonic elapsed time (for clock-change-resistant duration measurement).
 */
interface FocusTimeClock {
    fun wallTimeMs(): Long
    fun elapsedRealtimeMs(): Long
    fun bootCount(): Int? = null
}

class SystemFocusTimeClock(private val context: Context? = null) : FocusTimeClock {
    override fun wallTimeMs(): Long = System.currentTimeMillis()
    override fun elapsedRealtimeMs(): Long = SystemClock.elapsedRealtime()
    override fun bootCount(): Int? {
        val ctx = context?.applicationContext ?: return null
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            runCatching {
                Settings.Global.getInt(ctx.contentResolver, Settings.Global.BOOT_COUNT)
            }.getOrNull()
        } else {
            null
        }
    }
}

/**
 * Pure, deterministic time-accounting engine for Focus Mode sessions.
 * Uses monotonic deltas when on the same boot cycle, and gracefully falls back
 * to non-negative wall-clock deltas after process restarts across a device reboot.
 */
object FocusSessionEngine {

    /**
     * Measures elapsed duration for a segment safely across wall-clock jumps and device reboots.
     */
    fun computeSafeSegmentDeltaMs(
        startWallMs: Long?,
        startElapsedRealtimeMs: Long?,
        startBootCount: Int?,
        nowWallMs: Long,
        nowElapsedRealtimeMs: Long?,
        currentBootCount: Int?
    ): Long {
        val canUseMonotonic = startElapsedRealtimeMs != null &&
            nowElapsedRealtimeMs != null &&
            nowElapsedRealtimeMs >= startElapsedRealtimeMs &&
            (startBootCount == null || currentBootCount == null || startBootCount == currentBootCount)

        return if (canUseMonotonic) {
            (nowElapsedRealtimeMs - startElapsedRealtimeMs).coerceAtLeast(0L)
        } else if (startWallMs != null) {
            (nowWallMs - startWallMs).coerceAtLeast(0L)
        } else {
            0L
        }
    }

    /**
     * Computes exact focus time, paused time, wall-clock duration, remaining countdown,
     * and chronological timeline segments for [session] at the provided clock reading.
     */
    fun computeMetrics(
        session: FocusSession,
        nowWallMs: Long,
        nowElapsedRealtimeMs: Long? = null,
        currentBootCount: Int? = null
    ): FocusSessionMetrics {
        val plannedMs = session.plannedDurationMs.coerceAtLeast(0L)
        val initialMs = session.initialFocusMs.coerceIn(0L, plannedMs)
        val closedFocusMs = session.accumulatedFocusMs.coerceAtLeast(0L)
        val closedPauseMs = session.totalPausedMs.coerceAtLeast(0L)

        val openSegmentDeltaMs = when (session.status) {
            FocusSessionStatus.RUNNING, FocusSessionStatus.PAUSED -> computeSafeSegmentDeltaMs(
                startWallMs = session.activeSegmentStartWallMs,
                startElapsedRealtimeMs = session.activeSegmentStartElapsedRealtimeMs,
                startBootCount = session.activeSegmentBootCount,
                nowWallMs = nowWallMs,
                nowElapsedRealtimeMs = nowElapsedRealtimeMs,
                currentBootCount = currentBootCount
            )
            else -> 0L
        }

        val trackedActiveMs = if (session.status == FocusSessionStatus.RUNNING) {
            closedFocusMs + openSegmentDeltaMs
        } else {
            closedFocusMs
        }

        val totalPausedMs = if (session.status == FocusSessionStatus.PAUSED) {
            closedPauseMs + openSegmentDeltaMs
        } else {
            closedPauseMs
        }

        val effectiveFocusMs = (initialMs + trackedActiveMs).coerceIn(0L, plannedMs)
        val remainingFocusMs = (plannedMs - effectiveFocusMs).coerceAtLeast(0L)
        val rawFraction = if (plannedMs <= 0L) {
            if (session.isCompleted) 1.0 else 0.0
        } else {
            (effectiveFocusMs.toDouble() / plannedMs.toDouble()).coerceIn(0.0, 1.0)
        }

        // Compute elapsed wall-clock time without shrinking if the user moved the device clock backwards.
        val minConsistentWallMs = trackedActiveMs + totalPausedMs
        val elapsedWallMs = when {
            session.isTerminal && session.firstStartWallMs != null && session.endWallMs != null ->
                maxOf((session.endWallMs - session.firstStartWallMs).coerceAtLeast(0L), minConsistentWallMs)
            session.firstStartWallMs != null ->
                maxOf((nowWallMs - session.firstStartWallMs).coerceAtLeast(0L), minConsistentWallMs)
            else -> minConsistentWallMs
        }

        val displayEndWallMs = when {
            session.isTerminal && session.endWallMs != null -> session.endWallMs
            session.firstStartWallMs != null -> {
                val anchorNow = session.firstStartWallMs + elapsedWallMs
                anchorNow + remainingFocusMs
            }
            else -> null
        }

        val timelineStartMs = session.firstStartWallMs ?: nowWallMs
        val timelineEndMs = when {
            session.isTerminal && session.endWallMs != null ->
                maxOf(session.endWallMs, timelineStartMs + minConsistentWallMs)
            else -> maxOf(timelineStartMs + elapsedWallMs + remainingFocusMs, timelineStartMs + minConsistentWallMs)
        }
        val timelineSpanMs = (timelineEndMs - timelineStartMs).coerceAtLeast(1L)

        // Build chronological segments using exact interval durations anchored continuously from firstStartWallMs.
        val orderedIntervals = session.intervals.sortedWith(
            compareBy<FocusInterval> { it.sequenceOrder }.thenBy { it.startWallMs }
        )
        var cursorMs = timelineStartMs
        val segments = mutableListOf<FocusTimelineSegment>()
        for (interval in orderedIntervals) {
            val isOngoing = interval.isOpen && !session.isTerminal
            val rawDuration = if (isOngoing) {
                computeSafeSegmentDeltaMs(
                    startWallMs = interval.startWallMs,
                    startElapsedRealtimeMs = interval.startElapsedRealtimeMs,
                    startBootCount = session.activeSegmentBootCount,
                    nowWallMs = nowWallMs,
                    nowElapsedRealtimeMs = nowElapsedRealtimeMs,
                    currentBootCount = currentBootCount
                )
            } else {
                val endWall = interval.endWallMs ?: interval.startWallMs
                if (interval.startElapsedRealtimeMs != null &&
                    interval.endElapsedRealtimeMs != null &&
                    interval.endElapsedRealtimeMs >= interval.startElapsedRealtimeMs
                ) {
                    (interval.endElapsedRealtimeMs - interval.startElapsedRealtimeMs).coerceAtLeast(0L)
                } else {
                    (endWall - interval.startWallMs).coerceAtLeast(0L)
                }
            }
            val segStart = cursorMs
            val segEnd = (segStart + rawDuration).coerceAtLeast(segStart)
            cursorMs = segEnd

            if (rawDuration > 0L || isOngoing) {
                val fStart = ((segStart - timelineStartMs).toDouble() / timelineSpanMs.toDouble())
                    .toFloat().coerceIn(0f, 1f)
                val fEnd = ((segEnd - timelineStartMs).toDouble() / timelineSpanMs.toDouble())
                    .toFloat().coerceIn(fStart, 1f)
                segments += FocusTimelineSegment(
                    kind = interval.kind,
                    startWallMs = interval.startWallMs,
                    endWallMs = if (isOngoing) maxOf(nowWallMs, interval.startWallMs + rawDuration) else (interval.endWallMs ?: (interval.startWallMs + rawDuration)),
                    durationMs = rawDuration,
                    isOngoing = isOngoing,
                    fractionStart = fStart,
                    fractionEnd = fEnd
                )
            }
        }

        val isTargetReached = plannedMs > 0L && effectiveFocusMs >= plannedMs
        val remainingSec = if (plannedMs <= 0L) 0 else ((remainingFocusMs + 999L) / 1000L).toInt()
        val remainingFraction = if (isTargetReached || remainingSec == 0) {
            0f
        } else {
            (1.0 - rawFraction).toFloat().coerceIn(0f, 1f)
        }

        return FocusSessionMetrics(
            status = session.status,
            plannedDurationMs = plannedMs,
            trackedActiveFocusMs = trackedActiveMs,
            effectiveFocusMs = effectiveFocusMs,
            remainingFocusMs = remainingFocusMs,
            totalPausedMs = totalPausedMs,
            elapsedWallMs = elapsedWallMs,
            firstStartWallMs = session.firstStartWallMs,
            displayEndWallMs = displayEndWallMs,
            progressFraction = rawFraction.toFloat().coerceIn(0f, 1f),
            remainingFraction = remainingFraction,
            percentInt = (rawFraction * 100.0).toInt().coerceIn(0, 100),
            isTargetReached = isTargetReached,
            timelineSegments = segments,
            timelineStartWallMs = timelineStartMs,
            timelineEndWallMs = timelineEndMs
        )
    }

    /**
     * Synthesizes a clean deterministic session ID scoped to a single block.
     */
    fun sessionIdForBlock(blockId: String): String = "fs-$blockId"
}
