package com.example.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import com.example.data.focus.FocusIntervalKind
import com.example.data.focus.FocusSession
import com.example.data.focus.FocusSessionEngine
import com.example.data.focus.FocusSessionStatus
import com.example.data.model.ScheduleBlock
import com.example.ui.theme.CardWhite
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkNavy
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

internal data class FocusWedgeSegment(
    val kind: FocusIntervalKind,
    val startMinsFloat: Float,
    val endMinsFloat: Float,
    val isOngoing: Boolean = false,
    val isProjected: Boolean = false
) {
    val spanMinsFloat: Float get() = (endMinsFloat - startMinsFloat).coerceAtLeast(0f)
}

internal data class ExecutedFocusWedgeData(
    val displayStartMins: Int,
    val displayEndMins: Int,
    val displayStartMinsFloat: Float,
    val displayEndMinsFloat: Float,
    val actualStartMins: Int,
    val actualEndMins: Int,
    val segments: List<FocusWedgeSegment>,
    val plannedDurationMins: Int,
    val actualFocusMins: Int,
    val pausedMins: Int,
    val wallElapsedMins: Int,
    val isRunning: Boolean,
    val isPaused: Boolean,
    val isCompleted: Boolean,
    val hasPauses: Boolean,
    val expectedEndWallMs: Long? = null,
    val crossesMidnight: Boolean = false,
    val isContinuationFromPrevDay: Boolean = false
)

internal fun formatDayMinsClock(mins: Int): String =
    com.example.data.model.minsToHHMM(((mins % 1440) + 1440) % 1440)

internal fun minsToDeg12Float(mins24Float: Float, isEnd: Boolean = false): Float {
    val wrapped = ((mins24Float % 720f) + 720f) % 720f
    val mins12 = if (isEnd && wrapped < 0.0001f && mins24Float > 0f) 720f else wrapped
    return (mins12 / 720f) * 360f - 90f
}

private fun polarPt(cx: Float, cy: Float, r: Float, deg: Float): Offset {
    val rad = (deg * PI / 180.0).toFloat()
    return Offset(cx + r * cos(rad), cy + r * sin(rad))
}

private data class RawFocusSegment(
    val kind: FocusIntervalKind,
    val startMs: Long,
    val endMs: Long,
    val isOngoing: Boolean = false,
    val isProjected: Boolean = false
)

internal fun epochMillisToDayMinsFloat(
    epochMs: Long,
    dateKey: String,
    zoneId: ZoneId = ZoneId.systemDefault()
): Float {
    val localDate = runCatching { LocalDate.parse(dateKey) }.getOrNull()
        ?: return 0f
    val dayStartMs = localDate.atStartOfDay(zoneId).toInstant().toEpochMilli()
    if (epochMs <= dayStartMs) return 0f
    val nextDayStartMs = localDate.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
    if (epochMs < nextDayStartMs) {
        val zdt = Instant.ofEpochMilli(epochMs).atZone(zoneId)
        val wallMins = zdt.hour * 60f + zdt.minute + zdt.second / 60f + zdt.nano / 60_000_000_000f
        return wallMins.coerceIn(0f, 1440f)
    }
    if (epochMs == nextDayStartMs) return 1440f
    val followingDayStartMs = localDate.plusDays(2).atStartOfDay(zoneId).toInstant().toEpochMilli()
    if (epochMs >= followingDayStartMs) return 2880f
    val zdt = Instant.ofEpochMilli(epochMs).atZone(zoneId)
    val wallMins = zdt.hour * 60f + zdt.minute + zdt.second / 60f + zdt.nano / 60_000_000_000f
    return (1440f + wallMins).coerceIn(1440f, 2880f)
}

/**
 * Resolves blocks from [prevDateBlocks] whose FocusSession started before [displayDateKey]'s
 * local midnight and extends past it (using [FocusSessionEngine.computeMetrics] as the single
 * source of truth). No database rows are duplicated.
 */
