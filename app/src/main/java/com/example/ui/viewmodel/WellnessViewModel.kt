package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.calendar.CalendarPathBuilder
import com.example.calendar.CalendarPathEntry
import com.example.calendar.DaySummary
import com.example.calendar.JalaliCalendar
import com.example.calendar.JalaliDate
import com.example.data.model.BlockExecutionStatus
import com.example.data.model.BlockIcon
import com.example.data.model.ChatMessage
import com.example.data.model.ClockPeriod
import com.example.data.model.DailyMetrics
import com.example.data.model.DashboardTab
import com.example.data.model.GoalActivity
import com.example.data.model.GoalActivityStatus
import com.example.data.model.GoalItem
import com.example.data.model.GoalNode
import com.example.data.model.QuickLogKind
import com.example.data.model.ScheduleBlock
import com.example.data.model.ScheduleImpact
import com.example.data.model.ScheduledActivity
import com.example.data.model.UpcomingActivity
import com.example.data.model.WeatherSlot
import com.example.data.model.minsToHHMM
import com.example.data.repository.AiCoachContext
import com.example.data.repository.AiCoachRepository
import com.example.data.repository.DragConflictResolver
import com.example.data.repository.DropConflictResolution
import com.example.data.repository.GoalMutationResult
import com.example.data.repository.ManualSyncUiState
import com.example.data.repository.NighttimeSleepResolver
import com.example.data.repository.PendingDropConflict
import com.example.data.repository.ScheduleDecisionEngine
import com.example.data.repository.StreakCalculationResult
import com.example.data.repository.WeekScheduleConfig
import com.example.data.repository.WellnessRepository
import com.example.notifications.NoOpSchedulePromptBridge
import com.example.notifications.ScheduleNotificationChannels
import com.example.notifications.ScheduleNotificationScheduler
import com.example.notifications.SchedulePromptBridge
import com.example.ui.components.ActivityEndPromptState
import com.example.ui.components.ActivityStartPromptState
import com.example.ui.components.AmbientSoundKind
import com.example.ui.components.isMorningSplitAmPmLayout
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.floor
import kotlin.math.max

private const val MIN_ACTIVITY_MINS = 1
private const val INITIAL_CALENDAR_DAYS = 4
private const val SCROLL_BATCH_DAYS = 6

data class WellnessUiState(
    val currentTab: DashboardTab = DashboardTab.HOME,
    val isDailyPlannerOpen: Boolean = false,
    val isProfileOpen: Boolean = false,
    val todayKey: String = LocalDate.now().toString(),
    val todayJalaliHeader: String = JalaliCalendar.gregorianToJalali(LocalDate.now()).formatPersianHeader(),
    val selectedDateKey: String = LocalDate.now().toString(),
    val selectedDateFormatted: String = "",
    val selectedJalaliHeader: String = "",
    val isSelectedDateToday: Boolean = true,
    val visibleJalaliYear: Int = JalaliCalendar.gregorianToJalali(LocalDate.now()).year,
    val visibleJalaliMonth: Int = JalaliCalendar.gregorianToJalali(LocalDate.now()).month,
    val visibleMonthYearLabel: String = JalaliCalendar.gregorianToJalali(LocalDate.now()).formatMonthYearPersian(),
    val calendarPathEntries: List<CalendarPathEntry> = emptyList(),
    val loadedDatesCount: Int = 0,
    val hasReachedNewYearBoundary: Boolean = false,
    val formattedDate: String = "Sat, 12 Dec 2026",
    val nowHours24: Int = 14,
    val nowMinutes: Int = 30,
    val nowSeconds: Int = 0,
    val nowMins24: Int = 870,
    val nowEpochMillis: Long = System.currentTimeMillis(),
    val isPmCoinSide: Boolean = false,
    val isExpandedClockOpen: Boolean = false,
    val expandedPeriod: ClockPeriod = ClockPeriod.AM,
    val selectedWeatherIndex: Int? = null,
    val selectedBlockId: String? = null,
    val selectedBlockPeriod: ClockPeriod? = null,
    val scheduleImpact: ScheduleImpact = ScheduleImpact(),
    val pendingDropConflict: PendingDropConflict? = null,
    val sleepBoundaryMins24: Int? = null,
    val sleepBoundarySourceLabel: String? = null,
    val sleepBoundarySourceRange: String? = null,
    val metrics: DailyMetrics = DailyMetrics(),
    val amBlocks: List<ScheduleBlock> = emptyList(),
    val pmBlocks: List<ScheduleBlock> = emptyList(),
    val todayAllBlocks: List<ScheduleBlock> = emptyList(),
    val upcomingActivities: List<UpcomingActivity> = emptyList(),
    val goals: List<GoalItem> = emptyList(),
    val goalNodes: List<GoalNode> = emptyList(),
    val goalActivities: List<GoalActivity> = emptyList(),
    val scheduledActivities: List<ScheduledActivity> = emptyList(),
    val activeQuickLogs: List<QuickLogKind> = listOf(QuickLogKind.CIG, QuickLogKind.CAFFEINE, QuickLogKind.WATER),
    val extraHabitCounts: Map<QuickLogKind, Int> = emptyMap(),
    val amWeather: List<WeatherSlot> = emptyList(),
    val pmWeather: List<WeatherSlot> = emptyList(),
    val isAiDrawerOpen: Boolean = false,
    val isAiLoading: Boolean = false,
    val chatMessages: List<ChatMessage> = listOf(
        ChatMessage(
            id = "welcome",
            isUser = false,
            text = "Hi Pooria! Ask me to review your schedule, check hydration, or plan around your scheduled sleep."
        )
    ),
    val statusBanner: String? = null,
    val canUndoBanner: Boolean = false,
    val activeStartPrompt: ActivityStartPromptState? = null,
    val activeFocusBlock: ScheduleBlock? = null,
    val isFocusScreenVisible: Boolean = false,
    val activeAmbientSound: AmbientSoundKind? = null,
    val activeEndPrompt: ActivityEndPromptState? = null,
    val hasUnclaimedLegacyData: Boolean = false,
    val manualSyncState: ManualSyncUiState = ManualSyncUiState(),
    val activityEditorMode: ActivityEditorMode? = null,
    val statsSelectedDateKey: String = LocalDate.now().toString(),
    val statsBlocksByDate: Map<String, List<ScheduleBlock>> = emptyMap(),
    val statsActivitiesByDate: Map<String, List<UpcomingActivity>> = emptyMap(),
    val sleepRecords: List<com.example.data.sleep.SleepRecord> = emptyList(),
    val selectedDateSleepArcs: List<com.example.data.sleep.SleepClockArc> = emptyList(),
    val inFlightFocusActivityIds: Set<String> = emptySet(),
    val activeFocusSession: com.example.data.focus.FocusSession? = null,
    val selectedDateFocusSessions: Map<String, com.example.data.focus.FocusSession> = emptyMap(),
    val selectedDateSpilloverBlocks: List<ScheduleBlock> = emptyList(),
    val selectedDateSpilloverSessions: Map<String, com.example.data.focus.FocusSession> = emptyMap(),
    val nowElapsedRealtimeMs: Long = 0L,
    val currentBootCount: Int? = null,
    val activeFocusEndTopAlert: com.example.ui.components.FocusEndTopAlertState? = null
)

sealed interface ActivityEditorMode {
    data object Create : ActivityEditorMode
    data class Edit(val activity: UpcomingActivity) : ActivityEditorMode
}

