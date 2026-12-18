package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.SubcomposeAsyncImage
import com.example.calendar.CalendarPathEntry
import com.example.calendar.JalaliCalendar
import com.example.calendar.WeekProgressSummary
import com.example.ui.components.CalendarDayNodeVisual
import com.example.ui.components.MonthTransitionBannerCard
import com.example.ui.components.SeasonTransitionBannerCard
import com.example.ui.components.SketchFlameIcon
import com.example.ui.theme.CardWhite
import com.example.ui.theme.FlameOrangeAccent
import com.example.ui.theme.GoldCoinAccent
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkNavy
import com.example.ui.theme.OnlineGreen
import com.example.ui.theme.PastelPeriwinkle
import com.example.ui.theme.SoftBorderBlue
import com.example.ui.theme.SurfaceContainer
import com.example.ui.theme.SurfaceLow
import com.example.ui.theme.OnInkNavy
import com.example.ui.viewmodel.WellnessUiState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapNotNull
import java.time.LocalDate
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

/**
 * Deterministic, smooth sinusoidal horizontal bias in [-1f, 1f] so daily buttons flow
 * along a graceful alternating left-and-right S-curve without any visible road graphics.
 */
internal fun computeCurvedPathHorizontalBias(localDate: LocalDate): Float {
    val periodDays = 8.0
    val theta = (localDate.toEpochDay() / periodDays) * (2.0 * PI)
    val wave = 0.88 * sin(theta) + 0.12 * sin(2.0 * theta + 0.55)
    return wave.toFloat().coerceIn(-1f, 1f)
}

