package com.sadaqahapps.hadithlibrary.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Registry of installed advanced research databases (e.g., Hadith KG).
 * Tracks real provenance, license, storage mode (ROOM vs EXTERNAL_SQLITE), and actual counts.
 */
@Entity(
    tableName = "kg_databases",
    indices = [Index(value = ["slug"], unique = true)]
)
data class AdvancedDatabaseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val slug: String,
    val nameEnglish: String,
    val nameArabic: String? = null,
    val description: String,
    val repositoryUrl: String,
    val authorAttribution: String,
    val licenseInfo: String,
    val storageMode: String, // "ROOM" or "EXTERNAL_SQLITE"
    val localFilePath: String? = null,
    val fileSizeBytes: Long = 0L,
    val isInstalled: Boolean = false,
    val hadithCount: Int = 0,
    val sanadCount: Int = 0,
    val rawiCount: Int = 0,
    val scholarCount: Int = 0,
    val aqwalCount: Int = 0,
    val schemaSummaryJson: String? = null,
    val installedAtEpochMs: Long? = null
)

/**
 * Narrator (Rāwī) biography record from Hadith KG stored offline in Room.
 */
@Entity(
    tableName = "kg_rawis",
    foreignKeys = [
        ForeignKey(
            entity = AdvancedDatabaseEntity::class,
            parentColumns = ["id"],
            childColumns = ["databaseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["databaseId", "externalId"], unique = true),
        Index(value = ["databaseId"]),
        Index(value = ["arabicNameNormalized"])
    ]
)
data class KgRawiEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val databaseId: Long,
    val externalId: String,
    val fullNameArabic: String,
    val arabicNameNormalized: String,
    val nameEnglish: String? = null,
    val alternativeNames: String? = null,
    val kunyah: String? = null,
    val lineage: String? = null,
    val birthDate: String? = null,
    val deathDate: String? = null,
    val generationTabaqa: String? = null,
    val locationPlaces: String? = null,
    val biographyArabic: String? = null,
    val biographyEnglish: String? = null,
    val familyInfo: String? = null,
    val recordedGrade: String? = null,
    val tadlisFlag: String? = null,
    val ikhtilatFlag: String? = null,
    val isStub: Boolean = false,
    val sourceReference: String? = null,
    val extraFieldsJson: String? = null
)

/**
 * Scholar / Critic (ʿĀlim / Nāqid) record from Hadith KG.
 */
@Entity(
    tableName = "kg_scholars",
    foreignKeys = [
        ForeignKey(
            entity = AdvancedDatabaseEntity::class,
            parentColumns = ["id"],
            childColumns = ["databaseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["databaseId", "externalId"], unique = true),
        Index(value = ["databaseId"])
    ]
)
data class KgScholarEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val databaseId: Long,
    val externalId: String,
    val nameArabic: String,
    val nameEnglish: String? = null,
    val deathDate: String? = null,
    val biographicalNote: String? = null
)

/**
 * Hadith record belonging to an advanced research database (kept separate from ordinary reading).
 */
@Entity(
    tableName = "kg_hadiths",
    foreignKeys = [
        ForeignKey(
            entity = AdvancedDatabaseEntity::class,
            parentColumns = ["id"],
            childColumns = ["databaseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["databaseId", "externalId"], unique = true),
        Index(value = ["databaseId"]),
        Index(value = ["arabicTextNormalized"])
    ]
)
data class KgHadithEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val databaseId: Long,
    val externalId: String,
    val collectionNameArabic: String? = null,
    val collectionNameEnglish: String? = null,
    val hadithNumber: String? = null,
    val bookTitle: String? = null,
    val chapterTitle: String? = null,
    val matnArabic: String,
    val arabicTextNormalized: String,
    val matnEnglish: String? = null,
    val hadithGrading: String? = null,
    val hadithGradingScholar: String? = null,
    val hadithGradingSource: String? = null,
    val sourceReference: String? = null,
    val originalBookId: String? = null,
    val pageNumber: String? = null,
    val editionNote: String? = null,
    val takhrijId: String? = null,
    val meaningGroupId: String? = null,
    val hadithTypeLabel: String? = null,
    val inBookReference: String? = null,
    val uscMsaReference: String? = null,
    val verifiedSunnahUrl: String? = null,
    val additionalReferencesJson: String? = null
)

/**
 * Complete chain of narration (Sanad) linked to a KG Hadith record.
 */
@Entity(
    tableName = "kg_sanads",
    foreignKeys = [
        ForeignKey(
            entity = AdvancedDatabaseEntity::class,
            parentColumns = ["id"],
            childColumns = ["databaseId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = KgHadithEntity::class,
            parentColumns = ["id"],
            childColumns = ["hadithId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["databaseId", "externalId"], unique = true),
        Index(value = ["hadithId"])
    ]
)
data class KgSanadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val databaseId: Long,
    val hadithId: Long,
    val externalId: String,
    val label: String? = null,
    val chainLength: Int = 0,
    val maxRank: Int? = null,
    val recordedDirectionNote: String? = null
)

/**
 * Ordered narrator link inside a Sanad chain.
 * position preserves the exact sequence recorded in the source database (0, 1, 2...).
 */
@Entity(
    tableName = "kg_sanad_rawis",
    foreignKeys = [
        ForeignKey(
            entity = KgSanadEntity::class,
            parentColumns = ["id"],
            childColumns = ["sanadId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["sanadId", "position"]),
        Index(value = ["rawiExternalId"])
    ]
)
data class KgSanadRawiEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val databaseId: Long,
    val sanadId: Long,
    val position: Int,
    val rawiExternalId: String? = null,
    val displayNameArabic: String,
    val displayNameEnglish: String? = null,
    val transmissionPhraseArabic: String? = null,
    val isUnmatched: Boolean = false
)

/**
 * Individual scholarly Jarḥ wa Taʿdīl evaluation statement (Qawl) about a narrator.
 * Every scholar statement is preserved separately and verbatim.
 */
@Entity(
    tableName = "kg_aqwal",
    foreignKeys = [
        ForeignKey(
            entity = AdvancedDatabaseEntity::class,
            parentColumns = ["id"],
            childColumns = ["databaseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["databaseId"]),
        Index(value = ["rawiExternalId"])
    ]
)
data class KgAqwalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val databaseId: Long,
    val externalId: String? = null,
    val rawiExternalId: String,
    val scholarExternalId: String? = null,
    val scholarNameArabic: String,
    val scholarNameEnglish: String? = null,
    val statementArabic: String,
    val statementEnglishVerified: String? = null,
    val sourceReference: String? = null,
    val recordedEvaluation: String? = null
)

/**
 * Explicit narrator-to-narrator relationship (TEACHER, STUDENT, FAMILY).
 */
@Entity(
    tableName = "kg_rawi_relations",
    foreignKeys = [
        ForeignKey(
            entity = AdvancedDatabaseEntity::class,
            parentColumns = ["id"],
            childColumns = ["databaseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["databaseId", "rawiExternalId"])
    ]
)
data class KgRawiRelationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val databaseId: Long,
    val rawiExternalId: String,
    val relatedExternalId: String? = null,
    val relatedNameArabic: String,
    val relatedNameEnglish: String? = null,
    val relationType: String // "TEACHER", "STUDENT", "FAMILY"
)
