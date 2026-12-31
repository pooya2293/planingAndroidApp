package com.example

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.core.app.NotificationCompat
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.focus.FocusTimeClock
import com.example.data.local.AuthSessionEntity
import com.example.data.local.ScheduleBlockEntity
import com.example.data.local.WellnessDatabase
import com.example.data.model.BlockExecutionStatus
import com.example.data.model.BlockIcon
import com.example.data.model.ClockPeriod
import com.example.data.repository.NoOpFirestoreWellnessDataSource
import com.example.data.repository.PlaceholderAiCoachRepository
import com.example.data.repository.WellnessRepository
import com.example.notifications.AndroidSchedulePromptBridge
import com.example.notifications.ScheduleAlarmReceiver
import com.example.notifications.ScheduleNotificationChannels
import com.example.notifications.ScheduleNotificationScheduler
import com.example.ui.components.FocusEndTopAlertBanner
import com.example.ui.components.FocusEndTopAlertState
import com.example.ui.theme.SketchbookTheme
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class FocusEndTopAlertAndCountdownTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var app: Application
    private lateinit var notificationManager: NotificationManager
    private lateinit var prevTz: TimeZone

    private val date = LocalDate.of(2026, 12, 31)
    private val dk = "2026-12-31"
    private val zone = ZoneId.of("UTC")
    private val ownerKey = "google:uid-top-alert"

    private class FakeClock(
        var wallMs: Long,
        var elapsedMs: Long,
        var boot: Int? = 11
    ) : FocusTimeClock {
        override fun wallTimeMs(): Long = wallMs
        override fun elapsedRealtimeMs(): Long = elapsedMs
        override fun bootCount(): Int? = boot
        fun advance(deltaMs: Long) {
            wallMs += deltaMs
            elapsedMs += deltaMs
        }
    }

    @Before
    fun setUp() {
        prevTz = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        Dispatchers.setMain(testDispatcher)
        app = ApplicationProvider.getApplicationContext()
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notificationManager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.cancelAll()
        app.getSharedPreferences("schedule_alarm_registry", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @After
    fun tearDown() {
        notificationManager.cancelAll()
        Dispatchers.resetMain()
        TimeZone.setDefault(prevTz)
    }

    private fun createInMemoryDb(): WellnessDatabase =
        Room.inMemoryDatabaseBuilder(app, WellnessDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()

    private suspend fun seedActiveBlockAndSession(
        repo: WellnessRepository,
        db: WellnessDatabase,
        clock: FakeClock,
        blockId: String,
        label: String = "Deep Focus",
        startMins: Int = 600,
        endMins: Int = 630
    ) {
        val startStr = "%02d:%02d".format(startMins / 60, startMins % 60)
        val endStr = "%02d:%02d".format(endMins / 60, endMins % 60)
        db.wellnessDao().insertScheduleBlocks(
            listOf(
                ScheduleBlockEntity(
                    id = blockId,
                    dateKey = dk,
                    periodName = "AM",
                    startTime = startStr,
                    endTime = endStr,
                    label = label,
                    fillHex = 0xFFC7E8C2L,
                    iconKey = "book",
                    isCompleted = false,
                    sortOrder = 0,
                    executionStatus = BlockExecutionStatus.SCHEDULED.name,
                    ownerKey = ownerKey
                )
            )
        )
        repo.startFocusSession(blockId, clock.wallMs)
    }

    @Test
    fun swipeLeft_dismissesTopAlert_withoutCancellingSystemNotificationOrTriggeringSessionActions() = runTest(testDispatcher) {
        val blockId = "b-swipe-left"
        ScheduleNotificationChannels.showActivityEndNotification(
            context = app,
            blockId = blockId,
            blockLabel = "Deep Focus",
            startTime = "10:00",
            endTime = "10:30",
            dateKey = dk,
            ownerKey = ownerKey,
            remainingFocusMs = 15_000L,
            targetEndWallMs = 1_015_000L,
            isPaused = false,
            elapsedRealtimeMs = 5_000L,
            nowWallMs = 1_000_000L
        )
        val notifId = ScheduleNotificationChannels.endNotificationId(blockId)
        assertNotNull(Shadows.shadowOf(notificationManager).getNotification(notifId))

        var alertState by mutableStateOf<FocusEndTopAlertState?>(
            FocusEndTopAlertState(
                warningKey = "sess-1|1800000",
                dateKey = dk,
                blockId = blockId,
                blockLabel = "Deep Focus",
                remainingSeconds = 45,
                remainingFocusMs = 45_000L,
                isPaused = false,
                isFinalWindow = false
            )
        )
        var dismissCount = 0

        composeTestRule.setContent {
            SketchbookTheme {
                FocusEndTopAlertBanner(
                    state = alertState,
                    onDismiss = {
                        dismissCount++
                        alertState = null
                    }
                )
            }
        }

        composeTestRule.onNodeWithTag("focus_end_top_alert").assertIsDisplayed()
        composeTestRule.onNodeWithTag("focus_end_top_alert_countdown", useUnmergedTree = true)
            .assertTextEquals("45 seconds remaining")

        composeTestRule.onNodeWithTag("focus_end_top_alert").performTouchInput {
            swipeLeft()
        }
        composeTestRule.waitForIdle()
        composeTestRule.waitUntil(timeoutMillis = 2_000L) { dismissCount == 1 }

        assertEquals(1, dismissCount)
        assertNull(alertState)
        assertTrue(composeTestRule.onAllNodesWithTag("focus_end_top_alert").fetchSemanticsNodes().isEmpty())

        // System notification MUST remain active in the shade with ongoing flag
        val stillPosted = Shadows.shadowOf(notificationManager).getNotification(notifId)
        assertNotNull(stillPosted)
        assertTrue((stillPosted!!.flags and Notification.FLAG_ONGOING_EVENT) != 0)
    }

    @Test
    fun swipeRight_dismissesTopAlert_withoutCancellingSystemNotification() {
        val blockId = "b-swipe-right"
        ScheduleNotificationChannels.showActivityEndNotification(
            context = app,
            blockId = blockId,
            blockLabel = "Reading",
            startTime = "10:00",
            endTime = "10:30",
            dateKey = dk,
            ownerKey = ownerKey,
            remainingFocusMs = 12_000L,
            targetEndWallMs = 1_012_000L,
            isPaused = false,
            elapsedRealtimeMs = 2_000L,
            nowWallMs = 1_000_000L
        )
        val notifId = ScheduleNotificationChannels.endNotificationId(blockId)
        assertNotNull(Shadows.shadowOf(notificationManager).getNotification(notifId))

        var alertState by mutableStateOf<FocusEndTopAlertState?>(
            FocusEndTopAlertState(
                warningKey = "sess-2|1800000",
                dateKey = dk,
                blockId = blockId,
                blockLabel = "Reading",
                remainingSeconds = 12,
                remainingFocusMs = 12_000L,
                isPaused = false,
                isFinalWindow = true
            )
        )
        var dismissed = false

        composeTestRule.setContent {
            SketchbookTheme {
                FocusEndTopAlertBanner(
                    state = alertState,
                    onDismiss = {
                        dismissed = true
                        alertState = null
                    }
                )
            }
        }

        composeTestRule.onNodeWithTag("focus_end_top_alert").assertIsDisplayed()
        composeTestRule.onNodeWithTag("focus_end_top_alert").performTouchInput {
            swipeRight()
        }
        composeTestRule.waitForIdle()
        composeTestRule.waitUntil(timeoutMillis = 2_000L) { dismissed }

        assertTrue(dismissed)
        assertNull(alertState)
        assertNotNull(Shadows.shadowOf(notificationManager).getNotification(notifId))
    }

    @Test
    fun systemNotification_usesNativeChronometerCountdown_andFreezesOnPauseAndResumesCorrectly() {
        val blockId = "b-notif-chrono"
        val notifId = ScheduleNotificationChannels.endNotificationId(blockId)

        // Running with 15s left
        ScheduleNotificationChannels.showActivityEndNotification(
            context = app,
            blockId = blockId,
            blockLabel = "Coding",
            startTime = "10:00",
            endTime = "10:30",
            dateKey = dk,
            ownerKey = ownerKey,
            remainingFocusMs = 15_000L,
            targetEndWallMs = 1_015_000L,
            isPaused = false,
            elapsedRealtimeMs = 10_000L,
            nowWallMs = 1_000_000L
        )
        val runningPosted = Shadows.shadowOf(notificationManager).getNotification(notifId)
        assertNotNull(runningPosted)
        assertTrue(runningPosted!!.extras.getBoolean(NotificationCompat.EXTRA_SHOW_CHRONOMETER))
        assertTrue(runningPosted.extras.getBoolean(NotificationCompat.EXTRA_CHRONOMETER_COUNT_DOWN))
        assertEquals(1_015_000L, runningPosted.`when`)
        assertTrue((runningPosted.flags and Notification.FLAG_ONGOING_EVENT) != 0)

        val runningCompact = runningPosted.contentView.apply(app, FrameLayout(app))
        val runningChrono = runningCompact.findViewById<Chronometer>(R.id.notif_end_chronometer)
        val runningPausedTv = runningCompact.findViewById<TextView>(R.id.notif_end_countdown_paused)
        assertEquals(View.VISIBLE, runningChrono.visibility)
        assertEquals(View.GONE, runningPausedTv.visibility)
        assertEquals(25_000L, runningChrono.base)
        assertTrue(runningChrono.isCountDown)

        // Pause at 12s remaining -> chronometer stops, paused static text shows frozen 12s
        ScheduleNotificationChannels.updateActivityEndNotificationIfActive(
            context = app,
            blockId = blockId,
            blockLabel = "Coding",
            startTime = "10:00",
            endTime = "10:30",
            dateKey = dk,
            remainingFocusMs = 12_000L,
            targetEndWallMs = null,
            isPaused = true,
            ownerKey = ownerKey,
            elapsedRealtimeMs = 13_000L,
            nowWallMs = 1_003_000L
        )
        val pausedPosted = Shadows.shadowOf(notificationManager).getNotification(notifId)
        assertNotNull(pausedPosted)
        assertFalse(pausedPosted!!.extras.getBoolean(NotificationCompat.EXTRA_SHOW_CHRONOMETER))
        val pausedExpanded = pausedPosted.bigContentView.apply(app, FrameLayout(app))
        assertEquals(View.GONE, pausedExpanded.findViewById<Chronometer>(R.id.notif_end_chronometer).visibility)
        val pausedText = pausedExpanded.findViewById<TextView>(R.id.notif_end_countdown_paused)
        assertEquals(View.VISIBLE, pausedText.visibility)
        assertEquals("Paused • 12 seconds remaining", pausedText.text.toString())

        // Resume after 20s paused -> still 12s remaining, targetEndWallMs shifted +20s!
        ScheduleNotificationChannels.updateActivityEndNotificationIfActive(
            context = app,
            blockId = blockId,
            blockLabel = "Coding",
            startTime = "10:00",
            endTime = "10:31",
            dateKey = dk,
            remainingFocusMs = 12_000L,
            targetEndWallMs = 1_035_000L,
            isPaused = false,
            ownerKey = ownerKey,
            elapsedRealtimeMs = 33_000L,
            nowWallMs = 1_023_000L
        )
        val resumedPosted = Shadows.shadowOf(notificationManager).getNotification(notifId)
        assertNotNull(resumedPosted)
        assertTrue(resumedPosted!!.extras.getBoolean(NotificationCompat.EXTRA_SHOW_CHRONOMETER))
        assertTrue(resumedPosted.extras.getBoolean(NotificationCompat.EXTRA_CHRONOMETER_COUNT_DOWN))
        assertEquals(1_035_000L, resumedPosted.`when`)
        val resumedChrono = resumedPosted.contentView.apply(app, FrameLayout(app))
            .findViewById<Chronometer>(R.id.notif_end_chronometer)
        assertEquals(View.VISIBLE, resumedChrono.visibility)
        assertEquals(45_000L, resumedChrono.base)

        // At 0ms (or negative input) -> clamped cleanly to "0 seconds remaining"
        ScheduleNotificationChannels.updateActivityEndNotificationIfActive(
            context = app,
            blockId = blockId,
            blockLabel = "Coding",
            startTime = "10:00",
            endTime = "10:31",
            dateKey = dk,
            remainingFocusMs = -5_000L,
            targetEndWallMs = 1_035_000L,
            isPaused = false,
            ownerKey = ownerKey,
            elapsedRealtimeMs = 50_000L,
            nowWallMs = 1_040_000L
        )
        val zeroPosted = Shadows.shadowOf(notificationManager).getNotification(notifId)
        assertNotNull(zeroPosted)
        val zeroText = zeroPosted!!.contentView.apply(app, FrameLayout(app))
            .findViewById<TextView>(R.id.notif_end_countdown_paused)
        assertEquals(View.VISIBLE, zeroText.visibility)
        assertEquals("0 seconds remaining", zeroText.text.toString())

        // Inactive notification update is a no-op (never creates a duplicate/early notification)
        ScheduleNotificationChannels.updateActivityEndNotificationIfActive(
            context = app,
            blockId = "b-never-posted",
            blockLabel = "Other",
            startTime = "11:00",
            endTime = "11:30",
            dateKey = dk,
            remainingFocusMs = 10_000L,
            targetEndWallMs = 1_045_000L,
            isPaused = false
        )
        assertNull(Shadows.shadowOf(notificationManager).getNotification(ScheduleNotificationChannels.endNotificationId("b-never-posted")))
    }

    @Test
    fun topAlertCountdown_updatesEverySecond_freezesOnPause_resumes_staysDismissed_andPreserves15sDialogAndNotification() = runTest(testDispatcher) {
        val db = createInMemoryDb()
            var collectJob: kotlinx.coroutines.Job? = null
            try {
                val baseWall = date.atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
                val clock = FakeClock(wallMs = baseWall, elapsedMs = 1_000L)
                val repo = WellnessRepository(
                    dao = db.wellnessDao(),
                    goalDao = db.goalTreeDao(),
                    syncOutboxDao = db.syncOutboxDao(),
                    ownerKey = ownerKey,
                    remoteDataSource = NoOpFirestoreWellnessDataSource,
                    database = db,
                    focusClock = clock
                )
                seedActiveBlockAndSession(repo, db, clock, blockId = "b-live", startMins = 600, endMins = 630)

                val vm = WellnessViewModel(
                    repository = repo,
                    aiRepository = PlaceholderAiCoachRepository(),
                    initialToday = date,
                    enableClockTicker = false,
                    promptBridge = AndroidSchedulePromptBridge(app)
                )
                collectJob = launch { vm.uiState.collect() }
            advanceUntilIdle()

            // Before 60s window (61s left) -> no top alert
            clock.advance(29 * 60_000L - 1_000L) // 10:28:59 (61s left)
            vm.evaluateSchedulingForTest(LocalDateTime.of(2026, 12, 31, 10, 28, 59), clock.wallMs, clock.elapsedMs)
            advanceUntilIdle()
            assertNull(vm.uiState.value.activeFocusEndTopAlert)

            // Exactly 60s left -> top alert appears, 15s dialog NOT yet shown
            clock.advance(1_000L) // 10:29:00 (60s left)
            vm.evaluateSchedulingForTest(LocalDateTime.of(2026, 12, 31, 10, 29, 0), clock.wallMs, clock.elapsedMs)
            advanceUntilIdle()
            assertEquals(60, vm.uiState.value.activeFocusEndTopAlert?.remainingSeconds)
            assertEquals("60 seconds remaining", vm.uiState.value.activeFocusEndTopAlert?.countdownText)
            assertNull(vm.uiState.value.activeEndPrompt)

            // Advances every second (59s, 45s)
            clock.advance(1_000L)
            vm.evaluateSchedulingForTest(LocalDateTime.of(2026, 12, 31, 10, 29, 1), clock.wallMs, clock.elapsedMs)
            advanceUntilIdle()
            assertEquals(59, vm.uiState.value.activeFocusEndTopAlert?.remainingSeconds)

            clock.advance(14_000L) // 45s left
            vm.evaluateSchedulingForTest(LocalDateTime.of(2026, 12, 31, 10, 29, 15), clock.wallMs, clock.elapsedMs)
            advanceUntilIdle()
            assertEquals(45, vm.uiState.value.activeFocusEndTopAlert?.remainingSeconds)

            // Pause at 45s left -> advance 20s -> still frozen at 45s
            vm.toggleFocusPause(clock.wallMs, clock.elapsedMs)
            advanceUntilIdle()
            clock.advance(20_000L)
            vm.evaluateSchedulingForTest(LocalDateTime.of(2026, 12, 31, 10, 29, 35), clock.wallMs, clock.elapsedMs)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.activeFocusEndTopAlert?.isPaused == true)
            assertEquals(45, vm.uiState.value.activeFocusEndTopAlert?.remainingSeconds)
            assertEquals("Paused • 45 seconds remaining", vm.uiState.value.activeFocusEndTopAlert?.countdownText)

            // Resume -> still 45s left, then ticks down accurately in background (after minimize)
            vm.toggleFocusPause(clock.wallMs, clock.elapsedMs)
            advanceUntilIdle()
            vm.minimizeFocusScreen()
            clock.advance(10_000L) // 35s left while minimized/background
            vm.evaluateSchedulingForTest(LocalDateTime.of(2026, 12, 31, 10, 29, 45), clock.wallMs, clock.elapsedMs)
            advanceUntilIdle()
            assertFalse(vm.uiState.value.activeFocusEndTopAlert?.isPaused ?: true)
            assertEquals(35, vm.uiState.value.activeFocusEndTopAlert?.remainingSeconds)

            // Swipe/dismiss top alert -> stays dismissed when re-entering Focus Mode
            vm.dismissFocusEndTopAlert()
            advanceUntilIdle()
            assertNull(vm.uiState.value.activeFocusEndTopAlert)

            vm.openFocusModeIfActive()
            advanceUntilIdle()
            assertNull(vm.uiState.value.activeFocusEndTopAlert)

            // Advance into final 15s window -> dismissing top alert MUST NOT suppress 15s dialog or system notification!
            clock.advance(20_000L) // 15s left
            vm.evaluateSchedulingForTest(LocalDateTime.of(2026, 12, 31, 10, 30, 5), clock.wallMs, clock.elapsedMs)
            advanceUntilIdle()
            assertNull(vm.uiState.value.activeFocusEndTopAlert) // still dismissed!
            assertNotNull(vm.uiState.value.activeEndPrompt)
            assertEquals(15, vm.uiState.value.activeEndPrompt?.remainingTimeoutSeconds)
            val notifId = ScheduleNotificationChannels.endNotificationId("b-live")
            val posted = Shadows.shadowOf(notificationManager).getNotification(notifId)
            assertNotNull(posted)
            assertTrue(posted!!.extras.getBoolean(NotificationCompat.EXTRA_SHOW_CHRONOMETER))
            assertEquals(1, Shadows.shadowOf(notificationManager).allNotifications.count {
                it.extras.getString(Notification.EXTRA_TITLE)?.contains("Deep Focus") == true
            })
        } finally {
            collectJob?.cancel()
            db.close()
        }
    }

    @Test
    fun topAlertCountdown_reachesZeroWithoutNegative_andRestoresNotificationCountdownAfterProcessRecreation() = runTest(testDispatcher) {
        val db = createInMemoryDb()
        try {
            val baseWall = date.atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
            val clock = FakeClock(wallMs = baseWall, elapsedMs = 10_000L)
            val repo = WellnessRepository(
                dao = db.wellnessDao(),
                goalDao = db.goalTreeDao(),
                syncOutboxDao = db.syncOutboxDao(),
                ownerKey = ownerKey,
                remoteDataSource = NoOpFirestoreWellnessDataSource,
                database = db,
                focusClock = clock
            )
            db.wellnessDao().upsertAuthSession(
                AuthSessionEntity(
                    mode = "LOCAL",
                    activeLocalAccountId = "acc-1",
                    activeGoogleUid = null,
                    googleAvatarOverrideUri = null,
                    googleUsernameOverride = null
                )
            )
            seedActiveBlockAndSession(repo, db, clock, blockId = "b-restore", startMins = 600, endMins = 630)

            // Verify computeFocusEndTopAlert clamps negative remaining time to 0
            val vm = WellnessViewModel(
                repository = repo,
                aiRepository = PlaceholderAiCoachRepository(),
                initialToday = date,
                enableClockTicker = false
            )
            val session = repo.getFocusSessionForBlockOnce("b-restore")!!
            val block = repo.getBlockOnce("b-restore")!!
            val pastEndWall = baseWall + 30 * 60_000L + 5_000L
            val pastEndElapsed = 10_000L + 30 * 60_000L + 5_000L
            val alertAtZero = vm.computeFocusEndTopAlert(
                todayKey = dk,
                focusBlock = block,
                focusSession = session,
                nowEpochMillis = pastEndWall,
                nowElapsedRealtimeMs = pastEndElapsed,
                currentBootCount = clock.boot,
                dismissedKeys = emptySet()
            )
            assertNotNull(alertAtZero)
            assertEquals(0, alertAtZero!!.remainingSeconds)
            assertEquals("0 seconds remaining", alertAtZero.countdownText)

            // Simulate process death & AlarmReceiver firing at 15s left
            val triggerAt = baseWall + 29 * 60_000L + 45_000L
            clock.wallMs = triggerAt
            clock.elapsedMs = 10_000L + 29 * 60_000L + 45_000L
            val receiver = ScheduleAlarmReceiver()
            receiver.handleAction(
                appCtx = app,
                repo = repo,
                action = ScheduleNotificationChannels.ACTION_TRIGGER_END,
                blockId = "b-restore",
                dateKey = dk,
                intent = Intent(ScheduleNotificationChannels.ACTION_TRIGGER_END),
                nowMillis = triggerAt
            )
            val notifId = ScheduleNotificationChannels.endNotificationId("b-restore")
            val posted = Shadows.shadowOf(notificationManager).getNotification(notifId)
            assertNotNull(posted)
            assertTrue(posted!!.extras.getBoolean(NotificationCompat.EXTRA_SHOW_CHRONOMETER))
            assertTrue(posted.extras.getBoolean(NotificationCompat.EXTRA_CHRONOMETER_COUNT_DOWN))
            assertEquals(baseWall + 30 * 60_000L, posted.`when`)

            // Swipe-to-dismiss system delete intent should repost with live remaining chronometer, NOT duplicate
            val laterMs = triggerAt + 5_000L
            clock.wallMs = laterMs
            clock.elapsedMs += 5_000L
            receiver.handleAction(
                appCtx = app,
                repo = repo,
                action = ScheduleNotificationChannels.ACTION_END_NOTIFICATION_DISMISSED,
                blockId = "b-restore",
                dateKey = dk,
                intent = Intent(ScheduleNotificationChannels.ACTION_END_NOTIFICATION_DISMISSED),
                nowMillis = laterMs
            )
            val reposted = Shadows.shadowOf(notificationManager).getNotification(notifId)
            assertNotNull(reposted)
            assertTrue(reposted!!.extras.getBoolean(NotificationCompat.EXTRA_SHOW_CHRONOMETER))
            assertEquals(baseWall + 30 * 60_000L, reposted.`when`)
            assertEquals(1, Shadows.shadowOf(notificationManager).allNotifications.size)
        } finally {
            db.close()
        }
    }
}
