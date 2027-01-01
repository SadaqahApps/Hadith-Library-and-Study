package com.sadaqahapps.hadithlibrary.data.importexport

/**
 * Converts raw Sunnah.com HTML body fragments into clean plain text strictly for
 * display and FTS indexing. Callers MUST preserve the untouched raw HTML string
 * in rawArabicBody / rawEnglishBody.
 */
object HtmlDisplaySanitizer {
    private val BREAK_TAG_REGEX = Regex("(?i)<\\s*(br\\s*/?|/p|/div|/li|/tr|h[1-6])\\s*>")
    private val OPEN_BLOCK_TAG_REGEX = Regex("(?i)<\\s*(p|div|li|tr)(\\s[^>]*)?>")
    private val ANY_TAG_REGEX = Regex("<[^>]+>")
    private val NUMERIC_ENTITY_REGEX = Regex("&#(x?[0-9A-Fa-f]+);")
    private val HORIZONTAL_WHITESPACE_REGEX = Regex("[ \\t\\f\\r]+")
    private val MULTI_NEWLINE_REGEX = Regex("\\n{3,}")

    fun toPlainText(rawHtml: String?): String? {
        if (rawHtml.isNullOrBlank()) return null

        var text = rawHtml
            .replace(BREAK_TAG_REGEX, "\n")
            .replace(OPEN_BLOCK_TAG_REGEX, "")
            .replace(ANY_TAG_REGEX, "")

        text = decodeHtmlEntities(text)

        text = text
            .lines()
            .joinToString("\n") { line ->
                line.replace(HORIZONTAL_WHITESPACE_REGEX, " ").trim()
            }
            .replace(MULTI_NEWLINE_REGEX, "\n\n")
            .trim()

        return text.ifEmpty { null }
    }

    private fun decodeHtmlEntities(input: String): String {
        val withNamed = input
            .replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&rsquo;", "’")
            .replace("&lsquo;", "‘")
            .replace("&rdquo;", "”")
            .replace("&ldquo;", "“")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace("&hellip;", "…")
            .replace("&amp;", "&")

        return NUMERIC_ENTITY_REGEX.replace(withNamed) { match ->
            val raw = match.groupValues[1]
            val codePoint = if (raw.startsWith("x", ignoreCase = true)) {
                raw.substring(1).toIntOrNull(16)
            } else {
                raw.toIntOrNull(10)
            }
            if (codePoint != null && Character.isValidCodePoint(codePoint)) {
                String(Character.toChars(codePoint))
            } else {
                match.value
            }
        }
    }
}
