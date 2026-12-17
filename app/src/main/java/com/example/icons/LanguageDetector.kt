package com.example.icons

/**
 * Automatically detects whether user activity text contains Persian/Arabic script,
 * Latin English text, or mixed-language input, and isolates each script segment.
 */
object LanguageDetector {

    fun isPersianOrArabicChar(ch: Char): Boolean {
        val code = ch.code
        return (code in 0x0600..0x06FF) ||
            (code in 0x0750..0x077F) ||
            (code in 0x08A0..0x08FF) ||
            (code in 0xFB50..0xFDFF) ||
            (code in 0xFE70..0xFEFF)
    }

    fun isEnglishLatinChar(ch: Char): Boolean =
        ch in 'a'..'z' || ch in 'A'..'Z'

    fun detectLanguage(input: String): DetectedLanguage {
        var hasPersian = false
        var hasEnglish = false
        for (ch in input) {
            if (isPersianOrArabicChar(ch)) {
                hasPersian = true
            } else if (isEnglishLatinChar(ch)) {
                hasEnglish = true
            }
            if (hasPersian && hasEnglish) return DetectedLanguage.MIXED
        }
        return when {
            hasPersian -> DetectedLanguage.PERSIAN
            else -> DetectedLanguage.ENGLISH
        }
    }

    fun analyze(input: String): LanguageAnalysis {
        val detected = detectLanguage(input)
        val persianSb = StringBuilder()
        val englishSb = StringBuilder()

        for (ch in input) {
            when {
                isPersianOrArabicChar(ch) || ch == '\u200C' -> {
                    persianSb.append(ch)
                    englishSb.append(' ')
                }
                isEnglishLatinChar(ch) -> {
                    englishSb.append(ch)
                    persianSb.append(' ')
                }
                ch.isDigit() || ch.isWhitespace() || ch == '-' || ch == '_' -> {
                    persianSb.append(ch)
                    englishSb.append(ch)
                }
                else -> {
                    persianSb.append(' ')
                    englishSb.append(' ')
                }
            }
        }

        val persianClean = persianSb.toString().replace(Regex("\\s+"), " ").trim()
        val englishClean = englishSb.toString().replace(Regex("\\s+"), " ").trim()

        return LanguageAnalysis(
            originalQuery = input,
            detectedLanguage = detected,
            persianSegment = persianClean,
            englishSegment = englishClean
        )
    }
}
