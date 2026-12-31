package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded._360
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.res.stringResource
import com.example.R
import com.example.data.sleep.formatMinutesOfDay
import com.example.data.sleep.formatSleepDuration
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.model.BlockExecutionStatus
import com.example.data.model.ClockPeriod
import com.example.data.model.ScheduleBlock
import com.example.data.model.ScheduleImpact
import com.example.data.model.WeatherSlot
import com.example.data.model.formatDurationShort
import com.example.data.model.minsToHHMM
import com.example.data.model.toMins24
import com.example.ui.theme.CardWhite
import com.example.ui.theme.GlowPeriwinkle
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkNavy
import com.example.ui.theme.MatteCoral
import com.example.ui.theme.MatteTerracotta
import com.example.ui.theme.PastelPeriwinkle
import com.example.ui.theme.SkyAccent
import com.example.ui.theme.SoftBorderBlue
import com.example.ui.theme.SurfaceContainer
import com.example.ui.theme.OnInkNavy
import androidx.compose.ui.graphics.drawscope.clipPath
import java.time.LocalTime
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import com.example.data.sleep.SleepClockArc
import kotlin.math.sin

import com.example.data.focus.FocusSession
import java.time.ZoneId

internal data class DisplayWedge(
    val block: ScheduleBlock,
    val displayStartMins: Int,
    val displayEndMins: Int,
    val isFuture: Boolean,
    val isActive: Boolean,
    val isCompleted: Boolean,
    val isMissed: Boolean = false,
    val displayStartMinsFloat: Float = displayStartMins.toFloat(),
    val displayEndMinsFloat: Float = displayEndMins.toFloat(),
    val focusSegments: List<FocusWedgeSegment> = emptyList(),
    val hasExecutedFocusSession: Boolean = false,
    val actualStartMins: Int? = null,
    val actualEndMins: Int? = null,
    val plannedDurationMins: Int? = null,
    val actualFocusMins: Int? = null,
    val pausedMins: Int? = null,
    val wallElapsedMins: Int? = null,
    val isSessionPaused: Boolean = false,
    val isSessionRunning: Boolean = false,
    val expectedEndWallMs: Long? = null,
    val crossesMidnight: Boolean = false,
    val isContinuationFromPrevDay: Boolean = false
)

private fun buildDisplayWedgeForWindow(
    block: ScheduleBlock,
    window: IntRange,
    nowMins24: Int,
    focusSessionsByBlockId: Map<String, FocusSession>,
    nowEpochMillis: Long,
    nowElapsedRealtimeMs: Long?,
    currentBootCount: Int?,
    zoneId: ZoneId,
    forceFutureWhenUnstarted: Boolean = false,
    displayDateKey: String? = null,
    isSpilloverOnly: Boolean = false
): DisplayWedge? {
    val isMissed = block.effectiveStatus == BlockExecutionStatus.MISSED
    val session = focusSessionsByBlockId[block.id]
    val exec = if (!isMissed) {
        resolveExecutedFocusWedgeData(
            block = block,
            session = session,
            window = window,
            nowEpochMillis = nowEpochMillis,
            nowElapsedRealtimeMs = nowElapsedRealtimeMs,
            currentBootCount = currentBootCount,
            zoneId = zoneId,
            displayDateKey = displayDateKey
        )
    } else {
        null
    }

    if (exec != null) {
        return DisplayWedge(
            block = block,
            displayStartMins = exec.displayStartMins,
            displayEndMins = exec.displayEndMins,
            isFuture = false,
            isActive = exec.isRunning || exec.isPaused,
            isCompleted = exec.isCompleted || block.isCompleted,
            isMissed = false,
            displayStartMinsFloat = exec.displayStartMinsFloat,
            displayEndMinsFloat = exec.displayEndMinsFloat,
            focusSegments = exec.segments,
            hasExecutedFocusSession = true,
            actualStartMins = exec.actualStartMins,
            actualEndMins = exec.actualEndMins,
            plannedDurationMins = exec.plannedDurationMins,
            actualFocusMins = exec.actualFocusMins,
            pausedMins = exec.pausedMins,
            wallElapsedMins = exec.wallElapsedMins,
            isSessionPaused = exec.isPaused,
            isSessionRunning = exec.isRunning,
            expectedEndWallMs = exec.expectedEndWallMs,
            crossesMidnight = exec.crossesMidnight,
            isContinuationFromPrevDay = exec.isContinuationFromPrevDay
        )
    }

    // Never fall back to drawing a previous day's planned schedule block on windows where
    // its cross-midnight FocusSession does not overlap (prevents phantom 23:45-24:00 wedges).
    if (isSpilloverOnly) return null

    val s = max(block.startMins, window.first)
    val e = min(block.endMins, window.last)
    if (e <= s) return null
    val isCompleted = if (forceFutureWhenUnstarted) false else !isMissed && (block.isCompleted || e <= nowMins24)
    val isFuture = if (forceFutureWhenUnstarted) !isMissed else !isMissed && s >= nowMins24
    val isActive = if (forceFutureWhenUnstarted) false else !isMissed && s < nowMins24 && nowMins24 < e
    return DisplayWedge(
        block = block,
        displayStartMins = s,
        displayEndMins = e,
        isFuture = isFuture,
        isActive = isActive,
        isCompleted = isCompleted,
        isMissed = isMissed
    )
}

internal data class ClockDisplayConfig(
    val period: ClockPeriod,
    val leftLabel: String?,
    val rightLabel: String?,
    val centerWatermark: String?,
    val pillLabel: String,
    val wedges: List<DisplayWedge>,
    val weatherSlots: List<WeatherSlot>,
    val showHands: Boolean,
    val visibleSleepBoundaryMins24: Int? = null,
    val visibleSleepArcs: List<SleepClockArc> = emptyList()
)

internal fun clipSleepArcsForFace(
    sleepIntervals: List<SleepClockArc>,
    facePeriod: ClockPeriod,
    nowHours24: Int,
    nowMinutes: Int = 0,
    nowSeconds: Int = 0
): List<SleepClockArc> {
    if (sleepIntervals.isEmpty()) return emptyList()
    val isMorningSplit = isMorningSplitAmPmLayout(nowHours24, nowMinutes, nowSeconds)
    val windows: List<IntRange> = if (isMorningSplit) {
        when (facePeriod) {
            ClockPeriod.AM -> listOf(360..1080)
            ClockPeriod.PM -> listOf(1080..1440, 0..360)
        }
    } else {
        when (facePeriod) {
            ClockPeriod.AM -> listOf(0..720)
            ClockPeriod.PM -> listOf(720..1440)
        }
    }
    return buildList {
        sleepIntervals.forEach { arc ->
            windows.forEach { window ->
                val s = max(arc.startMins24, window.first)
                val e = min(arc.endMins24, window.last)
                if (e > s) {
                    add(
                        arc.copy(
                            startMins24 = s,
                            endMins24 = e
                        )
                    )
                }
            }
        }
    }.sortedBy { it.startMins24 }
}

internal fun isMorningSplitAmPmLayout(
    nowHours24: Int,
    nowMinutes: Int = 0,
    nowSeconds: Int = 0
): Boolean {
    val secsOfDay = nowHours24 * 3600 + nowMinutes * 60 + nowSeconds
    return secsOfDay in 21_600..43_200 // 06:00:00 .. 12:00:00 inclusive
}

internal fun resolveVisibleSleepBoundaryForFace(
    sleepBoundaryMins24: Int?,
    facePeriod: ClockPeriod,
    nowHours24: Int,
    nowMinutes: Int = 0,
    nowSeconds: Int = 0
): Int? {
    val boundary = sleepBoundaryMins24 ?: return null
    return if (isMorningSplitAmPmLayout(nowHours24, nowMinutes, nowSeconds)) {
        if (facePeriod == ClockPeriod.PM && (boundary >= 1080 || boundary < 360)) boundary else null
    } else {
        when (facePeriod) {
            ClockPeriod.AM -> if (boundary in 0 until 360) boundary else null
            ClockPeriod.PM -> if (boundary in 1080 until 1440) boundary else null
        }
    }
}

internal fun resolveClockFacePeriodForBlock(
    block: ScheduleBlock,
    nowHours24: Int,
    nowMins24: Int? = null,
    nowMinutes: Int = nowMins24?.let { ((it % 60) + 60) % 60 } ?: 0,
    nowSeconds: Int = 0
): ClockPeriod {
    val effectiveHours = if (nowMins24 != null) (nowMins24 / 60).coerceIn(0, 23) else nowHours24
    val effectiveMins = if (nowMins24 != null) ((nowMins24 % 60) + 60) % 60 else nowMinutes
    if (!isMorningSplitAmPmLayout(effectiveHours, effectiveMins, nowSeconds)) {
        if (block.startMins < 720 && block.endMins > 720 && nowMins24 != null && nowMins24 >= 720) {
            return ClockPeriod.PM
        }
        return block.period
    }
    val refMins = if (nowMins24 != null && nowMins24 in block.startMins until block.endMins) {
        nowMins24
    } else {
        (block.startMins + block.endMins) / 2
    }
    return if (refMins in 360 until 1080) ClockPeriod.AM else ClockPeriod.PM
}

