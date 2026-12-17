package com.example

import com.example.calendar.CalendarPathBuilder
import com.example.calendar.CalendarPathEntry
import com.example.calendar.CalendarSeason
import com.example.calendar.DateCompletionStatus
import com.example.calendar.DaySummary
import com.example.calendar.JalaliCalendar
import com.example.data.local.AuthSessionEntity
import com.example.data.local.DailyMetricsEntity
import com.example.data.local.DateCountSummaryTuple
import com.example.data.local.DayMetricsEntity
import com.example.data.local.GoalEntity
import com.example.data.local.LegacyMigrationStateEntity
import com.example.data.local.LocalAccountEntity
import com.example.data.local.ScheduleBlockEntity
import com.example.data.local.UpcomingActivityEntity
import com.example.data.local.WellnessDao
import com.example.data.model.BlockIcon
import com.example.data.model.DashboardTab
import com.example.data.repository.PlaceholderAiCoachRepository
import com.example.data.repository.WellnessRepository
import com.example.ui.viewmodel.WellnessViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class CalendarPathAndPersistenceTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun jalaliCalendar_exactConversionsAndLeapYears() {
        val today = LocalDate.of(2026, 12, 12)
        val jalaliToday = JalaliCalendar.gregorianToJalali(today)
        assertEquals(1405, jalaliToday.year)
        assertEquals(9, jalaliToday.month)
        assertEquals(21, jalaliToday.day)
        assertEquals(DayOfWeek.SATURDAY, jalaliToday.dayOfWeek())
        assertEquals("شنبه ۲۱ آذر ۱۴۰۵", jalaliToday.formatPersianHeader())
        assertEquals(CalendarSeason.AUTUMN, jalaliToday.season)

        // 1403 was a Jalali leap year (30 days in Esfand), 1404 & 1405 have 29 days
        assertTrue(JalaliCalendar.isJalaliLeapYear(1403))
        assertEquals(30, JalaliCalendar.monthLength(1403, 12))
        assertFalse(JalaliCalendar.isJalaliLeapYear(1405))
        assertEquals(29, JalaliCalendar.monthLength(1405, 12))

        // Next Persian New Year (1 Farvardin 1406) = 2027-03-21
        val nextNowruz = JalaliCalendar.nextPersianNewYearAfter(today)
        assertEquals(LocalDate.of(2027, 3, 21), nextNowruz)
        val roundTrip = JalaliCalendar.gregorianToJalali(nextNowruz)
        assertEquals(1406, roundTrip.year)
        assertEquals(1, roundTrip.month)
        assertEquals(1, roundTrip.day)
        assertEquals(CalendarSeason.SPRING, roundTrip.season)

        // Month boundary navigation across Persian New Year
        val (ny, nm) = JalaliCalendar.addJalaliMonths(1405, 12, 1)
        assertEquals(1406, ny)
        assertEquals(1, nm)
    }

    @Test
    fun calendarPath_progressiveLazyLoadingAndNewYearBoundary() = runTest {
        val dao = InMemoryWellnessDao()
        val today = LocalDate.of(2026, 12, 12)
        val repo = WellnessRepository(dao, todayKey = today.toString())
        val vm = WellnessViewModel(repo, PlaceholderAiCoachRepository(), initialToday = today, enableClockTicker = false)

        val collector = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        // Launches directly on Monthly Calendar Path (HOME tab, Daily Planner closed)
        val initial = vm.uiState.value
        assertEquals(DashboardTab.HOME, initial.currentTab)
        assertFalse(initial.isDailyPlannerOpen)
        assertEquals(4, initial.loadedDatesCount)
        val initialDayNodes = initial.calendarPathEntries.filterIsInstance<CalendarPathEntry.DayNodeItem>()
        assertEquals(4, initialDayNodes.size)
        assertTrue(initialDayNodes.any { it.isToday && it.dateKey == "2026-12-12" })

        // Load +6 forward days cleanly without duplicates
        vm.loadMoreForwardDays()
        advanceUntilIdle()
        assertEquals(10, vm.uiState.value.loadedDatesCount)

        // Scroll forward until 1 Farvardin 1406 (2027-03-21): stops cleanly with continuation footer
        repeat(25) { vm.loadMoreForwardDays() }
        advanceUntilIdle()
        val atBoundary = vm.uiState.value
        assertTrue(atBoundary.hasReachedNewYearBoundary)
        val nodesBeforeContinue = atBoundary.calendarPathEntries.filterIsInstance<CalendarPathEntry.DayNodeItem>()
        assertEquals(LocalDate.of(2027, 3, 21), nodesBeforeContinue.last().localDate)
        assertEquals(nodesBeforeContinue.size, nodesBeforeContinue.map { it.dateKey }.distinct().size)
        assertTrue(atBoundary.calendarPathEntries.any { it is CalendarPathEntry.NewYearContinuationFooter })

        // Continue beyond 1 Farvardin loads +6 days into 1406
        val countAtBoundary = atBoundary.loadedDatesCount
        vm.continueBeyondNewYear()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.hasReachedNewYearBoundary)
        assertEquals(countAtBoundary + 6, vm.uiState.value.loadedDatesCount)

        collector.cancel()
    }

    @Test
    fun repositoryAndViewModel_strictDateSeparationForDailyPlanning() = runTest {
        val dao = InMemoryWellnessDao()
        val dec12 = LocalDate.of(2026, 12, 12)
        val dec13 = LocalDate.of(2026, 12, 13)
        val dec14 = LocalDate.of(2026, 12, 14)

        val repo = WellnessRepository(dao, todayKey = dec12.toString())
        val vm = WellnessViewModel(repo, PlaceholderAiCoachRepository(), initialToday = dec12, enableClockTicker = false)
        val collector = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        // Dec 12 gets initial seeded tasks; Dec 13 and Dec 14 must remain empty (never copied)
        vm.openDailyPlanner(dec12)
        advanceUntilIdle()
        val dec12InitialCount = vm.uiState.value.upcomingActivities.size
        assertTrue(dec12InitialCount > 0)

        vm.openDailyPlanner(dec13)
        advanceUntilIdle()
        assertEquals("2026-12-13", vm.uiState.value.selectedDateKey)
        assertTrue(vm.uiState.value.upcomingActivities.isEmpty())
        assertTrue(vm.uiState.value.amBlocks.isEmpty())
        assertTrue(vm.uiState.value.pmBlocks.isEmpty())

        // Add activity only to Dec 13
        vm.addCustomActivity("Study Kotlin", "14:00", "15:30", 0xFF8ABCE2, BlockIcon.CODE)
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.upcomingActivities.size)
        assertEquals(1, vm.uiState.value.pmBlocks.size)

        // Dec 14 remains empty
        vm.openDailyPlanner(dec14)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.upcomingActivities.isEmpty())
        assertTrue(vm.uiState.value.pmBlocks.isEmpty())

        // Editing an activity on Dec 13 updates only Dec 13 without affecting Dec 12 or Dec 14
        vm.openDailyPlanner(dec13)
        advanceUntilIdle()
        val act13 = vm.uiState.value.upcomingActivities.first()
        vm.updateUpcomingActivity(act13, "Deep Architecture", "14:30", "16:00", 0xFFE5BC63, BlockIcon.BOOK)
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.upcomingActivities.size)
        assertTrue(vm.uiState.value.upcomingActivities.first().title.startsWith("Deep Architecture"))

        // Returning to Dec 12 preserves Dec 12 data untouched
        vm.openDailyPlanner(dec12)
        advanceUntilIdle()
        assertEquals(dec12InitialCount, vm.uiState.value.upcomingActivities.size)
        assertFalse(vm.uiState.value.upcomingActivities.any { it.title.contains("Architecture") })

        // Back to Calendar preserves month & updates summary badges accurately
        vm.backToCalendar()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isDailyPlannerOpen)
        val entries = vm.uiState.value.calendarPathEntries.filterIsInstance<CalendarPathEntry.DayNodeItem>()
        val dec13Node = entries.first { it.dateKey == "2026-12-13" }
        assertEquals(DateCompletionStatus.PLANNED_FUTURE, dec13Node.status)
        assertEquals(1, dec13Node.summary.totalActivities)

        collector.cancel()
    }

    @Test
    fun calendarStatusAndWeeklyMilestone_futureNeverCompletedAndNoFreeTimeMilestones() {
        val today = LocalDate.of(2026, 12, 12)
        val tomorrow = today.plusDays(1)
        val yesterday = today.minusDays(1)

        // Future planned date with all tasks toggled cannot be marked COMPLETED
        val futureSummary = DaySummary(
            dateKey = tomorrow.toString(),
            totalActivities = 2,
            completedActivities = 2
        )
        assertEquals(DateCompletionStatus.PLANNED_FUTURE, futureSummary.computeStatus(tomorrow, today))

        // Past empty date with no tasks stays EMPTY (not COMPLETED)
        val emptyPast = DaySummary(dateKey = yesterday.toString())
        assertEquals(DateCompletionStatus.EMPTY, emptyPast.computeStatus(yesterday, today))

        // Week with only elapsed dates and zero completed tasks must NOT unlock milestone
        val weekDates = listOf(
            LocalDate.of(2026, 12, 6),
            LocalDate.of(2026, 12, 7),
            LocalDate.of(2026, 12, 8),
            LocalDate.of(2026, 12, 9),
            LocalDate.of(2026, 12, 10)
        )
        val entriesNoWork = CalendarPathBuilder.buildPathEntries(
            loadedDates = weekDates,
            today = today,
            summaries = emptyMap(),
            hasReachedNewYearBoundary = false,
            nextJalaliYear = 1406
        )
        val weekSummaryNoWork = entriesNoWork.filterIsInstance<CalendarPathEntry.DayNodeItem>().first().weekProgress!!
        assertFalse(weekSummaryNoWork.milestoneUnlocked)
        assertEquals(0, weekSummaryNoWork.completedDays)

        // Completing 3 real days unlocks the weekly milestone
        val doneSummaries = weekDates.take(3).associate { d ->
            d.toString() to DaySummary(d.toString(), totalActivities = 1, completedActivities = 1)
        }
        val entriesCompleted = CalendarPathBuilder.buildPathEntries(
            loadedDates = weekDates,
            today = today,
            summaries = doneSummaries,
            hasReachedNewYearBoundary = false,
            nextJalaliYear = 1406
        )
        val weekSummaryCompleted = entriesCompleted.filterIsInstance<CalendarPathEntry.DayNodeItem>().first().weekProgress!!
        assertTrue(weekSummaryCompleted.milestoneUnlocked)
        assertEquals(3, weekSummaryCompleted.completedDays)
    }

    @Test
    fun repository_rangeSummaryBatchQueryAggregatesCorrectly() = runTest {
        val dao = InMemoryWellnessDao()
        val repo = WellnessRepository(dao, todayKey = "2026-12-12")
        repo.addCustomActivity("2026-12-12", "Task A", "09:00", "10:00", 0xFFE5BC63, BlockIcon.CODE)
        repo.addCustomActivity("2026-12-13", "Task B", "11:00", "12:00", 0xFF8ABCE2, BlockIcon.BOOK)

        val act12 = repo.upcomingActivitiesForDateFlow("2026-12-12").first().first()
        repo.toggleActivityCompleted("2026-12-12", act12)

        val rangeMap = repo.observeDaySummariesInRange("2026-12-10", "2026-12-15").first()
        assertEquals(1, rangeMap["2026-12-12"]?.completedActivities)
        assertEquals(1, rangeMap["2026-12-12"]?.totalActivities)
        assertEquals(0, rangeMap["2026-12-13"]?.completedActivities)
        assertEquals(1, rangeMap["2026-12-13"]?.totalActivities)
        assertEquals(null, rangeMap["2026-12-14"])
    }
}

