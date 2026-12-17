package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.BlockIcon
import com.example.icons.DetectedLanguage
import com.example.icons.IconRecommendation
import com.example.icons.IconRecommendationState
import com.example.icons.IconSearchRepository
import com.example.icons.LanguageDetector
import com.example.ui.theme.CardWhite
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkNavy
import com.example.ui.theme.SoftBorderBlue
import com.example.ui.theme.SurfaceContainer
import com.example.ui.theme.SurfaceLow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Shared repository holder so in-memory search & ranking results are reused across modals and forms.
 */
object SharedIconSearchProvider {
    val repository: IconSearchRepository by lazy { IconSearchRepository() }
}

/**
 * VS Code-inspired semantic icon recommendation popup + fallback icon strip.
 * Reads [queryText] with 450ms debounce and updates ONLY [selectedIcon] via [onSelectIcon],
 * preserving the user's original activity title verbatim.
 */
@Composable
internal fun SemanticIconPickerSection(
    queryText: String,
    selectedIcon: BlockIcon,
    onSelectIcon: (BlockIcon) -> Unit,
    accentColor: Color,
    testTagPrefix: String,
    repository: IconSearchRepository = SharedIconSearchProvider.repository,
    isEditMode: Boolean = false,
    triggerOpenSignal: Int = 0
) {
    val scope = rememberCoroutineScope()
    var recState by remember { mutableStateOf<IconRecommendationState>(IconRecommendationState.Idle) }
    var dismissedQuery by remember { mutableStateOf<String?>(null) }
    var editSuggestionsUnlocked by remember(isEditMode, testTagPrefix) { mutableStateOf(!isEditMode) }

    LaunchedEffect(triggerOpenSignal) {
        if (triggerOpenSignal > 0) {
            editSuggestionsUnlocked = true
            dismissedQuery = null
        }
    }

    LaunchedEffect(queryText, editSuggestionsUnlocked) {
        val trimmed = queryText.trim()
        if (!editSuggestionsUnlocked) {
            recState = IconRecommendationState.Idle
            return@LaunchedEffect
        }
        dismissedQuery = null
        if (trimmed.length < 2) {
            recState = IconRecommendationState.Idle
            return@LaunchedEffect
        }
        val detected = LanguageDetector.detectLanguage(trimmed)
        recState = IconRecommendationState.Loading(trimmed, detected)
        delay(450L)
        val output = withContext(Dispatchers.IO) {
            repository.recommend(trimmed)
        }
        recState = if (output.recommendations.isEmpty()) {
            IconRecommendationState.Empty(
                query = trimmed,
                language = output.expansion.detectedLanguage,
                isOffline = output.isOfflineFallback
            )
        } else {
            IconRecommendationState.Success(
                query = trimmed,
                language = output.expansion.detectedLanguage,
                recommendations = output.recommendations,
                isOfflineFallback = output.isOfflineFallback
            )
        }
    }

    val currentTrimmed = queryText.trim()
    val shouldShowPopup = editSuggestionsUnlocked &&
        currentTrimmed.length >= 2 &&
        dismissedQuery != currentTrimmed &&
        recState !is IconRecommendationState.Idle

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // VS Code-style autocomplete popup anchored cleanly below the Title input
        AnimatedVisibility(
            visible = shouldShowPopup,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("${testTagPrefix}_icon_popup"),
                shape = RoundedCornerShape(18.dp),
                color = CardWhite,
                border = BorderStroke(1.dp, SoftBorderBlue),
                shadowElevation = 6.dp
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val detectedLang = when (val s = recState) {
                        is IconRecommendationState.Loading -> s.language
                        is IconRecommendationState.Success -> s.language
                        is IconRecommendationState.Empty -> s.language
                        IconRecommendationState.Idle -> DetectedLanguage.ENGLISH
                    }
                    val langBadge = when (detectedLang) {
                        DetectedLanguage.PERSIAN -> "FA → EN"
                        DetectedLanguage.ENGLISH -> "EN"
                        DetectedLanguage.MIXED -> "FA + EN"
                    }
                    val isOffline = (recState as? IconRecommendationState.Success)?.isOfflineFallback == true

                    // Popup header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = InkNavy,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Suggested Icons",
                                style = MaterialTheme.typography.labelLarge,
                                color = InkNavy
                            )
                            Surface(
                                shape = CircleShape,
                                color = accentColor.copy(alpha = 0.25f),
                                border = BorderStroke(1.dp, SoftBorderBlue)
                            ) {
                                Text(
                                    text = langBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkNavy,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            if (isOffline) {
                                Surface(
                                    shape = CircleShape,
                                    color = SurfaceContainer
                                ) {
                                    Text(
                                        text = "Offline",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = InkMuted,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .testTag("${testTagPrefix}_close_icon_popup")
                                .clip(CircleShape)
                                .clickable { dismissedQuery = currentTrimmed },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close icon suggestions",
                                tint = InkNavy.copy(alpha = 0.7f),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    when (val state = recState) {
                        is IconRecommendationState.Loading -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = InkNavy
                                )
                                Text(
                                    text = "Matching concepts for \"${state.query}\"...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = InkNavy.copy(alpha = 0.75f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        is IconRecommendationState.Success -> {
                            // 2-column VS Code style concept grid (max 6 unique semantic concepts)
                            val rows = state.recommendations.chunked(2)
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                rows.forEach { rowItems ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        rowItems.forEach { rec ->
                                            val candidateBlockIcon = BlockIcon.iconify(rec.fullId)
                                            val isSelected = selectedIcon == candidateBlockIcon
                                            RecommendationItemChip(
                                                rec = rec,
                                                blockIcon = candidateBlockIcon,
                                                isSelected = isSelected,
                                                accentColor = accentColor,
                                                testTag = "${testTagPrefix}_suggest_${rec.conceptRoot}",
                                                onClick = {
                                                    onSelectIcon(candidateBlockIcon)
                                                    dismissedQuery = currentTrimmed
                                                    scope.launch(Dispatchers.IO) {
                                                        repository.ensureVectorCached(rec.fullId)
                                                    }
                                                },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        if (rowItems.size == 1) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }

                        is IconRecommendationState.Empty -> {
                            Text(
                                text = "No exact concept match yet. Pick an icon below.",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkNavy.copy(alpha = 0.7f),
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }

                        IconRecommendationState.Idle -> Unit
                    }
                }
            }
        }

        // Manual / Fallback Icon Strip + Current Selection Header
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Icon • ${selectedIcon.displayName}",
                    style = MaterialTheme.typography.labelMedium,
                    color = InkNavy.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (currentTrimmed.length >= 2 && !shouldShowPopup) {
                    Surface(
                        modifier = Modifier
                            .testTag("${testTagPrefix}_reopen_icon_popup")
                            .clip(CircleShape)
                            .clickable {
                                editSuggestionsUnlocked = true
                                dismissedQuery = null
                            },
                        shape = CircleShape,
                        color = accentColor.copy(alpha = 0.25f),
                        border = BorderStroke(1.dp, InkNavy.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = "Show suggested icons",
                                tint = InkNavy,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "Suggestions",
                                style = MaterialTheme.typography.labelSmall,
                                color = InkNavy
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (selectedIcon.isIconify) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(accentColor.copy(alpha = 0.3f))
                            .border(1.8.dp, InkNavy, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        SketchBlockIconView(icon = selectedIcon, size = 18.dp, tint = InkNavy)
                    }
                }
                BlockIcon.entries.forEach { icon ->
                    val isSel = selectedIcon == icon
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(if (isSel) SurfaceContainer else SurfaceLow)
                            .border(
                                width = if (isSel) 1.6.dp else 1.dp,
                                color = if (isSel) InkNavy else SoftBorderBlue,
                                shape = CircleShape
                            )
                            .clickable { onSelectIcon(icon) },
                        contentAlignment = Alignment.Center
                    ) {
                        SketchBlockIconView(icon = icon, size = 18.dp, tint = InkNavy)
                    }
                }
            }
        }
    }
}

@Composable
private fun RecommendationItemChip(
    rec: IconRecommendation,
    blockIcon: BlockIcon,
    isSelected: Boolean,
    accentColor: Color,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag(testTag)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected) accentColor.copy(alpha = 0.28f) else SurfaceLow,
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) InkNavy else SoftBorderBlue
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(if (isSelected) CardWhite else accentColor.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                SketchBlockIconView(icon = blockIcon, size = 17.dp, tint = InkNavy)
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = rec.conceptLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = InkNavy,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = rec.prefix,
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isSelected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Selected",
                    tint = InkNavy,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}
