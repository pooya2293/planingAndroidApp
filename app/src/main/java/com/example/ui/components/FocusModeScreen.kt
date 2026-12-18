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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
import java.util.Locale

internal data class FocusTimingMetrics(
    val totalSeconds: Int,
    val elapsedSeconds: Int,
    val remainingSeconds: Int,
    val progressFraction: Float,
    val percentInt: Int
)

internal fun computeFocusTimingMetrics(
    block: ScheduleBlock,
    nowHours24: Int,
    nowMinutes: Int,
    nowSeconds: Int,
    nowEpochMillis: Long
): FocusTimingMetrics {
    val totalSec = (block.durationMins * 60).coerceAtLeast(60)
    val elapsedSec = if (block.focusStartedAtEpochMillis != null || block.focusElapsedMs > 0L) {
        val runningDelta = if (!block.isFocusPaused && block.focusStartedAtEpochMillis != null) {
            (nowEpochMillis - block.focusStartedAtEpochMillis).coerceAtLeast(0L)
        } else 0L
        ((block.focusElapsedMs + runningDelta) / 1000L).toInt().coerceIn(0, totalSec)
    } else {
        val nowSecOfDay = nowHours24 * 3600 + nowMinutes * 60 + nowSeconds
        val startSecOfDay = block.startMins * 60
        (nowSecOfDay - startSecOfDay).coerceIn(0, totalSec)
    }
    val remainingSec = (totalSec - elapsedSec).coerceAtLeast(0)
    val fraction = (elapsedSec.toFloat() / totalSec.toFloat()).coerceIn(0f, 1f)
    return FocusTimingMetrics(
        totalSeconds = totalSec,
        elapsedSeconds = elapsedSec,
        remainingSeconds = remainingSec,
        progressFraction = fraction,
        percentInt = (fraction * 100f).toInt().coerceIn(0, 100)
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
    nowSecondsOverride: Float? = null
) {
    val metrics = computeFocusTimingMetrics(
        block = block,
        nowHours24 = nowHours24,
        nowMinutes = nowMinutes,
        nowSeconds = nowSeconds,
        nowEpochMillis = nowEpochMillis
    )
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
        nowSeconds = nowSeconds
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
                    // Focus Mode Top Pill
                    Surface(
                        shape = CircleShape,
                        color = CardWhite,
                        border = BorderStroke(1.dp, SoftBorderBlue),
                        shadowElevation = 5.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SketchBlockIconView(icon = block.icon, size = 16.dp, tint = InkNavy)
                            Text(
                                text = "Focus Mode",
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
                        text = "${block.start} – ${block.end}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkMuted
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // Enlarged analog clock dial (without outer weather decoration) inside luminous circular progress ring
                    Box(
                        modifier = Modifier
                            .size(ringSize)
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
                            drawArc(
                                brush = Brush.sweepGradient(
                                    0.0f to ProgressLavenderStart,
                                    0.5f to ProgressBlueEnd,
                                    1.0f to ProgressLavenderStart
                                ),
                                startAngle = -90f,
                                sweepAngle = 360f * metrics.progressFraction.coerceAtLeast(0.03f),
                                useCenter = false,
                                topLeft = Offset(pad, pad),
                                size = arcSize,
                                style = Stroke(width = strokeW, cap = StrokeCap.Round)
                            )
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

                    // Primary Countdown Timer Display
                    Text(
                        text = formatHms(metrics.elapsedSeconds),
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 40.sp,
                            fontFeatureSettings = "tnum"
                        ),
                        color = InkNavy,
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
                                    text = "Session Progress",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = InkMuted
                                )
                                Text(
                                    text = "${metrics.percentInt}%",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = InkNavy
                                )
                            }

                            // Gradient Bar with circular thumb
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
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(metrics.progressFraction.coerceIn(0.02f, 1f))
                                        .height(6.dp)
                                        .clip(CircleShape)
                                        .background(
                                            Brush.horizontalGradient(
                                                listOf(InkNavy, ProgressBlueEnd)
                                            )
                                        )
                                )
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
                                            imageVector = if (block.isFocusPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                            contentDescription = if (block.isFocusPaused) "Resume Focus" else "Pause Focus",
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