@Composable
fun MonthlyCalendarPathScreen(
    uiState: WellnessUiState,
    listState: LazyListState,
    userAvatarModel: String?,
    onSelectDate: (LocalDate) -> Unit,
    onNavigateMonth: (Int) -> Unit,
    onJumpToToday: () -> Unit,
    onLoadMoreForward: () -> Unit,
    onLoadEarlierDays: () -> Unit,
    onContinueBeyondNewYear: () -> Unit,
    onVisibleMonthDateChanged: (LocalDate) -> Unit,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedWeekModal by remember { mutableStateOf<WeekProgressSummary?>(null) }
    val entries = uiState.calendarPathEntries

    // Trigger batch +6 forward loading only when approaching the bottom threshold
    LaunchedEffect(listState, entries.size) {
        snapshotFlow {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisible to info.totalItemsCount
        }
            .distinctUntilChanged()
            .collect { (lastVisible, total) ->
                if (total > 0 && lastVisible >= total - 2) {
                    onLoadMoreForward()
                }
            }
    }

    // Dynamically update header Month/Year pill based on first visible calendar node
    LaunchedEffect(listState, entries) {
        snapshotFlow { listState.firstVisibleItemIndex }
            .mapNotNull { firstIdx ->
                entries.drop(firstIdx).firstNotNullOfOrNull { item ->
                    when (item) {
                        is CalendarPathEntry.DayNodeItem -> item.localDate
                        is CalendarPathEntry.MonthTransitionBanner ->
                            JalaliCalendar.jalaliToGregorian(item.jalaliYear, item.jalaliMonth, 1)
                        else -> null
                    }
                }
            }
            .distinctUntilChanged()
            .collect { visibleDate ->
                onVisibleMonthDateChanged(visibleDate)
            }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(CardWhite)
            .testTag("calendar_pure_white_root"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 540.dp)
        ) {
            CalendarTopHeaderStrip(
                jalaliTodayHeader = uiState.todayJalaliHeader,
                streakDays = uiState.metrics.streakDays,
                earnedUsd = uiState.metrics.earnedUsd,
                avatarModel = userAvatarModel,
                onJumpToToday = onJumpToToday,
                onProfileClick = onOpenProfile,
                modifier = Modifier
                    .zIndex(2f)
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            )

            // Minimalist Floating Month/Year Pill Selector
            MonthSelectorPillBar(
                monthYearLabel = uiState.visibleMonthYearLabel,
                onPrevMonth = { onNavigateMonth(-1) },
                onNextMonth = { onNavigateMonth(+1) },
                onJumpToToday = onJumpToToday,
                modifier = Modifier
                    .zIndex(2f)
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .align(Alignment.CenterHorizontally)
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .zIndex(0f)
                    .clipToBounds()
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("calendar_path_list"),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp)
                ) {
                    item(key = "load_earlier_header") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                modifier = Modifier
                                    .testTag("load_earlier_days_button")
                                    .clip(CircleShape)
                                    .clickable(onClick = onLoadEarlierDays),
                                shape = CircleShape,
                                color = SurfaceLow,
                                border = BorderStroke(1.dp, SoftBorderBlue),
                                shadowElevation = 1.dp
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.History,
                                        contentDescription = "Load earlier days",
                                        tint = InkNavy,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = "روزهای قبل‌تر",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = InkNavy
                                    )
                                }
                            }
                        }
                    }

                    itemsIndexed(
                        items = entries,
                        key = { _, item -> item.key }
                    ) { idx, entry ->
                        when (entry) {
                            is CalendarPathEntry.SeasonTransitionBanner -> {
                                SeasonTransitionBannerCard(
                                    season = entry.season,
                                    jalaliYear = entry.jalaliYear
                                )
                            }
                            is CalendarPathEntry.MonthTransitionBanner -> {
                                MonthTransitionBannerCard(
                                    jalaliYear = entry.jalaliYear,
                                    jalaliMonth = entry.jalaliMonth,
                                    season = entry.season
                                )
                            }
                            is CalendarPathEntry.WeekHeaderItem -> {
                                WeekSectionDividerRow(
                                    progress = entry.progress,
                                    onClick = { selectedWeekModal = entry.progress }
                                )
                            }
                            is CalendarPathEntry.DayNodeItem -> {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    if (idx == 0 && entry.weekProgress != null) {
                                        WeekSectionDividerRow(
                                            progress = entry.weekProgress,
                                            onClick = { selectedWeekModal = entry.weekProgress }
                                        )
                                    }

                                    CalendarPathDayRow(
                                        entry = entry,
                                        onSelectDate = { onSelectDate(entry.localDate) }
                                    )
                                }
                            }
                            is CalendarPathEntry.NewYearContinuationFooter -> {
                                NewYearContinuationCard(
                                    nextJalaliYear = entry.nextJalaliYear,
                                    onContinue = onContinueBeyondNewYear
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    selectedWeekModal?.let { week ->
        WeekProgressDetailDialog(
            progress = week,
            onDismiss = { selectedWeekModal = null }
        )
    }
}

@Composable
private fun CalendarTopHeaderStrip(
    jalaliTodayHeader: String,
    streakDays: Int,
    earnedUsd: Double,
    avatarModel: String?,
    onJumpToToday: () -> Unit,
    onProfileClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = CardWhite,
                border = BorderStroke(1.dp, SoftBorderBlue),
                shadowElevation = 2.dp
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
                shadowElevation = 2.dp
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
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = jalaliTodayHeader,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = InkNavy,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onJumpToToday)
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )

            Box(
                modifier = Modifier
                    .size(42.dp)
                    .testTag("calendar_profile_avatar")
                    .clickable(onClick = onProfileClick),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    modifier = Modifier.size(38.dp),
                    shape = CircleShape,
                    color = CardWhite,
                    border = BorderStroke(1.dp, SoftBorderBlue),
                    shadowElevation = 2.dp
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
                                        contentDescription = "User avatar",
                                        tint = InkNavy,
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
        }
    }
}

@Composable
private fun MonthSelectorPillBar(
    monthYearLabel: String,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onJumpToToday: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = CardWhite,
        border = BorderStroke(1.dp, SoftBorderBlue),
        shadowElevation = 3.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .testTag("calendar_prev_month")
                    .clip(CircleShape)
                    .background(SurfaceLow)
                    .clickable(onClick = onPrevMonth),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.ChevronLeft,
                    contentDescription = "Previous month",
                    tint = InkNavy,
                    modifier = Modifier.size(20.dp)
                )
            }

            Row(
                modifier = Modifier
                    .testTag("calendar_month_label")
                    .clip(CircleShape)
                    .clickable(onClick = onJumpToToday)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CalendarMonth,
                    contentDescription = null,
                    tint = InkNavy,
                    modifier = Modifier.size(17.dp)
                )
                Text(
                    text = monthYearLabel,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = InkNavy
                )
            }

            Box(
                modifier = Modifier
                    .size(36.dp)
                    .testTag("calendar_next_month")
                    .clip(CircleShape)
                    .background(SurfaceLow)
                    .clickable(onClick = onNextMonth),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = "Next month",
                    tint = InkNavy,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun WeekSectionDividerRow(
    progress: WeekProgressSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(SoftBorderBlue.copy(alpha = 0.7f))
        )
        Surface(
            modifier = Modifier
                .testTag("week_progress_pill_${progress.weekId}")
                .clip(CircleShape)
                .clickable(onClick = onClick),
            shape = CircleShape,
            color = CardWhite,
            border = BorderStroke(1.dp, SoftBorderBlue),
            shadowElevation = 2.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.EmojiEvents,
                    contentDescription = "Week milestone",
                    tint = if (progress.milestoneUnlocked) GoldCoinAccent else InkMuted,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = progress.formatPillTitle(),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp
                    ),
                    color = InkNavy
                )
            }
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(SoftBorderBlue.copy(alpha = 0.7f))
        )
    }
}