private class InMemoryWellnessDao : WellnessDao {
    private val metricsFlow = MutableStateFlow<Map<String, DailyMetricsEntity>>(emptyMap())
    private val dayMetricsFlow = MutableStateFlow<Map<Pair<String, String>, DayMetricsEntity>>(emptyMap())
    private val blocksFlow = MutableStateFlow<List<ScheduleBlockEntity>>(emptyList())
    private val activitiesFlow = MutableStateFlow<List<UpcomingActivityEntity>>(emptyList())
    private val goalsFlow = MutableStateFlow<List<GoalEntity>>(emptyList())
    private val legacyMigrationFlow = MutableStateFlow<LegacyMigrationStateEntity?>(null)
    private val accountsFlow = MutableStateFlow<Map<String, LocalAccountEntity>>(emptyMap())
    private val sessionFlow = MutableStateFlow<AuthSessionEntity?>(null)

    override fun observeMetrics(ownerKey: String): Flow<DailyMetricsEntity?> = metricsFlow.map { it[ownerKey] }
    override suspend fun getMetricsOnce(ownerKey: String): DailyMetricsEntity? = metricsFlow.value[ownerKey]
    override suspend fun upsertMetrics(entity: DailyMetricsEntity) {
        metricsFlow.value = metricsFlow.value + (entity.ownerKey to entity)
    }

