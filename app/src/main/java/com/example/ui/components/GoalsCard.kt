package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.TrackChanges
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.data.model.GoalItem
import com.example.ui.theme.CardWhite
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkNavy
import com.example.ui.theme.PastelPeriwinkle
import com.example.ui.theme.SoftBorderBlue
import com.example.ui.theme.SurfaceContainer
import com.example.ui.theme.OnInkNavy
import kotlin.math.roundToInt

@Composable
fun GoalsCard(
    goals: List<GoalItem>,
    onUpdateGoalPercent: (GoalItem, Int) -> Unit,
    modifier: Modifier = Modifier,
    fillCardHeight: Boolean = false
) {
    var editingGoal by remember { mutableStateOf<GoalItem?>(null) }
    var showAllGoals by remember { mutableStateOf(false) }

    Surface(
        modifier = if (fillCardHeight) modifier.fillMaxWidth().fillMaxHeight() else modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        color = CardWhite.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, SoftBorderBlue),
        shadowElevation = 6.dp
    ) {
        Column(
            modifier = Modifier
                .let { if (fillCardHeight) it.fillMaxHeight() else it }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.TrackChanges,
                        contentDescription = null,
                        tint = InkNavy,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Your Goals",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = InkNavy
                    )
                }

                Text(
                    text = "See all >",
                    style = MaterialTheme.typography.labelMedium,
                    color = InkNavy.copy(alpha = 0.78f),
                    modifier = Modifier
                        .testTag("see_all_goals")
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showAllGoals = true }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }

            Box(
                modifier = if (fillCardHeight) Modifier.fillMaxWidth().weight(1f) else Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    goals.take(4).forEach { goal ->
                        GoalGaugeItem(
                            goal = goal,
                            onClick = { editingGoal = goal },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }

    editingGoal?.let { goal ->
        EditGoalDialog(
            goal = goal,
            onSave = { newPct ->
                onUpdateGoalPercent(goal, newPct)
                editingGoal = null
            },
            onDismiss = { editingGoal = null }
        )
    }

    if (showAllGoals) {
        AllGoalsDialog(
            goals = goals,
            onSelectGoal = {
                showAllGoals = false
                editingGoal = it
            },
            onDismiss = { showAllGoals = false }
        )
    }
}

@Composable
fun GoalGaugeItem(
    goal: GoalItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .testTag("goal_item_${goal.id}")
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier.size(64.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val scale = size.minDimension / 72f
                val cx = size.width / 2f
                val cy = size.height / 2f
                val rTrack = 29f * scale
                val strokeTrack = 6.5f * scale

                drawCircle(
                    color = SurfaceContainer,
                    radius = rTrack,
                    center = Offset(cx, cy),
                    style = Stroke(width = strokeTrack)
                )
                drawArc(
                    color = Color(goal.fillHex),
                    startAngle = -90f,
                    sweepAngle = (goal.percent.coerceIn(0, 100) / 100f) * 360f,
                    useCenter = false,
                    topLeft = Offset(cx - rTrack, cy - rTrack),
                    size = Size(rTrack * 2f, rTrack * 2f),
                    style = Stroke(width = strokeTrack, cap = StrokeCap.Round)
                )
                drawCircle(
                    color = SoftBorderBlue,
                    radius = 32.5f * scale,
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.dp.toPx())
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                SketchBlockIconView(icon = goal.icon, size = 15.dp, tint = InkNavy)
                Text(
                    text = "${goal.percent}%",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = InkNavy
                )
            }
        }

        Text(
            text = goal.title,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = InkNavy,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun EditGoalDialog(
    goal: GoalItem,
    onSave: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var sliderVal by remember { mutableFloatStateOf(goal.percent.toFloat()) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = CardWhite,
            border = BorderStroke(1.dp, SoftBorderBlue),
            shadowElevation = 10.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SketchBlockIconView(icon = goal.icon, size = 22.dp, tint = InkNavy)
                    Text(
                        text = "${goal.title} Goal • ${sliderVal.roundToInt()}%",
                        style = MaterialTheme.typography.headlineMedium,
                        color = InkNavy
                    )
                }
                Slider(
                    value = sliderVal,
                    onValueChange = { sliderVal = it },
                    valueRange = 0f..100f,
                    colors = SliderDefaults.colors(
                        thumbColor = InkNavy,
                        activeTrackColor = PastelPeriwinkle,
                        inactiveTrackColor = SurfaceContainer
                    )
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Surface(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(onClick = onDismiss),
                        shape = CircleShape,
                        color = SurfaceContainer,
                        border = BorderStroke(1.dp, SoftBorderBlue)
                    ) {
                        Text(
                            text = "Cancel",
                            style = MaterialTheme.typography.labelLarge,
                            color = InkNavy,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                    Box(modifier = Modifier.size(8.dp))
                    Surface(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { onSave(sliderVal.roundToInt()) },
                        shape = CircleShape,
                        color = InkNavy
                    ) {
                        Text(
                            text = "Save",
                            style = MaterialTheme.typography.labelLarge,
                            color = OnInkNavy,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AllGoalsDialog(
    goals: List<GoalItem>,
    onSelectGoal: (GoalItem) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = CardWhite,
            border = BorderStroke(1.dp, SoftBorderBlue),
            shadowElevation = 10.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "All Wellness Goals",
                    style = MaterialTheme.typography.headlineMedium,
                    color = InkNavy
                )
                goals.forEach { goal ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSelectGoal(goal) }
                            .padding(vertical = 8.dp, horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SketchBlockIconView(icon = goal.icon, size = 20.dp, tint = InkNavy)
                            Text(
                                text = goal.title,
                                style = MaterialTheme.typography.bodyLarge,
                                color = InkNavy
                            )
                        }
                        Text(
                            text = "${goal.percent}%",
                            style = MaterialTheme.typography.titleMedium,
                            color = InkMuted
                        )
                    }
                }
                Surface(
                    modifier = Modifier
                        .align(Alignment.End)
                        .clip(CircleShape)
                        .clickable(onClick = onDismiss),
                    shape = CircleShape,
                    color = InkNavy
                ) {
                    Text(
                        text = "Done",
                        style = MaterialTheme.typography.labelLarge,
                        color = OnInkNavy,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}
