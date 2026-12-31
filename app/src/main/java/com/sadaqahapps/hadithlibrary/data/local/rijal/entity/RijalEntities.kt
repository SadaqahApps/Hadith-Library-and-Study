package com.sadaqahapps.hadithlibrary.data.local.rijal.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.BiographyVerificationStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.IdentityReviewOutcome
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.PassageVerificationStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.RecordVerificationStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.RelationshipType
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.RightsStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.TranscriptionApprovalStatus

/**
 * Bibliographic registry entry for classical Rijāl sources.
 * Different editions of the same classical work have separate records.
 */
@Entity(
    tableName = "rijal_sources",
    indices = [
        Index(value = ["workTitleArabic"]),
        Index(value = ["authorArabic"])
    ]
)
data class RijalSource(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val workTitleArabic: String,
    val workTitleTransliteration: String,
    val authorArabic: String,
    val authorDeathYear: Int? = null,
    val publisher: String? = null,
    val publicationLocation: String? = null,
    val edition: String? = null,
    val publicationYear: String? = null,
    val volumeCount: Int? = null,
    val sourceInstitution: String? = null,
    val catalogueUrl: String? = null,
    val digitalEditionUrl: String? = null,
    val copyrightStatus: String = "UNKNOWN",
    val redistributionPermissionStatus: String = RightsStatus.UNKNOWN.name,
    val attributionRequirements: String? = null,
    val notes: String? = null
)

/**
 * Exact citation passage from a classical Rijāl source.
 * Preserves printed pagination separately from digital scan page numbering.
 */
