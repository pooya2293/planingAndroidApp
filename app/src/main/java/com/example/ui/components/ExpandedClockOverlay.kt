package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.ClockPeriod
import com.example.data.model.ScheduleBlock
import com.example.data.model.ScheduleImpact
import com.example.data.model.WeatherSlot
import com.example.data.model.toMins24
import com.example.ui.theme.CardWhite
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkNavy
import com.example.ui.theme.PastelPeriwinkle
import com.example.ui.theme.SoftBorderBlue
import com.example.ui.theme.SurfaceContainer
import com.example.ui.theme.SurfaceLow

@Composable
fun ExpandedClockOverlay(
    locationName: String,
    expandedPeriod: ClockPeriod,
    nowHours24: Int,
    nowMinutes: Int,
    nowMins24: Int,
    amBlocks: List<ScheduleBlock>,
    pmBlocks: List<ScheduleBlock>,
    amWeather: List<WeatherSlot>,
    pmWeather: List<WeatherSlot>,
    selectedWeatherIndex: Int?,
    selectedBlock: ScheduleBlock?,
    scheduleImpact: ScheduleImpact,
    bedtimeMins: Int,
    sleepBoundaryMins24: Int? = null,
    focusedBlockId: String? = null,
    nowSecondsOverride: Float? = null,
    onTogglePeriod: () -> Unit,
    onSelectWeatherSlot: (Int) -> Unit,
    onSelectBlock: (ScheduleBlock) -> Unit,
    onDragBlockTo: (Int) -> Unit,
    onDropBlock: () -> Unit,
    onAdjustDuration: (Int) -> Unit,
    onResetPreview: () -> Unit,
    onDoneEditing: () -> Unit,
    onDismiss: () -> Unit,
    statusBanner: String? = null,
    canUndoBanner: Boolean = false,
    onUndoScheduleAction: () -> Unit = {},
    nowSeconds: Int = 0,
    isCurrentDay: Boolean = true,
    sleepIntervals: List<com.example.data.sleep.SleepClockArc> = emptyList(),
    focusSessionsByBlockId: Map<String, com.example.data.focus.FocusSession> = emptyMap(),
    nowEpochMillis: Long = System.currentTimeMillis(),
    nowElapsedRealtimeMs: Long? = null,
    currentBootCount: Int? = null,
    zoneId: java.time.ZoneId = java.time.ZoneId.systemDefault(),
    displayDateKey: String? = null,
    spilloverBlocks: List<ScheduleBlock> = emptyList(),
    spilloverFocusSessions: Map<String, com.example.data.focus.FocusSession> = emptyMap()
) {
    val displayConfig = buildClockDisplayConfig(
        facePeriod = expandedPeriod,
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
        displayConfig.wedges.firstOrNull { it.block.id == blk.id }
    }
    val allWeather = amWeather + pmWeather
    val displayedWeather = displayConfig.weatherSlots
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        NotebookPaperBackground {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .widthIn(max = 520.dp)
                    .align(Alignment.Center)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Header: Location + Period Toggle + Close
                val activeWeather = allWeather.firstOrNull {
                    nowMins24 >= toMins24(it.startTime) && nowMins24 < toMins24(it.endTime)
                } ?: displayedWeather.firstOrNull()

                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LocationOn,
                                contentDescription = "Location",
                                tint = InkNavy,
                                modifier = Modifier.size(18.dp)
                            )
                            Column {
                                Text(
                                    text = locationName,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = InkNavy
                                )
                                Text(
                                    text = if (activeWeather != null) {
                                        "Now • ${activeWeather.label} • ${activeWeather.temp}"
                                    } else "Live Forecast",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkMuted
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                modifier = Modifier
                                    .testTag("expanded_period_toggle")
                                    .clip(CircleShape)
                                    .clickable(onClick = onTogglePeriod),
                                shape = CircleShape,
                                color = CardWhite,
                                border = BorderStroke(1.dp, SoftBorderBlue),
                                shadowElevation = 4.dp
                            ) {
                                Text(
                                    text = displayConfig.pillLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkNavy,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }

                            Surface(
                                shape = CircleShape,
                                color = CardWhite,
                                border = BorderStroke(1.dp, SoftBorderBlue),
                                shadowElevation = 4.dp
                            ) {
                                IconButton(
                                    onClick = onDismiss,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .testTag("close_expanded_clock")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Close expanded clock",
                                        tint = InkNavy,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = SoftBorderBlue, thickness = 1.dp)
                }

                // Enlarged Interactive Clock
                Column(
                    modifier = Modifier.padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AnalogScheduleClockFace(
                        displayConfig = displayConfig,
                        nowHours24 = nowHours24,
                        nowMinutes = nowMinutes,
                        nowMins24 = nowMins24,
                        nowSeconds = nowSeconds,
                        selectedBlockId = selectedBlock?.id,
                        highlightedWeatherIdx = selectedWeatherIndex,
                        focusedBlockId = focusedBlockId,
                        nowSecondsOverride = nowSecondsOverride,
                        onTapWeatherHalo = onSelectWeatherSlot,
                        onTapEmptyFace = {
                            if (selectedBlock != null) onDoneEditing() else onTogglePeriod()
                        },
                        onSelectBlock = onSelectBlock,
                        onDragBlockTo = onDragBlockTo,
                        onDropBlock = onDropBlock,
                        modifier = Modifier.size(310.dp)
                    )

                    SelectedActivityBar(
                        selectedBlock = selectedBlock,
                        scheduleImpact = scheduleImpact,
                        bedtimeMins = bedtimeMins,
                        onAdjustDuration = onAdjustDuration,
                        onResetPreview = onResetPreview,
                        onDoneEditing = onDoneEditing,
                        selectedWedge = selectedWedge
                    )

                    if (sleepIntervals.isNotEmpty() && selectedBlock == null) {
                        val activeHasArc = displayConfig.visibleSleepArcs.isNotEmpty()
                        val otherFaceLabel = if (expandedPeriod == ClockPeriod.PM) {
                            androidx.compose.ui.res.stringResource(com.example.R.string.sleep_clock_chip_flip_am)
                        } else {
                            androidx.compose.ui.res.stringResource(com.example.R.string.sleep_clock_chip_flip_pm)
                        }
                        SleepIntervalChip(
                            sleepIntervals = sleepIntervals,
                            showFlipHint = !activeHasArc,
                            flipHintLabel = otherFaceLabel,
                            onClick = if (!activeHasArc) onTogglePeriod else null
                        )
                    }
                }

                // Hourly Weather Strip
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(26.dp),
                    color = CardWhite,
                    border = BorderStroke(1.dp, SoftBorderBlue),
                    shadowElevation = 6.dp
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Hourly Weather • ${locationName.substringBefore(",")}",
                                style = MaterialTheme.typography.labelMedium,
                                color = InkNavy
                            )
                            val detailText = if (selectedWeatherIndex != null && selectedWeatherIndex in displayedWeather.indices) {
                                val s = displayedWeather[selectedWeatherIndex]
                                "${s.startTime}–${s.endTime} • ${s.label} • ${s.temp}"
                            } else {
                                "Tap a slot to inspect"
                            }
                            Text(
                                text = detailText,
                                style = MaterialTheme.typography.labelSmall,
                                color = InkMuted
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            displayedWeather.forEachIndexed { idx, slot ->
                                val isSelected = selectedWeatherIndex == idx
                                val isNow = nowMins24 >= toMins24(slot.startTime) && nowMins24 < toMins24(slot.endTime)
                                val borderColor = when {
                                    isSelected -> InkNavy
                                    isNow -> PastelPeriwinkle
                                    else -> SoftBorderBlue
                                }
                                val bgColor = when {
                                    isSelected -> SurfaceContainer
                                    isNow -> SurfaceLow
                                    else -> CardWhite
                                }
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("weather_slot_$idx")
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { onSelectWeatherSlot(idx) },
                                    shape = RoundedCornerShape(14.dp),
                                    color = bgColor,
                                    border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 2.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = slot.startTime,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = InkNavy
                                        )
                                        SketchWeatherGlyphView(
                                            condition = slot.condition,
                                            size = 18.dp,
                                            tint = InkNavy
                                        )
                                        Text(
                                            text = slot.temp,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = InkNavy
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            ScheduleStatusBanner(
                message = statusBanner,
                canUndo = canUndoBanner,
                onUndo = onUndoScheduleAction,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(top = 8.dp)
            )
        }
    }
}
