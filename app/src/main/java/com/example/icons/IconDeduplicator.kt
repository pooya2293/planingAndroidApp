package com.example.icons

/**
 * Strips visual style/variant suffixes and merges semantically identical icons
 * so multiple variations of the same concept (e.g., home, home-outline, home-filled, home-2)
 * collapse into a SINGLE representative icon.
 */
object IconDeduplicator {

    private val styleSuffixes = listOf(
        "outline", "outlined", "filled", "fill", "solid", "regular",
        "rounded", "round", "sharp", "light", "thin", "bold",
        "duotone", "twotone", "two-tone", "alt", "line", "stroke",
        "linear", "variant", "square", "circle", "box"
    )

    private val variantNumberRegex = Regex("-v?\\d+$")
    private val trailingDigitsRegex = Regex("(\\D)\\d+$")

    /**
     * Preferred collection order matching Sketchbook's clean uniform stroke aesthetic.
     */
    fun collectionPriority(prefix: String): Int = when (prefix.lowercase()) {
        "lucide" -> 4
        "tabler" -> 3
        "material-symbols-light" -> 2
        "mdi" -> 1
        else -> 0
    }

    /**
     * Extracts the canonical semantic root for an icon so visual variations collapse together,
     * while genuinely distinct concepts (e.g., `book` vs `book-open`) remain distinct.
     */
    fun extractSemanticRoot(icon: CandidateIcon): String {
        val raw = icon.name.lowercase().trim()
        var stripped = raw
        var changed: Boolean
        do {
            changed = false
            val noNum = stripped.replace(variantNumberRegex, "")
            if (noNum != stripped) {
                stripped = noNum
                changed = true
            }
            for (suffix in styleSuffixes) {
                val dashSuffix = "-$suffix"
                if (stripped.endsWith(dashSuffix) && stripped.length > dashSuffix.length + 1) {
                    stripped = stripped.removeSuffix(dashSuffix)
                    changed = true
                    break
                }
            }
            val noTrailingDigit = stripped.replace(trailingDigitsRegex, "$1")
            if (noTrailingDigit != stripped && noTrailingDigit.length >= 3) {
                stripped = noTrailingDigit
                changed = true
            }
        } while (changed)

        val canonicalByName = canonicalizeConceptToken(stripped)
        val hintRoot = icon.conceptHintRoot?.let(::canonicalizeConceptToken)

        // When candidate came from a semantic concept spec (e.g. `graduation-cap` for `education`,
        // `users` for `family`, `shoe` for `sneakers`), unify synonyms under the concept root.
        if (hintRoot != null && (canonicalByName == hintRoot || areEquivalentConcepts(canonicalByName, hintRoot))) {
            return hintRoot
        }
        return canonicalByName
    }

    fun canonicalizeConceptToken(token: String): String {
        val t = token.lowercase().trim().replace('_', '-')
        return when (t) {
            "house", "home-heart", "home-analytics", "home-cog", "cottage" -> "home"
            "book-open", "open-book", "book-open-page", "book-open-text", "book-open-check" -> "open-book"
            "graduation-cap", "school", "academic-cap", "education", "mortarboard" -> "education"
            "notebook-pen", "notebook-text", "notebook-tabs", "notepad", "journal" -> "notebook"
            "library", "library-big", "bookshelf", "book-shelf", "books" -> "library"
            "pencil", "pen-line", "pencil-line", "pencil-ruler", "edit" -> "pencil"
            "dumbbell", "weights" -> "dumbbell"
            "run", "running", "runner", "run-fast", "sprint" -> "running"
            "heart-pulse", "pulse", "heartbeat", "heart-rate", "heart-monitor" -> "heart-pulse"
            "shoe", "shoe-sneaker", "sneakers", "sneaker", "shoe-prints" -> "sneakers"
            "activity", "fitness", "exercise", "gym", "heart-handshake" -> "fitness"
            "barbell", "weight-lifter", "weightlifting", "weight" -> "weightlifting"
            "couch", "armchair", "sofa" -> "sofa"
            "bed", "bed-double", "bed-single", "bedroom" -> "bed"
            "lamp", "lamp-desk", "lamp-floor", "lightbulb", "light" -> "lamp"
            "broom", "spray-can", "cleaning", "vacuum", "sparkles" -> "cleaning"
            "family", "users", "users-round", "home-group" -> "family"
            "coffee", "coffee-cup", "espresso" -> "coffee"
            "mug", "coffee-mug", "beer" -> "mug"
            "cup", "cup-soda", "glass-cup", "wine" -> "cup"
            "cafe", "store", "storefront", "coffee-shop" -> "cafe"
            "hot-beverage", "tea", "teapot", "cup-hot", "mug-hot", "cup-saucer" -> "hot-beverage"
            "code", "code-xml", "code-blocks", "file-code", "brackets" -> "code"
            "laptop", "laptop-minimal", "computer", "monitor" -> "laptop"
            "terminal", "terminal-square", "console", "command" -> "terminal"
            "bug", "bug-off", "debug" -> "bug"
            "database", "server", "hard-drive" -> "database"
            "keyboard", "keypad" -> "keyboard"
            "footprints", "footsteps" -> "footprints"
            "gamepad", "joystick", "controller" -> "gamepad"
            else -> t
        }
    }

