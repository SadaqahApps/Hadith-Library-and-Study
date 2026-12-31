package com.sadaqahapps.hadithlibrary.data.kg

import com.sadaqahapps.hadithlibrary.data.local.model.SanadChainDetail
import com.sadaqahapps.hadithlibrary.data.local.model.SanadNarratorLink

/**
 * Classifies nodes inside a recorded Hadith KG `sanad_rawis` chain without modifying
 * or deleting any upstream row or `rawi_id`.
 *
 * In upstream `hadith-kg.db`, structural interruption markers and unnamed placeholders
 * are stored as synthetic rows in the `rawis` table:
 * - `30001`: موضع تعليق   (suspension / taʿlīq marker; riwaya_qty = 3,472)
 * - `30000`: موضع انقطاع  (disconnection / inqiṭāʿ marker; riwaya_qty = 4,609)
 * - `30002`: موضع إرسال   (omission / irsāl marker; riwaya_qty = 8,994)
 * - `1131`:  اسم مبهم     (unnamed narrator placeholder; riwaya_qty = 3,864)
 * - `9481`:  غير معرف     (undefined stub placeholder; riwaya_qty = 0)
 *
 * Matching is intentionally strict (exact upstream `rawi_id` or exact normalized full
 * phrase) — never substring matching — so real narrators whose names or nisbas contain
 * similar roots (e.g., المعلقي, السقطي, الحديثي) are never misclassified.
 */
enum class SanadNodeKind(
    val isStructuralPlaceholder: Boolean,
    val badgeEnglish: String,
    val badgeArabic: String,
    val explanationEnglish: String
) {
    COMPILER_AUTHOR(
        isStructuralPlaceholder = false,
        badgeEnglish = "Collection Author / Compiler",
        badgeArabic = "المصنف",
        explanationEnglish = "Book compiler recorded at position 0 of the chain, not a numbered transmitter."
    ),
    NARRATOR(
        isStructuralPlaceholder = false,
        badgeEnglish = "Transmitter",
        badgeArabic = "راوٍ",
        explanationEnglish = "Recorded narrator in the chain of transmission."
    ),
    STRUCTURAL_SUSPENSION(
        isStructuralPlaceholder = true,
        badgeEnglish = "Suspension Marker (Taʿlīq)",
        badgeArabic = "موضع تعليق",
        explanationEnglish = "Indicates one or more transmitters are omitted at the beginning of this route (muʿallaq). Not a person."
    ),
    STRUCTURAL_DISCONNECTION(
        isStructuralPlaceholder = true,
        badgeEnglish = "Disconnection Marker (Inqiṭāʿ)",
        badgeArabic = "موضع انقطاع",
        explanationEnglish = "Indicates a missing link in the middle of the recorded chain (munqaṭiʿ). Not a person."
    ),
    STRUCTURAL_IRSAL(
        isStructuralPlaceholder = true,
        badgeEnglish = "Irsāl Marker (Missing Companion)",
        badgeArabic = "موضع إرسال",
        explanationEnglish = "Indicates a gap above the Successor / missing Companion link (mursal). Not a person."
    ),
    UNNAMED_PLACEHOLDER(
        isStructuralPlaceholder = true,
        badgeEnglish = "Unnamed Transmitter Placeholder",
        badgeArabic = "اسم مبهم",
        explanationEnglish = "Marks an unnamed person mentioned vaguely in the chain (mubham). Cannot be linked to a single biography."
    ),
    UNDEFINED_PLACEHOLDER(
        isStructuralPlaceholder = true,
        badgeEnglish = "Undefined Source Placeholder",
        badgeArabic = "غير معرف",
        explanationEnglish = "Upstream placeholder for an unidentified entry. Not a verified narrator profile."
    )
}

object SanadStructuralGuards {

    private val PLACEHOLDER_ID_TO_KIND: Map<String, SanadNodeKind> = mapOf(
        "30001" to SanadNodeKind.STRUCTURAL_SUSPENSION,
        "30000" to SanadNodeKind.STRUCTURAL_DISCONNECTION,
        "30002" to SanadNodeKind.STRUCTURAL_IRSAL,
        "1131" to SanadNodeKind.UNNAMED_PLACEHOLDER,
        "9481" to SanadNodeKind.UNDEFINED_PLACEHOLDER
    )

    private val EXACT_NORMALIZED_PHRASE_TO_KIND: Map<String, SanadNodeKind> = mapOf(
        "موضع تعليق" to SanadNodeKind.STRUCTURAL_SUSPENSION,
        "موضع انقطاع" to SanadNodeKind.STRUCTURAL_DISCONNECTION,
        "موضع ارسال" to SanadNodeKind.STRUCTURAL_IRSAL,
        "اسم مبهم" to SanadNodeKind.UNNAMED_PLACEHOLDER,
        "غير معرف" to SanadNodeKind.UNDEFINED_PLACEHOLDER
    )

    private val DIACRITICS_REGEX = Regex("[\\u0610-\\u061A\\u064B-\\u065F\\u0670\\u06D6-\\u06ED\\u0640]")
    private val WHITESPACE_REGEX = Regex("\\s+")

    /** Known upstream synthetic placeholder IDs from `hadith-kg.db`. */
    val knownPlaceholderIds: Set<String> = PLACEHOLDER_ID_TO_KIND.keys