internal fun buildClockDisplayConfig(
    facePeriod: ClockPeriod,
    nowHours24: Int,
    nowMins24: Int,
    amBlocks: List<ScheduleBlock>,
    pmBlocks: List<ScheduleBlock>,
    amWeather: List<WeatherSlot>,
    pmWeather: List<WeatherSlot>,
    sleepBoundaryMins24: Int? = null,
    nowMinutes: Int = ((nowMins24 % 60) + 60) % 60,
    nowSeconds: Int = 0,
    isCurrentDay: Boolean = true,
    sleepIntervals: List<SleepClockArc> = emptyList(),
    focusSessionsByBlockId: Map<String, FocusSession> = emptyMap(),
    nowEpochMillis: Long = System.currentTimeMillis(),
    nowElapsedRealtimeMs: Long? = null,
    currentBootCount: Int? = null,
    zoneId: ZoneId = ZoneId.systemDefault(),
    displayDateKey: String? = null,
    spilloverBlocks: List<ScheduleBlock> = emptyList(),
    spilloverFocusSessions: Map<String, FocusSession> = emptyMap()
): ClockDisplayConfig {
    val visibleSleepBoundary = resolveVisibleSleepBoundaryForFace(
        sleepBoundaryMins24 = sleepBoundaryMins24,
        facePeriod = facePeriod,
        nowHours24 = nowHours24,
        nowMinutes = nowMinutes,
        nowSeconds = nowSeconds
    )
    val visibleSleepArcs = clipSleepArcsForFace(
        sleepIntervals = sleepIntervals,
        facePeriod = facePeriod,
        nowHours24 = nowHours24,
        nowMinutes = nowMinutes,
        nowSeconds = nowSeconds
    )
    val ownBlockIds = (amBlocks + pmBlocks).map { it.id }.toSet()
    val allDayBlocks = (amBlocks + pmBlocks + spilloverBlocks).distinctBy { it.id }
    val mergedFocusSessions = if (spilloverFocusSessions.isEmpty()) {
        focusSessionsByBlockId
    } else {
        spilloverFocusSessions + focusSessionsByBlockId
    }

    fun makeWedge(
        block: ScheduleBlock,
        window: IntRange,
        forceFutureWhenUnstarted: Boolean = false
    ): DisplayWedge? {
        val isSpilloverOnly = block.id !in ownBlockIds ||
            (!displayDateKey.isNullOrBlank() && !block.dateKey.isNullOrBlank() && block.dateKey != displayDateKey)
        return buildDisplayWedgeForWindow(
            block = block,
            window = window,
            nowMins24 = nowMins24,
            focusSessionsByBlockId = mergedFocusSessions,
            nowEpochMillis = nowEpochMillis,
            nowElapsedRealtimeMs = nowElapsedRealtimeMs,
            currentBootCount = currentBootCount,
            zoneId = zoneId,
            forceFutureWhenUnstarted = forceFutureWhenUnstarted,
            displayDateKey = displayDateKey,
            isSpilloverOnly = isSpilloverOnly
        )
    }

    if (isMorningSplitAmPmLayout(nowHours24, nowMinutes, nowSeconds)) {
        return when (facePeriod) {
            // Secondary night face during 06:00:00..12:00:00: 18:00-24:00 PM on left half, 00:00-06:00 AM on right half
            ClockPeriod.PM -> {
                val eveningWedges = allDayBlocks.mapNotNull { block ->
                    val inSource = block.period == ClockPeriod.PM || mergedFocusSessions.containsKey(block.id)
                    if (!inSource) null else makeWedge(block, 1080..1440)
                }
                val afterMidnightAmWedges = allDayBlocks.mapNotNull { block ->
                    val inSource = block.period == ClockPeriod.AM || mergedFocusSessions.containsKey(block.id)
                    if (!inSource) null else makeWedge(block, 0..360, forceFutureWhenUnstarted = true)
                }
                val combinedWeather =
                    pmWeather.filter { toMins24(it.startTime) >= 1080 } +
                        amWeather.filter { toMins24(it.startTime) < 360 }

                ClockDisplayConfig(
                    period = ClockPeriod.PM,
                    leftLabel = "PM",
                    rightLabel = "AM",
                    centerWatermark = null,
                    pillLabel = "PM 18–24 • AM 00–06",
                    wedges = eveningWedges + afterMidnightAmWedges,
                    weatherSlots = combinedWeather,
                    showHands = false,
                    visibleSleepBoundaryMins24 = visibleSleepBoundary,
                    visibleSleepArcs = visibleSleepArcs
                )
            }
            // Primary morning split face (06:00:00..12:00:00): 06:00-12:00 AM on left half, 12:00-18:00 PM on right half
            ClockPeriod.AM -> {
                val morningAmWedges = allDayBlocks.mapNotNull { block ->
                    val inSource = block.period == ClockPeriod.AM || mergedFocusSessions.containsKey(block.id)
                    if (!inSource) null else makeWedge(block, 360..720)
                }
                val afternoonPmWedges = allDayBlocks.mapNotNull { block ->
                    val isCrossNoon = block.period == ClockPeriod.AM && block.startMins < 720 && block.endMins > 720
                    val inSource = block.period == ClockPeriod.PM || isCrossNoon || mergedFocusSessions.containsKey(block.id)
                    if (!inSource) null else makeWedge(block, 720..1080)
                }
                val combinedWeather =
                    amWeather.filter { toMins24(it.startTime) >= 360 } +
                        pmWeather.filter { toMins24(it.startTime) < 1080 }

                ClockDisplayConfig(
                    period = ClockPeriod.AM,
                    leftLabel = "AM",
                    rightLabel = "PM",
                    centerWatermark = null,
                    pillLabel = "AM 06–12 • PM 12–18",
                    wedges = morningAmWedges + afternoonPmWedges,
                    weatherSlots = combinedWeather,
                    showHands = isCurrentDay,
                    visibleSleepBoundaryMins24 = null,
                    visibleSleepArcs = visibleSleepArcs
                )
            }
        }
    }

    // Outside 06:00:00..12:00:00 (i.e. 12:00:01..23:59:59 and 00:00:00..05:59:59):
    // Primary clock displays PM on BOTH halves (12:00-18:00 right, 18:00-24:00 left).
    // Secondary flipped face displays AM on BOTH halves (00:00-06:00 right, 06:00-12:00 left).
    val window = if (facePeriod == ClockPeriod.AM) 0..720 else 720..1440
    val sourceWeather = if (facePeriod == ClockPeriod.AM) amWeather else pmWeather
    val wedges = allDayBlocks.mapNotNull { block ->
        val belongsBySchedule = if (facePeriod == ClockPeriod.AM) {
            block.period == ClockPeriod.AM
        } else {
            block.period == ClockPeriod.PM || (block.startMins < 720 && block.endMins > 720)
        }
        val hasSession = mergedFocusSessions.containsKey(block.id)
        if (!belongsBySchedule && !hasSession) return@mapNotNull null
        makeWedge(block, window)
    }
    val halfLabel = facePeriod.shortLabel
    return ClockDisplayConfig(
        period = facePeriod,
        leftLabel = halfLabel,
        rightLabel = halfLabel,
        centerWatermark = null,
        pillLabel = facePeriod.pillLabel,
        wedges = wedges,
        weatherSlots = sourceWeather,
        showHands = isCurrentDay && (if (facePeriod == ClockPeriod.PM) nowHours24 >= 12 else nowHours24 < 12),
        visibleSleepBoundaryMins24 = visibleSleepBoundary,
        visibleSleepArcs = visibleSleepArcs
    )
}

internal data class ResolvedClockInstant(
    val hours12: Int,
    val minutes: Float,
    val secondInt: Int,
    val nanoOfSecond: Int,
    val handMins24Float: Float
)

internal fun resolveEffectiveClockInstant(
    nowHours24: Int,
    nowMinutes: Int,
    nowMins24: Int,
    nowSecondsOverride: Float?
): ResolvedClockInstant {
    if (nowSecondsOverride != null) {
        val sec = nowSecondsOverride.coerceIn(0f, 59.999f)
        val secInt = sec.toInt().coerceIn(0, 59)
        val nano = ((sec - secInt) * 1_000_000_000f).toInt().coerceIn(0, 999_999_999)
        return ResolvedClockInstant(
            hours12 = nowHours24 % 12,
            minutes = nowMinutes.toFloat(),
            secondInt = secInt,
            nanoOfSecond = nano,
            handMins24Float = nowMins24.toFloat() + sec / 60f
        )
    }
    val liveNow = LocalTime.now()
    val liveMins24 = liveNow.hour * 60 + liveNow.minute
    val isSynchronizedLive = abs(liveMins24 - nowMins24) <= 1
    return if (isSynchronizedLive) {
        val secFrac = liveNow.second + liveNow.nano / 1_000_000_000f
        ResolvedClockInstant(
            hours12 = liveNow.hour % 12,
            minutes = liveNow.minute.toFloat(),
            secondInt = liveNow.second,
            nanoOfSecond = liveNow.nano,
            handMins24Float = liveMins24.toFloat() + secFrac / 60f
        )
    } else {
        val secFrac = liveNow.second + liveNow.nano / 1_000_000_000f
        ResolvedClockInstant(
            hours12 = nowHours24 % 12,
            minutes = nowMinutes.toFloat(),
            secondInt = liveNow.second,
            nanoOfSecond = liveNow.nano,
            handMins24Float = nowMins24.toFloat() + secFrac / 60f
        )
    }
}

/**
 * Computes how much of [wedge] has been passed by the hour hand in [0f, 1f]:
 * - 0f: before hour hand reaches the activity
 * - (0f, 1f): while the hour hand is passing through the activity
 * - 1f: after the hour hand has completely passed the activity
 */
internal fun computeWedgeCompletionFraction(
    wedge: DisplayWedge,
    facePeriod: ClockPeriod,
    nowHours24: Int,
    handMins24Float: Float,
    nowMinutes: Int = 0,
    nowSeconds: Int = 0
): Float {
    if (isMorningSplitAmPmLayout(nowHours24, nowMinutes, nowSeconds)) {
        if (facePeriod == ClockPeriod.PM) return 0f
    } else {
        if (nowHours24 < 6) {
            if (facePeriod == ClockPeriod.PM) return 0f
        } else {
            if (facePeriod == ClockPeriod.AM) return 1f
        }
    }
    val start = wedge.displayStartMins.toFloat()
    val end = wedge.displayEndMins.toFloat()
    if (end <= start) return if (wedge.isCompleted) 1f else 0f
    return ((handMins24Float - start) / (end - start)).coerceIn(0f, 1f)
}

/**
 * Computes discrete 1-second ticking position in [0f, 60f) for a realistic analog clock hand:
 * snaps briskly at the start of each second with a subtle mechanical settle, then rests steady
 * on the exact integer second mark. Purely visual (no audio).
 */
internal fun computeTickingSecondPosition(secondInt: Int, nanoOfSecond: Int): Float {
    val subSec = (nanoOfSecond / 1_000_000_000f).coerceIn(0f, 0.999999f)
    val tickWindow = 0.13f
    if (subSec >= tickWindow) {
        return secondInt.toFloat()
    }
    val t = (subSec / tickWindow).coerceIn(0f, 1f)
    val stepFraction = if (t < 0.72f) {
        val u = t / 0.72f
        val eased = 1f - (1f - u) * (1f - u)
        eased * 1.04f
    } else {
        val u = (t - 0.72f) / 0.28f
        val settle = 1f - (1f - u) * (1f - u)
        1.04f - 0.04f * settle
    }
    return (secondInt - 1f) + stepFraction
}

internal data class WaveArcSpec(
    val startDegClockwiseFrom12: Float,
    val sweepDeg: Float,
    val isFillPhase: Boolean
)

/**
 * Smooth acceleration from 12 to 6 o'clock (u in 0..0.5) and deceleration from 6 to 12 o'clock (u in 0.5..1.0).
 */
internal fun instagramSpeedCurve(u: Float): Float {
    val clamped = u.coerceIn(0f, 1f)
    val smooth = 0.5f * (1f - cos(PI * clamped).toFloat())
    return (0.14f * clamped + 0.86f * smooth).coerceIn(0f, 1f)
}

/**
 * Computes the purely decorative Instagram-style circular wave over [cyclePhase] in [0f, 1f):
 * - [0f, 0.5f): clockwise wave 12 -> 6 (accelerating) -> 12 (decelerating) converts dashed to solid.
 * - [0.5f, 1f): clockwise wave 12 -> 6 (accelerating) -> 12 (decelerating) returns solid to dashed.
 */
internal fun computeInstagramWaveArc(cyclePhase: Float): WaveArcSpec {
    val wrapped = ((cyclePhase % 1f) + 1f) % 1f
    return if (wrapped < 0.5f) {
        val u = wrapped * 2f
        val eased = instagramSpeedCurve(u)
        WaveArcSpec(
            startDegClockwiseFrom12 = 0f,
            sweepDeg = 360f * eased,
            isFillPhase = true
        )
    } else {
        val u = (wrapped - 0.5f) * 2f
        val eased = instagramSpeedCurve(u)
        val trailDeg = 360f * eased
        WaveArcSpec(
            startDegClockwiseFrom12 = trailDeg,
            sweepDeg = (360f - trailDeg).coerceAtLeast(0f),
            isFillPhase = false
        )
    }
}

private data class OuterCallout(
    val wedge: DisplayWedge,
    val anchorDeg: Float,
    var badgeDeg: Float,
    val isFuture: Boolean,
    val isActive: Boolean,
    val isSelected: Boolean
) {
    val block: ScheduleBlock get() = wedge.block
}

private fun minsToDeg12(mins24: Int, isEnd: Boolean = false): Float {
    var mins12 = mins24 % 720
    if (isEnd && mins12 == 0 && mins24 > 0) mins12 = 720
    return (mins12 / 720f) * 360f - 90f
}

private fun polar(cx: Float, cy: Float, r: Float, deg: Float): Offset {
    val rad = (deg * PI / 180.0).toFloat()
    return Offset(cx + r * cos(rad), cy + r * sin(rad))
}

private const val INNER_ICON_MIN_SPAN_DEG = 24f

internal fun doesWedgeIconFitInside(spanDeg: Float): Boolean = spanDeg >= INNER_ICON_MIN_SPAN_DEG

