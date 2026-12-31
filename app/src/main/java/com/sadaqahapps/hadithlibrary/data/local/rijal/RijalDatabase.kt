package com.sadaqahapps.hadithlibrary.data.local.rijal

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.sadaqahapps.hadithlibrary.data.local.rijal.dao.RijalDao
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalBiography
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalCritic
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalEvaluation
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalIdentityReview
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalRelationship
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalRights
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalSource
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalSourcePassage
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalTranscriptionReview
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.RightsStatus

/**
 * Separate, expandable scholarly Rijāl database for SadaqahApps Hadith Library.
 * Stores independently verified classical Arabic biographical entries, scholarly evaluations (Jarh wa Ta'dil),
 * explicit narrator relationships, and bibliographical/rights provenance.
 *
 * Fully decoupled from hadith-kg.db to ensure absolute preservation of existing data.
 */
@Database(
    entities = [
        RijalSource::class,
        RijalSourcePassage::class,
        RijalBiography::class,
        RijalCritic::class,
        RijalEvaluation::class,
        RijalRelationship::class,
        RijalIdentityReview::class,
        RijalTranscriptionReview::class,
        RijalRights::class
    ],
    version = 3,
    exportSchema = true
)
abstract class RijalDatabase : RoomDatabase() {

    abstract fun rijalDao(): RijalDao