    override fun observeDayMetrics(ownerKey: String, dateKey: String): Flow<DayMetricsEntity?> =
        dayMetricsFlow.map { it[ownerKey to dateKey] }

    override suspend fun getDayMetricsOnce(ownerKey: String, dateKey: String): DayMetricsEntity? =
        dayMetricsFlow.value[ownerKey to dateKey]

    override suspend fun getAllDayMetricsOnce(ownerKey: String): List<DayMetricsEntity> =
        dayMetricsFlow.value.values.filter { it.ownerKey == ownerKey }.sortedBy { it.dateKey }

    override suspend fun upsertDayMetrics(entity: DayMetricsEntity) {
        dayMetricsFlow.value = dayMetricsFlow.value + ((entity.ownerKey to entity.dateKey) to entity)
    }

    override suspend fun upsertDayMetricsList(entities: List<DayMetricsEntity>) {
        val next = dayMetricsFlow.value.toMutableMap()
        entities.forEach { next[it.ownerKey to it.dateKey] = it }
        dayMetricsFlow.value = next
    }

    override suspend fun deleteDayMetricsByDateKeys(ownerKey: String, dateKeys: List<String>) {
        val set = dateKeys.toSet()
        dayMetricsFlow.value = dayMetricsFlow.value.filterKeys { !(it.first == ownerKey && it.second in set) }
    }

