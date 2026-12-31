package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Forest
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.focus.FocusIntervalKind
import com.example.data.focus.FocusSession
import com.example.data.focus.FocusSessionEngine
import com.example.data.focus.FocusSessionStatus
import com.example.data.focus.FocusTimelineSegment
import com.example.data.model.ScheduleBlock
import com.example.data.model.WeatherSlot
import com.example.ui.theme.CardWhite
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkNavy
import com.example.ui.theme.ProgressBlueEnd
import com.example.ui.theme.ProgressLavenderStart
import com.example.ui.theme.SoftBorderBlue
import com.example.ui.theme.SurfaceContainer
import com.example.ui.theme.SurfaceLow
import com.example.ui.theme.OnInkNavy
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

internal data class FocusTimingMetrics(
    val totalSeconds: Int,
    val elapsedSeconds: Int,
    val remainingSeconds: Int,
    val progressFraction: Float,
    val remainingFraction: Float,
    val percentInt: Int,
    val isPaused: Boolean = false,
    val isCompleted: Boolean = false,
    val totalPausedSeconds: Int = 0,
    val wallElapsedSeconds: Int = 0,
    val firstStartWallMs: Long? = null,
    val displayEndWallMs: Long? = null,
    val timelineSegments: List<FocusTimelineSegment> = emptyList()
)

internal fun resolveScheduledBoundsEpochMillis(
    block: ScheduleBlock,
    baseDate: LocalDate,
    zoneId: ZoneId = ZoneId.systemDefault()
): Pair<Long, Long> {
    val startMinsRaw = block.startMins.coerceIn(0, 1440)
    val endMinsRaw = block.endMins.coerceIn(0, 1440)
    val startDate = if (startMinsRaw >= 1440) baseDate.plusDays(1) else baseDate
    val startLocalTime = if (startMinsRaw >= 1440) {
        LocalTime.MIDNIGHT
    } else {
        LocalTime.of(startMinsRaw / 60, startMinsRaw % 60)
    }

    val crossesMidnight = endMinsRaw < startMinsRaw
    val endDate = when {
        endMinsRaw >= 1440 -> baseDate.plusDays(1)
        crossesMidnight -> startDate.plusDays(1)
        else -> startDate
    }
    val endLocalTime = if (endMinsRaw >= 1440) {
        LocalTime.MIDNIGHT
    } else {
        LocalTime.of(endMinsRaw / 60, endMinsRaw % 60)
    }

    val startEpochMs = ZonedDateTime.of(startDate, startLocalTime, zoneId).toInstant().toEpochMilli()
    val endEpochMs = ZonedDateTime.of(endDate, endLocalTime, zoneId).toInstant().toEpochMilli()
    return startEpochMs to endEpochMs
}

/**
 * Returns true for focus sessions started live on demand (manual focus or Tree-view Play),
 * whose elapsed timer must start from 00:00 at [ScheduleBlock.focusStartedAtEpochMillis] rather
 * than from the minute-truncated scheduled start time.
 */
internal fun isLiveStartFocusBlock(block: ScheduleBlock): Boolean =
    block.isManualFocus || block.id.contains("goal-sched-play-")

