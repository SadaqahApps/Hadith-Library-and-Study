package com.sadaqahapps.hadithlibrary.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Core Al-Jāmiʿ Narrator entity supporting 19,339+ narrator records.
 * Maintained completely separate from Hadith-KG identifiers.
 */
@Entity(
    tableName = "jamii_narrators",
    indices = [
        Index(value = ["jamiiRawiId"], unique = true),
        Index(value = ["arabicNameNormalized"]),
        Index(value = ["generationTabaqa"]),
        Index(value = ["primaryLocation"]),
        Index(value = ["classificationStatus"]),
        Index(value = ["importBatchId"])
    ]
)
data class JamiiNarratorEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val jamiiRawiId: String, // Original Al-Jāmiʿ narrator ID
    val fullNameArabic: String,
    val arabicNameNormalized: String,
    val nameEnglish: String? = null,
    val alternativeNamesJson: String? = null, // Preserved raw JSON array if supplied
    val kunyah: String? = null,
    val lineage: String? = null,
    val generationTabaqa: String? = null,
    val primaryLocation: String? = null,
    val classificationStatus: String? = null, // e.g., Thiqah, Da'if, etc.
    val isStub: Boolean = false,
    val sourceDatasetId: String? = null,
    val recordChecksumSha256: String? = null,
    val importBatchId: Long? = null,
    val updatedAtEpochMs: Long? = null
)

/**
 * Multiple biographical texts per narrator with individual source provenance.
 */
