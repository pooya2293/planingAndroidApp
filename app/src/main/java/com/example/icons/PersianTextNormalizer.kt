package com.example.icons

/**
 * Normalizes Persian and Arabic character variations (ي->ی, ك->ک, ة->ه, ZWNJ, diacritics, tatweel)
 * so dictionary lookup matches reliably regardless of keyboard layout or spelling variant.
 */
object PersianTextNormalizer {

    private val diacriticsRegex = Regex("[\\u064B-\\u065F\\u0670\\u06D6-\\u06ED\\u0640]")
    private val whitespaceRegex = Regex("\\s+")

    fun normalize(raw: String): String {
        if (raw.isBlank()) return ""
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            val mapped = when (ch) {
                '\u064A', '\u0649', '\u06D2', '\u06CD' -> 'ی' // Arabic Yeh / Alef Maksura -> Persian Yeh
                '\u0643', '\u06AA' -> 'ک' // Arabic Kaf -> Persian Kaf
                '\u0629' -> 'ه' // Teh Marbuta -> Heh
                '\u0622', '\u0623', '\u0625', '\u0671' -> 'ا' // Alef variants -> plain Alef
                '\u0624' -> 'و' // Waw with Hamza -> Waw
                '\u200C', '\u200D', '\u200E', '\u200F' -> ' ' // ZWNJ / joiners -> space
                in '\u06F0'..'\u06F9' -> ('0'.code + (ch.code - 0x06F0)).toChar()
                in '\u0660'..'\u0669' -> ('0'.code + (ch.code - 0x0660)).toChar()
                else -> ch
            }
            sb.append(mapped)
        }
        return sb.toString()
            .replace(diacriticsRegex, "")
            .replace(Regex("[^\\p{L}\\p{Nd}\\s]"), " ")
            .replace(whitespaceRegex, " ")
            .trim()
            .lowercase()
    }

    /**
     * Generates space-separated tokens plus bigram/joined variants (e.g. "برنامه نویسی" & "برنامهنویسی")
     * to handle Persian compound words with or without ZWNJ/spaces.
     */
    fun tokenizeWithCompounds(normalized: String): List<String> {
        if (normalized.isBlank()) return emptyList()
        val tokens = normalized.split(' ').filter { it.isNotBlank() }
        val result = linkedSetOf<String>()
        result.add(normalized)
        result.add(tokens.joinToString(""))
        tokens.forEach { token ->
            result.add(token)
            stripCommonSuffixes(token).forEach { result.add(it) }
        }
        for (i in 0 until tokens.size - 1) {
            result.add("${tokens[i]} ${tokens[i + 1]}")
            result.add("${tokens[i]}${tokens[i + 1]}")
        }
        return result.toList()
    }

    private fun stripCommonSuffixes(token: String): List<String> {
        val variants = mutableListOf<String>()
        if (token.length > 4) {
            if (token.endsWith("های")) variants += token.removeSuffix("های")
            if (token.endsWith("ها")) variants += token.removeSuffix("ها")
            if (token.endsWith("کردن")) variants += token.removeSuffix("کردن")
            if (token.endsWith("خوردن")) variants += token.removeSuffix("خوردن")
            if (token.endsWith("رفتن")) variants += token.removeSuffix("رفتن")
        }
        return variants.filter { it.length >= 2 }
    }
}
