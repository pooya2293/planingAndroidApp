package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.ScheduleSend
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.ScheduleBlock
import com.example.data.model.formatDurationShort
import com.example.ui.theme.CardWhite
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkNavy
import com.example.ui.theme.MatteCoral
import com.example.ui.theme.MatteTerracotta
import com.example.ui.theme.OnlineGreen
import com.example.ui.theme.PastelPeriwinkle
import com.example.ui.theme.ProgressBlueEnd
import com.example.ui.theme.ProgressLavenderStart
import com.example.ui.theme.SoftBorderBlue
import com.example.ui.theme.SurfaceContainer
import com.example.ui.theme.SurfaceLow
import com.example.ui.theme.OnInkNavy

data class ActivityStartPromptState(
    val dateKey: String,
    val block: ScheduleBlock,
    val nextAlternatives: List<ScheduleBlock>,
    val isDeclineExpanded: Boolean = false,
    val selectedAlternativeBlockId: String? = null
)

data class ActivityEndPromptState(
    val dateKey: String,
    val block: ScheduleBlock,
    val isContinueExpanded: Boolean = false,
    val pendingExtensionMins: Int? = null,
    val remainingTimeoutSeconds: Int = 15,
    val isPaused: Boolean = false
)

/**
 * Full-screen Scheduled Now decision overlay closely following the uploaded reference layout
 * (`image_72ad47dd.png`), plus Scenario 2 Decline & 3-Alternative resolution actions.
 */