    private fun areEquivalentConcepts(a: String, b: String): Boolean {
        if (a == b) return true
        val equivalenceGroups = listOf(
            setOf("home", "house"),
            setOf("sofa", "couch"),
            setOf("cleaning", "broom", "sparkles"),
            setOf("family", "users"),
            setOf("education", "graduation-cap", "school"),
            setOf("running", "run"),
            setOf("sneakers", "shoe", "shoe-sneaker"),
            setOf("fitness", "activity"),
            setOf("weightlifting", "barbell", "weight-lifter"),
            setOf("coffee", "coffee-cup"),
            setOf("mug", "coffee-mug"),
            setOf("cup", "cup-soda"),
            setOf("cafe", "store", "storefront"),
            setOf("hot-beverage", "tea", "cup-hot", "flame"),
            setOf("pencil", "pen-line")
        )
        return equivalenceGroups.any { a in it && b in it }
    }

    /**
     * Groups candidate icons by semantic concept and selects ONLY ONE representative per group.
     */
    fun deduplicate(candidates: List<CandidateIcon>): List<IconConceptGroup> {
        if (candidates.isEmpty()) return emptyList()

        val grouped = linkedMapOf<String, MutableList<CandidateIcon>>()
        for (candidate in candidates) {
            val root = extractSemanticRoot(candidate)
            grouped.getOrPut(root) { mutableListOf() }.add(candidate)
        }

        return grouped.map { (root, variants) ->
            val sortedVariants = variants.sortedByDescending { variantQualityScore(it, root) }
            val best = sortedVariants.first()
            val label = best.conceptHintLabel
                ?: formatConceptLabel(root)
            IconConceptGroup(
                semanticRoot = root,
                displayName = label,
                representative = best,
                variants = sortedVariants
            )
        }
    }

    private fun variantQualityScore(icon: CandidateIcon, root: String): Int {
        var score = collectionPriority(icon.prefix) * 100
        val lowerName = icon.name.lowercase()
        if (lowerName == root) score += 45
        if (!icon.isOfflineFallback) score += 25
        if (icon.isDirectMatch) score += 20
        // Penalize explicit outline/filled/sharp suffixes if a clean canonical icon exists
        for (suffix in styleSuffixes) {
            if (lowerName.contains("-$suffix")) score -= 18
        }
        if (lowerName.contains("-off") || lowerName.contains("-slash") || lowerName.contains("-alert")) {
            score -= 60
        }
        if (variantNumberRegex.containsMatchIn(lowerName)) score -= 12
        return score
    }

    fun formatConceptLabel(root: String): String =
        root.split('-', '_')
            .filter { it.isNotBlank() }
            .joinToString(" ") { part -> part.replaceFirstChar { it.uppercase() } }
}
