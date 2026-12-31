package com.example

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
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
import com.example.ui.components.FocusEndTopAlertBanner
import com.example.ui.components.FocusModeScreen
import com.example.ui.components.NotebookPaperBackground
import com.example.ui.components.ScheduleConflictDialog
import com.example.ui.components.ScheduleStatusBanner
import com.example.ui.components.ThreeItemBottomNavBar
import com.example.ui.screens.ActivityEditorScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.GoalsMindMapScreen
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.MonthlyCalendarPathScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.stats.StatsScreen
import com.example.ui.theme.CardWhite
import com.example.ui.theme.InkNavy
import com.example.ui.theme.LocalAutoThemeEnabled
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.LocalSetAutoThemeEnabled
import com.example.ui.theme.LocalToggleDarkTheme
import com.example.ui.theme.SketchbookTheme
import com.example.ui.theme.ThemePreferences
import com.example.ui.theme.isDarkThemeState
import com.example.ui.theme.isScheduledDarkTimeNow
import com.example.ui.theme.millisUntilNextThemeTransition
import com.example.ui.viewmodel.ActivityEditorMode
import com.example.ui.viewmodel.AuthViewModel
import com.example.ui.viewmodel.WellnessViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private var notificationIntentState by mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        notificationIntentState = intent
        applyPromptWakeFlags(isWakePromptIntent(intent), keepScreenOn = isEndWarningIntent(intent))
        val initialUserKey = ThemePreferences.DEFAULT_USER_KEY
        val initialAutoTheme = ThemePreferences.isAutoThemeEnabled(this, initialUserKey)
        val initialDarkMode = ThemePreferences.resolveEffectiveDarkTheme(this, initialUserKey)
        isDarkThemeState = initialDarkMode
        setContent {
            var activeThemeUserKey by remember { mutableStateOf(initialUserKey) }
            var isAutoThemeEnabled by remember { mutableStateOf(initialAutoTheme) }
            var isDarkTheme by remember { mutableStateOf(initialDarkMode) }
            var themeSyncTick by remember { mutableStateOf(0) }
            val lifecycleOwner = LocalLifecycleOwner.current

            fun syncScheduledThemeIfEnabled() {
                if (isAutoThemeEnabled) {
                    val scheduledDark = isScheduledDarkTimeNow()
                    if (isDarkTheme != scheduledDark) {
                        isDarkTheme = scheduledDark
                    }
                    if (isDarkThemeState != scheduledDark) {
                        isDarkThemeState = scheduledDark
                    }
                }
            }

            // Re-sync immediately when returning from background
            DisposableEffect(lifecycleOwner, isAutoThemeEnabled, activeThemeUserKey) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME && isAutoThemeEnabled) {
                        syncScheduledThemeIfEnabled()
                        themeSyncTick++
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            // Re-sync immediately when device time, timezone, or minute tick changes
            DisposableEffect(isAutoThemeEnabled, activeThemeUserKey) {
                if (!isAutoThemeEnabled) {
                    onDispose { }
                } else {
                    val receiver = object : BroadcastReceiver() {
                        override fun onReceive(context: Context?, intent: Intent?) {
                            syncScheduledThemeIfEnabled()
                            if (intent?.action == Intent.ACTION_TIME_CHANGED ||
                                intent?.action == Intent.ACTION_TIMEZONE_CHANGED
                            ) {
                                themeSyncTick++
                            }
                        }
                    }
                    val filter = IntentFilter().apply {
                        addAction(Intent.ACTION_TIME_CHANGED)
                        addAction(Intent.ACTION_TIMEZONE_CHANGED)
                        addAction(Intent.ACTION_TIME_TICK)
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
                    } else {
                        registerReceiver(receiver, filter)
                    }
                    onDispose {
                        runCatching { unregisterReceiver(receiver) }
                    }
                }
            }

            // Schedule in-app transition at the exact next 06:00 or 18:00 local boundary
            LaunchedEffect(isAutoThemeEnabled, activeThemeUserKey, themeSyncTick) {
                while (isAutoThemeEnabled) {
                    syncScheduledThemeIfEnabled()
                    val waitMs = millisUntilNextThemeTransition()
                    delay(waitMs)
                    syncScheduledThemeIfEnabled()
                }
            }

            SketchbookTheme(
                darkTheme = isDarkTheme,
                autoThemeEnabled = isAutoThemeEnabled,
                onSetAutoThemeEnabled = { enabled ->
                    isAutoThemeEnabled = enabled
                    ThemePreferences.setAutoThemeEnabled(this@MainActivity, enabled, activeThemeUserKey)
                    if (enabled) {
                        val scheduledDark = isScheduledDarkTimeNow()
                        isDarkTheme = scheduledDark
                        isDarkThemeState = scheduledDark
                        themeSyncTick++
                    } else {
                        // Preserve the currently displayed theme when disabling automatic switching
                        ThemePreferences.setDarkMode(this@MainActivity, isDarkTheme, activeThemeUserKey)
                    }
                },
                onToggleDarkTheme = {
                    val next = !isDarkTheme
                    if (isAutoThemeEnabled) {
                        isAutoThemeEnabled = false
                        ThemePreferences.setAutoThemeEnabled(this@MainActivity, false, activeThemeUserKey)
                    }
                    isDarkTheme = next
                    isDarkThemeState = next
                    ThemePreferences.setDarkMode(this@MainActivity, next, activeThemeUserKey)
                }
            ) {
                SketchbookApp(
                    pendingNotificationIntent = notificationIntentState,
                    onNotificationIntentHandled = { notificationIntentState = null },
                    onActiveUserKeyChanged = { userKey ->
                        if (activeThemeUserKey != userKey) {
                            activeThemeUserKey = userKey
                            val userAuto = ThemePreferences.isAutoThemeEnabled(this@MainActivity, userKey)
                            val userDark = ThemePreferences.resolveEffectiveDarkTheme(this@MainActivity, userKey)
                            isAutoThemeEnabled = userAuto
                            isDarkTheme = userDark
                            isDarkThemeState = userDark
                            themeSyncTick++
                        }
                    }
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
    onNotificationIntentHandled: () -> Unit = {},
    onActiveUserKeyChanged: (String) -> Unit = {}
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

    LaunchedEffect(activeUser?.sessionKey, activeUser?.isAuthenticated) {
        val current = activeUser
        if (current != null) {
            val themeUserKey = if (current.isAuthenticated) {
                current.sessionKey.ifBlank { ThemePreferences.DEFAULT_USER_KEY }
            } else {
                ThemePreferences.DEFAULT_USER_KEY
            }
            onActiveUserKeyChanged(themeUserKey)
        }
    }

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
    val weatherRepository = remember(context) {
        com.example.data.weather.WeatherRepository(context.applicationContext)
    }
    val viewModel: WellnessViewModel = viewModel(
        key = activeUser.sessionKey,
        factory = remember(wellnessDatabase, ownerKey, remoteDataSource, weatherRepository) {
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
                    onSyncError = { msg -> syncErrorFlow.value = msg },
                    syncOutboxDao = wellnessDatabase.syncOutboxDao(),
                    sleepDao = wellnessDatabase.sleepRecordDao(),
                    database = wellnessDatabase,
                    focusClock = com.example.data.focus.SystemFocusTimeClock(context.applicationContext)
                ),
                aiRepository = PlaceholderAiCoachRepository(),
                promptBridge = AndroidSchedulePromptBridge(context.applicationContext),
                weatherRepository = weatherRepository
            )
        }
    )

    val sleepLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(context, viewModel, sleepLifecycleOwner) {
        val sleepMonitor = com.example.data.sleep.SleepActivityMonitor(
            context = context.applicationContext,
            onSleepDetected = { record -> viewModel.onSleepRecordDetected(record) }
        )
        sleepMonitor.start()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                // Only refreshes cycle state and replays real OS lock/unlock events from UsageStatsManager.
                // App open/close/touch events are NEVER treated as sleep/wake timestamps.
                sleepMonitor.onAppForegrounded()
            }
        }
        sleepLifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            sleepLifecycleOwner.lifecycle.removeObserver(observer)
            sleepMonitor.stop()
        }
    }

    val latestSyncError by syncErrorFlow.collectAsStateWithLifecycle()
    LaunchedEffect(latestSyncError) {
        val err = latestSyncError
        if (!err.isNullOrBlank()) {
            viewModel.reportSyncError(err)
            syncErrorFlow.value = null
        }
    }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(context, uiState.metrics.sleepTrackingStartMins, uiState.metrics.sleepConfirmMins) {
        com.example.data.sleep.SleepActivityMonitor.syncTrackingSettings(
            context = context.applicationContext,
            newStartMins = uiState.metrics.sleepTrackingStartMins,
            newConfirmMins = uiState.metrics.sleepConfirmMins
        )
    }
    val customIconKeys = remember(
        uiState.goalNodes,
        uiState.goalActivities,
        uiState.amBlocks,
        uiState.pmBlocks,
        uiState.upcomingActivities
    ) {
        buildList {
            uiState.goalNodes.forEach { if (it.icon.isIconify) add(it.icon.key) }
            uiState.goalActivities.forEach { if (it.icon.isIconify) add(it.icon.key) }
            uiState.amBlocks.forEach { if (it.icon.isIconify) add(it.icon.key) }
            uiState.pmBlocks.forEach { if (it.icon.isIconify) add(it.icon.key) }
            uiState.upcomingActivities.forEach { if (it.icon.isIconify) add(it.icon.key) }
        }.distinct().sorted()
    }
    val latestCustomIconKeys = androidx.compose.runtime.rememberUpdatedState(customIconKeys)
    LaunchedEffect(customIconKeys) {
        if (customIconKeys.isNotEmpty()) {
            com.example.ui.components.SharedIconSearchProvider.hydrateMissingVectors(customIconKeys)
        }
    }
    LaunchedEffect(context, viewModel, ownerKey) {
        var wasOffline = false
        var firstEmission = true
        com.example.data.repository.NetworkConnectivityMonitor.observeIsOnline(context).collect { isOnline ->
            if (isOnline && (wasOffline || firstEmission)) {
                viewModel.onNetworkRestored()
                viewModel.refreshWeather()
                val keys = latestCustomIconKeys.value
                if (keys.isNotEmpty()) {
                    com.example.ui.components.SharedIconSearchProvider.hydrateMissingVectors(keys)
                }
            }
            wasOffline = !isOnline
            firstEmission = false
        }
    }
    val authFeedback by authViewModel.feedback.collectAsStateWithLifecycle()
    val calendarListState = rememberLazyListState()
    val tabStateHolder = rememberSaveableStateHolder()
    val isPureWhiteCalendar = !uiState.isProfileOpen &&
        uiState.currentTab == DashboardTab.HOME &&
        !uiState.isDailyPlannerOpen

    val ambientPlayer = remember { AmbientSoundPlayer() }
    DisposableEffect(Unit) {
        onDispose { ambientPlayer.stop() }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshClockNow()
                viewModel.refreshWeather()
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
    val locationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { viewModel.refreshWeather(force = true) }
    )
    LaunchedEffect(Unit) {
        ScheduleNotificationChannels.ensureChannels(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !ScheduleNotificationChannels.hasNotificationPermission(context)
        ) {
            notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        val hasCoarse = androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!hasCoarse) {
            locationPermLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
        } else {
            viewModel.refreshWeather()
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
        containerColor = if (isPureWhiteCalendar && uiState.activityEditorMode == null) CardWhite else Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (uiState.activityEditorMode == null) {
                ThreeItemBottomNavBar(
                    currentTab = uiState.currentTab,
                    onSelectTab = viewModel::selectTab
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(innerPadding)
        ) {
            val activeEditorMode = uiState.activityEditorMode
            if (activeEditorMode != null) {
                val linkedBlocks = remember(activeEditorMode, uiState.amBlocks, uiState.pmBlocks) {
                    val target = (activeEditorMode as? ActivityEditorMode.Edit)?.activity
                    val lid = target?.linkedBlockId
                    if (lid == null) {
                        emptyList()
                    } else {
                        val allBlocks = uiState.amBlocks + uiState.pmBlocks
                        val base = lid.removeSuffix("-am").removeSuffix("-pm")
                        allBlocks.filter {
                            it.id == lid || ((lid.endsWith("-am") || lid.endsWith("-pm")) && (it.id == "$base-am" || it.id == "$base-pm"))
                        }.sortedBy { it.startMins }
                    }
                }
                ActivityEditorScreen(
                    mode = activeEditorMode,
                    linkedBlocks = linkedBlocks,
                    goalNodes = uiState.goalNodes,
                    goalActivities = uiState.goalActivities,
                    onSaveNewActivity = viewModel::addCustomActivity,
                    onUpdateActivity = viewModel::updateUpcomingActivity,
                    onSaveNewActivityWithGoal = { title, start, end, fillHex, icon, goalId ->
                        viewModel.addCustomActivity(title, start, end, fillHex, icon, goalId = goalId)
                    },
                    onUpdateActivityWithGoal = { activity, newTitle, start, end, fillHex, icon, goalId ->
                        viewModel.updateUpcomingActivity(
                            activity = activity,
                            newTitle = newTitle,
                            startTime = start,
                            endTime = end,
                            fillHex = fillHex,
                            icon = icon,
                            updateGoalLink = true,
                            goalId = goalId
                        )
                    },
                    onDeleteActivity = viewModel::deleteUpcomingActivity,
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
                    },
                    onNavigateBack = viewModel::closeActivityEditor
                )
            } else if (uiState.isProfileOpen) {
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
                    onUpdateSleepTrackingStartMins = viewModel::updateSleepTrackingStartMins,
                    onUpdateSleepConfirmMins = viewModel::updateSleepConfirmMins,
                    onImportLegacyData = viewModel::importLegacyDefaultData,
                    onDismissLegacyData = viewModel::dismissLegacyDefaultData,
                    autoThemeEnabled = LocalAutoThemeEnabled.current,
                    onSetAutoThemeEnabled = LocalSetAutoThemeEnabled.current
                )
            } else {
                val tabStateKey = when (uiState.currentTab) {
                    DashboardTab.HOME -> if (uiState.isDailyPlannerOpen) {
                        "home_day_${uiState.selectedDateKey}"
                    } else {
                        "home_calendar"
                    }
                    DashboardTab.STATS -> "stats"
                    DashboardTab.HABITS -> "habits"
                }
                tabStateHolder.SaveableStateProvider(key = tabStateKey) {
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
                                onOpenCreateActivity = viewModel::openCreateActivityEditor,
                                onOpenEditActivity = viewModel::openEditActivityEditor,
                                onAddClockBlock = viewModel::addClockBlock,
                                onUpdateScheduleBlock = viewModel::updateScheduleBlock,
                                onReorderScheduleBlocks = viewModel::reorderClockBlocks,
                                onDeleteScheduleBlock = viewModel::deleteScheduleBlock,
                                onUpdateGoalPercent = viewModel::updateGoalPercent,
                                userAvatarModel = activeUser.avatarModel,
                                onStartManualFocus = viewModel::startManualFocusSession,
                                onOpenActiveFocus = viewModel::openFocusModeIfActive,
                                onSyncChangesToCloud = viewModel::syncChangesToCloud,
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
                            onSelectStatsDate = viewModel::selectStatsDate,
                            onShiftStatsWeek = viewModel::shiftStatsWeek,
                            onShiftStatsMonth = viewModel::shiftStatsMonth,
                            onJumpStatsToToday = viewModel::jumpStatsToToday,
                            onBackHome = { viewModel.selectTab(DashboardTab.HOME) },
                            onOpenProfile = viewModel::openProfile,
                            onSaveSleepRecord = viewModel::saveManualSleepRecord,
                            onDeleteSleepRecord = viewModel::deleteSleepRecord
                        )
                        DashboardTab.HABITS -> GoalsMindMapScreen(
                            uiState = uiState,
                            userAvatarModel = activeUser.avatarModel,
                            isDarkTheme = LocalIsDarkTheme.current,
                            onToggleDarkTheme = LocalToggleDarkTheme.current,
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
                            onOpenProfile = viewModel::openProfile,
                            onPlayGoalActivity = viewModel::startGoalActivityFocus
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!uiState.isFocusScreenVisible && uiState.activeEndPrompt == null) {
                    FocusEndTopAlertBanner(
                        state = uiState.activeFocusEndTopAlert,
                        onDismiss = viewModel::dismissFocusEndTopAlert
                    )
                }
                ScheduleStatusBanner(
                    message = uiState.statusBanner,
                    canUndo = uiState.canUndoBanner,
                    onUndo = viewModel::undoLastScheduleAction
                )
            }
        }
    }

    if (uiState.isExpandedClockOpen) {
        val selectedBlock = (uiState.amBlocks + uiState.pmBlocks + uiState.selectedDateSpilloverBlocks)
            .firstOrNull { it.id == uiState.selectedBlockId }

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
            nowSeconds = uiState.nowSeconds,
            isCurrentDay = uiState.isSelectedDateToday &&
                (uiState.selectedDateKey.isBlank() || uiState.selectedDateKey == uiState.todayKey),
            sleepIntervals = uiState.selectedDateSleepArcs,
            focusSessionsByBlockId = uiState.selectedDateFocusSessions,
            nowEpochMillis = uiState.nowEpochMillis,
            nowElapsedRealtimeMs = uiState.nowElapsedRealtimeMs,
            currentBootCount = uiState.currentBootCount,
            displayDateKey = uiState.selectedDateKey,
            spilloverBlocks = uiState.selectedDateSpilloverBlocks,
            spilloverFocusSessions = uiState.selectedDateSpilloverSessions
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
            onTogglePause = {
                if (!focusBlock.isFocusPaused) {
                    ScheduleNotificationScheduler.cancelEndTimeoutAutoFinish(context, uiState.todayKey, focusBlock.id)
                }
                viewModel.toggleFocusPause()
            },
            onStopFinish = {
                ScheduleNotificationScheduler.cancelEndTimeoutAutoFinish(context, uiState.todayKey, focusBlock.id)
                ScheduleNotificationChannels.cancelNotificationsForBlock(context, focusBlock.id)
                viewModel.finishActiveFocus()
            },
            onSelectAmbientSound = viewModel::selectAmbientSound,
            onMinimize = viewModel::minimizeFocusScreen,
            scheduledDateKey = focusBlock.dateKey ?: uiState.todayKey,
            focusSession = uiState.activeFocusSession,
            nowElapsedRealtimeMs = uiState.nowElapsedRealtimeMs,
            currentBootCount = uiState.currentBootCount,
            endTopAlert = uiState.activeFocusEndTopAlert,
            onDismissEndTopAlert = viewModel::dismissFocusEndTopAlert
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
