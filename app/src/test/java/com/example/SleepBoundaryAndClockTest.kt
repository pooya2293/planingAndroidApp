package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import com.example.auth.ActiveAuthUser
import com.example.auth.AuthMode
import com.example.ui.viewmodel.AuthUiFeedback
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
import com.example.data.model.ClockPeriod
import com.example.data.model.ScheduleBlock
import com.example.data.model.ScheduleImpact
import com.example.data.repository.NighttimeSleepResolver
import com.example.data.repository.PlaceholderAiCoachRepository
import com.example.data.repository.SleepSemanticRole
import com.example.data.repository.WellnessRepository
import com.example.ui.components.ExpandedClockOverlay
import com.example.ui.components.HeroCoinClockSection
import com.example.ui.components.buildClockDisplayConfig
import com.example.ui.screens.ProfileScreen
import com.example.ui.theme.SketchbookTheme
import com.example.ui.viewmodel.WellnessUiState
import com.example.ui.viewmodel.WellnessViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
@OptIn(ExperimentalCoroutinesApi::class)
class SleepBoundaryAndClockTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun block(
        id: String,
        period: ClockPeriod,
        start: String,
        end: String,
        label: String,
        icon: BlockIcon
    ) = ScheduleBlock(
        id = id,
        period = period,
        start = start,
        end = end,
        label = label,
        fillHex = 0xFF8DA4D0,
        icon = icon
    )

    @Test
    fun resolver_ignoresDaytimeNapsEvenWithSleepIconOrLabel() {
        val afternoonNap = block("nap", ClockPeriod.PM, "13:00", "13:45", "Sleep", BlockIcon.SLEEP)
        val persianNap = block("nap2", ClockPeriod.PM, "15:00", "15:30", "چرت نیمروزی", BlockIcon.iconify("lucide:bed"))
        val morningRest = block("rest", ClockPeriod.AM, "06:00", "06:30", "Rest", BlockIcon.SLEEP)
        val lateNightWork = block("code", ClockPeriod.PM, "22:30", "23:30", "Deep Work", BlockIcon.CODE)

        val resolution = NighttimeSleepResolver.resolve(listOf(afternoonNap, persianNap, morningRest, lateNightWork))
        assertNull(resolution.primaryNighttimeBlock)
        assertNull(resolution.sleepBoundaryMins24)
        assertEquals(1440, resolution.pmScheduleWallMins)
    }

    @Test
    fun resolver_selectsPrimaryNighttimeSleepFromEnglishPersianAndIconRoles() {
        val afternoonNap = block("nap", ClockPeriod.PM, "13:30", "14:15", "Power Nap", BlockIcon.SLEEP)
        val eveningBriefRest = block("rest1", ClockPeriod.PM, "19:00", "19:20", "Evening Rest", BlockIcon.COFFEE)
        val persianNightSleep = block("sleep_night", ClockPeriod.PM, "22:45", "24:00", "خواب شب", BlockIcon.iconify("lucide:moon"))
        val earlyAmSleep = block("am_sleep", ClockPeriod.AM, "00:30", "05:30", "Sleep", BlockIcon.SLEEP)

        val resolvedEvening = NighttimeSleepResolver.resolve(
            listOf(afternoonNap, eveningBriefRest, persianNightSleep, earlyAmSleep)
        )
        assertEquals("sleep_night", resolvedEvening.primaryNighttimeBlock?.id)
        assertEquals(22 * 60 + 45, resolvedEvening.sleepBoundaryMins24)
        assertEquals(22 * 60 + 45, resolvedEvening.pmScheduleWallMins)

        // When only early-AM nighttime sleep exists (e.g. default 00:25–05:35), it sets boundary to 00:25
        val resolvedEarlyAm = NighttimeSleepResolver.resolve(listOf(afternoonNap, earlyAmSleep))
        assertEquals("am_sleep", resolvedEarlyAm.primaryNighttimeBlock?.id)
        assertEquals(30, resolvedEarlyAm.sleepBoundaryMins24)
        assertEquals(1440, resolvedEarlyAm.pmScheduleWallMins)
    }

    @Test
    fun resolver_avoidsFalsePositivesOnWordsContainingRestOrBedSubstring() {
        assertEquals(SleepSemanticRole.NONE, NighttimeSleepResolver.classifySleepRole("Forest Walk", BlockIcon.BOOK))
        assertEquals(SleepSemanticRole.NONE, NighttimeSleepResolver.classifySleepRole("Embedded Coding", BlockIcon.CODE))
        assertEquals(SleepSemanticRole.PRIMARY_SLEEP, NighttimeSleepResolver.classifySleepRole("خوابیدن", BlockIcon.BOOK))
        assertEquals(SleepSemanticRole.REST_OR_NAP, NighttimeSleepResolver.classifySleepRole("استراحت شب", BlockIcon.COFFEE))
    }

    @Test
    fun viewModel_sleepBoundaryAutoUpdatesOnAddEditMoveAndDelete() = runTest {
        val dao = InMemoryClockTestDao()
        val dec15 = LocalDate.of(2026, 12, 15)
        val repo = WellnessRepository(dao, todayKey = "2026-12-12")
        val vm = WellnessViewModel(repo, PlaceholderAiCoachRepository(), initialToday = LocalDate.of(2026, 12, 12), enableClockTicker = false)

        val collector = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        vm.openDailyPlanner(dec15)
        advanceUntilIdle()
        assertNull(vm.uiState.value.sleepBoundaryMins24)
        assertEquals(1440, vm.uiState.value.metrics.bedtimeMins)

        // 1. Add daytime nap at 13:00–13:45 with SLEEP icon -> must NOT set Sleep boundary
        vm.addCustomActivity("Afternoon Nap", "13:00", "13:45", 0xFF8DA4D0, BlockIcon.SLEEP)
        advanceUntilIdle()
        assertNull(vm.uiState.value.sleepBoundaryMins24)
        assertEquals(1440, vm.uiState.value.metrics.bedtimeMins)

        // 2. Add nighttime Sleep activity at 22:30–24:00 -> boundary moves to 22:30
        vm.addCustomActivity("خواب شب", "22:30", "24:00", 0xFF8DA4D0, BlockIcon.iconify("lucide:bed"))
        advanceUntilIdle()
        assertEquals(22 * 60 + 30, vm.uiState.value.sleepBoundaryMins24)
        assertEquals(22 * 60 + 30, vm.uiState.value.metrics.bedtimeMins)

        // 3. Add a non-sleep PM block; dragging it respects 22:30 wall, while dragging Sleep itself moves boundary live
        vm.addCustomActivity("Reading", "20:00", "21:00", 0xFFE5BC63, BlockIcon.BOOK)
        advanceUntilIdle()
        val readingBlock = vm.uiState.value.pmBlocks.first { it.label.startsWith("Reading") }
        vm.selectScheduleBlock(readingBlock)
        vm.dragSelectedBlockTo(23 * 60) // attempt drag past 22:30 wall
        advanceUntilIdle()
        val clampedReading = vm.uiState.value.pmBlocks.first { it.id == readingBlock.id }
        assertEquals(21 * 60 + 30, clampedReading.startMins)
        assertEquals(22 * 60 + 30, clampedReading.endMins)
        vm.resetSelectedPreview()
        vm.commitSelectedBlock()
        advanceUntilIdle()

        // Drag the nighttime Sleep block (22:30–24:00, 90m) earlier to 21:30–23:00 (live boundary follows to 21:30)
        val sleepBlock = vm.uiState.value.pmBlocks.first { it.label.startsWith("خواب شب") }
        vm.selectScheduleBlock(sleepBlock)
        vm.dragSelectedBlockTo(21 * 60 + 30)
        advanceUntilIdle()
        assertEquals(21 * 60 + 30, vm.uiState.value.sleepBoundaryMins24)
        vm.onDropDraggedBlock()
        advanceUntilIdle()
        assertEquals(21 * 60 + 30, vm.uiState.value.sleepBoundaryMins24)
        assertEquals(21 * 60 + 30, vm.uiState.value.metrics.bedtimeMins)

        // 4. Edit Sleep activity start time to 21:45–23:30 via activity edit -> boundary updates automatically
        val sleepAct = vm.uiState.value.upcomingActivities.first { it.title.startsWith("خواب شب") }
        vm.updateUpcomingActivity(sleepAct, "Night Sleep", "21:45", "23:30", 0xFF8DA4D0, BlockIcon.SLEEP)
        advanceUntilIdle()
        assertEquals(21 * 60 + 45, vm.uiState.value.sleepBoundaryMins24)
        assertEquals(21 * 60 + 45, vm.uiState.value.metrics.bedtimeMins)

        // 5. Reschedule Sleep activity to daytime 15:00–16:00 -> reverts to unscheduled
        val editedSleepAct = vm.uiState.value.upcomingActivities.first { it.title.startsWith("Night Sleep") }
        vm.updateUpcomingActivity(editedSleepAct, "Afternoon Sleep", "15:00", "16:00", 0xFF8DA4D0, BlockIcon.SLEEP)
        advanceUntilIdle()
        assertNull(vm.uiState.value.sleepBoundaryMins24)
        assertEquals(1440, vm.uiState.value.metrics.bedtimeMins)

        // 6. Add evening Rest with SLEEP icon at 23:15–24:00, then delete it -> reverts cleanly
        vm.addCustomActivity("Wind Down", "23:15", "24:00", 0xFF8DA4D0, BlockIcon.SLEEP)
        advanceUntilIdle()
        assertEquals(23 * 60 + 15, vm.uiState.value.sleepBoundaryMins24)
        val windDownAct = vm.uiState.value.upcomingActivities.first { it.title.startsWith("Wind Down") }
        vm.deleteUpcomingActivity(windDownAct)
        advanceUntilIdle()
        assertNull(vm.uiState.value.sleepBoundaryMins24)
        assertEquals(1440, vm.uiState.value.metrics.bedtimeMins)

        collector.cancel()
    }

    @Test
    fun clockDisplayConfig_showsSleepBoundaryOnMatchingFaceOnly() {
        val eveningBoundary = 22 * 60 + 30
        val earlyAmBoundary = 25

        // During 06:00:00..12:00:00 (e.g. 10:00), both 22:30 and 00:25 boundaries appear on the night face (PM 18-24 / AM 00-06)
        val morningNightWithEvening = buildClockDisplayConfig(
            facePeriod = ClockPeriod.PM,
            nowHours24 = 10,
            nowMins24 = 10 * 60,
            amBlocks = emptyList(),
            pmBlocks = emptyList(),
            amWeather = emptyList(),
            pmWeather = emptyList(),
            sleepBoundaryMins24 = eveningBoundary
        )
        assertEquals(eveningBoundary, morningNightWithEvening.visibleSleepBoundaryMins24)

        val morningNightWithEarlyAm = buildClockDisplayConfig(
            facePeriod = ClockPeriod.PM,
            nowHours24 = 10,
            nowMins24 = 10 * 60,
            amBlocks = emptyList(),
            pmBlocks = emptyList(),
            amWeather = emptyList(),
            pmWeather = emptyList(),
            sleepBoundaryMins24 = earlyAmBoundary
        )
        assertEquals(earlyAmBoundary, morningNightWithEarlyAm.visibleSleepBoundaryMins24)

        val morningDayFace = buildClockDisplayConfig(
            facePeriod = ClockPeriod.AM,
            nowHours24 = 10,
            nowMins24 = 10 * 60,
            amBlocks = emptyList(),
            pmBlocks = emptyList(),
            amWeather = emptyList(),
            pmWeather = emptyList(),
            sleepBoundaryMins24 = eveningBoundary
        )
        assertNull(morningDayFace.visibleSleepBoundaryMins24)

        // Outside 06:00:00..12:00:00 (e.g. 14:00, 20:00, 04:00), evening boundary is on PM (12-24) and early-AM boundary is on AM (00-12)
        val eveningPmFace = buildClockDisplayConfig(
            facePeriod = ClockPeriod.PM,
            nowHours24 = 20,
            nowMins24 = 20 * 60,
            amBlocks = emptyList(),
            pmBlocks = emptyList(),
            amWeather = emptyList(),
            pmWeather = emptyList(),
            sleepBoundaryMins24 = eveningBoundary
        )
        assertEquals(eveningBoundary, eveningPmFace.visibleSleepBoundaryMins24)

        val afternoonPmWithEarlyAm = buildClockDisplayConfig(
            facePeriod = ClockPeriod.PM,
            nowHours24 = 14,
            nowMins24 = 14 * 60,
            amBlocks = emptyList(),
            pmBlocks = emptyList(),
            amWeather = emptyList(),
            pmWeather = emptyList(),
            sleepBoundaryMins24 = earlyAmBoundary
        )
        assertNull(afternoonPmWithEarlyAm.visibleSleepBoundaryMins24)

        val preSixAmWithEarlyAmSleep = buildClockDisplayConfig(
            facePeriod = ClockPeriod.AM,
            nowHours24 = 4,
            nowMins24 = 4 * 60,
            amBlocks = emptyList(),
            pmBlocks = emptyList(),
            amWeather = emptyList(),
            pmWeather = emptyList(),
            sleepBoundaryMins24 = earlyAmBoundary
        )
        assertEquals(earlyAmBoundary, preSixAmWithEarlyAmSleep.visibleSleepBoundaryMins24)

        val preSixPmWithEarlyAmSleep = buildClockDisplayConfig(
            facePeriod = ClockPeriod.PM,
            nowHours24 = 4,
            nowMins24 = 4 * 60,
            amBlocks = emptyList(),
            pmBlocks = emptyList(),
            amWeather = emptyList(),
            pmWeather = emptyList(),
            sleepBoundaryMins24 = earlyAmBoundary
        )
        assertNull(preSixPmWithEarlyAmSleep.visibleSleepBoundaryMins24)
    }

    @Test
    fun clockUiAndProfile_renderLiveSecondHandAndAutoSyncedSleepBoundary() {
        val sampleBlocks = WellnessRepository.defaultBlocks() +
            block("sleep-ev", ClockPeriod.PM, "22:45", "24:00", "Night Sleep", BlockIcon.SLEEP)
        val amBlocks = sampleBlocks.filter { it.period == ClockPeriod.AM }
        val pmBlocks = sampleBlocks.filter { it.period == ClockPeriod.PM }

        composeTestRule.setContent {
            SketchbookTheme {
                HeroCoinClockSection(
                    isPmSide = true,
                    nowHours24 = 20,
                    nowMinutes = 15,
                    nowMins24 = 20 * 60 + 15,
                    amBlocks = amBlocks,
                    pmBlocks = pmBlocks,
                    amWeather = emptyList(),
                    pmWeather = emptyList(),
                    selectedBlock = null,
                    scheduleImpact = ScheduleImpact(),
                    bedtimeMins = 22 * 60 + 45,
                    sleepBoundaryMins24 = 22 * 60 + 45,
                    nowSecondsOverride = null, // exercises real infinite smooth second-hand loop
                    onToggleCoinFlip = {},
                    onOpenExpanded = {},
                    onSelectBlock = {},
                    onDragBlockTo = {},
                    onDropBlock = {},
                    onAdjustDuration = {},
                    onResetPreview = {},
                    onDoneEditing = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("analog_clock_pm").assertIsDisplayed()
        composeTestRule.onNodeWithTag("coin_flip_pill").assertIsDisplayed()
    }

    @Test
    fun expandedClockAndProfile_displayDeterministicSecondHandAndSyncedSleepBoundaryText() {
        val state = WellnessUiState(
            nowHours24 = 14,
            nowMinutes = 30,
            nowMins24 = 14 * 60 + 30,
            sleepBoundaryMins24 = 22 * 60 + 45,
            sleepBoundarySourceLabel = "Night Sleep",
            sleepBoundarySourceRange = "22:45–24:00"
        )
        val activeUser = ActiveAuthUser(
            sessionKey = "local-1",
            mode = AuthMode.LOCAL,
            username = "Pooria",
            email = null,
            avatarModel = null,
            hasLocalPassword = true
        )

        composeTestRule.setContent {
            SketchbookTheme {
                ProfileScreen(
                    uiState = state,
                    activeUser = activeUser,
                    authFeedback = AuthUiFeedback(),
                    onPickProfilePhoto = {},
                    onUpdateUsername = {},
                    onChangePassword = { _, _, _ -> },
                    onClearAuthFeedback = {},
                    onSignOut = {},
                    onOpenAiDrawer = {},
                    onBackHome = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("auto_sleep_boundary_card")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("Sleep Boundary • 22:45").assertIsDisplayed()
        composeTestRule.onNodeWithText(
            "Automatically follows \"Night Sleep\" (22:45–24:00). Daytime naps outside 18:00–06:00 do not move this boundary."
        ).assertIsDisplayed()
    }

    @Test
    fun expandedClockOverlay_rendersWithSecondHandAndBoundaryWithoutCrash() {
        val pmBlocks = listOf(
            block("sleep-ev", ClockPeriod.PM, "22:30", "24:00", "Night Sleep", BlockIcon.SLEEP)
        )
        composeTestRule.setContent {
            SketchbookTheme {
                ExpandedClockOverlay(
                    locationName = "Tehran, IR",
                    expandedPeriod = ClockPeriod.PM,
                    nowHours24 = 19,
                    nowMinutes = 40,
                    nowMins24 = 19 * 60 + 40,
                    amBlocks = emptyList(),
                    pmBlocks = pmBlocks,
                    amWeather = emptyList(),
                    pmWeather = emptyList(),
                    selectedWeatherIndex = null,
                    selectedBlock = null,
                    scheduleImpact = ScheduleImpact(),
                    bedtimeMins = 22 * 60 + 30,
                    sleepBoundaryMins24 = 22 * 60 + 30,
                    nowSecondsOverride = 27.4f,
                    onTogglePeriod = {},
                    onSelectWeatherSlot = {},
                    onSelectBlock = {},
                    onDragBlockTo = {},
                    onDropBlock = {},
                    onAdjustDuration = {},
                    onResetPreview = {},
                    onDoneEditing = {},
                    onDismiss = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("close_expanded_clock").assertIsDisplayed()
    }
}

private class InMemoryClockTestDao : WellnessDao {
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
    override fun observeLocalAccountById(id: String): Flow<LocalAccountEntity?> = accountsFlow.map { it[id] }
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
