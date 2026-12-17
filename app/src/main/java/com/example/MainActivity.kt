package com.example

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.auth.ActiveAuthUser
import com.example.auth.AuthMode
import com.example.auth.AuthRepository
import com.example.auth.attemptAutoSignIn
import com.example.data.local.WellnessDatabase
import com.example.data.model.ClockPeriod
import com.example.data.model.DashboardTab
import com.example.data.repository.FirestoreWellnessRepository
import com.example.data.repository.NoOpFirestoreWellnessDataSource
import com.example.data.repository.PlaceholderAiCoachRepository
import com.example.data.repository.UserProfileRepository
import com.example.data.repository.WellnessRepository
import com.example.notifications.AndroidSchedulePromptBridge
import com.example.notifications.ScheduleNotificationChannels
import com.example.notifications.ScheduleNotificationScheduler
import com.example.ui.components.ActivityEndDecisionOverlay
import com.example.ui.components.ActivityStartDecisionOverlay
import com.example.ui.components.AiCoachDrawer
import com.example.ui.components.AmbientSoundPlayer
import com.example.ui.components.ExpandedClockOverlay
import com.example.ui.components.FocusModeScreen
import com.example.ui.components.NotebookPaperBackground
import com.example.ui.components.ScheduleConflictDialog
import com.example.ui.components.ScheduleStatusBanner
import com.example.ui.components.ThreeItemBottomNavBar
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.GoalsMindMapScreen
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.MonthlyCalendarPathScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.StatsScreen
import com.example.ui.theme.CardWhite
import com.example.ui.theme.InkNavy
import com.example.ui.theme.SketchbookTheme
import com.example.ui.viewmodel.AuthViewModel
import com.example.ui.viewmodel.WellnessViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private var notificationIntentState by mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        notificationIntentState = intent
        applyPromptWakeFlags(isWakePromptIntent(intent), keepScreenOn = isEndWarningIntent(intent))
        setContent {
            SketchbookTheme {
                SketchbookApp(
                    pendingNotificationIntent = notificationIntentState,
                    onNotificationIntentHandled = { notificationIntentState = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        notificationIntentState = intent
        if (isWakePromptIntent(intent)) {
            applyPromptWakeFlags(showWhenLocked = true, keepScreenOn = isEndWarningIntent(intent))
        }
    }

    private fun isEndWarningIntent(intent: Intent?): Boolean {
        val type = intent?.getStringExtra(ScheduleNotificationChannels.EXTRA_PROMPT_TYPE)
        return type == ScheduleNotificationChannels.PROMPT_END ||
            type == ScheduleNotificationChannels.PROMPT_END_CONTINUE
    }

    private fun isWakePromptIntent(intent: Intent?): Boolean {
        val type = intent?.getStringExtra(ScheduleNotificationChannels.EXTRA_PROMPT_TYPE)
        return type == ScheduleNotificationChannels.PROMPT_START ||
            type == ScheduleNotificationChannels.PROMPT_END ||
            type == ScheduleNotificationChannels.PROMPT_END_CONTINUE
    }

    private fun applyPromptWakeFlags(showWhenLocked: Boolean, keepScreenOn: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(showWhenLocked)
            setTurnScreenOn(showWhenLocked)
        }
        if (keepScreenOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
}

@Composable
fun SketchbookApp(
    pendingNotificationIntent: Intent? = null,
    onNotificationIntentHandled: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    LaunchedEffect(context) {
        com.example.icons.IconVectorCache.init(context)
    }

    val db = remember(context) { WellnessDatabase.getInstance(context) }
    val authRepository = remember(db, context) {
        AuthRepository(
            dao = db.wellnessDao(),
            userProfileRepository = UserProfileRepository(context.applicationContext)
        )
    }
    val authViewModel: AuthViewModel = viewModel(
        factory = remember(authRepository) { AuthViewModel.factory(authRepository) }
    )

    val activeUser by authViewModel.activeUser.collectAsStateWithLifecycle()
    val authFeedback by authViewModel.feedback.collectAsStateWithLifecycle()

    LaunchedEffect(activeUser) {
        val current = activeUser
        if (current != null && !current.isAuthenticated && !authViewModel.hasAttemptedAutoSignIn) {
            authViewModel.markAutoSignInAttempted()
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = { fbUser -> authViewModel.onGoogleSignedIn(fbUser) },
                onUnauthenticated = {},
                scope = scope
            )
        }
    }

    NotebookPaperBackground {
        val user = activeUser
        when {
            user == null -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = InkNavy)
                }
            }
            !user.isAuthenticated -> {
                AuthScreen(
                    feedback = authFeedback,
                    onGoogleAuthSuccess = authViewModel::onGoogleSignedIn,
                    onGoogleAuthError = authViewModel::reportError,
                    onSignInLocal = authViewModel::signInLocal,
                    onRegisterLocal = authViewModel::registerLocal,
                    onClearError = authViewModel::clearFeedback
                )
            }
            else -> {
                key(user.sessionKey) {
                    AuthenticatedSketchbookShell(
                        activeUser = user,
                        authViewModel = authViewModel,
                        wellnessDatabase = db,
                        credentialManager = credentialManager,
                        pendingNotificationIntent = pendingNotificationIntent,
                        onNotificationIntentHandled = onNotificationIntentHandled
                    )
                }
            }
        }
    }
}