@Entity(
    tableName = "jamii_biographies",
    foreignKeys = [
        ForeignKey(
            entity = JamiiNarratorEntity::class,
            parentColumns = ["id"],
            childColumns = ["narratorInternalId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = JamiiSourceBookEntity::class,
            parentColumns = ["id"],
            childColumns = ["sourceBookId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = JamiiImportBatchEntity::class,
            parentColumns = ["id"],
            childColumns = ["importBatchId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["narratorInternalId", "contentHash"], unique = true),
        Index(value = ["narratorInternalId"]),
        Index(value = ["jamiiRawiId"]),
        Index(value = ["sourceBookId"]),
        Index(value = ["sourceContentId"]),
        Index(value = ["importBatchId"])
    ]
)
data class JamiiBiographyEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val narratorInternalId: Long,
    val jamiiRawiId: String,
    val sourceBookName: String,
    val authorName: String,
    val volumeNumber: String? = null,
    val pageNumber: String? = null,
    val biographyArabic: String,
    val sourceContentId: String? = null,
    val editionNote: String? = null,
    val sourceBookId: Long? = null,
    val contentHash: String? = null,
    val importBatchId: Long? = null,
    val sourceUrl: String? = null
)

/**
 * Birth and death reports with individual scholarly attributions and contradictory report support.
 */
@Entity(
    tableName = "jamii_vital_reports",
    foreignKeys = [
        ForeignKey(
            entity = JamiiNarratorEntity::class,
            parentColumns = ["id"],
            childColumns = ["narratorInternalId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = JamiiSourceBookEntity::class,
            parentColumns = ["id"],
            childColumns = ["sourceBookId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = JamiiCriticEntity::class,
            parentColumns = ["id"],
            childColumns = ["criticId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = JamiiImportBatchEntity::class,
            parentColumns = ["id"],
            childColumns = ["importBatchId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["narratorInternalId", "contentHash"], unique = true),
        Index(value = ["narratorInternalId"]),
        Index(value = ["jamiiRawiId"]),
        Index(value = ["reportType"]),
        Index(value = ["sourceBookId"]),
        Index(value = ["criticId"]),
        Index(value = ["sourceContentId"]),
        Index(value = ["importBatchId"])
    ]
)
data class JamiiVitalReportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val narratorInternalId: Long,
    val jamiiRawiId: String,
    val reportType: String, // "BIRTH" or "DEATH"
    val reportedYearValue: String? = null,
    val attributionScholarName: String,
    val sourceBookName: String,
    val statementArabic: String,
    val isContradictoryReport: Boolean = false,
    val sourceBookId: Long? = null,
    val criticId: Long? = null,
    val volumeNumber: String? = null,
    val pageNumber: String? = null,
    val sourceContentId: String? = null,
    val reportedYearHijriNumeric: Int? = null,
    val reportedPlaceArabic: String? = null,
    val contentHash: String? = null,
    val importBatchId: Long? = null,
    val sourceUrl: String? = null
)

/**
 * Jarḥ wa-taʿdīl evaluation statements (Aqwal) with critics, evaluations, and verbatim Arabic text.
 */
@Entity(
    tableName = "jamii_jarh_tadil",
    foreignKeys = [
        ForeignKey(
            entity = JamiiNarratorEntity::class,
            parentColumns = ["id"],
            childColumns = ["narratorInternalId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = JamiiCriticEntity::class,
            parentColumns = ["id"],
            childColumns = ["criticId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = JamiiSourceBookEntity::class,
            parentColumns = ["id"],
            childColumns = ["sourceBookId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = JamiiImportBatchEntity::class,
            parentColumns = ["id"],
            childColumns = ["importBatchId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["narratorInternalId", "contentHash"], unique = true),
        Index(value = ["narratorInternalId"]),
        Index(value = ["jamiiRawiId"]),
        Index(value = ["criticNameArabic"]),
        Index(value = ["criticId"]),
        Index(value = ["sourceBookId"]),
        Index(value = ["evaluationCategory"]),
        Index(value = ["sourceContentId"]),
        Index(value = ["importBatchId"])
    ]
)
data class JamiiJarhTadilEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val narratorInternalId: Long,
    val jamiiRawiId: String,
    val criticNameArabic: String,
    val criticNameEnglish: String? = null,
    val evaluationCategory: String? = null, // e.g. Thiqah, Saduq, Majhul, etc.
    val statementArabic: String,
    val sourceBookName: String,
    val volumeNumber: String? = null,
    val pageNumber: String? = null,
    val sourceContentId: String? = null,
    val criticId: Long? = null,
    val sourceBookId: Long? = null,
    val editionNote: String? = null,
    val contentHash: String? = null,
    val importBatchId: Long? = null,
    val sourceUrl: String? = null
)

/**
 * Teacher and student relational network for Al-Jāmiʿ narrators.
 * Links strictly reference Al-Jāmiʿ IDs, never Hadith-KG identifiers.
 */
@Entity(
    tableName = "jamii_teacher_student_relations",
    foreignKeys = [
        ForeignKey(
            entity = JamiiNarratorEntity::class,
            parentColumns = ["id"],
            childColumns = ["narratorInternalId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = JamiiNarratorEntity::class,
            parentColumns = ["id"],
            childColumns = ["relatedNarratorInternalId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = JamiiSourceBookEntity::class,
            parentColumns = ["id"],
            childColumns = ["sourceBookId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = JamiiImportBatchEntity::class,
            parentColumns = ["id"],
            childColumns = ["importBatchId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["narratorInternalId", "contentHash"], unique = true),
        Index(value = ["narratorInternalId"]),
        Index(value = ["jamiiRawiId"]),
        Index(value = ["relatedJamiiRawiId"]),
        Index(value = ["relatedNarratorInternalId"]),
        Index(value = ["relationType"]),
        Index(value = ["sourceBookId"]),
        Index(value = ["sourceContentId"]),
        Index(value = ["importBatchId"])
    ]
)
data class JamiiRelationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val narratorInternalId: Long,
    val jamiiRawiId: String,
    val relatedJamiiRawiId: String? = null,
    val relatedNameArabic: String,
    val relatedNameEnglish: String? = null,
    val relationType: String, // "TEACHER" or "STUDENT"
    val transmissionNoteArabic: String? = null,
    val sourceReference: String? = null,
    val relatedNarratorInternalId: Long? = null,
    val sourceBookId: Long? = null,
    val volumeNumber: String? = null,
    val pageNumber: String? = null,
    val sourceContentId: String? = null,
    val contentHash: String? = null,
    val importBatchId: Long? = null,
    val sourceUrl: String? = null
)

/**
 * Extended transmission evidence and source references for Al-Jāmiʿ narrators.
 */
@Entity(
    tableName = "jamii_transmission_evidence",
    foreignKeys = [
        ForeignKey(
            entity = JamiiNarratorEntity::class,
            parentColumns = ["id"],
            childColumns = ["narratorInternalId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = JamiiSourceBookEntity::class,
            parentColumns = ["id"],
            childColumns = ["sourceBookId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = JamiiImportBatchEntity::class,
            parentColumns = ["id"],
            childColumns = ["importBatchId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["narratorInternalId", "contentHash"], unique = true),
        Index(value = ["narratorInternalId"]),
        Index(value = ["jamiiRawiId"]),
        Index(value = ["relatedJamiiRawiId"]),
        Index(value = ["sourceBookId"]),
        Index(value = ["sourceContentId"]),
        Index(value = ["importBatchId"])
    ]
)
data class JamiiTransmissionEvidenceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val narratorInternalId: Long,
    val jamiiRawiId: String,
    val sourceBookTitle: String,
    val authorName: String,
    val volumeNumber: String? = null,
    val pageNumber: String? = null,
    val hadithOrReferenceNumber: String? = null,
    val originalContentSnippetArabic: String? = null,
    val sourceContentId: String? = null,
    val relatedJamiiRawiId: String? = null,
    val transmissionType: String? = null,
    val sourceBookId: Long? = null,
    val editionNote: String? = null,
    val contentHash: String? = null,
    val importBatchId: Long? = null,
    val sourceUrl: String? = null
)
