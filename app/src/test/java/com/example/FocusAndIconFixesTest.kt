package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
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
import com.example.data.model.BlockExecutionStatus
import com.example.data.model.BlockIcon
import com.example.data.model.ClockPeriod
import com.example.data.model.ScheduleBlock
import com.example.data.model.UpcomingActivity
import com.example.data.repository.PlaceholderAiCoachRepository
import com.example.data.repository.WellnessRepository
import com.example.icons.CachedSvgRecord
import com.example.icons.IconRemoteDataSource
import com.example.icons.IconSearchPage
import com.example.icons.IconSearchRepository
import com.example.ui.components.ClockBlockEditorDialog
import com.example.ui.components.EditActivityDialog
import com.example.ui.components.SemanticIconPickerSection
import com.example.ui.theme.SketchbookTheme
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
@OptIn(ExperimentalCoroutinesApi::class)
class FocusAndIconFixesTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private class BrowserFakeRemoteDataSource(
        var failNextRequest: Boolean = false
    ) : IconRemoteDataSource {
        var searchCallCount = 0
        var collectionCallCount = 0

        private val catalogIcons = (1..70).map { i -> "lucide:sample-icon-$i" } + listOf(
            "lucide:coffee",
            "tabler:coffee-off",
            "lucide:book-open",
            "lucide:notebook-pen",
            "lucide:graduation-cap"
        )

        override suspend fun search(keyword: String, limit: Int): List<String> {
            searchCallCount++
            if (failNextRequest) error("Simulated network failure")
            val q = keyword.lowercase()
            return catalogIcons.filter { it.substringAfter(':').contains(q) }.take(limit)
        }

        override suspend fun searchPage(keyword: String, limit: Int, start: Int): Result<IconSearchPage> {
            searchCallCount++
            if (failNextRequest) return Result.failure(IllegalStateException("Network unavailable"))
            val q = keyword.lowercase()
            val allMatches = catalogIcons.filter {
                it.substringAfter(':').contains(q) || q in listOf("book", "reading") && it.contains("book")
            }
            val slice = if (start >= allMatches.size) emptyList() else allMatches.drop(start).take(limit)
            return Result.success(
                IconSearchPage(icons = slice, total = allMatches.size, start = start, limit = limit)
            )
        }

        override suspend fun fetchCollectionIcons(prefix: String): Result<List<String>> {
            collectionCallCount++
            if (failNextRequest) return Result.failure(IllegalStateException("Offline error"))
            return Result.success(catalogIcons.filter { it.startsWith("$prefix:") })
        }

        override suspend fun fetchVectors(prefix: String, names: List<String>): Map<String, CachedSvgRecord> {
            return names.associate { name ->
                "$prefix:$name" to CachedSvgRecord(
                    width = 24f,
                    height = 24f,
                    body = """<path fill="none" stroke="currentColor" stroke-width="2" d="M4 12h16"/>"""
                )
            }
        }
    }

    @Test
    fun semanticIconPicker_noSuggestionsWhileTyping_andMoreOpensOnlineBrowserWithSelection() {
        val fakeRemote = BrowserFakeRemoteDataSource()
        val repo = IconSearchRepository(remoteDataSource = fakeRemote)
        var selectedIcon by mutableStateOf(BlockIcon.COFFEE)

        composeTestRule.setContent {
            SketchbookTheme {
                SemanticIconPickerSection(
                    queryText = "Reading",
                    selectedIcon = selectedIcon,
                    onSelectIcon = { selectedIcon = it },
                    accentColor = androidx.compose.ui.graphics.Color(0xFF8ABCE2),
                    testTagPrefix = "create_new",
                    repository = repo
                )
            }
        }

        // Wait past any old debounce window and confirm zero automatic suggestion popups or API calls
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.mainClock.advanceTimeBy(700L)
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        assertEquals(0, fakeRemote.searchCallCount)
        assertEquals(0, fakeRemote.collectionCallCount)
        composeTestRule.onNodeWithTag("create_new_icon_popup").assertDoesNotExist()
        assertTrue(composeTestRule.onAllNodesWithText("Suggestions").fetchSemanticsNodes().isEmpty())
        assertTrue(composeTestRule.onAllNodesWithText("Suggested Icons").fetchSemanticsNodes().isEmpty())

        // "More" option is visible and opens the online icon browser
        composeTestRule.onNodeWithTag("create_new_more_icons_button").assertIsDisplayed().performClick()
        composeTestRule.waitUntil(timeoutMillis = 3_000L) {
            composeTestRule.onAllNodesWithTag("icon_browser_grid").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("icon_browser_dialog").assertIsDisplayed()

        // Search inside browser using partial English term ("coff")
        composeTestRule.onNodeWithTag("icon_browser_search_input").performTextReplacement("coff")
        composeTestRule.waitUntil(timeoutMillis = 3_000L) {
            composeTestRule.onAllNodesWithTag("icon_browser_item_tabler:coffee-off").fetchSemanticsNodes().isNotEmpty()
        }

        // Select an icon -> assigns selectedIcon and closes browser
        composeTestRule.onNodeWithTag("icon_browser_item_tabler:coffee-off").performClick()
        composeTestRule.waitForIdle()

        assertEquals(BlockIcon.iconify("tabler:coffee-off"), selectedIcon)
        composeTestRule.onNodeWithTag("icon_browser_dialog").assertDoesNotExist()
        composeTestRule.onNodeWithTag("create_new_selected_custom_icon").assertIsDisplayed()
        composeTestRule.onNodeWithText("Icon • ${selectedIcon.displayName}").assertIsDisplayed()
    }

    @Test
    fun editActivityDialog_typingDoesNotTriggerSuggestions_andMoreSupportsPersianAndErrorRetry() {
        val fakeRemote = BrowserFakeRemoteDataSource(failNextRequest = true)
        val repo = IconSearchRepository(remoteDataSource = fakeRemote)

        val existingActivity = UpcomingActivity(
            id = "act-1",
            title = "Reading",
            durationLabel = "1h",
            progressFraction = 0f,
            fillHex = 0xFF8ABCE2L,
            icon = BlockIcon.iconify("lucide:book-open"),
            isCompleted = false,
            linkedBlockId = "blk-1"
        )
        val linkedBlock = ScheduleBlock(
            id = "blk-1",
            period = ClockPeriod.AM,
            start = "09:00",
            end = "10:00",
            label = "Reading",
            fillHex = 0xFF8ABCE2L,
            icon = BlockIcon.iconify("lucide:book-open")
        )

        composeTestRule.setContent {
            SketchbookTheme {
                EditActivityDialog(
                    activity = existingActivity,
                    linkedBlocks = listOf(linkedBlock),
                    onSave = { _, _, _, _, _ -> },
                    onDelete = {},
                    onDismiss = {},
                    iconRepository = repo
                )
            }
        }

        composeTestRule.waitForIdle()
        // Typing in EditActivityDialog never opens suggestions or triggers icon API search
        composeTestRule.onNodeWithTag("edit_activity_title_input").performTextReplacement("Coding Session")
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.mainClock.advanceTimeBy(700L)
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        assertEquals(0, fakeRemote.searchCallCount)
        composeTestRule.onNodeWithTag("edit_activity_title_input_icon_popup").assertDoesNotExist()
        assertTrue(composeTestRule.onAllNodesWithText("Suggestions").fetchSemanticsNodes().isEmpty())
        composeTestRule.onNodeWithTag("edit_activity_title_input_selected_custom_icon").assertIsDisplayed()

        // Tapping "More" opens browser -> shows Error state when offline -> Retry recovers cleanly
        composeTestRule.onNodeWithTag("edit_activity_title_input_more_icons_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 3_000L) {
            composeTestRule.onAllNodesWithTag("icon_browser_error").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("icon_browser_retry_button").assertIsDisplayed()

        fakeRemote.failNextRequest = false
        composeTestRule.onNodeWithTag("icon_browser_retry_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 3_000L) {
            composeTestRule.onAllNodesWithTag("icon_browser_grid").fetchSemanticsNodes().isNotEmpty()
        }

        // Persian search ("مطالعه") maps semantically to study/book icons
        composeTestRule.onNodeWithTag("icon_browser_search_input").performTextReplacement("مطالعه")
        composeTestRule.waitUntil(timeoutMillis = 3_000L) {
            composeTestRule.onAllNodesWithTag("icon_browser_item_lucide:book-open").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun clockBlockEditorDialog_createAndEdit_showMoreOptionWithoutAutoSuggestions() {
        val fakeRemote = BrowserFakeRemoteDataSource()
        val repo = IconSearchRepository(remoteDataSource = fakeRemote)

        composeTestRule.setContent {
            SketchbookTheme {
                ClockBlockEditorDialog(
                    editingBlock = null,
                    prefillFromActivity = null,
                    allActivities = emptyList(),
                    allBlocks = emptyList(),
                    onSave = { _, _, _, _, _, _ -> },
                    onDelete = {},
                    onDismiss = {},
                    iconRepository = repo
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("clock_block_title_input").performTextReplacement("Reading")
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.mainClock.advanceTimeBy(700L)
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        assertEquals(0, fakeRemote.searchCallCount)
        composeTestRule.onNodeWithTag("clock_block_title_input_icon_popup").assertDoesNotExist()
        composeTestRule.onNodeWithTag("clock_block_title_input_more_icons_button").assertIsDisplayed()
    }

    // Issue 7: Early Stop in Focus Mode updates scheduled block endTime & duration cleanly and persists;
    // stopping a manual Focus session updates ONLY that manual session without touching scheduled blocks.
    @Test
    fun finishActiveFocus_earlyStop_adjustsScheduledBlockAndPersists_andIsolatesManualFocus() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        try {
            val dao = InMemoryFixDao()
            val today = LocalDate.of(2026, 12, 13)
            val dk = today.toString()

            dao.upsertMetrics(
                DailyMetricsEntity(
                    id = 1,
                    calories = 0,
                    proteinGrams = 0,
                    waterLiters = 0f,
                    waterMaxLiters = 2.5f,
                    caffeineCount = 0,
                    caffeineMax = 4,
                    cigCount = 0,
                    cigMax = 5,
                    streakDays = 0,
                    earnedUsd = 10.0,
                    bedtimeMins = 23 * 60,
                    locationName = "Tehran, IR",
                    activeQuickLogIdsCsv = "cig,caffeine,water",
                    habitCountsCsv = "",
                    weeklyHolidaysCsv = "FRIDAY",
                    streakDailyRequirement = 1
                )
            )
            dao.insertScheduleBlocks(
                listOf(
                    ScheduleBlockEntity(
                        id = "${dk}_pm-study",
                        dateKey = dk,
                        periodName = ClockPeriod.PM.name,
                        startTime = "15:00",
                        endTime = "16:00",
                        label = "Deep Study",
                        fillHex = 0xFF8ABCE2L,
                        iconKey = BlockIcon.BOOK.key,
                        isCompleted = false,
                        sortOrder = 0,
                        executionStatus = BlockExecutionStatus.IN_PROGRESS.name,
                        focusStartedAtMillis = 1_000_000L
                    ),
                    // Split cross-noon block 11:00..13:00
                    ScheduleBlockEntity(
                        id = "${dk}_noon-work-am",
                        dateKey = dk,
                        periodName = ClockPeriod.AM.name,
                        startTime = "11:00",
                        endTime = "12:00",
                        label = "Work Split",
                        fillHex = 0xFFE5BC63L,
                        iconKey = BlockIcon.CODE.key,
                        isCompleted = false,
                        sortOrder = 1,
                        executionStatus = BlockExecutionStatus.SCHEDULED.name
                    ),
                    ScheduleBlockEntity(
                        id = "${dk}_noon-work-pm",
                        dateKey = dk,
                        periodName = ClockPeriod.PM.name,
                        startTime = "12:00",
                        endTime = "13:00",
                        label = "Work Split",
                        fillHex = 0xFFE5BC63L,
                        iconKey = BlockIcon.CODE.key,
                        isCompleted = false,
                        sortOrder = 2,
                        executionStatus = BlockExecutionStatus.SCHEDULED.name
                    ),
                    // Scheduled block later in evening to verify manual focus stop does not touch it
                    ScheduleBlockEntity(
                        id = "${dk}_evening-gym",
                        dateKey = dk,
                        periodName = ClockPeriod.PM.name,
                        startTime = "18:00",
                        endTime = "19:00",
                        label = "Gym",
                        fillHex = 0xFF7FB685L,
                        iconKey = BlockIcon.DUMBBELL.key,
                        isCompleted = false,
                        sortOrder = 3,
                        executionStatus = BlockExecutionStatus.SCHEDULED.name
                    )
                )
            )
            dao.insertUpcomingActivities(
                listOf(
                    UpcomingActivityEntity(
                        id = "${dk}_act-study",
                        dateKey = dk,
                        title = "Deep Study",
                        durationLabel = "1h",
                        progressFraction = 0f,
                        fillHex = 0xFF8ABCE2L,
                        iconKey = BlockIcon.BOOK.key,
                        isCompleted = false,
                        linkedBlockId = "${dk}_pm-study",
                        sortOrder = 0
                    )
                )
            )

            val repo = WellnessRepository(dao, todayKey = dk)
            val vm = WellnessViewModel(
                repository = repo,
                aiRepository = PlaceholderAiCoachRepository(),
                initialToday = today,
                enableClockTicker = false
            )
            val collectJob = launch { vm.uiState.collect {} }
            advanceUntilIdle()

            // 1. Focus on 15:00-16:00 block, stop early at 15:35
            val studyStartEpoch = LocalDateTime.of(2026, 12, 13, 15, 0)
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val studyStopDt = LocalDateTime.of(2026, 12, 13, 15, 35)
            val studyStopEpoch = studyStopDt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

            repo.startFocusSession("${dk}_pm-study", studyStartEpoch)
            vm.handleNotificationIntent(
                promptType = com.example.notifications.ScheduleNotificationChannels.PROMPT_FOCUS,
                blockId = "${dk}_pm-study",
                dateKey = dk
            )
            advanceUntilIdle()
            assertEquals("${dk}_pm-study", vm.uiState.value.activeFocusBlock?.id)

            vm.finishActiveFocus(
                actualStopDateTime = studyStopDt,
                actualStopEpochMillis = studyStopEpoch
            )
            advanceUntilIdle()

            // Focus Mode closed & scheduled block updated cleanly without duplicates
            assertFalse(vm.uiState.value.isFocusScreenVisible)
            assertEquals(null, vm.uiState.value.activeFocusBlock)
            val updatedStudy = dao.getBlockById("default", "${dk}_pm-study")
            assertNotNull(updatedStudy)
            assertEquals("15:00", updatedStudy!!.startTime)
            assertEquals("15:35", updatedStudy.endTime)
            assertTrue(updatedStudy.isCompleted)
            assertEquals(BlockExecutionStatus.COMPLETED.name, updatedStudy.executionStatus)
            assertEquals(1, dao.getBlocksForDateOnce("default", dk).count { it.label == "Deep Study" })

            // Linked UpcomingActivity durationLabel updated cleanly to "35m"
            val updatedAct = dao.getUpcomingActivityById("default", "${dk}_act-study")
            assertNotNull(updatedAct)
            assertEquals("35m", updatedAct!!.durationLabel)
            assertTrue(updatedAct.isCompleted)

            // 2. Stopping split cross-noon block (11:00-13:00) early at 11:40 trims -am & removes -pm
            val splitStopDt = LocalDateTime.of(2026, 12, 13, 11, 40)
            val splitCompleted = repo.completeScheduleBlock(
                dateKey = dk,
                blockId = "${dk}_noon-work-am",
                actualStopMins24 = 11 * 60 + 40,
                nowEpochMillis = splitStopDt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            )
            assertNotNull(splitCompleted)
            val amSplit = dao.getBlockById("default", "${dk}_noon-work-am")
            val pmSplit = dao.getBlockById("default", "${dk}_noon-work-pm")
            assertEquals("11:00", amSplit?.startTime)
            assertEquals("11:40", amSplit?.endTime)
            assertTrue(amSplit?.isCompleted == true)
            assertEquals(null, pmSplit)

            // 3. Start manual Focus session at 16:10 for 45m, stop early at 16:28 -> updates ONLY manual session
            val manualStartDt = LocalDateTime.of(2026, 12, 13, 16, 10)
            val manualStartEpoch = manualStartDt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            vm.startManualFocusSession(
                title = "Quick Reading",
                durationMins = 45,
                fillHex = 0xFF8DA4D0L,
                icon = BlockIcon.BOOK,
                nowDateTime = manualStartDt,
                nowEpochMillis = manualStartEpoch
            )
            advanceUntilIdle()
            val activeManual = vm.uiState.value.activeFocusBlock
            assertNotNull(activeManual)
            assertTrue(activeManual!!.isManualFocus)
            assertEquals("16:10", activeManual.start)
            assertEquals("16:55", activeManual.end)

            val manualStopDt = LocalDateTime.of(2026, 12, 13, 16, 28)
            val manualStopEpoch = manualStopDt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            vm.finishActiveFocus(
                actualStopDateTime = manualStopDt,
                actualStopEpochMillis = manualStopEpoch
            )
            advanceUntilIdle()

            val persistedManual = dao.getBlockById("default", activeManual.id)
            assertNotNull(persistedManual)
            assertEquals("16:10", persistedManual!!.startTime)
            assertEquals("16:28", persistedManual.endTime)
            assertTrue(persistedManual.isCompleted)
            assertTrue(persistedManual.isManualFocus)

            // Unrelated scheduled block (18:00-19:00 Gym) remained untouched
            val eveningGym = dao.getBlockById("default", "${dk}_evening-gym")
            assertNotNull(eveningGym)
            assertEquals("18:00", eveningGym!!.startTime)
            assertEquals("19:00", eveningGym.endTime)
            assertFalse(eveningGym.isCompleted)
            assertEquals(BlockExecutionStatus.SCHEDULED.name, eveningGym.executionStatus)

            // Fresh ViewModel reload still reflects persisted shortened block & manual block
            val reloadedVm = WellnessViewModel(
                repository = WellnessRepository(dao, todayKey = dk),
                aiRepository = PlaceholderAiCoachRepository(),
                initialToday = today,
                enableClockTicker = false
            )
            val reloadJob = launch { reloadedVm.uiState.collect {} }
            advanceUntilIdle()
            val reloadedStudy = reloadedVm.uiState.value.pmBlocks.firstOrNull { it.id == "${dk}_pm-study" }
            assertNotNull(reloadedStudy)
            assertEquals("15:35", reloadedStudy!!.end)
            assertEquals(35, reloadedStudy.durationMins)
            assertTrue(reloadedStudy.isCompleted)
            reloadJob.cancel()
            collectJob.cancel()
        } finally {
            Dispatchers.resetMain()
        }
    }
}

private class InMemoryFixDao : WellnessDao {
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

    override fun observeActivitySummariesInRange(ownerKey: String, startDateKey: String, endDateKey: String): Flow<List<DateCountSummaryTuple>> =
        activitiesFlow.map { emptyList() }

    override fun observeBlockSummariesInRange(ownerKey: String, startDateKey: String, endDateKey: String): Flow<List<DateCountSummaryTuple>> =
        blocksFlow.map { emptyList() }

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
    override suspend fun getLocalAccountByUsername(usernameLower: String): LocalAccountEntity? = null
    override suspend fun getLocalAccountByGoogleUid(googleUid: String): LocalAccountEntity? = null
    override fun observeLocalAccountByGoogleUid(googleUid: String): Flow<LocalAccountEntity?> = accountsFlow.map { null }
    override suspend fun upsertLocalAccount(account: LocalAccountEntity) {
        accountsFlow.value = accountsFlow.value + (account.id to account)
    }

    override fun observeAuthSession(): Flow<AuthSessionEntity?> = sessionFlow
    override suspend fun getAuthSessionOnce(): AuthSessionEntity? = sessionFlow.value
    override suspend fun upsertAuthSession(session: AuthSessionEntity) {
        sessionFlow.value = session
    }
}
