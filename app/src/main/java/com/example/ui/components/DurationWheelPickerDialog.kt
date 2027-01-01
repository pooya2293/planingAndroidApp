package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.formatDurationShort
import com.example.ui.theme.CardWhite
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkNavy
import com.example.ui.theme.MatteTerracotta
import com.example.ui.theme.OnInkNavy
import com.example.ui.theme.SoftBorderBlue
import com.example.ui.theme.SurfaceLow
import java.util.Locale

internal val DURATION_HOUR_VALUES: List<Int> = (0..23).toList()
internal val DURATION_MINUTE_VALUES: List<Int> = (0..55 step 5).toList()
internal const val MAX_WHEEL_DURATION_MINS: Int = 23 * 60 + 55

internal data class DurationWheelParts(
    val hours: Int,
    val minutes: Int
)

internal fun durationMinuteValuesForMax(maxDurationMins: Int): List<Int> {
    val safeMax = maxDurationMins.coerceIn(1, MAX_WHEEL_DURATION_MINS)
    return if (safeMax < 5) (0..safeMax).toList() else DURATION_MINUTE_VALUES
}

/**
 * Converts a canonical duration in minutes into Hours (0..23) and stepped Minutes,
 * preserving exact values when [maxDurationMins] is below 5 minutes and rounding to
 * the nearest 5-minute slot for normal durations while respecting positive minimums.
 */
internal fun toDurationWheelParts(
    totalMinutes: Int,
    minDurationMins: Int = 5,
    maxDurationMins: Int = MAX_WHEEL_DURATION_MINS
): DurationWheelParts {
    val safeMax = maxDurationMins.coerceIn(0, MAX_WHEEL_DURATION_MINS)
    val clamped = totalMinutes.coerceIn(0, safeMax)
    if (safeMax in 1..4) {
        val exact = clamped.coerceIn(minDurationMins.coerceIn(0, safeMax), safeMax)
        return DurationWheelParts(hours = 0, minutes = exact)
    }
    val rounded = ((clamped + 2) / 5) * 5
    val flooredToValid = if (rounded < minDurationMins && minDurationMins > 0) {
        ((minDurationMins + 4) / 5) * 5
    } else {
        rounded
    }
    val finalMins = flooredToValid.coerceIn(0, MAX_WHEEL_DURATION_MINS)
    return DurationWheelParts(
        hours = (finalMins / 60).coerceIn(0, 23),
        minutes = (finalMins % 60).let { m -> (m / 5) * 5 }.coerceIn(0, 55)
    )
}

internal fun fromDurationWheelParts(hours: Int, minutes: Int): Int =
    (hours.coerceIn(0, 23) * 60 + minutes.coerceIn(0, 55)).coerceIn(0, MAX_WHEEL_DURATION_MINS)

internal fun formatDurationWheelDigits(hours: Int, minutes: Int): String =
    String.format(Locale.US, "%02d : %02d", hours.coerceIn(0, 23), minutes.coerceIn(0, 55))

/**
 * Clickable duration pill/chip used in activity creation and editing forms so the entire duration
 * display area clearly communicates that it can be tapped to open the Time Picker Wheel.
 */
@Composable
fun ClickableDurationChip(
    durationMins: Int,
    accentColor: Color,
    labelPrefix: String = "Duration: ",
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val formatted = formatDurationShort(durationMins)
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = accentColor.copy(alpha = 0.24f),
        border = BorderStroke(1.dp, InkNavy.copy(alpha = 0.28f)),
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .semantics {
                role = Role.Button
                contentDescription = "Edit duration, currently $formatted"
            }
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Schedule,
                contentDescription = null,
                tint = InkNavy,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = "$labelPrefix$formatted",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum"
                ),
                color = InkNavy
            )
            Icon(
                imageVector = Icons.Rounded.Edit,
                contentDescription = null,
                tint = InkNavy.copy(alpha = 0.72f),
                modifier = Modifier.size(13.dp)
            )
        }
    }
}

/**
 * Material 3 dialog presenting an interactive two-column Hours (00–23) / Minutes (00–55, 5m steps)
 * Time Picker Wheel with live duration preview, validation, Cancel, and Confirm actions.
 */
