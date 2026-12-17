package com.example.icons

/**
 * Ranks deduplicated concept groups by semantic relevance, language match signals,
 * visual clarity, and Sketchbook icon style consistency.
 * Guarantees at most [MAX_RECOMMENDATIONS] (6) distinct concepts and never pads with duplicates.
 */
object IconRankingEngine {

    const val MAX_RECOMMENDATIONS = 6

    private val noisyModifiers = listOf(
        "-off", "-slash", "-remove", "-minus", "-plus", "-x", "-alert",
        "-question", "-ban", "-lock", "-broken", "-cog", "-settings"
    )

    fun rank(
        groups: List<IconConceptGroup>,
        expansion: SemanticExpansionResult,
        maxResults: Int = MAX_RECOMMENDATIONS
    ): List<IconRecommendation> {
        if (groups.isEmpty()) return emptyList()

        val conceptByRoot = expansion.conceptTerms.associateBy {
            IconDeduplicator.canonicalizeConceptToken(it.conceptRoot)
        }
        val conceptByKeyword = mutableMapOf<String, ConceptTerm>()
        expansion.conceptTerms.forEach { term ->
            term.iconifyQueries.forEach { q ->
                val canon = IconDeduplicator.canonicalizeConceptToken(q)
                if (!conceptByKeyword.containsKey(canon)) conceptByKeyword[canon] = term
            }
        }
        val rawTokens = expansion.normalizedEnglishQuery.split(' ').filter { it.length >= 2 }

        val scored = groups.map { group ->
            val rep = group.representative
            val root = group.semanticRoot
            val matchedTerm = conceptByRoot[root] ?: conceptByKeyword[root]

            var score = 0.0
            val reasons = mutableListOf<String>()

            // 1. Semantic concept weight (Persian match / English synonym / Semantic group)
            if (matchedTerm != null) {
                score += matchedTerm.weight * 60.0
                if (matchedTerm.fromPersianMatch) {
                    score += 18.0
                    reasons += "Persian semantic match"
                }
                if (matchedTerm.fromEnglishSynonym) {
                    score += 14.0
                    reasons += "English synonym"
                }
                if (matchedTerm.fromSemanticGroup) {
                    score += 10.0
                }
            }

            // 2. Direct keyword relevance
            val nameLower = rep.name.lowercase()
            if (rawTokens.any { it == root || it == nameLower }) {
                score += 42.0
                reasons += "Direct match"
            } else if (rawTokens.any { nameLower.contains(it) || root.contains(it) }) {
                score += 24.0
            } else if (rep.isDirectMatch) {
                score += 16.0
            }

            // 3. Style consistency (prioritize Lucide -> Tabler -> Material Symbols Light -> MDI)
            val collectionScore = when (rep.prefix.lowercase()) {
                "lucide" -> 20.0
                "tabler" -> 15.0
                "material-symbols-light" -> 9.0
                "mdi" -> 6.0
                else -> 2.0
            }
            score += collectionScore

            // 4. Visual clarity & noise penalty
            if (nameLower.count { it == '-' } <= 1) {
                score += 6.0
            }
            if (noisyModifiers.any { nameLower.contains(it) }) {
                score -= 35.0
            }
            if (group.variants.size > 1) {
                // Slight confidence boost when multiple collections agree on this concept,
                // while emitting ONLY ONE icon for the entire group.
                score += minOf(group.variants.size, 4) * 1.5
            }

            val fallbackKey = inferBuiltinBlockIconKey(root, expansion.matchedGroups)
            val reasonText = reasons.firstOrNull()
                ?: expansion.matchedGroups.firstOrNull()
                ?: rep.prefix

            IconRecommendation(
                fullId = rep.fullId,
                prefix = rep.prefix,
                name = rep.name,
                conceptRoot = root,
                conceptLabel = matchedTerm?.displayLabel ?: group.displayName,
                blockIconKey = fallbackKey,
                score = score,
                matchReason = reasonText,
                isOfflineFallback = rep.isOfflineFallback
            )
        }

        // Filter out very weak irrelevant entries when meaningful concepts exist
        val positive = scored
            .filter { it.score > 15.0 }
            .sortedByDescending { it.score }

        val finalList = (if (positive.isNotEmpty()) positive else scored.sortedByDescending { it.score })
            .distinctBy { it.conceptRoot }
            .take(maxResults)

        return finalList
    }

    private fun inferBuiltinBlockIconKey(root: String, groups: List<String>): String {
        val r = root.lowercase()
        val g = groups.joinToString(" ").lowercase()
        return when {
            r in setOf("book", "open-book", "education", "notebook", "library", "pencil") -> "book"
            r in setOf("dumbbell", "running", "heart-pulse", "sneakers", "fitness", "weightlifting", "footprints") -> "dumbbell"
            r in setOf("coffee", "mug", "cup", "cafe", "hot-beverage", "droplet") -> "coffee"
            r in setOf("code", "laptop", "terminal", "bug", "database", "keyboard", "briefcase", "calendar") -> "code"
            r in setOf("bed", "moon", "alarm-clock", "home", "sofa", "lamp", "cleaning", "family") -> "sleep"
            r in setOf("utensils", "chef-hat", "apple", "salad") -> "utensils"
            r in setOf("music", "headphones", "guitar", "mic", "radio") -> "music"
            r in setOf("gamepad", "trophy", "tv") -> "gamepad"
            g.contains("fitness") || g.contains("running") -> "dumbbell"
            g.contains("reading") || g.contains("education") -> "book"
            g.contains("coffee") || g.contains("beverage") -> "coffee"
            g.contains("programming") || g.contains("work") -> "code"
            g.contains("sleep") || g.contains("home") -> "sleep"
            g.contains("food") -> "utensils"
            g.contains("music") -> "music"
            g.contains("gaming") -> "gamepad"
            else -> "book"
        }
    }
}
