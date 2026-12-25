package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.SubcomposeAsyncImage
import com.example.auth.ActiveAuthUser
import com.example.data.sleep.SleepActivityMonitor
import com.example.data.sleep.SleepDetectionEngine
import com.example.data.sleep.SleepTrackingPhase
import com.example.data.sleep.SleepUsageEventsReader
import com.example.data.sleep.formatEpochToTimeLabel
import com.example.auth.AuthMode
import com.example.data.model.GoalItem
import com.example.data.model.QuickLogKind
import com.example.data.model.formatDurationShort
import com.example.data.model.formatHabitLedgerValue
import com.example.data.model.minsToHHMM
import com.example.data.repository.WeekScheduleConfig
import com.example.ui.components.GoalGaugeItem
import com.example.ui.components.SketchBlockIconView
import com.example.ui.components.SketchCoinIcon
import com.example.ui.components.SketchFlameIcon
import com.example.ui.components.SketchQuickLogIconView
import com.example.ui.components.TopProfileStrip
import com.example.ui.theme.CardWhite
import com.example.ui.theme.FlameOrangeAccent
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkNavy
import com.example.ui.theme.MatteCoral
import com.example.ui.theme.MatteTerracotta
import com.example.ui.theme.OnlineGreen
import com.example.ui.theme.PastelAmber
import com.example.ui.theme.PastelPeriwinkle
import com.example.ui.theme.ProgressBlueEnd
import com.example.ui.theme.ProgressLavenderStart
import com.example.ui.theme.SkyAccent
import com.example.ui.theme.SoftBorderBlue
import com.example.ui.theme.SurfaceContainer
import com.example.ui.theme.SurfaceLow
import com.example.R
import com.example.ui.theme.LocalAutoThemeEnabled
import com.example.ui.theme.LocalSetAutoThemeEnabled
import com.example.ui.theme.OnInkNavy
import com.example.ui.viewmodel.AuthUiFeedback
import com.example.ui.viewmodel.WellnessUiState
import java.time.DayOfWeek
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun HabitsScreen(
    uiState: WellnessUiState,
    userAvatarModel: String? = null,
    onQuickLog: (QuickLogKind) -> Unit,
    onUpdateGoalPercent: (GoalItem, Int) -> Unit,
    onBackHome: () -> Unit,
    onOpenProfile: () -> Unit = onBackHome,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBackHome)

    Column(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 520.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TopProfileStrip(
            formattedDate = uiState.formattedDate,
            streakDays = uiState.metrics.streakDays,
            earnedUsd = uiState.metrics.earnedUsd,
            avatarModel = userAvatarModel,
            onProfileClick = onOpenProfile
        )

        Text(
            text = "Habit Ledger & Goals",
            style = MaterialTheme.typography.headlineMedium,
            color = InkNavy
        )

        // All 9 quick-log habits
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = CardWhite,
            border = BorderStroke(1.dp, SoftBorderBlue),
            shadowElevation = 6.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Daily Habit Counters", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = InkNavy)
                QuickLogKind.entries.forEach { kind ->
                    val countText = formatHabitLedgerValue(kind, uiState.metrics, uiState.extraHabitCounts)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(SurfaceLow)
                            .border(1.dp, SoftBorderBlue, RoundedCornerShape(16.dp))
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SketchQuickLogIconView(kind = kind, size = 22.dp, tint = InkNavy)
                            Column {
                                Text(kind.label, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = InkNavy)
                                Text(countText, style = MaterialTheme.typography.labelSmall, color = InkMuted)
                            }
                        }

                        Surface(
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { onQuickLog(kind) },
                            shape = CircleShape,
                            color = InkNavy
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "Log ${kind.label}", tint = OnInkNavy, modifier = Modifier.size(14.dp))
                                Text("Log", style = MaterialTheme.typography.labelSmall, color = OnInkNavy)
                            }
                        }
                    }
                }
            }
        }

        // Goals editor
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = CardWhite,
            border = BorderStroke(1.dp, SoftBorderBlue),
            shadowElevation = 6.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Weekly Goal Progress", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = InkNavy)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    uiState.goals.forEach { goal ->
                        GoalGaugeItem(
                            goal = goal,
                            onClick = {
                                val next = if (goal.percent >= 100) 0 else (goal.percent + 10).coerceAtMost(100)
                                onUpdateGoalPercent(goal, next)
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Text(
                    text = "Tap any ring to advance by +10%",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(
    uiState: WellnessUiState,
    activeUser: ActiveAuthUser,
    authFeedback: AuthUiFeedback,
    onPickProfilePhoto: (Uri) -> Unit,
    onUpdateUsername: (String) -> Unit,
    onChangePassword: (currentPassword: String?, newPassword: String, confirmNewPassword: String) -> Unit,
    onClearAuthFeedback: () -> Unit,
    onSignOut: () -> Unit,
    onOpenAiDrawer: () -> Unit,
    onBackHome: () -> Unit,
    modifier: Modifier = Modifier,
    onToggleWeeklyHoliday: (DayOfWeek) -> Unit = {},
    onUpdateStreakRequirement: (Int) -> Unit = {},
    onUpdateSleepTrackingStartMins: (Int) -> Unit = {},
    onUpdateSleepConfirmMins: (Int) -> Unit = {},
    onImportLegacyData: () -> Unit = {},
    onDismissLegacyData: () -> Unit = {},
    autoThemeEnabled: Boolean = LocalAutoThemeEnabled.current,
    onSetAutoThemeEnabled: (Boolean) -> Unit = LocalSetAutoThemeEnabled.current
) {
    BackHandler(onBack = onBackHome)

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            uri?.let(onPickProfilePhoto)
        }
    )

    var editableUsername by remember(activeUser.sessionKey, activeUser.username) {
        mutableStateOf(activeUser.username)
    }
    var currentPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showPasswords by remember { mutableStateOf(false) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = InkNavy,
        unfocusedBorderColor = SoftBorderBlue,
        focusedLabelColor = InkNavy,
        unfocusedLabelColor = InkMuted,
        cursorColor = InkNavy,
        focusedTextColor = InkNavy,
        unfocusedTextColor = InkNavy,
        focusedContainerColor = SurfaceLow,
        unfocusedContainerColor = SurfaceLow
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 520.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TopProfileStrip(
            formattedDate = uiState.formattedDate,
            streakDays = uiState.metrics.streakDays,
            earnedUsd = uiState.metrics.earnedUsd,
            avatarModel = activeUser.avatarModel,
            onProfileClick = onBackHome
        )

        // Profile Hero Card with Photo Picker
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = CardWhite,
            border = BorderStroke(1.dp, SoftBorderBlue),
            shadowElevation = 6.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(88.dp)
                        .testTag("profile_photo_picker_trigger")
                        .clickable {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        modifier = Modifier.size(84.dp),
                        shape = CircleShape,
                        color = SurfaceLow,
                        border = BorderStroke(2.dp, SoftBorderBlue),
                        shadowElevation = 4.dp
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (!activeUser.avatarModel.isNullOrBlank()) {
                                SubcomposeAsyncImage(
                                    model = activeUser.avatarModel,
                                    contentDescription = "${activeUser.username} profile photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                    error = {
                                        Icon(
                                            Icons.Rounded.Person,
                                            contentDescription = null,
                                            tint = InkNavy,
                                            modifier = Modifier.size(38.dp)
                                        )
                                    }
                                )
                            } else {
                                Icon(
                                    Icons.Rounded.Person,
                                    contentDescription = "Default user avatar",
                                    tint = InkNavy,
                                    modifier = Modifier.size(38.dp)
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(InkNavy)
                            .border(2.dp, CardWhite, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CameraAlt,
                            contentDescription = "Change profile photo",
                            tint = OnInkNavy,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                Text(
                    text = activeUser.username,
                    style = MaterialTheme.typography.headlineMedium,
                    color = InkNavy
                )

                Surface(
                    shape = CircleShape,
                    color = SurfaceContainer,
                    border = BorderStroke(1.dp, SoftBorderBlue)
                ) {
                    Text(
                        text = when {
                            activeUser.mode == AuthMode.GOOGLE && !activeUser.email.isNullOrBlank() ->
                                "Google • ${activeUser.email}"
                            activeUser.mode == AuthMode.GOOGLE -> "Google Account"
                            activeUser.mode == AuthMode.EMAIL && !activeUser.email.isNullOrBlank() ->
                                "Email • ${activeUser.email}"
                            activeUser.mode == AuthMode.EMAIL -> "Email Account"
                            else -> "Username & Password Account"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = InkNavy,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }

                Surface(
                    modifier = Modifier
                        .testTag("change_photo_button")
                        .clip(CircleShape)
                        .clickable {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                    shape = CircleShape,
                    color = SurfaceLow,
                    border = BorderStroke(1.dp, SoftBorderBlue)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CameraAlt,
                            contentDescription = null,
                            tint = InkNavy,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Change Profile Photo",
                            style = MaterialTheme.typography.labelMedium,
                            color = InkNavy
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Rounded.LocationOn, contentDescription = null, tint = InkMuted, modifier = Modifier.size(16.dp))
                    Text(uiState.metrics.locationName, style = MaterialTheme.typography.bodyMedium, color = InkMuted)
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SketchFlameIcon(
                            size = 18.dp,
                            fillColor = if (uiState.metrics.streakDays > 0) FlameOrangeAccent else InkMuted.copy(alpha = 0.25f)
                        )
                        Text(
                            text = "${uiState.metrics.streakDays} day streak",
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkNavy,
                            modifier = Modifier.testTag("profile_streak_days_label")
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SketchCoinIcon(size = 18.dp)
                        Text(String.format(Locale.US, "$%.2f earned", uiState.metrics.earnedUsd), style = MaterialTheme.typography.bodyMedium, color = InkNavy)
                    }
                }
            }
        }

        // Explicit Legacy Local Data Migration Card (never auto-attaches unowned data)
        if (uiState.hasUnclaimedLegacyData) {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = CardWhite,
                border = BorderStroke(1.2.dp, PastelPeriwinkle),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("legacy_data_migration_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Previous Local Data Found",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = InkNavy
                    )
                    Text(
                        text = "This device has unlinked local data created before sign-in. Import it into ${activeUser.email ?: activeUser.username}, or keep this account separate.",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDismissLegacyData,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, SoftBorderBlue),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("dismiss_legacy_data_button")
                        ) {
                            Text("Keep Separate", color = InkNavy)
                        }
                        Button(
                            onClick = onImportLegacyData,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = InkNavy, contentColor = OnInkNavy),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("import_legacy_data_button")
                        ) {
                            Text("Import Data")
                        }
                    }
                }
            }
        }

        // Account Credentials Card (Change Username & Password)
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = CardWhite,
            border = BorderStroke(1.dp, SoftBorderBlue),
            shadowElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("account_security_card")
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Username & Password",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = InkNavy
                )

                if (!authFeedback.errorMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MatteTerracotta.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, MatteTerracotta),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = authFeedback.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MatteTerracotta,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }

                if (!authFeedback.statusMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = SkyAccent.copy(alpha = 0.28f),
                        border = BorderStroke(1.dp, InkNavy.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = authFeedback.statusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = InkNavy,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }

                // Username editor
                OutlinedTextField(
                    value = editableUsername,
                    onValueChange = {
                        editableUsername = it
                        if (authFeedback.errorMessage != null || authFeedback.statusMessage != null) {
                            onClearAuthFeedback()
                        }
                    },
                    label = { Text("Username") },
                    leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null, tint = InkNavy) },
                    singleLine = true,
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_username_input")
                )

                Button(
                    onClick = { onUpdateUsername(editableUsername) },
                    enabled = !authFeedback.isBusy && editableUsername.trim().length in 3..30,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = InkNavy, contentColor = OnInkNavy),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("save_username_button")
                ) {
                    Text("Save Username", style = MaterialTheme.typography.labelLarge)
                }

                HorizontalDivider(color = SoftBorderBlue)

                Text(
                    text = if (activeUser.hasLocalPassword) "Change Password" else "Set Local Password",
                    style = MaterialTheme.typography.titleSmall,
                    color = InkNavy
                )
                if (!activeUser.hasLocalPassword) {
                    Text(
                        text = "Set a password so you can also sign in using your username anytime.",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted
                    )
                }

                if (activeUser.hasLocalPassword) {
                    OutlinedTextField(
                        value = currentPassword,
                        onValueChange = {
                            currentPassword = it
                            if (authFeedback.errorMessage != null || authFeedback.statusMessage != null) {
                                onClearAuthFeedback()
                            }
                        },
                        label = { Text("Current Password") },
                        leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null, tint = InkNavy) },
                        trailingIcon = {
                            IconButton(onClick = { showPasswords = !showPasswords }) {
                                Icon(
                                    imageVector = if (showPasswords) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (showPasswords) "Hide passwords" else "Show passwords",
                                    tint = InkNavy
                                )
                            }
                        },
                        singleLine = true,
                        visualTransformation = if (showPasswords) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
                        colors = fieldColors,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("profile_current_password_input")
                    )
                }

                OutlinedTextField(
                    value = newPassword,
                    onValueChange = {
                        newPassword = it
                        if (authFeedback.errorMessage != null || authFeedback.statusMessage != null) {
                            onClearAuthFeedback()
                        }
                    },
                    label = { Text("New Password") },
                    placeholder = { Text("At least 6 characters") },
                    leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null, tint = InkNavy) },
                    trailingIcon = if (!activeUser.hasLocalPassword) {
                        {
                            IconButton(onClick = { showPasswords = !showPasswords }) {
                                Icon(
                                    imageVector = if (showPasswords) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (showPasswords) "Hide passwords" else "Show passwords",
                                    tint = InkNavy
                                )
                            }
                        }
                    } else null,
                    singleLine = true,
                    visualTransformation = if (showPasswords) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
                    colors = fieldColors,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_new_password_input")
                )

                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = {
                        confirmPassword = it
                        if (authFeedback.errorMessage != null || authFeedback.statusMessage != null) {
                            onClearAuthFeedback()
                        }
                    },
                    label = { Text("Confirm New Password") },
                    leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null, tint = InkNavy) },
                    singleLine = true,
                    visualTransformation = if (showPasswords) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    colors = fieldColors,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_confirm_password_input")
                )

                Button(
                    onClick = {
                        onChangePassword(
                            if (activeUser.hasLocalPassword) currentPassword else null,
                            newPassword,
                            confirmPassword
                        )
                        currentPassword = ""
                        newPassword = ""
                        confirmPassword = ""
                    },
                    enabled = !authFeedback.isBusy && newPassword.isNotBlank() && confirmPassword.isNotBlank(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = InkNavy, contentColor = OnInkNavy),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("save_password_button")
                ) {
                    Text(
                        text = if (activeUser.hasLocalPassword) "Update Password" else "Set Password",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }

        // Automatic Theme Switching Card
        val autoThemeCd = stringResource(R.string.settings_auto_theme_cd)
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = CardWhite,
            border = BorderStroke(1.dp, SoftBorderBlue),
            shadowElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("auto_theme_switching_card")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSetAutoThemeEnabled(!autoThemeEnabled) }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(SurfaceContainer)
                        .border(1.dp, SoftBorderBlue, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BrightnessAuto,
                        contentDescription = autoThemeCd,
                        tint = InkNavy,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.settings_auto_theme_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = InkNavy
                    )
                    Text(
                        text = stringResource(
                            if (autoThemeEnabled) {
                                R.string.settings_auto_theme_subtitle_on
                            } else {
                                R.string.settings_auto_theme_subtitle_off
                            }
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted
                    )
                }
                Switch(
                    checked = autoThemeEnabled,
                    onCheckedChange = onSetAutoThemeEnabled,
                    modifier = Modifier
                        .testTag("auto_theme_switch")
                        .semantics { contentDescription = autoThemeCd },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = OnInkNavy,
                        checkedTrackColor = InkNavy,
                        uncheckedThumbColor = InkMuted,
                        uncheckedTrackColor = SurfaceLow,
                        uncheckedBorderColor = SoftBorderBlue
                    )
                )
            }
        }

        // Auto-Synced Sleep Boundary Card (follows scheduled nighttime Sleep activity)
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = CardWhite,
            border = BorderStroke(1.dp, SoftBorderBlue),
            shadowElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("auto_sleep_boundary_card")
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Bedtime, contentDescription = "Sleep boundary", tint = InkNavy, modifier = Modifier.size(20.dp))
                    val boundaryTitle = uiState.sleepBoundaryMins24?.let { minsToHHMM(it) } ?: "Not scheduled"
                    Text(
                        text = "Sleep Boundary • $boundaryTitle",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = InkNavy
                    )
                }
                val sourceSummary = if (uiState.sleepBoundarySourceLabel != null && uiState.sleepBoundarySourceRange != null) {
                    "Automatically follows \"${uiState.sleepBoundarySourceLabel}\" (${uiState.sleepBoundarySourceRange}). Daytime naps outside 18:00–06:00 do not move this boundary."
                } else {
                    "Automatically follows the start time of your nighttime Sleep or Rest activity (18:00–06:00). Daytime naps do not affect it."
                }
                Text(
                    text = sourceSummary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkMuted
                )
            }
        }

        // Configurable Sleep Tracking Start Time & OS Lock/Unlock Access Card
        val settingsContext = LocalContext.current
        val settingsLifecycleOwner = LocalLifecycleOwner.current
        var sleepResumeTick by remember { mutableIntStateOf(0) }
        DisposableEffect(settingsLifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    sleepResumeTick++
                }
            }
            settingsLifecycleOwner.lifecycle.addObserver(observer)
            onDispose { settingsLifecycleOwner.lifecycle.removeObserver(observer) }
        }
        val configuredStartMins = SleepDetectionEngine.normalizeStartMins(uiState.metrics.sleepTrackingStartMins)
        val configuredConfirmMins = SleepDetectionEngine.normalizeStartMins(uiState.metrics.sleepConfirmMins)
        val formattedStartTime = minsToHHMM(configuredStartMins)
        val formattedConfirmTime = minsToHHMM(configuredConfirmMins)
        val sleepTrackerStatus = remember(configuredStartMins, configuredConfirmMins, sleepResumeTick) {
            runCatching { SleepActivityMonitor.loadStatusSummary(settingsContext) }.getOrNull()
        }
        val usageAccessGranted = remember(sleepResumeTick) {
            SleepUsageEventsReader.hasUsageAccess(settingsContext)
        }
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = CardWhite,
            border = BorderStroke(1.dp, SoftBorderBlue),
            shadowElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("sleep_tracking_settings_card")
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bedtime,
                            contentDescription = stringResource(R.string.sleep_settings_card_title),
                            tint = InkNavy,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = stringResource(R.string.sleep_settings_card_title),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = InkNavy
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = SurfaceContainer
                    ) {
                        Text(
                            text = formattedStartTime,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = InkNavy,
                            modifier = Modifier
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                .testTag("sleep_tracking_start_time_value")
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.sleep_settings_card_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = InkMuted
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val decreaseCd = stringResource(R.string.sleep_settings_decrease_cd)
                    val increaseCd = stringResource(R.string.sleep_settings_increase_cd)
                    OutlinedButton(
                        onClick = {
                            onUpdateSleepTrackingStartMins(
                                SleepDetectionEngine.normalizeStartMins(configuredStartMins - 15)
                            )
                        },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("sleep_tracking_start_minus_btn")
                            .semantics { contentDescription = decreaseCd }
                    ) {
                        Icon(Icons.Rounded.Remove, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(4.dp))
                        Text("15m")
                    }
                    Text(
                        text = formattedStartTime,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                        color = InkNavy
                    )
                    OutlinedButton(
                        onClick = {
                            onUpdateSleepTrackingStartMins(
                                SleepDetectionEngine.normalizeStartMins(configuredStartMins + 15)
                            )
                        },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("sleep_tracking_start_plus_btn")
                            .semantics { contentDescription = increaseCd }
                    ) {
                        Text("15m")
                        Spacer(modifier = Modifier.size(4.dp))
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                }
                HorizontalDivider(color = SoftBorderBlue.copy(alpha = 0.6f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.sleep_confirm_settings_title),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = InkNavy,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        shape = CircleShape,
                        color = SurfaceContainer
                    ) {
                        Text(
                            text = formattedConfirmTime,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = InkNavy,
                            modifier = Modifier
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                .testTag("sleep_confirm_time_value")
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.sleep_confirm_settings_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = InkMuted
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val decreaseConfirmCd = stringResource(R.string.sleep_confirm_decrease_cd)
                    val increaseConfirmCd = stringResource(R.string.sleep_confirm_increase_cd)
                    OutlinedButton(
                        onClick = {
                            onUpdateSleepConfirmMins(
                                SleepDetectionEngine.normalizeStartMins(configuredConfirmMins - 15)
                            )
                        },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("sleep_confirm_minus_btn")
                            .semantics { contentDescription = decreaseConfirmCd }
                    ) {
                        Icon(Icons.Rounded.Remove, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(4.dp))
                        Text("15m")
                    }
                    Text(
                        text = formattedConfirmTime,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                        color = InkNavy
                    )
                    OutlinedButton(
                        onClick = {
                            onUpdateSleepConfirmMins(
                                SleepDetectionEngine.normalizeStartMins(configuredConfirmMins + 15)
                            )
                        },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("sleep_confirm_plus_btn")
                            .semantics { contentDescription = increaseConfirmCd }
                    ) {
                        Text("15m")
                        Spacer(modifier = Modifier.size(4.dp))
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                }
                if (sleepTrackerStatus != null) {
                    val phaseText = when (sleepTrackerStatus.phase) {
                        SleepTrackingPhase.WAITING_FOR_START ->
                            stringResource(R.string.sleep_status_phase_waiting, formattedStartTime)
                        SleepTrackingPhase.ACTIVE_NO_LOCK ->
                            stringResource(R.string.sleep_status_phase_active_no_lock)
                        SleepTrackingPhase.ACTIVE_LOCKED -> {
                            val lockLabel = sleepTrackerStatus.activeLockEpochMs?.let { formatEpochToTimeLabel(it) } ?: formattedStartTime
                            if (sleepTrackerStatus.isConfirmedForCycle) {
                                stringResource(R.string.sleep_status_phase_locked_confirmed, lockLabel)
                            } else {
                                stringResource(R.string.sleep_status_phase_locked, lockLabel, formattedConfirmTime)
                            }
                        }
                        SleepTrackingPhase.COMPLETED_FOR_CYCLE ->
                            stringResource(R.string.sleep_status_phase_completed, formattedStartTime)
                    }
                    Text(
                        text = phaseText,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = InkNavy,
                        modifier = Modifier.testTag("sleep_tracking_phase_label")
                    )
                }
                HorizontalDivider(color = SoftBorderBlue.copy(alpha = 0.6f))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (usageAccessGranted) {
                            stringResource(R.string.sleep_usage_access_enabled)
                        } else {
                            stringResource(R.string.sleep_usage_access_off)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (usageAccessGranted) OnlineGreen else MatteTerracotta,
                        modifier = Modifier.testTag("sleep_usage_access_status")
                    )
                    if (!usageAccessGranted) {
                        OutlinedButton(
                            onClick = { SleepUsageEventsReader.openUsageAccessSettings(settingsContext) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("sleep_enable_usage_access_btn")
                        ) {
                            Text(stringResource(R.string.sleep_usage_access_enable_btn))
                        }
                    }
                }
            }
        }

        // Weekly Holidays & Dynamic First Working Day Card
        val holidays = uiState.metrics.weeklyHolidays
        val firstWorkingDay = WeekScheduleConfig.determineFirstWorkingDay(holidays)
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = CardWhite,
            border = BorderStroke(1.dp, SoftBorderBlue),
            shadowElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("weekly_holidays_card")
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CalendarToday,
                        contentDescription = "Weekly holidays",
                        tint = InkNavy,
                        modifier = Modifier.size(19.dp)
                    )
                    Text(
                        text = "Weekly Holidays & Workweek",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = InkNavy
                    )
                }

                Text(
                    text = "Workweek starts: ${WeekScheduleConfig.englishWeekdayLabel(firstWorkingDay)} (${WeekScheduleConfig.shortPersianWeekdayLabel(firstWorkingDay)})",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = InkNavy,
                    modifier = Modifier.testTag("first_working_day_summary")
                )

                Text(
                    text = "Tap day(s) to mark your weekly holidays. At least one working day is always preserved.",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkMuted
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WeekScheduleConfig.ORDERED_WEEKDAYS.forEach { day ->
                        val isHoliday = day in holidays
                        val isFirstWorking = day == firstWorkingDay
                        val canToggle = isHoliday || holidays.size < 6
                        Surface(
                            modifier = Modifier
                                .testTag("holiday_toggle_${day.name}")
                                .clip(CircleShape)
                                .clickable(enabled = canToggle) { onToggleWeeklyHoliday(day) },
                            shape = CircleShape,
                            color = when {
                                isHoliday -> MatteCoral.copy(alpha = 0.22f)
                                isFirstWorking -> SkyAccent.copy(alpha = 0.24f)
                                else -> SurfaceLow
                            },
                            border = BorderStroke(
                                width = if (isHoliday || isFirstWorking) 1.4.dp else 1.dp,
                                color = when {
                                    isHoliday -> MatteCoral
                                    isFirstWorking -> InkNavy
                                    else -> SoftBorderBlue
                                }
                            )
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = WeekScheduleConfig.shortPersianWeekdayLabel(day),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (isHoliday) MatteTerracotta else InkNavy
                                )
                                Text(
                                    text = WeekScheduleConfig.englishWeekdayLabel(day).take(3),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isHoliday) MatteTerracotta else InkMuted
                                )
                            }
                        }
                    }
                }
            }
        }

        // Daily Streak Goal Card
        val streakReq = uiState.metrics.streakDailyRequirement.coerceIn(1, 12)
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = CardWhite,
            border = BorderStroke(1.dp, SoftBorderBlue),
            shadowElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("streak_goal_card")
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SketchFlameIcon(
                            size = 20.dp,
                            fillColor = if (uiState.metrics.streakDays > 0) FlameOrangeAccent else InkMuted.copy(alpha = 0.25f)
                        )
                        Text(
                            text = "Daily Streak Goal",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = InkNavy
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = if (uiState.metrics.todayCompletedQualifyingCount >= streakReq) {
                            OnlineGreen.copy(alpha = 0.16f)
                        } else {
                            SurfaceContainer
                        }
                    ) {
                        Text(
                            text = "Today: ${uiState.metrics.todayCompletedQualifyingCount}/$streakReq",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (uiState.metrics.todayCompletedQualifyingCount >= streakReq) OnlineGreen else InkNavy,
                            modifier = Modifier
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                .testTag("profile_streak_today_progress")
                        )
                    }
                }

                Text(
                    text = "Complete at least $streakReq scheduled activities per day to grow your daily streak.",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkMuted
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Activities per day",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = InkNavy
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("streak_req_minus")
                                .clip(CircleShape)
                                .clickable(enabled = streakReq > 1) {
                                    onUpdateStreakRequirement((streakReq - 1).coerceAtLeast(1))
                                },
                            shape = CircleShape,
                            color = if (streakReq > 1) SurfaceLow else SurfaceContainer,
                            border = BorderStroke(1.dp, SoftBorderBlue)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Remove,
                                    contentDescription = "Decrease daily streak goal",
                                    tint = if (streakReq > 1) InkNavy else InkMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        Text(
                            text = "$streakReq",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = InkNavy,
                            modifier = Modifier.testTag("streak_req_value")
                        )

                        Surface(
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("streak_req_plus")
                                .clip(CircleShape)
                                .clickable(enabled = streakReq < 12) {
                                    onUpdateStreakRequirement((streakReq + 1).coerceAtMost(12))
                                },
                            shape = CircleShape,
                            color = if (streakReq < 12) InkNavy else SurfaceContainer
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "Increase daily streak goal",
                                    tint = if (streakReq < 12) OnInkNavy else InkMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // AI Coach Integration Status Card
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = CardWhite,
            border = BorderStroke(1.dp, SoftBorderBlue),
            shadowElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .clickable(onClick = onOpenAiDrawer)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("Stitch AI Coach (Placeholder Mode)", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = InkNavy)
                Text(
                    text = "Live Gemini responses require enabling Firebase AI Logic. Tap to open the assistant drawer with sample schedule-aware responses.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkMuted
                )
            }
        }

        // Sign Out Button
        OutlinedButton(
            onClick = onSignOut,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.2.dp, MatteTerracotta.copy(alpha = 0.65f)),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = CardWhite,
                contentColor = MatteTerracotta
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("sign_out_button")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Logout,
                contentDescription = null,
                tint = MatteTerracotta,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.size(8.dp))
            Text("Sign Out", style = MaterialTheme.typography.titleMedium, color = MatteTerracotta)
        }
    }
}
