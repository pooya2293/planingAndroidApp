package com.example

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.widget.FrameLayout
import android.widget.TextView
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AuthSessionEntity
import com.example.data.local.DailyMetricsEntity
import com.example.data.local.ScheduleBlockEntity
import com.example.data.local.WellnessDatabase
import com.example.data.model.BlockExecutionStatus
import com.example.data.model.BlockIcon
import com.example.data.model.ClockPeriod
import com.example.data.repository.PlaceholderAiCoachRepository
import com.example.data.repository.WellnessRepository
import com.example.notifications.AlarmSpecKind
import com.example.notifications.AndroidSchedulePromptBridge
import com.example.notifications.ScheduleAlarmReceiver
import com.example.notifications.ScheduleNotificationChannels
import com.example.notifications.ScheduleNotificationScheduler
import com.example.ui.viewmodel.WellnessViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FocusEndNotificationTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var app: Application
    private lateinit var db: WellnessDatabase
    private lateinit var repo: WellnessRepository
    private lateinit var notificationManager: NotificationManager
    private lateinit var alarmManager: AlarmManager

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        app = ApplicationProvider.getApplicationContext()
        Shadows.shadowOf(app).grantPermissions(
            Manifest.permission.POST_NOTIFICATIONS,
            Manifest.permission.USE_FULL_SCREEN_INTENT
        )
        app.getSharedPreferences("schedule_alarm_registry", Context.MODE_PRIVATE).edit().clear().commit()

        db = Room.inMemoryDatabaseBuilder(app, WellnessDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()
        setDatabaseSingleton(db)
        repo = WellnessRepository(dao = db.wellnessDao(), goalDao = db.goalTreeDao())

        notificationManager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        alarmManager = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        notificationManager.cancelAll()
    }

    @After
    fun tearDown() {
        notificationManager.cancelAll()
        db.close()
        setDatabaseSingleton(null)
        Dispatchers.resetMain()
    }

    private fun setDatabaseSingleton(instance: WellnessDatabase?) {
        val field = WellnessDatabase::class.java.getDeclaredField("INSTANCE")
        field.isAccessible = true
        field.set(null, instance)
    }

    private suspend fun seedActiveBlock(
        dateKey: String,
        blockId: String = "block-1",
        startTime: String = "09:00",
        endTime: String = "10:00",
        label: String = "Deep Study",
        endPromptSent: Boolean = false,
        ownerKey: String = "default"
    ) {
        val dao = db.wellnessDao()
        dao.upsertMetrics(
            DailyMetricsEntity(
                id = 1,
                calories = 0,
                proteinGrams = 0,
                waterLiters = 0f,
                waterMaxLiters = 2.5f,
                caffeineCount = 0,
                caffeineMax = 3,
                cigCount = 0,
                cigMax = 5,
                streakDays = 0,
                earnedUsd = 0.0,
                bedtimeMins = 22 * 60 + 30,
                locationName = "Tehran",
                activeQuickLogIdsCsv = "CIG,CAFFEINE,WATER",
                habitCountsCsv = "",
                ownerKey = ownerKey
            )
        )
        dao.insertScheduleBlocks(
            listOf(
                ScheduleBlockEntity(
                    id = blockId,
                    dateKey = dateKey,
                    periodName = ClockPeriod.AM.name,
                    startTime = startTime,
                    endTime = endTime,
                    label = label,
                    fillHex = 0xFF8ABCE2L,
                    iconKey = BlockIcon.BOOK.key,
                    isCompleted = false,
                    sortOrder = 0,
                    executionStatus = BlockExecutionStatus.IN_PROGRESS.name,
                    focusStartedAtMillis = 1_000L,
                    startPromptSent = true,
                    endPromptSent = endPromptSent,
                    ownerKey = ownerKey
                )
            )
        )
    }

    @Test
    fun endWarningFiresAt60sBeforeEnd_postsPersistentLockscreenNotificationWithAll4Actions() = runTest(testDispatcher) {
        val today = LocalDate.now()
        val dk = today.toString()
        val zone = ZoneId.systemDefault()
        seedActiveBlock(dateKey = dk, blockId = "b-60s", startTime = "09:00", endTime = "10:00")

        val blocks = repo.getScheduleBlocksForDatesOnce(listOf(dk))[dk].orEmpty()
        val endEpoch = ScheduleNotificationScheduler.blockMinsToEpochMillis(today, 10 * 60, zone)
        val specs = ScheduleNotificationScheduler.computeNextAlarmSpecs(
            nowMillis = endEpoch - 300_000L,
            zoneId = zone,
            todayKey = dk,
            tomorrowKey = today.plusDays(1).toString(),
            blocksByDate = mapOf(dk to blocks)
        )
        val endSpec = specs.firstOrNull { it.kind == AlarmSpecKind.END_WARNING && it.blockId == "b-60s" }
        assertNotNull(endSpec)
        assertEquals(endEpoch - 60_000L, endSpec!!.triggerAtEpochMillis)

        val triggerAt = endEpoch - 60_000L
        val receiver = ScheduleAlarmReceiver()
        receiver.handleAction(
            appCtx = app,
            repo = repo,
            action = ScheduleNotificationChannels.ACTION_TRIGGER_END,
            blockId = "b-60s",
            dateKey = dk,
            intent = Intent(ScheduleNotificationChannels.ACTION_TRIGGER_END),
            nowMillis = triggerAt
        )

        val notifId = ScheduleNotificationChannels.endNotificationId("b-60s")
        val shadowNm = Shadows.shadowOf(notificationManager)
        val posted = shadowNm.getNotification(notifId)
        assertNotNull(posted)

        // Persistent, lock-screen visible, and attaches fullScreenIntent like start notification
        assertTrue((posted!!.flags and Notification.FLAG_ONGOING_EVENT) != 0)
        assertFalse((posted.flags and Notification.FLAG_AUTO_CANCEL) != 0)
        assertEquals(Notification.VISIBILITY_PUBLIC, posted.visibility)
        assertNotNull(posted.deleteIntent)
        ScheduleNotificationChannels.showActivityStartNotification(
            context = app,
            blockId = "b-start-parity",
            blockLabel = "Start Parity",
            startTime = "08:00",
            endTime = "08:30",
            dateKey = dk
        )
        val startPosted = shadowNm.getNotification(ScheduleNotificationChannels.startNotificationId("b-start-parity"))
        assertNotNull(startPosted)
        assertEquals(startPosted!!.fullScreenIntent != null, posted.fullScreenIntent != null)
        if (posted.fullScreenIntent != null) {
            val fullScreenIntent = Shadows.shadowOf(posted.fullScreenIntent).savedIntent
            assertEquals(ScheduleNotificationChannels.PROMPT_END, fullScreenIntent.getStringExtra(ScheduleNotificationChannels.EXTRA_PROMPT_TYPE))
            assertEquals("b-60s", fullScreenIntent.getStringExtra(ScheduleNotificationChannels.EXTRA_BLOCK_ID))
        }

        // Verify all 4 direct actions (Complete, +15m, +30m, +60m) in expanded & heads-up RemoteViews
        val expanded = posted.bigContentView.apply(app, FrameLayout(app))
        val completeBtn = expanded.findViewById<TextView>(R.id.btn_end_complete)
        val ext15Btn = expanded.findViewById<TextView>(R.id.btn_end_extend_15)
        val ext30Btn = expanded.findViewById<TextView>(R.id.btn_end_extend_30)
        val ext60Btn = expanded.findViewById<TextView>(R.id.btn_end_extend_60)
        assertEquals("Complete", completeBtn.text.toString())
        assertEquals("+15m", ext15Btn.text.toString())
        assertEquals("+30m", ext30Btn.text.toString())
        assertEquals("+60m", ext60Btn.text.toString())
        assertTrue(completeBtn.hasOnClickListeners())
        assertTrue(ext15Btn.hasOnClickListeners())
        assertTrue(ext30Btn.hasOnClickListeners())
        assertTrue(ext60Btn.hasOnClickListeners())

        // Duplicate trigger does NOT reset deadline
        val firstDeadline = ScheduleNotificationScheduler.getEndPromptDeadline(app, dk, "b-60s")
        assertEquals(triggerAt + 120_000L, firstDeadline)

        receiver.handleAction(
            appCtx = app,
            repo = repo,
            action = ScheduleNotificationChannels.ACTION_TRIGGER_END,
            blockId = "b-60s",
            dateKey = dk,
            intent = Intent(ScheduleNotificationChannels.ACTION_TRIGGER_END),
            nowMillis = triggerAt + 30_000L
        )
        assertEquals(firstDeadline, ScheduleNotificationScheduler.getEndPromptDeadline(app, dk, "b-60s"))

        // Timeout alarm is scheduled for triggerAt + 120s
        val shadowAlarm = Shadows.shadowOf(alarmManager)
        val timeoutAlarm = shadowAlarm.scheduledAlarms.firstOrNull {
            Shadows.shadowOf(it.operation).savedIntent.action == ScheduleNotificationChannels.ACTION_END_TIMEOUT_AUTO_FINISH
        }
        assertNotNull(timeoutAlarm)
        assertEquals(triggerAt + 120_000L, timeoutAlarm!!.triggerAtTime)
    }

    @Test
    fun finishActionCompletesBlock_cancelsNotificationAndTimeoutAlarm() = runTest(testDispatcher) {
        val dk = LocalDate.now().toString()
        seedActiveBlock(dateKey = dk, blockId = "b-finish")
        val receiver = ScheduleAlarmReceiver()

        receiver.handleAction(
            appCtx = app,
            repo = repo,
            action = ScheduleNotificationChannels.ACTION_TRIGGER_END,
            blockId = "b-finish",
            dateKey = dk,
            intent = Intent(ScheduleNotificationChannels.ACTION_TRIGGER_END),
            nowMillis = 1_000_000L
        )
        assertNotNull(Shadows.shadowOf(notificationManager).getNotification(ScheduleNotificationChannels.endNotificationId("b-finish")))

        receiver.handleAction(
            appCtx = app,
            repo = repo,
            action = ScheduleNotificationChannels.ACTION_FINISH_NOW,
            blockId = "b-finish",
            dateKey = dk,
            intent = Intent(ScheduleNotificationChannels.ACTION_FINISH_NOW),
            nowMillis = 1_020_000L
        )

        val updated = repo.getBlockOnce("b-finish")!!
        assertTrue(updated.isCompleted)
        assertEquals(BlockExecutionStatus.COMPLETED, updated.effectiveStatus)
        assertNull(ScheduleNotificationScheduler.getEndPromptDeadline(app, dk, "b-finish"))
        assertNull(Shadows.shadowOf(notificationManager).getNotification(ScheduleNotificationChannels.endNotificationId("b-finish")))
        val remainingTimeout = Shadows.shadowOf(alarmManager).scheduledAlarms.firstOrNull {
            Shadows.shadowOf(it.operation).savedIntent.action == ScheduleNotificationChannels.ACTION_END_TIMEOUT_AUTO_FINISH
        }
        assertNull(remainingTimeout)
    }

    @Test
    fun extendActions_15_30_60_cancelAutoFinishAndScheduleNew60sWarning() = runTest(testDispatcher) {
        val today = LocalDate.now()
        val dk = today.toString()
        val zone = ZoneId.systemDefault()
        seedActiveBlock(dateKey = dk, blockId = "b-ext", startTime = "09:00", endTime = "10:00")
        val receiver = ScheduleAlarmReceiver()

        // Test +15m, then +30m, then +60m sequentially
        for ((addMins, expectedEnd) in listOf(15 to "10:15", 30 to "10:45", 60 to "11:45")) {
            receiver.handleAction(
                appCtx = app,
                repo = repo,
                action = ScheduleNotificationChannels.ACTION_TRIGGER_END,
                blockId = "b-ext",
                dateKey = dk,
                intent = Intent(ScheduleNotificationChannels.ACTION_TRIGGER_END),
                nowMillis = 2_000_000L
            )
            assertNotNull(ScheduleNotificationScheduler.getEndPromptDeadline(app, dk, "b-ext"))

            val extIntent = Intent(ScheduleNotificationChannels.ACTION_EXTEND_ACTIVITY).apply {
                putExtra(ScheduleNotificationChannels.EXTRA_EXTEND_MINUTES, addMins)
            }
            receiver.handleAction(
                appCtx = app,
                repo = repo,
                action = ScheduleNotificationChannels.ACTION_EXTEND_ACTIVITY,
                blockId = "b-ext",
                dateKey = dk,
                intent = extIntent,
                nowMillis = 2_010_000L
            )

            val updated = repo.getBlockOnce("b-ext")!!
            assertEquals(expectedEnd, updated.end)
            assertFalse(updated.isCompleted)
            assertFalse(updated.endPromptSent)
            assertEquals(BlockExecutionStatus.IN_PROGRESS, updated.effectiveStatus)
            assertNull(ScheduleNotificationScheduler.getEndPromptDeadline(app, dk, "b-ext"))
            assertNull(Shadows.shadowOf(notificationManager).getNotification(ScheduleNotificationChannels.endNotificationId("b-ext")))

            val timeoutAfterExtend = Shadows.shadowOf(alarmManager).scheduledAlarms.firstOrNull {
                Shadows.shadowOf(it.operation).savedIntent.action == ScheduleNotificationChannels.ACTION_END_TIMEOUT_AUTO_FINISH
            }
            assertNull(timeoutAfterExtend)

            val newEndEpoch = ScheduleNotificationScheduler.blockMinsToEpochMillis(today, updated.endMins, zone)
            val specs = ScheduleNotificationScheduler.computeNextAlarmSpecs(
                nowMillis = 2_010_000L,
                zoneId = zone,
                todayKey = dk,
                tomorrowKey = today.plusDays(1).toString(),
                blocksByDate = mapOf(dk to listOf(updated))
            )
            val nextWarning = specs.firstOrNull { it.kind == AlarmSpecKind.END_WARNING && it.blockId == "b-ext" }
            assertNotNull(nextWarning)
            assertEquals(newEndEpoch - 60_000L, nextWarning!!.triggerAtEpochMillis)
        }
    }

    @Test
    fun timeout120s_autoCompletesBlockAndClearsNotification() = runTest(testDispatcher) {
        val dk = LocalDate.now().toString()
        seedActiveBlock(dateKey = dk, blockId = "b-timeout")
        val receiver = ScheduleAlarmReceiver()

        receiver.handleAction(
            appCtx = app,
            repo = repo,
            action = ScheduleNotificationChannels.ACTION_TRIGGER_END,
            blockId = "b-timeout",
            dateKey = dk,
            intent = Intent(ScheduleNotificationChannels.ACTION_TRIGGER_END),
            nowMillis = 5_000_000L
        )

        receiver.handleAction(
            appCtx = app,
            repo = repo,
            action = ScheduleNotificationChannels.ACTION_END_TIMEOUT_AUTO_FINISH,
            blockId = "b-timeout",
            dateKey = dk,
            intent = Intent(ScheduleNotificationChannels.ACTION_END_TIMEOUT_AUTO_FINISH),
            nowMillis = 5_120_000L
        )

        val completed = repo.getBlockOnce("b-timeout")!!
        assertTrue(completed.isCompleted)
        assertEquals(BlockExecutionStatus.COMPLETED, completed.effectiveStatus)
        assertNull(ScheduleNotificationScheduler.getEndPromptDeadline(app, dk, "b-timeout"))
        assertNull(Shadows.shadowOf(notificationManager).getNotification(ScheduleNotificationChannels.endNotificationId("b-timeout")))
    }

    @Test
    fun dismissalDuringActiveWindow_repostsPersistentNotification() = runTest(testDispatcher) {
        val dk = LocalDate.now().toString()
        seedActiveBlock(dateKey = dk, blockId = "b-dismiss")
        val receiver = ScheduleAlarmReceiver()
        val now = System.currentTimeMillis()

        receiver.handleAction(
            appCtx = app,
            repo = repo,
            action = ScheduleNotificationChannels.ACTION_TRIGGER_END,
            blockId = "b-dismiss",
            dateKey = dk,
            intent = Intent(ScheduleNotificationChannels.ACTION_TRIGGER_END),
            nowMillis = now
        )
        notificationManager.cancel(ScheduleNotificationChannels.endNotificationId("b-dismiss"))
        assertNull(Shadows.shadowOf(notificationManager).getNotification(ScheduleNotificationChannels.endNotificationId("b-dismiss")))

        receiver.handleAction(
            appCtx = app,
            repo = repo,
            action = ScheduleNotificationChannels.ACTION_END_NOTIFICATION_DISMISSED,
            blockId = "b-dismiss",
            dateKey = dk,
            intent = Intent(ScheduleNotificationChannels.ACTION_END_NOTIFICATION_DISMISSED),
            nowMillis = now + 10_000L
        )
        val reposted = Shadows.shadowOf(notificationManager).getNotification(ScheduleNotificationChannels.endNotificationId("b-dismiss"))
        assertNotNull(reposted)
        assertNull(reposted!!.fullScreenIntent)
    }

    @Test
    fun syncFromDatabase_restoresActiveNotificationOnRestartAndAutoCompletesExpiredDeadlines() = runTest(testDispatcher) {
        val dk = LocalDate.now().toString()
        val testOwner = "local:test-local"
        db.wellnessDao().upsertAuthSession(
            AuthSessionEntity(
                id = 1,
                mode = "LOCAL",
                activeLocalAccountId = "test-local",
                activeGoogleUid = null,
                googleAvatarOverrideUri = null,
                googleUsernameOverride = null
            )
        )
        seedActiveBlock(dateKey = dk, blockId = "b-active-boot", endPromptSent = true, ownerKey = testOwner)
        seedActiveBlock(dateKey = dk, blockId = "b-expired-boot", endPromptSent = true, ownerKey = testOwner)

        val now = System.currentTimeMillis()
        // Future deadline (should restore notification and reschedule timeout)
        ScheduleNotificationScheduler.recordEndPromptDeadline(app, dk, "b-active-boot", now + 75_000L)
        // Expired deadline while device was off (should immediately auto-complete)
        ScheduleNotificationScheduler.recordEndPromptDeadline(app, dk, "b-expired-boot", now - 5_000L)

        ScheduleNotificationScheduler.syncFromDatabase(app)

        assertNotNull(Shadows.shadowOf(notificationManager).getNotification(ScheduleNotificationChannels.endNotificationId("b-active-boot")))
        assertNull(Shadows.shadowOf(notificationManager).getNotification(ScheduleNotificationChannels.endNotificationId("b-expired-boot")))
        assertFalse(db.wellnessDao().getBlockById(testOwner, "b-active-boot")!!.isCompleted)
        assertTrue(db.wellnessDao().getBlockById(testOwner, "b-expired-boot")!!.isCompleted)
        assertNull(ScheduleNotificationScheduler.getEndPromptDeadline(app, dk, "b-expired-boot"))
    }

    @Test
    fun foregroundViewModel_postsNativeNotificationAt60sAndClearsWhenExtended() = runTest(testDispatcher) {
        val today = LocalDate.now()
        val dk = today.toString()
        val zone = ZoneId.systemDefault()
        seedActiveBlock(dateKey = dk, blockId = "b-fg", startTime = "09:00", endTime = "10:00")

        val vm = WellnessViewModel(
            repository = repo,
            aiRepository = PlaceholderAiCoachRepository(),
            initialToday = today,
            enableClockTicker = false,
            promptBridge = AndroidSchedulePromptBridge(app)
        )
        val collectJob = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        val endEpoch = ScheduleNotificationScheduler.blockMinsToEpochMillis(today, 10 * 60, zone)
        vm.evaluateSchedulingForTest(today.atTime(9, 59, 0), endEpoch - 60_000L)
        advanceUntilIdle()

        // Native notification AND in-app overlay are both active, and 120s deadline is persisted
        assertNotNull(vm.uiState.value.activeEndPrompt)
        assertNotNull(Shadows.shadowOf(notificationManager).getNotification(ScheduleNotificationChannels.endNotificationId("b-fg")))
        assertEquals(
            (endEpoch - 60_000L) + 120_000L,
            ScheduleNotificationScheduler.getEndPromptDeadline(app, dk, "b-fg")
        )

        // Extending +60m from in-app clears native notification & timeout
        vm.openEndContinue()
        vm.requestExtendMinutes(60)
        vm.confirmExtendActivity()
        advanceUntilIdle()

        assertNull(vm.uiState.value.activeEndPrompt)
        assertNull(Shadows.shadowOf(notificationManager).getNotification(ScheduleNotificationChannels.endNotificationId("b-fg")))
        assertNull(ScheduleNotificationScheduler.getEndPromptDeadline(app, dk, "b-fg"))
        assertEquals("11:00", repo.getBlockOnce("b-fg")!!.end)

        collectJob.cancel()
    }
}
