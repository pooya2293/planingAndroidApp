package com.example.icons

/**
 * Activated ONLY when Persian script is detected (PERSIAN or MIXED queries).
 * Maps normalized Persian words/phrases to ranked semantic dictionary concepts and English keywords.
 */
class PersianSemanticMapper(
    private val dictionary: List<SemanticConceptEntry> = SemanticDictionary.entries
) {
    fun process(normalizedPersian: String): PersianMappingOutput {
        if (normalizedPersian.isBlank()) return PersianMappingOutput(emptyList(), emptyList())
        val queryTokens = PersianTextNormalizer.tokenizeWithCompounds(normalizedPersian)

        val matchedGroups = linkedSetOf<String>()
        val collectedConcepts = mutableListOf<ConceptTerm>()

        for (entry in dictionary) {
            var bestScore = 0.0
            val compactInput = normalizedPersian.replace(" ", "")
            for (kw in entry.persianKeywords) {
                val normKw = PersianTextNormalizer.normalize(kw)
                val kwCompact = normKw.replace(" ", "")
                val kwWords = normKw.split(' ').filter { it.isNotBlank() }
                if (kwWords.size > 1) {
                    val s = when {
                        normalizedPersian == normKw || compactInput == kwCompact -> 1.0
                        normalizedPersian.contains(normKw) || compactInput.contains(kwCompact) -> 0.94
                        else -> 0.0
                    }
                    if (s > bestScore) bestScore = s
                } else {
                    for (token in queryTokens) {
                        val tokenCompact = token.replace(" ", "")
                        val score = when {
                            token == normKw || tokenCompact == kwCompact -> 1.0
                            normKw.length >= 4 && token.startsWith(normKw) -> 0.85
                            token.length >= 4 && normKw.startsWith(token) -> 0.80
                            token.length >= 3 && normKw.startsWith(token) -> 0.72
                            else -> 0.0
                        }
                        if (score > bestScore) bestScore = score
                    }
                }
            }

            if (bestScore > 0.0) {
                matchedGroups.addAll(entry.semanticGroups)
                entry.candidateConcepts.forEachIndexed { idx, spec ->
                    val positionDecay = 1.0 - (idx * 0.04)
                    val totalWeight = bestScore * spec.baseRelevance * positionDecay
                    collectedConcepts += ConceptTerm(
                        keyword = spec.searchTerms.first(),
                        conceptRoot = spec.conceptRoot,
                        displayLabel = spec.displayLabel,
                        iconifyQueries = spec.searchTerms,
                        weight = totalWeight,
                        fromPersianMatch = true,
                        fromEnglishSynonym = false,
                        fromSemanticGroup = true
                    )
                }
            }
        }

        return PersianMappingOutput(
            matchedGroups = matchedGroups.toList(),
            concepts = collectedConcepts
        )
    }
}

data class PersianMappingOutput(
    val matchedGroups: List<String>,
    val concepts: List<ConceptTerm>
)

/**
 * Direct English query analysis + English synonym expansion.
 * Does NOT translate English into Persian or invoke any Persian layer.
 */