@OptIn(ExperimentalCoroutinesApi::class)
class WellnessViewModel(
    private val repository: WellnessRepository,
    private val aiRepository: AiCoachRepository,
    private val initialToday: LocalDate = LocalDate.now(),
    private val enableClockTicker: Boolean = true,
    private val promptBridge: SchedulePromptBridge = NoOpSchedulePromptBridge,
    private val weatherRepository: com.example.data.weather.WeatherRepository? = null
) : ViewModel() {

    private data class CalendarWindowState(
        val loadedDates: List<LocalDate>,
        val visibleJalaliYear: Int,
        val visibleJalaliMonth: Int,
        val allowBeyondNewYear: Boolean = false,
        val hasReachedNewYearBoundary: Boolean = false
    )

    private data class SelectedDateData(
        val dateKey: String,
        val metrics: DailyMetrics,
        val blocks: List<ScheduleBlock>,
        val activities: List<UpcomingActivity>,
        val quickLogs: List<QuickLogKind>,
        val extraHabits: Map<QuickLogKind, Int>,
        val focusSessionsByBlockId: Map<String, com.example.data.focus.FocusSession> = emptyMap(),
        val prevDateBlocks: List<ScheduleBlock> = emptyList(),
        val prevDateFocusSessionsByBlockId: Map<String, com.example.data.focus.FocusSession> = emptyMap()
    )

    private data class ClockInteractionState(
        val tab: DashboardTab = DashboardTab.HOME,
        val isDailyPlannerOpen: Boolean = false,
        val isProfileOpen: Boolean = false,
        val isPmSide: Boolean? = null,
        val isExpandedOpen: Boolean = false,
        val expandedPeriod: ClockPeriod = ClockPeriod.AM,
        val selectedWeatherIndex: Int? = null,
        val selectedBlockId: String? = null,
        val selectedBlockPeriod: ClockPeriod? = null,
        val previewBlocks: List<ScheduleBlock>? = null,
        val impact: ScheduleImpact = ScheduleImpact(),
        val pendingDropConflict: PendingDropConflict? = null,
        val baselineAm: List<ScheduleBlock> = emptyList(),
        val baselinePm: List<ScheduleBlock> = emptyList(),
        val activityEditorMode: ActivityEditorMode? = null
    )

    private data class AiUiState(
        val isOpen: Boolean = false,
        val isLoading: Boolean = false,
        val messages: List<ChatMessage> = listOf(
            ChatMessage(
                id = "welcome",
                isUser = false,
                text = "Hi Pooria! Ask me to review your schedule, check hydration, or plan around your scheduled sleep."
            )
        ),
        val statusBanner: String? = null,
        val canUndoBanner: Boolean = false,
        val undoDateKey: String? = null,
        val undoPeriod: ClockPeriod? = null,
        val undoPreviousBlocks: List<ScheduleBlock>? = null,
        val undoAllBlocks: List<ScheduleBlock>? = null,
        val bannerToken: Long = 0L
    )

    private data class DecisionUiState(
        val activeStartPrompt: ActivityStartPromptState? = null,
        val activeFocusBlockId: String? = null,
        val isFocusScreenVisible: Boolean = false,
        val activeAmbientSound: AmbientSoundKind? = null,
        val activeEndPrompt: ActivityEndPromptState? = null,
        val endPromptDeadlineEpochMillis: Long? = null,
        val inFlightFocusActivityIds: Set<String> = emptySet(),
        val dismissedEndTopAlertKeys: Set<String> = emptySet()
    )

    private val focusLaunchGuardLock = Any()
    private val inFlightFocusLaunchIds = mutableSetOf<String>()
    private val focusPauseGuardLock = Any()
    private val inFlightPauseBlockIds = mutableSetOf<String>()
    @Volatile private var awaitingFocusBlockId: String? = null

    private data class ClockTickSnapshot(
        val dateTime: LocalDateTime,
        val epochMillis: Long,
        val elapsedRealtimeMs: Long = 0L
    )

    private data class LiveStreakAndScheduleBundle(
        val today: LocalDate,
        val streakResult: StreakCalculationResult,
        val holidays: Set<DayOfWeek>,
        val todayBlocks: List<ScheduleBlock>,
        val decisionState: DecisionUiState,
        val activeFocusSession: com.example.data.focus.FocusSession?
    )

    private val todayDateFlow = MutableStateFlow(initialToday)
    private val initialJalali: JalaliDate = JalaliCalendar.gregorianToJalali(initialToday)
    private val nextNewYearDate: LocalDate = JalaliCalendar.nextPersianNewYearAfter(initialToday)
    private val nextJalaliYear: Int = initialJalali.year + 1

    private val initialClockDateTime: LocalDateTime =
        if (enableClockTicker) LocalDateTime.now() else initialToday.atTime(14, 30)
    private var lastObservedDefaultPmMode: Boolean = isDefaultPmClockMode(initialClockDateTime)

    private val selectedDateFlow = MutableStateFlow(initialToday.toString())
    private val calendarWindowFlow = MutableStateFlow(createInitialWindowFor(initialToday))
    private val clockSnapshotFlow = MutableStateFlow(
        ClockTickSnapshot(
            dateTime = initialClockDateTime,
            epochMillis = System.currentTimeMillis(),
            elapsedRealtimeMs = repository.currentFocusElapsedRealtimeMs()
        )
    )
    private val interactionFlow = MutableStateFlow(
        ClockInteractionState(
            expandedPeriod = if (lastObservedDefaultPmMode) ClockPeriod.PM else ClockPeriod.AM
        )
    )
    private val aiStateFlow = MutableStateFlow(AiUiState())
    private val decisionStateFlow = MutableStateFlow(DecisionUiState())

    private val triggeredStartIds = mutableSetOf<String>()
    private val triggeredEndIds = mutableSetOf<String>()
    private var latestTodayBlocks: List<ScheduleBlock> = emptyList()
    @Volatile private var latestActiveFocusSession: com.example.data.focus.FocusSession? = null

    private val dateFormatter = DateTimeFormatter.ofPattern("EEE, dd MMM yyyy", Locale.ENGLISH)

    private val selectedDateDataFlow: Flow<SelectedDateData> = selectedDateFlow.flatMapLatest { dateKey ->
        val prevDateKey = runCatching { LocalDate.parse(dateKey).minusDays(1).toString() }.getOrNull()
        val prevDayFlow: Flow<Pair<List<ScheduleBlock>, Map<String, com.example.data.focus.FocusSession>>> =
            if (prevDateKey != null) {
                combine(
                    repository.scheduleBlocksForDateFlow(prevDateKey),
                    repository.observeFocusSessionsForDate(prevDateKey)
                ) { prevBlocks, prevSessions -> prevBlocks to prevSessions }
            } else {
                flowOf(emptyList<ScheduleBlock>() to emptyMap())
            }
        combine(
            combine(
                repository.metricsForDateFlow(dateKey),
                repository.scheduleBlocksForDateFlow(dateKey),
                repository.upcomingActivitiesForDateFlow(dateKey)
            ) { metrics, blocks, activities -> Triple(metrics, blocks, activities) },
            repository.quickLogIdsForDateFlow(dateKey),
            repository.extraHabitCountsForDateFlow(dateKey),
            repository.observeFocusSessionsForDate(dateKey),
            prevDayFlow
        ) { (metrics, blocks, activities), quickLogs, extraHabits, focusSessions, (prevBlocks, prevSessions) ->
            SelectedDateData(
                dateKey = dateKey,
                metrics = metrics,
                blocks = blocks,
                activities = activities,
                quickLogs = quickLogs,
                extraHabits = extraHabits,
                focusSessionsByBlockId = focusSessions,
                prevDateBlocks = prevBlocks,
                prevDateFocusSessionsByBlockId = prevSessions
            )
        }
    }

    private val todayBlocksFlow: Flow<List<ScheduleBlock>> = todayDateFlow
        .flatMapLatest { t -> repository.scheduleBlocksForDateFlow(t.toString()) }
        .onEach { blocks ->
            latestTodayBlocks = blocks
            reconcileDecisionStateWithBlocks(blocks)
        }

    private val activeFocusBlockIdFlow: Flow<String?> = combine(
        todayBlocksFlow,
        decisionStateFlow
    ) { todayBlocks, decision ->
        val focusBlock = decision.activeFocusBlockId?.let { id ->
            todayBlocks.firstOrNull { it.id == id }
        } ?: todayBlocks.firstOrNull { it.effectiveStatus == BlockExecutionStatus.IN_PROGRESS }
        focusBlock?.id
    }

    private val activeFocusSessionFlow: Flow<com.example.data.focus.FocusSession?> =
        activeFocusBlockIdFlow.flatMapLatest { blockId ->
            if (blockId == null) flowOf(null) else repository.observeFocusSessionForBlock(blockId)
        }.onEach { session ->
            latestActiveFocusSession = session
        }

    private val liveBundleFlow: Flow<LiveStreakAndScheduleBundle> = combine(
        todayDateFlow,
        repository.observeStreakResultFlow(todayDateFlow),
        repository.observeWeeklyHolidaysFlow(),
        todayBlocksFlow,
        combine(decisionStateFlow, activeFocusSessionFlow) { dec, session -> dec to session }
    ) { todayDate, streakResult, holidays, todayBlocks, (decision, session) ->
        LiveStreakAndScheduleBundle(
            today = todayDate,
            streakResult = streakResult,
            holidays = holidays,
            todayBlocks = todayBlocks,
            decisionState = decision,
            activeFocusSession = session
        )
    }

    private val calendarPathFlow: Flow<Pair<CalendarWindowState, List<CalendarPathEntry>>> =
        combine(
            calendarWindowFlow,
            todayDateFlow,
            repository.observeWeeklyHolidaysFlow()
        ) { window, curToday, holidays ->
            Triple(window, curToday, holidays)
        }.flatMapLatest { (window, curToday, holidays) ->
            if (window.loadedDates.isEmpty()) {
                flowOf(window to emptyList())
            } else {
                val startKey = window.loadedDates.first().toString()
                val endKey = window.loadedDates.last().toString()
                repository.observeDaySummariesInRange(startKey, endKey).map { summaries: Map<String, DaySummary> ->
                    val curJalali = JalaliCalendar.gregorianToJalali(curToday)
                    val entries = CalendarPathBuilder.buildPathEntries(
                        loadedDates = window.loadedDates,
                        today = curToday,
                        summaries = summaries,
                        hasReachedNewYearBoundary = window.hasReachedNewYearBoundary,
                        nextJalaliYear = curJalali.year + 1,
                        holidays = holidays
                    )
                    window to entries
                }
            }
        }

    private val uiCoreFlow = combine(
        selectedDateDataFlow,
        repository.goalsFlow,
        calendarPathFlow,
        clockSnapshotFlow,
        interactionFlow
    ) { dateData, goals, calendarPair, tick, inter ->
        UiCoreBundle(dateData, goals, calendarPair, tick, inter)
    }

    private data class UiCoreBundle(
        val dateData: SelectedDateData,
        val goals: List<GoalItem>,
        val calendarPair: Pair<CalendarWindowState, List<CalendarPathEntry>>,
        val tick: ClockTickSnapshot,
        val inter: ClockInteractionState
    )

    private data class GoalTreeBundle(
        val nodes: List<GoalNode>,
        val activities: List<GoalActivity>,
        val scheduled: List<ScheduledActivity>
    )

    private val goalTreeFlow: Flow<GoalTreeBundle> = combine(
        repository.goalNodesFlow,
        repository.goalActivitiesFlow,
        repository.scheduledActivitiesFlow
    ) { nodes, activities, scheduled ->
        GoalTreeBundle(nodes, activities, scheduled)
    }

    private val statsSelectedDateFlow = MutableStateFlow(initialToday)

    private data class MetaAndStatsBundle(
        val hasUnclaimedLegacyData: Boolean,
        val manualSyncState: ManualSyncUiState,
        val statsSelectedDate: LocalDate,
        val blocksByDate: Map<String, List<ScheduleBlock>>,
        val activitiesByDate: Map<String, List<UpcomingActivity>>
    )

    private val metaAndStatsFlow: Flow<MetaAndStatsBundle> = combine(
        repository.hasUnclaimedLegacyDataFlow,
        repository.manualSyncUiStateFlow,
        statsSelectedDateFlow,
        repository.allScheduleBlocksByDateFlow(),
        repository.allUpcomingActivitiesByDateFlow()
    ) { hasLegacy, manualSync, statsDate, blocksByDate, activitiesByDate ->
        MetaAndStatsBundle(
            hasUnclaimedLegacyData = hasLegacy,
            manualSyncState = manualSync,
            statsSelectedDate = statsDate,
            blocksByDate = blocksByDate,
            activitiesByDate = activitiesByDate
        )
    }

    private data class MetaStatsAndWeatherBundle(
        val meta: MetaAndStatsBundle,
        val weather: com.example.data.weather.WeatherState,
        val sleepRecords: List<com.example.data.sleep.SleepRecord>
    )

    private val weatherStateSource: Flow<com.example.data.weather.WeatherState> =
        weatherRepository?.weatherStateFlow ?: flowOf(com.example.data.weather.WeatherState())

    private val metaStatsAndWeatherFlow: Flow<MetaStatsAndWeatherBundle> = combine(
        metaAndStatsFlow,
        weatherStateSource,
        repository.observeSleepRecords()
    ) { meta, weather, sleepRecords ->
        MetaStatsAndWeatherBundle(
            meta = meta,
            weather = weather,
            sleepRecords = sleepRecords
        )
    }

    val uiState: StateFlow<WellnessUiState> = combine(
        uiCoreFlow,
        aiStateFlow,
        liveBundleFlow,
        goalTreeFlow,
        metaStatsAndWeatherFlow
    ) { core, ai, bundle, goalTree, metaAndWeather ->
        val meta = metaAndWeather.meta
        val weatherState = metaAndWeather.weather
        val sleepRecords = metaAndWeather.sleepRecords
        val hasUnclaimedLegacyData = meta.hasUnclaimedLegacyData
        val manualSyncState = meta.manualSyncState
        val dateData = core.dateData
        val goals = core.goals
        val window = core.calendarPair.first
        val pathEntries = core.calendarPair.second
        val now = core.tick.dateTime
        val nowEpoch = core.tick.epochMillis
        val inter = core.inter
        val curToday = bundle.today
        val curTodayKey = curToday.toString()
        val curTodayJalali = JalaliCalendar.gregorianToJalali(curToday)

        val selectedLocal = runCatching { LocalDate.parse(dateData.dateKey) }.getOrDefault(curToday)
        val selectedJalali = JalaliCalendar.gregorianToJalali(selectedLocal)

        val nowHours24 = now.hour
        val nowMinutes = now.minute
        val nowSeconds = now.second
        val nowMins24 = nowHours24 * 60 + nowMinutes
        val defaultPm = !isMorningSplitAmPmLayout(nowHours24, nowMinutes, nowSeconds)
        val isPmSide = inter.isPmSide ?: defaultPm

        val savedAm = dateData.blocks.filter { it.period == ClockPeriod.AM }.sortedBy { it.startMins }
        val savedPm = dateData.blocks.filter { it.period == ClockPeriod.PM }.sortedBy { it.startMins }

        val activeAm = if (inter.selectedBlockPeriod == ClockPeriod.AM && inter.previewBlocks != null) {
            inter.previewBlocks
        } else savedAm
        val activePm = if (inter.selectedBlockPeriod == ClockPeriod.PM && inter.previewBlocks != null) {
            inter.previewBlocks
        } else savedPm

        val sleepResolution = NighttimeSleepResolver.resolve(activeAm + activePm)
        val resolvedLocationName = weatherState.locationLabel
            ?: if (weatherRepository != null) "Current Location" else dateData.metrics.locationName
        val syncedMetrics = dateData.metrics.copy(
            streakDays = bundle.streakResult.streakDays,
            todayCompletedQualifyingCount = bundle.streakResult.todayCompletedCount,
            weeklyHolidays = bundle.holidays,
            bedtimeMins = sleepResolution.pmScheduleWallMins,
            locationName = resolvedLocationName
        )

        val decision = bundle.decisionState
        val focusBlock = decision.activeFocusBlockId?.let { id ->
            bundle.todayBlocks.firstOrNull { it.id == id }
        } ?: bundle.todayBlocks.firstOrNull { it.effectiveStatus == BlockExecutionStatus.IN_PROGRESS }

        val currentBoot = repository.currentFocusBootCount()
        val spillover = com.example.ui.components.resolveCrossMidnightSpillover(
            displayDateKey = dateData.dateKey,
            prevDateBlocks = dateData.prevDateBlocks,
            prevDateSessions = dateData.prevDateFocusSessionsByBlockId,
            nowEpochMillis = nowEpoch,
            nowElapsedRealtimeMs = core.tick.elapsedRealtimeMs,
            currentBootCount = currentBoot,
            zoneId = java.time.ZoneId.systemDefault()
        )

        WellnessUiState(
            currentTab = inter.tab,
            isDailyPlannerOpen = inter.isDailyPlannerOpen,
            isProfileOpen = inter.isProfileOpen,
            todayKey = curTodayKey,
            todayJalaliHeader = curTodayJalali.formatPersianHeader(),
            selectedDateKey = dateData.dateKey,
            selectedDateFormatted = selectedLocal.format(dateFormatter),
            selectedJalaliHeader = selectedJalali.formatPersianHeader(),
            isSelectedDateToday = dateData.dateKey == curTodayKey,
            visibleJalaliYear = window.visibleJalaliYear,
            visibleJalaliMonth = window.visibleJalaliMonth,
            visibleMonthYearLabel = "${JalaliCalendar.persianMonthName(window.visibleJalaliMonth)} ${JalaliCalendar.toPersianDigits(window.visibleJalaliYear)}",
            calendarPathEntries = pathEntries,
            loadedDatesCount = window.loadedDates.size,
            hasReachedNewYearBoundary = window.hasReachedNewYearBoundary,
            formattedDate = selectedLocal.format(dateFormatter),
            nowHours24 = nowHours24,
            nowMinutes = nowMinutes,
            nowSeconds = nowSeconds,
            nowMins24 = nowMins24,
            nowEpochMillis = nowEpoch,
            isPmCoinSide = isPmSide,
            isExpandedClockOpen = inter.isExpandedOpen,
            expandedPeriod = inter.expandedPeriod,
            selectedWeatherIndex = inter.selectedWeatherIndex,
            selectedBlockId = inter.selectedBlockId,
            selectedBlockPeriod = inter.selectedBlockPeriod,
            scheduleImpact = inter.impact,
            pendingDropConflict = inter.pendingDropConflict,
            sleepBoundaryMins24 = sleepResolution.sleepBoundaryMins24,
            sleepBoundarySourceLabel = sleepResolution.primaryNighttimeBlock?.label,
            sleepBoundarySourceRange = sleepResolution.primaryNighttimeBlock?.let { "${it.start}–${it.end}" },
            metrics = syncedMetrics,
            amBlocks = activeAm,
            pmBlocks = activePm,
            todayAllBlocks = bundle.todayBlocks,
            upcomingActivities = dateData.activities,
            goals = goals,
            goalNodes = goalTree.nodes,
            goalActivities = goalTree.activities,
            scheduledActivities = goalTree.scheduled,
            activeQuickLogs = dateData.quickLogs,
            extraHabitCounts = dateData.extraHabits,
            amWeather = weatherRepository?.let { weatherState.slotsFor(dateData.dateKey, ClockPeriod.AM) }
                ?: repository.weatherForPeriod(ClockPeriod.AM),
            pmWeather = weatherRepository?.let { weatherState.slotsFor(dateData.dateKey, ClockPeriod.PM) }
                ?: repository.weatherForPeriod(ClockPeriod.PM),
            isAiDrawerOpen = ai.isOpen,
            isAiLoading = ai.isLoading,
            chatMessages = ai.messages,
            statusBanner = ai.statusBanner,
            canUndoBanner = ai.canUndoBanner && (ai.undoPreviousBlocks != null || ai.undoAllBlocks != null),
            activeStartPrompt = decision.activeStartPrompt,
            activeFocusBlock = focusBlock,
            isFocusScreenVisible = decision.isFocusScreenVisible && focusBlock != null && focusBlock.effectiveStatus == BlockExecutionStatus.IN_PROGRESS,
            activeAmbientSound = decision.activeAmbientSound,
            activeEndPrompt = decision.activeEndPrompt,
            hasUnclaimedLegacyData = hasUnclaimedLegacyData,
            manualSyncState = manualSyncState,
            activityEditorMode = inter.activityEditorMode,
            statsSelectedDateKey = meta.statsSelectedDate.toString(),
            statsBlocksByDate = meta.blocksByDate,
            statsActivitiesByDate = meta.activitiesByDate,
            sleepRecords = sleepRecords,
            selectedDateSleepArcs = com.example.data.sleep.computeSleepArcsForDate(
                records = sleepRecords,
                dateKey = dateData.dateKey
            ),
            inFlightFocusActivityIds = decision.inFlightFocusActivityIds,
            activeFocusSession = bundle.activeFocusSession?.takeIf { it.blockId == focusBlock?.id },
            selectedDateFocusSessions = dateData.focusSessionsByBlockId,
            selectedDateSpilloverBlocks = spillover.first,
            selectedDateSpilloverSessions = spillover.second,
            nowElapsedRealtimeMs = core.tick.elapsedRealtimeMs,
            currentBootCount = currentBoot,
            activeFocusEndTopAlert = computeFocusEndTopAlert(
                todayKey = curTodayKey,
                focusBlock = focusBlock,
                focusSession = bundle.activeFocusSession?.takeIf { it.blockId == focusBlock?.id },
                nowEpochMillis = nowEpoch,
                nowElapsedRealtimeMs = core.tick.elapsedRealtimeMs,
                currentBootCount = currentBoot,
                dismissedKeys = decision.dismissedEndTopAlertKeys
            )
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = WellnessUiState()
    )

    init {
        viewModelScope.launch {
            repository.ensureSeeded(initialToday.toString())
            repository.startRealtimeSync(viewModelScope)
        }
        if (enableClockTicker) {
            viewModelScope.launch {
                while (true) {
                    val nowMsBeforeDelay = System.currentTimeMillis()
                    val waitMs = (1_001L - (nowMsBeforeDelay % 1_000L)).coerceIn(50L, 1_005L)
                    delay(waitMs)
                    refreshClockNow()
                }
            }
        }
    }

    override fun onCleared() {
        repository.stopRealtimeSync()
        super.onCleared()
    }

    fun onSleepRecordDetected(record: com.example.data.sleep.SleepRecord) {
        viewModelScope.launch {
            repository.saveDetectedSleepRecord(record)
        }
    }

    fun saveManualSleepRecord(
        dateKey: String,
        bedtimeEpochMs: Long,
        wakeEpochMs: Long
    ) {
        viewModelScope.launch {
            repository.saveManualSleepRecord(
                dateKey = dateKey,
                bedtimeEpochMs = bedtimeEpochMs,
                wakeEpochMs = wakeEpochMs
            )
        }
    }

    fun deleteSleepRecord(recordId: String) {
        viewModelScope.launch {
            repository.deleteSleepRecord(recordId)
        }
    }

    fun importLegacyDefaultData() {
        viewModelScope.launch {
            val result = repository.importLegacyDefaultData()
            result.fold(
                onSuccess = { showBanner("Previous local data imported to your account") },
                onFailure = { err -> showBanner(err.localizedMessage ?: "Failed to import previous data") }
            )
        }
    }

    fun dismissLegacyDefaultData() {
        viewModelScope.launch {
            repository.dismissLegacyDefaultData()
            showBanner("Kept account data separate")
        }
    }

    fun reportSyncError(message: String) {
        val cleaned = message.trim()
        if (cleaned.isNotEmpty()) {
            showBanner(cleaned.take(120))
        }
    }

    fun syncChangesToCloud() {
        viewModelScope.launch {
            val result = repository.syncPendingChangesNow(showUiProgress = true)
            if (result.isSuccess) {
                delay(1_800L)
                repository.clearManualSyncSuccess()
            }
        }
    }

    fun onNetworkRestored() {
        viewModelScope.launch {
            repository.syncPendingChangesNow(showUiProgress = false)
        }
    }

    fun selectStatsDate(dateKey: String) {
        runCatching { LocalDate.parse(dateKey) }.getOrNull()?.let { date ->
            statsSelectedDateFlow.value = date
        }
    }

    fun shiftStatsWeek(deltaWeeks: Int) {
        statsSelectedDateFlow.value = statsSelectedDateFlow.value.plusWeeks(deltaWeeks.toLong())
    }

    fun shiftStatsMonth(deltaMonths: Int) {
        val current = statsSelectedDateFlow.value
        statsSelectedDateFlow.value = com.example.ui.stats.StatsAnalyticsEngine.shiftJalaliMonth(current, deltaMonths)
    }

    fun jumpStatsToToday() {
        statsSelectedDateFlow.value = todayDateFlow.value
    }

    private fun isDefaultPmClockMode(now: LocalDateTime): Boolean =
        !isMorningSplitAmPmLayout(now.hour, now.minute, now.second)

    fun refreshClockNow(
        nowDt: LocalDateTime = LocalDateTime.now(),
        nowMs: Long = System.currentTimeMillis(),
        nowElapsedRealtimeMs: Long = repository.currentFocusElapsedRealtimeMs()
    ) {
        clockSnapshotFlow.value = ClockTickSnapshot(nowDt, nowMs, nowElapsedRealtimeMs)
        val rolledOver = syncDateAndModeTransitions(nowDt)
        evaluateSchedulingState(nowDt, nowMs, dateRolledOver = rolledOver)
    }

    private fun syncDateAndModeTransitions(now: LocalDateTime): Boolean {
        val prevToday = todayDateFlow.value
        val newToday = now.toLocalDate()
        val currentDefaultPm = isDefaultPmClockMode(now)
        var rolledOver = false

        if (newToday != prevToday) {
            rolledOver = true
            todayDateFlow.value = newToday
            if (selectedDateFlow.value == prevToday.toString()) {
                selectedDateFlow.value = newToday.toString()
            }
            val curWindow = calendarWindowFlow.value
            val prevJalali = JalaliCalendar.gregorianToJalali(prevToday)
            val newJalali = JalaliCalendar.gregorianToJalali(newToday)
            if (newToday !in curWindow.loadedDates || newJalali.month != prevJalali.month || newJalali.year != prevJalali.year) {
                calendarWindowFlow.value = createInitialWindowFor(newToday)
            }
            triggeredStartIds.clear()
            triggeredEndIds.clear()
            decisionStateFlow.value = decisionStateFlow.value.copy(
                dismissedEndTopAlertKeys = emptySet()
            )
            lastObservedDefaultPmMode = currentDefaultPm
            interactionFlow.value = interactionFlow.value.copy(
                isPmSide = null,
                expandedPeriod = if (currentDefaultPm) ClockPeriod.PM else ClockPeriod.AM,
                selectedBlockId = null,
                selectedBlockPeriod = null,
                previewBlocks = null,
                impact = ScheduleImpact(),
                pendingDropConflict = null
            )
            if (enableClockTicker) {
                viewModelScope.launch {
                    repository.ensureSeeded(newToday.toString())
                }
            }
        } else if (currentDefaultPm != lastObservedDefaultPmMode) {
            lastObservedDefaultPmMode = currentDefaultPm
            interactionFlow.value = interactionFlow.value.copy(
                isPmSide = null,
                expandedPeriod = if (currentDefaultPm) ClockPeriod.PM else ClockPeriod.AM
            )
        }
        return rolledOver
    }

    private fun createTodayInitialWindow(): CalendarWindowState =
        createInitialWindowFor(todayDateFlow.value)

    private fun createInitialWindowFor(anchorToday: LocalDate): CalendarWindowState {
        val anchorJalali = JalaliCalendar.gregorianToJalali(anchorToday)
        val monthStart = JalaliCalendar.jalaliToGregorian(anchorJalali.year, anchorJalali.month, 1)
        val candidateStart = anchorToday.minusDays(2)
        val windowStart = if (candidateStart.isBefore(monthStart)) monthStart else candidateStart
        val initialDates = (0 until INITIAL_CALENDAR_DAYS).map { offset ->
            windowStart.plusDays(offset.toLong())
        }
        return CalendarWindowState(
            loadedDates = initialDates,
            visibleJalaliYear = anchorJalali.year,
            visibleJalaliMonth = anchorJalali.month,
            allowBeyondNewYear = false,
            hasReachedNewYearBoundary = false
        )
    }

    // ---- Calendar Navigation & Progressive Loading ----

    fun loadMoreForwardDays(batchSize: Int = SCROLL_BATCH_DAYS) {
        val cur = calendarWindowFlow.value
        val last = cur.loadedDates.lastOrNull() ?: return
        val maxHorizon = nextNewYearDate

        if (!cur.allowBeyondNewYear && !last.isBefore(maxHorizon)) {
            if (!cur.hasReachedNewYearBoundary) {
                calendarWindowFlow.value = cur.copy(hasReachedNewYearBoundary = true)
            }
            return
        }

        val added = ArrayList<LocalDate>(batchSize)
        var reachedBoundary = cur.hasReachedNewYearBoundary
        for (i in 1..batchSize) {
            val next = last.plusDays(i.toLong())
            if (!cur.allowBeyondNewYear && next.isAfter(maxHorizon)) {
                reachedBoundary = true
                break
            }
            added += next
            if (!cur.allowBeyondNewYear && next == maxHorizon) {
                reachedBoundary = true
                break
            }
        }
        if (added.isEmpty() && reachedBoundary == cur.hasReachedNewYearBoundary) return
        calendarWindowFlow.value = cur.copy(
            loadedDates = (cur.loadedDates + added).distinct(),
            hasReachedNewYearBoundary = reachedBoundary
        )
    }

    fun continueBeyondNewYear() {
        val cur = calendarWindowFlow.value
        calendarWindowFlow.value = cur.copy(
            allowBeyondNewYear = true,
            hasReachedNewYearBoundary = false
        )
        loadMoreForwardDays(SCROLL_BATCH_DAYS)
    }

    fun loadEarlierDays(batchSize: Int = SCROLL_BATCH_DAYS) {
        val cur = calendarWindowFlow.value
        val first = cur.loadedDates.firstOrNull() ?: return
        val prepended = (batchSize downTo 1).map { first.minusDays(it.toLong()) }
        calendarWindowFlow.value = cur.copy(
            loadedDates = (prepended + cur.loadedDates).distinct()
        )
    }

    fun navigateMonth(deltaMonths: Int) {
        val cur = calendarWindowFlow.value
        val curToday = todayDateFlow.value
        val curTodayJalali = JalaliCalendar.gregorianToJalali(curToday)
        val (targetYear, targetMonth) = JalaliCalendar.addJalaliMonths(
            cur.visibleJalaliYear,
            cur.visibleJalaliMonth,
            deltaMonths
        )
        val monthStart = JalaliCalendar.jalaliToGregorian(targetYear, targetMonth, 1)
        val isCurrentMonth = targetYear == curTodayJalali.year && targetMonth == curTodayJalali.month
        val newWindow = if (isCurrentMonth) {
            createTodayInitialWindow()
        } else {
            val allowBeyond = monthStart.isAfter(nextNewYearDate)
            val initialDates = (0 until INITIAL_CALENDAR_DAYS).map { monthStart.plusDays(it.toLong()) }
            val reachedBoundary = !allowBeyond && initialDates.lastOrNull()?.let { !it.isBefore(nextNewYearDate) } == true
            CalendarWindowState(
                loadedDates = initialDates,
                visibleJalaliYear = targetYear,
                visibleJalaliMonth = targetMonth,
                allowBeyondNewYear = allowBeyond,
                hasReachedNewYearBoundary = reachedBoundary
            )
        }
        calendarWindowFlow.value = newWindow
    }

    fun jumpToTodayOnCalendar() {
        calendarWindowFlow.value = createTodayInitialWindow()
    }

    fun updateVisibleMonthFromScroll(firstVisibleDate: LocalDate) {
        val j = JalaliCalendar.gregorianToJalali(firstVisibleDate)
        val cur = calendarWindowFlow.value
        if (cur.visibleJalaliYear != j.year || cur.visibleJalaliMonth != j.month) {
            calendarWindowFlow.value = cur.copy(
                visibleJalaliYear = j.year,
                visibleJalaliMonth = j.month
            )
        }
    }

    // ---- Navigation (3 bottom tabs + Daily Planner + Profile overlay) ----

    fun selectTab(tab: DashboardTab) {
        val cur = interactionFlow.value
        if (cur.tab == tab && !cur.isProfileOpen && cur.activityEditorMode == null) {
            return
        }
        interactionFlow.value = cur.copy(
            tab = tab,
            isProfileOpen = false,
            selectedBlockId = null,
            selectedBlockPeriod = null,
            previewBlocks = null,
            impact = ScheduleImpact(),
            pendingDropConflict = null,
            activityEditorMode = null
        )
    }

    fun openDailyPlanner(date: LocalDate) {
        val dk = date.toString()
        selectedDateFlow.value = dk
        interactionFlow.value = interactionFlow.value.copy(
            tab = DashboardTab.HOME,
            isDailyPlannerOpen = true,
            isProfileOpen = false,
            selectedBlockId = null,
            selectedBlockPeriod = null,
            previewBlocks = null,
            impact = ScheduleImpact(),
            pendingDropConflict = null,
            activityEditorMode = null
        )
        refreshWeather(targetDate = date)
    }

    fun refreshWeather(
        targetDate: LocalDate = runCatching { LocalDate.parse(selectedDateFlow.value) }.getOrDefault(todayDateFlow.value),
        force: Boolean = false
    ) {
        val repo = weatherRepository ?: return
        viewModelScope.launch {
            repo.refreshIfNeeded(targetDate = targetDate, force = force)
        }
    }

    fun backToCalendar() {
        interactionFlow.value = interactionFlow.value.copy(
            tab = DashboardTab.HOME,
            isDailyPlannerOpen = false,
            isProfileOpen = false,
            selectedBlockId = null,
            selectedBlockPeriod = null,
            previewBlocks = null,
            impact = ScheduleImpact(),
            pendingDropConflict = null,
            activityEditorMode = null
        )
    }

    fun openProfile() {
        interactionFlow.value = interactionFlow.value.copy(
            isProfileOpen = true,
            activityEditorMode = null
        )
    }

    fun closeProfile() {
        interactionFlow.value = interactionFlow.value.copy(isProfileOpen = false)
    }

    fun openCreateActivityEditor() {
        interactionFlow.value = interactionFlow.value.copy(
            activityEditorMode = ActivityEditorMode.Create
        )
    }

    fun openEditActivityEditor(activity: UpcomingActivity) {
        interactionFlow.value = interactionFlow.value.copy(
            activityEditorMode = ActivityEditorMode.Edit(activity)
        )
    }

    fun closeActivityEditor() {
        interactionFlow.value = interactionFlow.value.copy(
            activityEditorMode = null
        )
    }

    // ---- Clock & Schedule Interactions (Date-Scoped) ----

    fun toggleCoinFlip() {
        val cur = interactionFlow.value
        val currentSide = cur.isPmSide ?: isDefaultPmClockMode(clockSnapshotFlow.value.dateTime)
        interactionFlow.value = cur.copy(isPmSide = !currentSide)
    }

    fun openExpandedClock(period: ClockPeriod? = null) {
        val cur = interactionFlow.value
        val currentSide = cur.isPmSide ?: isDefaultPmClockMode(clockSnapshotFlow.value.dateTime)
        val target = period ?: if (currentSide) ClockPeriod.PM else ClockPeriod.AM
        interactionFlow.value = cur.copy(
            isExpandedOpen = true,
            expandedPeriod = target,
            selectedWeatherIndex = null
        )
    }

    fun closeExpandedClock() {
        interactionFlow.value = interactionFlow.value.copy(isExpandedOpen = false)
    }

    fun toggleExpandedPeriod() {
        val cur = interactionFlow.value
        val next = if (cur.expandedPeriod == ClockPeriod.PM) ClockPeriod.AM else ClockPeriod.PM
        interactionFlow.value = cur.copy(expandedPeriod = next, selectedWeatherIndex = null)
    }

    fun selectWeatherSlot(index: Int) {
        val cur = interactionFlow.value
        interactionFlow.value = cur.copy(
            selectedWeatherIndex = if (cur.selectedWeatherIndex == index) null else index
        )
    }

    fun selectScheduleBlock(block: ScheduleBlock) {
        val cur = interactionFlow.value
        if (cur.pendingDropConflict != null) return
        val state = uiState.value
        val activeDateKey = selectedDateFlow.value
        if (cur.selectedBlockId != null && cur.previewBlocks != null && cur.selectedBlockPeriod != null) {
            val prevPeriod = cur.selectedBlockPeriod
            val toSave = cur.previewBlocks.sortedBy { it.startMins }
            viewModelScope.launch { repository.savePeriodBlocks(activeDateKey, prevPeriod, toSave) }
        }
        interactionFlow.value = cur.copy(
            selectedBlockId = block.id,
            selectedBlockPeriod = block.period,
            previewBlocks = null,
            impact = ScheduleImpact(),
            baselineAm = state.amBlocks,
            baselinePm = state.pmBlocks
        )
    }

    fun maxBoundFor(
        period: ClockPeriod,
        block: ScheduleBlock?,
        allBlocks: List<ScheduleBlock> = uiState.value.amBlocks + uiState.value.pmBlocks
    ): Int {
        if (period == ClockPeriod.AM) return 720
        if (block != null && NighttimeSleepResolver.isNighttimeSleepCandidate(block)) return 1440
        return NighttimeSleepResolver.resolve(allBlocks).pmScheduleWallMins
    }

    fun dragSelectedBlockTo(newStartMins: Int) {
        val cur = interactionFlow.value
        val blockId = cur.selectedBlockId ?: return
        val period = cur.selectedBlockPeriod ?: return
        val baseline = if (period == ClockPeriod.AM) cur.baselineAm else cur.baselinePm
        val origBlock = baseline.firstOrNull { it.id == blockId }
        val minBound = if (period == ClockPeriod.AM) 0 else 720
        val maxBound = maxBoundFor(period, origBlock, cur.baselineAm + cur.baselinePm)
        val result = DragConflictResolver.applyFreeDragPosition(
            baseList = baseline,
            editedId = blockId,
            newStartM = newStartMins,
            minBound = minBound,
            maxBound = maxBound
        )
        interactionFlow.value = cur.copy(
            previewBlocks = result.previewBlocks,
            impact = result.impact
        )
    }

    fun onDropDraggedBlock() {
        val cur = interactionFlow.value
        val blockId = cur.selectedBlockId ?: return
        val period = cur.selectedBlockPeriod ?: return
        val preview = cur.previewBlocks ?: return
        val baseline = if (period == ClockPeriod.AM) cur.baselineAm else cur.baselinePm
        val origBlock = baseline.firstOrNull { it.id == blockId } ?: return
        val droppedBlock = preview.firstOrNull { it.id == blockId } ?: return
        val activeDateKey = selectedDateFlow.value

        if (droppedBlock.startMins == origBlock.startMins && droppedBlock.endMins == origBlock.endMins) {
            interactionFlow.value = cur.copy(
                previewBlocks = null,
                impact = ScheduleImpact(),
                pendingDropConflict = null
            )
            return
        }

        val overlapped = DragConflictResolver.findOverlappingBlocks(
            blocks = baseline,
            draggedId = blockId,
            targetStartMins = droppedBlock.startMins,
            targetEndMins = droppedBlock.endMins
        )

        if (overlapped.isNotEmpty()) {
            interactionFlow.value = cur.copy(
                pendingDropConflict = PendingDropConflict(
                    period = period,
                    draggedBlock = origBlock,
                    targetStartMins = droppedBlock.startMins,
                    targetEndMins = droppedBlock.endMins,
                    overlappedBlocks = overlapped
                )
            )
        } else {
            val sorted = preview.sortedBy { it.startMins }
            viewModelScope.launch {
                repository.savePeriodBlocks(activeDateKey, period, sorted)
            }
            interactionFlow.value = cur.copy(
                selectedBlockId = null,
                selectedBlockPeriod = null,
                previewBlocks = null,
                impact = ScheduleImpact(),
                pendingDropConflict = null
            )
            showUndoBanner(
                msg = "Moved \"${origBlock.label}\" to ${droppedBlock.start}–${droppedBlock.end}",
                dateKey = activeDateKey,
                period = period,
                previousBlocks = baseline
            )
        }
    }

    fun resolveDropConflict(resolution: DropConflictResolution) {
        val cur = interactionFlow.value
        val conflict = cur.pendingDropConflict ?: return
        val baseline = if (conflict.period == ClockPeriod.AM) cur.baselineAm else cur.baselinePm
        val minBound = if (conflict.period == ClockPeriod.AM) 0 else 720
        val maxBound = maxBoundFor(conflict.period, conflict.draggedBlock, cur.baselineAm + cur.baselinePm)
        val activeDateKey = selectedDateFlow.value

        val resolved = when (resolution) {
            DropConflictResolution.SPLIT_UNDERLYING -> DragConflictResolver.resolveDropWithSplit(
                baseBlocks = baseline,
                conflict = conflict,
                minBound = minBound,
                maxBound = maxBound
            )
            DropConflictResolution.MOVE_UNDERLYING -> DragConflictResolver.resolveDropWithMove(
                baseBlocks = baseline,
                conflict = conflict,
                minBound = minBound,
                maxBound = maxBound
            )
        }

        viewModelScope.launch {
            repository.savePeriodBlocks(activeDateKey, conflict.period, resolved)
        }
        interactionFlow.value = cur.copy(
            selectedBlockId = null,
            selectedBlockPeriod = null,
            previewBlocks = null,
            impact = ScheduleImpact(),
            pendingDropConflict = null
        )
        val firstUnderName = conflict.overlappedBlocks.firstOrNull()?.label ?: "activity"
        val bannerText = when (resolution) {
            DropConflictResolution.SPLIT_UNDERLYING ->
                "Split \"$firstUnderName\" around \"${conflict.draggedBlock.label}\""
            DropConflictResolution.MOVE_UNDERLYING ->
                "Moved \"$firstUnderName\" next to \"${conflict.draggedBlock.label}\""
        }
        showUndoBanner(
            msg = bannerText,
            dateKey = activeDateKey,
            period = conflict.period,
            previousBlocks = baseline
        )
    }

    fun undoLastScheduleAction() {
        val ai = aiStateFlow.value
        val targetDate = ai.undoDateKey ?: selectedDateFlow.value
        val allPrev = ai.undoAllBlocks
        val period = ai.undoPeriod
        val prevPeriodBlocks = ai.undoPreviousBlocks
        if (allPrev != null) {
            viewModelScope.launch {
                repository.replaceAllScheduleBlocks(targetDate, allPrev)
            }
        } else if (period != null && prevPeriodBlocks != null) {
            viewModelScope.launch {
                repository.savePeriodBlocks(targetDate, period, prevPeriodBlocks)
            }
        } else {
            return
        }
        interactionFlow.value = interactionFlow.value.copy(
            selectedBlockId = null,
            selectedBlockPeriod = null,
            previewBlocks = null,
            impact = ScheduleImpact(),
            pendingDropConflict = null
        )
        showBanner("Undid schedule change")
    }

    fun cancelDropConflict() {
        val cur = interactionFlow.value
        interactionFlow.value = cur.copy(
            selectedBlockId = null,
            selectedBlockPeriod = null,
            previewBlocks = null,
            impact = ScheduleImpact(),
            pendingDropConflict = null
        )
    }

    fun adjustSelectedDuration(deltaMins: Int) {
        val cur = interactionFlow.value
        val blockId = cur.selectedBlockId ?: return
        val period = cur.selectedBlockPeriod ?: return
        val currentList = cur.previewBlocks ?: if (period == ClockPeriod.AM) cur.baselineAm else cur.baselinePm
        val block = currentList.firstOrNull { it.id == blockId } ?: return
        val maxBound = maxBoundFor(period, block, cur.baselineAm + cur.baselinePm)
        val nextEnd = (block.endMins + deltaMins).coerceIn(block.startMins + MIN_ACTIVITY_MINS, maxBound)
        applyRipplePreview(period, blockId, block.startMins, nextEnd)
    }

    fun resetSelectedPreview() {
        val cur = interactionFlow.value
        interactionFlow.value = cur.copy(
            previewBlocks = null,
            impact = ScheduleImpact(),
            pendingDropConflict = null
        )
    }

    fun commitSelectedBlock() {
        val cur = interactionFlow.value
        val period = cur.selectedBlockPeriod
        val preview = cur.previewBlocks
        val activeDateKey = selectedDateFlow.value
        if (period != null && preview != null) {
            viewModelScope.launch {
                repository.savePeriodBlocks(activeDateKey, period, preview.sortedBy { it.startMins })
            }
        }
        interactionFlow.value = cur.copy(
            selectedBlockId = null,
            selectedBlockPeriod = null,
            previewBlocks = null,
            impact = ScheduleImpact(),
            pendingDropConflict = null
        )
    }

    private fun applyRipplePreview(
        period: ClockPeriod,
        editedId: String,
        newStartM: Int,
        newEndM: Int
    ) {
        val cur = interactionFlow.value
        val baseList = (if (period == ClockPeriod.AM) cur.baselineAm else cur.baselinePm)
            .sortedBy { it.startMins }
        val minBound = if (period == ClockPeriod.AM) 0 else 720
        val origEditedBlock = baseList.firstOrNull { it.id == editedId }
        val maxBound = maxBoundFor(period, origEditedBlock, cur.baselineAm + cur.baselinePm)

        val idx = baseList.indexOfFirst { it.id == editedId }
        if (idx == -1) return

        val origEdited = baseList[idx]
        val clampedStart = newStartM.coerceIn(minBound, maxBound - MIN_ACTIVITY_MINS)
        val clampedEnd = newEndM.coerceIn(clampedStart + MIN_ACTIVITY_MINS, maxBound)

        val before = baseList.take(idx)
        val editedResolved = origEdited.copy(
            start = minsToHHMM(clampedStart),
            end = minsToHHMM(clampedEnd)
        )

        data class AfterItem(
            val raw: ScheduleBlock,
            val origS: Int,
            val origDur: Int,
            var s: Int,
            var e: Int,
            var dropped: Boolean = false
        )

        val after = baseList.drop(idx + 1).map { b ->
            val s = b.startMins
            val e = b.endMins
            AfterItem(b, s, (e - s).coerceAtLeast(MIN_ACTIVITY_MINS), s, e)
        }

        var cursor = clampedEnd
        for (item in after) {
            item.s = if (cursor > item.origS) cursor else item.origS
            item.e = item.s + item.origDur
            cursor = item.e
        }

        if (after.isNotEmpty() && after.last().e > maxBound) {
            var chainStartIdx = after.lastIndex
            while (chainStartIdx > 0 && after[chainStartIdx].s <= after[chainStartIdx - 1].e) {
                chainStartIdx--
            }
            val chain = after.subList(chainStartIdx, after.size)
            val chainStart = chain.first().s
            val avail = max(0, maxBound - chainStart)
            val maxCount = avail / MIN_ACTIVITY_MINS

            if (chain.size > maxCount) {
                for (i in maxCount until chain.size) {
                    chain[i].dropped = true
                }
                val survivors = chain.take(maxCount)
                var c = chainStart
                val extra = avail - maxCount * MIN_ACTIVITY_MINS
                survivors.forEachIndexed { sIdx, item ->
                    val add = if (sIdx < extra) 1 else 0
                    item.s = c
                    item.e = c + MIN_ACTIVITY_MINS + add
                    c = item.e
                }
            } else {
                val remainingAvail = avail - chain.size * MIN_ACTIVITY_MINS
                val totalExtraOrig = chain.sumOf { max(0, it.origDur - MIN_ACTIVITY_MINS) }
                val extras = IntArray(chain.size)
                val fracs = DoubleArray(chain.size)
                var used = 0
                chain.forEachIndexed { i, item ->
                    if (totalExtraOrig > 0) {
                        val share = remainingAvail.toDouble() * max(0, item.origDur - MIN_ACTIVITY_MINS) / totalExtraOrig
                        val fl = floor(share).toInt()
                        extras[i] = fl
                        fracs[i] = share - fl
                        used += fl
                    }
                }
                val leftover = remainingAvail - used
                val order = chain.indices.sortedByDescending { fracs[it] }
                for (k in 0 until leftover) {
                    extras[order[k % order.size]] += 1
                }
                var c = chainStart
                chain.forEachIndexed { i, item ->
                    val dur = MIN_ACTIVITY_MINS + extras[i]
                    item.s = c
                    item.e = c + dur
                    c = item.e
                }
            }
        }

        val resolvedAfter = mutableListOf<ScheduleBlock>()
        var shifted = 0
        var trimmed = 0
        var dropped = 0
        for (item in after) {
            if (item.dropped) {
                dropped++
            } else {
                val dur = item.e - item.s
                if (item.s > item.origS) shifted++
                if (dur < item.origDur) trimmed++
                resolvedAfter += item.raw.copy(
                    start = minsToHHMM(item.s),
                    end = minsToHHMM(item.e)
                )
            }
        }

        interactionFlow.value = cur.copy(
            previewBlocks = before + editedResolved + resolvedAfter,
            impact = ScheduleImpact(
                shifted = shifted,
                trimmed = trimmed,
                dropped = dropped,
                modified = clampedStart != origEdited.startMins || clampedEnd != origEdited.endMins
            )
        )
    }

    fun updateCalories(value: Int) {
        val dk = selectedDateFlow.value
        viewModelScope.launch { repository.updateCalories(dk, value) }
    }

    fun updateProtein(grams: Int) {
        val dk = selectedDateFlow.value
        viewModelScope.launch { repository.updateProtein(dk, grams) }
    }

    fun addQuickMealPreset(calories: Int, protein: Int) {
        val dk = selectedDateFlow.value
        viewModelScope.launch {
            val current = uiState.value.metrics
            repository.updateCalories(dk, current.calories + calories)
            repository.updateProtein(dk, current.proteinGrams + protein)
        }
    }

    fun updateWater(liters: Float) {
        val dk = selectedDateFlow.value
        viewModelScope.launch { repository.updateWater(dk, liters) }
    }

    fun updateCaffeine(count: Int) {
        val dk = selectedDateFlow.value
        viewModelScope.launch { repository.updateCaffeine(dk, count) }
    }

    fun updateCigarettes(count: Int) {
        val dk = selectedDateFlow.value
        viewModelScope.launch { repository.updateCigarettes(dk, count) }
    }

    fun updateExtraHabit(kind: QuickLogKind, count: Int) {
        val dk = selectedDateFlow.value
        viewModelScope.launch { repository.updateExtraHabitCount(dk, kind, count) }
    }

    fun triggerQuickLog(kind: QuickLogKind) {
        val dk = selectedDateFlow.value
        viewModelScope.launch {
            repository.triggerQuickLog(dk, kind)
            val msg = when (kind) {
                QuickLogKind.WATER -> "Logged +0.25L ${kind.label}"
                else -> "Logged +${kind.quickIncrement} ${kind.unitLabel} ${kind.label}"
            }
            showBanner(msg)
        }
    }

    fun saveQuickLogSelection(kinds: List<QuickLogKind>) {
        val dk = selectedDateFlow.value
        viewModelScope.launch {
            repository.setActiveQuickLogs(dk, kinds)
            showBanner("Synced quick-log & habit capsule")
        }
    }

    fun toggleActivityCompleted(activity: UpcomingActivity) {
        val dk = selectedDateFlow.value
        viewModelScope.launch { repository.toggleActivityCompleted(dk, activity) }
    }

    fun addCustomActivity(
        title: String,
        startTime: String,
        endTime: String,
        fillHex: Long,
        icon: BlockIcon,
        goalId: String? = null
    ) {
        val dk = selectedDateFlow.value
        if (interactionFlow.value.activityEditorMode != null) {
            interactionFlow.value = interactionFlow.value.copy(activityEditorMode = null)
        }
        viewModelScope.launch {
            repository.addCustomActivity(dk, title, startTime, endTime, fillHex, icon, goalId = goalId)
            showBanner("Added \"$title\" to schedule")
        }
    }

    fun updateUpcomingActivity(
        activity: UpcomingActivity,
        newTitle: String,
        startTime: String,
        endTime: String,
        fillHex: Long,
        icon: BlockIcon,
        updateGoalLink: Boolean = false,
        goalId: String? = null
    ) {
        val dk = selectedDateFlow.value
        viewModelScope.launch {
            val cur = interactionFlow.value
            val oldLinked = activity.linkedBlockId
            val oldBase = oldLinked?.removeSuffix("-am")?.removeSuffix("-pm")
            val shouldClearSelection = cur.selectedBlockId != null && (cur.selectedBlockId == oldLinked || (oldBase != null && cur.selectedBlockId.startsWith("$oldBase-")))
            if (shouldClearSelection || cur.activityEditorMode != null) {
                interactionFlow.value = cur.copy(
                    selectedBlockId = if (shouldClearSelection) null else cur.selectedBlockId,
                    selectedBlockPeriod = if (shouldClearSelection) null else cur.selectedBlockPeriod,
                    previewBlocks = if (shouldClearSelection) null else cur.previewBlocks,
                    impact = if (shouldClearSelection) ScheduleImpact() else cur.impact,
                    activityEditorMode = null
                )
            }
            repository.updateUpcomingActivity(
                dateKey = dk,
                activity = activity,
                newTitle = newTitle,
                startTime = startTime,
                endTime = endTime,
                fillHex = fillHex,
                icon = icon,
                updateGoalLink = updateGoalLink,
                goalId = goalId
            )
            showBanner("Updated \"${newTitle.trim()}\"")
        }
    }

    fun deleteUpcomingActivity(activity: UpcomingActivity) {
        val dk = selectedDateFlow.value
        viewModelScope.launch {
            val cur = interactionFlow.value
            val oldLinked = activity.linkedBlockId
            val oldBase = oldLinked?.removeSuffix("-am")?.removeSuffix("-pm")
            val shouldClearSelection = cur.selectedBlockId != null && (cur.selectedBlockId == oldLinked || (oldBase != null && cur.selectedBlockId.startsWith("$oldBase-")))
            if (shouldClearSelection || cur.activityEditorMode != null) {
                interactionFlow.value = cur.copy(
                    selectedBlockId = if (shouldClearSelection) null else cur.selectedBlockId,
                    selectedBlockPeriod = if (shouldClearSelection) null else cur.selectedBlockPeriod,
                    previewBlocks = if (shouldClearSelection) null else cur.previewBlocks,
                    impact = if (shouldClearSelection) ScheduleImpact() else cur.impact,
                    activityEditorMode = null
                )
            }
            repository.deleteUpcomingActivity(dk, activity)
            showBanner("Deleted \"${activity.title}\"")
        }
    }

    fun deleteScheduleBlock(block: ScheduleBlock) {
        val dk = selectedDateFlow.value
        viewModelScope.launch {
            val cur = interactionFlow.value
            if (cur.selectedBlockId == block.id) {
                interactionFlow.value = cur.copy(
                    selectedBlockId = null,
                    selectedBlockPeriod = null,
                    previewBlocks = null,
                    impact = ScheduleImpact()
                )
            }
            repository.deleteScheduleBlock(dk, block)
            showBanner("Removed \"${block.label}\"")
        }
    }

    fun addClockBlock(
        title: String,
        startTime: String,
        endTime: String,
        fillHex: Long,
        icon: BlockIcon,
        linkToActivity: UpcomingActivity? = null,
        goalActivity: GoalActivity? = null
    ) {
        val dk = selectedDateFlow.value
        viewModelScope.launch {
            repository.addClockBlock(
                dateKey = dk,
                title = title,
                startTime = startTime,
                endTime = endTime,
                fillHex = fillHex,
                icon = icon,
                linkToActivity = linkToActivity,
                goalActivity = goalActivity
            )
            showBanner("Added \"${title.trim()}\" to clock")
        }
    }

    fun updateScheduleBlock(
        block: ScheduleBlock,
        newLabel: String,
        startTime: String,
        endTime: String,
        fillHex: Long,
        icon: BlockIcon
    ) {
        val dk = selectedDateFlow.value
        viewModelScope.launch {
            val cur = interactionFlow.value
            if (cur.selectedBlockId == block.id) {
                interactionFlow.value = cur.copy(
                    selectedBlockId = null,
                    selectedBlockPeriod = null,
                    previewBlocks = null,
                    impact = ScheduleImpact()
                )
            }
            repository.updateScheduleBlock(dk, block, newLabel, startTime, endTime, fillHex, icon)
            showBanner("Updated \"${newLabel.trim()}\"")
        }
    }

    fun reorderClockBlocks(draggedId: String, orderedIds: List<String>) {
        val dk = selectedDateFlow.value
        viewModelScope.launch {
            val cur = interactionFlow.value
            if (cur.selectedBlockId != null) {
                interactionFlow.value = cur.copy(
                    selectedBlockId = null,
                    selectedBlockPeriod = null,
                    previewBlocks = null,
                    impact = ScheduleImpact(),
                    pendingDropConflict = null
                )
            }
            val result = repository.reorderClockBlocks(dk, draggedId, orderedIds)
            if (result != null) {
                val (prevBlocks, label) = result
                showFullUndoBanner("Reordered \"$label\"", dk, prevBlocks)
            }
        }
    }

    fun updateGoalPercent(goal: GoalItem, percent: Int) {
        viewModelScope.launch { repository.updateGoalPercent(goal, percent) }
    }

    // ---- Goal Hierarchy & Goal Bag Actions ----

    fun createGoalNode(
        title: String,
        parentGoalId: String?,
        fillHex: Long,
        icon: BlockIcon,
        onResult: ((GoalMutationResult) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val res = repository.createGoalNode(title, parentGoalId, fillHex, icon)
            when (res) {
                is GoalMutationResult.Success -> showBanner(res.message)
                is GoalMutationResult.Error -> showBanner(res.message)
            }
            onResult?.invoke(res)
        }
    }

    fun updateGoalNode(
        goalId: String,
        title: String,
        fillHex: Long,
        icon: BlockIcon,
        onResult: ((GoalMutationResult) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val res = repository.updateGoalNode(goalId, title, fillHex, icon)
            when (res) {
                is GoalMutationResult.Success -> showBanner(res.message)
                is GoalMutationResult.Error -> showBanner(res.message)
            }
            onResult?.invoke(res)
        }
    }

    fun deleteGoalNode(goalId: String) {
        viewModelScope.launch {
            val deleted = repository.deleteGoalNode(goalId)
            if (deleted) {
                showBanner("Goal removed. Scheduled items were preserved.")
            }
        }
    }

    fun createGoalActivity(
        goalId: String,
        title: String,
        description: String,
        status: GoalActivityStatus,
        fillHex: Long,
        icon: BlockIcon,
        defaultDurationMins: Int = 30,
        onCreated: ((GoalActivity) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val created = repository.createGoalActivity(
                goalId = goalId,
                title = title,
                description = description,
                status = status,
                fillHex = fillHex,
                icon = icon,
                defaultDurationMins = defaultDurationMins
            )
            if (created != null) {
                showBanner("Added activity \"${created.title}\"")
                onCreated?.invoke(created)
            }
        }
    }

    fun updateGoalActivity(
        activityId: String,
        title: String,
        description: String,
        status: GoalActivityStatus,
        fillHex: Long,
        icon: BlockIcon,
        defaultDurationMins: Int
    ) {
        viewModelScope.launch {
            val updated = repository.updateGoalActivity(
                activityId = activityId,
                title = title,
                description = description,
                status = status,
                fillHex = fillHex,
                icon = icon,
                defaultDurationMins = defaultDurationMins
            )
            if (updated != null) {
                showBanner("Updated \"${updated.title}\"")
            }
        }
    }

    fun archiveGoalActivity(activityId: String) {
        viewModelScope.launch {
            repository.archiveGoalActivity(activityId)
            showBanner("Archived goal activity")
        }
    }

    fun scheduleGoalActivity(
        activity: GoalActivity,
        startTime: String,
        endTime: String,
        dateKey: String = selectedDateFlow.value,
        overrideTitle: String? = null,
        overrideFillHex: Long? = null,
        overrideIcon: BlockIcon? = null
    ) {
        if (interactionFlow.value.activityEditorMode != null) {
            interactionFlow.value = interactionFlow.value.copy(activityEditorMode = null)
        }
        viewModelScope.launch {
            val scheduled = repository.scheduleGoalActivity(
                activity = activity,
                dateKey = dateKey,
                startTime = startTime,
                endTime = endTime,
                overrideTitle = overrideTitle,
                overrideFillHex = overrideFillHex,
                overrideIcon = overrideIcon
            )
            if (scheduled != null) {
                showBanner("Scheduled \"${overrideTitle?.takeIf { it.isNotBlank() } ?: activity.title}\" ($startTime–$endTime)")
            }
        }
    }

    // ---- Weekly Holiday, Streak Goal & Scheduling Decision Flows ----

    fun toggleWeeklyHoliday(day: DayOfWeek) {
        val current = uiState.value.metrics.weeklyHolidays
        val next = if (day in current) current - day else current + day
        val sanitized = WeekScheduleConfig.sanitizeHolidays(next)
        viewModelScope.launch {
            repository.updateWeeklyHolidays(sanitized)
        }
    }

    fun updateStreakDailyRequirement(requirement: Int) {
        viewModelScope.launch {
            repository.updateStreakDailyRequirement(requirement)
        }
    }

    fun updateSleepTrackingStartMins(startMins: Int) {
        viewModelScope.launch {
            repository.updateSleepTrackingStartMins(startMins)
        }
    }

    fun updateSleepConfirmMins(confirmMins: Int) {
        viewModelScope.launch {
            repository.updateSleepConfirmMins(confirmMins)
        }
    }

    private fun reconcileDecisionStateWithBlocks(blocks: List<ScheduleBlock>) {
        val dec = decisionStateFlow.value
        var next = dec

        val focusId = dec.activeFocusBlockId
        if (focusId != null) {
            val match = blocks.firstOrNull { it.id == focusId }
            if (match != null && match.id == awaitingFocusBlockId) {
                awaitingFocusBlockId = null
            }
            val shouldClearFocus = when {
                match == null -> focusId != awaitingFocusBlockId
                match.effectiveStatus != BlockExecutionStatus.IN_PROGRESS -> true
                else -> false
            }
            if (shouldClearFocus) {
                awaitingFocusBlockId = null
                next = next.copy(
                    activeFocusBlockId = null,
                    isFocusScreenVisible = false,
                    activeAmbientSound = null
                )
            }
        }

        val endPrompt = dec.activeEndPrompt
        if (endPrompt != null) {
            val match = blocks.firstOrNull { it.id == endPrompt.block.id }
            if (match == null ||
                match.effectiveStatus != BlockExecutionStatus.IN_PROGRESS ||
                match.isCompleted ||
                (!match.endPromptSent && !match.isFocusPaused && !endPrompt.isPaused)
            ) {
                triggeredEndIds.remove(endPrompt.block.id)
                next = next.copy(
                    activeEndPrompt = null,
                    endPromptDeadlineEpochMillis = null
                )
            } else if (match != endPrompt.block) {
                next = next.copy(
                    activeEndPrompt = endPrompt.copy(
                        block = match,
                        isPaused = endPrompt.isPaused || match.isFocusPaused
                    )
                )
            }
        } else {
            val nowMs = clockSnapshotFlow.value.epochMillis
            val dk = todayDateFlow.value.toString()
            val activePromptBlock = blocks.firstOrNull { blk ->
                !blk.isCompleted &&
                    !blk.isFocusPaused &&
                    blk.effectiveStatus == BlockExecutionStatus.IN_PROGRESS &&
                    blk.endPromptSent &&
                    (promptBridge.getActiveEndPromptDeadline(dk, blk.id)?.let { it > nowMs } == true)
            }
            if (activePromptBlock != null) {
                val persistedDeadline = promptBridge.getActiveEndPromptDeadline(dk, activePromptBlock.id)
                if (persistedDeadline != null && persistedDeadline > nowMs) {
                    val remSec = ((persistedDeadline - nowMs + 999L) / 1000L).toInt()
                        .coerceIn(1, (ScheduleNotificationScheduler.END_AUTO_FINISH_TIMEOUT_MS / 1000L).toInt())
                    triggeredEndIds += activePromptBlock.id
                    next = next.copy(
                        activeEndPrompt = ActivityEndPromptState(
                            dateKey = dk,
                            block = activePromptBlock,
                            remainingTimeoutSeconds = remSec,
                            isPaused = false
                        ),
                        endPromptDeadlineEpochMillis = persistedDeadline
                    )
                }
            }
        }

        val startPrompt = dec.activeStartPrompt
        if (startPrompt != null) {
            val match = blocks.firstOrNull { it.id == startPrompt.block.id }
            if (match == null || match.effectiveStatus != BlockExecutionStatus.SCHEDULED) {
                next = next.copy(activeStartPrompt = null)
            }
        }

        if (next != dec) {
            decisionStateFlow.value = next
        }
    }

    internal suspend fun evaluateSchedulingForTest(
        now: LocalDateTime,
        epochMillis: Long,
        elapsedRealtimeMs: Long = 0L
    ) {
        clockSnapshotFlow.value = ClockTickSnapshot(now, epochMillis, elapsedRealtimeMs)
        syncDateAndModeTransitions(now)
        val todayKey = todayDateFlow.value.toString()
        repository.ensureSeeded(todayKey)
        val todayBlocks = repository.getScheduleBlocksForDatesOnce(listOf(todayKey))[todayKey].orEmpty()
        latestTodayBlocks = todayBlocks
        evaluateSchedulingStateInternal(now, epochMillis, todayBlocks)
    }

    private fun evaluateSchedulingState(
        now: LocalDateTime,
        epochMillis: Long,
        dateRolledOver: Boolean = false
    ) {
        viewModelScope.launch {
            val blocksToUse = if (dateRolledOver) {
                val tk = todayDateFlow.value.toString()
                repository.ensureSeeded(tk)
                repository.getScheduleBlocksForDatesOnce(listOf(tk))[tk].orEmpty().also {
                    latestTodayBlocks = it
                }
            } else {
                latestTodayBlocks
            }
            evaluateSchedulingStateInternal(now, epochMillis, blocksToUse)
        }
    }

    private suspend fun evaluateSchedulingStateInternal(
        now: LocalDateTime,
        epochMillis: Long,
        blocks: List<ScheduleBlock>
    ) {
        val curToday = todayDateFlow.value
        val curTodayKey = curToday.toString()
        val nowMins24 = now.hour * 60 + now.minute

        // 1. Scenario 3 / Expiration: Any unstarted SCHEDULED block past its end time becomes MISSED
        for (blk in blocks) {
            if (!blk.isManualFocus && blk.effectiveStatus == BlockExecutionStatus.SCHEDULED && nowMins24 >= blk.endMins) {
                repository.markBlockMissedIfExpired(curTodayKey, blk.id)
            }
        }

        // 2. Active End Prompt 15-second countdown (authoritatively driven by FocusSessionEngine when present)
        val curDec = decisionStateFlow.value
        val activeEnd = curDec.activeEndPrompt
        val deadline = curDec.endPromptDeadlineEpochMillis
        val nowElapsedMs = clockSnapshotFlow.value.elapsedRealtimeMs
        val bootCount = repository.currentFocusBootCount()
        val maxWarningSeconds = (ScheduleNotificationScheduler.END_WARNING_LEAD_MS / 1000L).toInt()
        if (activeEnd != null) {
            val matchingBlock = blocks.firstOrNull { it.id == activeEnd.block.id }
            val session = repository.getFocusSessionForBlockOnce(activeEnd.block.id)
            if (matchingBlock == null ||
                matchingBlock.isCompleted ||
                matchingBlock.effectiveStatus != BlockExecutionStatus.IN_PROGRESS ||
                session?.isTerminal == true
            ) {
                promptBridge.onEndPromptResolved(activeEnd.dateKey, activeEnd.block.id)
                triggeredEndIds.remove(activeEnd.block.id)
                decisionStateFlow.value = decisionStateFlow.value.copy(
                    activeEndPrompt = null,
                    endPromptDeadlineEpochMillis = null
                )
            } else if (session != null && session.status != com.example.data.focus.FocusSessionStatus.NOT_STARTED) {
                val metrics = com.example.data.focus.FocusSessionEngine.computeMetrics(
                    session = session,
                    nowWallMs = epochMillis,
                    nowElapsedRealtimeMs = nowElapsedMs,
                    currentBootCount = bootCount
                )
                val remainingMs = metrics.remainingFocusMs.coerceAtLeast(0L)
                val remainingSec = ((remainingMs + 999L) / 1000L).toInt().coerceIn(0, maxWarningSeconds)
                val isSessionPaused = session.isPaused || matchingBlock.isFocusPaused
                if (isSessionPaused) {
                    if (deadline != null) {
                        promptBridge.onEndAutoFinishPaused(activeEnd.dateKey, activeEnd.block.id)
                    }
                    promptBridge.onEndNotificationCountdownUpdated(
                        dateKey = activeEnd.dateKey,
                        block = matchingBlock,
                        remainingFocusMs = remainingMs,
                        targetEndWallMs = null,
                        isPaused = true,
                        endTimeLabel = matchingBlock.end
                    )
                    if (!activeEnd.isPaused || activeEnd.remainingTimeoutSeconds != remainingSec || deadline != null) {
                        decisionStateFlow.value = decisionStateFlow.value.copy(
                            activeEndPrompt = activeEnd.copy(
                                block = matchingBlock,
                                remainingTimeoutSeconds = remainingSec,
                                isPaused = true
                            ),
                            endPromptDeadlineEpochMillis = null
                        )
                    }
                    return
                } else if (remainingMs > ScheduleNotificationScheduler.END_WARNING_LEAD_MS) {
                    // Remaining focus time is above 15s (e.g., extended or clock adjusted) -> hide prompt cleanly
                    promptBridge.onEndPromptResolved(activeEnd.dateKey, activeEnd.block.id)
                    triggeredEndIds.remove(activeEnd.block.id)
                    decisionStateFlow.value = decisionStateFlow.value.copy(
                        activeEndPrompt = null,
                        endPromptDeadlineEpochMillis = null
                    )
                } else if (remainingMs <= 0L) {
                    finishFromEndPromptInternal()
                    return
                } else {
                    val syncedDeadline = metrics.displayEndWallMs ?: (epochMillis + remainingMs)
                    val wasPaused = activeEnd.isPaused || deadline == null
                    if (wasPaused) {
                        triggeredEndIds += activeEnd.block.id
                        repository.markEndPromptSent(activeEnd.block.id)
                        promptBridge.onEndWarningTriggered(
                            dateKey = activeEnd.dateKey,
                            block = matchingBlock.copy(endPromptSent = true),
                            deadlineEpochMillis = syncedDeadline,
                            remainingFocusMs = remainingMs,
                            targetEndWallMs = syncedDeadline,
                            isPaused = false
                        )
                    }
                    if (remainingSec != activeEnd.remainingTimeoutSeconds ||
                        activeEnd.isPaused ||
                        deadline != syncedDeadline ||
                        matchingBlock != activeEnd.block
                    ) {
                        decisionStateFlow.value = decisionStateFlow.value.copy(
                            activeEndPrompt = activeEnd.copy(
                                block = matchingBlock.copy(endPromptSent = true),
                                remainingTimeoutSeconds = remainingSec,
                                isPaused = false
                            ),
                            endPromptDeadlineEpochMillis = syncedDeadline
                        )
                    }
                }
            } else if (deadline != null) {
                if (matchingBlock.isFocusPaused) {
                    promptBridge.onEndAutoFinishPaused(activeEnd.dateKey, activeEnd.block.id)
                    promptBridge.onEndNotificationCountdownUpdated(
                        dateKey = activeEnd.dateKey,
                        block = matchingBlock,
                        remainingFocusMs = (activeEnd.remainingTimeoutSeconds * 1000L).coerceAtLeast(0L),
                        targetEndWallMs = null,
                        isPaused = true,
                        endTimeLabel = matchingBlock.end
                    )
                    if (!activeEnd.isPaused) {
                        decisionStateFlow.value = decisionStateFlow.value.copy(
                            activeEndPrompt = activeEnd.copy(block = matchingBlock, isPaused = true),
                            endPromptDeadlineEpochMillis = null
                        )
                    }
                    return
                } else {
                    val remainingSec = ((deadline - epochMillis + 999L) / 1000L).toInt().coerceAtLeast(0)
                    if (remainingSec <= 0) {
                        finishFromEndPromptInternal()
                        return
                    } else if (remainingSec != activeEnd.remainingTimeoutSeconds || activeEnd.isPaused) {
                        decisionStateFlow.value = decisionStateFlow.value.copy(
                            activeEndPrompt = activeEnd.copy(
                                block = matchingBlock,
                                remainingTimeoutSeconds = remainingSec,
                                isPaused = false
                            )
                        )
                    }
                }
            }
        }

        // 3. End Warning trigger: exactly when <= 15 seconds remain before planned active focus duration completes.
        // Never fire while paused or before actual focus time reaches the final 15-second window.
        val zoneId = ZoneId.systemDefault()
        if (decisionStateFlow.value.activeEndPrompt == null) {
            val inProgress = blocks.firstOrNull { blk ->
                if (blk.effectiveStatus != BlockExecutionStatus.IN_PROGRESS || blk.isCompleted || blk.isFocusPaused || blk.endPromptSent) {
                    false
                } else {
                    val session = repository.getFocusSessionForBlockOnce(blk.id)
                    if (session != null && session.status != com.example.data.focus.FocusSessionStatus.NOT_STARTED) {
                        if (session.isPaused || session.isTerminal) {
                            false
                        } else {
                            val metrics = com.example.data.focus.FocusSessionEngine.computeMetrics(
                                session = session,
                                nowWallMs = epochMillis,
                                nowElapsedRealtimeMs = nowElapsedMs,
                                currentBootCount = bootCount
                            )
                            metrics.plannedDurationMs > 0L &&
                                metrics.remainingFocusMs <= ScheduleNotificationScheduler.END_WARNING_LEAD_MS
                        }
                    } else {
                        val endEpoch = ScheduleNotificationScheduler.blockMinsToEpochMillis(curToday, blk.endMins, zoneId)
                        val warningAt = endEpoch - ScheduleNotificationScheduler.END_WARNING_LEAD_MS
                        val maxWindow = endEpoch + (ScheduleNotificationScheduler.END_AUTO_FINISH_TIMEOUT_MS - ScheduleNotificationScheduler.END_WARNING_LEAD_MS)
                        epochMillis >= warningAt && epochMillis <= maxWindow
                    }
                }
            }
            if (inProgress != null && inProgress.id !in triggeredEndIds) {
                triggeredEndIds += inProgress.id
                val session = repository.getFocusSessionForBlockOnce(inProgress.id)
                val existingDeadline = promptBridge.getActiveEndPromptDeadline(curTodayKey, inProgress.id)
                val sessionMetrics = session
                    ?.takeIf { it.status != com.example.data.focus.FocusSessionStatus.NOT_STARTED }
                    ?.let {
                        com.example.data.focus.FocusSessionEngine.computeMetrics(
                            session = it,
                            nowWallMs = epochMillis,
                            nowElapsedRealtimeMs = nowElapsedMs,
                            currentBootCount = bootCount
                        )
                    }
                val deadlineMs = sessionMetrics?.displayEndWallMs
                    ?: existingDeadline
                    ?: (epochMillis + ScheduleNotificationScheduler.END_AUTO_FINISH_TIMEOUT_MS)
                val remMs = sessionMetrics?.remainingFocusMs?.coerceAtLeast(0L)
                    ?: (deadlineMs - epochMillis).coerceAtLeast(0L)
                val updatedBlock = inProgress.copy(endPromptSent = true)
                repository.markEndPromptSent(inProgress.id)
                if (existingDeadline == null || (sessionMetrics != null && existingDeadline != deadlineMs)) {
                    promptBridge.onEndWarningTriggered(
                        dateKey = curTodayKey,
                        block = updatedBlock,
                        deadlineEpochMillis = deadlineMs,
                        remainingFocusMs = remMs,
                        targetEndWallMs = deadlineMs,
                        isPaused = false
                    )
                }
                val remSec = ((remMs + 999L) / 1000L).toInt().coerceIn(0, maxWarningSeconds)
                decisionStateFlow.value = decisionStateFlow.value.copy(
                    activeEndPrompt = ActivityEndPromptState(
                        dateKey = curTodayKey,
                        block = updatedBlock,
                        remainingTimeoutSeconds = remSec,
                        isPaused = false
                    ),
                    endPromptDeadlineEpochMillis = deadlineMs
                )
                return
            }
        }

        // 4. Foreground Start Prompt trigger when block's startTime arrives
        val updatedDec = decisionStateFlow.value
        if (updatedDec.activeStartPrompt == null &&
            updatedDec.activeEndPrompt == null &&
            !updatedDec.isFocusScreenVisible
        ) {
            val dueBlock = blocks
                .sortedBy { it.startMins }
                .firstOrNull { blk ->
                    !blk.isManualFocus &&
                        blk.effectiveStatus == BlockExecutionStatus.SCHEDULED &&
                        !blk.startPromptSent &&
                        blk.id !in triggeredStartIds &&
                        nowMins24 in blk.startMins until blk.endMins
                }
            if (dueBlock != null) {
                triggeredStartIds += dueBlock.id
                repository.markStartPromptSent(dueBlock.id)
                val alts = ScheduleDecisionEngine.nextNonSleepAlternatives(blocks, dueBlock, limit = 3)
                decisionStateFlow.value = decisionStateFlow.value.copy(
                    activeStartPrompt = ActivityStartPromptState(
                        dateKey = curTodayKey,
                        block = dueBlock.copy(startPromptSent = true),
                        nextAlternatives = alts
                    )
                )
            }
        }
    }

    fun acceptStartPrompt(nowEpochMillis: Long = clockSnapshotFlow.value.epochMillis) {
        val prompt = decisionStateFlow.value.activeStartPrompt ?: return
        viewModelScope.launch {
            promptBridge.onStartPromptResolved(prompt.block.id)
            val started = repository.startFocusSession(prompt.block.id, nowEpochMillis)
            if (started != null) {
                decisionStateFlow.value = decisionStateFlow.value.copy(
                    activeStartPrompt = null,
                    activeFocusBlockId = started.id,
                    isFocusScreenVisible = true
                )
            } else {
                decisionStateFlow.value = decisionStateFlow.value.copy(activeStartPrompt = null)
            }
        }
    }

    fun expandDeclineStartPrompt() {
        val prompt = decisionStateFlow.value.activeStartPrompt ?: return
        decisionStateFlow.value = decisionStateFlow.value.copy(
            activeStartPrompt = prompt.copy(
                isDeclineExpanded = true,
                selectedAlternativeBlockId = null
            )
        )
    }

    fun postponeFromStartPrompt(nowMins24: Int = clockSnapshotFlow.value.dateTime.let { it.hour * 60 + it.minute }) {
        val prompt = decisionStateFlow.value.activeStartPrompt ?: return
        viewModelScope.launch {
            promptBridge.onStartPromptResolved(prompt.block.id)
            val postponed = repository.postponeScheduleBlock(prompt.dateKey, prompt.block.id, nowMins24)
            triggeredStartIds.remove(prompt.block.id)
            decisionStateFlow.value = decisionStateFlow.value.copy(activeStartPrompt = null)
            if (postponed != null) {
                showBanner("Postponed \"${postponed.label}\" to ${postponed.start}–${postponed.end}")
            } else {
                showBanner("No free slot left today to postpone \"${prompt.block.label}\"")
            }
        }
    }

    fun skipFromStartPrompt() {
        val prompt = decisionStateFlow.value.activeStartPrompt ?: return
        viewModelScope.launch {
            promptBridge.onStartPromptResolved(prompt.block.id)
            repository.skipOrDeleteScheduleBlock(prompt.dateKey, prompt.block.id)
            decisionStateFlow.value = decisionStateFlow.value.copy(activeStartPrompt = null)
            showBanner("Removed \"${prompt.block.label}\"")
        }
    }

    fun selectAlternativeInStartPrompt(altBlockId: String?) {
        val prompt = decisionStateFlow.value.activeStartPrompt ?: return
        decisionStateFlow.value = decisionStateFlow.value.copy(
            activeStartPrompt = prompt.copy(
                selectedAlternativeBlockId = altBlockId,
                isDeclineExpanded = false
            )
        )
    }

    fun deleteCurrentKeepAlternative(altBlockId: String) {
        val prompt = decisionStateFlow.value.activeStartPrompt ?: return
        viewModelScope.launch {
            promptBridge.onStartPromptResolved(prompt.block.id)
            val kept = repository.deleteCurrentAndKeepAlternative(prompt.dateKey, prompt.block.id, altBlockId)
            decisionStateFlow.value = decisionStateFlow.value.copy(activeStartPrompt = null)
            if (kept != null) {
                showBanner("Removed \"${prompt.block.label}\", kept \"${kept.label}\" at ${kept.start}")
            }
        }
    }

    fun replaceCurrentWithAlternative(
        altBlockId: String,
        nowEpochMillis: Long = clockSnapshotFlow.value.epochMillis
    ) {
        val prompt = decisionStateFlow.value.activeStartPrompt ?: return
        viewModelScope.launch {
            promptBridge.onStartPromptResolved(prompt.block.id)
            val replaced = repository.replaceCurrentWithAlternative(
                dateKey = prompt.dateKey,
                currentBlockId = prompt.block.id,
                alternativeBlockId = altBlockId,
                nowEpochMillis = nowEpochMillis
            )
            decisionStateFlow.value = if (replaced != null) {
                decisionStateFlow.value.copy(
                    activeStartPrompt = null,
                    activeFocusBlockId = replaced.id,
                    isFocusScreenVisible = true
                )
            } else {
                decisionStateFlow.value.copy(activeStartPrompt = null)
            }
        }
    }

    fun dismissStartPromptIgnore() {
        decisionStateFlow.value = decisionStateFlow.value.copy(activeStartPrompt = null)
    }

    fun toggleFocusPause(
        nowEpochMillis: Long = clockSnapshotFlow.value.epochMillis,
        nowElapsedRealtimeMs: Long = repository.currentFocusElapsedRealtimeMs()
    ) {
        val focusId = uiState.value.activeFocusBlock?.id ?: return
        val dk = todayDateFlow.value.toString()
        val acquired = synchronized(focusPauseGuardLock) {
            inFlightPauseBlockIds.add(focusId)
        }
        if (!acquired) return
        viewModelScope.launch {
            var toggledBlock: ScheduleBlock? = null
            try {
                toggledBlock = repository.toggleFocusPause(
                    blockId = focusId,
                    nowEpochMillis = nowEpochMillis,
                    nowElapsedRealtimeMs = nowElapsedRealtimeMs
                )
                val session = repository.getFocusSessionForBlockOnce(focusId)
                val metrics = session
                    ?.takeIf { it.status != com.example.data.focus.FocusSessionStatus.NOT_STARTED }
                    ?.let {
                        com.example.data.focus.FocusSessionEngine.computeMetrics(
                            session = it,
                            nowWallMs = nowEpochMillis,
                            nowElapsedRealtimeMs = nowElapsedRealtimeMs,
                            currentBootCount = repository.currentFocusBootCount()
                        )
                    }
                if (toggledBlock?.isFocusPaused == true) {
                    // Cancel any pending background auto-finish timeout when entering PAUSED,
                    // while keeping any active system notification visible and frozen at remaining focus time.
                    promptBridge.onEndAutoFinishPaused(dk, focusId)
                    triggeredEndIds.remove(focusId)
                    val curPrompt = decisionStateFlow.value.activeEndPrompt
                    val frozenRemainingMs = metrics?.remainingFocusMs?.coerceAtLeast(0L)
                        ?: curPrompt?.takeIf { it.block.id == focusId }
                            ?.remainingTimeoutSeconds?.toLong()?.times(1000L)?.coerceAtLeast(0L)
                        ?: 0L
                    promptBridge.onEndNotificationCountdownUpdated(
                        dateKey = dk,
                        block = toggledBlock,
                        remainingFocusMs = frozenRemainingMs,
                        targetEndWallMs = null,
                        isPaused = true,
                        endTimeLabel = toggledBlock.end
                    )
                    if (curPrompt?.block?.id == focusId) {
                        val frozenSec = if (metrics != null) {
                            ((metrics.remainingFocusMs.coerceAtLeast(0L) + 999L) / 1000L).toInt()
                                .coerceIn(0, (ScheduleNotificationScheduler.END_WARNING_LEAD_MS / 1000L).toInt())
                        } else {
                            curPrompt.remainingTimeoutSeconds.coerceAtLeast(0)
                        }
                        decisionStateFlow.value = decisionStateFlow.value.copy(
                            activeEndPrompt = curPrompt.copy(
                                block = toggledBlock,
                                remainingTimeoutSeconds = frozenSec,
                                isPaused = true
                            ),
                            endPromptDeadlineEpochMillis = null
                        )
                    } else {
                        decisionStateFlow.value = decisionStateFlow.value.copy(
                            activeEndPrompt = null,
                            endPromptDeadlineEpochMillis = null
                        )
                    }
                } else if (toggledBlock != null && !toggledBlock.isFocusPaused) {
                    val curPrompt = decisionStateFlow.value.activeEndPrompt
                    val remMs = metrics?.remainingFocusMs?.coerceAtLeast(0L)
                    if (curPrompt?.block?.id == focusId && curPrompt.isPaused) {
                        if (remMs == null || remMs <= ScheduleNotificationScheduler.END_WARNING_LEAD_MS) {
                            val syncedDeadline = metrics?.displayEndWallMs
                                ?: (nowEpochMillis + curPrompt.remainingTimeoutSeconds * 1000L)
                            val effectiveRemMs = remMs ?: (curPrompt.remainingTimeoutSeconds * 1000L).coerceAtLeast(0L)
                            val remSec = ((effectiveRemMs + 999L) / 1000L).toInt()
                                .coerceIn(0, (ScheduleNotificationScheduler.END_WARNING_LEAD_MS / 1000L).toInt())
                            val updatedBlock = toggledBlock.copy(endPromptSent = true)
                            triggeredEndIds += focusId
                            repository.markEndPromptSent(focusId)
                            promptBridge.onEndWarningTriggered(
                                dateKey = curPrompt.dateKey,
                                block = updatedBlock,
                                deadlineEpochMillis = syncedDeadline,
                                remainingFocusMs = effectiveRemMs,
                                targetEndWallMs = syncedDeadline,
                                isPaused = false
                            )
                            decisionStateFlow.value = decisionStateFlow.value.copy(
                                activeEndPrompt = curPrompt.copy(
                                    block = updatedBlock,
                                    remainingTimeoutSeconds = remSec,
                                    isPaused = false
                                ),
                                endPromptDeadlineEpochMillis = syncedDeadline
                            )
                        } else {
                            promptBridge.onEndNotificationCountdownUpdated(
                                dateKey = curPrompt.dateKey,
                                block = toggledBlock,
                                remainingFocusMs = remMs,
                                targetEndWallMs = metrics.displayEndWallMs,
                                isPaused = false,
                                endTimeLabel = toggledBlock.end
                            )
                            decisionStateFlow.value = decisionStateFlow.value.copy(
                                activeEndPrompt = null,
                                endPromptDeadlineEpochMillis = null
                            )
                        }
                    } else if (remMs != null) {
                        promptBridge.onEndNotificationCountdownUpdated(
                            dateKey = dk,
                            block = toggledBlock,
                            remainingFocusMs = remMs,
                            targetEndWallMs = metrics.displayEndWallMs,
                            isPaused = false,
                            endTimeLabel = toggledBlock.end
                        )
                    }
                }
            } finally {
                synchronized(focusPauseGuardLock) {
                    inFlightPauseBlockIds.remove(focusId)
                }
            }
            // Non-blocking Firestore sync so Pause/Resume never stalls offline.
            if (toggledBlock != null) {
                viewModelScope.launch {
                    try {
                        repository.pushScheduleBlockToCloud(focusId)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // Local Room & outbox remain intact for automatic retry on reconnect.
                    }
                }
            }
        }
    }

    fun finishActiveFocus(
        actualStopDateTime: LocalDateTime = clockSnapshotFlow.value.dateTime,
        actualStopEpochMillis: Long = clockSnapshotFlow.value.epochMillis,
        nowElapsedRealtimeMs: Long = repository.currentFocusElapsedRealtimeMs()
    ) {
        val focusBlock = uiState.value.activeFocusBlock ?: return
        val dk = todayDateFlow.value.toString()
        val actualStopMins24 = actualStopDateTime.hour * 60 + actualStopDateTime.minute
        viewModelScope.launch {
            promptBridge.onEndPromptResolved(dk, focusBlock.id)
            val completed = repository.completeScheduleBlock(
                dateKey = dk,
                blockId = focusBlock.id,
                actualStopMins24 = actualStopMins24,
                nowEpochMillis = actualStopEpochMillis,
                nowElapsedRealtimeMs = nowElapsedRealtimeMs
            )
            awaitingFocusBlockId = null
            decisionStateFlow.value = decisionStateFlow.value.copy(
                activeFocusBlockId = null,
                isFocusScreenVisible = false,
                activeAmbientSound = null,
                activeEndPrompt = null,
                endPromptDeadlineEpochMillis = null
            )
            val label = completed?.label ?: focusBlock.label
            val endLabel = completed?.end
            if (endLabel != null && endLabel != focusBlock.end) {
                showBanner("Completed \"$label\" ($endLabel)")
            } else {
                showBanner("Completed \"$label\"")
            }
        }
    }

    fun minimizeFocusScreen() {
        decisionStateFlow.value = decisionStateFlow.value.copy(isFocusScreenVisible = false)
    }

    fun openFocusModeIfActive() {
        if (uiState.value.activeFocusBlock != null) {
            decisionStateFlow.value = decisionStateFlow.value.copy(isFocusScreenVisible = true)
        }
    }

    /**
     * Dismisses ONLY the in-app top focus end-time alert banner for the current warning event.
     * Never cancels the Android system notification, never alters focus-session state, and never
     * suppresses the final 15-second Finish / Continue dialog.
     */
    fun dismissFocusEndTopAlert(warningKey: String? = null) {
        val dec = decisionStateFlow.value
        val keyToDismiss = warningKey
            ?: uiState.value.activeFocusEndTopAlert?.warningKey
            ?: run {
                val focusBlock = dec.activeFocusBlockId?.let { id ->
                    latestTodayBlocks.firstOrNull { it.id == id }
                } ?: latestTodayBlocks.firstOrNull { it.effectiveStatus == BlockExecutionStatus.IN_PROGRESS }
                val tick = clockSnapshotFlow.value
                val session = latestActiveFocusSession?.takeIf { it.blockId == focusBlock?.id }
                computeFocusEndTopAlert(
                    todayKey = todayDateFlow.value.toString(),
                    focusBlock = focusBlock,
                    focusSession = session,
                    nowEpochMillis = tick.epochMillis,
                    nowElapsedRealtimeMs = tick.elapsedRealtimeMs,
                    currentBootCount = repository.currentFocusBootCount(),
                    dismissedKeys = emptySet()
                )?.warningKey
            }
            ?: return
        if (keyToDismiss in dec.dismissedEndTopAlertKeys) return
        decisionStateFlow.value = dec.copy(
            dismissedEndTopAlertKeys = dec.dismissedEndTopAlertKeys + keyToDismiss
        )
    }

    internal fun computeFocusEndTopAlert(
        todayKey: String,
        focusBlock: ScheduleBlock?,
        focusSession: com.example.data.focus.FocusSession?,
        nowEpochMillis: Long,
        nowElapsedRealtimeMs: Long,
        currentBootCount: Int?,
        dismissedKeys: Set<String>
    ): com.example.ui.components.FocusEndTopAlertState? {
        if (focusBlock == null ||
            focusBlock.isCompleted ||
            focusBlock.effectiveStatus != BlockExecutionStatus.IN_PROGRESS
        ) {
            return null
        }

        val zoneId = ZoneId.systemDefault()
        val hasStartedSession = focusSession != null &&
            focusSession.blockId == focusBlock.id &&
            focusSession.status != com.example.data.focus.FocusSessionStatus.NOT_STARTED

        val remainingMs: Long
        val plannedMs: Long
        val isPaused: Boolean
        val warningKey: String

        if (hasStartedSession) {
            if (focusSession.isTerminal) return null
            val effectiveSession = if (focusBlock.isFocusPaused && focusSession.isRunning) {
                focusSession.copy(status = com.example.data.focus.FocusSessionStatus.PAUSED)
            } else {
                focusSession
            }
            val metrics = com.example.data.focus.FocusSessionEngine.computeMetrics(
                session = effectiveSession,
                nowWallMs = nowEpochMillis,
                nowElapsedRealtimeMs = nowElapsedRealtimeMs,
                currentBootCount = currentBootCount
            )
            plannedMs = metrics.plannedDurationMs
            if (plannedMs <= 0L) return null
            remainingMs = metrics.remainingFocusMs.coerceAtLeast(0L)
            isPaused = focusSession.isPaused || focusBlock.isFocusPaused
            warningKey = "${focusSession.sessionId}|$plannedMs"
        } else {
            val baseDate = focusBlock.dateKey
                ?.takeIf { it.isNotBlank() }
                ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                ?: runCatching { LocalDate.parse(todayKey) }.getOrDefault(LocalDate.now())
            val endDate = if (focusBlock.endMins < focusBlock.startMins) baseDate.plusDays(1) else baseDate
            val endEpochMs = ScheduleNotificationScheduler.blockMinsToEpochMillis(
                date = endDate,
                minsFromMidnight = focusBlock.endMins,
                zoneId = zoneId
            )
            plannedMs = ((focusBlock.endMins - focusBlock.startMins).coerceAtLeast(1)) * 60_000L
            remainingMs = (endEpochMs - nowEpochMillis).coerceAtLeast(0L)
            isPaused = focusBlock.isFocusPaused
            warningKey = "${focusBlock.id}|$plannedMs|$endEpochMs"
        }

        if (remainingMs > ScheduleNotificationScheduler.TOP_ALERT_LEAD_MS) return null
        if (warningKey in dismissedKeys) return null

        val remainingSec = ((remainingMs + 999L) / 1000L).toInt().coerceAtLeast(0)
        return com.example.ui.components.FocusEndTopAlertState(
            warningKey = warningKey,
            dateKey = focusBlock.dateKey ?: todayKey,
            blockId = focusBlock.id,
            blockLabel = focusBlock.label,
            remainingSeconds = remainingSec,
            remainingFocusMs = remainingMs,
            isPaused = isPaused,
            isFinalWindow = remainingMs <= ScheduleNotificationScheduler.END_WARNING_LEAD_MS
        )
    }

    fun startManualFocusSession(
        title: String,
        durationMins: Int,
        fillHex: Long,
        icon: BlockIcon,
        nowDateTime: LocalDateTime = clockSnapshotFlow.value.dateTime,
        nowEpochMillis: Long = clockSnapshotFlow.value.epochMillis
    ) {
        val dk = todayDateFlow.value.toString()
        val nowMins = nowDateTime.hour * 60 + nowDateTime.minute
        viewModelScope.launch {
            val started = repository.startManualFocusSession(
                dateKey = dk,
                title = title,
                startMins24 = nowMins,
                durationMins = durationMins,
                fillHex = fillHex,
                icon = icon,
                nowEpochMillis = nowEpochMillis
            )
            if (started != null) {
                decisionStateFlow.value = decisionStateFlow.value.copy(
                    activeStartPrompt = null,
                    activeFocusBlockId = started.id,
                    isFocusScreenVisible = true,
                    activeEndPrompt = null,
                    endPromptDeadlineEpochMillis = null
                )
            }
        }
    }

    /**
     * Schedules a [GoalActivity] from My Goals Play Mode onto today's Timeline locally and
     * immediately launches Focus Mode without waiting for Firebase or network responses.
     * Protected by a synchronous per-activity single-flight guard against repeated taps.
     */
    fun startGoalActivityFocus(
        activity: GoalActivity,
        nowDateTime: LocalDateTime? = null,
        nowEpochMillis: Long? = null
    ) {
        val acquired = synchronized(focusLaunchGuardLock) {
            if (!inFlightFocusLaunchIds.add(activity.id)) {
                false
            } else {
                decisionStateFlow.value = decisionStateFlow.value.copy(
                    inFlightFocusActivityIds = inFlightFocusLaunchIds.toSet()
                )
                true
            }
        }
        if (!acquired) return

        val hasExplicitTime = nowDateTime != null || nowEpochMillis != null
        val startDt = nowDateTime ?: LocalDateTime.now()
        val startMs = nowEpochMillis ?: System.currentTimeMillis()
        val dk = todayDateFlow.value.toString()
        val nowMins = startDt.hour * 60 + startDt.minute

        viewModelScope.launch {
            var sessionToPush: com.example.data.repository.GoalActivityFocusSessionResult? = null
            try {
                val session = repository.startGoalActivityFocusSessionDetailed(
                    activity = activity,
                    dateKey = dk,
                    startMins24 = nowMins,
                    nowEpochMillis = startMs
                )
                if (session == null) {
                    showBanner("Couldn't start \"${activity.title}\". Please try again.")
                    return@launch
                }
                val started = session.block
                if (!hasExplicitTime) {
                    clockSnapshotFlow.value = ClockTickSnapshot(
                        dateTime = startDt,
                        epochMillis = startMs,
                        elapsedRealtimeMs = repository.currentFocusElapsedRealtimeMs()
                    )
                }
                val currentDecision = decisionStateFlow.value
                if (!currentDecision.isFocusScreenVisible || currentDecision.activeFocusBlockId != started.id) {
                    awaitingFocusBlockId = started.id
                    decisionStateFlow.value = currentDecision.copy(
                        activeStartPrompt = null,
                        activeFocusBlockId = started.id,
                        isFocusScreenVisible = true,
                        activeEndPrompt = null,
                        endPromptDeadlineEpochMillis = null
                    )
                }
                sessionToPush = session
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                showBanner("Couldn't start \"${activity.title}\". Please try again.")
            } finally {
                synchronized(focusLaunchGuardLock) {
                    inFlightFocusLaunchIds.remove(activity.id)
                    decisionStateFlow.value = decisionStateFlow.value.copy(
                        inFlightFocusActivityIds = inFlightFocusLaunchIds.toSet()
                    )
                }
            }

            // Fire-and-forget Firestore sync after releasing the single-flight guard and opening Focus Mode.
            val pendingSession = sessionToPush ?: return@launch
            viewModelScope.launch {
                try {
                    repository.pushGoalFocusSessionToCloud(pendingSession)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Local record stays intact and queued in sync_outbox for retry on reconnect/manual sync.
                }
            }
        }
    }

    fun selectAmbientSound(kind: AmbientSoundKind) {
        val cur = decisionStateFlow.value.activeAmbientSound
        decisionStateFlow.value = decisionStateFlow.value.copy(
            activeAmbientSound = if (cur == kind) null else kind
        )
    }

    fun openEndContinue() {
        val prompt = decisionStateFlow.value.activeEndPrompt ?: return
        decisionStateFlow.value = decisionStateFlow.value.copy(
            activeEndPrompt = prompt.copy(isContinueExpanded = true)
        )
    }

    fun requestExtendMinutes(mins: Int) {
        val prompt = decisionStateFlow.value.activeEndPrompt ?: return
        decisionStateFlow.value = decisionStateFlow.value.copy(
            activeEndPrompt = prompt.copy(pendingExtensionMins = mins)
        )
    }

    fun cancelExtendRequest() {
        val prompt = decisionStateFlow.value.activeEndPrompt ?: return
        decisionStateFlow.value = decisionStateFlow.value.copy(
            activeEndPrompt = prompt.copy(pendingExtensionMins = null)
        )
    }

    fun confirmExtendActivity() {
        val prompt = decisionStateFlow.value.activeEndPrompt ?: return
        val addMins = prompt.pendingExtensionMins ?: return
        viewModelScope.launch {
            promptBridge.onEndPromptResolved(prompt.dateKey, prompt.block.id)
            val extended = repository.extendScheduleBlock(prompt.dateKey, prompt.block.id, addMins)
            triggeredEndIds.remove(prompt.block.id)
            decisionStateFlow.value = decisionStateFlow.value.copy(
                activeEndPrompt = null,
                endPromptDeadlineEpochMillis = null
            )
            if (extended != null) {
                showBanner("Extended \"${extended.label}\" until ${extended.end}")
            }
        }
    }

    fun finishFromEndPrompt() {
        viewModelScope.launch {
            finishFromEndPromptInternal()
        }
    }

    private suspend fun finishFromEndPromptInternal() {
        val prompt = decisionStateFlow.value.activeEndPrompt ?: return
        promptBridge.onEndPromptResolved(prompt.dateKey, prompt.block.id)
        repository.completeScheduleBlock(prompt.dateKey, prompt.block.id)
        decisionStateFlow.value = decisionStateFlow.value.copy(
            activeEndPrompt = null,
            endPromptDeadlineEpochMillis = null,
            activeFocusBlockId = null,
            isFocusScreenVisible = false,
            activeAmbientSound = null
        )
        showBanner("Completed \"${prompt.block.label}\"")
    }

    fun handleNotificationIntent(
        promptType: String?,
        blockId: String?,
        dateKey: String?,
        expandDecline: Boolean = false
    ) {
        if (promptType.isNullOrBlank() || blockId.isNullOrBlank()) return
        val dk = dateKey?.takeIf { it.isNotBlank() } ?: todayDateFlow.value.toString()
        viewModelScope.launch {
            val dayBlocks = repository.getScheduleBlocksForDatesOnce(listOf(dk))[dk].orEmpty()
            val target = dayBlocks.firstOrNull { it.id == blockId } ?: repository.getBlockOnce(blockId) ?: return@launch
            when (promptType) {
                ScheduleNotificationChannels.PROMPT_START -> {
                    val alts = ScheduleDecisionEngine.nextNonSleepAlternatives(dayBlocks, target, limit = 3)
                    decisionStateFlow.value = decisionStateFlow.value.copy(
                        activeStartPrompt = ActivityStartPromptState(
                            dateKey = dk,
                            block = target,
                            nextAlternatives = alts,
                            isDeclineExpanded = expandDecline
                        )
                    )
                }
                ScheduleNotificationChannels.PROMPT_FOCUS -> {
                    val started = if (target.effectiveStatus == BlockExecutionStatus.IN_PROGRESS) {
                        target
                    } else {
                        repository.startFocusSession(target.id, clockSnapshotFlow.value.epochMillis) ?: target
                    }
                    decisionStateFlow.value = decisionStateFlow.value.copy(
                        activeStartPrompt = null,
                        activeFocusBlockId = started.id,
                        isFocusScreenVisible = true
                    )
                }
                ScheduleNotificationChannels.PROMPT_END,
                ScheduleNotificationChannels.PROMPT_END_CONTINUE -> {
                    if (target.isCompleted || target.effectiveStatus != BlockExecutionStatus.IN_PROGRESS) {
                        return@launch
                    }
                    val nowMs = clockSnapshotFlow.value.epochMillis
                    val session = repository.getFocusSessionForBlockOnce(target.id)
                    val sessionMetrics = session
                        ?.takeIf { it.status != com.example.data.focus.FocusSessionStatus.NOT_STARTED }
                        ?.let {
                            com.example.data.focus.FocusSessionEngine.computeMetrics(
                                session = it,
                                nowWallMs = nowMs,
                                nowElapsedRealtimeMs = clockSnapshotFlow.value.elapsedRealtimeMs,
                                currentBootCount = repository.currentFocusBootCount()
                            )
                        }
                    val maxWarningSec = (ScheduleNotificationScheduler.END_AUTO_FINISH_TIMEOUT_MS / 1000L).toInt()
                    val isSessionPaused = session?.isPaused == true || target.isFocusPaused
                    val deadlineMs = if (isSessionPaused) {
                        null
                    } else {
                        sessionMetrics?.displayEndWallMs
                            ?: promptBridge.getActiveEndPromptDeadline(dk, target.id)
                            ?: (nowMs + ScheduleNotificationScheduler.END_AUTO_FINISH_TIMEOUT_MS)
                    }
                    val remMs = sessionMetrics?.remainingFocusMs?.coerceAtLeast(0L)
                        ?: deadlineMs?.let { (it - nowMs).coerceAtLeast(0L) }
                        ?: 0L
                    val remSec = ((remMs + 999L) / 1000L).toInt().coerceIn(0, maxWarningSec)
                    val existing = decisionStateFlow.value.activeEndPrompt
                    val preserveOpenChoices = existing?.block?.id == target.id
                    decisionStateFlow.value = decisionStateFlow.value.copy(
                        activeEndPrompt = ActivityEndPromptState(
                            dateKey = dk,
                            block = target,
                            isContinueExpanded = if (promptType == ScheduleNotificationChannels.PROMPT_END_CONTINUE) {
                                true
                            } else if (preserveOpenChoices) {
                                existing.isContinueExpanded
                            } else {
                                false
                            },
                            pendingExtensionMins = if (preserveOpenChoices) existing.pendingExtensionMins else null,
                            remainingTimeoutSeconds = remSec,
                            isPaused = isSessionPaused
                        ),
                        endPromptDeadlineEpochMillis = deadlineMs
                    )
                }
            }
        }
    }

    fun openAiDrawer() {
        aiStateFlow.value = aiStateFlow.value.copy(isOpen = true)
    }

    fun closeAiDrawer() {
        aiStateFlow.value = aiStateFlow.value.copy(isOpen = false)
    }

    fun sendAiPrompt(rawPrompt: String) {
        val prompt = rawPrompt.trim()
        if (prompt.isEmpty()) {
            openAiDrawer()
            return
        }
        val userMsg = ChatMessage(id = "u-${System.currentTimeMillis()}", isUser = true, text = prompt)
        val currentAi = aiStateFlow.value
        aiStateFlow.value = currentAi.copy(
            isOpen = true,
            isLoading = true,
            messages = currentAi.messages + userMsg
        )
        viewModelScope.launch {
            val state = uiState.value
            val replyText = aiRepository.reply(
                prompt = prompt,
                context = AiCoachContext(
                    metrics = state.metrics,
                    amBlocks = state.amBlocks,
                    pmBlocks = state.pmBlocks,
                    nowMins24 = state.nowMins24
                )
            )
            val botMsg = ChatMessage(
                id = "a-${System.currentTimeMillis()}",
                isUser = false,
                text = replyText,
                isPlaceholderNotice = !aiRepository.isLiveGeminiEnabled
            )
            val updated = aiStateFlow.value
            aiStateFlow.value = updated.copy(
                isLoading = false,
                messages = updated.messages + botMsg
            )
        }
    }

    fun clearBanner() {
        aiStateFlow.value = aiStateFlow.value.copy(
            statusBanner = null,
            canUndoBanner = false,
            undoDateKey = null,
            undoPeriod = null,
            undoPreviousBlocks = null,
            undoAllBlocks = null
        )
    }

    private fun showBanner(msg: String) {
        val token = System.nanoTime()
        aiStateFlow.value = aiStateFlow.value.copy(
            statusBanner = msg,
            canUndoBanner = false,
            undoDateKey = null,
            undoPeriod = null,
            undoPreviousBlocks = null,
            undoAllBlocks = null,
            bannerToken = token
        )
        viewModelScope.launch {
            delay(2200L)
            if (aiStateFlow.value.bannerToken == token) {
                aiStateFlow.value = aiStateFlow.value.copy(statusBanner = null)
            }
        }
    }

    private fun showUndoBanner(
        msg: String,
        dateKey: String,
        period: ClockPeriod,
        previousBlocks: List<ScheduleBlock>
    ) {
        val token = System.nanoTime()
        aiStateFlow.value = aiStateFlow.value.copy(
            statusBanner = msg,
            canUndoBanner = true,
            undoDateKey = dateKey,
            undoPeriod = period,
            undoPreviousBlocks = previousBlocks,
            undoAllBlocks = null,
            bannerToken = token
        )
        viewModelScope.launch {
            delay(6000L)
            if (aiStateFlow.value.bannerToken == token) {
                aiStateFlow.value = aiStateFlow.value.copy(
                    statusBanner = null,
                    canUndoBanner = false,
                    undoDateKey = null,
                    undoPeriod = null,
                    undoPreviousBlocks = null,
                    undoAllBlocks = null
                )
            }
        }
    }

    private fun showFullUndoBanner(
        msg: String,
        dateKey: String,
        previousAllBlocks: List<ScheduleBlock>
    ) {
        val token = System.nanoTime()
        aiStateFlow.value = aiStateFlow.value.copy(
            statusBanner = msg,
            canUndoBanner = true,
            undoDateKey = dateKey,
            undoPeriod = null,
            undoPreviousBlocks = null,
            undoAllBlocks = previousAllBlocks,
            bannerToken = token
        )
        viewModelScope.launch {
            delay(6000L)
            if (aiStateFlow.value.bannerToken == token) {
                aiStateFlow.value = aiStateFlow.value.copy(
                    statusBanner = null,
                    canUndoBanner = false,
                    undoDateKey = null,
                    undoPeriod = null,
                    undoPreviousBlocks = null,
                    undoAllBlocks = null
                )
            }
        }
    }

    companion object {
        fun factory(
            repository: WellnessRepository,
            aiRepository: AiCoachRepository,
            promptBridge: SchedulePromptBridge = NoOpSchedulePromptBridge,
            weatherRepository: com.example.data.weather.WeatherRepository? = null
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return WellnessViewModel(
                    repository = repository,
                    aiRepository = aiRepository,
                    promptBridge = promptBridge,
                    weatherRepository = weatherRepository
                ) as T
            }
        }
    }
}
