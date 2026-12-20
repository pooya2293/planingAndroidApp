package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.BlockIcon
import com.example.icons.BrowseIconItem
import com.example.icons.DetectedLanguage
import com.example.icons.IconSearchRepository
import com.example.icons.LanguageDetector
import com.example.ui.theme.CardWhite
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkNavy
import com.example.ui.theme.SoftBorderBlue
import com.example.ui.theme.SurfaceContainer
import com.example.ui.theme.SurfaceLow
import com.example.ui.theme.OnInkNavy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Full online Iconify icon browser opened from the "More" icon option.
 * Supports browsing all available collections, paginated infinite scroll, English & Persian search
 * (including partial matches and semantic expansion), caching, and loading/empty/error states.
 */
@Composable
fun OnlineIconBrowserDialog(
    selectedIcon: BlockIcon,
    accentColor: Color,
    repository: IconSearchRepository,
    onSelectIcon: (BlockIcon) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()

    var searchQuery by remember { mutableStateOf("") }
    var activeQuery by remember { mutableStateOf("") }
    var retryNonce by remember { mutableIntStateOf(0) }

    var items by remember { mutableStateOf<List<BrowseIconItem>>(emptyList()) }
    var isInitialLoading by remember { mutableStateOf(true) }
    var initialError by remember { mutableStateOf<String?>(null) }

    var hasMore by remember { mutableStateOf(false) }
    var nextOffset by remember { mutableStateOf<Int?>(null) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var loadMoreError by remember { mutableStateOf<String?>(null) }
    var totalEstimated by remember { mutableIntStateOf(0) }

    // Debounce typing inside the browser search field
    LaunchedEffect(searchQuery) {
        val trimmed = searchQuery.trim()
        if (trimmed != activeQuery) {
            if (trimmed.isNotEmpty()) {
                delay(280L)
            }
            activeQuery = trimmed
        }
    }

    // Load page 0 whenever activeQuery or retryNonce changes
    LaunchedEffect(activeQuery, retryNonce) {
        isInitialLoading = true
        initialError = null
        loadMoreError = null
        isLoadingMore = false

        val result = withContext(Dispatchers.IO) {
            repository.browseIcons(
                rawQuery = activeQuery,
                offset = 0,
                pageSize = IconSearchRepository.DEFAULT_BROWSE_PAGE_SIZE
            )
        }
        isInitialLoading = false
        if (result.isError) {
            items = emptyList()
            hasMore = false
            nextOffset = null
            totalEstimated = 0
            initialError = result.errorMessage
        } else {
            items = result.items
            hasMore = result.hasMore
            nextOffset = result.nextOffset
            totalEstimated = result.totalEstimated
            if (items.isNotEmpty()) {
                gridState.scrollToItem(0)
            }
        }
    }

    suspend fun loadNextPage() {
        val targetOffset = nextOffset ?: return
        if (isLoadingMore || isInitialLoading || !hasMore) return
        isLoadingMore = true
        loadMoreError = null

        val queryAtDispatch = activeQuery
        val pageResult = withContext(Dispatchers.IO) {
            repository.browseIcons(
                rawQuery = queryAtDispatch,
                offset = targetOffset,
                pageSize = IconSearchRepository.DEFAULT_BROWSE_PAGE_SIZE
            )
        }

        // Ignore stale pagination responses if query changed while loading
        if (queryAtDispatch != activeQuery) {
            isLoadingMore = false
            return
        }

        isLoadingMore = false
        if (pageResult.isError) {
            loadMoreError = pageResult.errorMessage
        } else {
            val existingIds = items.asSequence().map { it.fullId }.toHashSet()
            val newOnes = pageResult.items.filter { it.fullId !in existingIds }
            items = items + newOnes
            hasMore = pageResult.hasMore && pageResult.nextOffset != null && pageResult.items.isNotEmpty()
            nextOffset = pageResult.nextOffset
            totalEstimated = maxOf(totalEstimated, pageResult.totalEstimated)
        }
    }

    // Infinite scrolling: automatically load next page near the bottom of the grid
    LaunchedEffect(gridState, hasMore, isLoadingMore, isInitialLoading, loadMoreError, activeQuery) {
        snapshotFlow {
            val layoutInfo = gridState.layoutInfo
            val totalCount = layoutInfo.totalItemsCount
            val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            lastVisible to totalCount
        }
            .distinctUntilChanged()
            .collect { (lastVisible, totalCount) ->
                if (!isInitialLoading &&
                    !isLoadingMore &&
                    hasMore &&
                    loadMoreError == null &&
                    totalCount > 0 &&
                    lastVisible >= totalCount - 8
                ) {
                    loadNextPage()
                }
            }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = CardWhite,
                border = BorderStroke(1.dp, SoftBorderBlue),
                shadowElevation = 12.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .heightIn(min = 420.dp, max = 640.dp)
                    .testTag("icon_browser_dialog")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Browse Icons",
                                style = MaterialTheme.typography.headlineSmall,
                                color = InkNavy
                            )
                            val subtitle = when {
                                isInitialLoading -> "Loading online catalog..."
                                initialError != null -> "Connection error"
                                activeQuery.isEmpty() -> {
                                    if (totalEstimated > 0) "$totalEstimated+ online icons" else "Online icons"
                                }
                                else -> {
                                    val lang = LanguageDetector.detectLanguage(activeQuery)
                                    val mode = when (lang) {
                                        DetectedLanguage.PERSIAN -> "FA -> EN"
                                        DetectedLanguage.MIXED -> "FA + EN"
                                        DetectedLanguage.ENGLISH -> "EN"
                                    }
                                    "${items.size} shown • $mode"
                                }
                            }
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = InkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("icon_browser_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close icon browser",
                                tint = InkNavy
                            )
                        }
                    }

                    // Search Box (English & Persian)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(SurfaceLow)
                            .border(1.dp, SoftBorderBlue, RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Search icons",
                            tint = InkMuted,
                            modifier = Modifier.size(19.dp)
                        )
                        Box(modifier = Modifier.weight(1f)) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Search icons (English or فارسی)...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = InkMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = InkNavy),
                                cursorBrush = SolidColor(InkNavy),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("icon_browser_search_input")
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(28.dp)
                                    .testTag("icon_browser_clear_search")
                                    .clip(CircleShape)
                                    .background(SurfaceContainer)
                                    .clickable {
                                        searchQuery = ""
                                        activeQuery = ""
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear search",
                                    tint = InkNavy,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }

                    // Body: Loading / Error / Empty / Grid
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        when {
                            isInitialLoading -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .testTag("icon_browser_loading"),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(32.dp),
                                        strokeWidth = 3.dp,
                                        color = InkNavy
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = if (activeQuery.isEmpty()) {
                                            "Loading online icons..."
                                        } else {
                                            "Searching for \"$activeQuery\"..."
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = InkMuted
                                    )
                                }
                            }

                            initialError != null -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 16.dp)
                                        .testTag("icon_browser_error"),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CloudOff,
                                        contentDescription = "Offline or connection error",
                                        tint = InkMuted,
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = initialError ?: "Couldn't load icons online.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = InkNavy,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Button(
                                        onClick = { retryNonce++ },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = InkNavy,
                                            contentColor = OnInkNavy
                                        ),
                                        modifier = Modifier.testTag("icon_browser_retry_button")
                                    ) {
                                        Text("Retry")
                                    }
                                }
                            }

                            items.isEmpty() -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 16.dp)
                                        .testTag("icon_browser_empty"),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.SearchOff,
                                        contentDescription = "No icons found",
                                        tint = InkMuted,
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = if (activeQuery.isNotEmpty()) {
                                            "No icons found for \"$activeQuery\""
                                        } else {
                                            "No icons available right now"
                                        },
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                        color = InkNavy,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "Try an English or Persian activity word.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = InkMuted,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }

                            else -> {
                                LazyVerticalGrid(
                                    columns = GridCells.Adaptive(minSize = 76.dp),
                                    state = gridState,
                                    contentPadding = PaddingValues(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .testTag("icon_browser_grid")
                                ) {
                                    items(
                                        items = items,
                                        key = { it.fullId }
                                    ) { item ->
                                        val candidateIcon = BlockIcon.iconify(item.fullId)
                                        val isSelected = selectedIcon == candidateIcon
                                        BrowserIconTile(
                                            item = item,
                                            blockIcon = candidateIcon,
                                            isSelected = isSelected,
                                            accentColor = accentColor,
                                            onClick = {
                                                SharedIconSearchProvider.ensureAndPinVector(
                                                    fullIconId = item.fullId,
                                                    targetRepository = repository
                                                )
                                                onSelectIcon(candidateIcon)
                                            }
                                        )
                                    }

                                    if (isLoadingMore || loadMoreError != null || hasMore) {
                                        item(span = { GridItemSpan(maxLineSpan) }) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 8.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                when {
                                                    isLoadingMore -> {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                            modifier = Modifier.testTag("icon_browser_loading_more")
                                                        ) {
                                                            CircularProgressIndicator(
                                                                modifier = Modifier.size(18.dp),
                                                                strokeWidth = 2.dp,
                                                                color = InkNavy
                                                            )
                                                            Text(
                                                                text = "Loading more...",
                                                                style = MaterialTheme.typography.labelMedium,
                                                                color = InkMuted
                                                            )
                                                        }
                                                    }
                                                    loadMoreError != null -> {
                                                        OutlinedButton(
                                                            onClick = { scope.launch { loadNextPage() } },
                                                            border = BorderStroke(1.dp, SoftBorderBlue),
                                                            modifier = Modifier.testTag("icon_browser_load_more_retry")
                                                        ) {
                                                            Text("Retry loading more", color = InkNavy)
                                                        }
                                                    }
                                                    hasMore -> {
                                                        OutlinedButton(
                                                            onClick = { scope.launch { loadNextPage() } },
                                                            border = BorderStroke(1.dp, SoftBorderBlue),
                                                            modifier = Modifier.testTag("icon_browser_load_more_button")
                                                        ) {
                                                            Text("Load more", color = InkNavy)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BrowserIconTile(
    item: BrowseIconItem,
    blockIcon: BlockIcon,
    isSelected: Boolean,
    accentColor: Color,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .testTag("icon_browser_item_${item.fullId}")
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (isSelected) accentColor.copy(alpha = 0.28f) else SurfaceLow,
        border = BorderStroke(
            width = if (isSelected) 1.6.dp else 1.dp,
            color = if (isSelected) InkNavy else SoftBorderBlue
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (isSelected) CardWhite else accentColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                SketchBlockIconView(
                    icon = blockIcon,
                    size = 20.dp,
                    tint = InkNavy
                )
            }
            Text(
                text = item.displayLabel,
                style = MaterialTheme.typography.labelSmall,
                color = InkNavy,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}