internal fun resolveCrossMidnightSpillover(
    displayDateKey: String,
    prevDateBlocks: List<ScheduleBlock>,
    prevDateSessions: Map<String, FocusSession>,
    nowEpochMillis: Long,
    nowElapsedRealtimeMs: Long? = null,
    currentBootCount: Int? = null,
    zoneId: ZoneId = ZoneId.systemDefault()
): Pair<List<ScheduleBlock>, Map<String, FocusSession>> {
    if (prevDateBlocks.isEmpty() || prevDateSessions.isEmpty()) {
        return emptyList<ScheduleBlock>() to emptyMap()
    }
    val dispLocalDate = runCatching { LocalDate.parse(displayDateKey) }.getOrNull()
        ?: return emptyList<ScheduleBlock>() to emptyMap()
    val dispDayStartMs = dispLocalDate.atStartOfDay(zoneId).toInstant().toEpochMilli()

    val spilloverBlocks = mutableListOf<ScheduleBlock>()
    val spilloverSessions = mutableMapOf<String, FocusSession>()
    prevDateBlocks.distinctBy { it.id }.forEach { block ->
        val session = prevDateSessions[block.id] ?: return@forEach
        if (session.status == FocusSessionStatus.NOT_STARTED) return@forEach
        val firstStartMs = session.firstStartWallMs ?: return@forEach
        if (session.intervals.isEmpty()) return@forEach
        if (firstStartMs >= dispDayStartMs) return@forEach

        val metrics = FocusSessionEngine.computeMetrics(
            session = session,
            nowWallMs = nowEpochMillis,
            nowElapsedRealtimeMs = nowElapsedRealtimeMs,
            currentBootCount = currentBootCount
        )
        val endWallMs = metrics.displayEndWallMs ?: metrics.timelineEndWallMs
        if (endWallMs > dispDayStartMs) {
            spilloverBlocks += block
            spilloverSessions[block.id] = session
        }
    }
    return spilloverBlocks to spilloverSessions
}

private fun localWallMinsWithinDisplayDay(
    epochMs: Long,
    dispDayStartMs: Long,
    dispNextDayStartMs: Long,
    zoneId: ZoneId
): Float {
    if (epochMs <= dispDayStartMs) return 0f
    if (epochMs >= dispNextDayStartMs) return 1440f
    val zdt = Instant.ofEpochMilli(epochMs).atZone(zoneId)
    return (zdt.hour * 60f + zdt.minute + zdt.second / 60f + zdt.nano / 60_000_000_000f)
        .coerceIn(0f, 1440f)
}

/**
 * Resolves chronological wall-clock focus/pause segments for a single clock face [window]
 * directly from the persisted Room-backed [FocusSession].
 *
 * Returns null if the block has no executed Focus Mode session (so planned activities
 * preserve their exact existing visual appearance and timing) or if the session does not
 * overlap [displayDateKey] / [window].
 */