@Composable
private fun AuthenticatedSketchbookShell(
    activeUser: ActiveAuthUser,
    authViewModel: AuthViewModel,
    wellnessDatabase: WellnessDatabase,
    credentialManager: CredentialManager,
    pendingNotificationIntent: Intent? = null,
    onNotificationIntentHandled: () -> Unit = {}
) {
    val context = LocalContext.current
    val ownerKey = activeUser.sessionKey.ifBlank { "default" }
    val syncErrorFlow = remember(ownerKey) { MutableStateFlow<String?>(null) }
    val remoteDataSource = remember(context, activeUser.sessionKey, activeUser.googleUid) {
        if (activeUser.mode in setOf(AuthMode.GOOGLE, AuthMode.EMAIL) && !activeUser.googleUid.isNullOrBlank()) {
            FirestoreWellnessRepository(context.applicationContext)
        } else {
            NoOpFirestoreWellnessDataSource
        }
    }
    val viewModel: WellnessViewModel = viewModel(
        key = activeUser.sessionKey,
        factory = remember(wellnessDatabase, ownerKey, remoteDataSource) {
            WellnessViewModel.factory(
                repository = WellnessRepository(
                    dao = wellnessDatabase.wellnessDao(),
                    goalDao = wellnessDatabase.goalTreeDao(),
                    ownerKey = ownerKey,
                    firebaseUid = activeUser.googleUid.takeIf {
                        activeUser.mode == AuthMode.GOOGLE || activeUser.mode == AuthMode.EMAIL
                    },
                    remoteDataSource = remoteDataSource,
                    legacyLocalOwnerKey = activeUser.localAccountId
                        ?.takeIf { activeUser.cloudMigrationPending }
                        ?.let { "local:$it" },
                    onSyncError = { msg -> syncErrorFlow.value = msg }
                ),
                aiRepository = PlaceholderAiCoachRepository(),
                promptBridge = AndroidSchedulePromptBridge(context.applicationContext)
            )
        }
    )

    val latestSyncError by syncErrorFlow.collectAsStateWithLifecycle()
    LaunchedEffect(latestSyncError) {
        val err = latestSyncError
        if (!err.isNullOrBlank()) {
            viewModel.reportSyncError(err)
            syncErrorFlow.value = null
        }
    }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val authFeedback by authViewModel.feedback.collectAsStateWithLifecycle()
    val calendarListState = rememberLazyListState()
    val isPureWhiteCalendar = !uiState.isProfileOpen &&
        uiState.currentTab == DashboardTab.HOME &&
        !uiState.isDailyPlannerOpen
    val isClockScreenVisible = !uiState.isProfileOpen &&
        uiState.currentTab == DashboardTab.HOME &&
        uiState.isDailyPlannerOpen &&
        !uiState.isFocusScreenVisible
    LaunchedEffect(isClockScreenVisible) {
        if (!isClockScreenVisible) {
            viewModel.resetClockSideToCurrentTime()
        }
    }

    val ambientPlayer = remember { AmbientSoundPlayer() }
    DisposableEffect(Unit) {
        onDispose { ambientPlayer.stop() }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshClockNow()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(uiState.activeAmbientSound, uiState.isFocusScreenVisible, uiState.activeFocusBlock?.isFocusPaused) {
        val paused = uiState.activeFocusBlock?.isFocusPaused == true
        if (uiState.isFocusScreenVisible && !paused) {
            ambientPlayer.setSound(uiState.activeAmbientSound)
        } else if (uiState.activeFocusBlock == null) {
            ambientPlayer.stop()
        }
    }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = {}
    )
    LaunchedEffect(Unit) {
        ScheduleNotificationChannels.ensureChannels(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !ScheduleNotificationChannels.hasNotificationPermission(context)
        ) {
            notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(pendingNotificationIntent, ownerKey) {
        val intent = pendingNotificationIntent ?: return@LaunchedEffect
        val intentOwner = intent.getStringExtra(ScheduleNotificationChannels.EXTRA_OWNER_KEY)
        if (!intentOwner.isNullOrBlank() && intentOwner != ownerKey) {
            onNotificationIntentHandled()
            return@LaunchedEffect
        }
        val promptType = intent.getStringExtra(ScheduleNotificationChannels.EXTRA_PROMPT_TYPE)
        val blockId = intent.getStringExtra(ScheduleNotificationChannels.EXTRA_BLOCK_ID)
        val dateKey = intent.getStringExtra(ScheduleNotificationChannels.EXTRA_DATE_KEY)
        val expandDecline = intent.getBooleanExtra(ScheduleNotificationChannels.EXTRA_EXPAND_DECLINE, false)
        if (!promptType.isNullOrBlank() && !blockId.isNullOrBlank()) {
            viewModel.handleNotificationIntent(promptType, blockId, dateKey, expandDecline)
            if (promptType == ScheduleNotificationChannels.PROMPT_START ||
                promptType == ScheduleNotificationChannels.PROMPT_FOCUS
            ) {
                ScheduleNotificationChannels.cancelStartNotificationForBlock(context, blockId)
            }
            onNotificationIntentHandled()
        }
    }

    LaunchedEffect(uiState.todayKey, uiState.todayAllBlocks) {
        withContext(Dispatchers.IO) {
            runCatching { ScheduleNotificationScheduler.syncFromDatabase(context) }
        }
    }

    LaunchedEffect(uiState.activeEndPrompt != null, uiState.activeStartPrompt != null) {
        val activity = context as? Activity ?: return@LaunchedEffect
        val showOnLock = uiState.activeEndPrompt != null || uiState.activeStartPrompt != null
        val keepAwake = uiState.activeEndPrompt != null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            activity.setShowWhenLocked(showOnLock)
            activity.setTurnScreenOn(showOnLock)
        }
        if (keepAwake) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    Scaffold(
        containerColor = if (isPureWhiteCalendar) CardWhite else Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            ThreeItemBottomNavBar(
                currentTab = uiState.currentTab,
                onSelectTab = viewModel::selectTab
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(innerPadding)
        ) {
            if (uiState.isProfileOpen) {
                ProfileScreen(
                    uiState = uiState,
                    activeUser = activeUser,
                    authFeedback = authFeedback,
                    onPickProfilePhoto = { uri -> authViewModel.updateProfilePhoto(context, uri) },
                    onUpdateUsername = authViewModel::updateUsername,
                    onChangePassword = { current, newPass, confirm ->
                        authViewModel.changeOrSetPassword(
                            currentPassword = current,
                            newPassword = newPass,
                            confirmNewPassword = confirm,
                            fallbackUsername = activeUser.username
                        )
                    },
                    onClearAuthFeedback = authViewModel::clearFeedback,
                    onSignOut = { authViewModel.signOut(credentialManager, context.applicationContext) },
                    onOpenAiDrawer = viewModel::openAiDrawer,
                    onBackHome = viewModel::closeProfile,
                    onToggleWeeklyHoliday = viewModel::toggleWeeklyHoliday,
                    onUpdateStreakRequirement = viewModel::updateStreakDailyRequirement,
                    onImportLegacyData = viewModel::importLegacyDefaultData,
                    onDismissLegacyData = viewModel::dismissLegacyDefaultData
                )
            } else {
                when (uiState.currentTab) {
                    DashboardTab.HOME -> if (uiState.isDailyPlannerOpen) {
                        HomeDashboardScreen(
                            uiState = uiState,
                            onOpenProfile = viewModel::openProfile,
                            onBackToCalendar = viewModel::backToCalendar,
                            onToggleCoinFlip = viewModel::toggleCoinFlip,
                            onOpenExpandedClock = viewModel::openExpandedClock,
                            onSelectBlock = viewModel::selectScheduleBlock,
                            onDragBlockTo = viewModel::dragSelectedBlockTo,
                            onDropBlock = viewModel::onDropDraggedBlock,
                            onAdjustDuration = viewModel::adjustSelectedDuration,
                            onResetPreview = viewModel::resetSelectedPreview,
                            onDoneEditing = viewModel::commitSelectedBlock,
                            onUpdateCalories = viewModel::updateCalories,
                            onUpdateProtein = viewModel::updateProtein,
                            onAddQuickMeal = viewModel::addQuickMealPreset,
                            onUpdateWater = viewModel::updateWater,
                            onUpdateCaffeine = viewModel::updateCaffeine,
                            onUpdateCigarettes = viewModel::updateCigarettes,
                            onUpdateExtraHabit = viewModel::updateExtraHabit,
                            onQuickLog = viewModel::triggerQuickLog,
                            onSaveQuickLogs = viewModel::saveQuickLogSelection,
                            onToggleActivityCompleted = viewModel::toggleActivityCompleted,
                            onAddCustomActivity = viewModel::addCustomActivity,
                            onUpdateActivity = viewModel::updateUpcomingActivity,
                            onDeleteActivity = viewModel::deleteUpcomingActivity,
                            onAddClockBlock = viewModel::addClockBlock,
                            onUpdateScheduleBlock = viewModel::updateScheduleBlock,
                            onReorderScheduleBlocks = viewModel::reorderClockBlocks,
                            onDeleteScheduleBlock = viewModel::deleteScheduleBlock,
                            onUpdateGoalPercent = viewModel::updateGoalPercent,
                            userAvatarModel = activeUser.avatarModel,
                            onStartManualFocus = viewModel::startManualFocusSession,
                            onOpenActiveFocus = viewModel::openFocusModeIfActive,
                            onCreateGoalActivity = { goalId, title, desc, status, fillHex, icon, durMins, onCreated ->
                                viewModel.createGoalActivity(goalId, title, desc, status, fillHex, icon, durMins, onCreated)
                            },
                            onUpdateGoalActivity = viewModel::updateGoalActivity,
                            onScheduleGoalActivity = { act, start, end, overrideTitle, overrideFillHex, overrideIcon ->
                                viewModel.scheduleGoalActivity(
                                    activity = act,
                                    startTime = start,
                                    endTime = end,
                                    overrideTitle = overrideTitle,
                                    overrideFillHex = overrideFillHex,
                                    overrideIcon = overrideIcon
                                )
                            }
                        )
                    } else {
                        MonthlyCalendarPathScreen(
                            uiState = uiState,
                            listState = calendarListState,
                            userAvatarModel = activeUser.avatarModel,
                            onSelectDate = viewModel::openDailyPlanner,
                            onNavigateMonth = viewModel::navigateMonth,
                            onJumpToToday = viewModel::jumpToTodayOnCalendar,
                            onLoadMoreForward = { viewModel.loadMoreForwardDays() },
                            onLoadEarlierDays = { viewModel.loadEarlierDays() },
                            onContinueBeyondNewYear = viewModel::continueBeyondNewYear,
                            onVisibleMonthDateChanged = viewModel::updateVisibleMonthFromScroll,
                            onOpenProfile = viewModel::openProfile
                        )
                    }
                    DashboardTab.STATS -> StatsScreen(
                        uiState = uiState,
                        userAvatarModel = activeUser.avatarModel,
                        onBackHome = { viewModel.selectTab(DashboardTab.HOME) },
                        onOpenProfile = viewModel::openProfile
                    )
                    DashboardTab.HABITS -> GoalsMindMapScreen(
                        uiState = uiState,
                        userAvatarModel = activeUser.avatarModel,
                        onCreateGoalNode = { title, parentGoalId, fillHex, icon ->
                            viewModel.createGoalNode(title, parentGoalId, fillHex, icon)
                        },
                        onUpdateGoalNode = { goalId, title, fillHex, icon ->
                            viewModel.updateGoalNode(goalId, title, fillHex, icon)
                        },
                        onDeleteGoalNode = viewModel::deleteGoalNode,
                        onCreateGoalActivity = { goalId, title, desc, status, fillHex, icon, durMins ->
                            viewModel.createGoalActivity(goalId, title, desc, status, fillHex, icon, durMins)
                        },
                        onUpdateGoalActivity = viewModel::updateGoalActivity,
                        onArchiveGoalActivity = viewModel::archiveGoalActivity,
                        onQuickLog = viewModel::triggerQuickLog,
                        onUpdateGoalPercent = viewModel::updateGoalPercent,
                        onBackHome = { viewModel.selectTab(DashboardTab.HOME) },
                        onOpenProfile = viewModel::openProfile
                    )
                }
            }

            ScheduleStatusBanner(
                message = uiState.statusBanner,
                canUndo = uiState.canUndoBanner,
                onUndo = viewModel::undoLastScheduleAction,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 8.dp)
            )
        }
    }

    if (uiState.isExpandedClockOpen) {
        val selectedBlock = (uiState.amBlocks + uiState.pmBlocks).firstOrNull { it.id == uiState.selectedBlockId }

        ExpandedClockOverlay(
            locationName = uiState.metrics.locationName,
            expandedPeriod = uiState.expandedPeriod,
            nowHours24 = uiState.nowHours24,
            nowMinutes = uiState.nowMinutes,
            nowMins24 = uiState.nowMins24,
            amBlocks = uiState.amBlocks,
            pmBlocks = uiState.pmBlocks,
            amWeather = uiState.amWeather,
            pmWeather = uiState.pmWeather,
            selectedWeatherIndex = uiState.selectedWeatherIndex,
            selectedBlock = selectedBlock,
            scheduleImpact = uiState.scheduleImpact,
            bedtimeMins = uiState.metrics.bedtimeMins,
            sleepBoundaryMins24 = uiState.sleepBoundaryMins24,
            focusedBlockId = uiState.activeFocusBlock
                ?.takeIf { it.effectiveStatus == com.example.data.model.BlockExecutionStatus.IN_PROGRESS }
                ?.id,
            onTogglePeriod = viewModel::toggleExpandedPeriod,
            onSelectWeatherSlot = viewModel::selectWeatherSlot,
            onSelectBlock = viewModel::selectScheduleBlock,
            onDragBlockTo = viewModel::dragSelectedBlockTo,
            onDropBlock = viewModel::onDropDraggedBlock,
            onAdjustDuration = viewModel::adjustSelectedDuration,
            onResetPreview = viewModel::resetSelectedPreview,
            onDoneEditing = viewModel::commitSelectedBlock,
            onDismiss = viewModel::closeExpandedClock,
            statusBanner = uiState.statusBanner,
            canUndoBanner = uiState.canUndoBanner,
            onUndoScheduleAction = viewModel::undoLastScheduleAction,
            nowSeconds = uiState.nowSeconds
        )
    }

    uiState.pendingDropConflict?.let { conflict ->
        val minBound = if (conflict.period == ClockPeriod.AM) 0 else 720
        val maxBound = viewModel.maxBoundFor(conflict.period, conflict.draggedBlock)
        val periodBlocks = if (conflict.period == ClockPeriod.AM) uiState.amBlocks else uiState.pmBlocks
        ScheduleConflictDialog(
            conflict = conflict,
            minBound = minBound,
            maxBound = maxBound,
            allBlocksInPeriod = periodBlocks,
            onResolve = viewModel::resolveDropConflict,
            onCancel = viewModel::cancelDropConflict
        )
    }

    if (uiState.isAiDrawerOpen) {
        AiCoachDrawer(
            messages = uiState.chatMessages,
            isLoading = uiState.isAiLoading,
            onSendPrompt = viewModel::sendAiPrompt,
            onDismiss = viewModel::closeAiDrawer
        )
    }

    val focusBlock = uiState.activeFocusBlock
    if (uiState.isFocusScreenVisible && focusBlock != null && uiState.activeEndPrompt == null) {
        FocusModeScreen(
            block = focusBlock,
            nowHours24 = uiState.nowHours24,
            nowMinutes = uiState.nowMinutes,
            nowSeconds = uiState.nowSeconds,
            nowMins24 = uiState.nowMins24,
            nowEpochMillis = uiState.nowEpochMillis,
            amBlocks = uiState.amBlocks,
            pmBlocks = uiState.pmBlocks,
            amWeather = uiState.amWeather,
            pmWeather = uiState.pmWeather,
            sleepBoundaryMins24 = uiState.sleepBoundaryMins24,
            activeAmbientSound = uiState.activeAmbientSound,
            onTogglePause = { viewModel.toggleFocusPause() },
            onStopFinish = {
                ScheduleNotificationScheduler.cancelEndTimeoutAutoFinish(context, uiState.todayKey, focusBlock.id)
                ScheduleNotificationChannels.cancelNotificationsForBlock(context, focusBlock.id)
                viewModel.finishActiveFocus()
            },
            onSelectAmbientSound = viewModel::selectAmbientSound,
            onMinimize = viewModel::minimizeFocusScreen
        )
    }

    uiState.activeStartPrompt?.let { startPrompt ->
        ActivityStartDecisionOverlay(
            state = startPrompt,
            onAcceptStart = {
                ScheduleNotificationChannels.cancelNotificationsForBlock(context, startPrompt.block.id)
                viewModel.acceptStartPrompt()
            },
            onExpandDecline = viewModel::expandDeclineStartPrompt,
            onPostpone = {
                ScheduleNotificationChannels.cancelNotificationsForBlock(context, startPrompt.block.id)
                viewModel.postponeFromStartPrompt()
            },
            onSkipDelete = {
                ScheduleNotificationChannels.cancelNotificationsForBlock(context, startPrompt.block.id)
                viewModel.skipFromStartPrompt()
            },
            onSelectAlternative = viewModel::selectAlternativeInStartPrompt,
            onDeleteCurrentKeepAlternative = { altId ->
                ScheduleNotificationChannels.cancelNotificationsForBlock(context, startPrompt.block.id)
                viewModel.deleteCurrentKeepAlternative(altId)
            },
            onReplaceCurrentWithAlternative = { altId ->
                ScheduleNotificationChannels.cancelNotificationsForBlock(context, startPrompt.block.id)
                viewModel.replaceCurrentWithAlternative(altId)
            },
            onDismissIgnore = viewModel::dismissStartPromptIgnore
        )
    }

    uiState.activeEndPrompt?.let { endPrompt ->
        ActivityEndDecisionOverlay(
            state = endPrompt,
            onFinishNow = {
                ScheduleNotificationScheduler.cancelEndTimeoutAutoFinish(context, endPrompt.dateKey, endPrompt.block.id)
                ScheduleNotificationChannels.cancelNotificationsForBlock(context, endPrompt.block.id)
                viewModel.finishFromEndPrompt()
            },
            onExpandContinue = viewModel::openEndContinue,
            onRequestExtendMins = viewModel::requestExtendMinutes,
            onConfirmExtend = {
                ScheduleNotificationScheduler.cancelEndTimeoutAutoFinish(context, endPrompt.dateKey, endPrompt.block.id)
                ScheduleNotificationChannels.cancelNotificationsForBlock(context, endPrompt.block.id)
                viewModel.confirmExtendActivity()
            },
            onCancelExtend = viewModel::cancelExtendRequest
        )
    }
}
