package com.example.ui.stats

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.data.sleep.SleepRecord
import com.example.data.sleep.formatMinutesOfDay
import com.example.data.sleep.formatSleepDuration
import com.example.ui.theme.CardWhite
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkNavy
import com.example.ui.theme.SoftBorderBlue
import com.example.ui.theme.SurfaceContainer
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

private val SleepAccentIndigo = Color(0xFF4A5BA8)

@Composable
internal fun SleepEditDialog(
    dateKey: String,
    existingRecord: SleepRecord?,
    onSave: (dateKey: String, bedtimeEpochMs: Long, wakeEpochMs: Long) -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val zoneId = remember { ZoneId.systemDefault() }
    val wakeDate = remember(dateKey) {
        runCatching { LocalDate.parse(dateKey) }.getOrDefault(LocalDate.now())
    }

    val initialBedMins = remember(existingRecord, zoneId) {
        if (existingRecord != null) {
            val zdt = Instant.ofEpochMilli(existingRecord.bedtimeEpochMs).atZone(zoneId)
            zdt.hour * 60 + zdt.minute
        } else {
            23 * 60
        }
    }
    val initialWakeMins = remember(existingRecord, zoneId) {
        if (existingRecord != null) {
            val zdt = Instant.ofEpochMilli(existingRecord.wakeEpochMs).atZone(zoneId)
            zdt.hour * 60 + zdt.minute
        } else {
            7 * 60
        }
    }

    var bedtimeMins by remember(dateKey, existingRecord) { mutableIntStateOf(initialBedMins) }
    var wakeMins by remember(dateKey, existingRecord) { mutableIntStateOf(initialWakeMins) }

    val durationMins = remember(bedtimeMins, wakeMins) {
        if (bedtimeMins > wakeMins) {
            (1440 - bedtimeMins) + wakeMins
        } else {
            wakeMins - bedtimeMins
        }
    }

    val isValid = durationMins > 0

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = CardWhite,
            border = BorderStroke(1.dp, SoftBorderBlue),
            shadowElevation = 8.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("sleep_edit_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(
                                if (existingRecord != null) R.string.sleep_edit_dialog_title
                                else R.string.sleep_edit_dialog_new_title
                            ),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = InkNavy
                        )
                        Text(
                            text = dateKey,
                            style = MaterialTheme.typography.labelSmall,
                            color = InkMuted
                        )
                    }
                    if (existingRecord != null) {
                        IconButton(
                            onClick = {
                                onDelete(existingRecord.id)
                                onDismiss()
                            },
                            modifier = Modifier.testTag("sleep_edit_delete_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.sleep_edit_delete),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }

                SleepTimeStepperRow(
                    label = stringResource(R.string.sleep_report_bedtime),
                    icon = Icons.Rounded.Bedtime,
                    minutesOfDay = bedtimeMins,
                    testTagPrefix = "sleep_bedtime",
                    onAdjust = { delta ->
                        bedtimeMins = ((bedtimeMins + delta) % 1440 + 1440) % 1440
                    }
                )

                SleepTimeStepperRow(
                    label = stringResource(R.string.sleep_report_wake),
                    icon = Icons.Rounded.WbSunny,
                    minutesOfDay = wakeMins,
                    testTagPrefix = "sleep_wake",
                    onAdjust = { delta ->
                        wakeMins = ((wakeMins + delta) % 1440 + 1440) % 1440
                    }
                )

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = SleepAccentIndigo.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, SleepAccentIndigo.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.sleep_report_daily_duration),
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = InkNavy
                        )
                        Text(
                            text = formatSleepDuration(durationMins),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = SleepAccentIndigo,
                            modifier = Modifier.testTag("sleep_edit_duration_preview")
                        )
                    }
                }

                Text(
                    text = if (isValid) {
                        stringResource(R.string.sleep_edit_overnight_hint)
                    } else {
                        stringResource(R.string.sleep_edit_error_duration)
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = if (isValid) InkMuted else MaterialTheme.colorScheme.error
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("sleep_edit_cancel_button")
                    ) {
                        Text(
                            text = stringResource(R.string.sleep_edit_cancel),
                            maxLines = 1
                        )
                    }
                    Button(
                        onClick = {
                            val bedDate = if (bedtimeMins > wakeMins) wakeDate.minusDays(1) else wakeDate
                            val bedEpoch = bedDate.atTime(
                                LocalTime.of(bedtimeMins / 60, bedtimeMins % 60)
                            ).atZone(zoneId).toInstant().toEpochMilli()
                            val wakeEpoch = wakeDate.atTime(
                                LocalTime.of(wakeMins / 60, wakeMins % 60)
                            ).atZone(zoneId).toInstant().toEpochMilli()
                            onSave(dateKey, bedEpoch, wakeEpoch)
                            onDismiss()
                        },
                        enabled = isValid,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SleepAccentIndigo),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("sleep_edit_save_button")
                    ) {
                        Text(
                            text = stringResource(R.string.sleep_edit_save),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SleepTimeStepperRow(
    label: String,
    icon: ImageVector,
    minutesOfDay: Int,
    testTagPrefix: String,
    onAdjust: (Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceContainer.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = SleepAccentIndigo,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = InkNavy
                )
            }
            Text(
                text = formatMinutesOfDay(minutesOfDay),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = InkNavy,
                modifier = Modifier.testTag("${testTagPrefix}_value")
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = { onAdjust(-60) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("${testTagPrefix}_minus_hour")
            ) {
                Text("-1h", fontSize = 12.sp, color = InkNavy)
            }
            IconButton(
                onClick = { onAdjust(-15) },
                modifier = Modifier.testTag("${testTagPrefix}_minus_15m")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Remove,
                    contentDescription = "Subtract 15 minutes",
                    tint = InkNavy
                )
            }
            IconButton(
                onClick = { onAdjust(15) },
                modifier = Modifier.testTag("${testTagPrefix}_plus_15m")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Add 15 minutes",
                    tint = InkNavy
                )
            }
            TextButton(
                onClick = { onAdjust(60) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("${testTagPrefix}_plus_hour")
            ) {
                Text("+1h", fontSize = 12.sp, color = InkNavy)
            }
        }
    }
}
