package com.sadaqahapps.hadithlibrary.data.kg

import com.sadaqahapps.hadithlibrary.data.local.model.NarratorSummaryItem
import com.sadaqahapps.hadithlibrary.data.search.ArabicTextNormalizer

/**
 * Strict, pure-Kotlin identity and scholarly-attribution safeguards used across online,
 * offline SQLite, Room, and UI layers.
 *
 * Core rule: never merge, infer, or attribute narrator identities, relationships, biographies,
 * or scholarly evaluations by name similarity or sanad co-occurrence.
 */
object NarratorIdentityGuards {

    const val UNMATCHED_ID_PREFIX = "unmatched_"

    private val PLACEHOLDER_SCHOLAR_NAMES = setOf(
        "not available",
        "unknown",
        "n/a",
        "none",
        "null",
        "غير متوفر",
        "غير معروف",
        "مجهول"
    )

    private val VOL_PAGE_PATTERN = Regex("""\(\s*\d+\s*/\s*\d+\s*\)|(?:ج|ص)\s*[:.]?\s*\d+""")
    private val INFORMAL_BOOK_MENTION_HINTS = listOf(
        "قال في التقريب",
        "ذكره في الثقات",
        "ذكره في الضعفاء",
        "ذكره في المجروحين",
        "ذكره في الكامل",
        "ذكره في شعب الإيمان",
        "وقال في ",
        "في التهذيب",
        "في الميزان",
        "في التاريخ",
        "في معرفة السنن"
    )

    fun isSyntheticUnmatchedId(externalId: String?): Boolean {
        val trimmed = externalId?.trim().orEmpty()
        return trimmed.isEmpty() ||
            trimmed.startsWith(UNMATCHED_ID_PREFIX, ignoreCase = true) ||
            trimmed.equals("null", ignoreCase = true)
    }

    /**
     * Guards against empty, `"null"`, or `"0"` source foreign keys (`hadith-kg.db` metadata notes
     * that `rawi_id = 0` means "never described").
     */
    fun isValidSourceIdentifier(raw: String?): Boolean {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return false
        if (trimmed == "0") return false
        if (trimmed.equals("null", ignoreCase = true)) return false
        if (trimmed.startsWith(UNMATCHED_ID_PREFIX, ignoreCase = true)) return false
        return true
    }

    /**
     * Normalizes upstream numeric year fields where `"0"` encodes an unknown date rather than
     * year 0 AH.
     */
    fun sanitizeRecordedYear(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed == "0" || trimmed.equals("null", ignoreCase = true)) {
            return null
        }
        return trimmed
    }

    /**
     * Returns the colour-grouping identity key for a node inside a Sanad chain.
     *
     * Matched narrators with the exact same source `rawi_id` share a colour; unmatched nodes
     * are ALWAYS isolated by `(sanadId, position, index)` so two different unmatched narrators
     * who happen to share an Arabic name are never visually conflated as the same person.
     */
    fun buildSanadIdentityKey(
        rawiExternalId: String?,
        sanadId: String,
        position: Int,
        index: Int
    ): String {
        return if (isValidSourceIdentifier(rawiExternalId)) {
            "rawi:${rawiExternalId!!.trim()}"
        } else {
            "${UNMATCHED_ID_PREFIX}${sanadId}_${position}_$index"
        }
    }

    fun buildUnmatchedLookupId(sanadId: String, position: Int, index: Int): String =
        "${UNMATCHED_ID_PREFIX}${sanadId}_${position}_$index"

    fun buildIdentityMatchBasis(
        externalId: String,
        isUnmatched: Boolean,
        isStub: Boolean,
        sourceLabel: String = "hadith-kg.db"
    ): String = when {
        isUnmatched || isSyntheticUnmatchedId(externalId) ->
            "Unresolved identity — no verified source rawi_id matched to a narrator record."
        isStub ->
            "Placeholder stub (rawis.is_stub = 1 in $sourceLabel) — name recovered from hadith text; biography absent in source."
        else ->
            "Exact source ID match (rawi_id #$externalId in $sourceLabel). Similar Arabic names are never auto-merged."
    }

    /**
     * Verifies whether a scholarly evaluation (`qawl`) has an identifiable critic attribution.
     * Requires a valid source scholar ID or non-placeholder scholar name.
     */
    fun classifyScholarAttribution(
        scholarExternalId: String?,
        resolvedScholarNameArabic: String?
    ): Pair<Boolean, String> {
        val name = resolvedScholarNameArabic?.trim().orEmpty()
        val isPlaceholder = name.isEmpty() || name.lowercase() in PLACEHOLDER_SCHOLAR_NAMES
        if (!isPlaceholder) {
            return true to name
        }
        val idHint = scholarExternalId?.trim()?.takeIf { isValidSourceIdentifier(it) }
        val fallback = if (idHint != null) {
            "Unresolved critic record (source alem_id #$idHint not found)"
        } else {
            "Unattributed statement (critic not linked in source)"
        }
        return false to fallback
    }

    /**
     * Produces an honest bibliographical-citation status for a single `qawl` statement.
     * Returns `null` only when a structured source citation column is present.
     */
    fun buildAqwalCitationLimitation(
        sourceReference: String?,
        statementArabic: String
    ): String? {
        if (!sourceReference.isNullOrBlank()) return null
        val hasVolPage = VOL_PAGE_PATTERN.containsMatchIn(statementArabic)
        val hasBookMention = INFORMAL_BOOK_MENTION_HINTS.any { statementArabic.contains(it) }
        return when {
            hasVolPage ->
                "No structured citation column in source; possible inline volume/page text preserved verbatim above."
            hasBookMention ->
                "No structured book/volume/page citation column in source (title mentioned informally inside wording only)."
            else ->
                "Book, volume, and page references are absent from the source database."
        }
    }

    /**
     * Returns normalized Arabic name keys shared by two or more distinct narrator IDs in [items].
     * Used strictly to surface a disambiguation warning — never to merge records.
     */
    fun findAmbiguousNameGroups(items: List<NarratorSummaryItem>): Set<String> {
        val seenIdsByName = mutableMapOf<String, MutableSet<String>>()
        for (item in items) {
            val normalized = ArabicTextNormalizer.normalizeForSearch(item.fullNameArabic).trim()
            if (normalized.isEmpty()) continue
            seenIdsByName.getOrPut(normalized) { linkedSetOf() }.add(item.externalId)
        }
        return seenIdsByName.filterValues { it.size > 1 }.keys
    }
}