    override fun observeScheduleBlocksForDate(ownerKey: String, dateKey: String): Flow<List<ScheduleBlockEntity>> =
        blocksFlow.map { list ->
            list.filter { it.ownerKey == ownerKey && it.dateKey == dateKey }
                .sortedWith(compareBy({ it.sortOrder }, { it.startTime }))
        }

    override suspend fun getBlocksForDateOnce(ownerKey: String, dateKey: String): List<ScheduleBlockEntity> =
        blocksFlow.value.filter { it.ownerKey == ownerKey && it.dateKey == dateKey }
            .sortedWith(compareBy({ it.sortOrder }, { it.startTime }))

    override suspend fun getBlockById(ownerKey: String, id: String): ScheduleBlockEntity? =
        blocksFlow.value.firstOrNull { it.ownerKey == ownerKey && it.id == id }

    override suspend fun countAllScheduleBlocks(ownerKey: String): Int =
        blocksFlow.value.count { it.ownerKey == ownerKey }

    override suspend fun countScheduleBlocksForDate(ownerKey: String, dateKey: String): Int =
        blocksFlow.value.count { it.ownerKey == ownerKey && it.dateKey == dateKey }

    override suspend fun insertScheduleBlocks(blocks: List<ScheduleBlockEntity>) {
        val byKey = blocksFlow.value.associateBy { it.ownerKey to it.id }.toMutableMap()
        blocks.forEach { byKey[it.ownerKey to it.id] = it }
        blocksFlow.value = byKey.values.toList()
    }

    override fun observeAllScheduleBlocks(ownerKey: String): Flow<List<ScheduleBlockEntity>> =
        blocksFlow.map { list ->
            list.filter { it.ownerKey == ownerKey }
                .sortedWith(compareBy({ it.dateKey }, { it.sortOrder }, { it.startTime }))
        }

    override suspend fun getAllScheduleBlocksOnce(ownerKey: String): List<ScheduleBlockEntity> =
        blocksFlow.value.filter { it.ownerKey == ownerKey }
            .sortedWith(compareBy({ it.dateKey }, { it.sortOrder }, { it.startTime }))

