package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected as semanticsSelected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.CardWhite
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkNavy
import com.example.ui.theme.SoftBorderBlue
import com.example.ui.theme.SurfaceContainer
import com.example.ui.theme.OnInkNavy
import com.example.ui.theme.SurfaceLow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.isActive
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs

internal data class Time12Parts(
    val hour12: Int,
    val minute: Int,
    val isPm: Boolean
)

internal fun to12HourParts(totalMins24: Int): Time12Parts {
    val clamped = totalMins24.coerceIn(0, 1440)
    if (clamped == 1440) {
        return Time12Parts(hour12 = 12, minute = 0, isPm = false)
    }
    val h24 = clamped / 60
    val m = clamped % 60
    val isPm = h24 >= 12
    val h12 = when (h24 % 12) {
        0 -> 12
        else -> h24 % 12
    }
    return Time12Parts(hour12 = h12, minute = m, isPm = isPm)
}

internal fun from12HourParts(
    hour12: Int,
    minute: Int,
    isPm: Boolean,
    isEndTime: Boolean = false,
    startMins24: Int = 0
): Int {
    val normalizedHour = hour12.coerceIn(1, 12)
    val hMod12 = if (normalizedHour == 12) 0 else normalizedHour
    val h24 = if (isPm) hMod12 + 12 else hMod12
    val rawMins = (h24 * 60 + minute.coerceIn(0, 59)).coerceIn(0, 1439)
    return if (isEndTime && rawMins == 0 && startMins24 > 0) 1440 else rawMins
}

internal fun formatTime12Label(totalMins24: Int): String {
    val parts = to12HourParts(totalMins24)
    val period = if (parts.isPm) "PM" else "AM"
    return String.format(Locale.US, "%02d:%02d %s", parts.hour12, parts.minute, period)
}

private const val WHEEL_LOOP_CYCLES = 200
private val HOUR_VALUES: List<Int> = (1..12).toList()
private val MINUTE_VALUES: List<Int> = (0..59).toList()

internal fun currentLocalTimeMins24(zoneId: ZoneId = ZoneId.systemDefault()): Int {
    val now = LocalTime.now(zoneId)
    return (now.hour * 60 + now.minute).coerceIn(0, 1439)
}

internal fun millisUntilNextMinute(now: LocalTime = LocalTime.now(ZoneId.systemDefault())): Long {
    val secsIntoMin = now.second.toLong()
    val nanosIntoSec = now.nano.toLong()
    val remainingMs = (60L - secsIntoMin) * 1_000L - (nanosIntoSec / 1_000_000L)
    return remainingMs.coerceIn(50L, 60_000L) + 25L
}

/**
 * Tactile vertical combination-lock Wheel Picker for selecting activity Start or End time.
 * Features independent circular Hour (1..12) and Minute (00..59) wheels plus a stacked AM/PM selector.
 */
