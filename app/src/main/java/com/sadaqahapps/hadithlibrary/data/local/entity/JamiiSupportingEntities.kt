package com.sadaqahapps.hadithlibrary.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Tracks incremental import runs for the Al-Jāmiʿ narrator database.
 * Supports resumable, idempotent offline imports with exact duplicate counts.
 */
@Entity(
    tableName = "jamii_import_batches",
    indices = [
        Index(value = ["datasetIdentifier"]),
        Index(value = ["status"]),
        Index(value = ["startedAtEpochMs"])
    ]
)
data class JamiiImportBatchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val datasetIdentifier: String,
    val datasetVersion: String? = null,
    val sourceChecksumSha256: String? = null,
    val status: String, // IN_PROGRESS, COMPLETED, PARTIAL, FAILED
    val startedAtEpochMs: Long,
    val completedAtEpochMs: Long? = null,
    val resumeCursor: String? = null,
    val narratorsInserted: Int = 0,
    val narratorsUpdated: Int = 0,
    val narratorsSkipped: Int = 0,
    val childRecordsInserted: Int = 0,
    val duplicatesSkipped: Int = 0,
    val errorMessage: String? = null
)

/**
 * Normalized registry of classical source books referenced by Al-Jāmiʿ narrator records.
 * Keeps original Al-Jāmiʿ source book IDs and verbatim Arabic titles/authors intact.
 */
@Entity(
    tableName = "jamii_sources",
    indices = [
        Index(value = ["sourceKeyHash"], unique = true),
        Index(value = ["jamiiSourceId"], unique = true),
        Index(value = ["titleArabicNormalized"]),
        Index(value = ["authorArabicNormalized"])
    ]
)
data class JamiiSourceBookEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val jamiiSourceId: String? = null,
    val titleArabic: String,
    val titleArabicNormalized: String,
    val titleEnglish: String? = null,
    val authorArabic: String,
    val authorArabicNormalized: String,
    val authorEnglish: String? = null,
    val authorDeathYearHijri: Int? = null,
    val editionNote: String? = null,
    val publisher: String? = null,
    val publicationYear: String? = null,
    val volumeCount: Int? = null,
    val originalReferenceCode: String? = null,
    val sourceKeyHash: String,
    val sourceUrl: String? = null
)

/**
 * Normalized registry of Jarḥ wa-Taʿdīl critics / scholars in Al-Jāmiʿ.
 * Identifiers remain strictly separate from Hadith-KG scholar IDs.
 */
@Entity(
    tableName = "jamii_critics",
    indices = [
        Index(value = ["criticKeyHash"], unique = true),
        Index(value = ["jamiiCriticId"], unique = true),
        Index(value = ["nameArabicNormalized"]),
        Index(value = ["linkedJamiiRawiId"])
    ]
)
data class JamiiCriticEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val jamiiCriticId: String? = null,
    val nameArabic: String,
    val nameArabicNormalized: String,
    val nameEnglish: String? = null,
    val deathYearHijri: Int? = null,
    val deathYearRaw: String? = null,
    val biographicalNoteArabic: String? = null,
    val linkedJamiiRawiId: String? = null,
    val criticKeyHash: String
)

/**
 * Indexed alternative name forms (kunyah, laqab, nisbah, nasab, aliases, spelling variants)
 * for an Al-Jāmiʿ narrator. Original Arabic wording is stored verbatim.
 */
@Entity(
    tableName = "jamii_narrator_alt_names",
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
        Index(value = ["nameArabicNormalized"]),
        Index(value = ["nameEnglish"]),
        Index(value = ["nameFormType"]),
        Index(value = ["sourceBookId"]),
        Index(value = ["importBatchId"])
    ]
)
data class JamiiNarratorAltNameEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val narratorInternalId: Long,
    val jamiiRawiId: String,
    val nameArabic: String,
    val nameArabicNormalized: String,
    val nameEnglish: String? = null,
    val nameFormType: String, // FULL_NAME, KUNYAH, LAQAB, NISBAH, NASAB, ALIAS, VARIANT_SPELLING, OTHER
    val sourceBookId: Long? = null,
    val sourceContentId: String? = null,
    val contentHash: String,
    val importBatchId: Long? = null,
    val sourceUrl: String? = null
)

/**
 * Multi-valued, source-attributed narrator classifications, generations (ṭabaqāt), and locations.
 * Preserves multiple or contradictory reports from different scholars/books without overwriting.
 */
@Entity(
    tableName = "jamii_narrator_attributes",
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
        Index(value = ["attributeType"]),
        Index(value = ["valueArabicNormalized"]),
        Index(value = ["sourceBookId"]),
        Index(value = ["importBatchId"])
    ]
)
data class JamiiNarratorAttributeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val narratorInternalId: Long,
    val jamiiRawiId: String,
    val attributeType: String, // CLASSIFICATION, GENERATION, LOCATION
    val valueArabic: String,
    val valueArabicNormalized: String,
    val valueEnglish: String? = null,
    val attributionScholarName: String? = null,
    val sourceBookId: Long? = null,
    val sourceBookName: String? = null,
    val volumeNumber: String? = null,
    val pageNumber: String? = null,
    val sourceContentId: String? = null,
    val isContradictory: Boolean = false,
    val contentHash: String,
    val importBatchId: Long? = null,
    val sourceUrl: String? = null
)