    companion object {
        const val DATABASE_NAME = "rijal_supplement.db"

        /**
         * Non-destructive migration from schema v1 to v2:
         * - Adds foreign-key links to rijal_identity_reviews and rijal_transcription_reviews.
         * - Tightens rijal_biographies.sourcePassageId FK from ON DELETE SET NULL to ON DELETE RESTRICT
         *   while keeping the column nullable so legacy rows without provenance are preserved intact
         *   (never deleted and never given fabricated citations).
         * - Demotes any legacy row marked VERIFIED that lacks mandatory provenance/review links to
         *   UNDER_REVIEW. Never automatically upgrades any row to VERIFIED.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 1. Rebuild rijal_biographies
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `rijal_biographies_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `rawiId` INTEGER NOT NULL,
                        `sourcePassageId` INTEGER,
                        `identityReviewId` INTEGER,
                        `transcriptionReviewId` INTEGER,
                        `biographyArabic` TEXT NOT NULL,
                        `translationEnglish` TEXT,
                        `kunya` TEXT,
                        `nasab` TEXT,
                        `nisba` TEXT,
                        `laqab` TEXT,
                        `birthInfo` TEXT,
                        `deathInfo` TEXT,
                        `generationTabaqa` TEXT,
                        `verificationStatus` TEXT NOT NULL,
                        `reviewer` TEXT,
                        `reviewDateEpochMs` INTEGER,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        FOREIGN KEY(`sourcePassageId`) REFERENCES `rijal_source_passages`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`identityReviewId`) REFERENCES `rijal_identity_reviews`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`transcriptionReviewId`) REFERENCES `rijal_transcription_reviews`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `rijal_biographies_new` (
                        `id`, `rawiId`, `sourcePassageId`, `identityReviewId`, `transcriptionReviewId`,
                        `biographyArabic`, `translationEnglish`, `kunya`, `nasab`, `nisba`, `laqab`,
                        `birthInfo`, `deathInfo`, `generationTabaqa`, `verificationStatus`,
                        `reviewer`, `reviewDateEpochMs`, `createdAtEpochMs`
                    )
                    SELECT
                        `id`, `rawiId`, `sourcePassageId`, NULL, NULL,
                        `biographyArabic`, `translationEnglish`, `kunya`, `nasab`, `nisba`, `laqab`,
                        `birthInfo`, `deathInfo`, `generationTabaqa`,
                        CASE WHEN `verificationStatus` = 'VERIFIED' THEN 'UNDER_REVIEW' ELSE `verificationStatus` END,
                        `reviewer`, `reviewDateEpochMs`, `createdAtEpochMs`
                    FROM `rijal_biographies`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `rijal_biographies`")
                db.execSQL("ALTER TABLE `rijal_biographies_new` RENAME TO `rijal_biographies`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_rijal_biographies_rawiId` ON `rijal_biographies` (`rawiId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_rijal_biographies_sourcePassageId` ON `rijal_biographies` (`sourcePassageId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_rijal_biographies_identityReviewId` ON `rijal_biographies` (`identityReviewId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_rijal_biographies_transcriptionReviewId` ON `rijal_biographies` (`transcriptionReviewId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_rijal_biographies_verificationStatus` ON `rijal_biographies` (`verificationStatus`)")

                // 2. Rebuild rijal_evaluations
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `rijal_evaluations_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `rawiId` INTEGER NOT NULL,
                        `evaluationArabic` TEXT NOT NULL,
                        `criticId` INTEGER,
                        `sourcePassageId` INTEGER NOT NULL,
                        `identityReviewId` INTEGER,
                        `transcriptionReviewId` INTEGER,
                        `evaluationClassification` TEXT,
                        `verificationStatus` TEXT NOT NULL,
                        FOREIGN KEY(`criticId`) REFERENCES `rijal_critics`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL,
                        FOREIGN KEY(`sourcePassageId`) REFERENCES `rijal_source_passages`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`identityReviewId`) REFERENCES `rijal_identity_reviews`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`transcriptionReviewId`) REFERENCES `rijal_transcription_reviews`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `rijal_evaluations_new` (
                        `id`, `rawiId`, `evaluationArabic`, `criticId`, `sourcePassageId`,
                        `identityReviewId`, `transcriptionReviewId`, `evaluationClassification`, `verificationStatus`
                    )
                    SELECT
                        `id`, `rawiId`, `evaluationArabic`, `criticId`, `sourcePassageId`,
                        NULL, NULL, `evaluationClassification`,
                        CASE WHEN `verificationStatus` = 'VERIFIED' THEN 'UNDER_REVIEW' ELSE `verificationStatus` END
                    FROM `rijal_evaluations`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `rijal_evaluations`")
                db.execSQL("ALTER TABLE `rijal_evaluations_new` RENAME TO `rijal_evaluations`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_rijal_evaluations_rawiId` ON `rijal_evaluations` (`rawiId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_rijal_evaluations_criticId` ON `rijal_evaluations` (`criticId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_rijal_evaluations_sourcePassageId` ON `rijal_evaluations` (`sourcePassageId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_rijal_evaluations_identityReviewId` ON `rijal_evaluations` (`identityReviewId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_rijal_evaluations_transcriptionReviewId` ON `rijal_evaluations` (`transcriptionReviewId`)")

                // 3. Rebuild rijal_relationships
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `rijal_relationships_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `firstRawiId` INTEGER NOT NULL,
                        `secondRawiId` INTEGER NOT NULL,
                        `relationshipType` TEXT NOT NULL,
                        `exactArabicWording` TEXT NOT NULL,
                        `sourcePassageId` INTEGER NOT NULL,
                        `firstIdentityReviewId` INTEGER,
                        `secondIdentityReviewId` INTEGER,
                        `transcriptionReviewId` INTEGER,
                        `verificationStatus` TEXT NOT NULL,
                        `qualificationNotes` TEXT,
                        FOREIGN KEY(`sourcePassageId`) REFERENCES `rijal_source_passages`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`firstIdentityReviewId`) REFERENCES `rijal_identity_reviews`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`secondIdentityReviewId`) REFERENCES `rijal_identity_reviews`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`transcriptionReviewId`) REFERENCES `rijal_transcription_reviews`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `rijal_relationships_new` (
                        `id`, `firstRawiId`, `secondRawiId`, `relationshipType`, `exactArabicWording`,
                        `sourcePassageId`, `firstIdentityReviewId`, `secondIdentityReviewId`,
                        `transcriptionReviewId`, `verificationStatus`, `qualificationNotes`
                    )
                    SELECT
                        `id`, `firstRawiId`, `secondRawiId`, `relationshipType`, `exactArabicWording`,
                        `sourcePassageId`, NULL, NULL,
                        NULL,
                        CASE WHEN `verificationStatus` = 'VERIFIED' THEN 'UNDER_REVIEW' ELSE `verificationStatus` END,
                        `qualificationNotes`
                    FROM `rijal_relationships`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `rijal_relationships`")
                db.execSQL("ALTER TABLE `rijal_relationships_new` RENAME TO `rijal_relationships`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_rijal_relationships_firstRawiId` ON `rijal_relationships` (`firstRawiId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_rijal_relationships_secondRawiId` ON `rijal_relationships` (`secondRawiId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_rijal_relationships_sourcePassageId` ON `rijal_relationships` (`sourcePassageId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_rijal_relationships_firstIdentityReviewId` ON `rijal_relationships` (`firstIdentityReviewId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_rijal_relationships_secondIdentityReviewId` ON `rijal_relationships` (`secondIdentityReviewId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_rijal_relationships_transcriptionReviewId` ON `rijal_relationships` (`transcriptionReviewId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_rijal_relationships_firstRawiId_secondRawiId` ON `rijal_relationships` (`firstRawiId`, `secondRawiId`)")
            }
        }

        /**
         * Non-destructive migration from schema v2 to v3:
         * - Adds nullable `reviewedTextSha256` column to `rijal_transcription_reviews` to bind
         *   human verification approvals to an exact UTF-8 SHA-256 content digest.
         * - Demotes any legacy `VERIFIED` biography/evaluation/relationship whose transcription
         *   review lacks a valid 64-character hex SHA-256 digest to `UNDER_REVIEW` without
         *   deleting rows or fabricating hashes.
         * - Installs database-level SQLite integrity and text-alteration invalidation triggers.
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `rijal_transcription_reviews` ADD COLUMN `reviewedTextSha256` TEXT"
                )

                val demoteNoHashCondition = """
                    `verificationStatus` = 'VERIFIED'
                    AND (
                        `transcriptionReviewId` IS NULL
                        OR NOT EXISTS (
                            SELECT 1 FROM `rijal_transcription_reviews` tr
                            WHERE tr.`id` = %s.`transcriptionReviewId`
                              AND tr.`reviewedTextSha256` IS NOT NULL
                              AND LENGTH(tr.`reviewedTextSha256`) = 64
                              AND tr.`reviewedTextSha256` NOT GLOB '*[^0-9a-fA-F]*'
                        )
                    )
                """.trimIndent()

                db.execSQL(
                    "UPDATE `rijal_biographies` SET `verificationStatus` = 'UNDER_REVIEW' WHERE " +
                        demoteNoHashCondition.format("`rijal_biographies`")
                )
                db.execSQL(
                    "UPDATE `rijal_evaluations` SET `verificationStatus` = 'UNDER_REVIEW' WHERE " +
                        demoteNoHashCondition.format("`rijal_evaluations`")
                )
                db.execSQL(
                    "UPDATE `rijal_relationships` SET `verificationStatus` = 'UNDER_REVIEW' WHERE " +
                        demoteNoHashCondition.format("`rijal_relationships`")
                )

                RijalDatabaseTriggers.installTriggers(db)
            }
        }

        @Volatile
        private var INSTANCE: RijalDatabase? = null

        /**
         * Initial canonical source registry definitions.
         * Only verified author and classical work names are recorded.
         * Printed editions, publishers, years, scan URLs, and transcription rights
         * remain explicitly unknown / null until independently verified.
         */
        val INITIAL_SOURCES = listOf(
            InitialSourceSpec(
                titleArabic = "تهذيب التهذيب",
                transliteration = "Tahdhīb al-Tahdhīb",
                authorArabic = "ابن حجر العسقلاني",
                authorDeathYear = 852
            ),
            InitialSourceSpec(
                titleArabic = "تقريب التهذيب",
                transliteration = "Taqrīb al-Tahdhīb",
                authorArabic = "ابن حجر العسقلاني",
                authorDeathYear = 852
            ),
            InitialSourceSpec(
                titleArabic = "ميزان الاعتدال في نقد الرجال",
                transliteration = "Mīzān al-Iʿtidāl fī Naqd al-Rijāl",
                authorArabic = "الذهبي",
                authorDeathYear = 748
            ),
            InitialSourceSpec(
                titleArabic = "الجرح والتعديل",
                transliteration = "al-Jarḥ wa-al-Taʿdīl",
                authorArabic = "ابن أبي حاتم الرازي",
                authorDeathYear = 327
            ),
            InitialSourceSpec(
                titleArabic = "لسان الميزان",
                transliteration = "Lisān al-Mīzān",
                authorArabic = "ابن حجر العسقلاني",
                authorDeathYear = 852
            ),
            InitialSourceSpec(
                titleArabic = "الثقات",
                transliteration = "al-Thiqāt",
                authorArabic = "ابن حبان البستي",
                authorDeathYear = 354
            ),
            InitialSourceSpec(
                titleArabic = "الكامل في ضعفاء الرجال",
                transliteration = "al-Kāmil fī Ḍuʿafāʾ al-Rijāl",
                authorArabic = "ابن عدي الجرجاني",
                authorDeathYear = 365
            ),
            InitialSourceSpec(
                titleArabic = "تهذيب الكمال في أسماء الرجال",
                transliteration = "Tahdhīb al-Kamāl fī Asmāʾ al-Rijāl",
                authorArabic = "المزي",
                authorDeathYear = 742
            )
        )

        fun ensureInitialSourcesSeeded(db: SupportSQLiteDatabase) {
            for (spec in INITIAL_SOURCES) {
                // Check if already registered by title
                val cursor = db.query(
                    "SELECT id FROM rijal_sources WHERE workTitleArabic = ? LIMIT 1",
                    arrayOf(spec.titleArabic)
                )
                val exists = cursor.moveToFirst()
                val existingId = if (exists) cursor.getLong(0) else null
                cursor.close()

                if (existingId == null) {
                    db.execSQL(
                        """
                        INSERT INTO rijal_sources (
                            workTitleArabic, workTitleTransliteration, authorArabic, authorDeathYear,
                            publisher, publicationLocation, edition, publicationYear, volumeCount,
                            sourceInstitution, catalogueUrl, digitalEditionUrl, copyrightStatus,
                            redistributionPermissionStatus, attributionRequirements, notes
                        ) VALUES (
                            ?, ?, ?, ?,
                            NULL, NULL, NULL, NULL, NULL,
                            NULL, NULL, NULL, 'PUBLIC_DOMAIN',
                            'NOT_CLEARED', NULL, 'Classical work registered. Printed edition, digital scan, and transcription remain separate entities and require independent verification.'
                        )
                        """.trimIndent(),
                        arrayOf<Any?>(
                            spec.titleArabic,
                            spec.transliteration,
                            spec.authorArabic,
                            spec.authorDeathYear
                        )
                    )

                    // Retrieve inserted source ID deterministically
                    val idCursor = db.query(
                        "SELECT id FROM rijal_sources WHERE workTitleArabic = ? ORDER BY id DESC LIMIT 1",
                        arrayOf(spec.titleArabic)
                    )
                    val sourceId = if (idCursor.moveToFirst()) idCursor.getLong(0) else 0L
                    idCursor.close()

                    if (sourceId > 0) {
                        // Seed rights entry as NOT_CLEARED / PENDING / UNKNOWN
                        db.execSQL(
                            """
                            INSERT INTO rijal_rights (
                                sourceId, originalWorkCopyright, editionCopyright,
                                digitalScanReuse, transcriptionReuse, databaseStoragePermission,
                                apkRedistributionPermission, commercialDistributionPermission,
                                attributionRequirements, permissionDocumentReference,
                                rightsHolderOrInstitution, verificationDate, restrictionsAndExpiry
                            ) VALUES (
                                ?, 'PUBLIC_DOMAIN', 'UNKNOWN',
                                'UNKNOWN', 'UNKNOWN', 'PENDING',
                                'NOT_CLEARED', 'NOT_CLEARED',
                                NULL, NULL, NULL, NULL, 'Cannot redistribute in APK without explicit verified rights clearance.'
                            )
                            """.trimIndent(),
                            arrayOf<Any>(sourceId)
                        )
                    }
                }
            }
        }

        fun getInstance(context: Context): RijalDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    RijalDatabase::class.java,
                    DATABASE_NAME
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .addCallback(object : Callback() {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            super.onCreate(db)
                            ensureInitialSourcesSeeded(db)
                            RijalDatabaseTriggers.installTriggers(db)
                        }

                        override fun onOpen(db: SupportSQLiteDatabase) {
                            super.onOpen(db)
                            ensureInitialSourcesSeeded(db)
                            RijalDatabaseTriggers.installTriggers(db)
                        }
                    })
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

data class InitialSourceSpec(
    val titleArabic: String,
    val transliteration: String,
    val authorArabic: String,
    val authorDeathYear: Int
)
