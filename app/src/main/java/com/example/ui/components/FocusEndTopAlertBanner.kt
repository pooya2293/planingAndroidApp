package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notifications.ScheduleNotificationChannels
import com.example.ui.theme.CardWhite
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkNavy
import com.example.ui.theme.MatteCoral
import com.example.ui.theme.SoftBorderBlue
import com.example.ui.theme.SurfaceContainer
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * State for the swipe-to-dismiss top-of-screen focus end-time alert banner.
 * All timing values are derived directly from [com.example.data.focus.FocusSessionEngine.computeMetrics].
 */
data class FocusEndTopAlertState(
    val warningKey: String,
    val dateKey: String,
    val blockId: String,
    val blockLabel: String,
    val remainingSeconds: Int,
    val remainingFocusMs: Long,
    val isPaused: Boolean,
    val isFinalWindow: Boolean
) {
    val safeRemainingSeconds: Int
        get() = remainingSeconds.coerceAtLeast(0)

    val countdownText: String
        get() {
            val base = ScheduleNotificationChannels.formatRemainingSecondsLabel(safeRemainingSeconds)
            return if (isPaused) "Paused • $base" else base
        }

    val titleText: String
        get() = if (isPaused) "$blockLabel • Paused" else "$blockLabel • Ending Soon"
}

/**
 * Notification-style top-of-screen alert banner for an active focus session approaching its end time.
 * Supports smooth horizontal swipe left or right to dismiss the banner only; it never cancels the
 * Android system notification, never alters focus-session state, and never suppresses the final
 * 15-second Finish / Continue dialog.
 */
@Composable
fun FocusEndTopAlertBanner(
    state: FocusEndTopAlertState?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = state != null,
        enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(tween(220)),
        exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(tween(180)),
        modifier = modifier
    ) {
        if (state != null) {
            val density = LocalDensity.current
            val scope = rememberCoroutineScope()
            val dismissThresholdPx = with(density) { 88.dp.toPx() }
            val dismissTargetPx = with(density) { 420.dp.toPx() }
            val offsetX = remember(state.warningKey) { Animatable(0f) }

            LaunchedEffect(state.warningKey) {
                offsetX.snapTo(0f)
            }

            val dragProgress = (abs(offsetX.value) / dismissTargetPx).coerceIn(0f, 1f)
            val cardAlpha = (1f - dragProgress * 0.85f).coerceIn(0.15f, 1f)

            val containerColor = if (state.isPaused) SurfaceContainer else CardWhite
            val borderColor = when {
                state.isPaused -> InkNavy.copy(alpha = 0.35f)
                state.isFinalWindow -> MatteCoral
                else -> SoftBorderBlue
            }
            val accentColor = when {
                state.isPaused -> InkMuted
                state.isFinalWindow -> MatteCoral
                else -> InkNavy
            }

            val draggableState = rememberDraggableState { delta ->
                scope.launch {
                    offsetX.snapTo(offsetX.value + delta)
                }
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = containerColor,
                border = BorderStroke(1.5.dp, borderColor),
                shadowElevation = 8.dp,
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
                    .widthIn(max = 460.dp)
                    .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                    .alpha(cardAlpha)
                    .draggable(
                        orientation = Orientation.Horizontal,
                        state = draggableState,
                        onDragStopped = { velocity ->
                            val shouldDismiss =
                                abs(offsetX.value) >= dismissThresholdPx || abs(velocity) >= 750f
                            if (shouldDismiss) {
                                val direction = if (offsetX.value != 0f) {
                                    if (offsetX.value > 0f) 1f else -1f
                                } else {
                                    if (velocity >= 0f) 1f else -1f
                                }
                                scope.launch {
                                    offsetX.animateTo(
                                        targetValue = direction * dismissTargetPx,
                                        animationSpec = tween(durationMillis = 180)
                                    )
                                    onDismiss()
                                }
                            } else {
                                scope.launch {
                                    offsetX.animateTo(
                                        targetValue = 0f,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioMediumBouncy,
                                            stiffness = Spring.StiffnessMedium
                                        )
                                    )
                                }
                            }
                        }
                    )
                    .semantics {
                        liveRegion = LiveRegionMode.Polite
                        contentDescription = "${state.titleText}. ${state.countdownText}. Swipe left or right to dismiss alert."
                    }
                    .testTag("focus_end_top_alert")
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(accentColor.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (state.isPaused) Icons.Rounded.Pause else Icons.Rounded.Alarm,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = state.titleText,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                ),
                                color = InkNavy,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("focus_end_top_alert_title")
                            )
                            Spacer(modifier = Modifier.height(1.dp))
                            Text(
                                text = state.countdownText,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = accentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("focus_end_top_alert_countdown")
                            )
                        }

                        Text(
                            text = "Swipe",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = InkMuted
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Box(
                        modifier = Modifier
                            .width(34.dp)
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(InkMuted.copy(alpha = 0.30f))
                    )
                }
            }
        }
    }
}