internal fun computeFocusTimingMetrics(
    block: ScheduleBlock,
    @Suppress("UNUSED_PARAMETER") nowHours24: Int,
    @Suppress("UNUSED_PARAMETER") nowMinutes: Int,
    @Suppress("UNUSED_PARAMETER") nowSeconds: Int,
    nowEpochMillis: Long,
    scheduledDateKey: String? = null,
    zoneId: ZoneId = ZoneId.systemDefault(),
    focusSession: FocusSession? = null,
    nowElapsedRealtimeMs: Long? = null,
    currentBootCount: Int? = null
): FocusTimingMetrics {
    if (focusSession != null && focusSession.blockId == block.id && focusSession.status != FocusSessionStatus.NOT_STARTED) {
        val sm = FocusSessionEngine.computeMetrics(
            session = focusSession,
            nowWallMs = nowEpochMillis,
            nowElapsedRealtimeMs = nowElapsedRealtimeMs,
            currentBootCount = currentBootCount
        )
        return FocusTimingMetrics(
            totalSeconds = sm.totalSeconds,
            elapsedSeconds = sm.elapsedSeconds,
            remainingSeconds = sm.remainingSeconds,
            progressFraction = sm.progressFraction,
            remainingFraction = sm.remainingFraction,
            percentInt = sm.percentInt,
            isPaused = sm.status == FocusSessionStatus.PAUSED,
            isCompleted = sm.status == FocusSessionStatus.COMPLETED,
            totalPausedSeconds = sm.pausedSeconds,
            wallElapsedSeconds = sm.wallElapsedSeconds,
            firstStartWallMs = sm.firstStartWallMs,
            displayEndWallMs = sm.displayEndWallMs,
            timelineSegments = sm.timelineSegments
        )
    }

    val explicitDateKey = block.dateKey?.takeIf { it.isNotBlank() }
        ?: scheduledDateKey?.takeIf { it.isNotBlank() }
    val explicitDate = explicitDateKey?.let { key ->
        runCatching { LocalDate.parse(key) }.getOrNull()
    }
    val nowZoned = Instant.ofEpochMilli(nowEpochMillis).atZone(zoneId)
    val startMinsRaw = block.startMins.coerceIn(0, 1440)
    val endMinsRaw = block.endMins.coerceIn(0, 1440)
    val crossesMidnight = endMinsRaw < startMinsRaw

    // When no explicit scheduled date is supplied, anchor midnight-crossing blocks whose current
    // instant falls in the post-midnight segment to the previous local calendar day.
    val baseDate = explicitDate ?: run {
        val todayLocal = nowZoned.toLocalDate()
        val endLocalTime = if (endMinsRaw >= 1440) {
            LocalTime.MIDNIGHT
        } else {
            LocalTime.of(endMinsRaw / 60, endMinsRaw % 60)
        }
        if (crossesMidnight && nowZoned.toLocalTime().isBefore(endLocalTime)) {
            todayLocal.minusDays(1)
        } else {
            todayLocal
        }
    }

    val (scheduledStartMs, scheduledEndMs) = resolveScheduledBoundsEpochMillis(block, baseDate, zoneId)
    val durationMs = (scheduledEndMs - scheduledStartMs).coerceAtLeast(0L)
    if (durationMs <= 0L) {
        val done = nowEpochMillis >= scheduledStartMs
        return FocusTimingMetrics(
            totalSeconds = 0,
            elapsedSeconds = 0,
            remainingSeconds = 0,
            progressFraction = if (done) 1f else 0f,
            remainingFraction = if (done) 0f else 1f,
            percentInt = if (done) 100 else 0,
            isPaused = block.isFocusPaused,
            isCompleted = block.isCompleted
        )
    }

    val totalSec = (durationMs / 1000L).toInt().coerceAtLeast(1)
    val elapsedMs: Long
    val rawFraction: Double
    val usesElapsedSessionClock =
        block.isFocusPaused ||
            block.focusElapsedMs > 0L ||
            (isLiveStartFocusBlock(block) && block.focusStartedAtEpochMillis != null)
    if (usesElapsedSessionClock) {
        val runningDelta = if (!block.isFocusPaused && block.focusStartedAtEpochMillis != null) {
            (nowEpochMillis - block.focusStartedAtEpochMillis).coerceAtLeast(0L)
        } else 0L
        elapsedMs = (block.focusElapsedMs + runningDelta).coerceIn(0L, durationMs)
        rawFraction = (elapsedMs.toDouble() / durationMs.toDouble()).coerceIn(0.0, 1.0)
    } else {
        rawFraction = ((nowEpochMillis - scheduledStartMs).toDouble() / durationMs.toDouble()).coerceIn(0.0, 1.0)
        elapsedMs = (nowEpochMillis - scheduledStartMs).coerceIn(0L, durationMs)
    }

    val elapsedSec = (elapsedMs / 1000L).toInt().coerceIn(0, totalSec)
    val remainingSec = (totalSec - elapsedSec).coerceAtLeast(0)
    val fraction = rawFraction.toFloat().coerceIn(0f, 1f)
    val remainingFraction = if (remainingSec == 0) 0f else (1.0 - rawFraction).toFloat().coerceIn(0f, 1f)
    return FocusTimingMetrics(
        totalSeconds = totalSec,
        elapsedSeconds = elapsedSec,
        remainingSeconds = remainingSec,
        progressFraction = fraction,
        remainingFraction = remainingFraction,
        percentInt = (rawFraction * 100.0).toInt().coerceIn(0, 100),
        isPaused = block.isFocusPaused,
        isCompleted = block.isCompleted
    )
}