@Composable
fun ActivityStartDecisionOverlay(
    state: ActivityStartPromptState,
    onAcceptStart: () -> Unit,
    onExpandDecline: () -> Unit,
    onPostpone: () -> Unit,
    onSkipDelete: () -> Unit,
    onSelectAlternative: (String?) -> Unit,
    onDeleteCurrentKeepAlternative: (String) -> Unit,
    onReplaceCurrentWithAlternative: (String) -> Unit,
    onDismissIgnore: () -> Unit
) {
    val selectedAlt = state.nextAlternatives.firstOrNull { it.id == state.selectedAlternativeBlockId }

    Dialog(
        onDismissRequest = onDismissIgnore,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        NotebookPaperBackground(
            modifier = Modifier
                .fillMaxSize()
                .testTag("activity_start_decision_overlay")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .widthIn(max = 460.dp)
                    .align(Alignment.Center)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(10.dp))

                // Top "Scheduled Now" Pill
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
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(InkNavy)
                        )
                        Text(
                            text = "Scheduled Now",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = InkNavy
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                Text(
                    text = "Ready to focus?",
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 30.sp
                    ),
                    color = InkNavy,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "It's time to work on your planned activity.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = InkMuted,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(28.dp))

                // Main White Activity Card
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("start_prompt_activity_card"),
                    shape = RoundedCornerShape(28.dp),
                    color = CardWhite,
                    border = BorderStroke(1.dp, SoftBorderBlue),
                    shadowElevation = 10.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 22.dp, vertical = 26.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Surface(
                            modifier = Modifier.size(66.dp),
                            shape = RoundedCornerShape(20.dp),
                            color = state.block.fillColor.copy(alpha = 0.16f)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                SketchBlockIconView(
                                    icon = state.block.icon,
                                    size = 32.dp,
                                    tint = InkNavy
                                )
                            }
                        }

                        Text(
                            text = state.block.label,
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = InkNavy,
                            textAlign = TextAlign.Center
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = SurfaceContainer
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Schedule,
                                        contentDescription = null,
                                        tint = InkMuted,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "${state.block.start} - ${state.block.end}",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                                        color = InkMuted
                                    )
                                }
                            }

                            Surface(
                                shape = CircleShape,
                                color = SurfaceContainer
                            ) {
                                Text(
                                    text = formatDurationShort(state.block.durationMins),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = InkNavy,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                                .height(5.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(ProgressLavenderStart, ProgressBlueEnd)
                                    )
                                )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(28.dp))

                // Primary Decision Area:
                // 1) If an alternative card is selected -> show the 2 alternative resolution buttons immediately
                // 2) Else if user tapped "Not now" -> show Postpone & Skip/Delete buttons with icons
                // 3) Else -> show "Yes, let's start" & "Not now"
                when {
                    selectedAlt != null -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Selected: ${selectedAlt.label} (${selectedAlt.start})",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = InkNavy
                            )
                            Text(
                                text = "Back",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = InkMuted,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { onSelectAlternative(null) }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }

                        Button(
                            onClick = { onReplaceCurrentWithAlternative(selectedAlt.id) },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = InkNavy,
                                contentColor = OnInkNavy
                            ),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("alt_action_replace_slot")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SwapHoriz,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(
                                text = "Replace Original Slot & Focus",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("alt_action_delete_keep_separate")
                                .clip(CircleShape)
                                .clickable { onDeleteCurrentKeepAlternative(selectedAlt.id) },
                            shape = CircleShape,
                            color = CardWhite,
                            border = BorderStroke(1.2.dp, SoftBorderBlue),
                            shadowElevation = 4.dp
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = null,
                                    tint = MatteTerracotta,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.size(8.dp))
                                Text(
                                    text = "Delete Current & Keep ${selectedAlt.start}",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = InkNavy
                                )
                            }
                        }
                    }

                    state.isDeclineExpanded -> {
                        Text(
                            text = "What would you like to do with ${state.block.label}?",
                            style = MaterialTheme.typography.labelLarge,
                            color = InkMuted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(bottom = 12.dp)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(58.dp)
                                    .testTag("start_decision_postpone")
                                    .clip(RoundedCornerShape(20.dp))
                                    .clickable(onClick = onPostpone),
                                shape = RoundedCornerShape(20.dp),
                                color = CardWhite,
                                border = BorderStroke(1.2.dp, PastelPeriwinkle),
                                shadowElevation = 5.dp
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ScheduleSend,
                                        contentDescription = "Postpone",
                                        tint = InkNavy,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.size(8.dp))
                                    Text(
                                        text = "Postpone",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = InkNavy
                                    )
                                }
                            }

                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(58.dp)
                                    .testTag("start_decision_skip")
                                    .clip(RoundedCornerShape(20.dp))
                                    .clickable(onClick = onSkipDelete),
                                shape = RoundedCornerShape(20.dp),
                                color = CardWhite,
                                border = BorderStroke(1.2.dp, MatteCoral.copy(alpha = 0.7f)),
                                shadowElevation = 5.dp
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteSweep,
                                        contentDescription = "Skip and delete",
                                        tint = MatteTerracotta,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.size(8.dp))
                                    Text(
                                        text = "Skip / Delete",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MatteTerracotta
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        Button(
                            onClick = onAcceptStart,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = InkNavy,
                                contentColor = OnInkNavy
                            ),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .testTag("start_decision_accept")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(
                                text = "Yes, let's start",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("start_decision_not_now")
                                .clip(CircleShape)
                                .clickable(onClick = onExpandDecline),
                            shape = CircleShape,
                            color = CardWhite,
                            border = BorderStroke(1.dp, SoftBorderBlue),
                            shadowElevation = 5.dp
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "Not now",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = InkNavy
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(32.dp))

                // Bottom Alternatives Row (up to 3 non-sleep upcoming scheduled activities)
                if (state.nextAlternatives.isNotEmpty()) {
                    Text(
                        text = "Would you rather do something else?",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkMuted,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        state.nextAlternatives.take(3).forEach { alt ->
                            val isSelected = alt.id == state.selectedAlternativeBlockId
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("alt_card_${alt.id}")
                                    .clip(RoundedCornerShape(22.dp))
                                    .clickable {
                                        onSelectAlternative(if (isSelected) null else alt.id)
                                    },
                                shape = RoundedCornerShape(22.dp),
                                color = CardWhite,
                                border = BorderStroke(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) InkNavy else SoftBorderBlue
                                ),
                                shadowElevation = if (isSelected) 8.dp else 4.dp
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 14.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        modifier = Modifier.size(44.dp),
                                        shape = CircleShape,
                                        color = SurfaceLow,
                                        border = BorderStroke(1.5.dp, alt.fillColor.copy(alpha = 0.65f))
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            SketchBlockIconView(
                                                icon = alt.icon,
                                                size = 20.dp,
                                                tint = InkNavy
                                            )
                                        }
                                    }
                                    Text(
                                        text = alt.label,
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = InkNavy,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center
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

/**
 * Silent Activity Ending Warning overlay triggered 15 seconds before planned actual focus
 * duration completes. Displays a prominent centered 15-to-0 countdown synchronized with
 * [com.example.data.focus.FocusSessionEngine.computeMetrics], Finish Now, Continue
 * (+15m/+30m/+60m), and mandatory extension confirmation before extending.
 */
@Composable
fun ActivityEndDecisionOverlay(
    state: ActivityEndPromptState,
    onFinishNow: () -> Unit,
    onExpandContinue: () -> Unit,
    onRequestExtendMins: (Int) -> Unit,
    onConfirmExtend: () -> Unit,
    onCancelExtend: () -> Unit
) {
    val displaySeconds = state.remainingTimeoutSeconds.coerceAtLeast(0)
    val countdownColor by androidx.compose.animation.animateColorAsState(
        targetValue = when {
            state.isPaused -> InkMuted
            displaySeconds <= 5 -> MatteCoral
            else -> InkNavy
        },
        label = "end_prompt_countdown_color"
    )
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        )
    ) {
        NotebookPaperBackground(
            modifier = Modifier
                .fillMaxSize()
                .testTag("activity_end_decision_overlay")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .widthIn(max = 460.dp)
                    .align(Alignment.Center)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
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
                            imageVector = Icons.Rounded.Timer,
                            contentDescription = null,
                            tint = if (state.isPaused) InkMuted else InkNavy,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (state.isPaused) "Paused" else "Ending Soon",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = if (state.isPaused) InkMuted else InkNavy
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = state.block.label,
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = InkNavy,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Your scheduled activity is about to end. Do you want to finish or continue?",
                    style = MaterialTheme.typography.bodyLarge,
                    color = InkMuted,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(22.dp))

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(28.dp),
                    color = CardWhite,
                    border = BorderStroke(1.dp, SoftBorderBlue),
                    shadowElevation = 10.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 22.dp, vertical = 26.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "${displaySeconds}s",
                                    style = MaterialTheme.typography.displayLarge.copy(
                                        fontSize = 84.sp,
                                        lineHeight = 88.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = countdownColor,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .testTag("end_prompt_countdown_label")
                                        .semantics {
                                            contentDescription = if (state.isPaused) {
                                                "Countdown paused at $displaySeconds seconds remaining"
                                            } else {
                                                "$displaySeconds seconds remaining"
                                            }
                                        }
                                )
                                Text(
                                    text = if (state.isPaused) "Timer paused" else "seconds remaining",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.Medium
                                    ),
                                    color = InkMuted,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                modifier = Modifier.size(34.dp),
                                shape = RoundedCornerShape(10.dp),
                                color = state.block.fillColor.copy(alpha = 0.18f)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    SketchBlockIconView(icon = state.block.icon, size = 18.dp, tint = InkNavy)
                                }
                            }
                            Text(
                                text = "${state.block.start} - ${state.block.end}",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = InkNavy
                            )
                        }

                        val pendingExt = state.pendingExtensionMins
                        if (pendingExt != null) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = SurfaceLow,
                                border = BorderStroke(1.dp, SoftBorderBlue),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("end_extend_confirmation_box")
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(
                                        text = "Are you sure you want to extend this activity by +${pendingExt}m?",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = InkNavy,
                                        textAlign = TextAlign.Center
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = onCancelExtend,
                                            shape = CircleShape,
                                            border = BorderStroke(1.dp, SoftBorderBlue),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("end_extend_cancel")
                                        ) {
                                            Text("Cancel", color = InkNavy)
                                        }
                                        Button(
                                            onClick = onConfirmExtend,
                                            shape = CircleShape,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = InkNavy,
                                                contentColor = OnInkNavy
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("end_extend_confirm")
                                        ) {
                                            Text("Confirm")
                                        }
                                    }
                                }
                            }
                        } else if (state.isContinueExpanded) {
                            Text(
                                text = "Choose extra focus duration:",
                                style = MaterialTheme.typography.labelLarge,
                                color = InkMuted
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                listOf(15, 30, 60).forEach { mins ->
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(50.dp)
                                            .testTag("end_extend_$mins")
                                            .clip(RoundedCornerShape(16.dp))
                                            .clickable { onRequestExtendMins(mins) },
                                        shape = RoundedCornerShape(16.dp),
                                        color = SurfaceLow,
                                        border = BorderStroke(1.2.dp, PastelPeriwinkle)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxSize(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Add,
                                                contentDescription = null,
                                                tint = InkNavy,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = "${mins}m",
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                color = InkNavy
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                Button(
                    onClick = onFinishNow,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = OnlineGreen,
                        contentColor = Color.White
                    ),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("end_decision_finish")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        text = "Finish Now",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }

                if (!state.isContinueExpanded && state.pendingExtensionMins == null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("end_decision_continue")
                            .clip(CircleShape)
                            .clickable(onClick = onExpandContinue),
                        shape = CircleShape,
                        color = CardWhite,
                        border = BorderStroke(1.dp, SoftBorderBlue),
                        shadowElevation = 5.dp
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "Continue",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = InkNavy
                            )
                        }
                    }
                }
            }
        }
    }
}
