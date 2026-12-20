package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.BlockIcon
import com.example.icons.IconSearchRepository
import com.example.ui.theme.InkNavy
import com.example.ui.theme.SoftBorderBlue
import com.example.ui.theme.SurfaceContainer
import com.example.ui.theme.SurfaceLow

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Shared repository holder so in-memory catalog, search results, and vector caches
 * are reused across modals and forms. Also owns a non-disposable IO scope so selected
 * custom icon vectors finish caching even after the picker dialog closes.
 */
object SharedIconSearchProvider {
    val repository: IconSearchRepository by lazy { IconSearchRepository() }
    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun ensureAndPinVector(
        fullIconId: String,
        targetRepository: IconSearchRepository = repository
    ) {
        val cleanId = fullIconId.removePrefix("iconify:").trim()
        if (!cleanId.contains(':') || cleanId.contains(' ')) return
        com.example.icons.IconVectorCache.pin(cleanId)
        if (com.example.icons.IconVectorCache.contains(cleanId)) return
        backgroundScope.launch {
            runCatching { targetRepository.ensureVectorCached(cleanId, pin = true) }
        }
    }

    fun hydrateMissingVectors(
        iconKeys: Collection<String>,
        targetRepository: IconSearchRepository = repository
    ) {
        val iconifyIds = iconKeys
            .filter { it.startsWith(BlockIcon.ICONIFY_PREFIX) || (it.contains(':') && !it.contains(' ')) }
            .map { it.removePrefix(BlockIcon.ICONIFY_PREFIX).trim() }
            .filter { it.contains(':') && !it.contains(' ') }
            .distinct()
        if (iconifyIds.isEmpty()) return
        iconifyIds.forEach { com.example.icons.IconVectorCache.pin(it) }
        val missing = iconifyIds.filter { !com.example.icons.IconVectorCache.contains(it) }
        if (missing.isEmpty()) return
        backgroundScope.launch {
            runCatching { targetRepository.hydrateMissingVectors(missing, pin = true) }
        }
    }
}

/**
 * Manual icon selection strip with built-in quick icons plus a "More" option that opens
 * the full online Iconify icon browser. Never triggers automatic suggestions while typing.
 */
@Composable
internal fun SemanticIconPickerSection(
    @Suppress("UNUSED_PARAMETER") queryText: String = "",
    selectedIcon: BlockIcon,
    onSelectIcon: (BlockIcon) -> Unit,
    accentColor: Color,
    testTagPrefix: String,
    repository: IconSearchRepository = SharedIconSearchProvider.repository,
    @Suppress("UNUSED_PARAMETER") isEditMode: Boolean = false,
    @Suppress("UNUSED_PARAMETER") triggerOpenSignal: Int = 0
) {
    var showIconBrowser by remember(testTagPrefix) { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Icon • ${selectedIcon.displayName}",
            style = MaterialTheme.typography.labelMedium,
            color = InkNavy.copy(alpha = 0.78f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (selectedIcon.isIconify) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(34.dp)
                            .testTag("${testTagPrefix}_selected_custom_icon")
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
                            .minimumInteractiveComponentSize()
                            .size(34.dp)
                            .testTag("${testTagPrefix}_quick_icon_${icon.key}")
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

            // "More" option opening the dedicated online Icon Browser
            Surface(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .heightIn(min = 36.dp)
                    .testTag("${testTagPrefix}_more_icons_button")
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { showIconBrowser = true },
                shape = RoundedCornerShape(14.dp),
                color = accentColor.copy(alpha = 0.22f),
                border = BorderStroke(1.dp, SoftBorderBlue)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GridView,
                        contentDescription = "Browse more icons",
                        tint = InkNavy,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "More",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = InkNavy
                    )
                }
            }
        }
    }

    if (showIconBrowser) {
        OnlineIconBrowserDialog(
            selectedIcon = selectedIcon,
            accentColor = accentColor,
            repository = repository,
            onSelectIcon = { chosen ->
                onSelectIcon(chosen)
                showIconBrowser = false
            },
            onDismiss = { showIconBrowser = false }
        )
    }
}
