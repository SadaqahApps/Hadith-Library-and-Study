package com.sadaqahapps.hadithlibrary.data.search

/**
 * Normalizes Arabic text for search indexing and matching without altering
 * the authentic stored display text, and sanitizes FTS4 match queries.
 */
object ArabicTextNormalizer {
    private val harakatRegex = Regex("[\\u0610-\\u061A\\u064B-\\u065F\\u0670\\u06D6-\\u06ED]")
    private val tatweelRegex = Regex("\\u0640")
    private val nonWordTokenRegex = Regex("[^\\p{L}\\p{N}]+")

    fun stripDiacritics(input: String): String {
        return harakatRegex.replace(input, "").let { tatweelRegex.replace(it, "") }
    }

    fun normalizeForSearch(input: String): String {
        val stripped = stripDiacritics(input)
        val sb = StringBuilder(stripped.length)
        for (ch in stripped) {
            when (ch) {
                'أ', 'إ', 'آ', 'ٱ' -> sb.append('ا')
                'ى' -> sb.append('ي')
                'ة' -> sb.append('ه')
                'ؤ' -> sb.append('و')
                'ئ' -> sb.append('ي')
                else -> sb.append(ch)
            }
        }
        return sb.toString().trim()
    }

    /**
     * Produces a safe SQLite FTS4 MATCH expression from raw + normalized Arabic tokens,
     * stripping punctuation that would otherwise cause FTS syntax exceptions.
     */
    fun buildSafeFtsMatchQuery(rawQuery: String): String {
        val normalizedArabic = normalizeForSearch(rawQuery)
        val tokens = listOf(rawQuery, normalizedArabic)
            .flatMap { nonWordTokenRegex.split(it) }
            .map { it.trim() }
            .filter { it.length >= 2 }
            .distinct()
        return tokens.joinToString(" OR ") { "$it*" }
    }
}
