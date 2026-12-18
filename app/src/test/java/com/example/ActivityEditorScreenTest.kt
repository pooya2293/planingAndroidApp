package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.DailyMetricsEntity
import com.example.data.local.DayMetricsEntity
import com.example.data.local.GoalActivityEntity
import com.example.data.local.GoalEntity
import com.example.data.local.GoalNodeEntity
import com.example.data.local.ScheduleBlockEntity
import com.example.data.local.ScheduledActivityEntity
import com.example.data.local.UpcomingActivityEntity
import com.example.data.local.WellnessDatabase
import com.example.data.model.BlockIcon
import com.example.data.model.ClockPeriod
import com.example.data.model.ScheduleBlock
import com.example.data.model.UpcomingActivity
import com.example.data.repository.FirestoreWellnessDataSource
import com.example.data.repository.NoOpFirestoreWellnessDataSource
import com.example.data.repository.PlaceholderAiCoachRepository
import com.example.data.repository.WellnessRepository
import java.io.IOException
import com.example.icons.CachedSvgRecord
import com.example.icons.IconRemoteDataSource
import com.example.icons.IconSearchPage
import com.example.icons.IconSearchRepository
import com.example.data.model.toMins24
import com.example.ui.components.ActivityColorPalette
import com.example.ui.components.AllActivitiesDialog
import com.example.ui.components.UpcomingActivitiesCard
import com.example.ui.components.cleanActivityTitleForEdit
import com.example.ui.components.currentLocalTimeMins24
import com.example.ui.screens.ActivityEditorScreen
import com.example.ui.theme.SketchbookTheme
import com.example.ui.viewmodel.ActivityEditorMode
import com.example.ui.viewmodel.WellnessViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
@OptIn(ExperimentalCoroutinesApi::class)
class ActivityEditorScreenTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private class FakeIconRemote : IconRemoteDataSource {
        private val catalog = listOf("lucide:flame", "lucide:book-open", "lucide:code-2")

        override suspend fun search(keyword: String, limit: Int): List<String> {
            val q = keyword.lowercase()
            return catalog.filter { it.substringAfter(':').contains(q) }.take(limit)
        }

        override suspend fun searchPage(keyword: String, limit: Int, start: Int): Result<IconSearchPage> {
            val q = keyword.lowercase()
            val matches = catalog.filter { q.isBlank() || it.substringAfter(':').contains(q) }
            val slice = if (start >= matches.size) emptyList() else matches.drop(start).take(limit)
            return Result.success(IconSearchPage(slice, matches.size, start, limit))
        }

        override suspend fun fetchCollectionIcons(prefix: String): Result<List<String>> =
            Result.success(catalog.filter { it.startsWith("$prefix:") })