internal fun formatHms(seconds: Int): String {
    val s = seconds.coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return String.format(Locale.US, "%02d:%02d:%02d", h, m, sec)
}

internal fun formatMs(seconds: Int): String {
    val s = seconds.coerceAtLeast(0)
    val m = s / 60
    val sec = s % 60
    return String.format(Locale.US, "%02d:%02d", m, sec)
}

/**
 * Full-screen Focus Mode experience: Focus Mode pill, activity header, enlarged analog clock
 * without outer weather halo inside luminous circular progress ring, HH:MM:SS timer, Session Progress card
 * with Pause/Resume & Stop/Finish controls, and 5 circular Ambient Sounds selectors.
 */
@Composable
fun FocusModeScreen(
    block: ScheduleBlock,
    nowHours24: Int,
    nowMinutes: Int,
    nowSeconds: Int,
    nowMins24: Int,
    nowEpochMillis: Long,
    amBlocks: List<ScheduleBlock>,
    pmBlocks: List<ScheduleBlock>,
    @Suppress("UNUSED_PARAMETER") amWeather: List<WeatherSlot>,
    @Suppress("UNUSED_PARAMETER") pmWeather: List<WeatherSlot>,
    sleepBoundaryMins24: Int?,
    activeAmbientSound: AmbientSoundKind?,
    onTogglePause: () -> Unit,
    onStopFinish: () -> Unit,
    onSelectAmbientSound: (AmbientSoundKind) -> Unit,
    onMinimize: () -> Unit,
    nowSecondsOverride: Float? = null,
    scheduledDateKey: String? = null,
    zoneId: ZoneId = ZoneId.systemDefault(),
    focusSession: FocusSession? = null,
    nowElapsedRealtimeMs: Long? = null,
    currentBootCount: Int? = null,
    endTopAlert: FocusEndTopAlertState? = null,
    onDismissEndTopAlert: () -> Unit = {}
) {
    val metrics = computeFocusTimingMetrics(
        block = block,
        nowHours24 = nowHours24,
        nowMinutes = nowMinutes,
        nowSeconds = nowSeconds,
        nowEpochMillis = nowEpochMillis,
        scheduledDateKey = scheduledDateKey,
        zoneId = zoneId,
        focusSession = focusSession,
        nowElapsedRealtimeMs = nowElapsedRealtimeMs,
        currentBootCount = currentBootCount
    )
    val isPaused = metrics.isPaused
    val isCompleted = metrics.isCompleted
    val headerRangeText = if (metrics.firstStartWallMs != null && metrics.displayEndWallMs != null) {
        val startStr = formatWallClockTime(metrics.firstStartWallMs, zoneId)
        val endStr = formatWallClockTime(metrics.displayEndWallMs, zoneId)
        "Start: $startStr  •  End: $endStr"
    } else {
        "${block.start} – ${block.end}"
    }
    val facePeriod = resolveClockFacePeriodForBlock(
        block = block,
        nowHours24 = nowHours24,
        nowMins24 = nowMins24,
        nowMinutes = nowMinutes,
        nowSeconds = nowSeconds
    )
    val displayConfig = buildClockDisplayConfig(
        facePeriod = facePeriod,
        nowHours24 = nowHours24,
        nowMins24 = nowMins24,
        amBlocks = amBlocks,
        pmBlocks = pmBlocks,
        amWeather = emptyList(),
        pmWeather = emptyList(),
        sleepBoundaryMins24 = sleepBoundaryMins24,
        nowMinutes = nowMinutes,
        nowSeconds = nowSeconds,
        focusSessionsByBlockId = if (focusSession != null) mapOf(block.id to focusSession) else emptyMap(),
        nowEpochMillis = nowEpochMillis,
        nowElapsedRealtimeMs = nowElapsedRealtimeMs,
        currentBootCount = currentBootCount,
        zoneId = zoneId,
        displayDateKey = scheduledDateKey
    )

    Dialog(
        onDismissRequest = onMinimize,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        NotebookPaperBackground(
            modifier = Modifier
                .fillMaxSize()
                .testTag("focus_mode_screen")
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                val ringSize = when {
                    maxHeight >= 760.dp -> 284.dp
                    maxHeight >= 660.dp -> 258.dp
                    else -> 232.dp
                }
                val clockSize = ringSize - 22.dp

                IconButton(
                    onClick = onMinimize,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 10.dp, end = 14.dp)
                        .testTag("focus_minimize_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Minimize Focus Mode",
                        tint = InkMuted
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 460.dp)
                        .align(Alignment.Center)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 22.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Focus Mode Top Pill (switches cleanly to Paused indicator when paused)
                    Surface(
                        shape = CircleShape,
                        color = if (isPaused) SurfaceContainer else CardWhite,
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isPaused) InkNavy.copy(alpha = 0.45f) else SoftBorderBlue
                        ),
                        shadowElevation = 5.dp,
                        modifier = Modifier.testTag("focus_status_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isPaused) {
                                Icon(
                                    imageVector = Icons.Rounded.Pause,
                                    contentDescription = null,
                                    tint = InkNavy,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else {
                                SketchBlockIconView(icon = block.icon, size = 16.dp, tint = InkNavy)
                            }
                            Text(
                                text = when {
                                    isCompleted -> "Completed"
                                    isPaused -> "Paused"
                                    else -> "Focus Mode"
                                },
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = InkNavy
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = block.label,
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 26.sp
                        ),
                        color = InkNavy,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = headerRangeText,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                        color = InkMuted,
                        modifier = Modifier.testTag("focus_start_end_text")
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // Enlarged analog clock dial (without outer weather decoration) inside luminous circular countdown ring
                    Box(
                        modifier = Modifier
                            .size(ringSize)
                            .semantics {
                                progressBarRangeInfo = ProgressBarRangeInfo(
                                    current = metrics.remainingFraction,
                                    range = 0f..1f
                                )
                            }
                            .testTag("focus_clock_ring"),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val strokeW = 7.dp.toPx()
                            val pad = strokeW / 2f + 2.dp.toPx()
                            val arcSize = Size(size.width - pad * 2f, size.height - pad * 2f)
                            drawArc(
                                color = SoftBorderBlue.copy(alpha = 0.55f),
                                startAngle = -90f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = Offset(pad, pad),
                                size = arcSize,
                                style = Stroke(width = strokeW, cap = StrokeCap.Round)
                            )
                            if (metrics.remainingFraction > 0f) {
                                if (isPaused) {
                                    drawArc(
                                        color = InkMuted.copy(alpha = 0.55f),
                                        startAngle = -90f,
                                        sweepAngle = 360f * metrics.remainingFraction,
                                        useCenter = false,
                                        topLeft = Offset(pad, pad),
                                        size = arcSize,
                                        style = Stroke(
                                            width = strokeW,
                                            cap = StrokeCap.Round,
                                            pathEffect = PathEffect.dashPathEffect(
                                                floatArrayOf(10.dp.toPx(), 7.dp.toPx())
                                            )
                                        )
                                    )
                                } else {
                                    drawArc(
                                        brush = Brush.sweepGradient(
                                            0.0f to ProgressLavenderStart,
                                            0.5f to ProgressBlueEnd,
                                            1.0f to ProgressLavenderStart
                                        ),
                                        startAngle = -90f,
                                        sweepAngle = 360f * metrics.remainingFraction,
                                        useCenter = false,
                                        topLeft = Offset(pad, pad),
                                        size = arcSize,
                                        style = Stroke(width = strokeW, cap = StrokeCap.Round)
                                    )
                                }
                            }
                        }

                        AnalogScheduleClockFace(
                            displayConfig = displayConfig,
                            nowHours24 = nowHours24,
                            nowMinutes = nowMinutes,
                            nowMins24 = nowMins24,
                            nowSeconds = nowSeconds,
                            selectedBlockId = block.id,
                            highlightedWeatherIdx = null,
                            focusedBlockId = block.id,
                            showWeatherHalo = false,
                            nowSecondsOverride = nowSecondsOverride,
                            onTapWeatherHalo = {},
                            onTapEmptyFace = {},
                            onSelectBlock = {},
                            onDragBlockTo = {},
                            onDropBlock = {},
                            modifier = Modifier
                                .size(clockSize)
                                .testTag("focus_clock_face")
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Primary Countdown Timer Display (frozen and softened while paused)
                    Text(
                        text = formatHms(metrics.remainingSeconds),
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 40.sp,
                            fontFeatureSettings = "tnum"
                        ),
                        color = if (isPaused) InkNavy.copy(alpha = 0.68f) else InkNavy,
                        modifier = Modifier.testTag("focus_timer_text")
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // Session Progress Card
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("focus_session_progress_card"),
                        shape = RoundedCornerShape(26.dp),
                        color = CardWhite,
                        border = BorderStroke(1.dp, SoftBorderBlue),
                        shadowElevation = 9.dp
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = when {
                                        isCompleted -> "Session Completed"
                                        isPaused -> "Session Paused"
                                        else -> "Session Progress"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (isPaused) InkNavy else InkMuted,
                                    fontWeight = if (isPaused) FontWeight.SemiBold else FontWeight.Normal
                                )
                                Text(
                                    text = "${metrics.percentInt}%",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = InkNavy
                                )
                            }

                            if (metrics.timelineSegments.isNotEmpty()) {
                                FocusSegmentedTimelineBar(
                                    segments = metrics.timelineSegments,
                                    isPaused = isPaused,
                                    totalPausedSeconds = metrics.totalPausedSeconds
                                )
                            } else {
                                // Default gradient bar when no session interval history exists yet
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(16.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .clip(CircleShape)
                                            .background(SurfaceContainer)
                                    )
                                    if (metrics.progressFraction > 0f) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(metrics.progressFraction.coerceIn(0f, 1f))
                                                .height(6.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    Brush.horizontalGradient(
                                                        listOf(InkNavy, ProgressBlueEnd)
                                                    )
                                                )
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = formatMs(metrics.elapsedSeconds),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = InkNavy
                                )
                                Text(
                                    text = "-${formatMs(metrics.remainingSeconds)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = InkMuted
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .testTag("focus_pause_resume")
                                        .clip(CircleShape)
                                        .clickable(onClick = onTogglePause),
                                    shape = CircleShape,
                                    color = InkNavy,
                                    shadowElevation = 6.dp
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                            contentDescription = if (isPaused) "Resume Focus" else "Pause Focus",
                                            tint = OnInkNavy,
                                            modifier = Modifier.size(26.dp)
                                        )
                                    }
                                }

                                Surface(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .testTag("focus_stop_finish")
                                        .clip(CircleShape)
                                        .clickable(onClick = onStopFinish),
                                    shape = CircleShape,
                                    color = SurfaceContainer,
                                    border = BorderStroke(1.dp, SoftBorderBlue),
                                    shadowElevation = 3.dp
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.Stop,
                                            contentDescription = "Finish Focus Session",
                                            tint = InkNavy,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    // Ambient Sounds Header Pill
                    Surface(
                        shape = CircleShape,
                        color = CardWhite,
                        border = BorderStroke(1.dp, SoftBorderBlue),
                        shadowElevation = 4.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Waves,
                                contentDescription = null,
                                tint = InkNavy,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = activeAmbientSound?.let { "Ambient • ${it.label}" } ?: "Ambient Sounds",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = InkNavy
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // 5 Circular Ambient Sound Selector Buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)
                    ) {
                        AmbientSoundKind.entries.forEach { sound ->
                            val isActive = sound == activeAmbientSound
                            Surface(
                                modifier = Modifier
                                    .size(50.dp)
                                    .testTag("ambient_sound_${sound.name.lowercase()}")
                                    .clip(CircleShape)
                                    .clickable { onSelectAmbientSound(sound) },
                                shape = CircleShape,
                                color = if (isActive) InkNavy else CardWhite,
                                border = BorderStroke(
                                    width = if (isActive) 1.6.dp else 1.dp,
                                    color = if (isActive) InkNavy else SoftBorderBlue
                                ),
                                shadowElevation = if (isActive) 6.dp else 3.dp
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = ambientIcon(sound),
                                        contentDescription = sound.label,
                                        tint = if (isActive) OnInkNavy else InkNavy,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                FocusEndTopAlertBanner(
                    state = endTopAlert,
                    onDismiss = onDismissEndTopAlert,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 10.dp)
                )
            }
        }
    }
}

private fun ambientIcon(kind: AmbientSoundKind): ImageVector = when (kind) {
    AmbientSoundKind.RAIN -> Icons.Rounded.WaterDrop
    AmbientSoundKind.FOREST -> Icons.Rounded.Forest
    AmbientSoundKind.OCEAN -> Icons.Rounded.Waves
    AmbientSoundKind.FIRE -> Icons.Rounded.LocalFireDepartment
    AmbientSoundKind.WIND -> Icons.Rounded.Air
}
