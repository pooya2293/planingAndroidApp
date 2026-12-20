package com.example.icons

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.util.concurrent.ConcurrentHashMap

data class BrowseIconItem(
    val fullId: String,
    val prefix: String,
    val name: String,
    val displayLabel: String
)

data class IconBrowseResult(
    val query: String,
    val offset: Int,
    val items: List<BrowseIconItem>,
    val totalEstimated: Int,
    val hasMore: Boolean,
    val nextOffset: Int?,
    val fromCache: Boolean,
    val errorMessage: String? = null
) {
    val isError: Boolean get() = errorMessage != null
}

/**
 * Coordinates language detection, semantic dictionary lookup, remote Iconify API search & catalog browsing,
 * pagination, result caching, and vector pre-caching.
 */
class IconSearchRepository(
    private val groupResolver: SemanticGroupResolver = SemanticGroupResolver(),
    private val dictionary: List<SemanticConceptEntry> = SemanticDictionary.entries,
    private val remoteDataSource: IconRemoteDataSource = IconifyApiClient()
) {
    private val searchCache = ConcurrentHashMap<String, CachedSearchEntry>()
    private val collectionCache = ConcurrentHashMap<String, List<String>>()
    private val browsePageCache = ConcurrentHashMap<String, IconBrowseResult>()

    private data class CachedSearchEntry(
        val recommendations: List<IconRecommendation>,
        val isOfflineFallback: Boolean,
        val expansion: SemanticExpansionResult
    )

    data class RecommendationOutput(
        val recommendations: List<IconRecommendation>,
        val expansion: SemanticExpansionResult,
        val isOfflineFallback: Boolean,
        val fromCache: Boolean
    )

    suspend fun recommend(rawQuery: String): RecommendationOutput = coroutineScope {
        val trimmed = rawQuery.trim()
        val expansion = groupResolver.resolve(trimmed)
        if (trimmed.length < 2) {
            return@coroutineScope RecommendationOutput(
                recommendations = emptyList(),
                expansion = expansion,
                isOfflineFallback = false,
                fromCache = false
            )
        }

        val cacheKey = "${expansion.detectedLanguage.name}:${trimmed.lowercase()}"
        searchCache[cacheKey]?.let { cached ->
            return@coroutineScope RecommendationOutput(
                recommendations = cached.recommendations,
                expansion = cached.expansion,
                isOfflineFallback = cached.isOfflineFallback,
                fromCache = true
            )
        }

        // 1. Collect curated dictionary candidates (provides rich concept labels & guaranteed offline support)
        val curatedCandidates = collectCuratedCandidates(expansion)

        // 2. Query Iconify REST API concurrently across the top semantic keywords (up to 6 queries)
        val queryKeywords = expansion.searchKeywords.take(6)
        val remoteResults = queryKeywords.map { kw ->
            async {
                kw to remoteDataSource.search(keyword = kw, limit = 16)
            }
        }.awaitAll()

        val onlineCandidates = mutableListOf<CandidateIcon>()
        var anyNetworkHits = false
        for ((kw, ids) in remoteResults) {
            if (ids.isNotEmpty()) anyNetworkHits = true
            val matchingSpec = findConceptSpecForKeyword(kw, expansion)
            ids.forEach { fullId ->
                val parts = fullId.split(':')
                if (parts.size == 2) {
                    val prefix = parts[0]
                    val name = parts[1]
                    onlineCandidates += CandidateIcon(
                        fullId = fullId,
                        prefix = prefix,
                        name = name,
                        querySource = kw,
                        conceptHintRoot = matchingSpec?.conceptRoot,
                        conceptHintLabel = matchingSpec?.displayLabel,
                        isDirectMatch = expansion.normalizedEnglishQuery.split(' ').any { it == name || it == kw },
                        isOfflineFallback = false
                    )
                }
            }
        }

        // 3. Merge online Iconify hits with curated offline-safe concept entries
        val combinedCandidates = onlineCandidates + curatedCandidates

        // 4. Deduplicate visual variants (e.g. home, home-outline, home-filled -> 1 Home concept)
        val groups = IconDeduplicator.deduplicate(combinedCandidates)

        // 5. Rank & select at most 6 unique semantic concepts
        val ranked = IconRankingEngine.rank(groups, expansion, IconRankingEngine.MAX_RECOMMENDATIONS)

        // 6. Pre-fetch & cache missing SVG vectors for selected recommendations in background/batched call
        val isOfflineFallback = !anyNetworkHits && ranked.isNotEmpty()
        if (anyNetworkHits) {
            prefetchVectorsByIds(ranked.map { it.fullId })
        }

        searchCache[cacheKey] = CachedSearchEntry(
            recommendations = ranked,
            isOfflineFallback = isOfflineFallback,
            expansion = expansion
        )

        RecommendationOutput(
            recommendations = ranked,
            expansion = expansion,
            isOfflineFallback = isOfflineFallback,
            fromCache = false
        )
    }

    /**
     * Fetches a paginated page of online Iconify icons for the "More" Icon Browser.
     * - When [rawQuery] is blank: streams full online Iconify collections (lucide, tabler, material-symbols-light, mdi).
     * - When [rawQuery] is non-blank: runs English, Persian, mixed, and partial-match search via Iconify API.
     * - Caches successful pages and pre-fetches SVG vectors for visible grid rendering.
     */
    suspend fun browseIcons(
        rawQuery: String,
        offset: Int = 0,
        pageSize: Int = DEFAULT_BROWSE_PAGE_SIZE
    ): IconBrowseResult = coroutineScope {
        val trimmed = rawQuery.trim()
        val safeOffset = offset.coerceAtLeast(0)
        val safePageSize = pageSize.coerceIn(12, 100)
        val cacheKey = "${trimmed.lowercase()}|$safeOffset|$safePageSize"

        browsePageCache[cacheKey]?.let { cached ->
            // Ensure cached items still have their vectors cached in case disk/memory was evicted
            prefetchVectorsByIds(cached.items.map { it.fullId })
            return@coroutineScope cached.copy(fromCache = true)
        }

        val result = if (trimmed.isEmpty()) {
            browseAllCatalog(offset = safeOffset, pageSize = safePageSize)
        } else {
            searchCatalog(query = trimmed, offset = safeOffset, pageSize = safePageSize)
        }

        if (!result.isError) {
            browsePageCache[cacheKey] = result
        }
        result
    }

    private suspend fun browseAllCatalog(offset: Int, pageSize: Int): IconBrowseResult {
        val prefixes = IconifyApiClient.BROWSE_PREFIXES
        val targetEnd = offset + pageSize
        val accumulated = LinkedHashSet<String>()
        var lastError: Throwable? = null
        var anyCollectionFetchedOrCached = false
        var exhaustedAllPrefixes = true

        for (prefix in prefixes) {
            val existing = collectionCache[prefix]
            val list = if (existing != null) {
                anyCollectionFetchedOrCached = true
                existing
            } else {
                val res = remoteDataSource.fetchCollectionIcons(prefix)
                res.onFailure { lastError = it }
                val fetched = res.getOrNull()
                if (fetched != null) {
                    anyCollectionFetchedOrCached = true
                    if (fetched.isNotEmpty()) {
                        collectionCache[prefix] = fetched
                    }
                    fetched
                } else {
                    exhaustedAllPrefixes = false
                    break
                }
            }
            accumulated.addAll(list)
            if (accumulated.size > targetEnd) {
                exhaustedAllPrefixes = false
                break
            }
        }

        val err = lastError
        if (err != null && accumulated.size <= offset) {
            return IconBrowseResult(
                query = "",
                offset = offset,
                items = emptyList(),
                totalEstimated = accumulated.size,
                hasMore = false,
                nextOffset = null,
                fromCache = false,
                errorMessage = err.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "Couldn't load icons online. Please check your connection."
            )
        }

        // If the remote source doesn't implement /collection (e.g., minimal test fake) and returned empty,
        // gracefully fall back to /search pagination.
        if (accumulated.isEmpty() && anyCollectionFetchedOrCached) {
            val fallbackSearch = remoteDataSource.searchPage(
                keyword = "icon",
                limit = pageSize,
                start = offset
            )
            return fallbackSearch.fold(
                onSuccess = { page ->
                    val items = page.icons.mapNotNull(::toBrowseItem)
                    prefetchVectorsByIds(items.map { it.fullId })
                    val hasMore = page.icons.size >= pageSize && page.icons.isNotEmpty()
                    IconBrowseResult(
                        query = "",
                        offset = offset,
                        items = items,
                        totalEstimated = maxOf(page.total, offset + items.size),
                        hasMore = hasMore,
                        nextOffset = if (hasMore) offset + page.icons.size else null,
                        fromCache = false
                    )
                },
                onFailure = { err ->
                    IconBrowseResult(
                        query = "",
                        offset = offset,
                        items = emptyList(),
                        totalEstimated = 0,
                        hasMore = false,
                        nextOffset = null,
                        fromCache = false,
                        errorMessage = err.localizedMessage?.takeIf { it.isNotBlank() }
                            ?: "Couldn't load icons online. Please check your connection."
                    )
                }
            )
        }

        val allList = accumulated.toList()
        val sliceIds = if (offset >= allList.size) emptyList() else allList.drop(offset).take(pageSize)
        val items = sliceIds.mapNotNull(::toBrowseItem)
        prefetchVectorsByIds(items.map { it.fullId })

        val nextOffset = offset + items.size
        val hasMore = nextOffset < allList.size || !exhaustedAllPrefixes
        return IconBrowseResult(
            query = "",
            offset = offset,
            items = items,
            totalEstimated = allList.size,
            hasMore = hasMore && items.isNotEmpty(),
            nextOffset = if (hasMore && items.isNotEmpty()) nextOffset else null,
            fromCache = false
        )
    }

    private suspend fun searchCatalog(query: String, offset: Int, pageSize: Int): IconBrowseResult = coroutineScope {
        val expansion = groupResolver.resolve(query)
        val orderedKeywords = buildBrowseSearchKeywords(query, expansion)
        if (orderedKeywords.isEmpty()) {
            return@coroutineScope IconBrowseResult(
                query = query,
                offset = offset,
                items = emptyList(),
                totalEstimated = 0,
                hasMore = false,
                nextOffset = null,
                fromCache = false
            )
        }

        val primaryKeyword = orderedKeywords.first()
        if (offset == 0) {
            val queriesToRun = orderedKeywords.take(4)
            val results = queriesToRun.mapIndexed { idx, kw ->
                async {
                    val limit = if (idx == 0) pageSize else 24
                    kw to remoteDataSource.searchPage(keyword = kw, limit = limit, start = 0)
                }
            }.awaitAll()

            val successes = results.mapNotNull { (kw, res) -> res.getOrNull()?.let { kw to it } }
            if (successes.isEmpty()) {
                val err = results.firstNotNullOfOrNull { it.second.exceptionOrNull() }
                return@coroutineScope IconBrowseResult(
                    query = query,
                    offset = 0,
                    items = emptyList(),
                    totalEstimated = 0,
                    hasMore = false,
                    nextOffset = null,
                    fromCache = false,
                    errorMessage = err?.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: "Search failed. Please check your internet connection."
                )
            }

            val dedupedIds = LinkedHashSet<String>()
            var primaryPage: IconSearchPage? = null
            successes.forEach { (kw, page) ->
                if (kw == primaryKeyword) primaryPage = page
                page.icons.forEach { dedupedIds.add(it) }
            }

            // Boost with any partial substring matches from already-loaded online collection indexes
            if (expansion.normalizedEnglishQuery.length >= 2) {
                val tokens = expansion.normalizedEnglishQuery.split(' ').filter { it.length >= 2 }
                collectionCache.values.forEach { cachedList ->
                    var added = 0
                    for (fullId in cachedList) {
                        if (added >= 24) break
                        val iconName = fullId.substringAfter(':')
                        if (tokens.any { tok -> iconName.contains(tok, ignoreCase = true) }) {
                            if (dedupedIds.add(fullId)) added++
                        }
                    }
                }
            }

            val items = dedupedIds.mapNotNull(::toBrowseItem)
            prefetchVectorsByIds(items.map { it.fullId })

            val pPage = primaryPage
            val canPaginatePrimary = pPage != null && pPage.icons.size >= pageSize
            val totalEst = maxOf(items.size, pPage?.total ?: 0)
            return@coroutineScope IconBrowseResult(
                query = query,
                offset = 0,
                items = items,
                totalEstimated = totalEst,
                hasMore = canPaginatePrimary,
                nextOffset = if (canPaginatePrimary) pPage.icons.size else null,
                fromCache = false
            )
        } else {
            val pageRes = remoteDataSource.searchPage(
                keyword = primaryKeyword,
                limit = pageSize,
                start = offset
            )
            return@coroutineScope pageRes.fold(
                onSuccess = { page ->
                    val items = page.icons.distinct().mapNotNull(::toBrowseItem)
                    prefetchVectorsByIds(items.map { it.fullId })
                    val hasMore = page.icons.size >= pageSize && page.icons.isNotEmpty()
                    IconBrowseResult(
                        query = query,
                        offset = offset,
                        items = items,
                        totalEstimated = maxOf(page.total, offset + items.size),
                        hasMore = hasMore,
                        nextOffset = if (hasMore) offset + page.icons.size else null,
                        fromCache = false
                    )
                },
                onFailure = { err ->
                    IconBrowseResult(
                        query = query,
                        offset = offset,
                        items = emptyList(),
                        totalEstimated = offset,
                        hasMore = false,
                        nextOffset = null,
                        fromCache = false,
                        errorMessage = err.localizedMessage?.takeIf { it.isNotBlank() }
                            ?: "Couldn't load more icons."
                    )
                }
            )
        }
    }

    private fun buildBrowseSearchKeywords(
        rawQuery: String,
        expansion: SemanticExpansionResult
    ): List<String> {
        val result = LinkedHashSet<String>()
        if (expansion.detectedLanguage != DetectedLanguage.PERSIAN) {
            val eng = expansion.normalizedEnglishQuery
            if (eng.isNotBlank()) {
                result.add(eng)
                eng.split(' ').filter { it.length >= 2 }.forEach { result.add(it) }
            } else {
                val ascii = rawQuery.lowercase().replace(Regex("[^a-z0-9\\s-]"), " ").trim()
                if (ascii.isNotEmpty()) result.add(ascii)
            }
        }
        expansion.searchKeywords.forEach { if (it.isNotBlank()) result.add(it) }
        expansion.conceptTerms.forEach { term ->
            term.iconifyQueries.forEach { q ->
                if (q.isNotBlank()) result.add(q)
            }
        }
        return result.toList()
    }

    suspend fun ensureVectorCached(fullIconId: String, pin: Boolean = false) {
        val cleanId = fullIconId.removePrefix("iconify:")
        if (pin) IconVectorCache.pin(cleanId)
        if (IconVectorCache.contains(cleanId)) return
        val parts = cleanId.split(':')
        if (parts.size != 2) return
        val vectors = remoteDataSource.fetchVectors(parts[0], listOf(parts[1]))
        vectors.forEach { (id, rec) ->
            IconVectorCache.putRaw(id, rec.width, rec.height, rec.body, pin = pin)
        }
    }

    suspend fun hydrateMissingVectors(fullIconIds: Collection<String>, pin: Boolean = true) {
        if (fullIconIds.isEmpty()) return
        val cleaned = fullIconIds
            .map { it.removePrefix("iconify:").trim() }
            .filter { it.contains(':') && !it.contains(' ') }
            .distinct()
        if (cleaned.isEmpty()) return
        if (pin) cleaned.forEach { IconVectorCache.pin(it) }
        val missing = cleaned.filter { !IconVectorCache.contains(it) }
        if (missing.isEmpty()) return
        missing.groupBy { it.substringBefore(':') }.forEach { (prefix, ids) ->
            val names = ids.map { it.substringAfter(':') }.distinct()
            names.chunked(VECTOR_BATCH_SIZE).forEach { chunk ->
                val vectors = remoteDataSource.fetchVectors(prefix, chunk)
                vectors.forEach { (id, rec) ->
                    IconVectorCache.putRaw(id, rec.width, rec.height, rec.body, pin = pin)
                }
            }
        }
    }

    private suspend fun prefetchVectorsByIds(fullIds: List<String>) = coroutineScope {
        val missingByPrefix = fullIds
            .map { it.removePrefix("iconify:") }
            .distinct()
            .filter { !IconVectorCache.contains(it) }
            .mapNotNull { full ->
                val p = full.split(':')
                if (p.size == 2) p[0] to p[1] else null
            }
            .groupBy({ it.first }, { it.second })

        missingByPrefix.flatMap { (prefix, names) ->
            names.distinct().chunked(VECTOR_BATCH_SIZE).map { chunk ->
                async {
                    val vectors = remoteDataSource.fetchVectors(prefix, chunk)
                    vectors.forEach { (id, rec) ->
                        IconVectorCache.putRaw(id, rec.width, rec.height, rec.body)
                    }
                }
            }
        }.awaitAll()
    }

    private fun toBrowseItem(fullId: String): BrowseIconItem? {
        val clean = fullId.removePrefix("iconify:")
        val idx = clean.indexOf(':')
        if (idx <= 0 || idx >= clean.lastIndex) return null
        val prefix = clean.substring(0, idx)
        val name = clean.substring(idx + 1)
        return BrowseIconItem(
            fullId = clean,
            prefix = prefix,
            name = name,
            displayLabel = formatBrowseLabel(name)
        )
    }

    private fun formatBrowseLabel(name: String): String {
        return name.split('-', '_')
            .filter { it.isNotBlank() }
            .joinToString(" ") { part ->
                part.replaceFirstChar { ch -> ch.uppercaseChar() }
            }
            .ifBlank { name }
    }

    private fun collectCuratedCandidates(expansion: SemanticExpansionResult): List<CandidateIcon> {
        val candidates = mutableListOf<CandidateIcon>()
        val matchedRoots = expansion.conceptTerms.map { it.conceptRoot }.toSet()

        for (entry in dictionary) {
            val relevantSpecs = entry.candidateConcepts.filter { spec ->
                spec.conceptRoot in matchedRoots
            }
            relevantSpecs.forEach { spec ->
                val parts = spec.fallbackIconId.split(':')
                if (parts.size == 2) {
                    candidates += CandidateIcon(
                        fullId = spec.fallbackIconId,
                        prefix = parts[0],
                        name = parts[1],
                        querySource = spec.searchTerms.first(),
                        conceptHintRoot = spec.conceptRoot,
                        conceptHintLabel = spec.displayLabel,
                        isDirectMatch = expansion.conceptTerms.any {
                            it.conceptRoot == spec.conceptRoot && !it.fromEnglishSynonym
                        },
                        isOfflineFallback = true
                    )
                }
            }
        }
        return candidates
    }

    private fun findConceptSpecForKeyword(
        keyword: String,
        expansion: SemanticExpansionResult
    ): CandidateConceptSpec? {
        val term = expansion.conceptTerms.firstOrNull { keyword in it.iconifyQueries } ?: return null
        return dictionary
            .flatMap { it.candidateConcepts }
            .firstOrNull { it.conceptRoot == term.conceptRoot }
    }

    companion object {
        const val DEFAULT_BROWSE_PAGE_SIZE = 48
        private const val VECTOR_BATCH_SIZE = 30
    }
}