class EnglishSynonymExpander(
    private val dictionary: List<SemanticConceptEntry> = SemanticDictionary.entries
) {
    fun process(englishSegment: String): EnglishExpansionOutput {
        val cleaned = englishSegment.lowercase()
            .replace(Regex("[^a-z0-9\\s-]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.isBlank()) return EnglishExpansionOutput("", emptyList(), emptyList())

        val tokens = buildSet {
            add(cleaned)
            val split = cleaned.split(' ').filter { it.isNotBlank() }
            split.forEach { t ->
                add(t)
                if (t.endsWith("ing") && t.length > 5) add(t.removeSuffix("ing"))
                if (t.endsWith("s") && t.length > 3) add(t.removeSuffix("s"))
            }
        }

        val matchedGroups = linkedSetOf<String>()
        val concepts = mutableListOf<ConceptTerm>()
        var anyDictionaryMatch = false

        for (entry in dictionary) {
            var bestScore = 0.0
            for (kw in entry.englishKeywords) {
                for (tok in tokens) {
                    val s = when {
                        tok == kw -> 1.0
                        kw.length >= 3 && tok.contains(kw) -> 0.86
                        tok.length >= 3 && kw.startsWith(tok) -> 0.80
                        else -> 0.0
                    }
                    if (s > bestScore) bestScore = s
                }
            }
            if (bestScore == 0.0) {
                for (syn in entry.synonyms) {
                    for (tok in tokens) {
                        val s = when {
                            tok == syn -> 0.84
                            syn.length >= 3 && syn.startsWith(tok) -> 0.72
                            else -> 0.0
                        }
                        if (s > bestScore) bestScore = s
                    }
                }
            }

            if (bestScore > 0.0) {
                anyDictionaryMatch = true
                matchedGroups.addAll(entry.semanticGroups)
                entry.candidateConcepts.forEachIndexed { idx, spec ->
                    val decay = 1.0 - (idx * 0.04)
                    val isDirectConcept = tokens.any { tok ->
                        spec.conceptRoot == tok || spec.searchTerms.any { it == tok }
                    }
                    val weight = bestScore * spec.baseRelevance * decay + if (isDirectConcept) 0.12 else 0.0
                    concepts += ConceptTerm(
                        keyword = spec.searchTerms.first(),
                        conceptRoot = spec.conceptRoot,
                        displayLabel = spec.displayLabel,
                        iconifyQueries = spec.searchTerms,
                        weight = weight,
                        fromPersianMatch = false,
                        fromEnglishSynonym = !isDirectConcept,
                        fromSemanticGroup = true
                    )
                }
            }
        }

        // Always keep direct English literal token as primary Iconify query too (for arbitrary English words!)
        val directWords = cleaned.split(' ').filter { it.length >= 2 }
        if (!anyDictionaryMatch || directWords.isNotEmpty()) {
            directWords.forEachIndexed { idx, word ->
                concepts += ConceptTerm(
                    keyword = word,
                    conceptRoot = word,
                    displayLabel = word.replaceFirstChar { it.uppercase() },
                    iconifyQueries = listOf(word),
                    weight = if (anyDictionaryMatch) 0.92 - idx * 0.05 else 1.0 - idx * 0.05,
                    fromPersianMatch = false,
                    fromEnglishSynonym = false,
                    fromSemanticGroup = false
                )
            }
        }

        return EnglishExpansionOutput(
            normalizedEnglish = cleaned,
            matchedGroups = matchedGroups.toList(),
            concepts = concepts
        )
    }
}

data class EnglishExpansionOutput(
    val normalizedEnglish: String,
    val matchedGroups: List<String>,
    val concepts: List<ConceptTerm>
)

/**
 * Coordinates automatic language detection and dispatches ONLY the needed language pipeline(s).
 * - ENGLISH -> skips Persian layer completely.
 * - PERSIAN -> executes Persian normalizer & semantic mapper only.
 * - MIXED -> runs both on their isolated script segments and merges ranked keywords.
 */
class SemanticGroupResolver(
    private val persianMapper: PersianSemanticMapper = PersianSemanticMapper(),
    private val englishExpander: EnglishSynonymExpander = EnglishSynonymExpander()
) {
    fun resolve(rawQuery: String): SemanticExpansionResult {
        val analysis = LanguageDetector.analyze(rawQuery)
        var persianExecuted = false
        var englishExecuted = false

        var normalizedPersian = ""
        var normalizedEnglish = ""
        val matchedGroups = linkedSetOf<String>()
        val mergedConcepts = linkedMapOf<String, ConceptTerm>()

        fun mergeConcept(term: ConceptTerm) {
            val existing = mergedConcepts[term.conceptRoot]
            if (existing == null || term.weight > existing.weight) {
                mergedConcepts[term.conceptRoot] = if (existing == null) term else term.copy(
                    weight = maxOf(existing.weight, term.weight) + 0.05,
                    fromPersianMatch = existing.fromPersianMatch || term.fromPersianMatch,
                    fromEnglishSynonym = existing.fromEnglishSynonym || term.fromEnglishSynonym,
                    fromSemanticGroup = existing.fromSemanticGroup || term.fromSemanticGroup,
                    iconifyQueries = (term.iconifyQueries + existing.iconifyQueries).distinct()
                )
            }
        }

        when (analysis.detectedLanguage) {
            DetectedLanguage.ENGLISH -> {
                // Skip Persian normalization & Persian semantic mapping completely
                englishExecuted = true
                val eng = englishExpander.process(analysis.englishSegment)
                normalizedEnglish = eng.normalizedEnglish
                matchedGroups.addAll(eng.matchedGroups)
                eng.concepts.forEach(::mergeConcept)
            }
            DetectedLanguage.PERSIAN -> {
                persianExecuted = true
                normalizedPersian = PersianTextNormalizer.normalize(analysis.persianSegment)
                val per = persianMapper.process(normalizedPersian)
                matchedGroups.addAll(per.matchedGroups)
                per.concepts.forEach(::mergeConcept)
            }
            DetectedLanguage.MIXED -> {
                persianExecuted = true
                englishExecuted = true
                normalizedPersian = PersianTextNormalizer.normalize(analysis.persianSegment)
                val per = persianMapper.process(normalizedPersian)
                matchedGroups.addAll(per.matchedGroups)
                per.concepts.forEach(::mergeConcept)

                val eng = englishExpander.process(analysis.englishSegment)
                normalizedEnglish = eng.normalizedEnglish
                matchedGroups.addAll(eng.matchedGroups)
                eng.concepts.forEach(::mergeConcept)
            }
        }

        val sortedConcepts = mergedConcepts.values.sortedByDescending { it.weight }
        val searchKeywords = sortedConcepts
            .mapNotNull { it.iconifyQueries.firstOrNull() }
            .distinct()
            .take(6)

        return SemanticExpansionResult(
            originalQuery = rawQuery,
            detectedLanguage = analysis.detectedLanguage,
            normalizedPersianQuery = normalizedPersian,
            normalizedEnglishQuery = normalizedEnglish,
            matchedGroups = matchedGroups.toList(),
            conceptTerms = sortedConcepts,
            searchKeywords = searchKeywords,
            persianPipelineExecuted = persianExecuted,
            englishPipelineExecuted = englishExecuted
        )
    }
}