    fun normalizeExactPhrase(text: String): String {
        return text
            .replace(DIACRITICS_REGEX, "")
            .replace('إ', 'ا')
            .replace('أ', 'ا')
            .replace('آ', 'ا')
            .replace('ٱ', 'ا')
            .trim()
            .replace(WHITESPACE_REGEX, " ")
    }

    /**
     * Classifies a single `sanad_rawis` entry.
     *
     * @param position Recorded `sanad_rawis.pos` from the source DB (0 = book compiler in Hadith KG).
     * @param rawiExternalId Exact `rawis.id` from the source DB, preserved verbatim.
     * @param nameArabic Original Arabic name string from the source DB.
     */
    fun classifyNode(
        position: Int,
        rawiExternalId: String?,
        nameArabic: String?
    ): SanadNodeKind {
        val trimmedId = rawiExternalId?.trim()
        if (!trimmedId.isNullOrEmpty()) {
            PLACEHOLDER_ID_TO_KIND[trimmedId]?.let { return it }
        }
        val normalized = nameArabic?.let(::normalizeExactPhrase)
        if (!normalized.isNullOrEmpty()) {
            EXACT_NORMALIZED_PHRASE_TO_KIND[normalized]?.let { return it }
        }
        if (position == 0) {
            return SanadNodeKind.COMPILER_AUTHOR
        }
        return SanadNodeKind.NARRATOR
    }

    /**
     * Annotates every node in a chain with [SanadNodeKind], `isCompilerAuthor`, and
     * a sequential 1-based `transmitterNumber` assigned strictly to human transmitters
     * (skipping `pos = 0` compiler and all structural placeholders).
     *
     * Original ordering, `position`, `sequenceNumber`, `rawiExternalId`, and Arabic text
     * are preserved verbatim.
     */
    fun annotateChainNodes(rawLinks: List<SanadNarratorLink>): List<SanadNarratorLink> {
        var transmitterCounter = 1
        return rawLinks.map { link ->
            val kind = classifyNode(
                position = link.position,
                rawiExternalId = link.rawiExternalId,
                nameArabic = link.nameArabic
            )
            val isCompiler = kind == SanadNodeKind.COMPILER_AUTHOR
            val txNum = if (kind == SanadNodeKind.NARRATOR) transmitterCounter++ else null
            link.copy(
                nodeKind = kind,
                isCompilerAuthor = isCompiler,
                transmitterNumber = txNum
            )
        }
    }

    /**
     * Produces an honest structural summary of the chain from recorded marker nodes
     * and the verbatim upstream `sanads.hukum` wording without altering or inventing grades.
     */
    fun buildStructuralNote(
        annotatedLinks: List<SanadNarratorLink>,
        chainAssessmentArabic: String?
    ): String {
        val markers = annotatedLinks
            .filter { it.nodeKind.isStructuralPlaceholder }
            .map { node ->
                val idPart = node.rawiExternalId?.let { "ID $it" } ?: "no ID"
                "${node.nodeKind.badgeArabic} (${node.nodeKind.badgeEnglish} · $idPart)"
            }
            .distinct()

        return if (markers.isNotEmpty()) {
            "Recorded structural marker(s): ${markers.joinToString("; ")}. Synthetic markers are displayed separately and excluded from narrator numbering."
        } else if (!chainAssessmentArabic.isNullOrBlank() && chainAssessmentArabic.contains("متصل")) {
            "Upstream assessment describes this route as connected (متصل) with no structural omission markers recorded in the node list."
        } else {
            "No structural omission markers (تعليق / انقطاع / إرسال / إبهام) recorded in this route's node list."
        }
    }

    /**
     * Concise label for chain selector chips so full Arabic `hukum` sentences never crowd chips.
     */
    fun formatChainChipLabel(index: Int, chain: SanadChainDetail): String {
        val routeNum = index + 1
        val grade = chain.chainGradeLabel?.trim()?.takeIf { it.isNotEmpty() && it.length <= 24 }
        val hasStructuralMarker = chain.narrators.any { it.nodeKind.isStructuralPlaceholder }
        return buildString {
            append("Route $routeNum")
            if (grade != null) {
                append(" · ")
                append(grade)
            }
            if (hasStructuralMarker) {
                append(" ⚠")
            }
        }
    }

    /**
     * Builds a short Arabic/English structural classification pill label for a chain.
     */
    fun structuralClassificationBadge(chain: SanadChainDetail): Pair<String, Boolean> {
        val markerKinds = chain.narrators
            .map { it.nodeKind }
            .filter { it.isStructuralPlaceholder }
            .distinct()
        return when {
            markerKinds.contains(SanadNodeKind.STRUCTURAL_SUSPENSION) -> "Suspended (معلّق)" to true
            markerKinds.contains(SanadNodeKind.STRUCTURAL_DISCONNECTION) -> "Disconnected (منقطع)" to true
            markerKinds.contains(SanadNodeKind.STRUCTURAL_IRSAL) -> "Mursal (مرسل)" to true
            markerKinds.contains(SanadNodeKind.UNNAMED_PLACEHOLDER) -> "Contains Unnamed Narrator (مبهم)" to true
            markerKinds.contains(SanadNodeKind.UNDEFINED_PLACEHOLDER) -> "Contains Undefined Entry (غير معرف)" to true
            chain.chainAssessmentArabic?.contains("متصل") == true -> "Connected (متصل)" to false
            else -> "No structural marker recorded" to false
        }
    }
}
