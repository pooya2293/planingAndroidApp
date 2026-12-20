package com.example

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.DailyMetricsEntity
import com.example.data.local.DayMetricsEntity
import com.example.data.local.GoalActivityEntity
import com.example.data.local.GoalEntity
import com.example.data.local.GoalNodeEntity
import com.example.data.local.PendingSyncEntityType
import com.example.data.local.ScheduleBlockEntity
import com.example.data.local.ScheduledActivityEntity
import com.example.data.local.UpcomingActivityEntity
import com.example.data.local.WellnessDatabase
import com.example.data.model.BlockIcon
import com.example.data.model.GoalActivityStatus
import com.example.data.repository.FirestoreWellnessDataSource
import com.example.data.repository.GoalMutationResult
import com.example.data.repository.RemoteSnapshotBatch
import com.example.data.repository.RemoteWellnessInitialBundle
import com.example.data.repository.UserWellnessSettingsDoc
import com.example.data.repository.WellnessRepository
import com.example.icons.CachedSvgRecord
import com.example.icons.IconRemoteDataSource
import com.example.icons.IconSearchPage
import com.example.icons.IconSearchRepository
import com.example.icons.IconVectorCache
import com.example.ui.components.SemanticIconPickerSection
import com.example.ui.theme.SketchbookTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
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
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CustomIconPersistenceAndSyncTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: WellnessDatabase

    private val svgBody = """<path fill="none" stroke="currentColor" stroke-width="2" d="M4 12h16"/>"""

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, WellnessDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        IconVectorCache.init(context)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun newRepo(
        ownerKey: String,
        uid: String,
        dateKey: String,
        remote: FirestoreWellnessDataSource,
        database: WellnessDatabase = db
    ): WellnessRepository = WellnessRepository(
        dao = database.wellnessDao(),
        goalDao = database.goalTreeDao(),
        syncOutboxDao = database.syncOutboxDao(),
        todayKey = dateKey,
        ownerKey = ownerKey,
        firebaseUid = uid,
        remoteDataSource = remote
    )

    @Test
    fun scenario1_onlineAssignCustomIcon_persistsInRoomFirestoreAndSurvivesEviction() = runTest {
        val uid = "uid-icon-1"
        val ownerKey = "google:$uid"
        val dateKey = "2026-12-19"
        val remote = FakeIconSyncRemote(activeUid = uid)
        val repo = newRepo(ownerKey, uid, dateKey, remote)
        val customIcon = BlockIcon.iconify("lucide:flame-test-online")

        IconVectorCache.putRaw("lucide:flame-test-online", 24f, 24f, svgBody, pin = true)
        repo.ensureSeeded(dateKey)

        val goalId = (repo.createGoalNode("Health", null, 0xFF5C8CE8L, customIcon) as GoalMutationResult.Success).id
        val gAct = repo.createGoalActivity(
            goalId = goalId,
            title = "Morning Run",
            description = "5k",
            status = GoalActivityStatus.ACTIVE,
            fillHex = 0xFFE5BC63L,
            icon = customIcon,
            defaultDurationMins = 30
        )!!
        repo.scheduleGoalActivity(gAct, dateKey, "07:00", "07:30")

        // Browse >300 unpinned icons to simulate heavy catalog browsing.
        repeat(320) { i ->
            IconVectorCache.putRaw("mdi:browse-temp-$i", 24f, 24f, svgBody, pin = false)
        }
        IconVectorCache.flushToDisk()
        IconVectorCache.reloadFromDiskForTest(context)

        assertTrue(IconVectorCache.isPinned("lucide:flame-test-online"))
        assertNotNull(IconVectorCache.get("lucide:flame-test-online"))
        assertEquals(customIcon.key, db.goalTreeDao().getGoalActivityById(gAct.id, ownerKey)?.iconKey)
        assertEquals(customIcon.key, remote.goalActivities[gAct.id]?.iconKey)
        assertTrue(db.wellnessDao().getBlocksForDateOnce(ownerKey, dateKey).any { it.activityId == gAct.id && it.iconKey == customIcon.key })
        assertTrue(remote.scheduleBlocks.values.any { it.activityId == gAct.id && it.iconKey == customIcon.key })
        assertTrue(db.wellnessDao().getUpcomingActivitiesForDateOnce(ownerKey, dateKey).any { it.activityId == gAct.id && it.iconKey == customIcon.key })
        assertTrue(remote.upcomingActivities.values.any { it.activityId == gAct.id && it.iconKey == customIcon.key })
    }

    @Test
    fun scenario2_offlineAssignAndEditCustomIcon_savesLocallyAndQueuesAllEntitiesInOutbox() = runTest {
        val uid = "uid-icon-2"
        val ownerKey = "google:$uid"
        val dateKey = "2026-12-19"
        val remote = FakeIconSyncRemote(activeUid = uid)
        val repo = newRepo(ownerKey, uid, dateKey, remote)
        repo.ensureSeeded(dateKey)

        val initialIcon = BlockIcon.iconify("tabler:offline-guitar")
        val updatedIcon = BlockIcon.iconify("lucide:offline-trophy")
        IconVectorCache.putRaw("tabler:offline-guitar", 24f, 24f, svgBody, pin = true)
        IconVectorCache.putRaw("lucide:offline-trophy", 24f, 24f, svgBody, pin = true)

        // Go offline
        remote.failAllNetworkCalls = true

        val goalId = (repo.createGoalNode("Music", null, 0xFF8ABCE2L, initialIcon) as GoalMutationResult.Success).id
        val created = repo.createGoalActivity(
            goalId = goalId,
            title = "Practice Chords",
            description = "",
            status = GoalActivityStatus.ACTIVE,
            fillHex = 0xFF8ABCE2L,
            icon = initialIcon,
            defaultDurationMins = 45
        )!!
        val scheduled = repo.scheduleGoalActivity(created, dateKey, "18:00", "18:45")!!

        // Verify Room saved custom icon immediately across Goal Tree + Timeline
        assertEquals(initialIcon.key, db.goalTreeDao().getGoalActivityById(created.id, ownerKey)?.iconKey)
        assertTrue(db.wellnessDao().getBlocksForDateOnce(ownerKey, dateKey).any { it.scheduledActivityId == scheduled.id && it.iconKey == initialIcon.key })
        assertTrue(db.wellnessDao().getUpcomingActivitiesForDateOnce(ownerKey, dateKey).any { it.scheduledActivityId == scheduled.id && it.iconKey == initialIcon.key })

        // Edit icon while offline -> linked Timeline blocks/upcoming must update immediately
        repo.updateGoalActivity(
            activityId = created.id,
            title = "Practice Chords",
            description = "Updated",
            status = GoalActivityStatus.IN_PROGRESS,
            fillHex = 0xFFE5BC63L,
            icon = updatedIcon,
            defaultDurationMins = 45
        )
        assertEquals(updatedIcon.key, db.goalTreeDao().getGoalActivityById(created.id, ownerKey)?.iconKey)
        assertTrue(db.wellnessDao().getBlocksForDateOnce(ownerKey, dateKey).any { it.scheduledActivityId == scheduled.id && it.iconKey == updatedIcon.key })
        assertTrue(db.wellnessDao().getUpcomingActivitiesForDateOnce(ownerKey, dateKey).any { it.scheduledActivityId == scheduled.id && it.iconKey == updatedIcon.key })

        val pending = db.syncOutboxDao().getPendingChangesOnce(ownerKey)
        assertTrue(pending.any { it.entityType == PendingSyncEntityType.GOAL_ACTIVITY && it.entityId == created.id })
        assertTrue(pending.any { it.entityType == PendingSyncEntityType.SCHEDULED_ACTIVITY && it.entityId == scheduled.id })
        assertTrue(pending.any { it.entityType == PendingSyncEntityType.SCHEDULE_BLOCK })
        assertTrue(pending.any { it.entityType == PendingSyncEntityType.UPCOMING_ACTIVITY })
    }

    @Test
    fun scenario3_offlineAppRestart_preservesIconKeyAndCachedVectorOnDisk() = runTest {
        val dbName = "custom_icon_restart_test.db"
        context.deleteDatabase(dbName)
        val uid = "uid-icon-3"
        val ownerKey = "google:$uid"
        val dateKey = "2026-12-19"
        val customIcon = BlockIcon.iconify("lucide:offline-restart-star")
        IconVectorCache.putRaw("lucide:offline-restart-star", 24f, 24f, svgBody, pin = true)

        val remote = FakeIconSyncRemote(activeUid = uid, failAllNetworkCalls = true)
        val diskDb1 = Room.databaseBuilder(context, WellnessDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .build()
        val repo1 = newRepo(ownerKey, uid, dateKey, remote, diskDb1)
        val goalId = (repo1.createGoalNode("Skills", null, 0xFF8ABCE2L, customIcon) as GoalMutationResult.Success).id
        val gAct = repo1.createGoalActivity(
            goalId = goalId,
            title = "Sketching",
            description = "",
            status = GoalActivityStatus.ACTIVE,
            fillHex = 0xFFE5BC63L,
            icon = customIcon,
            defaultDurationMins = 30
        )!!
        repo1.scheduleGoalActivity(gAct, dateKey, "10:00", "10:30")

        // Simulate heavy browsing then full restart while offline
        repeat(290) { i ->
            IconVectorCache.putRaw("tabler:evict-candidate-$i", 24f, 24f, svgBody, pin = false)
        }
        IconVectorCache.flushToDisk()
        diskDb1.close()

        IconVectorCache.reloadFromDiskForTest(context)
        val diskDb2 = Room.databaseBuilder(context, WellnessDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .build()
        try {
            val repo2 = newRepo(ownerKey, uid, dateKey, remote, diskDb2)
            val restoredAct = repo2.goalActivitiesFlow.first().first { it.id == gAct.id }
            val restoredBlock = repo2.scheduleBlocksForDateFlow(dateKey).first().first { it.activityId == gAct.id }
            val restoredUpcoming = repo2.upcomingActivitiesForDateFlow(dateKey).first().first { it.activityId == gAct.id }

            assertEquals(customIcon.key, restoredAct.icon.key)
            assertEquals(customIcon.key, restoredBlock.icon.key)
            assertEquals(customIcon.key, restoredUpcoming.icon.key)
            assertNotNull(IconVectorCache.get("lucide:offline-restart-star"))
            assertTrue(IconVectorCache.isPinned("lucide:offline-restart-star"))
        } finally {
            diskDb2.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun scenario4_reconnectSync_pushesPendingCustomIconWithoutBeingOverwrittenByStaleRemoteDefault() = runTest {
        val uid = "uid-icon-4"
        val ownerKey = "google:$uid"
        val dateKey = "2026-12-19"
        val remote = FakeIconSyncRemote(activeUid = uid)
        val repo = newRepo(ownerKey, uid, dateKey, remote)
        repo.ensureSeeded(dateKey)

        // Create initial activity online with default BOOK icon
        val goalId = (repo.createGoalNode("Career", null, 0xFF8ABCE2L, BlockIcon.BOOK) as GoalMutationResult.Success).id
        val act = repo.createGoalActivity(
            goalId = goalId,
            title = "Write Specs",
            description = "",
            status = GoalActivityStatus.ACTIVE,
            fillHex = 0xFFE5BC63L,
            icon = BlockIcon.BOOK,
            defaultDurationMins = 60
        )!!
        repo.scheduleGoalActivity(act, dateKey, "09:00", "10:00")
        assertEquals("book", remote.goalActivities[act.id]?.iconKey)

        // Go offline and change icon to a custom Iconify icon
        remote.failAllNetworkCalls = true
        val customIcon = BlockIcon.iconify("lucide:rocket-sync-safe")
        IconVectorCache.putRaw("lucide:rocket-sync-safe", 24f, 24f, svgBody, pin = true)
        repo.updateGoalActivity(
            activityId = act.id,
            title = "Write Specs",
            description = "Offline icon change",
            status = GoalActivityStatus.IN_PROGRESS,
            fillHex = 0xFFE5BC63L,
            icon = customIcon,
            defaultDurationMins = 60
        )

        // Start realtime listeners and emit stale server docs with "book"
        repo.startRealtimeSync(this)
        remote.goalActivitiesFlow.emit(
            RemoteSnapshotBatch(
                items = listOf(remote.goalActivities[act.id]!!.copy(iconKey = "book")),
                hasPendingWrites = false,
                isFromCache = false
            )
        )
        remote.scheduleBlocksFlow.emit(
            RemoteSnapshotBatch(
                items = remote.scheduleBlocks.values.filter { it.activityId == act.id }.map { it.copy(iconKey = "book") },
                hasPendingWrites = false,
                isFromCache = false
            )
        )
        assertEquals(customIcon.key, db.goalTreeDao().getGoalActivityById(act.id, ownerKey)?.iconKey)

        // Reconnect & run initial sync (which reconciles bundle AND silently flushes outbox)
        remote.failAllNetworkCalls = false
        repo.ensureSeeded(dateKey)

        val syncState = repo.manualSyncUiStateFlow.first()
        assertFalse("Auto reconnect sync should not show manual sync indicator", syncState.isVisible)
        assertEquals(0, db.syncOutboxDao().getPendingChangesOnce(ownerKey).size)
        assertEquals(customIcon.key, db.goalTreeDao().getGoalActivityById(act.id, ownerKey)?.iconKey)
        assertEquals(customIcon.key, remote.goalActivities[act.id]?.iconKey)
        assertTrue(remote.scheduleBlocks.values.filter { it.activityId == act.id }.all { it.iconKey == customIcon.key })
        assertTrue(remote.upcomingActivities.values.filter { it.activityId == act.id }.all { it.iconKey == customIcon.key })
        repo.stopRealtimeSync()
    }

    @Test
    fun scenario5_multipleActivitiesAcrossUsers_preserveDistinctCustomIcons() = runTest {
        val uidA = "uid-multi-a"
        val ownerA = "google:$uidA"
        val uidB = "uid-multi-b"
        val ownerB = "google:$uidB"
        val dateKey = "2026-12-19"
        val remoteA = FakeIconSyncRemote(activeUid = uidA)
        val remoteB = FakeIconSyncRemote(activeUid = uidB)
        val repoA = newRepo(ownerA, uidA, dateKey, remoteA)
        val repoB = newRepo(ownerB, uidB, dateKey, remoteB)

        repoA.ensureSeeded(dateKey)
        repoB.ensureSeeded(dateKey)
        remoteA.failAllNetworkCalls = true

        val goalA = (repoA.createGoalNode("Life", null, 0xFF8ABCE2L, BlockIcon.BOOK) as GoalMutationResult.Success).id
        val icons = listOf(
            "Study" to BlockIcon.iconify("lucide:multi-brain"),
            "Run" to BlockIcon.iconify("tabler:multi-run"),
            "Cook" to BlockIcon.iconify("mdi:multi-cook"),
            "Sleep" to BlockIcon.iconify("lucide:multi-moon")
        )
        val createdIds = icons.mapIndexed { idx, (title, icon) ->
            IconVectorCache.putRaw(icon.iconifyId!!, 24f, 24f, svgBody, pin = true)
            val created = repoA.createGoalActivity(goalA, title, "", GoalActivityStatus.ACTIVE, 0xFFE5BC63L, icon, 30)!!
            val start = String.format("%02d:00", 8 + idx)
            val end = String.format("%02d:30", 8 + idx)
            repoA.scheduleGoalActivity(created, dateKey, start, end)
            created.id to icon.key
        }

        // User B remains isolated with zero rows from User A
        assertTrue(db.goalTreeDao().getAllGoalActivitiesOnce(ownerB).isEmpty())

        // Reconnect A and verify all 4 distinct icons synced cleanly
        remoteA.failAllNetworkCalls = false
        val syncRes = repoA.syncPendingChangesNow(showUiProgress = false)
        assertTrue(syncRes.isSuccess)
        createdIds.forEach { (id, expectedIconKey) ->
            assertEquals(expectedIconKey, db.goalTreeDao().getGoalActivityById(id, ownerA)?.iconKey)
            assertEquals(expectedIconKey, remoteA.goalActivities[id]?.iconKey)
            assertTrue(remoteA.scheduleBlocks.values.any { it.activityId == id && it.iconKey == expectedIconKey })
            assertTrue(remoteA.upcomingActivities.values.any { it.activityId == id && it.iconKey == expectedIconKey })
            assertNotNull(IconVectorCache.get(expectedIconKey))
        }
    }

    @Test
    fun selectingIconFromMoreDialog_completesVectorFetchEvenAfterImmediateClose() {
        val targetId = "lucide:delayed-dialog-icon"
        val slowRemote = object : IconRemoteDataSource {
            override suspend fun search(keyword: String, limit: Int): List<String> = emptyList()
            override suspend fun searchPage(keyword: String, limit: Int, start: Int): Result<IconSearchPage> =
                Result.success(IconSearchPage(listOf(targetId), 1, 0, limit))
            override suspend fun fetchCollectionIcons(prefix: String): Result<List<String>> =
                Result.success(if (prefix == "lucide") listOf(targetId) else emptyList())
            override suspend fun fetchVectors(prefix: String, names: List<String>): Map<String, CachedSvgRecord> {
                // Return empty during initial grid prefetch so selection triggers ensureVectorCached!
                return if (names.size == 1 && names[0] == "delayed-dialog-icon") {
                    delay(120L)
                    mapOf(targetId to CachedSvgRecord(24f, 24f, svgBody))
                } else emptyMap()
            }
        }
        val fakeRepo = IconSearchRepository(remoteDataSource = slowRemote)
        var pickedIcon by mutableStateOf(BlockIcon.BOOK)

        composeRule.setContent {
            SketchbookTheme {
                SemanticIconPickerSection(
                    selectedIcon = pickedIcon,
                    onSelectIcon = { pickedIcon = it },
                    accentColor = Color(0xFFE5BC63L),
                    testTagPrefix = "test_picker",
                    repository = fakeRepo
                )
            }
        }

        // Force fetchVectors(single) path by simulating prefetch missing -> immediate close on click
        composeRule.onNodeWithTag("test_picker_more_icons_button").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000) {
            runCatching {
                composeRule.onNodeWithTag("icon_browser_item_$targetId").assertExists()
                true
            }.getOrDefault(false)
        }
        composeRule.onNodeWithTag("icon_browser_item_$targetId").performClick()

        assertEquals(BlockIcon.iconify(targetId).key, pickedIcon.key)
        assertTrue(IconVectorCache.isPinned(targetId))
        composeRule.waitUntil(timeoutMillis = 3_000) {
            IconVectorCache.contains(targetId)
        }
        assertNotNull(IconVectorCache.get(targetId))
    }

    private class FakeIconSyncRemote(
        private val activeUid: String,
        var failAllNetworkCalls: Boolean = false
    ) : FirestoreWellnessDataSource {
        override val isEnabled: Boolean = true

        var settings: UserWellnessSettingsDoc? = null
        val dayMetrics = linkedMapOf<String, DayMetricsEntity>()
        val scheduleBlocks = linkedMapOf<String, ScheduleBlockEntity>()
        val upcomingActivities = linkedMapOf<String, UpcomingActivityEntity>()
        val goals = linkedMapOf<String, GoalEntity>()
        val goalNodes = linkedMapOf<String, GoalNodeEntity>()
        val goalActivities = linkedMapOf<String, GoalActivityEntity>()
        val scheduledActivities = linkedMapOf<String, ScheduledActivityEntity>()

        val scheduleBlocksFlow = MutableSharedFlow<RemoteSnapshotBatch<ScheduleBlockEntity>>(extraBufferCapacity = 4)
        val goalActivitiesFlow = MutableSharedFlow<RemoteSnapshotBatch<GoalActivityEntity>>(extraBufferCapacity = 4)

        private fun checkOnline(): Result<Unit>? =
            if (failAllNetworkCalls) Result.failure(IOException("Offline")) else null

        override fun verifyAuthenticatedUid(expectedUid: String): Result<String> =
            if (expectedUid == activeUid) Result.success(activeUid) else Result.failure(IllegalStateException("UID mismatch"))

        override suspend fun fetchInitialBundle(uid: String): Result<RemoteWellnessInitialBundle> {
            if (failAllNetworkCalls) return Result.failure(IOException("Offline"))
            return Result.success(
                RemoteWellnessInitialBundle(
                    settings = settings,
                    dayMetrics = dayMetrics.values.toList(),
                    scheduleBlocks = scheduleBlocks.values.toList(),
                    upcomingActivities = upcomingActivities.values.toList(),
                    goals = goals.values.toList(),
                    goalNodes = goalNodes.values.toList(),
                    goalActivities = goalActivities.values.toList(),
                    scheduledActivities = scheduledActivities.values.toList(),
                    isFromCache = false
                )
            )
        }

        override fun observeSettings(uid: String): Flow<RemoteSnapshotBatch<UserWellnessSettingsDoc>> = emptyFlow()
        override fun observeDayMetrics(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<DayMetricsEntity>> = emptyFlow()
        override fun observeScheduleBlocks(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<ScheduleBlockEntity>> = scheduleBlocksFlow
        override fun observeUpcomingActivities(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<UpcomingActivityEntity>> = emptyFlow()
        override fun observeGoals(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<GoalEntity>> = emptyFlow()
        override fun observeGoalNodes(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<GoalNodeEntity>> = emptyFlow()
        override fun observeGoalActivities(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<GoalActivityEntity>> = goalActivitiesFlow
        override fun observeScheduledActivities(uid: String, ownerKey: String): Flow<RemoteSnapshotBatch<ScheduledActivityEntity>> = emptyFlow()

        override suspend fun upsertSettings(
            uid: String,
            metrics: DailyMetricsEntity,
            defaultGoalTreeSeeded: Boolean,
            defaultScheduleSeeded: Boolean
        ): Result<Unit> {
            checkOnline()?.let { return it }
            settings = UserWellnessSettingsDoc(
                id = "main",
                userId = uid,
                streakDays = metrics.streakDays,
                earnedUsd = metrics.earnedUsd,
                bedtimeMins = metrics.bedtimeMins,
                locationName = metrics.locationName,
                weeklyHolidaysCsv = metrics.weeklyHolidaysCsv,
                streakDailyRequirement = metrics.streakDailyRequirement,
                waterMaxLiters = metrics.waterMaxLiters.toDouble(),
                caffeineMax = metrics.caffeineMax,
                cigMax = metrics.cigMax,
                defaultGoalTreeSeeded = defaultGoalTreeSeeded,
                defaultScheduleSeeded = defaultScheduleSeeded
            )
            return Result.success(Unit)
        }

        override suspend fun upsertDayMetrics(uid: String, list: List<DayMetricsEntity>): Result<Unit> {
            checkOnline()?.let { return it }
            list.forEach { dayMetrics[it.dateKey] = it }
            return Result.success(Unit)
        }

        override suspend fun upsertScheduleBlocks(uid: String, blocks: List<ScheduleBlockEntity>): Result<Unit> {
            checkOnline()?.let { return it }
            blocks.forEach { scheduleBlocks[it.id] = it }
            return Result.success(Unit)
        }

        override suspend fun deleteScheduleBlocks(uid: String, blockIds: List<String>): Result<Unit> {
            checkOnline()?.let { return it }
            blockIds.forEach { scheduleBlocks.remove(it) }
            return Result.success(Unit)
        }

        override suspend fun upsertUpcomingActivities(uid: String, activities: List<UpcomingActivityEntity>): Result<Unit> {
            checkOnline()?.let { return it }
            activities.forEach { upcomingActivities[it.id] = it }
            return Result.success(Unit)
        }

        override suspend fun deleteUpcomingActivities(uid: String, ids: List<String>): Result<Unit> {
            checkOnline()?.let { return it }
            ids.forEach { upcomingActivities.remove(it) }
            return Result.success(Unit)
        }

        override suspend fun upsertGoals(uid: String, goals: List<GoalEntity>): Result<Unit> {
            checkOnline()?.let { return it }
            goals.forEach { this.goals[it.id] = it }
            return Result.success(Unit)
        }

        override suspend fun upsertGoalNodes(uid: String, nodes: List<GoalNodeEntity>): Result<Unit> {
            checkOnline()?.let { return it }
            nodes.forEach { goalNodes[it.id] = it }
            return Result.success(Unit)
        }

        override suspend fun deleteGoalNodes(uid: String, ids: List<String>): Result<Unit> {
            checkOnline()?.let { return it }
            ids.forEach { goalNodes.remove(it) }
            return Result.success(Unit)
        }

        override suspend fun upsertGoalActivities(uid: String, activities: List<GoalActivityEntity>): Result<Unit> {
            checkOnline()?.let { return it }
            activities.forEach { goalActivities[it.id] = it }
            return Result.success(Unit)
        }

        override suspend fun upsertScheduledActivities(uid: String, scheduled: List<ScheduledActivityEntity>): Result<Unit> {
            checkOnline()?.let { return it }
            scheduled.forEach { scheduledActivities[it.id] = it }
            return Result.success(Unit)
        }

        override suspend fun deleteScheduledActivities(uid: String, ids: List<String>): Result<Unit> {
            checkOnline()?.let { return it }
            ids.forEach { scheduledActivities.remove(it) }
            return Result.success(Unit)
        }
    }
}