    override suspend fun getScheduleBlocksForDatesOnce(ownerKey: String, dateKeys: List<String>): List<ScheduleBlockEntity> {
        val keySet = dateKeys.toSet()
        return blocksFlow.value.filter { it.ownerKey == ownerKey && it.dateKey in keySet }
            .sortedWith(compareBy({ it.dateKey }, { it.sortOrder }, { it.startTime }))
    }

    override suspend fun deleteBlocksByDateAndPeriod(ownerKey: String, dateKey: String, periodName: String) {
        blocksFlow.value = blocksFlow.value.filterNot {
            it.ownerKey == ownerKey && it.dateKey == dateKey && it.periodName == periodName
        }
    }

    override suspend fun deleteBlocksByDateAndIdOrPrefix(ownerKey: String, dateKey: String, id: String, prefix: String) {
        val rawPrefix = prefix.removeSuffix("%")
        blocksFlow.value = blocksFlow.value.filterNot {
            it.ownerKey == ownerKey && it.dateKey == dateKey && (it.id == id || it.id.startsWith(rawPrefix))
        }
    }

    override suspend fun deleteScheduleBlocksByIds(ownerKey: String, ids: List<String>) {
        val set = ids.toSet()
        blocksFlow.value = blocksFlow.value.filterNot { it.ownerKey == ownerKey && it.id in set }
    }

    override fun observeUpcomingActivitiesForDate(ownerKey: String, dateKey: String): Flow<List<UpcomingActivityEntity>> =
        activitiesFlow.map { list ->
            list.filter { it.ownerKey == ownerKey && it.dateKey == dateKey }.sortedBy { it.sortOrder }
        }

    override fun observeAllUpcomingActivities(ownerKey: String): Flow<List<UpcomingActivityEntity>> =
        activitiesFlow.map { list ->
            list.filter { it.ownerKey == ownerKey }.sortedWith(compareBy({ it.dateKey }, { it.sortOrder }))
        }

    override suspend fun getAllUpcomingActivitiesOnce(ownerKey: String): List<UpcomingActivityEntity> =
        activitiesFlow.value.filter { it.ownerKey == ownerKey }.sortedWith(compareBy({ it.dateKey }, { it.sortOrder }))

    override suspend fun getUpcomingActivitiesForDateOnce(ownerKey: String, dateKey: String): List<UpcomingActivityEntity> =
        activitiesFlow.value.filter { it.ownerKey == ownerKey && it.dateKey == dateKey }.sortedBy { it.sortOrder }

    override suspend fun getUpcomingActivityById(ownerKey: String, id: String): UpcomingActivityEntity? =
        activitiesFlow.value.firstOrNull { it.ownerKey == ownerKey && it.id == id }

    override suspend fun countAllUpcomingActivities(ownerKey: String): Int =
        activitiesFlow.value.count { it.ownerKey == ownerKey }

    override suspend fun countUpcomingActivitiesForDate(ownerKey: String, dateKey: String): Int =
        activitiesFlow.value.count { it.ownerKey == ownerKey && it.dateKey == dateKey }

    override suspend fun insertUpcomingActivities(activities: List<UpcomingActivityEntity>) {
        val byKey = activitiesFlow.value.associateBy { it.ownerKey to it.id }.toMutableMap()
        activities.forEach { byKey[it.ownerKey to it.id] = it }
        activitiesFlow.value = byKey.values.toList()
    }

    override suspend fun upsertUpcomingActivity(activity: UpcomingActivityEntity) {
        val byKey = activitiesFlow.value.associateBy { it.ownerKey to it.id }.toMutableMap()
        byKey[activity.ownerKey to activity.id] = activity
        activitiesFlow.value = byKey.values.toList()
    }

    override suspend fun deleteUpcomingActivity(ownerKey: String, id: String) {
        activitiesFlow.value = activitiesFlow.value.filterNot { it.ownerKey == ownerKey && it.id == id }
    }

    override suspend fun deleteUpcomingActivitiesByIds(ownerKey: String, ids: List<String>) {
        val set = ids.toSet()
        activitiesFlow.value = activitiesFlow.value.filterNot { it.ownerKey == ownerKey && it.id in set }
    }

