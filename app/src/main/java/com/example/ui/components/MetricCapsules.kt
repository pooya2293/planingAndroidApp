package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import com.example.data.model.DailyMetrics
import com.example.data.model.QuickLogKind
import com.example.data.model.formatHabitCapsuleValue
import com.example.ui.theme.CardWhite
import com.example.ui.theme.FlameOrangeAccent
import com.example.ui.theme.GoldCoinAccent
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkNavy
import com.example.ui.theme.OnlineGreen
import com.example.ui.theme.PastelPeriwinkle
import com.example.ui.theme.SoftBorderBlue
import com.example.ui.theme.WaterBlueAccent
import java.util.Locale

const val USER_AVATAR_URL =
    "https://lh3.googleusercontent.com/aida/ALJJyrDuwgBmYatH6EHZvFFAOgUrLGBGkWij5YZd9HipdfkrMbHAZjgIObbrk3Wa-KlBjUZg8KLws3fvmBF3FgnXHWWOrvP8KR7p6eWbuRGfNdWSAUUsfz0PyMtQknTnkrxi34o8BOTUwRXKxu1skzhCBCKoMBPLAkmp7ASbEIPQbYFGJfha8O2Y6b6KG5SUUprUW6UxD9yH2b9B5J3bDEFvr2ZUduToab7MPvyd1MjMubIyem-umKp11w"

@Composable
fun TopProfileStrip(
    formattedDate: String,
    streakDays: Int,
    earnedUsd: Double,
    avatarModel: String? = null,
    onProfileClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(24.dp))
                .clickable(onClick = onProfileClick)
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .testTag("top_profile_avatar"),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    modifier = Modifier.size(38.dp),
                    shape = CircleShape,
                    color = CardWhite,
                    border = BorderStroke(1.5.dp, CardWhite),
                    shadowElevation = 4.dp
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!avatarModel.isNullOrBlank()) {
                            SubcomposeAsyncImage(
                                model = avatarModel,
                                contentDescription = "User profile",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                                error = {
                                    Icon(
                                        imageVector = Icons.Rounded.Person,
                                        contentDescription = "User avatar fallback",
                                        tint = InkNavy,
                                        modifier = Modifier.size(20.dp)
                                    )
                                },
                                loading = {
                                    Icon(
                                        imageVector = Icons.Rounded.Person,
                                        contentDescription = null,
                                        tint = InkMuted,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = "User profile",
                                tint = InkNavy,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = (-1).dp, y = (-1).dp)
                        .size(11.dp)
                        .clip(CircleShape)
                        .background(OnlineGreen)
                        .border(2.dp, CardWhite, CircleShape)
                )
            }

            Text(
                text = formattedDate,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                color = InkNavy,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                modifier = Modifier
                    .testTag("streak_pill")
                    .semantics(mergeDescendants = true) {
                        contentDescription = "$streakDays day streak"
                    },
                shape = CircleShape,
                color = CardWhite,
                border = BorderStroke(
                    1.dp,
                    if (streakDays > 0) FlameOrangeAccent.copy(alpha = 0.45f) else SoftBorderBlue
                ),
                shadowElevation = 4.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    SketchFlameIcon(
                        size = 16.dp,
                        fillColor = if (streakDays > 0) FlameOrangeAccent else InkMuted.copy(alpha = 0.25f)
                    )
                    Text(
                        text = streakDays.toString(),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = InkNavy
                    )
                }
            }

            Surface(
                shape = CircleShape,
                color = CardWhite,
                border = BorderStroke(1.dp, SoftBorderBlue),
                shadowElevation = 4.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(GoldCoinAccent),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(11.dp)
                        )
                    }
                    Text(
                        text = String.format(Locale.US, "$%.2f", earnedUsd),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = InkNavy
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun HabitMetricPillsRow(
    activeQuickLogs: List<QuickLogKind>,
    metrics: DailyMetrics,
    extraHabitCounts: Map<QuickLogKind, Int>,
    onQuickLogHabit: (QuickLogKind) -> Unit,
    onEditHabit: (QuickLogKind) -> Unit,
    modifier: Modifier = Modifier
) {
    val visibleLogs = activeQuickLogs.ifEmpty {
        listOf(QuickLogKind.WATER, QuickLogKind.CAFFEINE, QuickLogKind.CIG)
    }

    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        visibleLogs.forEach { kind ->
            val tint = when (kind) {
                QuickLogKind.WATER -> WaterBlueAccent
                QuickLogKind.CAFFEINE -> InkNavy
                else -> InkMuted
            }
            Surface(
                modifier = Modifier
                    .defaultMinSize(minHeight = 36.dp)
                    .testTag("capsule_${kind.id}_button")
                    .clip(CircleShape)
                    .combinedClickable(
                        onClick = { onQuickLogHabit(kind) },
                        onLongClick = { onEditHabit(kind) }
                    ),
                shape = CircleShape,
                color = CardWhite.copy(alpha = 0.96f),
                border = BorderStroke(1.dp, SoftBorderBlue),
                shadowElevation = 4.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SketchQuickLogIconView(
                        kind = kind,
                        size = 16.dp,
                        tint = tint
                    )
                    Text(
                        text = formatHabitCapsuleValue(kind, metrics, extraHabitCounts),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = InkNavy,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun NutritionMacroPillsRow(
    metrics: DailyMetrics,
    onEditCalorie: () -> Unit,
    onEditProtein: () -> Unit,
    onQuickMeal: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Calorie Pill
        Surface(
            modifier = Modifier
                .defaultMinSize(minHeight = 40.dp)
                .testTag("edit_calorie_button")
                .clip(CircleShape)
                .clickable(onClick = onEditCalorie),
            shape = CircleShape,
            color = CardWhite,
            border = BorderStroke(1.dp, SoftBorderBlue),
            shadowElevation = 5.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.LocalFireDepartment,
                    contentDescription = "Edit calories",
                    tint = FlameOrangeAccent,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = metrics.calories.toString(),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = InkNavy
                )
                Text(
                    text = "Calorie",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkMuted
                )
            }
        }

        // Protein Pill
        Surface(
            modifier = Modifier
                .defaultMinSize(minHeight = 40.dp)
                .testTag("edit_protein_button")
                .clip(CircleShape)
                .clickable(onClick = onEditProtein),
            shape = CircleShape,
            color = CardWhite,
            border = BorderStroke(1.dp, SoftBorderBlue),
            shadowElevation = 5.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Canvas(modifier = Modifier.size(16.dp)) {
                    drawCircle(
                        color = PastelPeriwinkle,
                        radius = size.minDimension * 0.42f,
                        center = Offset(size.width * 0.5f, size.height * 0.56f)
                    )
                    drawCircle(
                        color = Color.White,
                        radius = size.minDimension * 0.14f,
                        center = Offset(size.width * 0.42f, size.height * 0.44f)
                    )
                }
                Text(
                    text = "${metrics.proteinGrams} g",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = InkNavy
                )
                Text(
                    text = "Protein",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkMuted
                )
            }
        }

        // Quick Meal (+) Pill
        Surface(
            modifier = Modifier
                .size(38.dp)
                .testTag("quick_meal_slot")
                .clip(CircleShape)
                .clickable(onClick = onQuickMeal),
            shape = CircleShape,
            color = CardWhite,
            border = BorderStroke(1.dp, SoftBorderBlue),
            shadowElevation = 4.dp
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Quick add meal macro",
                    tint = InkNavy,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
