package com.example.icons

/**
 * Detected script/language mode for an activity title query.
 */
enum class DetectedLanguage {
    ENGLISH,
    PERSIAN,
    MIXED
}

/**
 * Breakdown of input text into detected script mode and isolated script segments.
 */
data class LanguageAnalysis(
    val originalQuery: String,
    val detectedLanguage: DetectedLanguage,
    val persianSegment: String,
    val englishSegment: String
)

/**
 * Weighted concept suggestion emitted by semantic expansion.
 */
data class ConceptTerm(
    val keyword: String,
    val conceptRoot: String,
    val displayLabel: String,
    val iconifyQueries: List<String>,
    val weight: Double,
    val fromPersianMatch: Boolean = false,
    val fromEnglishSynonym: Boolean = false,
    val fromSemanticGroup: Boolean = false
)

/**
 * Structured extensible semantic dictionary record for an activity domain/concept.
 */
data class SemanticConceptEntry(
    val id: String,
    val canonicalLabel: String,
    val persianKeywords: List<String>,
    val englishKeywords: List<String>,
    val synonyms: List<String>,
    val semanticGroups: List<String>,
    val candidateConcepts: List<CandidateConceptSpec>
)

data class CandidateConceptSpec(
    val conceptRoot: String,
    val displayLabel: String,
    val searchTerms: List<String>,
    val fallbackIconId: String,
    val fallbackBlockIconKey: String = "book",
    val baseRelevance: Double = 1.0
)

/**
 * Result of executing the appropriate language pipeline(s) for a user query.
 */
data class SemanticExpansionResult(
    val originalQuery: String,
    val detectedLanguage: DetectedLanguage,
    val normalizedPersianQuery: String,
    val normalizedEnglishQuery: String,
    val matchedGroups: List<String>,
    val conceptTerms: List<ConceptTerm>,
    val searchKeywords: List<String>,
    val persianPipelineExecuted: Boolean,
    val englishPipelineExecuted: Boolean
)

/**
 * Raw icon candidate returned from Iconify API or offline fallback catalog.
 */
data class CandidateIcon(
    val fullId: String,
    val prefix: String,
    val name: String,
    val querySource: String,
    val conceptHintRoot: String? = null,
    val conceptHintLabel: String? = null,
    val isDirectMatch: Boolean = false,
    val isOfflineFallback: Boolean = false
)

/**
 * Deduplicated semantic concept group containing visual/style variants of one concept.
 */
data class IconConceptGroup(
    val semanticRoot: String,
    val displayName: String,
    val representative: CandidateIcon,
    val variants: List<CandidateIcon>
)

/**
 * Final ranked recommendation shown inside the VS Code-style autocomplete popup.
 */
data class IconRecommendation(
    val fullId: String,
    val prefix: String,
    val name: String,
    val conceptRoot: String,
    val conceptLabel: String,
    val blockIconKey: String,
    val score: Double,
    val matchReason: String,
    val isOfflineFallback: Boolean = false
)

sealed interface IconRecommendationState {
    data object Idle : IconRecommendationState
    data class Loading(
        val query: String,
        val language: DetectedLanguage
    ) : IconRecommendationState

    data class Success(
        val query: String,
        val language: DetectedLanguage,
        val recommendations: List<IconRecommendation>,
        val isOfflineFallback: Boolean
    ) : IconRecommendationState

    data class Empty(
        val query: String,
        val language: DetectedLanguage,
        val isOffline: Boolean
    ) : IconRecommendationState
}

/**
 * Pure Kotlin SVG geometry model so Iconify icons render crisply in Jetpack Compose Canvas
 * and cache cleanly to disk without Android View dependencies.
 */
data class IconVectorData(
    val iconId: String,
    val width: Float = 24f,
    val height: Float = 24f,
    val elements: List<SvgElement>
)

sealed interface SvgElement {
    data class PathEl(
        val d: String,
        val isFill: Boolean = false,
        val strokeWidth: Float = 2f
    ) : SvgElement

    data class CircleEl(
        val cx: Float,
        val cy: Float,
        val r: Float,
        val isFill: Boolean = false,
        val strokeWidth: Float = 2f
    ) : SvgElement

    data class RectEl(
        val x: Float,
        val y: Float,
        val w: Float,
        val h: Float,
        val rx: Float = 0f,
        val ry: Float = 0f,
        val isFill: Boolean = false,
        val strokeWidth: Float = 2f
    ) : SvgElement

    data class LineEl(
        val x1: Float,
        val y1: Float,
        val x2: Float,
        val y2: Float,
        val strokeWidth: Float = 2f
    ) : SvgElement

    data class PolyEl(
        val points: List<Pair<Float, Float>>,
        val closed: Boolean,
        val isFill: Boolean = false,
        val strokeWidth: Float = 2f
    ) : SvgElement

    data class EllipseEl(
        val cx: Float,
        val cy: Float,
        val rx: Float,
        val ry: Float,
        val isFill: Boolean = false,
        val strokeWidth: Float = 2f
    ) : SvgElement
}