    override fun observeActivitySummariesInRange(
        ownerKey: String,
        startDateKey: String,
        endDateKey: String
    ): Flow<List<DateCountSummaryTuple>> = activitiesFlow.map { list ->
        list.filter { it.ownerKey == ownerKey && it.dateKey >= startDateKey && it.dateKey <= endDateKey }
            .groupBy { it.dateKey }
            .map { (dk, items) ->
                DateCountSummaryTuple(dk, items.size, items.count { it.isCompleted })
            }
    }

    override fun observeBlockSummariesInRange(
        ownerKey: String,
        startDateKey: String,
        endDateKey: String
    ): Flow<List<DateCountSummaryTuple>> = blocksFlow.map { list ->
        list.filter { it.ownerKey == ownerKey && it.dateKey >= startDateKey && it.dateKey <= endDateKey }
            .groupBy { it.dateKey }
            .map { (dk, items) ->
                DateCountSummaryTuple(dk, items.size, items.count { it.isCompleted })
            }
    }

    override fun observeGoals(ownerKey: String): Flow<List<GoalEntity>> =
        goalsFlow.map { list -> list.filter { it.ownerKey == ownerKey }.sortedBy { it.sortOrder } }

    override suspend fun getAllGoalsOnce(ownerKey: String): List<GoalEntity> =
        goalsFlow.value.filter { it.ownerKey == ownerKey }.sortedBy { it.sortOrder }

    override suspend fun countGoals(ownerKey: String): Int =
        goalsFlow.value.count { it.ownerKey == ownerKey }

    override suspend fun insertGoals(goals: List<GoalEntity>) {
        val byKey = goalsFlow.value.associateBy { it.ownerKey to it.id }.toMutableMap()
        goals.forEach { byKey[it.ownerKey to it.id] = it }
        goalsFlow.value = byKey.values.toList()
    }

    override suspend fun upsertGoal(goal: GoalEntity) {
        val byKey = goalsFlow.value.associateBy { it.ownerKey to it.id }.toMutableMap()
        byKey[goal.ownerKey to goal.id] = goal
        goalsFlow.value = byKey.values.toList()
    }

    override suspend fun deleteGoalsByIds(ownerKey: String, ids: List<String>) {
        val set = ids.toSet()
        goalsFlow.value = goalsFlow.value.filterNot { it.ownerKey == ownerKey && it.id in set }
    }

    override fun observeLegacyMigrationState(): Flow<LegacyMigrationStateEntity?> = legacyMigrationFlow
    override suspend fun getLegacyMigrationStateOnce(): LegacyMigrationStateEntity? = legacyMigrationFlow.value
    override suspend fun upsertLegacyMigrationState(state: LegacyMigrationStateEntity) {
        legacyMigrationFlow.value = state
    }

    override suspend fun getLocalAccountById(id: String): LocalAccountEntity? = accountsFlow.value[id]
    override fun observeLocalAccountById(id: String): Flow<LocalAccountEntity?> =
        accountsFlow.map { it[id] }

    override suspend fun getLocalAccountByUsername(usernameLower: String): LocalAccountEntity? =
        accountsFlow.value.values.firstOrNull { it.usernameLower == usernameLower }

    override suspend fun getLocalAccountByGoogleUid(googleUid: String): LocalAccountEntity? =
        accountsFlow.value.values.firstOrNull { it.linkedGoogleUid == googleUid }

    override fun observeLocalAccountByGoogleUid(googleUid: String): Flow<LocalAccountEntity?> =
        accountsFlow.map { map -> map.values.firstOrNull { it.linkedGoogleUid == googleUid } }

    override suspend fun upsertLocalAccount(account: LocalAccountEntity) {
        accountsFlow.value = accountsFlow.value + (account.id to account)
    }

    override fun observeAuthSession(): Flow<AuthSessionEntity?> = sessionFlow
    override suspend fun getAuthSessionOnce(): AuthSessionEntity? = sessionFlow.value
    override suspend fun upsertAuthSession(session: AuthSessionEntity) {
        sessionFlow.value = session
    }
}