private fun computeOuterCallouts(
    wedges: List<DisplayWedge>,
    selectedBlockId: String?
): List<OuterCallout> {
    val callouts = mutableListOf<OuterCallout>()
    wedges.forEach { wedge ->
        val startDeg = minsToDeg12(wedge.displayStartMins, false)
        val endDeg = minsToDeg12(wedge.displayEndMins, true)
        val spanDeg = endDeg - startDeg
        if (!doesWedgeIconFitInside(spanDeg) && spanDeg > 0.1f) {
            val midDeg = (startDeg + endDeg) / 2f
            val isSelected = selectedBlockId == wedge.block.id
            callouts += OuterCallout(wedge, midDeg, midDeg, wedge.isFuture, wedge.isActive, isSelected)
        }
    }
    callouts.sortBy { it.badgeDeg }
    val minGap = 20f
    repeat(3) {
        for (i in 1 until callouts.size) {
            val diff = callouts[i].badgeDeg - callouts[i - 1].badgeDeg
            if (diff < minGap) {
                val push = (minGap - diff) / 2f
                callouts[i - 1].badgeDeg -= push
                callouts[i].badgeDeg += push
            }
        }
    }
    return callouts
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HeroCoinClockSection(
    isPmSide: Boolean,
    nowHours24: Int,
    nowMinutes: Int,
    nowMins24: Int,
    amBlocks: List<ScheduleBlock>,
    pmBlocks: List<ScheduleBlock>,
    amWeather: List<WeatherSlot>,
    pmWeather: List<WeatherSlot>,
    selectedBlock: ScheduleBlock?,
    scheduleImpact: ScheduleImpact,
    bedtimeMins: Int,
    sleepBoundaryMins24: Int? = null,
    nowSecondsOverride: Float? = null,
    onToggleCoinFlip: () -> Unit,
    onOpenExpanded: (ClockPeriod) -> Unit,
    onSelectBlock: (ScheduleBlock) -> Unit,
    onDragBlockTo: (Int) -> Unit,
    onDropBlock: () -> Unit,
    onAdjustDuration: (Int) -> Unit,
    onResetPreview: () -> Unit,
    onDoneEditing: () -> Unit,
    modifier: Modifier = Modifier,
    clockSize: Dp = 254.dp,
    activeFocusBlock: ScheduleBlock? = null,
    onOpenFocusEntry: (() -> Unit)? = null,
    nowSeconds: Int = 0,
    isCurrentDay: Boolean = true,
    sleepIntervals: List<SleepClockArc> = emptyList(),
    focusSessionsByBlockId: Map<String, FocusSession> = emptyMap(),
    nowEpochMillis: Long = System.currentTimeMillis(),
    nowElapsedRealtimeMs: Long? = null,
    currentBootCount: Int? = null,
    zoneId: ZoneId = ZoneId.systemDefault(),
    displayDateKey: String? = null,
    spilloverBlocks: List<ScheduleBlock> = emptyList(),
    spilloverFocusSessions: Map<String, FocusSession> = emptyMap()
) {
    val activeFocusWedgeId = activeFocusBlock
        ?.takeIf { it.effectiveStatus == BlockExecutionStatus.IN_PROGRESS }
        ?.id
    val flipRotation by animateFloatAsState(
        targetValue = if (isPmSide) 180f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "coin_flip"
    )

    val amFaceConfig = buildClockDisplayConfig(
        facePeriod = ClockPeriod.AM,
        nowHours24 = nowHours24,
        nowMins24 = nowMins24,
        amBlocks = amBlocks,
        pmBlocks = pmBlocks,
        amWeather = amWeather,
        pmWeather = pmWeather,
        sleepBoundaryMins24 = sleepBoundaryMins24,
        nowMinutes = nowMinutes,
        nowSeconds = nowSeconds,
        isCurrentDay = isCurrentDay,
        sleepIntervals = sleepIntervals,
        focusSessionsByBlockId = focusSessionsByBlockId,
        nowEpochMillis = nowEpochMillis,
        nowElapsedRealtimeMs = nowElapsedRealtimeMs,
        currentBootCount = currentBootCount,
        zoneId = zoneId,
        displayDateKey = displayDateKey,
        spilloverBlocks = spilloverBlocks,
        spilloverFocusSessions = spilloverFocusSessions
    )
    val pmFaceConfig = buildClockDisplayConfig(
        facePeriod = ClockPeriod.PM,
        nowHours24 = nowHours24,
        nowMins24 = nowMins24,
        amBlocks = amBlocks,
        pmBlocks = pmBlocks,
        amWeather = amWeather,
        pmWeather = pmWeather,
        sleepBoundaryMins24 = sleepBoundaryMins24,
        nowMinutes = nowMinutes,
        nowSeconds = nowSeconds,
        isCurrentDay = isCurrentDay,
        sleepIntervals = sleepIntervals,
        focusSessionsByBlockId = focusSessionsByBlockId,
        nowEpochMillis = nowEpochMillis,
        nowElapsedRealtimeMs = nowElapsedRealtimeMs,
        currentBootCount = currentBootCount,
        zoneId = zoneId,
        displayDateKey = displayDateKey,
        spilloverBlocks = spilloverBlocks,
        spilloverFocusSessions = spilloverFocusSessions
    )
    val selectedWedge = selectedBlock?.let { blk ->
        val activeWedges = if (isPmSide) pmFaceConfig.wedges else amFaceConfig.wedges
        activeWedges.firstOrNull { it.block.id == blk.id && it.hasExecutedFocusSession }
            ?: (amFaceConfig.wedges + pmFaceConfig.wedges).firstOrNull { it.block.id == blk.id && it.hasExecutedFocusSession }
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(clockSize)
                .semantics {
                    contentDescription = "Analog schedule clock. Tap to flip between AM and PM halves."
                },
            contentAlignment = Alignment.Center
        ) {
            // Minute-angled luminous periwinkle glow behind the clock face
            AmbientMinuteGlow(
                minutes = nowMinutes,
                modifier = Modifier.size(clockSize * 0.905f)
            )

            if (flipRotation <= 90f) {
                AnalogScheduleClockFace(
                    displayConfig = amFaceConfig,
                    nowHours24 = nowHours24,
                    nowMinutes = nowMinutes,
                    nowMins24 = nowMins24,
                    nowSeconds = nowSeconds,
                    selectedBlockId = selectedBlock?.id,
                    highlightedWeatherIdx = null,
                    focusedBlockId = activeFocusWedgeId,
                    nowSecondsOverride = nowSecondsOverride,
                    onTapWeatherHalo = { onOpenExpanded(ClockPeriod.AM) },
                    onTapEmptyFace = {
                        if (selectedBlock != null) onDoneEditing() else onToggleCoinFlip()
                    },
                    onSelectBlock = onSelectBlock,
                    onDragBlockTo = onDragBlockTo,
                    onDropBlock = onDropBlock,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("analog_clock_am")
                        .graphicsLayer {
                            rotationY = flipRotation
                            cameraDistance = 14f * density
                        }
                )
            } else {
                AnalogScheduleClockFace(
                    displayConfig = pmFaceConfig,
                    nowHours24 = nowHours24,
                    nowMinutes = nowMinutes,
                    nowMins24 = nowMins24,
                    nowSeconds = nowSeconds,
                    selectedBlockId = selectedBlock?.id,
                    highlightedWeatherIdx = null,
                    focusedBlockId = activeFocusWedgeId,
                    nowSecondsOverride = nowSecondsOverride,
                    onTapWeatherHalo = { onOpenExpanded(ClockPeriod.PM) },
                    onTapEmptyFace = {
                        if (selectedBlock != null) onDoneEditing() else onToggleCoinFlip()
                    },
                    onSelectBlock = onSelectBlock,
                    onDragBlockTo = onDragBlockTo,
                    onDropBlock = onDropBlock,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("analog_clock_pm")
                        .graphicsLayer {
                            rotationY = flipRotation - 180f
                            cameraDistance = 14f * density
                        }
                )
            }

            // Minimal circular floating Focus Mode entry anchored at bottom-left corner
            if (onOpenFocusEntry != null) {
                val hasActiveFocus = activeFocusBlock != null
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .size(48.dp)
                        .testTag("manual_focus_button")
                        .clip(CircleShape)
                        .clickable(onClick = onOpenFocusEntry)
                        .semantics {
                            contentDescription = if (hasActiveFocus) {
                                "Resume active Focus Mode"
                            } else {
                                "Start manual Focus Mode"
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        modifier = Modifier.size(34.dp),
                        shape = CircleShape,
                        color = if (hasActiveFocus) InkNavy else CardWhite.copy(alpha = 0.96f),
                        border = BorderStroke(1.dp, if (hasActiveFocus) InkNavy else SoftBorderBlue),
                        shadowElevation = 4.dp
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.CenterFocusStrong,
                                contentDescription = if (hasActiveFocus) "Open Focus Mode" else "Start Focus Mode",
                                tint = if (hasActiveFocus) OnInkNavy else InkNavy,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // Minimal circular floating clock-rotation button anchored at the bottom-right corner
            val activePeriodLabel = if (isPmSide) pmFaceConfig.pillLabel else amFaceConfig.pillLabel
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(48.dp)
                    .testTag("coin_flip_pill")
                    .clip(CircleShape)
                    .clickable(onClick = onToggleCoinFlip)
                    .semantics {
                        contentDescription = "Rotate clock between AM and PM ($activePeriodLabel)"
                    },
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    modifier = Modifier.size(34.dp),
                    shape = CircleShape,
                    color = CardWhite.copy(alpha = 0.96f),
                    border = BorderStroke(1.dp, SoftBorderBlue),
                    shadowElevation = 4.dp
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded._360,
                            contentDescription = "Flip AM and PM",
                            tint = InkNavy,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // Selected Activity Duration Bar + Schedule Impact Bar
        SelectedActivityBar(
            selectedBlock = selectedBlock,
            scheduleImpact = scheduleImpact,
            bedtimeMins = bedtimeMins,
            onAdjustDuration = onAdjustDuration,
            onResetPreview = onResetPreview,
            onDoneEditing = onDoneEditing,
            selectedWedge = selectedWedge
        )

        // Compact Sleep Interval summary chip (strictly separate from Activity wedges).
        // If the sleep interval lies on the opposite AM/PM clock face, tapping flips to it.
        if (sleepIntervals.isNotEmpty() && selectedBlock == null) {
            val activeHasArc = if (isPmSide) {
                pmFaceConfig.visibleSleepArcs.isNotEmpty()
            } else {
                amFaceConfig.visibleSleepArcs.isNotEmpty()
            }
            val otherFaceLabel = if (isPmSide) {
                stringResource(R.string.sleep_clock_chip_flip_am)
            } else {
                stringResource(R.string.sleep_clock_chip_flip_pm)
            }
            SleepIntervalChip(
                sleepIntervals = sleepIntervals,
                showFlipHint = !activeHasArc,
                flipHintLabel = otherFaceLabel,
                onClick = if (!activeHasArc) onToggleCoinFlip else null
            )
        }
    }
}

@Composable
internal fun SleepIntervalChip(
    sleepIntervals: List<SleepClockArc>,
    showFlipHint: Boolean = false,
    flipHintLabel: String = "",
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (sleepIntervals.isEmpty()) return
    val sleepIndigo = Color(0xFF4A5BA8)
    val summaryText = remember(sleepIntervals) {
        val label = sleepIntervals.joinToString(" • ") { arc ->
            val start = formatMinutesOfDay(arc.startMins24)
            val end = if (arc.endMins24 >= 1440) "24:00" else formatMinutesOfDay(arc.endMins24)
            val dur = formatSleepDuration(arc.spanMins)
            "$start–$end ($dur)"
        }
        label
    }
    val clickMod = if (onClick != null) {
        Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
    } else {
        Modifier
    }
    Box(
        modifier = modifier
            .then(clickMod)
            .testTag("clock_sleep_interval_chip"),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = sleepIndigo.copy(alpha = 0.12f),
            border = BorderStroke(1.dp, sleepIndigo.copy(alpha = 0.36f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Bedtime,
                    contentDescription = stringResource(R.string.sleep_clock_chip_label),
                    tint = sleepIndigo,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "${stringResource(R.string.sleep_clock_chip_label)} $summaryText",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = sleepIndigo,
                    maxLines = 1
                )
                if (showFlipHint && flipHintLabel.isNotBlank()) {
                    Text(
                        text = "• $flipHintLabel",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = InkNavy,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun AmbientMinuteGlow(
    minutes: Int,
    modifier: Modifier = Modifier
) {
    val minDeg = (minutes / 60f) * 360f - 90f
    val rad = (minDeg * PI / 180.0).toFloat()
    val dx = cos(rad)
    val dy = sin(rad)
    Canvas(modifier = modifier) {
        val offset = Offset(dx * 6.dp.toPx(), dy * 6.dp.toPx())
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    GlowPeriwinkle.copy(alpha = 0.50f),
                    SkyAccent.copy(alpha = 0.20f),
                    Color.Transparent
                ),
                center = center + offset,
                radius = size.minDimension * 0.58f
            ),
            radius = size.minDimension * 0.58f,
            center = center + offset
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SelectedActivityBar(
    selectedBlock: ScheduleBlock?,
    scheduleImpact: ScheduleImpact,
    bedtimeMins: Int,
    onAdjustDuration: (Int) -> Unit,
    onResetPreview: () -> Unit,
    onDoneEditing: () -> Unit,
    selectedWedge: DisplayWedge? = null
) {
    AnimatedVisibility(visible = selectedBlock != null) {
        if (selectedBlock != null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = CardWhite,
                    border = BorderStroke(1.dp, SoftBorderBlue),
                    shadowElevation = 5.dp
                ) {
                    FlowRow(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        val isContinuation = selectedWedge?.isContinuationFromPrevDay == true
                        val wedgeHasAnyPause = selectedWedge != null &&
                            selectedWedge.hasExecutedFocusSession &&
                            (isContinuation ||
                                (selectedWedge.pausedMins ?: 0) > 0 ||
                                selectedWedge.isSessionPaused ||
                                selectedWedge.isSessionRunning ||
                                selectedWedge.focusSegments.any { it.kind == com.example.data.focus.FocusIntervalKind.PAUSE })
                        val headerText = if (wedgeHasAnyPause) {
                            val startLabel = (selectedWedge.actualStartMins?.let { formatDayMinsClock(it) } ?: selectedBlock.start) +
                                if (isContinuation) " (-1d)" else ""
                            val endLabel = selectedWedge.actualEndMins?.let {
                                formatDayMinsClock(it) +
                                    if (!isContinuation && (selectedWedge.crossesMidnight || it > 1440)) " (+1d)" else ""
                            } ?: selectedBlock.end
                            val plannedLabel = formatDurationShort(selectedWedge.plannedDurationMins ?: selectedBlock.durationMins)
                            "${selectedBlock.label} • $startLabel–$endLabel (Planned $plannedLabel)"
                        } else {
                            "${selectedBlock.label} • ${selectedBlock.start}–${selectedBlock.end} (${formatDurationShort(selectedBlock.durationMins)})"
                        }
                        Text(
                            text = headerText,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = InkNavy,
                            modifier = Modifier.align(Alignment.CenterVertically)
                        )
                        if (!isContinuation) {
                            MiniActionChip("-15m", testTag = "duration_minus_15") { onAdjustDuration(-15) }
                            MiniActionChip("-1m", testTag = "duration_minus_1") { onAdjustDuration(-1) }
                            MiniActionChip("+1m", testTag = "duration_plus_1") { onAdjustDuration(1) }
                            MiniActionChip("+15m", testTag = "duration_plus_15") { onAdjustDuration(15) }
                            if (scheduleImpact.modified) {
                                MiniActionChip("Reset", testTag = "duration_reset", onClick = onResetPreview)
                            }
                        }
                        Surface(
                            modifier = Modifier
                                .testTag("duration_done")
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(onClick = onDoneEditing),
                            shape = RoundedCornerShape(10.dp),
                            color = InkNavy
                        ) {
                            Text(
                                text = "Done",
                                style = MaterialTheme.typography.labelSmall,
                                color = OnInkNavy,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                val isSleepBoundaryBlock = com.example.data.repository.NighttimeSleepResolver.isNighttimeSleepCandidate(selectedBlock)
                val wallLabel = when {
                    selectedBlock.period == ClockPeriod.AM -> "12:00"
                    isSleepBoundaryBlock -> "24:00"
                    else -> minsToHHMM(bedtimeMins)
                }
                val parts = buildList {
                    if (scheduleImpact.shifted > 0) add("${scheduleImpact.shifted} shifted")
                    if (scheduleImpact.trimmed > 0) add("${scheduleImpact.trimmed} trimmed")
                    if (scheduleImpact.dropped > 0) add("${scheduleImpact.dropped} dropped")
                }
                val isOverlapping = scheduleImpact.overlappingCount > 0
                val showExecutedFocusSummary = selectedWedge != null &&
                    selectedWedge.hasExecutedFocusSession &&
                    (selectedWedge.isContinuationFromPrevDay ||
                        (selectedWedge.pausedMins ?: 0) > 0 ||
                        selectedWedge.isSessionPaused ||
                        selectedWedge.isSessionRunning ||
                        selectedWedge.focusSegments.any { it.kind == com.example.data.focus.FocusIntervalKind.PAUSE })
                val impactStr = when {
                    isOverlapping -> "Overlapping ${scheduleImpact.overlappingCount} activity • Release to Split or Move"
                    isSleepBoundaryBlock && parts.isEmpty() -> "Sleep boundary • ${selectedBlock.start}"
                    showExecutedFocusSummary && parts.isEmpty() -> formatExecutedFocusSummary(selectedWedge)
                    parts.isNotEmpty() -> "Wall $wallLabel • ${parts.joinToString(", ")}"
                    else -> "Wall $wallLabel • On schedule"
                }

                Surface(
                    shape = CircleShape,
                    color = if (isOverlapping) MatteCoral.copy(alpha = 0.22f) else CardWhite.copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, if (isOverlapping) MatteCoral else SoftBorderBlue),
                    shadowElevation = 3.dp
                ) {
                    Text(
                        text = impactStr,
                        style = MaterialTheme.typography.labelSmall,
                        color = InkNavy,
                        modifier = Modifier
                            .testTag("selected_activity_impact_text")
                            .padding(horizontal = 12.dp, vertical = 3.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniActionChip(label: String, testTag: String, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .testTag(testTag)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = SurfaceContainer,
        border = BorderStroke(1.dp, SoftBorderBlue)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = InkNavy,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

@Composable
internal fun AnalogScheduleClockFace(
    displayConfig: ClockDisplayConfig,
    nowHours24: Int,
    nowMinutes: Int,
    nowMins24: Int,
    selectedBlockId: String?,
    highlightedWeatherIdx: Int?,
    onTapWeatherHalo: (Int) -> Unit,
    onTapEmptyFace: () -> Unit,
    onSelectBlock: (ScheduleBlock) -> Unit,
    onDragBlockTo: (Int) -> Unit,
    onDropBlock: () -> Unit,
    modifier: Modifier = Modifier,
    focusedBlockId: String? = null,
    showWeatherHalo: Boolean = true,
    nowSecondsOverride: Float? = null,
    wavePhaseOverride: Float? = null,
    nowSeconds: Int = 0
) {
    val currentWedges by rememberUpdatedState(displayConfig.wedges)
    val currentWeather by rememberUpdatedState(displayConfig.weatherSlots)
    val currentSelectedId by rememberUpdatedState(selectedBlockId)
    val currentOnTapWeatherHalo by rememberUpdatedState(onTapWeatherHalo)
    val currentOnTapEmptyFace by rememberUpdatedState(onTapEmptyFace)
    val currentOnSelectBlock by rememberUpdatedState(onSelectBlock)
    val currentOnDragBlockTo by rememberUpdatedState(onDragBlockTo)
    val currentOnDropBlock by rememberUpdatedState(onDropBlock)
    val period = displayConfig.period

    val activeFocusWedge = remember(displayConfig.wedges, focusedBlockId) {
        focusedBlockId?.let { id -> displayConfig.wedges.firstOrNull { it.block.id == id } }
    }
    val nonFocusedWedges = remember(displayConfig.wedges, activeFocusWedge) {
        if (activeFocusWedge == null) displayConfig.wedges
        else displayConfig.wedges.filter { it.block.id != activeFocusWedge.block.id }
    }
    val hasFocusBlur = activeFocusWedge != null

    val needsInfiniteClock = displayConfig.showHands && (nowSecondsOverride == null || wavePhaseOverride == null)
    val liveMotion = if (needsInfiniteClock) {
        val infiniteTransition = rememberInfiniteTransition(label = "clock_live_motion")
        val secLoop = infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 60f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 60_000, easing = LinearEasing)
            ),
            label = "clock_seconds_loop"
        )
        val waveLoop = infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = LinearEasing)
            ),
            label = "external_icon_wave"
        )
        secLoop to waveLoop
    } else {
        null
    }
    val dialSecondTick by remember(liveMotion) {
        derivedStateOf { liveMotion?.first?.value?.toInt() ?: 0 }
    }

    BoxWithConstraints(modifier = modifier, contentAlignment = Alignment.Center) {
        val dialSize = maxWidth
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(period, isMorningSplitAmPmLayout(nowHours24, nowMinutes, nowSeconds), showWeatherHalo) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val scale = size.width / 260f
                        val cx = 130f * scale
                        val cy = 130f * scale
                        val dx = (down.position.x - cx) / scale
                        val dy = (down.position.y - cy) / scale
                        val dist = hypot(dx, dy)
                        val pointerDeg = (atan2(dy, dx) * 180.0 / PI).toFloat()

                        val dialOuterUnits = if (showWeatherHalo) 96f else 100f
                        val badgeOrbitUnits = dialOuterUnits + (if (showWeatherHalo) 19f else 18.5f)

                        val orderedWedges = currentWedges.sortedByDescending {
                            if (it.block.id == currentSelectedId) 1 else 0
                        }
                        val callouts = computeOuterCallouts(currentWedges, currentSelectedId)
                            .sortedByDescending { if (it.isSelected) 1 else 0 }
                        var hitBlock: ScheduleBlock? = null

                        // Check outer badges first (selected topmost)
                        for (c in callouts) {
                            val badgeCenter = polar(130f, 130f, badgeOrbitUnits, c.badgeDeg)
                            if (hypot(130f + dx - badgeCenter.x, 130f + dy - badgeCenter.y) <= 15f) {
                                hitBlock = c.block
                                break
                            }
                        }

                        // Check inner wedges (selected topmost)
                        if (hitBlock == null && dist <= dialOuterUnits) {
                            var normDeg = pointerDeg
                            while (normDeg < -90f) normDeg += 360f
                            while (normDeg >= 270f) normDeg -= 360f
                            hitBlock = orderedWedges.firstOrNull { wedge ->
                                val sDeg = minsToDeg12(wedge.displayStartMins, false)
                                val eDeg = minsToDeg12(wedge.displayEndMins, true)
                                normDeg in sDeg..eDeg
                            }?.block
                        }

                        if (hitBlock != null) {
                            down.consume()
                            val hitWedge = currentWedges.firstOrNull { it.block.id == hitBlock.id }
                            currentOnSelectBlock(hitBlock)
                            if (hitWedge?.isContinuationFromPrevDay == true) {
                                return@awaitEachGesture
                            }
                            val startOrigM = hitBlock.startMins
                            var prevPointerDeg = pointerDeg
                            var cumulativeDeltaDeg = 0f
                            var dragged = false

                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    if (dragged) {
                                        currentOnDropBlock()
                                    }
                                    break
                                }
                                val curDx = (change.position.x - cx) / scale
                                val curDy = (change.position.y - cy) / scale
                                if (hypot(curDx - dx, curDy - dy) > 4f) {
                                    dragged = true
                                }
                                if (dragged) {
                                    change.consume()
                                    val curDeg = (atan2(curDy, curDx) * 180.0 / PI).toFloat()
                                    var stepDeg = curDeg - prevPointerDeg
                                    while (stepDeg > 180f) stepDeg -= 360f
                                    while (stepDeg < -180f) stepDeg += 360f
                                    cumulativeDeltaDeg += stepDeg
                                    prevPointerDeg = curDeg
                                    val rawDeltaMins = (cumulativeDeltaDeg / 360f) * 720f
                                    val snappedDelta = ((rawDeltaMins / 5f).roundToInt()) * 5
                                    currentOnDragBlockTo(startOrigM + snappedDelta)
                                }
                            }
                        } else {
                            // Wait for release without drag to classify tap
                            var moved = false
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                val curDx = (change.position.x - cx) / scale
                                val curDy = (change.position.y - cy) / scale
                                if (hypot(curDx - dx, curDy - dy) > 8f) moved = true
                                if (!change.pressed) {
                                    if (!moved) {
                                        if (showWeatherHalo && dist in dialOuterUnits..130f) {
                                            var normDeg = pointerDeg
                                            while (normDeg < -90f) normDeg += 360f
                                            while (normDeg >= 270f) normDeg -= 360f
                                            val wIdx = currentWeather.indexOfFirst { slot ->
                                                val sDeg = minsToDeg12(toMins24(slot.startTime), false)
                                                val eDeg = minsToDeg12(toMins24(slot.endTime), true)
                                                normDeg in sDeg..eDeg
                                            }.coerceAtLeast(0)
                                            currentOnTapWeatherHalo(wIdx)
                                        } else if (dist <= dialOuterUnits) {
                                            currentOnTapEmptyFace()
                                        }
                                    }
                                    break
                                }
                            }
                        }
                    }
                }
        ) {
            @Suppress("UNUSED_EXPRESSION")
            com.example.icons.IconVectorCache.revision.intValue
            val scale = size.width / 260f
            val cx = 130f * scale
            val cy = 130f * scale
            val rOuter = (if (showWeatherHalo) 96f else 100f) * scale
            val dialScale = rOuter / 96f

            if (showWeatherHalo) {
                val rHaloInner = 96.5f * scale
                val rHaloOuter = 127f * scale

                // 1. Soft Luminous Weather Halo Ring
                displayConfig.weatherSlots.forEachIndexed { idx, slot ->
                    val startDeg = minsToDeg12(toMins24(slot.startTime), false)
                    val endDeg = minsToDeg12(toMins24(slot.endTime), true)
                    val isHighlighted = highlightedWeatherIdx == idx

                    val p1 = polar(cx, cy, rHaloOuter, startDeg)
                    val p3 = polar(cx, cy, rHaloInner, endDeg)
                    val arcPath = Path().apply {
                        moveTo(p1.x, p1.y)
                        arcTo(
                            Rect(cx - rHaloOuter, cy - rHaloOuter, cx + rHaloOuter, cy + rHaloOuter),
                            startDeg,
                            endDeg - startDeg,
                            false
                        )
                        lineTo(p3.x, p3.y)
                        arcTo(
                            Rect(cx - rHaloInner, cy - rHaloInner, cx + rHaloInner, cy + rHaloInner),
                            endDeg,
                            -(endDeg - startDeg),
                            false
                        )
                        close()
                    }
                    val slotColor = Color(slot.fillHex)
                    drawPath(arcPath, color = slotColor.copy(alpha = if (isHighlighted) 0.34f else 0.16f))
                    drawPath(
                        arcPath,
                        color = Color.White.copy(alpha = if (isHighlighted) 0.90f else 0.72f),
                        style = Stroke(width = (if (isHighlighted) 1.8f else 1.2f) * scale)
                    )

                    val midDeg = (startDeg + endDeg) / 2f
                    val gPos = polar(cx, cy, 113f * scale, midDeg)
                    with(SketchDraw) {
                        drawWeatherGlyph(
                            condition = slot.condition,
                            center = gPos,
                            scale = 0.90f * scale,
                            strokeColor = InkMuted.copy(alpha = if (isHighlighted) 0.95f else 0.70f)
                        )
                    }
                }

                // Soft outer halo rim
                drawCircle(
                    color = CardWhite.copy(alpha = 0.75f),
                    radius = rHaloOuter,
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.4f * scale)
                )
            }

            // 2. Clock Face Luminous White Circle
            drawCircle(
                color = CardWhite.copy(alpha = 0.90f),
                radius = rOuter,
                center = Offset(cx, cy)
            )

            // Subtle vertical 12-6 meridian line on split AM/PM faces
            if (displayConfig.leftLabel != null && displayConfig.rightLabel != null) {
                drawLine(
                    color = InkMuted.copy(alpha = 0.25f),
                    start = Offset(cx, cy - rOuter + 8f * dialScale),
                    end = Offset(cx, cy + rOuter - 8f * dialScale),
                    strokeWidth = 1f * dialScale,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f * dialScale, 4f * dialScale))
                )
            }

            // Base outer ring behind wedges so empty gaps keep the crisp rim while wedge arcs override dashed vs solid
            drawCircle(
                color = InkNavy.copy(alpha = 0.72f),
                radius = rOuter,
                center = Offset(cx, cy),
                style = Stroke(width = 1.5f * dialScale)
            )

            // 12-hour Tick Marks (kept crisp on base dial)
            for (h in 0 until 12) {
                val deg = (h / 12f) * 360f - 90f
                val isMajor = h % 3 == 0
                val p1 = polar(cx, cy, rOuter - (if (isMajor) 8f else 4.5f) * dialScale, deg)
                val p2 = polar(cx, cy, rOuter, deg)
                drawLine(
                    color = InkNavy.copy(alpha = if (isMajor) 0.85f else 0.42f),
                    start = p1,
                    end = p2,
                    strokeWidth = (if (isMajor) 1.8f else 1.1f) * dialScale,
                    cap = StrokeCap.Round
                )
            }

            // Estimated Sleep Interval Bands (strictly separate from activities; drawn behind wedges)
            if (displayConfig.visibleSleepArcs.isNotEmpty()) {
                displayConfig.visibleSleepArcs.forEach { arc ->
                    drawSleepIntervalBand(
                        cx = cx,
                        cy = cy,
                        rOuter = rOuter,
                        scale = dialScale,
                        arc = arc
                    )
                }
            }

            // Sleep Boundary Marker (auto-synced from primary nighttime sleep start time)
            displayConfig.visibleSleepBoundaryMins24?.let { boundaryMins ->
                drawSleepBoundaryMarker(
                    cx = cx,
                    cy = cy,
                    rOuter = rOuter,
                    scale = dialScale,
                    boundaryMins24 = boundaryMins
                )
            }
        }

        // Layer 2: Non-focused Schedule Wedges, Inner Icons & Outer Callouts
        // Blurred ~80% while Focus Mode is active on this dial so the focused activity stands out cleanly
        val secondaryBlurModifier = if (hasFocusBlur) {
            Modifier
                .fillMaxSize()
                .blur(radius = 8.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
                .graphicsLayer { alpha = 0.56f }
        } else {
            Modifier.fillMaxSize()
        }
        Canvas(modifier = secondaryBlurModifier) {
            @Suppress("UNUSED_EXPRESSION")
            com.example.icons.IconVectorCache.revision.intValue
            val scale = size.width / 260f
            val cx = 130f * scale
            val cy = 130f * scale
            val rOuter = (if (showWeatherHalo) 96f else 100f) * scale
            val dialScale = rOuter / 96f
            val badgeRingOffset = (if (showWeatherHalo) 19f else 18.5f) * scale

            @Suppress("UNUSED_EXPRESSION")
            dialSecondTick
            val dialInstant = resolveEffectiveClockInstant(
                nowHours24 = nowHours24,
                nowMinutes = nowMinutes,
                nowMins24 = nowMins24,
                nowSecondsOverride = nowSecondsOverride
            )

            // Schedule Wedges with progressive hour-hand completion (Before / Passing / Finalized)
            val layeredWedges = nonFocusedWedges.sortedBy {
                if (it.block.id == selectedBlockId) 1 else 0
            }
            layeredWedges.forEach { wedge ->
                val block = wedge.block
                val startDeg = minsToDeg12(wedge.displayStartMins, false)
                val endDeg = minsToDeg12(wedge.displayEndMins, true)
                val isSelected = selectedBlockId == block.id
                val completion = computeWedgeCompletionFraction(
                    wedge = wedge,
                    facePeriod = displayConfig.period,
                    nowHours24 = nowHours24,
                    handMins24Float = dialInstant.handMins24Float,
                    nowMinutes = nowMinutes,
                    nowSeconds = nowSeconds
                )
                if (wedge.hasExecutedFocusSession && wedge.focusSegments.isNotEmpty()) {
                    drawSegmentedFocusSector(
                        cx = cx,
                        cy = cy,
                        rOuter = rOuter,
                        scale = dialScale,
                        wedge = wedge,
                        fill = block.fillColor,
                        isSelected = isSelected,
                        completionFraction = completion,
                        isFocusedSlice = false
                    )
                } else {
                    drawProgressiveScheduleWedge(
                        cx = cx,
                        cy = cy,
                        rOuter = rOuter,
                        scale = dialScale,
                        startDeg = startDeg,
                        endDeg = endDeg,
                        fill = block.fillColor,
                        completionFraction = completion,
                        isSelected = isSelected,
                        isMissed = wedge.isMissed
                    )
                }
            }

            // Re-draw crisp tick marks above non-blurred wedges when NOT in focus blur
            if (!hasFocusBlur) {
                for (h in 0 until 12) {
                    val deg = (h / 12f) * 360f - 90f
                    val isMajor = h % 3 == 0
                    val p1 = polar(cx, cy, rOuter - (if (isMajor) 8f else 4.5f) * dialScale, deg)
                    val p2 = polar(cx, cy, rOuter, deg)
                    drawLine(
                        color = InkNavy.copy(alpha = if (isMajor) 0.85f else 0.42f),
                        start = p1,
                        end = p2,
                        strokeWidth = (if (isMajor) 1.8f else 1.1f) * dialScale,
                        cap = StrokeCap.Round
                    )
                }
            }

            // Inner Icons for >= 24 deg wedges
            layeredWedges.forEach { wedge ->
                val block = wedge.block
                val startDeg = minsToDeg12(wedge.displayStartMins, false)
                val endDeg = minsToDeg12(wedge.displayEndMins, true)
                val spanDeg = endDeg - startDeg
                if (doesWedgeIconFitInside(spanDeg)) {
                    val midDeg = (startDeg + endDeg) / 2f
                    val iconPos = polar(cx, cy, rOuter * 0.646f, midDeg)
                    val isSelected = selectedBlockId == block.id
                    val completion = computeWedgeCompletionFraction(
                        wedge = wedge,
                        facePeriod = displayConfig.period,
                        nowHours24 = nowHours24,
                        handMins24Float = dialInstant.handMins24Float,
                        nowMinutes = nowMinutes,
                        nowSeconds = nowSeconds
                    )
                    val iconAlpha = when {
                        wedge.isMissed -> if (isSelected) 0.72f else 0.42f
                        isSelected -> 0.92f
                        else -> 0.56f + 0.36f * completion
                    }
                    val iconStroke = (if (isSelected) 1.85f else (1.5f + 0.35f * completion)) * dialScale
                    with(SketchDraw) {
                        drawBlockIcon(
                            icon = block.icon,
                            center = iconPos,
                            scale = 1.0f * dialScale,
                            strokeColor = InkNavy.copy(alpha = iconAlpha),
                            strokeWidth = iconStroke
                        )
                    }
                }
            }

            // Outer Callouts for < 24 deg wedges
            val callouts = computeOuterCallouts(nonFocusedWedges, selectedBlockId)
                .sortedBy { if (it.isSelected) 1 else 0 }
            callouts.forEach { c ->
                val completion = computeWedgeCompletionFraction(
                    wedge = c.wedge,
                    facePeriod = displayConfig.period,
                    nowHours24 = nowHours24,
                    handMins24Float = dialInstant.handMins24Float,
                    nowMinutes = nowMinutes,
                    nowSeconds = nowSeconds
                )
                drawOuterCallout(
                    callout = c,
                    cx = cx,
                    cy = cy,
                    anchorRadius = rOuter,
                    rOuter = rOuter,
                    badgeRingOffset = badgeRingOffset,
                    scale = scale,
                    completion = completion
                )
            }
        }

        // Layer 3: Crisp Protruding Pizza-Slice Sector for Active Focus Mode Activity
        if (activeFocusWedge != null) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                @Suppress("UNUSED_EXPRESSION")
                com.example.icons.IconVectorCache.revision.intValue
                val scale = size.width / 260f
                val cx = 130f * scale
                val cy = 130f * scale
                val rOuter = (if (showWeatherHalo) 96f else 100f) * scale
                val rPizza = rOuter + 11.5f * scale
                val badgeRingOffset = (if (showWeatherHalo) 19f else 18.5f) * scale

                @Suppress("UNUSED_EXPRESSION")
                dialSecondTick
                val dialInstant = resolveEffectiveClockInstant(
                    nowHours24 = nowHours24,
                    nowMinutes = nowMinutes,
                    nowMins24 = nowMins24,
                    nowSecondsOverride = nowSecondsOverride
                )
                val completion = computeWedgeCompletionFraction(
                    wedge = activeFocusWedge,
                    facePeriod = displayConfig.period,
                    nowHours24 = nowHours24,
                    handMins24Float = dialInstant.handMins24Float,
                    nowMinutes = nowMinutes,
                    nowSeconds = nowSeconds
                )
                drawFocusedPizzaSliceWedge(
                    cx = cx,
                    cy = cy,
                    rOuter = rOuter,
                    rPizza = rPizza,
                    scale = scale,
                    wedge = activeFocusWedge,
                    completionFraction = completion
                )

                val startDeg = minsToDeg12(activeFocusWedge.displayStartMins, false)
                val endDeg = minsToDeg12(activeFocusWedge.displayEndMins, true)
                val spanDeg = endDeg - startDeg
                if (!doesWedgeIconFitInside(spanDeg)) {
                    val callout = computeOuterCallouts(listOf(activeFocusWedge), null).firstOrNull()
                    if (callout != null) {
                        drawOuterCallout(
                            callout = callout,
                            cx = cx,
                            cy = cy,
                            anchorRadius = rPizza,
                            rOuter = rOuter,
                            badgeRingOffset = badgeRingOffset,
                            scale = scale,
                            completion = completion,
                            forceFocusedStyle = true
                        )
                    }
                }
            }
        }

        // 8. Live Dynamic Overlay: decorative Instagram-style external icon wave + realistic ticking hands
        if (displayConfig.showHands) {
            LiveClockHandsAndWaveOverlay(
                displayConfig = displayConfig,
                selectedBlockId = selectedBlockId,
                focusedBlockId = activeFocusWedge?.block?.id,
                showWeatherHalo = showWeatherHalo,
                nowHours24 = nowHours24,
                nowMinutes = nowMinutes,
                nowMins24 = nowMins24,
                nowSeconds = nowSeconds,
                nowSecondsOverride = nowSecondsOverride,
                wavePhaseOverride = wavePhaseOverride,
                secondLoopState = liveMotion?.first,
                waveLoopState = liveMotion?.second,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("clock_hands_overlay")
            )
        }

        // AM / PM watermark text inside the lower clock quadrant(s)
        if (displayConfig.leftLabel != null && displayConfig.rightLabel != null) {
            Text(
                text = displayConfig.leftLabel,
                style = MaterialTheme.typography.labelMedium,
                color = InkMuted.copy(alpha = 0.65f),
                modifier = Modifier.offset(x = -dialSize * 0.14f, y = dialSize * 0.12f)
            )
            Text(
                text = displayConfig.rightLabel,
                style = MaterialTheme.typography.labelMedium,
                color = InkMuted.copy(alpha = 0.65f),
                modifier = Modifier.offset(x = dialSize * 0.14f, y = dialSize * 0.12f)
            )
        } else if (displayConfig.centerWatermark != null) {
            Text(
                text = displayConfig.centerWatermark,
                style = MaterialTheme.typography.titleMedium,
                color = InkMuted.copy(alpha = 0.50f),
                modifier = Modifier.offset(y = dialSize * 0.14f)
            )
        }
    }
}

@Composable
private fun LiveClockHandsAndWaveOverlay(
    displayConfig: ClockDisplayConfig,
    selectedBlockId: String?,
    focusedBlockId: String?,
    showWeatherHalo: Boolean,
    nowHours24: Int,
    nowMinutes: Int,
    nowMins24: Int,
    nowSeconds: Int,
    nowSecondsOverride: Float?,
    wavePhaseOverride: Float?,
    secondLoopState: androidx.compose.runtime.State<Float>?,
    waveLoopState: androidx.compose.runtime.State<Float>?,
    modifier: Modifier = Modifier
) {
    val callouts = remember(displayConfig.wedges, selectedBlockId, focusedBlockId) {
        val visibleWedges = if (focusedBlockId == null) displayConfig.wedges
        else displayConfig.wedges.filter { it.block.id == focusedBlockId }
        computeOuterCallouts(visibleWedges, selectedBlockId)
    }

    Canvas(modifier = modifier) {
        // Trigger lightweight 60fps draw-phase invalidation only in this overlay Canvas
        @Suppress("UNUSED_EXPRESSION")
        secondLoopState?.value
        @Suppress("UNUSED_EXPRESSION")
        waveLoopState?.value

        val scale = size.width / 260f
        val cx = 130f * scale
        val cy = 130f * scale
        val rOuter = (if (showWeatherHalo) 96f else 100f) * scale
        val dialScale = rOuter / 96f
        val badgeRingOffset = (if (showWeatherHalo) 19f else 18.5f) * scale

        val instant = resolveEffectiveClockInstant(
            nowHours24 = nowHours24,
            nowMinutes = nowMinutes,
            nowMins24 = nowMins24,
            nowSecondsOverride = nowSecondsOverride
        )

        // 1. Purely decorative Instagram-style wave for external icons whose hour hand is currently inside
        val cyclePhase = wavePhaseOverride ?: waveLoopState?.value ?: 0f
        val waveArc = computeInstagramWaveArc(cyclePhase)
        if (waveArc.sweepDeg > 0.5f) {
            callouts.forEach { c ->
                val completion = computeWedgeCompletionFraction(
                    wedge = c.wedge,
                    facePeriod = displayConfig.period,
                    nowHours24 = nowHours24,
                    handMins24Float = instant.handMins24Float,
                    nowMinutes = nowMinutes,
                    nowSeconds = nowSeconds
                )
                val isHourHandPassing = !c.wedge.isMissed && completion > 0.0001f && completion < 0.9999f
                if (isHourHandPassing) {
                    val pBadge = polar(cx, cy, rOuter + badgeRingOffset, c.badgeDeg)
                    val badgeR = (if (showWeatherHalo) 10.5f else 10.0f) * scale
                    drawArc(
                        color = InkNavy.copy(alpha = 0.94f),
                        startAngle = -90f + waveArc.startDegClockwiseFrom12,
                        sweepAngle = waveArc.sweepDeg,
                        useCenter = false,
                        topLeft = Offset(pBadge.x - badgeR, pBadge.y - badgeR),
                        size = Size(badgeR * 2f, badgeR * 2f),
                        style = Stroke(
                            width = (if (c.isSelected) 2.1f else 1.85f) * scale,
                            cap = StrokeCap.Round
                        )
                    )
                }
            }
        }

        // 2. Clock Hands synchronized with exact time + discrete ticking second hand
        val tickingSec = computeTickingSecondPosition(instant.secondInt, instant.nanoOfSecond)
        val minWithSeconds = instant.minutes + instant.secondInt / 60f
        val hourDeg = ((instant.hours12 + minWithSeconds / 60f) / 12f) * 360f - 90f
        val minDeg = (minWithSeconds / 60f) * 360f - 90f
        val secDeg = (tickingSec / 60f) * 360f - 90f

        // Hour hand
        val hTail = polar(cx, cy, -10f * dialScale, hourDeg)
        val hTip = polar(cx, cy, 50f * dialScale, hourDeg)
        drawLine(InkNavy, hTail, hTip, strokeWidth = 3.6f * dialScale, cap = StrokeCap.Round)

        // Minute hand
        val mTail = polar(cx, cy, -14f * dialScale, minDeg)
        val mTip = polar(cx, cy, 74f * dialScale, minDeg)
        drawLine(InkNavy, mTail, mTip, strokeWidth = 2.0f * dialScale, cap = StrokeCap.Round)

        // Center pivot ring behind second hand
        drawCircle(color = InkNavy, radius = 4.6f * dialScale, center = Offset(cx, cy))
        drawCircle(
            color = CardWhite,
            radius = 4.6f * dialScale,
            center = Offset(cx, cy),
            style = Stroke(width = 1.5f * dialScale)
        )

        // Minimal, realistic discrete ticking second hand (purely visual, no sound)
        val sTail = polar(cx, cy, -16f * dialScale, secDeg)
        val sTip = polar(cx, cy, 84f * dialScale, secDeg)
        drawLine(
            color = MatteCoral,
            start = sTail,
            end = sTip,
            strokeWidth = 1.25f * dialScale,
            cap = StrokeCap.Round
        )
        drawCircle(color = MatteCoral, radius = 2.5f * dialScale, center = Offset(cx, cy))
        drawCircle(color = CardWhite, radius = 1.0f * dialScale, center = Offset(cx, cy))
    }
}

private fun DrawScope.drawOuterCallout(
    callout: OuterCallout,
    cx: Float,
    cy: Float,
    anchorRadius: Float,
    rOuter: Float,
    badgeRingOffset: Float,
    scale: Float,
    completion: Float,
    forceFocusedStyle: Boolean = false
) {
    val isMissed = callout.wedge.isMissed
    val isPassing = !isMissed && completion > 0.0001f && completion < 0.9999f
    val isFinalized = !isMissed && completion >= 0.9999f
    val showAsSelected = callout.isSelected && !forceFocusedStyle

    val pAnchor = polar(cx, cy, anchorRadius, callout.anchorDeg)
    val elbowRadius = max(anchorRadius + 3.5f * scale, rOuter + 8f * scale)
    val pElbow = polar(cx, cy, elbowRadius, callout.anchorDeg)
    val pBadge = polar(cx, cy, rOuter + badgeRingOffset, callout.badgeDeg)

    val leaderDash = if (!isFinalized && !showAsSelected && !isMissed) {
        PathEffect.dashPathEffect(floatArrayOf(3f * scale, 2f * scale))
    } else null
    val alpha = when {
        isMissed -> if (showAsSelected) 0.65f else 0.36f
        showAsSelected || isFinalized -> 0.92f
        isPassing -> 0.84f
        else -> 0.65f
    }

    val leader = Path().apply {
        moveTo(pAnchor.x, pAnchor.y)
        lineTo(pElbow.x, pElbow.y)
        lineTo(pBadge.x, pBadge.y)
    }
    drawPath(
        path = leader,
        color = InkNavy.copy(alpha = alpha),
        style = Stroke(
            width = (if (showAsSelected || isFinalized) 1.55f else 1.15f) * scale,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
            pathEffect = leaderDash
        )
    )
    drawCircle(
        color = InkNavy.copy(alpha = alpha),
        radius = (if (showAsSelected || isFinalized) 2.5f else 1.8f) * scale,
        center = pAnchor
    )

    val badgeAlpha = when {
        isMissed -> 0.55f
        isFinalized || isPassing || showAsSelected -> 1f
        else -> 0.78f
    }
    val fillOpacity = when {
        isMissed -> 0.14f
        isFinalized || showAsSelected -> 0.46f
        isPassing -> 0.40f
        else -> 0.24f
    }
    val badgeRadius = (if (anchorRadius > rOuter) 10.0f else 10.5f) * scale
    drawCircle(color = CardWhite, radius = badgeRadius, center = pBadge)
    drawCircle(
        color = callout.block.fillColor.copy(alpha = fillOpacity * badgeAlpha),
        radius = (badgeRadius - 1.5f * scale).coerceAtLeast(1f),
        center = pBadge
    )

    val ringDash = if (!isFinalized && !isMissed) {
        PathEffect.dashPathEffect(floatArrayOf(2.8f * scale, 2.2f * scale))
    } else null
    val ringAlpha = when {
        isMissed -> 0.42f
        isFinalized -> 0.90f
        isPassing -> 0.52f
        showAsSelected -> 0.88f
        else -> 0.72f
    }
    drawCircle(
        color = InkNavy.copy(alpha = badgeAlpha * ringAlpha),
        radius = badgeRadius,
        center = pBadge,
        style = Stroke(
            width = (if (isFinalized || showAsSelected) 1.75f else 1.25f) * scale,
            pathEffect = ringDash
        )
    )

    val iconAlpha = when {
        isMissed -> 0.44f
        isFinalized || isPassing || showAsSelected -> 0.90f
        else -> 0.68f
    }
    with(SketchDraw) {
        drawBlockIcon(
            icon = callout.block.icon,
            center = pBadge,
            scale = 0.80f * scale,
            strokeColor = InkNavy.copy(alpha = iconAlpha),
            strokeWidth = (if (isFinalized || showAsSelected) 1.65f else 1.45f) * scale
        )
    }
}

private fun DrawScope.drawSleepBoundaryMarker(
    cx: Float,
    cy: Float,
    rOuter: Float,
    scale: Float,
    boundaryMins24: Int
) {
    val deg = minsToDeg12(boundaryMins24, isEnd = false)
    val innerPt = polar(cx, cy, 20f * scale, deg)
    val rimPt = polar(cx, cy, rOuter, deg)
    val outerPt = polar(cx, cy, rOuter + 5.5f * scale, deg)

    drawLine(
        color = InkNavy.copy(alpha = 0.72f),
        start = innerPt,
        end = outerPt,
        strokeWidth = 1.8f * scale,
        cap = StrokeCap.Round,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.2f * scale, 2.8f * scale))
    )

    drawCircle(color = CardWhite, radius = 6.2f * scale, center = rimPt)
    drawCircle(color = PastelPeriwinkle.copy(alpha = 0.65f), radius = 5.0f * scale, center = rimPt)
    drawCircle(
        color = InkNavy,
        radius = 6.2f * scale,
        center = rimPt,
        style = Stroke(width = 1.4f * scale)
    )
    // Minimal crescent accent inside rim node
    drawCircle(
        color = InkNavy,
        radius = 2.6f * scale,
        center = Offset(rimPt.x - 0.5f * scale, rimPt.y)
    )
    drawCircle(
        color = CardWhite,
        radius = 2.1f * scale,
        center = Offset(rimPt.x + 1.0f * scale, rimPt.y - 0.7f * scale)
    )
}

