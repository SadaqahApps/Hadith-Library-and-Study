package com.sadaqahapps.hadithlibrary.data.local.model

/**
 * Epistemic evidence classification strictly separate from technical human-review status
 * (UNVERIFIED / PENDING / UNDER_REVIEW / VERIFIED / APPROVED).
 *
 * A record can be [SOURCE_ATTESTED] (explicitly present in a rights-cleared classical source)
 * while its technical human-review status remains UNVERIFIED / PENDING. Rights clearance
 * (e.g. Wellcome PDM 1.0) NEVER implies historical accuracy or human scholarly approval.
 */
enum class EvidenceClassification(
    val displayLabel: String,
    val arabicLabel: String,
    val description: String
) {
    SOURCE_ATTESTED(
        displayLabel = "Source-Attested",
        arabicLabel = "موثق من مصدر واحد",
        description = "Explicitly present in an identified, rights-cleared classical source passage with volume, printed page, digital scan reference, and verbatim Arabic wording."
    ),
    CROSS_SOURCE_CORROBORATED(
        displayLabel = "Cross-Source Corroborated",
        arabicLabel = "مؤيد من أكثر من مصدر",
        description = "Supported by two or more distinct classical source passages with separate attributions preserved. Shared transmission does not automatically guarantee source independence."
    ),
    UNRESOLVED(
        displayLabel = "Unresolved",
        arabicLabel = "غير محسوم",
        description = "Contains an unresolved narrator identity ambiguity, conflicting historical dates or details, uncertain critic attribution, or an incomplete source passage."
    )
}

enum class ClassicalReviewTier(
    val wireName: String,
    val shortLabel: String,
    val displayLabel: String
) {
    TIER_1_STRONGEST(
        wireName = "TIER_1_STRONGEST_COMPLETE_CANDIDATES",
        shortLabel = "Linked Profile",
        displayLabel = "Linked Classical Biography"
    ),
    TIER_2_FLAGGED(
        wireName = "TIER_2_FLAGGED_FOR_CLOSE_REVIEW",
        shortLabel = "With Caveats",
        displayLabel = "Linked with Source Variants or Notes"
    ),
    TIER_3A_AMBIGUOUS(
        wireName = "TIER_3_AMBIGUOUS_DO_NOT_LINK",
        shortLabel = "Identity Unresolved",
        displayLabel = "Unresolved Narrator Identity"
    ),
    TIER_3B_UNMATCHED(
        wireName = "TIER_3_UNMATCHED_REFERENCE_ONLY",
        shortLabel = "No Hadith-KG ID",
        displayLabel = "Reference Only (No Hadith-KG ID)"
    ),
    UNSPECIFIED(
        wireName = "",
        shortLabel = "Classical Passage",
        displayLabel = "Classical Source Passage"
    );

    companion object {
        fun fromWire(value: String?): ClassicalReviewTier =
            entries.firstOrNull { it.wireName.isNotEmpty() && it.wireName == value } ?: UNSPECIFIED
    }
}

enum class ClassicalReviewTierFilter(val displayLabel: String) {
    ALL("All Passages"),
    TIER_1("Linked"),
    TIER_2("With Caveats"),
    TIER_3A_AMBIGUOUS("Identity Unresolved"),
    TIER_3B_UNMATCHED("No KG ID")
}

object ClassicalUserFacingText {
    private val curations: List<Pair<Regex, String>> = listOf(
        Regex("Evaluation sits in Muḥammad ibn ʿUmar's section — human reviewer should verify attribution \\(al-Wāqidī vs\\. Ibn Saʿd\\)\\.") to
            "Evaluation appears inside Muḥammad ibn ʿUmar's [al-Wāqidī's] section; direct vs. intermediate attribution (al-Wāqidī vs. Ibn Saʿd) differs across traditions.",
        Regex("must be confirmed by a human scholar against another classical source \\(e\\.g\\. Tahdhīb al-Kamāl / al-Taqrīb\\)\\.") to
            "relies on cross-referencing other classical sources (e.g., Tahdhīb al-Kamāl or al-Taqrīb).",
        Regex("attributed conservatively to al-Wāqidī pending human scholar review\\.") to
            "attributed to al-Wāqidī rather than directly to Ibn Saʿd.",
        Regex("Blocked from verification until human scholar resolves\\.") to
            "Narrator identity remains unresolved due to conflicting chronological records.",
        Regex("Strictly rejected from linking without external scholarly verification\\.") to
            "Kept unlinked because multiple homonyms match this name.",
        Regex("\\s*\\(requires human scholar visual confirmation\\)") to "",
        Regex("\\s*This addendum is NOT yet appended to the Stage 6 pilot record pending human scholar review\\.") to ""
    )

