package com.sadaqahapps.hadithlibrary.data.local.model

data class VerifiedClassicalBiographyDto(
    val id: Long,
    val sourceTitleArabic: String,
    val authorArabic: String,
    val volume: String?,
    val printedPage: String?,
    val biographyArabic: String,
    val verificationStatus: String,
    val digitalPageOrLeaf: String? = null,
    val entryNumber: String? = null,
    val edition: String? = null,
    val rightsCleared: Boolean = false
)

data class VerifiedClassicalEvaluationDto(
    val id: Long,
    val criticNameArabic: String,
    val sourceTitleArabic: String,
    val evaluationArabic: String,
    val verificationStatus: String,
    val volume: String? = null,
    val printedPage: String? = null,
    val digitalPageOrLeaf: String? = null,
    val rightsCleared: Boolean = false
)

data class VerifiedDocumentedRelationshipDto(
    val id: Long,
    val relatedRawiId: Long,
    val relatedRawiNameArabic: String?,
    val relationshipType: String,
    val exactArabicWording: String,
    val sourceTitleArabic: String,
    val verificationStatus: String,
    val qualificationNotes: String?,
    val volume: String? = null,
    val printedPage: String? = null,
    val digitalPageOrLeaf: String? = null,
    val rightsCleared: Boolean = false
)

data class SupplementaryNarratorData(
    val verifiedBiographies: List<VerifiedClassicalBiographyDto> = emptyList(),
    val verifiedEvaluations: List<VerifiedClassicalEvaluationDto> = emptyList(),
    val verifiedTeachers: List<VerifiedDocumentedRelationshipDto> = emptyList(),
    val verifiedStudents: List<VerifiedDocumentedRelationshipDto> = emptyList()
) {
    val isEmpty: Boolean
        get() = verifiedBiographies.isEmpty() &&
                verifiedEvaluations.isEmpty() &&
                verifiedTeachers.isEmpty() &&
                verifiedStudents.isEmpty()
}

/**
 * Aggregate non-content status counts for a narrator's supplementary classical Rijāl records.
 * Contains zero unverified Arabic text so callers can honestly distinguish:
 *  - awaiting human scholarly verification (rights-cleared staged records),
 *  - unresolved / ambiguous identity reviews,
 *  - rights-blocked canonical sources,
 *  - no supplementary classical record found.
 */
data class RijalStagingStatusSummary(
    val clearedSourceCount: Int = 0,
    val rightsBlockedSourceCount: Int = 0,
    val pendingPassagesCount: Int = 0,
    val pendingBiographiesCount: Int = 0,
    val pendingEvaluationsCount: Int = 0,
    val pendingRelationshipsCount: Int = 0,
    val probableIdentityCount: Int = 0,
    val unresolvedIdentityCount: Int = 0,
    val clearedSourceTitlesArabic: List<String> = emptyList()
) {
    val hasAwaitingHumanVerification: Boolean
        get() = pendingPassagesCount > 0 ||
                pendingBiographiesCount > 0 ||
                pendingEvaluationsCount > 0 ||
                pendingRelationshipsCount > 0

    val hasUnresolvedIdentity: Boolean
        get() = unresolvedIdentityCount > 0
}