        override suspend fun fetchVectors(prefix: String, names: List<String>): Map<String, CachedSvgRecord> =
            names.associate { name ->
                "$prefix:$name" to CachedSvgRecord(
                    width = 24f,
                    height = 24f,
                    body = """<path fill="none" stroke="currentColor" stroke-width="2" d="M4 12h16"/>"""
                )
            }
    }

    @Test
    fun upcomingActivitiesCard_addNewAndEdit_triggerFullScreenCallbacksWithoutInlineExpansion() {
        val sampleActivity = UpcomingActivity(
            id = "a1",
            title = "Morning Reading",
            durationLabel = "45m",
            progressFraction = 0f,
            fillHex = ActivityColorPalette[0],
            icon = BlockIcon.BOOK,
            isCompleted = false,
            linkedBlockId = "b1"
        )
        var createClickCount = 0
        val editClicks = mutableListOf<UpcomingActivity>()

        composeTestRule.setContent {
            SketchbookTheme {
                UpcomingActivitiesCard(
                    activities = listOf(sampleActivity),
                    allScheduleBlocks = emptyList(),
                    onToggleCompleted = {},
                    onDeleteActivity = {},
                    onAddClockBlock = { _, _, _, _, _, _ -> },
                    onUpdateScheduleBlock = { _, _, _, _, _, _ -> },
                    onReorderScheduleBlocks = { _, _ -> },
                    onDeleteScheduleBlock = {},
                    onOpenCreateActivity = { createClickCount++ },
                    onOpenEditActivity = { editClicks += it }
                )
            }
        }
        composeTestRule.waitForIdle()

        // Tapping Add new invokes full-screen navigation and does NOT expand an inline dropdown form
        composeTestRule.onNodeWithTag("add_new_activity_row").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, createClickCount)
        composeTestRule.onNodeWithTag("new_activity_title_input").assertDoesNotExist()
        composeTestRule.onNodeWithTag("submit_new_activity").assertDoesNotExist()

        // Tapping Edit on an activity invokes full-screen edit navigation and does NOT open old modal
        composeTestRule.onNodeWithTag("edit_activity_a1").performClick()
        composeTestRule.waitForIdle()
        assertEquals(listOf(sampleActivity), editClicks)
        composeTestRule.onNodeWithTag("edit_activity_save_button").assertDoesNotExist()
    }

    @Test
    fun activityEditorScreen_createMode_validatesAndSubmitsWithMoreIconSelection() {
        val iconRepo = IconSearchRepository(remoteDataSource = FakeIconRemote())
        var savedTitle = ""
        var savedStart = ""
        var savedEnd = ""
        var savedColor = 0L
        var savedIcon: BlockIcon? = null

        composeTestRule.setContent {
            SketchbookTheme {
                ActivityEditorScreen(
                    mode = ActivityEditorMode.Create,
                    iconRepository = iconRepo,
                    onSaveNewActivity = { t, s, e, col, ic ->
                        savedTitle = t
                        savedStart = s
                        savedEnd = e
                        savedColor = col
                        savedIcon = ic
                    },
                    onUpdateActivity = { _, _, _, _, _, _ -> },
                    onNavigateBack = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Create New Activity").assertIsDisplayed()
        composeTestRule.onNodeWithText("Create Activity").assertIsDisplayed()

        // Blank title validation
        composeTestRule.onNodeWithTag("activity_editor_save_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("activity_editor_title_error").assertIsDisplayed()
        assertEquals("", savedTitle)

        // Enter title
        composeTestRule.onNodeWithTag("activity_editor_title_input").performTextInput("Deep Focus")
        composeTestRule.waitForIdle()

        // Pick an icon via the online "More" icon browser and verify title is preserved
        composeTestRule.onNodeWithTag("activity_editor_icon_more_icons_button")
            .performScrollTo()
            .performClick()
        composeTestRule.waitUntil(timeoutMillis = 3_000L) {
            composeTestRule.onAllNodesWithTag("icon_browser_item_lucide:flame").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("icon_browser_item_lucide:flame").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("activity_editor_icon_selected_custom_icon").assertIsDisplayed()

        // Toggle Start AM/PM away from the initialized current local time and pick Sky Accent color (index 3)
        val initialNowMins = currentLocalTimeMins24()
        val initialStartIsPm = initialNowMins >= 12 * 60
        if (initialStartIsPm) {
            composeTestRule.onNodeWithTag("activity_editor_start_am_button")
                .performScrollTo()
                .performClick()
        } else {
            composeTestRule.onNodeWithTag("activity_editor_start_pm_button")
                .performScrollTo()
                .performClick()
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("activity_editor_color_3")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("activity_editor_save_button").performClick()
        composeTestRule.waitForIdle()

        assertEquals("Deep Focus", savedTitle)
        assertTrue(savedStart.isNotEmpty())
        assertTrue(savedEnd.isNotEmpty())
        val savedStartMins = toMins24(savedStart)
        val savedEndMins = toMins24(savedEnd)
        assertEquals(!initialStartIsPm, savedStartMins >= 12 * 60)
        assertTrue(savedEndMins > savedStartMins)
        assertEquals(ActivityColorPalette[3], savedColor)
        assertEquals(BlockIcon.iconify("lucide:flame"), savedIcon)
    }

    @Test
    fun activityEditorScreen_editMode_prepopulatesFieldsAndSavesUpdates() {
        val existingActivity = UpcomingActivity(
            id = "a_edit",
            title = "Evening Yoga (18:00)",
            durationLabel = "1h 30m",
            progressFraction = 0f,
            fillHex = ActivityColorPalette[1],
            icon = BlockIcon.DUMBBELL,
            isCompleted = false,
            linkedBlockId = "blk_edit"
        )
        val linkedBlock = ScheduleBlock(
            id = "blk_edit",
            period = ClockPeriod.PM,
            start = "18:00",
            end = "19:30",
            label = "Evening Yoga",
            fillHex = ActivityColorPalette[1],
            icon = BlockIcon.DUMBBELL
        )

        var updatedTitle = ""
        var updatedStart = ""
        var updatedEnd = ""
        var updatedColor = 0L
        var updatedIcon: BlockIcon? = null

        composeTestRule.setContent {
            SketchbookTheme {
                ActivityEditorScreen(
                    mode = ActivityEditorMode.Edit(existingActivity),
                    linkedBlocks = listOf(linkedBlock),
                    iconRepository = IconSearchRepository(remoteDataSource = FakeIconRemote()),
                    onSaveNewActivity = { _, _, _, _, _ -> },
                    onUpdateActivity = { _, t, s, e, col, ic ->
                        updatedTitle = t
                        updatedStart = s
                        updatedEnd = e
                        updatedColor = col
                        updatedIcon = ic
                    },
                    onNavigateBack = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Edit Activity").assertIsDisplayed()
        composeTestRule.onNodeWithText("Save Changes").assertIsDisplayed()
        composeTestRule.onNodeWithText("06:00 PM").assertIsDisplayed()
        composeTestRule.onNodeWithText("07:30 PM").assertIsDisplayed()

        composeTestRule.onNodeWithTag("activity_editor_title_input").performTextReplacement("Evening Pilates")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("activity_editor_save_button").performClick()
        composeTestRule.waitForIdle()

        assertEquals("Evening Pilates", updatedTitle)
        assertEquals("18:00", updatedStart)
        assertEquals("19:30", updatedEnd)
        assertEquals(ActivityColorPalette[1], updatedColor)
        assertEquals(BlockIcon.DUMBBELL, updatedIcon)
    }

    @Test
    fun activityEditorScreen_unsavedChangesGuard_promptsAndPreservesOrDiscards() {
        var backCalls = 0
        composeTestRule.setContent {
            SketchbookTheme {
                ActivityEditorScreen(
                    mode = ActivityEditorMode.Create,
                    iconRepository = IconSearchRepository(remoteDataSource = FakeIconRemote()),
                    onSaveNewActivity = { _, _, _, _, _ -> },
                    onUpdateActivity = { _, _, _, _, _, _ -> },
                    onNavigateBack = { backCalls++ }
                )
            }
        }
        composeTestRule.waitForIdle()

        // Unchanged -> immediate back without confirmation dialog
        composeTestRule.onNodeWithTag("activity_editor_back_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, backCalls)
        composeTestRule.onNodeWithTag("activity_editor_discard_dialog").assertDoesNotExist()

        // Modify title -> shows discard confirmation dialog
        composeTestRule.onNodeWithTag("activity_editor_title_input").performTextInput("Draft Task")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("activity_editor_back_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("activity_editor_discard_dialog").assertIsDisplayed()
        assertEquals(1, backCalls)

        // Keep editing -> closes dialog and retains text in input and live preview
        composeTestRule.onNodeWithTag("activity_editor_keep_editing_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("activity_editor_discard_dialog").assertDoesNotExist()
        composeTestRule.onNodeWithTag("activity_editor_title_input").assertTextContains("Draft Task")

        // Cancel -> shows dialog, Confirm Discard invokes onNavigateBack
        composeTestRule.onNodeWithTag("activity_editor_cancel_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("activity_editor_confirm_discard_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(2, backCalls)
    }

    @Test
    fun viewModel_createAndEditViaEditorMode_persistsRoomAndMarksFirebaseOutboxDirty() = runBlocking {
        val testDispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(testDispatcher)
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, WellnessDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val store = ViewModelStore()
        try {
            val today = LocalDate.of(2026, 12, 18)
            val dk = today.toString()
            val offlineError = IOException("Simulated offline")
            val offlineRemote = object : FirestoreWellnessDataSource by NoOpFirestoreWellnessDataSource {
                override val isEnabled: Boolean = true
                override suspend fun upsertSettings(
                    uid: String,
                    metrics: DailyMetricsEntity,
                    defaultGoalTreeSeeded: Boolean,
                    defaultScheduleSeeded: Boolean
                ): Result<Unit> = Result.failure(offlineError)
                override suspend fun upsertDayMetrics(uid: String, list: List<DayMetricsEntity>): Result<Unit> =
                    Result.failure(offlineError)
                override suspend fun upsertScheduleBlocks(uid: String, blocks: List<ScheduleBlockEntity>): Result<Unit> =
                    Result.failure(offlineError)
                override suspend fun deleteScheduleBlocks(uid: String, blockIds: List<String>): Result<Unit> =
                    Result.failure(offlineError)
                override suspend fun upsertUpcomingActivities(uid: String, activities: List<UpcomingActivityEntity>): Result<Unit> =
                    Result.failure(offlineError)
                override suspend fun deleteUpcomingActivities(uid: String, ids: List<String>): Result<Unit> =
                    Result.failure(offlineError)
                override suspend fun upsertGoals(uid: String, goals: List<GoalEntity>): Result<Unit> =
                    Result.failure(offlineError)
                override suspend fun upsertGoalNodes(uid: String, nodes: List<GoalNodeEntity>): Result<Unit> =
                    Result.failure(offlineError)
                override suspend fun deleteGoalNodes(uid: String, ids: List<String>): Result<Unit> =
                    Result.failure(offlineError)
                override suspend fun upsertGoalActivities(uid: String, activities: List<GoalActivityEntity>): Result<Unit> =
                    Result.failure(offlineError)
                override suspend fun upsertScheduledActivities(uid: String, scheduled: List<ScheduledActivityEntity>): Result<Unit> =
                    Result.failure(offlineError)
                override suspend fun deleteScheduledActivities(uid: String, ids: List<String>): Result<Unit> =
                    Result.failure(offlineError)
            }
            val repo = WellnessRepository(
                dao = db.wellnessDao(),
                goalDao = db.goalTreeDao(),
                ownerKey = "google:uid-editor-test",
                firebaseUid = "uid-editor-test",
                remoteDataSource = offlineRemote,
                todayKey = dk,
                syncOutboxDao = db.syncOutboxDao()
            )
            val vm = ViewModelProvider(
                store,
                object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                        return WellnessViewModel(
                            repository = repo,
                            aiRepository = PlaceholderAiCoachRepository(),
                            initialToday = today,
                            enableClockTicker = false
                        ) as T
                    }
                }
            )[WellnessViewModel::class.java]
            val collectJob = launch { vm.uiState.collect {} }
            // Wait until initial Room combine emission completes
            withTimeout(5_000L) {
                vm.uiState.first { it.selectedDateKey == dk }
            }

            // Open create editor, save new activity -> closes editor, saves in Room, marks sync dirty
            vm.openCreateActivityEditor()
            val createState = withTimeout(5_000L) {
                vm.uiState.first { it.activityEditorMode == ActivityEditorMode.Create }
            }
            assertEquals(ActivityEditorMode.Create, createState.activityEditorMode)

            vm.addCustomActivity("Design Sprint", "10:00", "11:30", ActivityColorPalette[3], BlockIcon.CODE)
            val afterCreate = withTimeout(5_000L) {
                vm.uiState.first { state ->
                    state.activityEditorMode == null &&
                        state.upcomingActivities.any { it.title.contains("Design Sprint") } &&
                        state.manualSyncState.pendingCount > 0
                }
            }

            assertNull(afterCreate.activityEditorMode)
            val created = afterCreate.upcomingActivities.firstOrNull { it.title.contains("Design Sprint") }
            assertNotNull(created)
            assertTrue(afterCreate.manualSyncState.pendingCount > 0)

            // Open edit editor, update existing activity -> closes editor and updates Room
            vm.openEditActivityEditor(created!!)
            val editState = withTimeout(5_000L) {
                vm.uiState.first { it.activityEditorMode is ActivityEditorMode.Edit }
            }
            assertTrue(editState.activityEditorMode is ActivityEditorMode.Edit)

            vm.updateUpcomingActivity(
                created,
                "Architecture Review",
                "10:15",
                "12:00",
                ActivityColorPalette[5],
                BlockIcon.BOOK
            )
            val afterEdit = withTimeout(5_000L) {
                vm.uiState.first { state ->
                    state.activityEditorMode == null &&
                        state.upcomingActivities.any { it.id == created.id && it.title.contains("Architecture Review") }
                }
            }

            assertNull(afterEdit.activityEditorMode)
            val updated = afterEdit.upcomingActivities.firstOrNull { it.id == created.id }
            assertNotNull(updated)
            assertTrue(updated!!.title.contains("Architecture Review"))
            assertEquals("1h 45m", updated.durationLabel)
            assertEquals(BlockIcon.BOOK, updated.icon)

            collectJob.cancel()
        } finally {
            store.clear()
            Dispatchers.resetMain()
            db.close()
        }
    }

    @Test
    fun activityList_hidesEditAndClockIcons_andUpdatesDisplayedTimeRangeDynamically() {
        val activity = UpcomingActivity(
            id = "dyn_1",
            title = "Deep Work (09:00)",
            durationLabel = "1h",
            progressFraction = 0.4f,
            fillHex = ActivityColorPalette[0],
            icon = BlockIcon.CODE,
            isCompleted = false,
            linkedBlockId = "blk_dyn-am"
        )
        var liveBlocks by mutableStateOf(
            listOf(
                ScheduleBlock(
                    id = "blk_dyn-am",
                    period = ClockPeriod.AM,
                    start = "11:15",
                    end = "12:00",
                    label = "Deep Work",
                    fillHex = ActivityColorPalette[0],
                    icon = BlockIcon.CODE
                ),
                ScheduleBlock(
                    id = "blk_dyn-pm",
                    period = ClockPeriod.PM,
                    start = "12:00",
                    end = "12:45",
                    label = "Deep Work",
                    fillHex = ActivityColorPalette[0],
                    icon = BlockIcon.CODE
                )
            )
        )
        var editCount = 0

        composeTestRule.setContent {
            SketchbookTheme {
                UpcomingActivitiesCard(
                    activities = listOf(activity),
                    allScheduleBlocks = liveBlocks,
                    onToggleCompleted = {},
                    onDeleteActivity = {},
                    onAddClockBlock = { _, _, _, _, _, _ -> },
                    onUpdateScheduleBlock = { _, _, _, _, _, _ -> },
                    onReorderScheduleBlocks = { _, _ -> },
                    onDeleteScheduleBlock = {},
                    onOpenEditActivity = { editCount++ }
                )
            }
        }
        composeTestRule.waitForIdle()

        // No pencil edit icon and no clock icon; tap on row still triggers edit
        composeTestRule.onNodeWithContentDescription("Edit Deep Work (09:00)").assertDoesNotExist()
        composeTestRule.onNodeWithTag("add_activity_to_clock_dyn_1").assertDoesNotExist()
        composeTestRule.onNodeWithTag("edit_activity_dyn_1").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, editCount)

        // Displays live combined start-end range and duration instead of stale "(09:00)"
        composeTestRule.onNodeWithText("Deep Work (11:15–12:45)").assertIsDisplayed()
        composeTestRule.onNodeWithText("1h 30m").assertIsDisplayed()
        composeTestRule.onNodeWithText("Deep Work (09:00)").assertDoesNotExist()

        // Simulate drag/reorder or manual edit updating linked block times
        composeTestRule.runOnIdle {
            liveBlocks = listOf(
                ScheduleBlock(
                    id = "blk_dyn-am",
                    period = ClockPeriod.PM,
                    start = "14:00",
                    end = "16:15",
                    label = "Deep Work",
                    fillHex = ActivityColorPalette[0],
                    icon = BlockIcon.CODE
                )
            )
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Deep Work (14:00–16:15)").assertIsDisplayed()
        composeTestRule.onNodeWithText("2h 15m").assertIsDisplayed()
        composeTestRule.onNodeWithText("Deep Work (11:15–12:45)").assertDoesNotExist()
    }

    @Test
    fun allActivitiesDialog_hidesEditAndClockIcons_andDisplaysDynamicTimes() {
        val activity = UpcomingActivity(
            id = "dlg_1",
            title = "Workout (17:30)",
            durationLabel = "1h",
            progressFraction = 0.35f,
            fillHex = ActivityColorPalette[1],
            icon = BlockIcon.DUMBBELL,
            isCompleted = false,
            linkedBlockId = "pm_workout"
        )
        val block = ScheduleBlock(
            id = "pm_workout",
            period = ClockPeriod.PM,
            start = "18:15",
            end = "19:30",
            label = "Workout",
            fillHex = ActivityColorPalette[1],
            icon = BlockIcon.DUMBBELL
        )
        var editedActivity: UpcomingActivity? = null

        composeTestRule.setContent {
            SketchbookTheme {
                AllActivitiesDialog(
                    activities = listOf(activity),
                    blocks = listOf(block),
                    onToggle = {},
                    onAddCustomActivity = { _, _, _, _, _ -> },
                    onEditActivity = { editedActivity = it },
                    onDeleteActivity = {},
                    onAddActivityToClock = {},
                    onOpenNewClockBlock = {},
                    onEditBlock = {},
                    onReorderBlocks = { _, _ -> },
                    onDeleteBlock = {},
                    onDismiss = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("add_activity_to_clock_dlg_1").assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("Edit Workout (17:30)").assertDoesNotExist()
        composeTestRule.onNodeWithText("Workout (18:15–19:30)").assertIsDisplayed()
        composeTestRule.onNodeWithText("1h 15m").assertIsDisplayed()
        composeTestRule.onNodeWithTag("edit_activity_dlg_1").performClick()
        assertEquals(activity, editedActivity)
        assertEquals("Workout", cleanActivityTitleForEdit("Workout (18:15–19:30)"))
        assertEquals("Language (Metro)", cleanActivityTitleForEdit("Language (Metro 06:45–07:45)"))
    }
}