    fun formatIssueNote(raw: String?): String {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return ""
        var cleaned = text
        for ((pattern, replacement) in curations) {
            cleaned = cleaned.replace(pattern, replacement)
        }
        cleaned = cleaned
            .replace(Regex("(?i)\\b(pending|awaiting)\\s+human\\s+(scholarly\\s+)?(review|verification|approval|resolution)\\.?"), "")
            .replace(Regex("(?i)\\bhuman\\s+(reviewer|scholar)\\b[^.]*\\.?"), "")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
        return cleaned
    }
}

object ClassicalEvidenceClassifier {
    fun classifyRecord(
        distinctClearedSourceIds: Collection<Long>,
        hasIdentityAmbiguityOrUnmatched: Boolean = false,
        hasConflictOrOrthographyFlag: Boolean = false,
        hasUncertainCriticAttribution: Boolean = false,
        hasIncompleteContinuation: Boolean = false
    ): EvidenceClassification {
        if (hasIdentityAmbiguityOrUnmatched ||
            hasConflictOrOrthographyFlag ||
            hasUncertainCriticAttribution ||
            hasIncompleteContinuation
        ) {
            return EvidenceClassification.UNRESOLVED
        }
        val uniqueSources = distinctClearedSourceIds.filter { it > 0L }.distinct()
        return if (uniqueSources.size >= 2) {
            EvidenceClassification.CROSS_SOURCE_CORROBORATED
        } else {
            EvidenceClassification.SOURCE_ATTESTED
        }
    }
}

data class UrwaContinuationAddendumDto(
    val pagesInspected: String,
    val scanIndices: List<Int>,
    val iiifUrls: List<String>,
    val biographyComplete: Boolean,
    val nextBiographyOnPage135: String,
    val deathReportArabicExcerpt: String,
    val deathReportNote: String,
    val humanVerificationStatus: String,
    val approvalStatus: String
)

data class SourceBackedBiographyItem(
    val passageId: Long,
    val biographyId: Long?,
    val sourceId: Long,
    val sourceTitleArabic: String,
    val sourceTitleTransliteration: String?,
    val authorArabic: String,
    val authorDeathYear: Int?,
    val edition: String?,
    val volume: String?,
    val printedPage: String?,
    val digitalPageOrLeaf: String?,
    val wellcomeIiifUrl: String?,
    val rightsCleared: Boolean,
    val copyrightStatus: String,
    val attributionRequirements: String?,
    val biographyArabic: String,
    val kunya: String?,
    val nasab: String?,
    val deathInfo: String?,
    val sha256Utf8: String?,
    val evidenceClassification: EvidenceClassification,
    val technicalStatus: String,
    val passageHumanStatus: String,
    val transcriptionApprovalStatus: String,
    val reviewTier: ClassicalReviewTier,
    val independentIdentifyingEvidence: String?,
    val conflictingEvidence: String?,
    val notes: String?,
    val corroboratingSourcesCount: Int = 1,
    val corroborationCaveat: String? = null
)

data class SourceBackedEvaluationItem(
    val evaluationId: Long,
    val criticNameArabic: String,
    val criticKunyaAndNisba: String?,
    val criticDeathYear: Int?,
    val criticVerificationStatus: String,
    val uncertainAttributionNote: String?,
    val evaluationArabic: String,
    val evaluationClassification: String?,
    val sourceId: Long,
    val sourceTitleArabic: String,
    val authorArabic: String,
    val volume: String?,
    val printedPage: String?,
    val digitalPageOrLeaf: String?,
    val wellcomeIiifUrl: String?,
    val evidenceClassification: EvidenceClassification,
    val technicalStatus: String,
    val transcriptionApprovalStatus: String,
    val preserveDifferenceNote: String? = null
)