@Composable
fun DurationWheelPickerDialog(
    initialDurationMins: Int,
    accentColor: Color = Color(0xFFE5BC63L),
    title: String = "Activity Duration",
    minDurationMins: Int = 5,
    maxDurationMins: Int = MAX_WHEEL_DURATION_MINS,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val safeMax = maxDurationMins.coerceIn(minDurationMins.coerceAtLeast(1), MAX_WHEEL_DURATION_MINS)
    val minuteValues = durationMinuteValuesForMax(safeMax)
    val initialParts = toDurationWheelParts(
        totalMinutes = initialDurationMins,
        minDurationMins = minDurationMins,
        maxDurationMins = safeMax
    )

    var selectedHours by rememberSaveable(initialDurationMins, safeMax) {
        mutableIntStateOf(initialParts.hours)
    }
    var selectedMinutes by rememberSaveable(initialDurationMins, safeMax) {
        mutableIntStateOf(initialParts.minutes)
    }

    val selectedTotalMins = fromDurationWheelParts(selectedHours, selectedMinutes)
    val validationMessage = when {
        selectedTotalMins < minDurationMins ->
            "Duration must be at least ${formatDurationShort(minDurationMins)}"
        selectedTotalMins > safeMax ->
            "Maximum duration here is ${formatDurationShort(safeMax)}"
        else -> null
    }
    val isValid = validationMessage == null

    val itemHeight = 44.dp
    val wheelHeight = itemHeight * 3

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = CardWhite,
                border = BorderStroke(1.dp, SoftBorderBlue),
                shadowElevation = 10.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 380.dp)
                    .testTag("duration_picker_dialog")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = InkNavy,
                        textAlign = TextAlign.Center
                    )

                    // Live formatted duration preview
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = accentColor.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp, horizontal = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = formatDurationWheelDigits(selectedHours, selectedMinutes),
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 28.sp,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = if (isValid) InkNavy else MatteTerracotta,
                                modifier = Modifier.testTag("duration_picker_preview_digits")
                            )
                            Text(
                                text = if (selectedTotalMins > 0) {
                                    formatDurationShort(selectedTotalMins)
                                } else {
                                    "0m"
                                },
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = if (isValid) InkMuted else MatteTerracotta,
                                modifier = Modifier.testTag("duration_picker_preview_label")
                            )
                        }
                    }

                    // Two-column mechanical wheel picker
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = SurfaceLow,
                        border = BorderStroke(1.dp, SoftBorderBlue),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(wheelHeight),
                                contentAlignment = Alignment.Center
                            ) {
                                // Selection highlight track
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(itemHeight)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(CardWhite)
                                        .border(1.2.dp, SoftBorderBlue, RoundedCornerShape(14.dp))
                                        .background(accentColor.copy(alpha = 0.12f))
                                )

                                Row(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    CombinationWheelColumn(
                                        values = DURATION_HOUR_VALUES,
                                        selectedValue = selectedHours,
                                        formatValue = { String.format(Locale.US, "%02d", it) },
                                        itemHeight = itemHeight,
                                        testTag = "duration_picker_hour_wheel",
                                        accessibilityLabel = "Duration hours, 0 to 23",
                                        onUserInteraction = {},
                                        onValueSelected = { newHour -> selectedHours = newHour },
                                        looping = false,
                                        selectedFontSize = 24.sp,
                                        unselectedFontSize = 18.sp,
                                        itemContentDescription = { h ->
                                            if (h == 1) "1 hour" else "$h hours"
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                    )

                                    Text(
                                        text = ":",
                                        style = MaterialTheme.typography.headlineSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 24.sp
                                        ),
                                        color = InkNavy,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.width(20.dp)
                                    )

                                    CombinationWheelColumn(
                                        values = minuteValues,
                                        selectedValue = selectedMinutes,
                                        formatValue = { String.format(Locale.US, "%02d", it) },
                                        itemHeight = itemHeight,
                                        testTag = "duration_picker_minute_wheel",
                                        accessibilityLabel = if (safeMax < 5) {
                                            "Duration minutes, 0 to $safeMax"
                                        } else {
                                            "Duration minutes, 0 to 55 in 5-minute increments"
                                        },
                                        onUserInteraction = {},
                                        onValueSelected = { newMin -> selectedMinutes = newMin },
                                        looping = false,
                                        selectedFontSize = 24.sp,
                                        unselectedFontSize = 18.sp,
                                        itemContentDescription = { m ->
                                            if (m == 1) "1 minute" else "$m minutes"
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                    )
                                }

                                // Soft top & bottom fade masks showing partial adjacent values
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(itemHeight * 0.65f)
                                        .align(Alignment.TopCenter)
                                        .background(
                                            Brush.verticalGradient(
                                                colors = listOf(SurfaceLow.copy(alpha = 0.86f), Color.Transparent)
                                            )
                                        )
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(itemHeight * 0.65f)
                                        .align(Alignment.BottomCenter)
                                        .background(
                                            Brush.verticalGradient(
                                                colors = listOf(Color.Transparent, SurfaceLow.copy(alpha = 0.86f))
                                            )
                                        )
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = "Hours",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = InkMuted,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "|",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = SoftBorderBlue,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.width(20.dp)
                                )
                                Text(
                                    text = "Minutes",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = InkMuted,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    if (validationMessage != null) {
                        Text(
                            text = validationMessage,
                            style = MaterialTheme.typography.labelMedium,
                            color = MatteTerracotta,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("duration_picker_error")
                        )
                    }

                    HorizontalDivider(color = SoftBorderBlue.copy(alpha = 0.7f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, SoftBorderBlue),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("duration_picker_cancel_button")
                        ) {
                            Text(
                                text = "Cancel",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = InkNavy
                            )
                        }

                        Button(
                            onClick = {
                                if (isValid) {
                                    onConfirm(selectedTotalMins)
                                }
                            },
                            enabled = isValid,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = InkNavy,
                                contentColor = OnInkNavy,
                                disabledContainerColor = InkNavy.copy(alpha = 0.35f),
                                disabledContentColor = OnInkNavy.copy(alpha = 0.65f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("duration_picker_confirm_button")
                        ) {
                            Text(
                                text = "Confirm",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    }
                }
            }
        }
    }
}
