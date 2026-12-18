package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.repository.ManualSyncUiState
import com.example.ui.theme.CardWhite
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkNavy
import com.example.ui.theme.MatteTerracotta
import com.example.ui.theme.OnlineGreen
import com.example.ui.theme.PastelPeriwinkle
import com.example.ui.theme.SoftBorderBlue
import com.example.ui.theme.SurfaceContainer

@Composable
fun CloudSyncBannerButton(
    syncState: ManualSyncUiState,
    onSyncClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = syncState.isVisible,
        enter = fadeIn(tween(220)) + expandVertically(tween(240)),
        exit = fadeOut(tween(200)) + shrinkVertically(tween(220)),
        modifier = modifier
    ) {
        val hasError = !syncState.errorMessage.isNullOrBlank() && !syncState.isSyncing
        val isSuccess = syncState.justSyncedSuccess && !syncState.isSyncing

        val infiniteTransition = rememberInfiniteTransition(label = "cloud_sync_motion")
        val spinAngle by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = -360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1050, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "sync_icon_spin"
        )
        val pulseScale by infiniteTransition.animateFloat(
            initialValue = 0.92f,
            targetValue = 1.18f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1100, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "sync_pulse_scale"
        )
        val pulseAlpha by infiniteTransition.animateFloat(
            initialValue = 0.35f,
            targetValue = 0.10f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1100, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "sync_pulse_alpha"
        )

        val containerColor by animateColorAsState(
            targetValue = when {
                isSuccess -> OnlineGreen.copy(alpha = 0.12f)
                hasError -> MatteTerracotta.copy(alpha = 0.10f)
                syncState.isSyncing -> SurfaceContainer
                else -> CardWhite
            },
            label = "sync_banner_bg"
        )
        val borderColor by animateColorAsState(
            targetValue = when {
                isSuccess -> OnlineGreen.copy(alpha = 0.45f)
                hasError -> MatteTerracotta.copy(alpha = 0.55f)
                syncState.isSyncing -> PastelPeriwinkle
                else -> SoftBorderBlue
            },
            label = "sync_banner_border"
        )
        val accentColor by animateColorAsState(
            targetValue = when {
                isSuccess -> OnlineGreen
                hasError -> MatteTerracotta
                else -> MaterialTheme.colorScheme.primary
            },
            label = "sync_banner_accent"
        )

        val animatedProgress by animateFloatAsState(
            targetValue = syncState.progressFraction,
            animationSpec = tween(durationMillis = 220),
            label = "sync_progress_fraction"
        )

        val canClick = !syncState.isSyncing && !isSuccess

        Surface(
            color = containerColor,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, borderColor),
            shadowElevation = if (syncState.isSyncing || isSuccess) 1.dp else 3.dp,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(18.dp))
                .clickable(enabled = canClick, onClick = onSyncClick)
                .testTag("manual_cloud_sync_button")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Leading icon with subtle pulse when unsynced or smooth rotation while syncing
                Box(
                    modifier = Modifier.size(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (!syncState.isSyncing && !isSuccess) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .graphicsLayer {
                                    scaleX = pulseScale
                                    scaleY = pulseScale
                                }
                                .clip(CircleShape)
                                .background(accentColor.copy(alpha = pulseAlpha))
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(accentColor.copy(alpha = 0.13f)),
                        contentAlignment = Alignment.Center
                    ) {
                        AnimatedContent(
                            targetState = isSuccess,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            label = "sync_leading_icon"
                        ) { completed ->
                            if (completed) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = stringResource(R.string.sync_cd_success),
                                    tint = OnlineGreen,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Sync,
                                    contentDescription = stringResource(R.string.sync_cd_icon),
                                    tint = accentColor,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .graphicsLayer {
                                            rotationZ = if (syncState.isSyncing) spinAngle else 0f
                                        }
                                )
                            }
                        }
                    }
                }

                // Title + Status / Progress / Error
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    val titleText = when {
                        syncState.isSyncing -> stringResource(R.string.sync_state_syncing)
                        isSuccess -> stringResource(R.string.sync_state_completed)
                        hasError -> stringResource(R.string.sync_state_retry)
                        else -> stringResource(R.string.sync_action_label)
                    }
                    Text(
                        text = titleText,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp
                        ),
                        color = when {
                            isSuccess -> Color(0xFF157F42)
                            hasError -> MatteTerracotta
                            else -> InkNavy
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    when {
                        syncState.isSyncing -> {
                            LinearProgressIndicator(
                                progress = { animatedProgress.coerceAtLeast(0.08f) },
                                color = InkNavy,
                                trackColor = SoftBorderBlue,
                                strokeCap = StrokeCap.Round,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(CircleShape)
                                    .testTag("manual_cloud_sync_progress")
                            )
                        }
                        hasError -> {
                            Text(
                                text = syncState.errorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                color = MatteTerracotta,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("manual_cloud_sync_error")
                            )
                        }
                        !isSuccess && syncState.pendingCount > 0 -> {
                            val count = syncState.pendingCount
                            val subtitle = if (count == 1) {
                                "1 local update not yet in Firebase"
                            } else {
                                "$count local updates not yet in Firebase"
                            }
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                color = InkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Trailing badge + CTA chip
                when {
                    syncState.isSyncing -> {
                        val stepLabel = if (syncState.totalSteps > 0) {
                            "${syncState.syncedSteps}/${syncState.totalSteps}"
                        } else {
                            "…"
                        }
                        Text(
                            text = stepLabel,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = InkMuted
                        )
                    }
                    isSuccess -> Unit
                    else -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (syncState.pendingCount > 0) {
                                Surface(
                                    color = accentColor.copy(alpha = 0.14f),
                                    shape = CircleShape,
                                    modifier = Modifier.testTag("manual_cloud_sync_badge")
                                ) {
                                    Text(
                                        text = syncState.pendingCount.toString(),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp
                                        ),
                                        color = accentColor,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Surface(
                                color = accentColor,
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (hasError) {
                                            stringResource(R.string.sync_action_retry_cta)
                                        } else {
                                            stringResource(R.string.sync_action_cta)
                                        },
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.sp
                                        ),
                                        color = if (hasError) Color.White else MaterialTheme.colorScheme.onPrimary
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