@Entity(
    tableName = "rijal_source_passages",
    foreignKeys = [
        ForeignKey(
            entity = RijalSource::class,
            parentColumns = ["id"],
            childColumns = ["sourceId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["sourceId"]),
        Index(value = ["rawiId"])
    ]
)
data class RijalSourcePassage(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceId: Long,
    val rawiId: Long? = null,
    val volume: String? = null,
    val printedPage: String? = null,
    val digitalPageOrLeaf: String? = null,
    val entryNumber: String? = null,
    val entryHeadingArabic: String? = null,
    val pageUrl: String? = null,
    val transcribedTextArabic: String,
    val transcriptionStatus: String = "DRAFT",
    val humanVerificationStatus: String = PassageVerificationStatus.UNVERIFIED.name
)

/**
 * Independently verified classical biography for a narrator.
 * Links to existing Hadith-KG rawiId without generating competing identities.
 * Multiple biographies from different classical sources can reference the same narrator.
 */
@Entity(
    tableName = "rijal_biographies",
    foreignKeys = [
        ForeignKey(
            entity = RijalSourcePassage::class,
            parentColumns = ["id"],
            childColumns = ["sourcePassageId"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = RijalIdentityReview::class,
            parentColumns = ["id"],
            childColumns = ["identityReviewId"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = RijalTranscriptionReview::class,
            parentColumns = ["id"],
            childColumns = ["transcriptionReviewId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["rawiId"]),
        Index(value = ["sourcePassageId"]),
        Index(value = ["identityReviewId"]),
        Index(value = ["transcriptionReviewId"]),
        Index(value = ["verificationStatus"])
    ]
)
data class RijalBiography(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val rawiId: Long,
    val sourcePassageId: Long? = null,
    val identityReviewId: Long? = null,
    val transcriptionReviewId: Long? = null,
    val biographyArabic: String,
    val translationEnglish: String? = null,
    val kunya: String? = null,
    val nasab: String? = null,
    val nisba: String? = null,
    val laqab: String? = null,
    val birthInfo: String? = null,
    val deathInfo: String? = null,
    val generationTabaqa: String? = null,
    val verificationStatus: String = BiographyVerificationStatus.UNDER_REVIEW.name,
    val reviewer: String? = null,
    val reviewDateEpochMs: Long? = null,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

/**
 * Recognized classical scholar who evaluated hadith narrators.
 */
@Entity(
    tableName = "rijal_critics",
    indices = [
        Index(value = ["nameArabic"])
    ]
)
data class RijalCritic(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val nameArabic: String,
    val kunyaAndNisba: String? = null,
    val deathYear: Int? = null,
    val biographicalReference: String? = null,
    val sourceReferences: String? = null,
    val identityVerificationStatus: String = RecordVerificationStatus.PENDING.name
)

/**
 * Individual scholarly evaluation (Jarh wa Ta'dil) attributed to a specific critic with exact source passage.
 * Statements from different critics are never combined into one.
 */
@Entity(
    tableName = "rijal_evaluations",
    foreignKeys = [
        ForeignKey(
            entity = RijalCritic::class,
            parentColumns = ["id"],
            childColumns = ["criticId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = RijalSourcePassage::class,
            parentColumns = ["id"],
            childColumns = ["sourcePassageId"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = RijalIdentityReview::class,
            parentColumns = ["id"],
            childColumns = ["identityReviewId"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = RijalTranscriptionReview::class,
            parentColumns = ["id"],
            childColumns = ["transcriptionReviewId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["rawiId"]),
        Index(value = ["criticId"]),
        Index(value = ["sourcePassageId"]),
        Index(value = ["identityReviewId"]),
        Index(value = ["transcriptionReviewId"])
    ]
)
data class RijalEvaluation(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val rawiId: Long,
    val evaluationArabic: String,
    val criticId: Long? = null,
    val sourcePassageId: Long,
    val identityReviewId: Long? = null,
    val transcriptionReviewId: Long? = null,
    val evaluationClassification: String? = null,
    val verificationStatus: String = RecordVerificationStatus.PENDING.name
)

/**
 * Documented relationship between two narrators (teachers, students, peers).
 * Never inferred from sanad co-occurrence; requires explicit source wording.
 */
@Entity(
    tableName = "rijal_relationships",
    foreignKeys = [
        ForeignKey(
            entity = RijalSourcePassage::class,
            parentColumns = ["id"],
            childColumns = ["sourcePassageId"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = RijalIdentityReview::class,
            parentColumns = ["id"],
            childColumns = ["firstIdentityReviewId"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = RijalIdentityReview::class,
            parentColumns = ["id"],
            childColumns = ["secondIdentityReviewId"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = RijalTranscriptionReview::class,
            parentColumns = ["id"],
            childColumns = ["transcriptionReviewId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["firstRawiId"]),
        Index(value = ["secondRawiId"]),
        Index(value = ["sourcePassageId"]),
        Index(value = ["firstIdentityReviewId"]),
        Index(value = ["secondIdentityReviewId"]),
        Index(value = ["transcriptionReviewId"]),
        Index(value = ["firstRawiId", "secondRawiId"])
    ]
)
data class RijalRelationship(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val firstRawiId: Long,
    val secondRawiId: Long,
    val relationshipType: String = RelationshipType.TEACHER.name,
    val exactArabicWording: String,
    val sourcePassageId: Long,
    val firstIdentityReviewId: Long? = null,
    val secondIdentityReviewId: Long? = null,
    val transcriptionReviewId: Long? = null,
    val verificationStatus: String = RecordVerificationStatus.PENDING.name,
    val qualificationNotes: String? = null
)

/**
 * Identity review record assessing match between a candidate source entry and a Hadith-KG rawi_id.
 * Only VERIFIED outcomes may be attached to authoritative biographical records.
 */
@Entity(
    tableName = "rijal_identity_reviews",
    indices = [
        Index(value = ["rawiId"]),
        Index(value = ["reviewOutcome"])
    ]
)
data class RijalIdentityReview(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val rawiId: Long,
    val candidateSourceEntry: String,
    val nameComparison: String,
    val kunyaComparison: String? = null,
    val nasabComparison: String? = null,
    val nisbaComparison: String? = null,
    val chronologicalComparison: String? = null,
    val independentIdentifyingEvidence: String? = null,
    val conflictingEvidence: String? = null,
    val reviewOutcome: String = IdentityReviewOutcome.AMBIGUOUS.name,
    val reviewer: String,
    val supportingSourceReferences: String? = null,
    val reviewDateEpochMs: Long = System.currentTimeMillis()
)

/**
 * Quality-control and review record for transcribed text.
 * OCR output is never treated as authoritative text without human verification.
 */
@Entity(
    tableName = "rijal_transcription_reviews",
    foreignKeys = [
        ForeignKey(
            entity = RijalSourcePassage::class,
            parentColumns = ["id"],
            childColumns = ["sourcePassageId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["sourcePassageId"]),
        Index(value = ["approvalStatus"])
    ]
)
data class RijalTranscriptionReview(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourcePassageId: Long,
    val transcribedText: String,
    val correctedText: String? = null,
    val characterLevelCorrections: String? = null,
    val verificationMethod: String,
    val scanReference: String? = null,
    val reviewer: String,
    val reviewDateEpochMs: Long = System.currentTimeMillis(),
    val approvalStatus: String = TranscriptionApprovalStatus.PENDING.name,
    val reviewedTextSha256: String? = null
)

/**
 * Legal rights, licensing, and distribution permissions for classical works and editions.
 * Public accessibility does not constitute APK redistribution clearance.
 */
@Entity(
    tableName = "rijal_rights",
    foreignKeys = [
        ForeignKey(
            entity = RijalSource::class,
            parentColumns = ["id"],
            childColumns = ["sourceId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["sourceId"]),
        Index(value = ["apkRedistributionPermission"])
    ]
)
data class RijalRights(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceId: Long,
    val originalWorkCopyright: String = "PUBLIC_DOMAIN",
    val editionCopyright: String = "UNKNOWN",
    val digitalScanReuse: String = RightsStatus.UNKNOWN.name,
    val transcriptionReuse: String = RightsStatus.UNKNOWN.name,
    val databaseStoragePermission: String = RightsStatus.PENDING.name,
    val apkRedistributionPermission: String = RightsStatus.NOT_CLEARED.name,
    val commercialDistributionPermission: String = RightsStatus.NOT_CLEARED.name,
    val attributionRequirements: String? = null,
    val permissionDocumentReference: String? = null,
    val rightsHolderOrInstitution: String? = null,
    val verificationDate: String? = null,
    val restrictionsAndExpiry: String? = null
)