data class SourceBackedRelationshipItem(
    val relationshipId: Long,
    val relatedRawiId: Long,
    val relatedRawiNameArabic: String,
    val isTeacherOfTarget: Boolean,
    val relationshipType: String,
    val exactArabicWording: String,
    val sourceId: Long,
    val sourceTitleArabic: String,
    val volume: String?,
    val printedPage: String?,
    val digitalPageOrLeaf: String?,
    val wellcomeIiifUrl: String?,
    val qualificationNotes: String?,
    val evidenceClassification: EvidenceClassification,
    val technicalStatus: String,
    val secondNarratorIdentityStatus: String
)

data class SourceBackedIdentityReviewItem(
    val reviewId: Long,
    val candidateSourceEntry: String,
    val nameComparison: String,
    val kunyaComparison: String?,
    val nasabComparison: String?,
    val chronologicalComparison: String?,
    val independentIdentifyingEvidence: String?,
    val conflictingEvidence: String?,
    val reviewOutcome: String,
    val supportingSourceReferences: String?
)

data class ClassicalSourceRegistryItem(
    val sourceId: Long,
    val workTitleArabic: String,
    val workTitleTransliteration: String?,
    val authorArabic: String,
    val authorDeathYear: Int?,
    val edition: String?,
    val publicationLocation: String?,
    val publicationYear: String?,
    val sourceInstitution: String?,
    val catalogueUrl: String?,
    val digitalEditionUrl: String?,
    val copyrightStatus: String,
    val redistributionStatus: String,
    val attributionRequirements: String?,
    val passageCountInDb: Int,
    val notes: String?
)

data class ClassicalSourcesOverview(
    val clearedSources: List<ClassicalSourceRegistryItem> = emptyList(),
    val blockedCanonicalSources: List<ClassicalSourceRegistryItem> = emptyList(),
    val clearanceCaveat: String = "Open-access rights clearance (e.g. CC Public Domain Mark 1.0) covers legal distribution only; evaluate historical claims against the cited editions."
)

data class SourceBackedNarratorResearchData(
    val rawiId: Long,
    val summaryClassification: EvidenceClassification,
    val biographies: List<SourceBackedBiographyItem> = emptyList(),
    val evaluations: List<SourceBackedEvaluationItem> = emptyList(),
    val teachers: List<SourceBackedRelationshipItem> = emptyList(),
    val students: List<SourceBackedRelationshipItem> = emptyList(),
    val identityReviews: List<SourceBackedIdentityReviewItem> = emptyList(),
    val sourcesOverview: ClassicalSourcesOverview = ClassicalSourcesOverview(),
    val urwaAddendum: UrwaContinuationAddendumDto? = null
) {
    val hasAnyContent: Boolean
        get() = biographies.isNotEmpty() ||
            evaluations.isNotEmpty() ||
            teachers.isNotEmpty() ||
            students.isNotEmpty() ||
            identityReviews.isNotEmpty()
}

data class ClassicalPassageSearchResult(
    val passageId: Long,
    val entryKey: String,
    val rawiId: Long?,
    val reviewTier: ClassicalReviewTier,
    val matchCategory: String,
    val entryHeadingArabic: String,
    val sourceId: Long,
    val sourceTitleArabic: String,
    val authorArabic: String,
    val edition: String?,
    val volume: String?,
    val printedPage: String?,
    val digitalPageOrLeaf: String?,
    val wellcomeIiifUrl: String?,
    val rightsCleared: Boolean,
    val evidenceClassification: EvidenceClassification,
    val passageHumanStatus: String,
    val transcriptionApprovalStatus: String,
    val biographyStatus: String?,
    val sha256Utf8: String?,
    val transcribedTextArabic: String,
    val kunya: String?,
    val nasab: String?,
    val deathInfo: String?,
    val independentIdentifyingEvidence: String?,
    val conflictingEvidence: String?,
    val notes: String?,
    val evaluationsCount: Int,
    val teachersCount: Int,
    val studentsCount: Int,
    val urwaAddendum: UrwaContinuationAddendumDto? = null
)