/**
 * Draws a calm, translucent indigo rim band for an auto-detected or user-edited sleep interval.
 * Uses a dashed inner-rim arc (never a full pie wedge to the center) so it is unmistakably
 * distinct from regular scheduled activities.
 */
private fun DrawScope.drawSleepIntervalBand(
    cx: Float,
    cy: Float,
    rOuter: Float,
    scale: Float,
    arc: SleepClockArc
) {
    val startDeg = minsToDeg12(arc.startMins24, isEnd = false)
    val endDeg = minsToDeg12(arc.endMins24, isEnd = true)
    val rawSweep = endDeg - startDeg
    val sweepDeg = if (rawSweep <= 0f) rawSweep + 360f else rawSweep
    if (sweepDeg < 0.8f) return

    val bandOuter = rOuter - 2.0f * scale
    val bandInner = rOuter * 0.77f
    val bandThickness = (bandOuter - bandInner).coerceAtLeast(10f * scale)
    val bandMidRadius = bandInner + bandThickness * 0.5f
    val sleepIndigo = Color(0xFF4A5BA8)
    val sleepFillAlpha = if (arc.isUserEdited) 0.34f else 0.28f
    val sleepStrokeAlpha = if (arc.isUserEdited) 0.88f else 0.76f

    // Translucent indigo band fill clearly distinct from solid activity wedges
    drawArc(
        color = sleepIndigo.copy(alpha = sleepFillAlpha),
        startAngle = startDeg,
        sweepAngle = sweepDeg,
        useCenter = false,
        topLeft = Offset(cx - bandMidRadius, cy - bandMidRadius),
        size = Size(bandMidRadius * 2f, bandMidRadius * 2f),
        style = Stroke(width = bandThickness, cap = StrokeCap.Butt)
    )

    // Crisp dashed inner & outer rim borders to distinguish sleep from activity wedges
    val dash = PathEffect.dashPathEffect(floatArrayOf(4.6f * scale, 2.8f * scale))
    drawArc(
        color = sleepIndigo.copy(alpha = sleepStrokeAlpha),
        startAngle = startDeg,
        sweepAngle = sweepDeg,
        useCenter = false,
        topLeft = Offset(cx - bandInner, cy - bandInner),
        size = Size(bandInner * 2f, bandInner * 2f),
        style = Stroke(width = 1.6f * scale, pathEffect = dash)
    )
    drawArc(
        color = sleepIndigo.copy(alpha = sleepStrokeAlpha * 0.9f),
        startAngle = startDeg,
        sweepAngle = sweepDeg,
        useCenter = false,
        topLeft = Offset(cx - bandOuter, cy - bandOuter),
        size = Size(bandOuter * 2f, bandOuter * 2f),
        style = Stroke(width = 1.4f * scale, pathEffect = dash)
    )

    // Solid radial start & end caps marking bedtime and wake-up boundaries on the dial
    listOf(startDeg, startDeg + sweepDeg).forEach { deg ->
        drawLine(
            color = sleepIndigo.copy(alpha = sleepStrokeAlpha),
            start = polar(cx, cy, bandInner - 1.5f * scale, deg),
            end = polar(cx, cy, bandOuter + 1.5f * scale, deg),
            strokeWidth = 2.0f * scale,
            cap = StrokeCap.Round
        )
    }

    // Subtle crescent moon badge centered inside the sleep band when wide enough
    if (sweepDeg >= 16f) {
        val midDeg = startDeg + sweepDeg / 2f
        val badgeCenter = polar(cx, cy, bandMidRadius, midDeg)
        val badgeR = (bandThickness * 0.36f).coerceIn(4.4f * scale, 6.8f * scale)
        drawCircle(
            color = CardWhite.copy(alpha = 0.94f),
            radius = badgeR,
            center = badgeCenter
        )
        drawCircle(
            color = sleepIndigo.copy(alpha = 0.95f),
            radius = badgeR * 0.62f,
            center = Offset(badgeCenter.x - badgeR * 0.14f, badgeCenter.y)
        )
        drawCircle(
            color = CardWhite.copy(alpha = 0.96f),
            radius = badgeR * 0.48f,
            center = Offset(badgeCenter.x + badgeR * 0.22f, badgeCenter.y - badgeR * 0.16f)
        )
    }
}