@Composable
internal fun TimeWheelPickerCard(
    label: String,
    totalMins24: Int,
    accentColor: Color,
    testTagPrefix: String,
    isEndTime: Boolean = false,
    minValidMins24: Int = 0,
    maxValidMins24: Int = 1440,
    compact: Boolean = false,
    syncWithCurrentTime: Boolean = false,
    currentTimeProvider: () -> LocalTime = { LocalTime.now(ZoneId.systemDefault()) },
    onAutoSyncTimeChanged: ((Int) -> Unit)? = null,
    onManualInteraction: (() -> Unit)? = null,
    onTimeChanged: (Int) -> Unit
) {
    val parts = to12HourParts(totalMins24)
    val latestPartsRef = remember { arrayOf(parts) }
    latestPartsRef[0] = parts

    var isAutoSyncActive by remember(syncWithCurrentTime) { mutableStateOf(syncWithCurrentTime) }
    val latestTotalMins24 by rememberUpdatedState(totalMins24)
    val latestMinValidMins24 by rememberUpdatedState(minValidMins24)
    val latestMaxValidMins24 by rememberUpdatedState(maxValidMins24)
    val latestCurrentTimeProvider by rememberUpdatedState(currentTimeProvider)
    val latestOnAutoSyncTimeChanged by rememberUpdatedState(onAutoSyncTimeChanged)
    val latestOnManualInteraction by rememberUpdatedState(onManualInteraction)
    val latestOnTimeChanged by rememberUpdatedState(onTimeChanged)

    fun stopAutoSync() {
        if (isAutoSyncActive) {
            isAutoSyncActive = false
            latestOnManualInteraction?.invoke()
        }
    }

    // Keep the picker aligned with the device's local wall-clock time on every minute boundary
    // until the user manually interacts with any wheel or AM/PM selector.
    LaunchedEffect(syncWithCurrentTime, isAutoSyncActive) {
        if (!syncWithCurrentTime || !isAutoSyncActive) return@LaunchedEffect
        while (isActive) {
            val now = latestCurrentTimeProvider()
            val nowMins = (now.hour * 60 + now.minute).coerceIn(latestMinValidMins24, latestMaxValidMins24)
            if (nowMins != latestTotalMins24) {
                val callback = latestOnAutoSyncTimeChanged ?: latestOnTimeChanged
                callback(nowMins)
            }
            delay(millisUntilNextMinute(now))
        }
    }

    val itemHeight = if (compact) 32.dp else 36.dp
    val wheelHeight = itemHeight * 3

    fun emitUpdated(
        hour12: Int,
        minute: Int,
        isPm: Boolean,
        preferMidnightEndOnAmToggle: Boolean = false
    ) {
        stopAutoSync()
        val raw = from12HourParts(
            hour12 = hour12,
            minute = minute,
            isPm = isPm,
            isEndTime = isEndTime,
            startMins24 = latestMinValidMins24
        )
        val clamped = if (
            preferMidnightEndOnAmToggle &&
            isEndTime &&
            !isPm &&
            raw < latestMinValidMins24 &&
            latestMinValidMins24 >= 720 &&
            latestMaxValidMins24 >= 1440
        ) {
            1440
        } else {
            raw.coerceIn(latestMinValidMins24, latestMaxValidMins24)
        }
        latestPartsRef[0] = to12HourParts(clamped)
        latestOnTimeChanged(clamped)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("${testTagPrefix}_wheel_card"),
        shape = RoundedCornerShape(16.dp),
        color = SurfaceLow,
        border = BorderStroke(1.dp, SoftBorderBlue)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = if (compact) 8.dp else 10.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = InkNavy
                )
                Surface(
                    modifier = Modifier.testTag("${testTagPrefix}_time_badge"),
                    shape = RoundedCornerShape(10.dp),
                    color = CardWhite,
                    border = BorderStroke(1.dp, SoftBorderBlue)
                ) {
                    Text(
                        text = formatTime12Label(totalMins24),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = InkNavy,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(wheelHeight),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
            ) {
                // Hour & Minute circular combination-lock wheels inside a unified highlight track
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center
                ) {
                    // Center mechanical selection band
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(itemHeight)
                            .clip(RoundedCornerShape(12.dp))
                            .background(CardWhite)
                            .border(
                                width = 1.2.dp,
                                color = SoftBorderBlue,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .background(accentColor.copy(alpha = 0.10f))
                    )

                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CombinationWheelColumn(
                            values = HOUR_VALUES,
                            selectedValue = parts.hour12,
                            formatValue = { String.format(Locale.US, "%02d", it) },
                            itemHeight = itemHeight,
                            testTag = "${testTagPrefix}_hour_wheel",
                            accessibilityLabel = "$label hour",
                            onUserInteraction = { stopAutoSync() },
                            onValueSelected = { newHour ->
                                val latest = latestPartsRef[0]
                                emitUpdated(
                                    hour12 = newHour,
                                    minute = latest.minute,
                                    isPm = latest.isPm
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )

                        Text(
                            text = ":",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = if (compact) 18.sp else 20.sp
                            ),
                            color = InkNavy,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 2.dp)
                        )

                        CombinationWheelColumn(
                            values = MINUTE_VALUES,
                            selectedValue = parts.minute,
                            formatValue = { String.format(Locale.US, "%02d", it) },
                            itemHeight = itemHeight,
                            testTag = "${testTagPrefix}_minute_wheel",
                            accessibilityLabel = "$label minute",
                            onUserInteraction = { stopAutoSync() },
                            onValueSelected = { newMin ->
                                val latest = latestPartsRef[0]
                                emitUpdated(
                                    hour12 = latest.hour12,
                                    minute = newMin,
                                    isPm = latest.isPm
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }

                    // Soft top & bottom fade masks for combination-lock drum curvature
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(itemHeight * 0.72f)
                            .align(Alignment.TopCenter)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(SurfaceLow.copy(alpha = 0.85f), Color.Transparent)
                                )
                            )
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(itemHeight * 0.72f)
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, SurfaceLow.copy(alpha = 0.85f))
                                )
                            )
                    )
                }

                // Easy-to-tap stacked AM / PM selector
                Column(
                    modifier = Modifier
                        .width(56.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceContainer)
                        .border(1.dp, SoftBorderBlue, RoundedCornerShape(12.dp)),
                    verticalArrangement = Arrangement.SpaceEvenly
                ) {
                    AmPmWheelToggleCell(
                        text = "AM",
                        selected = !parts.isPm,
                        testTag = "${testTagPrefix}_am_button",
                        onClick = {
                            stopAutoSync()
                            val latest = latestPartsRef[0]
                            if (latest.isPm) {
                                emitUpdated(
                                    hour12 = latest.hour12,
                                    minute = latest.minute,
                                    isPm = false,
                                    preferMidnightEndOnAmToggle = true
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                    AmPmWheelToggleCell(
                        text = "PM",
                        selected = parts.isPm,
                        testTag = "${testTagPrefix}_pm_button",
                        onClick = {
                            stopAutoSync()
                            val latest = latestPartsRef[0]
                            if (!latest.isPm) {
                                emitUpdated(
                                    hour12 = latest.hour12,
                                    minute = latest.minute,
                                    isPm = true
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun AmPmWheelToggleCell(
    text: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val backgroundColor by animateColorAsState(
        targetValue = if (selected) InkNavy else Color.Transparent,
        animationSpec = tween(durationMillis = 220),
        label = "am_pm_background"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) OnInkNavy else InkMuted,
        animationSpec = tween(durationMillis = 220),
        label = "am_pm_content"
    )

    Box(
        modifier = modifier
            .testTag(testTag)
            .semantics { semanticsSelected = selected }
            .clip(RoundedCornerShape(10.dp))
            .background(backgroundColor)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            ),
            color = contentColor
        )
    }
}

@Composable
internal fun CombinationWheelColumn(
    values: List<Int>,
    selectedValue: Int,
    formatValue: (Int) -> String,
    itemHeight: Dp,
    testTag: String,
    accessibilityLabel: String,
    onUserInteraction: () -> Unit,
    onValueSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    looping: Boolean = true,
    selectedFontSize: androidx.compose.ui.unit.TextUnit = 20.sp,
    unselectedFontSize: androidx.compose.ui.unit.TextUnit = 16.sp,
    itemContentDescription: ((Int) -> String)? = null
) {
    val count = values.size
    val totalVirtualItems = if (looping) count * WHEEL_LOOP_CYCLES else count
    val midCycleBase = if (looping) (WHEEL_LOOP_CYCLES / 2) * count else 0
    val initialSlotOffset = values.indexOf(selectedValue).coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = midCycleBase + initialSlotOffset)
    val snapFlingBehavior = rememberSnapFlingBehavior(lazyListState = listState)
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val itemHeightPx = with(density) { itemHeight.toPx() }.coerceAtLeast(1f)
    val cameraDistancePx = 12f * density.density
    val latestOnUserInteraction by rememberUpdatedState(onUserInteraction)
    val latestOnValueSelected by rememberUpdatedState(onValueSelected)
    val latestSelectedValue by rememberUpdatedState(selectedValue)
    var isProgrammaticScroll by remember { mutableStateOf(false) }

    // Immediately pause any automatic clock sync the instant the user starts dragging a wheel.
    LaunchedEffect(listState.interactionSource) {
        listState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) {
                latestOnUserInteraction()
            }
        }
    }

    // Consume leftover vertical scroll so dragging a wheel inside a scrollable dialog never steals focus.
    val wheelNestedScroll = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset = Offset(x = 0f, y = available.y)
        }
    }

    val centeredVirtualIndex by remember(listState) {
        derivedStateOf { computeCenteredVirtualIndex(listState) }
    }

    // Notify parent cleanly as centered slot changes during user interaction (never during programmatic sync)
    LaunchedEffect(listState) {
        snapshotFlow { if (isProgrammaticScroll) null else centeredVirtualIndex }
            .distinctUntilChanged()
            .drop(1)
            .filterNotNull()
            .collect { virtualIdx ->
                if (virtualIdx in 0 until totalVirtualItems) {
                    val value = values[virtualIdx % count]
                    if (value != latestSelectedValue) {
                        latestOnUserInteraction()
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        latestOnValueSelected(value)
                    }
                }
            }
    }

    // Sync wheel smoothly if external updates (e.g. midnight rollover or clamping) change selectedValue
    val isScrolling by remember(listState) {
        derivedStateOf { listState.isScrollInProgress }
    }
    LaunchedEffect(selectedValue, isScrolling) {
        if (!isScrolling) {
            val targetOffset = values.indexOf(selectedValue)
            if (targetOffset >= 0) {
                val curIdx = computeCenteredVirtualIndex(listState).coerceIn(0, totalVirtualItems - 1)
                if (values[curIdx % count] != selectedValue) {
                    val nearestTarget = if (looping) {
                        nearestVirtualIndex(
                            currentIndex = curIdx,
                            targetMod = targetOffset,
                            cycleSize = count,
                            totalItems = totalVirtualItems
                        )
                    } else {
                        targetOffset
                    }
                    isProgrammaticScroll = true
                    try {
                        listState.animateScrollToItem(nearestTarget)
                    } finally {
                        isProgrammaticScroll = false
                    }
                }
            }
        }
    }

    LazyColumn(
        state = listState,
        flingBehavior = snapFlingBehavior,
        contentPadding = PaddingValues(vertical = itemHeight),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .testTag(testTag)
            .semantics { contentDescription = accessibilityLabel }
            .nestedScroll(wheelNestedScroll)
    ) {
        items(
            count = totalVirtualItems,
            key = { it }
        ) { virtualIdx ->
            val itemValue = values[virtualIdx % count]
            val formatted = formatValue(itemValue)

            val distanceSlots by remember(virtualIdx, listState) {
                derivedStateOf {
                    val layoutInfo = listState.layoutInfo
                    val info = layoutInfo.visibleItemsInfo.firstOrNull { it.index == virtualIdx }
                    if (info == null) {
                        (virtualIdx - centeredVirtualIndex).toFloat()
                    } else {
                        val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2f
                        val itemCenter = info.offset + info.size / 2f
                        (itemCenter - viewportCenter) / itemHeightPx
                    }
                }
            }

            val absDist = abs(distanceSlots)
            val isCentered = absDist < 0.45f
            val itemAlpha = (1f - absDist * 0.64f).coerceIn(0.28f, 1f)
            val itemScale = (1f - absDist * 0.14f).coerceIn(0.82f, 1f)
            val tiltDegrees = (-distanceSlots * 26f).coerceIn(-42f, 42f)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(itemHeight)
                    .clickable(enabled = !isCentered) {
                        latestOnUserInteraction()
                        val tappedValue = values[virtualIdx % count]
                        if (tappedValue != latestSelectedValue) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            latestOnValueSelected(tappedValue)
                        }
                    }
                    .semantics {
                        semanticsSelected = isCentered
                        if (itemContentDescription != null) {
                            contentDescription = itemContentDescription(itemValue)
                        }
                    }
                    .graphicsLayer {
                        alpha = itemAlpha
                        scaleX = itemScale
                        scaleY = itemScale
                        rotationX = tiltDegrees
                        cameraDistance = cameraDistancePx
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = formatted,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = if (isCentered) selectedFontSize else unselectedFontSize,
                        fontWeight = if (isCentered) FontWeight.Bold else FontWeight.Medium,
                        fontFeatureSettings = "tnum"
                    ),
                    color = if (isCentered) InkNavy else InkMuted,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

private fun computeCenteredVirtualIndex(listState: LazyListState): Int {
    val layoutInfo = listState.layoutInfo
    val visible = layoutInfo.visibleItemsInfo
    if (visible.isEmpty()) return listState.firstVisibleItemIndex
    val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
    var bestIdx = listState.firstVisibleItemIndex
    var bestDist = Int.MAX_VALUE
    for (item in visible) {
        val itemCenter = item.offset + item.size / 2
        val dist = abs(itemCenter - viewportCenter)
        if (dist < bestDist) {
            bestDist = dist
            bestIdx = item.index
        }
    }
    return bestIdx
}

private fun nearestVirtualIndex(
    currentIndex: Int,
    targetMod: Int,
    cycleSize: Int,
    totalItems: Int
): Int {
    val cycleBase = currentIndex - (currentIndex % cycleSize)
    val candidates = listOf(
        cycleBase + targetMod,
        cycleBase + cycleSize + targetMod,
        cycleBase - cycleSize + targetMod
    ).filter { it in 0 until totalItems }
    return candidates.minByOrNull { abs(it - currentIndex) }
        ?: ((WHEEL_LOOP_CYCLES / 2) * cycleSize + targetMod)
}
