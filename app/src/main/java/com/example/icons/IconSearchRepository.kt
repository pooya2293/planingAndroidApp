package com.example.icons

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.util.concurrent.ConcurrentHashMap

/**
 * Coordinates language detection, semantic dictionary lookup, remote Iconify API search,
 * offline semantic fallback, concept deduplication, ranking (max 6), and vector pre-caching.
 */
class IconSearchRepository(
    private val groupResolver: SemanticGroupResolver = SemanticGroupResolver(),
    private val dictionary: List<SemanticConceptEntry> = SemanticDictionary.entries,
    private val remoteDataSource: IconRemoteDataSource = IconifyApiClient()
) {
    private val searchCache = ConcurrentHashMap<String, CachedSearchEntry>()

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
            prefetchMissingVectors(ranked)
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

    suspend fun ensureVectorCached(fullIconId: String) {
        val cleanId = fullIconId.removePrefix("iconify:")
        if (IconVectorCache.contains(cleanId)) return
        val parts = cleanId.split(':')
        if (parts.size != 2) return
        val vectors = remoteDataSource.fetchVectors(parts[0], listOf(parts[1]))
        vectors.forEach { (id, rec) ->
            IconVectorCache.putRaw(id, rec.width, rec.height, rec.body)
        }
    }

    private suspend fun prefetchMissingVectors(recommendations: List<IconRecommendation>) = coroutineScope {
        val missingByPrefix = recommendations
            .map { it.fullId }
            .filter { !IconVectorCache.contains(it) }
            .mapNotNull { full ->
                val p = full.split(':')
                if (p.size == 2) p[0] to p[1] else null
            }
            .groupBy({ it.first }, { it.second })

        missingByPrefix.map { (prefix, names) ->
            async {
                val vectors = remoteDataSource.fetchVectors(prefix, names.distinct())
                vectors.forEach { (id, rec) ->
                    IconVectorCache.putRaw(id, rec.width, rec.height, rec.body)
                }
            }
        }.awaitAll()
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
}