private fun DrawScope.drawProgressiveScheduleWedge(
    cx: Float,
    cy: Float,
    rOuter: Float,
    scale: Float,
    startDeg: Float,
    endDeg: Float,
    fill: Color,
    completionFraction: Float,
    isSelected: Boolean,
    isMissed: Boolean = false
) {
    val spanDeg = endDeg - startDeg
    if (spanDeg <= 0.1f) return
    val center = Offset(cx, cy)
    val outerRect = Rect(cx - rOuter, cy - rOuter, cx + rOuter, cy + rOuter)
    val outerSize = Size(rOuter * 2f, rOuter * 2f)
    val outerTopLeft = Offset(cx - rOuter, cy - rOuter)
    val dash = PathEffect.dashPathEffect(floatArrayOf(4f * scale, 3f * scale))

    fun sectorPath(sDeg: Float, eDeg: Float): Path {
        val pStart = polar(cx, cy, rOuter, sDeg)
        return Path().apply {
            moveTo(cx, cy)
            lineTo(pStart.x, pStart.y)
            arcTo(
                rect = outerRect,
                startAngleDegrees = sDeg,
                sweepAngleDegrees = eDeg - sDeg,
                forceMoveTo = false
            )
            close()
        }
    }

    fun drawMaskedDashedArc(
        sDeg: Float,
        eDeg: Float,
        strokeColor: Color,
        width: Float,
        effect: PathEffect = dash
    ) {
        val sweep = eDeg - sDeg
        if (sweep <= 0.1f) return
        // Mask out the solid base ring beneath unelapsed intervals so the dashed perimeter stays crisp
        drawArc(
            color = CardWhite,
            startAngle = sDeg,
            sweepAngle = sweep,
            useCenter = false,
            topLeft = outerTopLeft,
            size = outerSize,
            style = Stroke(width = 1.9f * scale)
        )
        drawArc(
            color = strokeColor,
            startAngle = sDeg,
            sweepAngle = sweep,
            useCenter = false,
            topLeft = outerTopLeft,
            size = outerSize,
            style = Stroke(width = width, pathEffect = effect)
        )
    }

    // Uncompleted / expired activity: retain original shape & original color with lighter opacity (no broken/warning styling)
    if (isMissed) {
        val fillAlpha = if (isSelected) 0.34f else 0.14f
        drawPath(sectorPath(startDeg, endDeg), color = fill.copy(alpha = fillAlpha))
        val borderAlpha = if (isSelected) 0.78f else 0.34f
        val borderW = (if (isSelected) 2.0f else 1.25f) * scale
        drawLine(
            color = InkNavy.copy(alpha = borderAlpha),
            start = center,
            end = polar(cx, cy, rOuter, startDeg),
            strokeWidth = borderW,
            cap = StrokeCap.Round
        )
        drawLine(
            color = InkNavy.copy(alpha = borderAlpha),
            start = center,
            end = polar(cx, cy, rOuter, endDeg),
            strokeWidth = borderW,
            cap = StrokeCap.Round
        )
        drawArc(
            color = InkNavy.copy(alpha = borderAlpha),
            startAngle = startDeg,
            sweepAngle = spanDeg,
            useCenter = false,
            topLeft = outerTopLeft,
            size = outerSize,
            style = Stroke(width = borderW, cap = StrokeCap.Round)
        )
        return
    }

    when {
        // State 1: Before hour hand reaches activity (lighter appearance, all dashed borders)
        completionFraction <= 0.0001f -> {
            val fillAlpha = if (isSelected) 0.54f else 0.18f
            drawPath(sectorPath(startDeg, endDeg), color = fill.copy(alpha = fillAlpha))
            val borderAlpha = if (isSelected) 0.90f else 0.42f
            val borderW = (if (isSelected) 2.2f else 1.25f) * scale
            val borderDash = if (isSelected) null else dash
            drawLine(
                color = InkNavy.copy(alpha = borderAlpha),
                start = center,
                end = polar(cx, cy, rOuter, startDeg),
                strokeWidth = borderW,
                pathEffect = borderDash
            )
            drawLine(
                color = InkNavy.copy(alpha = borderAlpha),
                start = center,
                end = polar(cx, cy, rOuter, endDeg),
                strokeWidth = borderW,
                pathEffect = borderDash
            )
            if (isSelected) {
                drawArc(
                    color = InkNavy.copy(alpha = borderAlpha),
                    startAngle = startDeg,
                    sweepAngle = spanDeg,
                    useCenter = false,
                    topLeft = outerTopLeft,
                    size = outerSize,
                    style = Stroke(width = borderW)
                )
            } else {
                drawMaskedDashedArc(startDeg, endDeg, InkNavy.copy(alpha = borderAlpha), borderW)
            }
        }

        // State 3: After hour hand has completely passed activity (finalized prominent fill, all solid borders)
        completionFraction >= 0.9999f -> {
            val fillAlpha = if (isSelected) 0.62f else 0.38f
            drawPath(sectorPath(startDeg, endDeg), color = fill.copy(alpha = fillAlpha))
            val borderAlpha = if (isSelected) 0.94f else 0.78f
            val borderW = (if (isSelected) 2.3f else 1.65f) * scale
            drawLine(
                color = InkNavy.copy(alpha = borderAlpha),
                start = center,
                end = polar(cx, cy, rOuter, startDeg),
                strokeWidth = borderW,
                cap = StrokeCap.Round
            )
            drawLine(
                color = InkNavy.copy(alpha = borderAlpha),
                start = center,
                end = polar(cx, cy, rOuter, endDeg),
                strokeWidth = borderW,
                cap = StrokeCap.Round
            )
            drawArc(
                color = InkNavy.copy(alpha = if (isSelected) 0.96f else 0.86f),
                startAngle = startDeg,
                sweepAngle = spanDeg,
                useCenter = false,
                topLeft = outerTopLeft,
                size = outerSize,
                style = Stroke(width = (if (isSelected) 2.5f else 2.0f) * scale, cap = StrokeCap.Round)
            )
        }

        // State 2: While hour hand is passing through activity (solid elapsed slice + dashed remaining slice)
        else -> {
            val splitDeg = startDeg + spanDeg * completionFraction
            val elapsedFillAlpha = if (isSelected) 0.62f else 0.38f
            val remainingFillAlpha = if (isSelected) 0.44f else 0.18f

            if (splitDeg - startDeg > 0.05f) {
                drawPath(sectorPath(startDeg, splitDeg), color = fill.copy(alpha = elapsedFillAlpha))
            }
            if (endDeg - splitDeg > 0.05f) {
                drawPath(sectorPath(splitDeg, endDeg), color = fill.copy(alpha = remainingFillAlpha))
            }

            // Elapsed portion: solid leading radial border + solid outer arc up to exact hour hand angle
            val elapsedStrokeAlpha = if (isSelected) 0.94f else 0.82f
            drawLine(
                color = InkNavy.copy(alpha = elapsedStrokeAlpha),
                start = center,
                end = polar(cx, cy, rOuter, startDeg),
                strokeWidth = (if (isSelected) 2.3f else 1.65f) * scale,
                cap = StrokeCap.Round
            )
            if (splitDeg - startDeg > 0.05f) {
                drawArc(
                    color = InkNavy.copy(alpha = if (isSelected) 0.96f else 0.90f),
                    startAngle = startDeg,
                    sweepAngle = splitDeg - startDeg,
                    useCenter = false,
                    topLeft = outerTopLeft,
                    size = outerSize,
                    style = Stroke(width = (if (isSelected) 2.6f else 2.25f) * scale, cap = StrokeCap.Round)
                )
            }

            // Remaining portion: lighter dashed outer arc + dashed trailing radial border
            val remainStrokeAlpha = if (isSelected) 0.78f else 0.40f
            val remainStrokeW = (if (isSelected) 1.9f else 1.25f) * scale
            if (endDeg - splitDeg > 0.05f) {
                if (isSelected) {
                    drawArc(
                        color = InkNavy.copy(alpha = remainStrokeAlpha),
                        startAngle = splitDeg,
                        sweepAngle = endDeg - splitDeg,
                        useCenter = false,
                        topLeft = outerTopLeft,
                        size = outerSize,
                        style = Stroke(width = remainStrokeW)
                    )
                } else {
                    drawMaskedDashedArc(splitDeg, endDeg, InkNavy.copy(alpha = remainStrokeAlpha), remainStrokeW)
                }
            }
            drawLine(
                color = InkNavy.copy(alpha = remainStrokeAlpha),
                start = center,
                end = polar(cx, cy, rOuter, endDeg),
                strokeWidth = remainStrokeW,
                pathEffect = if (isSelected) null else dash
            )
        }
    }
}