@Composable
private fun CalendarPathDayRow(
    entry: CalendarPathEntry.DayNodeItem,
    onSelectDate: () -> Unit
) {
    val nodeBoxSize = if (entry.isToday) 104.dp else 84.dp
    val rowHeight = if (entry.isToday) 114.dp else 94.dp

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(rowHeight)
    ) {
        val rowWidth = maxWidth
        val bias = computeCurvedPathHorizontalBias(entry.localDate)
        val maxShift = (rowWidth - nodeBoxSize) * 0.34f
        val centerOffsetX = (rowWidth - nodeBoxSize) / 2f + maxShift * bias

        val weekdayName = entry.jalaliDate.persianWeekdayName()
        val dayNumberText = JalaliCalendar.toPersianDigits(entry.jalaliDate.day)
        val holidaySuffix = if (entry.isHoliday) " (تعطیل هفتگی)" else ""
        val fullAccessibleLabel = "$weekdayName $dayNumberText ${entry.jalaliDate.persianMonthName()}$holidaySuffix"

        Box(
            modifier = Modifier
                .size(nodeBoxSize)
                .offset(x = centerOffsetX)
                .align(Alignment.CenterStart)
                .testTag("calendar_day_${entry.dateKey}")
                .semantics { contentDescription = fullAccessibleLabel }
                .clip(CircleShape)
                .clickable(onClick = onSelectDate),
            contentAlignment = Alignment.Center
        ) {
            CalendarDayNodeVisual(
                weekdayName = weekdayName,
                dayNumberText = dayNumberText,
                isToday = entry.isToday,
                status = entry.status,
                isHoliday = entry.isHoliday
            )
        }
    }
}

@Composable
private fun NewYearContinuationCard(
    nextJalaliYear: Int,
    onContinue: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 14.dp),
        shape = RoundedCornerShape(24.dp),
        color = CardWhite,
        border = BorderStroke(1.dp, SoftBorderBlue),
        shadowElevation = 4.dp
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "🎉 پایان مسیر سال جاری",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = InkNavy
            )
            Text(
                text = "برای ادامه برنامه‌ریزی در سال ${JalaliCalendar.toPersianDigits(nextJalaliYear)} می‌توانید روزهای جدید را بارگذاری کنید.",
                style = MaterialTheme.typography.bodyMedium,
                color = InkMuted,
                textAlign = TextAlign.Center
            )
            Button(
                onClick = onContinue,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = InkNavy, contentColor = OnInkNavy),
                modifier = Modifier.testTag("continue_new_year_button")
            ) {
                Text(
                    text = "ادامه به سال ${JalaliCalendar.toPersianDigits(nextJalaliYear)}",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

@Composable
private fun WeekProgressDetailDialog(
    progress: WeekProgressSummary,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardWhite,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.EmojiEvents,
                    contentDescription = null,
                    tint = if (progress.milestoneUnlocked) GoldCoinAccent else InkMuted
                )
                Text(
                    text = "${progress.formatPillTitle()} (${progress.formatDateSpan()})",
                    style = MaterialTheme.typography.titleMedium,
                    color = InkNavy
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LinearProgressIndicator(
                    progress = { progress.progressFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(CircleShape),
                    color = PastelPeriwinkle,
                    trackColor = SurfaceContainer
                )
                Text(
                    text = "روزهای تکمیل‌شده: ${JalaliCalendar.toPersianDigits(progress.completedDays)} از ${JalaliCalendar.toPersianDigits(progress.plannedDays)} روز برنامه‌ریزی‌شده",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkNavy
                )
                Text(
                    text = "کارهای انجام‌شده: ${JalaliCalendar.toPersianDigits(progress.completedTasks)} از ${JalaliCalendar.toPersianDigits(progress.totalTasks)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkNavy
                )
                Text(
                    text = if (progress.milestoneUnlocked) {
                        "نشان افتخار این هفته باز شد!"
                    } else {
                        "با تکمیل حداقل ۳ روز برنامه‌ریزی‌شده، نشان افتخار هفته باز می‌شود."
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (progress.milestoneUnlocked) OnlineGreen else InkMuted
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("بستن", color = InkNavy)
            }
        }
    )
}