internal fun resolveExecutedFocusWedgeData(
    block: ScheduleBlock,
    session: FocusSession?,
    window: IntRange,
    nowEpochMillis: Long,
    nowElapsedRealtimeMs: Long? = null,
    currentBootCount: Int? = null,
    zoneId: ZoneId = ZoneId.systemDefault(),
    displayDateKey: String? = null
): ExecutedFocusWedgeData? {
    if (session == null) return null
    if (session.status == FocusSessionStatus.NOT_STARTED) return null
    val firstStartMs = session.firstStartWallMs ?: return null
    if (session.intervals.isEmpty()) return null

    val metrics = FocusSessionEngine.computeMetrics(
        session = session,
        nowWallMs = nowEpochMillis,
        nowElapsedRealtimeMs = nowElapsedRealtimeMs,
        currentBootCount = currentBootCount
    )

    val orderedIntervals = session.intervals.sortedWith(
        compareBy<com.example.data.focus.FocusInterval> { it.sequenceOrder }.thenBy { it.startWallMs }
    )

    val sessionDateKey = session.dateKey.ifBlank { block.dateKey.orEmpty() }
    val effectiveDisplayDateKey = displayDateKey?.takeIf { it.isNotBlank() } ?: sessionDateKey
    val dispLocalDate = runCatching { LocalDate.parse(effectiveDisplayDateKey) }.getOrNull()
        ?: return null
    val dispDayStartMs = dispLocalDate.atStartOfDay(zoneId).toInstant().toEpochMilli()
    val dispNextDayStartMs = dispLocalDate.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()

    // Build exact chronological millisecond segments first (never compressed or DST-shifted).
    val rawSegments = mutableListOf<RawFocusSegment>()
    var cursorWallMs = firstStartMs

    orderedIntervals.forEach { interval ->
        val isOngoing = interval.isOpen && !session.isTerminal
        val segStartMs = max(interval.startWallMs, cursorWallMs)
        val rawDurationMs = if (isOngoing) {
            FocusSessionEngine.computeSafeSegmentDeltaMs(
                startWallMs = interval.startWallMs,
                startElapsedRealtimeMs = interval.startElapsedRealtimeMs,
                startBootCount = session.activeSegmentBootCount,
                nowWallMs = nowEpochMillis,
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
        val segEndMs = max(
            segStartMs,
            if (isOngoing) max(nowEpochMillis, segStartMs + rawDurationMs) else segStartMs + rawDurationMs
        )
        cursorWallMs = segEndMs

        if (segEndMs > segStartMs || isOngoing) {
            rawSegments += RawFocusSegment(
                kind = interval.kind,
                startMs = segStartMs,
                endMs = segEndMs,
                isOngoing = isOngoing
            )
        }
    }

    // Append the projected remaining FOCUS segment for active (RUNNING/PAUSED) sessions so the
    // outer Daily Clock boundary dynamically extends to Current Time + Remaining Focus Duration
    // (= Start + Planned Focus Duration + Total Paused Duration).
    val expectedEndWallMs = metrics.displayEndWallMs ?: metrics.timelineEndWallMs
    if (!session.isTerminal && metrics.remainingFocusMs > 0L && expectedEndWallMs > cursorWallMs) {
        rawSegments += RawFocusSegment(
            kind = FocusIntervalKind.FOCUS,
            startMs = cursorWallMs,
            endMs = expectedEndWallMs,
            isOngoing = false,
            isProjected = true
        )
    }

    if (rawSegments.isEmpty()) return null

    val sessionStartMs = rawSegments.first().startMs
    val sessionEndMs = max(sessionStartMs, max(rawSegments.last().endMs, expectedEndWallMs))

    // Reject sessions completely outside [dispDayStartMs, dispNextDayStartMs).
    if (sessionStartMs >= dispNextDayStartMs) return null
    if (sessionEndMs < dispDayStartMs) return null
    if (sessionEndMs == dispDayStartMs && sessionStartMs < dispDayStartMs) return null

    val sessionStartZdt = Instant.ofEpochMilli(sessionStartMs).atZone(zoneId)
    val sessionEndZdt = Instant.ofEpochMilli(sessionEndMs).atZone(zoneId)
    val startDayNextMidnightMs = sessionStartZdt.toLocalDate()
        .plusDays(1)
        .atStartOfDay(zoneId)
        .toInstant()
        .toEpochMilli()
    val crossesMidnight = sessionEndMs > startDayNextMidnightMs
    val isContinuationFromPrevDay = sessionStartMs < dispDayStartMs && sessionEndMs > dispDayStartMs

    // Clip every segment against [dispDayStartMs, dispNextDayStartMs] in exact epoch millis FIRST,
    // then map clipped instants to local wall-clock minutes. If a Fall Back DST repeated hour
    // causes endWall < startWall on the same day, keep the segment monotonically anchored by
    // elapsed duration so it never drops or inverts on the clock dial.
    val daySegments = mutableListOf<FocusWedgeSegment>()
    var fallBackCursorF = 0f
    rawSegments.forEach { raw ->
        val clipStartMs = max(raw.startMs, dispDayStartMs)
        val clipEndMs = min(raw.endMs, dispNextDayStartMs)
        val overlapsDay = clipEndMs > clipStartMs ||
            (raw.isOngoing && clipStartMs in dispDayStartMs until dispNextDayStartMs)
        if (!overlapsDay) return@forEach

        val rawStartF = localWallMinsWithinDisplayDay(clipStartMs, dispDayStartMs, dispNextDayStartMs, zoneId)
        val rawEndF = localWallMinsWithinDisplayDay(clipEndMs, dispDayStartMs, dispNextDayStartMs, zoneId)
        val (segStartF, segEndF) = if (clipEndMs > clipStartMs && rawEndF <= rawStartF) {
            val anchorF = max(rawStartF, fallBackCursorF).coerceIn(0f, 1440f)
            val spanF = ((clipEndMs - clipStartMs).toFloat() / 60_000f).coerceAtLeast(0.01f)
            anchorF to (anchorF + spanF).coerceAtMost(1440f)
        } else {
            val startF = if (rawStartF < fallBackCursorF && fallBackCursorF - rawStartF <= 60.5f) {
                fallBackCursorF
            } else {
                rawStartF
            }
            val spanF = ((clipEndMs - clipStartMs).toFloat() / 60_000f).coerceAtLeast(0f)
            val endF = if (startF != rawStartF || rawEndF < startF) {
                (startF + spanF).coerceAtMost(1440f)
            } else {
                rawEndF
            }
            startF to max(startF, endF)
        }
        fallBackCursorF = max(fallBackCursorF, segEndF)

        if (segEndF > segStartF || raw.isOngoing) {
            daySegments += FocusWedgeSegment(
                kind = raw.kind,
                startMinsFloat = segStartF,
                endMinsFloat = max(segStartF, segEndF),
                isOngoing = raw.isOngoing,
                isProjected = raw.isProjected
            )
        }
    }

    if (daySegments.isEmpty()) return null

    val fullDayStartF = daySegments.first().startMinsFloat
    val dayEndClipMs = min(sessionEndMs, dispNextDayStartMs)
    val rawDayEndF = localWallMinsWithinDisplayDay(dayEndClipMs, dispDayStartMs, dispNextDayStartMs, zoneId)
    val fullDayEndF = max(fullDayStartF, max(daySegments.last().endMinsFloat, rawDayEndF))

    val clippedStartF = max(fullDayStartF, window.first.toFloat())
    val clippedEndF = min(fullDayEndF, window.last.toFloat())
    if (clippedEndF <= clippedStartF && !session.isRunning && !session.isPaused) return null
    if (clippedStartF >= window.last.toFloat() || clippedEndF < window.first.toFloat()) return null
    if (clippedEndF <= clippedStartF && fullDayEndF <= window.first.toFloat()) return null

    // Clip every segment proportionally to the visible face window without compressing pauses.
    val visibleSegments = buildList {
        daySegments.forEach { seg ->
            val s = max(seg.startMinsFloat, window.first.toFloat())
            val e = min(seg.endMinsFloat, window.last.toFloat())
            if (e > s || (seg.isOngoing && s in window.first.toFloat()..window.last.toFloat() && fullDayEndF >= window.first.toFloat())) {
                add(seg.copy(startMinsFloat = s, endMinsFloat = max(s, e)))
            }
        }
    }
    if (visibleSegments.isEmpty()) return null

    val displayStartMins = floor(clippedStartF).toInt().coerceIn(window.first, window.last)
    val displayEndMins = kotlin.math.ceil(clippedEndF.toDouble()).toInt()
        .coerceAtLeast((displayStartMins + 1).coerceAtMost(window.last))
        .coerceAtMost(window.last)
    if (displayEndMins <= displayStartMins) return null

    val actualStartMins = (sessionStartZdt.hour * 60 + sessionStartZdt.minute).coerceIn(0, 1439)
    val endHasPartialMin = sessionEndZdt.second > 0 || sessionEndZdt.nano > 0
    val endModMins = (sessionEndZdt.hour * 60 + sessionEndZdt.minute + if (endHasPartialMin) 1 else 0)
    val actualEndMins = when {
        isContinuationFromPrevDay -> endModMins.coerceIn(0, 1440)
        crossesMidnight -> (1440 + (endModMins % 1440)).coerceIn(1441, 2880)
        else -> {
            val endDayMins = if (sessionEndMs == startDayNextMidnightMs) 1440 else endModMins
            endDayMins.coerceIn(0, 1440)
        }
    }

    val plannedMins = (session.plannedDurationMs / 60_000L).toInt()
        .takeIf { it > 0 }
        ?: block.durationMins.coerceAtLeast(1)
    val actualFocusMins = (metrics.trackedActiveFocusMs / 60_000L).toInt().coerceAtLeast(0)
    val pausedMins = (metrics.totalPausedMs / 60_000L).toInt().coerceAtLeast(0)
    val wallMins = (metrics.elapsedWallMs / 60_000L).toInt().coerceAtLeast(0)
    val hasPauses = rawSegments.any { it.kind == FocusIntervalKind.PAUSE && it.endMs > it.startMs }

    return ExecutedFocusWedgeData(
        displayStartMins = displayStartMins,
        displayEndMins = displayEndMins,
        displayStartMinsFloat = clippedStartF,
        displayEndMinsFloat = max(clippedStartF, clippedEndF),
        actualStartMins = actualStartMins,
        actualEndMins = actualEndMins,
        segments = visibleSegments,
        plannedDurationMins = plannedMins,
        actualFocusMins = actualFocusMins,
        pausedMins = pausedMins,
        wallElapsedMins = wallMins,
        isRunning = session.isRunning,
        isPaused = session.isPaused,
        isCompleted = session.isCompleted,
        hasPauses = hasPauses,
        expectedEndWallMs = expectedEndWallMs,
        crossesMidnight = crossesMidnight,
        isContinuationFromPrevDay = isContinuationFromPrevDay
    )
}

/**
 * Renders an executed Focus Mode activity as ONE unified wedge spanning its actual
 * first start to final/current end time, where:
 * - Active FOCUS intervals are solid colored wedge slices matching the activity's color.
 * - PAUSE intervals are true cut-out gaps filled with clock-face background ([CardWhite])
 *   plus subtle diagonal hatching and a light dashed outer arc so pauses are never misread
 *   as focused time.
 * - Very short pause intervals remain visible via a crisp hairline gap without compressing
 *   adjacent timeline positions.
 */
internal fun DrawScope.drawSegmentedFocusSector(
    cx: Float,
    cy: Float,
    rOuter: Float,
    scale: Float,
    wedge: DisplayWedge,
    fill: Color,
    isSelected: Boolean,
    completionFraction: Float,
    shadowOffset: Float = 0f,
    isFocusedSlice: Boolean = false
) {
    val startF = wedge.displayStartMinsFloat
    val endF = wedge.displayEndMinsFloat
    val envStartDeg = minsToDeg12Float(startF, isEnd = false)
    val envEndDeg = minsToDeg12Float(endF, isEnd = true)
    val envSpanDeg = (envEndDeg - envStartDeg).let { if (it < 0f) it + 360f else it }
    if (envSpanDeg <= 0.05f) return

    val center = Offset(cx, cy)
    val outerRect = Rect(cx - rOuter, cy - rOuter, cx + rOuter, cy + rOuter)
    val outerTopLeft = Offset(cx - rOuter, cy - rOuter)
    val outerSize = Size(rOuter * 2f, rOuter * 2f)
    val dash = PathEffect.dashPathEffect(floatArrayOf(3.8f * scale, 2.8f * scale))
    val fineDash = PathEffect.dashPathEffect(floatArrayOf(2.4f * scale, 2.4f * scale))

    fun sectorPath(sDeg: Float, eDeg: Float, cxOff: Float = 0f, cyOff: Float = 0f, radius: Float = rOuter): Path {
        val rect = Rect(cx + cxOff - radius, cy + cyOff - radius, cx + cxOff + radius, cy + cyOff + radius)
        val pStart = polarPt(cx + cxOff, cy + cyOff, radius, sDeg)
        return Path().apply {
            moveTo(cx + cxOff, cy + cyOff)
            lineTo(pStart.x, pStart.y)
            arcTo(
                rect = rect,
                startAngleDegrees = sDeg,
                sweepAngleDegrees = eDeg - sDeg,
                forceMoveTo = false
            )
            close()
        }
    }

    // Optional soft elevation shadow for protruding active Focus slice
    if (isFocusedSlice && shadowOffset > 0f) {
        drawPath(
            path = sectorPath(envStartDeg, envEndDeg, cyOff = 2.2f * scale, radius = rOuter + 2.0f * scale),
            color = InkNavy.copy(alpha = 0.11f)
        )
        drawPath(
            path = sectorPath(envStartDeg, envEndDeg, cyOff = 1.1f * scale, radius = rOuter + 0.9f * scale),
            color = InkNavy.copy(alpha = 0.08f)
        )
    }

    // Keep the pause gaps cleanly matching the clock face paper background even over sleep bands/blur
    val fullEnvPath = sectorPath(envStartDeg, envEndDeg)
    drawPath(path = fullEnvPath, color = CardWhite.copy(alpha = if (isFocusedSlice) 0.98f else 0.94f))

    val hasAnyPause = wedge.focusSegments.any { it.kind == FocusIntervalKind.PAUSE }
    val clampedCompletion = completionFraction.coerceIn(0f, 1f)
    val focusFillAlpha = when {
        isFocusedSlice -> 0.50f
        isSelected -> 0.58f
        wedge.isCompleted -> 0.40f
        wedge.isSessionRunning -> 0.44f
        wedge.isSessionPaused -> 0.36f
        else -> 0.24f + 0.16f * clampedCompletion
    }
    val focusStrokeAlpha = when {
        isFocusedSlice -> 0.95f
        isSelected -> 0.94f
        wedge.isCompleted -> 0.84f
        else -> 0.76f
    }
    val focusStrokeW = (if (isSelected || isFocusedSlice) 2.15f else 1.75f) * scale
    val sideStrokeW = (if (isSelected || isFocusedSlice) 1.65f else 1.25f) * scale

    // 1. Draw each active FOCUS segment in the activity's original color (projected remaining time is softer + dashed)
    wedge.focusSegments.forEach { seg ->
        if (seg.kind != FocusIntervalKind.FOCUS) return@forEach
        val sDeg = minsToDeg12Float(seg.startMinsFloat, isEnd = false)
        val eDeg = minsToDeg12Float(seg.endMinsFloat, isEnd = true)
        val segSpan = (eDeg - sDeg).let { if (it < 0f) it + 360f else it }
        val drawEndDeg = if (segSpan < 0.45f && seg.isOngoing) sDeg + 0.45f else eDeg
        val drawSpan = (drawEndDeg - sDeg).let { if (it < 0f) it + 360f else it }
        if (drawSpan <= 0.05f) return@forEach

        val segPath = sectorPath(sDeg, drawEndDeg)
        val segAlpha = if (seg.isProjected) focusFillAlpha * 0.40f else focusFillAlpha
        drawPath(path = segPath, color = fill.copy(alpha = segAlpha))

        // Crisp outer rim arc along this focus segment (dashed when projected remaining duration)
        drawArc(
            color = InkNavy.copy(alpha = if (seg.isProjected) focusStrokeAlpha * 0.58f else focusStrokeAlpha),
            startAngle = sDeg,
            sweepAngle = drawSpan,
            useCenter = false,
            topLeft = outerTopLeft,
            size = outerSize,
            style = Stroke(
                width = if (seg.isProjected) (focusStrokeW * 0.80f) else focusStrokeW,
                cap = StrokeCap.Butt,
                pathEffect = if (seg.isProjected) dash else null
            )
        )

        // Subtle radial edges on internal segment cuts so cut-out pauses read cleanly
        if (hasAnyPause && !seg.isProjected) {
            drawLine(
                color = InkNavy.copy(alpha = focusStrokeAlpha * 0.72f),
                start = center,
                end = polarPt(cx, cy, rOuter, sDeg),
                strokeWidth = (sideStrokeW * 0.75f).coerceAtLeast(0.8f * scale),
                cap = StrokeCap.Round
            )
            drawLine(
                color = InkNavy.copy(alpha = focusStrokeAlpha * 0.72f),
                start = center,
                end = polarPt(cx, cy, rOuter, drawEndDeg),
                strokeWidth = (sideStrokeW * 0.75f).coerceAtLeast(0.8f * scale),
                cap = StrokeCap.Round
            )
        }
    }

    // 2. Draw each PAUSE interval as a true cut-out gap matching the clock background with subtle hatching
    val hatchSpacingPx = 6.5f * scale
    wedge.focusSegments.forEach { seg ->
        if (seg.kind != FocusIntervalKind.PAUSE) return@forEach
        val sDeg = minsToDeg12Float(seg.startMinsFloat, isEnd = false)
        val eDeg = minsToDeg12Float(seg.endMinsFloat, isEnd = true)
        val segSpan = (eDeg - sDeg).let { if (it < 0f) it + 360f else it }

        if (segSpan < 1.2f) {
            // Very short pause (e.g. 15–45s): keep exact proportional position with a crisp legible cut-out hairline
            val midDeg = sDeg + segSpan * 0.5f
            val notchWidth = (1.6f * scale).coerceAtLeast(1.0f)
            drawLine(
                color = CardWhite,
                start = center,
                end = polarPt(cx, cy, rOuter + 0.5f * scale, midDeg),
                strokeWidth = notchWidth,
                cap = StrokeCap.Butt
            )
            drawLine(
                color = InkMuted.copy(alpha = 0.55f),
                start = polarPt(cx, cy, rOuter * 0.22f, midDeg),
                end = polarPt(cx, cy, rOuter, midDeg),
                strokeWidth = (0.75f * scale).coerceAtLeast(0.6f),
                pathEffect = fineDash
            )
            return@forEach
        }

        val pausePath = sectorPath(sDeg, eDeg)
        // Clear gap strictly matching the clock dial background
        drawPath(path = pausePath, color = CardWhite.copy(alpha = 0.96f))

        // Subtle diagonal hatching confined strictly inside the paused gap
        val hatchColor = if (seg.isOngoing && wedge.isSessionPaused) {
            InkNavy.copy(alpha = 0.16f)
        } else {
            InkMuted.copy(alpha = 0.20f)
        }
        clipPath(pausePath) {
            val minX = cx - rOuter
            val maxX = cx + rOuter
            var x = minX - rOuter * 2f
            while (x < maxX + rOuter * 2f) {
                drawLine(
                    color = hatchColor,
                    start = Offset(x, cy + rOuter),
                    end = Offset(x + rOuter * 2f, cy - rOuter),
                    strokeWidth = 0.9f * scale,
                    cap = StrokeCap.Round
                )
                x += hatchSpacingPx
            }
        }

        // Mask the solid base ring under the paused outer arc, then stroke with a light dashed line
        drawArc(
            color = CardWhite,
            startAngle = sDeg,
            sweepAngle = segSpan,
            useCenter = false,
            topLeft = outerTopLeft,
            size = outerSize,
            style = Stroke(width = focusStrokeW + 1.0f * scale)
        )
        drawArc(
            color = if (seg.isOngoing && wedge.isSessionPaused) {
                InkNavy.copy(alpha = 0.62f)
            } else {
                InkMuted.copy(alpha = 0.48f)
            },
            startAngle = sDeg,
            sweepAngle = segSpan,
            useCenter = false,
            topLeft = outerTopLeft,
            size = outerSize,
            style = Stroke(width = (1.15f * scale), pathEffect = fineDash)
        )
    }

    // 3. Outer envelope radial boundaries tying all segments into ONE recognizable activity block
    val envStrokeColor = InkNavy.copy(alpha = if (isSelected || isFocusedSlice) 0.94f else 0.80f)
    val envBorderW = (if (isSelected || isFocusedSlice) 2.2f else 1.55f) * scale
    val dashLeadingEdge = wedge.isContinuationFromPrevDay
    val dashTrailingEdge = wedge.isSessionPaused || wedge.isSessionRunning ||
        (!wedge.isContinuationFromPrevDay && wedge.crossesMidnight)
    drawLine(
        color = envStrokeColor,
        start = center,
        end = polarPt(cx, cy, rOuter, envStartDeg),
        strokeWidth = envBorderW,
        cap = StrokeCap.Round,
        pathEffect = if (dashLeadingEdge) dash else null
    )
    drawLine(
        color = envStrokeColor,
        start = center,
        end = polarPt(cx, cy, rOuter, envEndDeg),
        strokeWidth = envBorderW,
        cap = StrokeCap.Round,
        pathEffect = if (dashTrailingEdge) dash else null
    )
}

internal fun formatExecutedFocusSummary(wedge: DisplayWedge): String {
    val startStr = (wedge.actualStartMins?.let { formatDayMinsClock(it) } ?: wedge.block.start) +
        if (wedge.isContinuationFromPrevDay) " (-1d)" else ""
    val endRaw = wedge.actualEndMins
    val endStr = endRaw?.let {
        formatDayMinsClock(it) +
            if (!wedge.isContinuationFromPrevDay && (wedge.crossesMidnight || it > 1440)) " (+1d)" else ""
    } ?: wedge.block.end
    val endLabel = if (wedge.isSessionRunning || wedge.isSessionPaused) "Est. End" else "End"
    val focusStr = formatPauseDurationCompact((wedge.actualFocusMins ?: 0) * 60)
    val pausedStr = formatPauseDurationCompact((wedge.pausedMins ?: 0) * 60)
    val plannedStr = formatPauseDurationCompact((wedge.plannedDurationMins ?: wedge.block.durationMins) * 60)
    return buildString {
        append("Start $startStr • $endLabel $endStr • Focus $focusStr")
        if ((wedge.pausedMins ?: 0) > 0 || wedge.isSessionPaused) {
            append(" • Paused $pausedStr")
        }
        if ((wedge.plannedDurationMins ?: wedge.block.durationMins) != (wedge.wallElapsedMins ?: 0) ||
            (wedge.pausedMins ?: 0) > 0 ||
            wedge.isSessionPaused ||
            wedge.isSessionRunning
        ) {
            append(" • Planned $plannedStr")
        }
    }
}