private fun DrawScope.drawFocusedPizzaSliceWedge(
    cx: Float,
    cy: Float,
    rOuter: Float,
    rPizza: Float,
    scale: Float,
    wedge: DisplayWedge,
    completionFraction: Float
) {
    val startDeg = minsToDeg12(wedge.displayStartMins, false)
    val endDeg = minsToDeg12(wedge.displayEndMins, true)
    val spanDeg = endDeg - startDeg
    if (spanDeg <= 0.1f) return

    val center = Offset(cx, cy)
    val fill = wedge.block.fillColor
    val dash = PathEffect.dashPathEffect(floatArrayOf(4f * scale, 3f * scale))
    val pizzaTopLeft = Offset(cx - rPizza, cy - rPizza)
    val pizzaSize = Size(rPizza * 2f, rPizza * 2f)

    fun sectorPath(radius: Float, sDeg: Float, eDeg: Float, cxOff: Float = 0f, cyOff: Float = 0f): Path {
        val rect = Rect(
            cx + cxOff - radius,
            cy + cyOff - radius,
            cx + cxOff + radius,
            cy + cyOff + radius
        )
        val pStart = polar(cx + cxOff, cy + cyOff, radius, sDeg)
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

    if (wedge.hasExecutedFocusSession && wedge.focusSegments.isNotEmpty()) {
        drawSegmentedFocusSector(
            cx = cx,
            cy = cy,
            rOuter = rPizza,
            scale = scale,
            wedge = wedge,
            fill = fill,
            isSelected = false,
            completionFraction = completionFraction,
            shadowOffset = 2.0f * scale,
            isFocusedSlice = true
        )
        // Smart Icon Placement: single centered icon for the unified activity wedge
        if (doesWedgeIconFitInside(spanDeg)) {
            val midDeg = (startDeg + endDeg) / 2f
            val iconRadius = rOuter * 0.70f
            val iconScale = (if (spanDeg >= 36f) 1.08f else 0.96f) * (rOuter / 96f)
            val iconAlpha = if (wedge.isSessionPaused) 0.74f else 0.88f
            val iconStroke = (if (wedge.isSessionPaused) 1.6f else 1.85f) * (rOuter / 96f)
            val iconPos = polar(cx, cy, iconRadius, midDeg)
            with(SketchDraw) {
                drawBlockIcon(
                    icon = wedge.block.icon,
                    center = iconPos,
                    scale = iconScale,
                    strokeColor = InkNavy.copy(alpha = iconAlpha),
                    strokeWidth = iconStroke
                )
            }
        }
        return
    }

    // Soft elevated shadow behind protruding slice
    drawPath(
        path = sectorPath(rPizza + 2.0f * scale, startDeg, endDeg, cyOff = 2.2f * scale),
        color = InkNavy.copy(alpha = 0.11f)
    )
    drawPath(
        path = sectorPath(rPizza + 0.9f * scale, startDeg, endDeg, cyOff = 1.1f * scale),
        color = InkNavy.copy(alpha = 0.08f)
    )

    // Crisp opaque backing so blurred background blocks never bleed into the pizza slice
    val fullSlicePath = sectorPath(rPizza, startDeg, endDeg)
    drawPath(path = fullSlicePath, color = CardWhite.copy(alpha = 0.96f))

    val clamped = completionFraction.coerceIn(0f, 1f)
    when {
        wedge.isMissed -> {
            drawPath(fullSlicePath, color = fill.copy(alpha = 0.24f))
            drawPath(
                path = fullSlicePath,
                color = InkNavy.copy(alpha = 0.60f),
                style = Stroke(width = 1.6f * scale, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        // State 1: Before hour hand reaches activity (lighter fill + dashed edges matching main clock)
        clamped <= 0.0001f -> {
            drawPath(fullSlicePath, color = fill.copy(alpha = 0.22f))
            val borderColor = InkNavy.copy(alpha = 0.56f)
            val borderW = 1.55f * scale
            drawLine(borderColor, center, polar(cx, cy, rPizza, startDeg), strokeWidth = borderW, pathEffect = dash)
            drawLine(borderColor, center, polar(cx, cy, rPizza, endDeg), strokeWidth = borderW, pathEffect = dash)
            drawArc(
                color = borderColor,
                startAngle = startDeg,
                sweepAngle = spanDeg,
                useCenter = false,
                topLeft = pizzaTopLeft,
                size = pizzaSize,
                style = Stroke(width = borderW, pathEffect = dash)
            )
        }

        // State 3: After hour hand completely passes activity (solid borders + full prominence)
        clamped >= 0.9999f -> {
            drawPath(fullSlicePath, color = fill.copy(alpha = 0.54f))
            drawPath(
                path = fullSlicePath,
                color = InkNavy.copy(alpha = 0.95f),
                style = Stroke(width = 2.15f * scale, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        // State 2: While hour hand is passing through activity (elapsed solid + remaining dashed)
        else -> {
            val splitDeg = startDeg + spanDeg * clamped
            if (splitDeg - startDeg > 0.05f) {
                drawPath(sectorPath(rPizza, startDeg, splitDeg), color = fill.copy(alpha = 0.52f))
            }
            if (endDeg - splitDeg > 0.05f) {
                drawPath(sectorPath(rPizza, splitDeg, endDeg), color = fill.copy(alpha = 0.22f))
            }

            val solidColor = InkNavy.copy(alpha = 0.95f)
            val solidW = 2.15f * scale
            drawLine(solidColor, center, polar(cx, cy, rPizza, startDeg), strokeWidth = solidW, cap = StrokeCap.Round)
            if (splitDeg - startDeg > 0.05f) {
                drawArc(
                    color = solidColor,
                    startAngle = startDeg,
                    sweepAngle = splitDeg - startDeg,
                    useCenter = false,
                    topLeft = pizzaTopLeft,
                    size = pizzaSize,
                    style = Stroke(width = 2.3f * scale, cap = StrokeCap.Round)
                )
            }

            val remainColor = InkNavy.copy(alpha = 0.50f)
            val remainW = 1.5f * scale
            if (endDeg - splitDeg > 0.05f) {
                drawArc(
                    color = remainColor,
                    startAngle = splitDeg,
                    sweepAngle = endDeg - splitDeg,
                    useCenter = false,
                    topLeft = pizzaTopLeft,
                    size = pizzaSize,
                    style = Stroke(width = remainW, pathEffect = dash)
                )
            }
            drawLine(remainColor, center, polar(cx, cy, rPizza, endDeg), strokeWidth = remainW, pathEffect = dash)
        }
    }

    // Smart Icon Placement: only draw inside the slice when large enough (>= 24 deg);
    // smaller blocks (< 24 deg, including 1m) place their icon outside via drawOuterCallout.
    if (doesWedgeIconFitInside(spanDeg)) {
        val midDeg = (startDeg + endDeg) / 2f
        val iconRadius = rOuter * 0.70f
        val iconScale = (if (spanDeg >= 36f) 1.08f else 0.96f) * (rOuter / 96f)
        val iconAlpha = if (wedge.isMissed) 0.56f else 0.64f + 0.32f * clamped
        val iconStroke = (1.6f + 0.35f * clamped) * (rOuter / 96f)
        val iconPos = polar(cx, cy, iconRadius, midDeg)
        with(SketchDraw) {
            drawBlockIcon(
                icon = wedge.block.icon,
                center = iconPos,
                scale = iconScale,
                strokeColor = InkNavy.copy(alpha = iconAlpha),
                strokeWidth = iconStroke
            )
        }
    }
}

