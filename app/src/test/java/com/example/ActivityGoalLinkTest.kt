package com.example

import android.content.Context
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.GoalActivityEntity
import com.example.data.local.PendingSyncEntityType
import com.example.data.local.ScheduleBlockEntity
import com.example.data.local.ScheduledActivityEntity
import com.example.data.local.UpcomingActivityEntity
import com.example.data.local.WellnessDatabase
import com.example.data.model.BlockIcon
import com.example.data.model.GoalNode
import com.example.data.model.UpcomingActivity
import com.example.data.repository.FirestoreWellnessDataSource
import com.example.data.repository.GoalMutationResult
import com.example.data.repository.NoOpFirestoreWellnessDataSource
import com.example.data.repository.WellnessRepository
import com.example.icons.CachedSvgRecord
import com.example.icons.IconRemoteDataSource
import com.example.icons.IconSearchRepository
import com.example.ui.components.ActivityRowItem
import com.example.ui.screens.ActivityEditorScreen
import com.example.ui.screens.flattenGoalTree
import com.example.ui.theme.SketchbookTheme
import com.example.ui.viewmodel.ActivityEditorMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class ActivityGoalLinkTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val offlineIconRepo = IconSearchRepository(
        remoteDataSource = object : IconRemoteDataSource {
            override suspend fun search(keyword: String, limit: Int): List<String> = emptyList()
            override suspend fun fetchVectors(prefix: String, names: List<String>): Map<String, CachedSvgRecord> = emptyMap()
        }
    )

    @Test
    fun flattenGoalTree_ordersParentBeforeChildren_andHandlesOrphansGracefully() {
        val g1 = GoalNode(id = "g1", title = "Career", parentGoalId = null, level = 1, fillHex = 0xFF8ABCE2L, icon = BlockIcon.CODE, sortOrder = 0)
        val g1Child = GoalNode(id = "g1a", title = "Android", parentGoalId = "g1", level = 2, fillHex = 0xFF9EAFF6L, icon = BlockIcon.BOOK, sortOrder = 0)
        val g1Grand = GoalNode(id = "g1a1", title = "Compose", parentGoalId = "g1a", level = 3, fillHex = 0xFFE5BC63L, icon = BlockIcon.MUSIC, sortOrder = 0)
        val g2 = GoalNode(id = "g2", title = "Health", parentGoalId = null, level = 1, fillHex = 0xFF7CB7F8L, icon = BlockIcon.DUMBBELL, sortOrder = 1)
        val orphan = GoalNode(id = "gOrphan", title = "Orphan", parentGoalId = "missing_parent", level = 2, fillHex = 0xFFD96B6BL, icon = BlockIcon.COFFEE, sortOrder = 2)

        val flattened = flattenGoalTree(listOf(g1Grand, g2, g1Child, g1, orphan))
        assertEquals(listOf("g1", "g1a", "g1a1", "g2", "gOrphan"), flattened.map { it.node.id })
        assertEquals(listOf(0, 1, 2, 0, 0), flattened.map { it.depth })
    }

    @Test
    fun repository_persistsOptionalGoalIdToRoomAndRemote_andClearsDanglingLinksOnGoalDelete() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, WellnessDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dateKey = "2026-12-18"
            val expectedUid = "uid-owner-123"
            val pushedActivities = mutableListOf<Pair<String, UpcomingActivityEntity>>()
            val pushedBlocks = mutableListOf<Pair<String, ScheduleBlockEntity>>()
            val deletedGoalIds = mutableListOf<Pair<String, List<String>>>()

            val pushedGoalActivities = mutableListOf<Pair<String, GoalActivityEntity>>()
            val pushedScheduledActivities = mutableListOf<Pair<String, ScheduledActivityEntity>>()
            val deletedScheduledIds = mutableListOf<Pair<String, List<String>>>()

            val recordingRemote = object : FirestoreWellnessDataSource by NoOpFirestoreWellnessDataSource {
                override val isEnabled: Boolean = true
                override fun verifyAuthenticatedUid(expectedUid: String): Result<String> = Result.success(expectedUid)
                override suspend fun upsertGoalActivities(uid: String, activities: List<GoalActivityEntity>): Result<Unit> {
                    activities.forEach { pushedGoalActivities += uid to it }
                    return Result.success(Unit)
                }
                override suspend fun upsertScheduledActivities(uid: String, scheduled: List<ScheduledActivityEntity>): Result<Unit> {
                    scheduled.forEach { pushedScheduledActivities += uid to it }
                    return Result.success(Unit)
                }
                override suspend fun deleteScheduledActivities(uid: String, ids: List<String>): Result<Unit> {
                    deletedScheduledIds += uid to ids
                    return Result.success(Unit)
                }
                override suspend fun upsertUpcomingActivities(uid: String, activities: List<UpcomingActivityEntity>): Result<Unit> {
                    activities.forEach { pushedActivities += uid to it }
                    return Result.success(Unit)
                }
                override suspend fun upsertScheduleBlocks(uid: String, blocks: List<ScheduleBlockEntity>): Result<Unit> {
                    blocks.forEach { pushedBlocks += uid to it }
                    return Result.success(Unit)
                }
                override suspend fun deleteGoalNodes(uid: String, ids: List<String>): Result<Unit> {
                    deletedGoalIds += uid to ids
                    return Result.success(Unit)
                }
            }

            val repo = WellnessRepository(
                dao = db.wellnessDao(),
                goalDao = db.goalTreeDao(),
                ownerKey = "google:$expectedUid",
                firebaseUid = expectedUid,
                remoteDataSource = recordingRemote,
                todayKey = dateKey
            )

            // Create L1 -> L2 goals
            val parent = repo.createGoalNode("Health", null, 0xFF7CB7F8L, BlockIcon.DUMBBELL) as GoalMutationResult.Success
            val child = repo.createGoalNode("Running", parent.id, 0xFF2AC769L, BlockIcon.MUSIC) as GoalMutationResult.Success

            // 1. Create activity WITHOUT a goal
            repo.addCustomActivity(
                dateKey = dateKey,
                title = "Errands",
                startTime = "08:00",
                endTime = "08:30",
                fillHex = 0xFFE5BC63L,
                icon = BlockIcon.COFFEE,
                goalId = null
            )
            val errands = repo.upcomingActivitiesForDateFlow(dateKey).first().first { it.title.startsWith("Errands") }
            assertNull(errands.goalId)
            assertNull(errands.activityId)
            assertTrue(repo.goalActivitiesFlow.first().isEmpty())

            // 2. Create activity linked directly to the L2 sub-goal
            repo.addCustomActivity(
                dateKey = dateKey,
                title = "Tempo Run",
                startTime = "09:00",
                endTime = "09:45",
                fillHex = 0xFF2AC769L,
                icon = BlockIcon.DUMBBELL,
                goalId = child.id
            )
            val runAct = repo.upcomingActivitiesForDateFlow(dateKey).first().first { it.title.startsWith("Tempo Run") }
            assertEquals(child.id, runAct.goalId)
            assertNotNull(runAct.activityId)
            assertNotNull(runAct.scheduledActivityId)
            val runBlock = repo.scheduleBlocksForDateFlow(dateKey).first().first { it.id == runAct.linkedBlockId }
            assertEquals(child.id, runBlock.goalId)
            assertEquals(runAct.activityId, runBlock.activityId)
            assertEquals(runAct.scheduledActivityId, runBlock.scheduledActivityId)

            val treeActs = repo.goalActivitiesFlow.first()
            assertEquals(1, treeActs.size)
            assertEquals(runAct.activityId, treeActs.single().id)
            assertEquals(child.id, treeActs.single().goalId)
            assertEquals("Tempo Run", treeActs.single().title)

            // Verify remote writes carried GoalActivity + ScheduledActivity + Block + UpcomingActivity scoped to UID
            assertTrue(pushedGoalActivities.any { it.first == expectedUid && it.second.id == runAct.activityId && it.second.goalId == child.id })
            assertTrue(pushedScheduledActivities.any { it.first == expectedUid && it.second.id == runAct.scheduledActivityId && it.second.activityId == runAct.activityId })
            assertTrue(pushedActivities.any { it.first == expectedUid && it.second.id == runAct.id && it.second.goalId == child.id })
            assertTrue(pushedBlocks.any { it.first == expectedUid && it.second.id == runBlock.id && it.second.goalId == child.id })

            // 3. Reject nonexistent/foreign goalId gracefully (creates no GoalActivity)
            repo.addCustomActivity(
                dateKey = dateKey,
                title = "Foreign Goal Test",
                startTime = "10:00",
                endTime = "10:30",
                fillHex = 0xFF8ABCE2L,
                icon = BlockIcon.BOOK,
                goalId = "nonexistent-goal-id"
            )
            val foreign = repo.upcomingActivitiesForDateFlow(dateKey).first().first { it.title.startsWith("Foreign Goal Test") }
            assertNull(foreign.goalId)
            assertNull(foreign.activityId)
            assertEquals(1, repo.goalActivitiesFlow.first().size)

            // 4. Update activity to change goal link to parent goal (re-parents same GoalActivity without duplicating)
            pushedGoalActivities.clear()
            repo.updateUpcomingActivity(
                dateKey = dateKey,
                activity = runAct,
                newTitle = "Tempo Run",
                startTime = "09:00",
                endTime = "09:45",
                fillHex = 0xFF2AC769L,
                icon = BlockIcon.DUMBBELL,
                updateGoalLink = true,
                goalId = parent.id
            )
            val movedAct = repo.upcomingActivitiesForDateFlow(dateKey).first().first { it.id == runAct.id }
            assertEquals(parent.id, movedAct.goalId)
            assertEquals(runAct.activityId, movedAct.activityId)
            val movedTreeActs = repo.goalActivitiesFlow.first()
            assertEquals(1, movedTreeActs.size)
            assertEquals(parent.id, movedTreeActs.single().goalId)
            assertTrue(pushedGoalActivities.any { it.first == expectedUid && it.second.id == runAct.activityId && it.second.goalId == parent.id })

            // 5. Delete the parent goal (cascades to child) -> activity & block survive with goalId cleared
            pushedActivities.clear()
            pushedBlocks.clear()
            assertTrue(repo.deleteGoalNode(parent.id))

            val survivingAct = repo.upcomingActivitiesForDateFlow(dateKey).first().first { it.id == runAct.id }
            val survivingBlock = repo.scheduleBlocksForDateFlow(dateKey).first().first { it.id == survivingAct.linkedBlockId }
            assertNull(survivingAct.goalId)
            assertNull(survivingBlock.goalId)
            assertTrue(deletedGoalIds.any { it.first == expectedUid && parent.id in it.second && child.id in it.second })
            assertTrue(pushedActivities.any { it.first == expectedUid && it.second.id == runAct.id && it.second.goalId == null })
            assertTrue(pushedBlocks.any { it.first == expectedUid && it.second.id == survivingBlock.id && it.second.goalId == null })
            assertTrue(repo.goalActivitiesFlow.first().isEmpty())
            assertTrue(deletedScheduledIds.isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun timelineCreatedActivityWithGoal_survivesFullAppRestart_andLinksConsistently() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "timeline_goal_restart_${System.nanoTime()}.db"
        val dbFile = context.getDatabasePath(dbName)
        val dateKey = "2026-12-20"
        val ownerKey = "google:uid-restart-1"
        val createdGoalId: String
        val createdActivityId: String
        val createdScheduledId: String

        val db1 = Room.databaseBuilder(context, WellnessDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .build()
        try {
            val repo1 = WellnessRepository(
                dao = db1.wellnessDao(),
                goalDao = db1.goalTreeDao(),
                ownerKey = ownerKey,
                firebaseUid = "uid-restart-1",
                remoteDataSource = NoOpFirestoreWellnessDataSource,
                syncOutboxDao = db1.syncOutboxDao(),
                todayKey = dateKey
            )
            val goal = repo1.createGoalNode("Fitness", null, 0xFF7CB7F8L, BlockIcon.DUMBBELL) as GoalMutationResult.Success
            createdGoalId = goal.id

            repo1.addCustomActivity(
                dateKey = dateKey,
                title = "Morning Swim",
                startTime = "07:00",
                endTime = "07:45",
                fillHex = 0xFF8ABCE2L,
                icon = BlockIcon.DUMBBELL,
                goalId = goal.id
            )

            val immediateGoalActs = repo1.goalActivitiesFlow.first()
            assertEquals(1, immediateGoalActs.size)
            assertEquals(goal.id, immediateGoalActs.single().goalId)
            assertEquals("Morning Swim", immediateGoalActs.single().title)
            createdActivityId = immediateGoalActs.single().id

            val upcoming = repo1.upcomingActivitiesForDateFlow(dateKey).first().first { it.title.startsWith("Morning Swim") }
            assertEquals(createdActivityId, upcoming.activityId)
            assertEquals(goal.id, upcoming.goalId)
            createdScheduledId = upcoming.scheduledActivityId!!
        } finally {
            db1.close()
        }

        // Simulate full process restart with a fresh Room instance and Repository
        val db2 = Room.databaseBuilder(context, WellnessDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .build()
        try {
            val repo2 = WellnessRepository(
                dao = db2.wellnessDao(),
                goalDao = db2.goalTreeDao(),
                ownerKey = ownerKey,
                firebaseUid = "uid-restart-1",
                remoteDataSource = NoOpFirestoreWellnessDataSource,
                syncOutboxDao = db2.syncOutboxDao(),
                todayKey = dateKey
            )
            val persistedGoalActs = repo2.goalActivitiesFlow.first()
            assertEquals(1, persistedGoalActs.size)
            assertEquals(createdActivityId, persistedGoalActs.single().id)
            assertEquals(createdGoalId, persistedGoalActs.single().goalId)
            assertEquals("Morning Swim", persistedGoalActs.single().title)

            val persistedUpcoming = repo2.upcomingActivitiesForDateFlow(dateKey).first().first { it.title.startsWith("Morning Swim") }
            assertEquals(createdActivityId, persistedUpcoming.activityId)
            assertEquals(createdGoalId, persistedUpcoming.goalId)
            assertEquals(createdScheduledId, persistedUpcoming.scheduledActivityId)

            val persistedBlock = repo2.scheduleBlocksForDateFlow(dateKey).first().first { it.id == persistedUpcoming.linkedBlockId }
            assertEquals(createdActivityId, persistedBlock.activityId)
            assertEquals(createdGoalId, persistedBlock.goalId)
            assertEquals(createdScheduledId, persistedBlock.scheduledActivityId)

            val persistedSa = db2.goalTreeDao().getScheduledActivityById(createdScheduledId, ownerKey)
            assertNotNull(persistedSa)
            assertEquals(createdActivityId, persistedSa!!.activityId)
        } finally {
            db2.close()
            dbFile.delete()
            File("${dbFile.path}-wal").delete()
            File("${dbFile.path}-shm").delete()
        }
    }

    @Test
    fun timelineCreatedActivityWithGoal_offlineQueuesAllEntities_andSyncsWhenOnline() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, WellnessDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dateKey = "2026-12-20"
            val uid = "uid-offline-sync"
            val ownerKey = "google:$uid"
            var isOnline = false
            val remoteGoalActs = mutableMapOf<String, GoalActivityEntity>()
            val remoteScheduled = mutableMapOf<String, ScheduledActivityEntity>()
            val remoteBlocks = mutableMapOf<String, ScheduleBlockEntity>()
            val remoteUpcoming = mutableMapOf<String, UpcomingActivityEntity>()

            val toggleableRemote = object : FirestoreWellnessDataSource by NoOpFirestoreWellnessDataSource {
                override val isEnabled: Boolean = true
                override fun verifyAuthenticatedUid(expectedUid: String): Result<String> =
                    if (isOnline) Result.success(expectedUid) else Result.failure(IllegalStateException("Offline"))
                override suspend fun upsertGoalActivities(uid: String, activities: List<GoalActivityEntity>): Result<Unit> =
                    if (isOnline) { activities.forEach { remoteGoalActs[it.id] = it }; Result.success(Unit) }
                    else Result.failure(IllegalStateException("Offline"))
                override suspend fun upsertScheduledActivities(uid: String, scheduled: List<ScheduledActivityEntity>): Result<Unit> =
                    if (isOnline) { scheduled.forEach { remoteScheduled[it.id] = it }; Result.success(Unit) }
                    else Result.failure(IllegalStateException("Offline"))
                override suspend fun upsertScheduleBlocks(uid: String, blocks: List<ScheduleBlockEntity>): Result<Unit> =
                    if (isOnline) { blocks.forEach { remoteBlocks[it.id] = it }; Result.success(Unit) }
                    else Result.failure(IllegalStateException("Offline"))
                override suspend fun upsertUpcomingActivities(uid: String, activities: List<UpcomingActivityEntity>): Result<Unit> =
                    if (isOnline) { activities.forEach { remoteUpcoming[it.id] = it }; Result.success(Unit) }
                    else Result.failure(IllegalStateException("Offline"))
            }

            val repo = WellnessRepository(
                dao = db.wellnessDao(),
                goalDao = db.goalTreeDao(),
                ownerKey = ownerKey,
                firebaseUid = uid,
                remoteDataSource = toggleableRemote,
                syncOutboxDao = db.syncOutboxDao(),
                todayKey = dateKey
            )

            // Create goal & activity while offline
            val goal = repo.createGoalNode("Reading", null, 0xFF9EAFF6L, BlockIcon.BOOK) as GoalMutationResult.Success
            repo.addCustomActivity(
                dateKey = dateKey,
                title = "Read Chapter 4",
                startTime = "20:00",
                endTime = "20:45",
                fillHex = 0xFF9EAFF6L,
                icon = BlockIcon.BOOK,
                goalId = goal.id
            )

            // Immediately visible under the Goal in Goal Tree even while offline
            val gAct = repo.goalActivitiesFlow.first().single()
            assertEquals(goal.id, gAct.goalId)
            assertEquals("Read Chapter 4", gAct.title)

            val pending = db.syncOutboxDao().getPendingChangesOnce(ownerKey)
            assertTrue(pending.any { it.entityType == PendingSyncEntityType.GOAL_ACTIVITY && it.entityId == gAct.id })
            assertTrue(pending.any { it.entityType == PendingSyncEntityType.SCHEDULED_ACTIVITY })
            assertTrue(pending.any { it.entityType == PendingSyncEntityType.SCHEDULE_BLOCK })
            assertTrue(pending.any { it.entityType == PendingSyncEntityType.UPCOMING_ACTIVITY })

            // Reconnect and flush outbox
            isOnline = true
            val syncResult = repo.syncPendingChangesNow(showUiProgress = false)
            assertTrue(syncResult.isSuccess)
            assertTrue(db.syncOutboxDao().getPendingChangesOnce(ownerKey).isEmpty())
            assertEquals(goal.id, remoteGoalActs[gAct.id]?.goalId)
            assertTrue(remoteScheduled.values.any { it.activityId == gAct.id })
            assertTrue(remoteBlocks.values.any { it.activityId == gAct.id && it.goalId == goal.id })
            assertTrue(remoteUpcoming.values.any { it.activityId == gAct.id && it.goalId == goal.id })
        } finally {
            db.close()
        }
    }

    @Test
    fun updateUnlinkedTimelineActivityWithGoal_linksInGoalTree_andClearingDetachesSafely() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, WellnessDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dateKey = "2026-12-20"
            val ownerKey = "google:uid-edit-link"
            val repo = WellnessRepository(
                dao = db.wellnessDao(),
                goalDao = db.goalTreeDao(),
                ownerKey = ownerKey,
                firebaseUid = "uid-edit-link",
                remoteDataSource = NoOpFirestoreWellnessDataSource,
                syncOutboxDao = db.syncOutboxDao(),
                todayKey = dateKey
            )
            val goal = repo.createGoalNode("Music", null, 0xFFE5BC63L, BlockIcon.MUSIC) as GoalMutationResult.Success

            // Create unlinked Timeline activity first
            repo.addCustomActivity(dateKey, "Guitar Practice", "18:00", "18:45", 0xFFE5BC63L, BlockIcon.MUSIC, goalId = null)
            assertTrue(repo.goalActivitiesFlow.first().isEmpty())
            val unlinked = repo.upcomingActivitiesForDateFlow(dateKey).first().first { it.title.startsWith("Guitar Practice") }

            // Edit to assign the Goal -> creates 1 GoalActivity and links block/upcoming/scheduled
            repo.updateUpcomingActivity(
                dateKey = dateKey,
                activity = unlinked,
                newTitle = "Guitar Practice",
                startTime = "18:00",
                endTime = "18:45",
                fillHex = 0xFFE5BC63L,
                icon = BlockIcon.MUSIC,
                updateGoalLink = true,
                goalId = goal.id
            )
            val goalActs = repo.goalActivitiesFlow.first()
            assertEquals(1, goalActs.size)
            assertEquals(goal.id, goalActs.single().goalId)
            val linked = repo.upcomingActivitiesForDateFlow(dateKey).first().first { it.id == unlinked.id }
            assertEquals(goalActs.single().id, linked.activityId)
            assertEquals(goal.id, linked.goalId)
            assertNotNull(linked.scheduledActivityId)
            val linkedBlock = repo.scheduleBlocksForDateFlow(dateKey).first().first { it.id == linked.linkedBlockId }
            assertEquals(goalActs.single().id, linkedBlock.activityId)
            assertEquals(goal.id, linkedBlock.goalId)

            // Clear the goal link from the Timeline entry -> detaches Timeline & removes ScheduledActivity,
            // while preserving the reusable GoalActivity in the Goal Tree.
            val oldSaId = linked.scheduledActivityId!!
            repo.updateUpcomingActivity(
                dateKey = dateKey,
                activity = linked,
                newTitle = "Guitar Practice",
                startTime = "18:00",
                endTime = "18:45",
                fillHex = 0xFFE5BC63L,
                icon = BlockIcon.MUSIC,
                updateGoalLink = true,
                goalId = null
            )
            val detached = repo.upcomingActivitiesForDateFlow(dateKey).first().first { it.id == unlinked.id }
            assertNull(detached.goalId)
            assertNull(detached.activityId)
            assertNull(detached.scheduledActivityId)
            assertNull(db.goalTreeDao().getScheduledActivityById(oldSaId, ownerKey))
            assertEquals(1, repo.goalActivitiesFlow.first().size)
        } finally {
            db.close()
        }
    }

    @Test
    fun activityEditor_optionalGoalField_allowsNoneSelectionAndSubGoalSelection() {
        val l1 = GoalNode(id = "l1", title = "Study", parentGoalId = null, level = 1, fillHex = 0xFF8ABCE2L, icon = BlockIcon.BOOK, sortOrder = 0)
        val l2 = GoalNode(id = "l2", title = "Kotlin", parentGoalId = "l1", level = 2, fillHex = 0xFF9EAFF6L, icon = BlockIcon.CODE, sortOrder = 0)
        val savedGoalIds = mutableListOf<String?>()

        composeTestRule.setContent {
            SketchbookTheme {
                ActivityEditorScreen(
                    mode = ActivityEditorMode.Create,
                    goalNodes = listOf(l1, l2),
                    iconRepository = offlineIconRepo,
                    onSaveNewActivity = { _, _, _, _, _ -> },
                    onUpdateActivity = { _, _, _, _, _, _ -> },
                    onSaveNewActivityWithGoal = { _, _, _, _, _, goalId ->
                        savedGoalIds += goalId
                    },
                    onNavigateBack = {}
                )
            }
        }

        // Open optional Goal picker and verify Goal Tree options appear
        composeTestRule.onNodeWithTag("activity_editor_goal_field").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("activity_editor_goal_option_none").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("activity_editor_goal_option_l1").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("activity_editor_goal_option_l2").performScrollTo().assertIsDisplayed()

        // Pick L2 sub-goal directly
        composeTestRule.onNodeWithTag("activity_editor_goal_option_l2").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Kotlin").assertIsDisplayed()

        // Save activity with title
        composeTestRule.onNodeWithTag("activity_editor_title_input").performScrollTo().performTextInput("Coroutines lab")
        composeTestRule.onNodeWithTag("activity_editor_save_button").performClick()
        composeTestRule.waitForIdle()

        assertEquals(listOf("l2"), savedGoalIds)
    }

    @Test
    fun activityEditor_editModeWithDeletedGoal_gracefullyShowsNoGoalAssigned() {
        val orphanedActivity = UpcomingActivity(
            id = "a1",
            title = "Legacy Task (09:00)",
            durationLabel = "30m",
            progressFraction = 0.2f,
            fillHex = 0xFFE5BC63L,
            icon = BlockIcon.BOOK,
            isCompleted = false,
            linkedBlockId = null,
            goalId = "deleted_goal_id"
        )
        var updatedGoalId: String? = "SENTINEL"

        composeTestRule.setContent {
            SketchbookTheme {
                ActivityEditorScreen(
                    mode = ActivityEditorMode.Edit(orphanedActivity),
                    goalNodes = emptyList(),
                    iconRepository = offlineIconRepo,
                    onSaveNewActivity = { _, _, _, _, _ -> },
                    onUpdateActivity = { _, _, _, _, _, _ -> },
                    onUpdateActivityWithGoal = { _, _, _, _, _, _, goalId ->
                        updatedGoalId = goalId
                    },
                    onNavigateBack = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("activity_editor_goal_field").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("No goal assigned").assertIsDisplayed()
        composeTestRule.onNodeWithTag("activity_editor_save_button").performClick()
        composeTestRule.waitForIdle()
        assertNull(updatedGoalId)
    }

    @Test
    fun activityRowItem_showsSubtleBadgeOnlyForDirectExistingGoal() {
        val parent = GoalNode(id = "p1", title = "Career", parentGoalId = null, level = 1, fillHex = 0xFF8ABCE2L, icon = BlockIcon.BOOK, sortOrder = 0)
        val child = GoalNode(id = "c1", title = "Kotlin", parentGoalId = "p1", level = 2, fillHex = 0xFF9EAFF6L, icon = BlockIcon.CODE, sortOrder = 0)

        val unlinked = UpcomingActivity(
            id = "u1",
            title = "Walk Dog",
            durationLabel = "30m",
            progressFraction = 0.2f,
            fillHex = 0xFFE5BC63L,
            icon = BlockIcon.DUMBBELL,
            isCompleted = false,
            linkedBlockId = null,
            goalId = null
        )
        val linkedToChild = UpcomingActivity(
            id = "l1",
            title = "Write Tests",
            durationLabel = "45m",
            progressFraction = 0.4f,
            fillHex = 0xFF9EAFF6L,
            icon = BlockIcon.BOOK,
            isCompleted = false,
            linkedBlockId = null,
            goalId = child.id
        )
        val linkedToDeleted = UpcomingActivity(
            id = "d1",
            title = "Old Plan",
            durationLabel = "20m",
            progressFraction = 0.1f,
            fillHex = 0xFFD96B6BL,
            icon = BlockIcon.COFFEE,
            isCompleted = false,
            linkedBlockId = null,
            goalId = "missing_goal"
        )

        composeTestRule.setContent {
            SketchbookTheme {
                androidx.compose.foundation.layout.Column {
                    ActivityRowItem(unlinked, goalNodes = listOf(parent, child), onToggle = {}, onEdit = {}, onDelete = {})
                    ActivityRowItem(linkedToChild, goalNodes = listOf(parent, child), onToggle = {}, onEdit = {}, onDelete = {})
                    ActivityRowItem(linkedToDeleted, goalNodes = listOf(parent, child), onToggle = {}, onEdit = {}, onDelete = {})
                }
            }
        }

        // Unlinked and deleted-goal activities show NO badge
        composeTestRule.onNodeWithTag("activity_goal_badge_u1").assertDoesNotExist()
        composeTestRule.onNodeWithTag("activity_goal_badge_d1").assertDoesNotExist()

        // Linked-to-child activity shows ONLY the direct child goal badge (not parent "Career")
        composeTestRule.onNodeWithTag("activity_goal_badge_l1", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertContentDescriptionEquals("Goal: Kotlin")
    }
}
