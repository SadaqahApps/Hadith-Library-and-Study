package com.sadaqahapps.hadithlibrary.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Non-destructive migration from HadithDatabase v5 to v6 for the Al-Jāmiʿ narrator foundation.
 *
 * - Adds normalized supporting tables: `jamii_import_batches`, `jamii_sources`, `jamii_critics`,
 *   `jamii_narrator_alt_names`, and `jamii_narrator_attributes`.
 * - Adds nullable provenance, foreign-key, and content-hash deduplication columns/indexes to
 *   existing `jamii_*` tables while preserving every existing row intact.
 * - Never touches Hadith-KG (`kg_*`) or library tables.
 */
object JamiiDatabaseMigrations {

    val MIGRATION_5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // 1. Create new supporting tables first so child FKs can reference them cleanly
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `jamii_import_batches` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `datasetIdentifier` TEXT NOT NULL,
                    `datasetVersion` TEXT,
                    `sourceChecksumSha256` TEXT,
                    `status` TEXT NOT NULL,
                    `startedAtEpochMs` INTEGER NOT NULL,
                    `completedAtEpochMs` INTEGER,
                    `resumeCursor` TEXT,
                    `narratorsInserted` INTEGER NOT NULL,
                    `narratorsUpdated` INTEGER NOT NULL,
                    `narratorsSkipped` INTEGER NOT NULL,
                    `childRecordsInserted` INTEGER NOT NULL,
                    `duplicatesSkipped` INTEGER NOT NULL,
                    `errorMessage` TEXT
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_import_batches_datasetIdentifier` ON `jamii_import_batches` (`datasetIdentifier`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_import_batches_status` ON `jamii_import_batches` (`status`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_import_batches_startedAtEpochMs` ON `jamii_import_batches` (`startedAtEpochMs`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `jamii_sources` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `jamiiSourceId` TEXT,
                    `titleArabic` TEXT NOT NULL,
                    `titleArabicNormalized` TEXT NOT NULL,
                    `titleEnglish` TEXT,
                    `authorArabic` TEXT NOT NULL,
                    `authorArabicNormalized` TEXT NOT NULL,
                    `authorEnglish` TEXT,
                    `authorDeathYearHijri` INTEGER,
                    `editionNote` TEXT,
                    `publisher` TEXT,
                    `publicationYear` TEXT,
                    `volumeCount` INTEGER,
                    `originalReferenceCode` TEXT,
                    `sourceKeyHash` TEXT NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_jamii_sources_sourceKeyHash` ON `jamii_sources` (`sourceKeyHash`)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_jamii_sources_jamiiSourceId` ON `jamii_sources` (`jamiiSourceId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_sources_titleArabicNormalized` ON `jamii_sources` (`titleArabicNormalized`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_sources_authorArabicNormalized` ON `jamii_sources` (`authorArabicNormalized`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `jamii_critics` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `jamiiCriticId` TEXT,
                    `nameArabic` TEXT NOT NULL,
                    `nameArabicNormalized` TEXT NOT NULL,
                    `nameEnglish` TEXT,
                    `deathYearHijri` INTEGER,
                    `deathYearRaw` TEXT,
                    `biographicalNoteArabic` TEXT,
                    `linkedJamiiRawiId` TEXT,
                    `criticKeyHash` TEXT NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_jamii_critics_criticKeyHash` ON `jamii_critics` (`criticKeyHash`)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_jamii_critics_jamiiCriticId` ON `jamii_critics` (`jamiiCriticId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_critics_nameArabicNormalized` ON `jamii_critics` (`nameArabicNormalized`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_critics_linkedJamiiRawiId` ON `jamii_critics` (`linkedJamiiRawiId`)")

            // 2. Extend jamii_narrators in place (no new FK constraints needed on parent table)
            db.execSQL("ALTER TABLE `jamii_narrators` ADD COLUMN `sourceDatasetId` TEXT")
            db.execSQL("ALTER TABLE `jamii_narrators` ADD COLUMN `recordChecksumSha256` TEXT")
            db.execSQL("ALTER TABLE `jamii_narrators` ADD COLUMN `importBatchId` INTEGER")
            db.execSQL("ALTER TABLE `jamii_narrators` ADD COLUMN `updatedAtEpochMs` INTEGER")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_narrators_classificationStatus` ON `jamii_narrators` (`classificationStatus`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_narrators_importBatchId` ON `jamii_narrators` (`importBatchId`)")

            // 3. Create alternative names and multi-valued attributes tables
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `jamii_narrator_alt_names` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `narratorInternalId` INTEGER NOT NULL,
                    `jamiiRawiId` TEXT NOT NULL,
                    `nameArabic` TEXT NOT NULL,
                    `nameArabicNormalized` TEXT NOT NULL,
                    `nameEnglish` TEXT,
                    `nameFormType` TEXT NOT NULL,
                    `sourceBookId` INTEGER,
                    `sourceContentId` TEXT,
                    `contentHash` TEXT NOT NULL,
                    `importBatchId` INTEGER,
                    FOREIGN KEY(`narratorInternalId`) REFERENCES `jamii_narrators`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`sourceBookId`) REFERENCES `jamii_sources`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL,
                    FOREIGN KEY(`importBatchId`) REFERENCES `jamii_import_batches`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                )
                """.trimIndent()
            )
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_jamii_narrator_alt_names_narratorInternalId_contentHash` ON `jamii_narrator_alt_names` (`narratorInternalId`, `contentHash`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_narrator_alt_names_narratorInternalId` ON `jamii_narrator_alt_names` (`narratorInternalId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_narrator_alt_names_jamiiRawiId` ON `jamii_narrator_alt_names` (`jamiiRawiId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_narrator_alt_names_nameArabicNormalized` ON `jamii_narrator_alt_names` (`nameArabicNormalized`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_narrator_alt_names_nameEnglish` ON `jamii_narrator_alt_names` (`nameEnglish`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_narrator_alt_names_nameFormType` ON `jamii_narrator_alt_names` (`nameFormType`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_narrator_alt_names_sourceBookId` ON `jamii_narrator_alt_names` (`sourceBookId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_narrator_alt_names_importBatchId` ON `jamii_narrator_alt_names` (`importBatchId`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `jamii_narrator_attributes` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `narratorInternalId` INTEGER NOT NULL,
                    `jamiiRawiId` TEXT NOT NULL,
                    `attributeType` TEXT NOT NULL,
                    `valueArabic` TEXT NOT NULL,
                    `valueArabicNormalized` TEXT NOT NULL,
                    `valueEnglish` TEXT,
                    `attributionScholarName` TEXT,
                    `sourceBookId` INTEGER,
                    `sourceBookName` TEXT,
                    `volumeNumber` TEXT,
                    `pageNumber` TEXT,
                    `sourceContentId` TEXT,
                    `isContradictory` INTEGER NOT NULL,
                    `contentHash` TEXT NOT NULL,
                    `importBatchId` INTEGER,
                    FOREIGN KEY(`narratorInternalId`) REFERENCES `jamii_narrators`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`sourceBookId`) REFERENCES `jamii_sources`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL,
                    FOREIGN KEY(`importBatchId`) REFERENCES `jamii_import_batches`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                )
                """.trimIndent()
            )
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_jamii_narrator_attributes_narratorInternalId_contentHash` ON `jamii_narrator_attributes` (`narratorInternalId`, `contentHash`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_narrator_attributes_narratorInternalId` ON `jamii_narrator_attributes` (`narratorInternalId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_narrator_attributes_jamiiRawiId` ON `jamii_narrator_attributes` (`jamiiRawiId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_narrator_attributes_attributeType` ON `jamii_narrator_attributes` (`attributeType`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_narrator_attributes_valueArabicNormalized` ON `jamii_narrator_attributes` (`valueArabicNormalized`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_narrator_attributes_sourceBookId` ON `jamii_narrator_attributes` (`sourceBookId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_narrator_attributes_importBatchId` ON `jamii_narrator_attributes` (`importBatchId`)")

            // 4. Rebuild jamii_biographies with normalized FKs and contentHash dedupe index
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `jamii_biographies_new` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `narratorInternalId` INTEGER NOT NULL,
                    `jamiiRawiId` TEXT NOT NULL,
                    `sourceBookName` TEXT NOT NULL,
                    `authorName` TEXT NOT NULL,
                    `volumeNumber` TEXT,
                    `pageNumber` TEXT,
                    `biographyArabic` TEXT NOT NULL,
                    `sourceContentId` TEXT,
                    `editionNote` TEXT,
                    `sourceBookId` INTEGER,
                    `contentHash` TEXT,
                    `importBatchId` INTEGER,
                    FOREIGN KEY(`narratorInternalId`) REFERENCES `jamii_narrators`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`sourceBookId`) REFERENCES `jamii_sources`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL,
                    FOREIGN KEY(`importBatchId`) REFERENCES `jamii_import_batches`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO `jamii_biographies_new` (
                    `id`, `narratorInternalId`, `jamiiRawiId`, `sourceBookName`, `authorName`,
                    `volumeNumber`, `pageNumber`, `biographyArabic`, `sourceContentId`, `editionNote`,
                    `sourceBookId`, `contentHash`, `importBatchId`
                )
                SELECT
                    `id`, `narratorInternalId`, `jamiiRawiId`, `sourceBookName`, `authorName`,
                    `volumeNumber`, `pageNumber`, `biographyArabic`, `sourceContentId`, `editionNote`,
                    NULL, NULL, NULL
                FROM `jamii_biographies`
                """.trimIndent()
            )
            db.execSQL("DROP TABLE `jamii_biographies`")
            db.execSQL("ALTER TABLE `jamii_biographies_new` RENAME TO `jamii_biographies`")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_jamii_biographies_narratorInternalId_contentHash` ON `jamii_biographies` (`narratorInternalId`, `contentHash`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_biographies_narratorInternalId` ON `jamii_biographies` (`narratorInternalId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_biographies_jamiiRawiId` ON `jamii_biographies` (`jamiiRawiId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_biographies_sourceBookId` ON `jamii_biographies` (`sourceBookId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_biographies_sourceContentId` ON `jamii_biographies` (`sourceContentId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_biographies_importBatchId` ON `jamii_biographies` (`importBatchId`)")

            // 5. Rebuild jamii_vital_reports with provenance, critic FK, and contentHash dedupe index
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `jamii_vital_reports_new` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `narratorInternalId` INTEGER NOT NULL,
                    `jamiiRawiId` TEXT NOT NULL,
                    `reportType` TEXT NOT NULL,
                    `reportedYearValue` TEXT,
                    `attributionScholarName` TEXT NOT NULL,
                    `sourceBookName` TEXT NOT NULL,
                    `statementArabic` TEXT NOT NULL,
                    `isContradictoryReport` INTEGER NOT NULL,
                    `sourceBookId` INTEGER,
                    `criticId` INTEGER,
                    `volumeNumber` TEXT,
                    `pageNumber` TEXT,
                    `sourceContentId` TEXT,
                    `reportedYearHijriNumeric` INTEGER,
                    `reportedPlaceArabic` TEXT,
                    `contentHash` TEXT,
                    `importBatchId` INTEGER,
                    FOREIGN KEY(`narratorInternalId`) REFERENCES `jamii_narrators`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`sourceBookId`) REFERENCES `jamii_sources`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL,
                    FOREIGN KEY(`criticId`) REFERENCES `jamii_critics`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL,
                    FOREIGN KEY(`importBatchId`) REFERENCES `jamii_import_batches`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO `jamii_vital_reports_new` (
                    `id`, `narratorInternalId`, `jamiiRawiId`, `reportType`, `reportedYearValue`,
                    `attributionScholarName`, `sourceBookName`, `statementArabic`, `isContradictoryReport`,
                    `sourceBookId`, `criticId`, `volumeNumber`, `pageNumber`, `sourceContentId`,
                    `reportedYearHijriNumeric`, `reportedPlaceArabic`, `contentHash`, `importBatchId`
                )
                SELECT
                    `id`, `narratorInternalId`, `jamiiRawiId`, `reportType`, `reportedYearValue`,
                    `attributionScholarName`, `sourceBookName`, `statementArabic`, `isContradictoryReport`,
                    NULL, NULL, NULL, NULL, NULL,
                    NULL, NULL, NULL, NULL
                FROM `jamii_vital_reports`
                """.trimIndent()
            )
            db.execSQL("DROP TABLE `jamii_vital_reports`")
            db.execSQL("ALTER TABLE `jamii_vital_reports_new` RENAME TO `jamii_vital_reports`")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_jamii_vital_reports_narratorInternalId_contentHash` ON `jamii_vital_reports` (`narratorInternalId`, `contentHash`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_vital_reports_narratorInternalId` ON `jamii_vital_reports` (`narratorInternalId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_vital_reports_jamiiRawiId` ON `jamii_vital_reports` (`jamiiRawiId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_vital_reports_reportType` ON `jamii_vital_reports` (`reportType`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_vital_reports_sourceBookId` ON `jamii_vital_reports` (`sourceBookId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_vital_reports_criticId` ON `jamii_vital_reports` (`criticId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_vital_reports_sourceContentId` ON `jamii_vital_reports` (`sourceContentId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_vital_reports_importBatchId` ON `jamii_vital_reports` (`importBatchId`)")

            // 6. Rebuild jamii_jarh_tadil with critic/source FKs and contentHash dedupe index
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `jamii_jarh_tadil_new` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `narratorInternalId` INTEGER NOT NULL,
                    `jamiiRawiId` TEXT NOT NULL,
                    `criticNameArabic` TEXT NOT NULL,
                    `criticNameEnglish` TEXT,
                    `evaluationCategory` TEXT,
                    `statementArabic` TEXT NOT NULL,
                    `sourceBookName` TEXT NOT NULL,
                    `volumeNumber` TEXT,
                    `pageNumber` TEXT,
                    `sourceContentId` TEXT,
                    `criticId` INTEGER,
                    `sourceBookId` INTEGER,
                    `editionNote` TEXT,
                    `contentHash` TEXT,
                    `importBatchId` INTEGER,
                    FOREIGN KEY(`narratorInternalId`) REFERENCES `jamii_narrators`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`criticId`) REFERENCES `jamii_critics`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL,
                    FOREIGN KEY(`sourceBookId`) REFERENCES `jamii_sources`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL,
                    FOREIGN KEY(`importBatchId`) REFERENCES `jamii_import_batches`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO `jamii_jarh_tadil_new` (
                    `id`, `narratorInternalId`, `jamiiRawiId`, `criticNameArabic`, `criticNameEnglish`,
                    `evaluationCategory`, `statementArabic`, `sourceBookName`, `volumeNumber`, `pageNumber`,
                    `sourceContentId`, `criticId`, `sourceBookId`, `editionNote`, `contentHash`, `importBatchId`
                )
                SELECT
                    `id`, `narratorInternalId`, `jamiiRawiId`, `criticNameArabic`, `criticNameEnglish`,
                    `evaluationCategory`, `statementArabic`, `sourceBookName`, `volumeNumber`, `pageNumber`,
                    `sourceContentId`, NULL, NULL, NULL, NULL, NULL
                FROM `jamii_jarh_tadil`
                """.trimIndent()
            )
            db.execSQL("DROP TABLE `jamii_jarh_tadil`")
            db.execSQL("ALTER TABLE `jamii_jarh_tadil_new` RENAME TO `jamii_jarh_tadil`")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_jamii_jarh_tadil_narratorInternalId_contentHash` ON `jamii_jarh_tadil` (`narratorInternalId`, `contentHash`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_jarh_tadil_narratorInternalId` ON `jamii_jarh_tadil` (`narratorInternalId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_jarh_tadil_jamiiRawiId` ON `jamii_jarh_tadil` (`jamiiRawiId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_jarh_tadil_criticNameArabic` ON `jamii_jarh_tadil` (`criticNameArabic`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_jarh_tadil_criticId` ON `jamii_jarh_tadil` (`criticId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_jarh_tadil_sourceBookId` ON `jamii_jarh_tadil` (`sourceBookId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_jarh_tadil_evaluationCategory` ON `jamii_jarh_tadil` (`evaluationCategory`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_jarh_tadil_sourceContentId` ON `jamii_jarh_tadil` (`sourceContentId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_jarh_tadil_importBatchId` ON `jamii_jarh_tadil` (`importBatchId`)")

            // 7. Rebuild jamii_teacher_student_relations with self-FK, source FK, and contentHash dedupe index
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `jamii_teacher_student_relations_new` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `narratorInternalId` INTEGER NOT NULL,
                    `jamiiRawiId` TEXT NOT NULL,
                    `relatedJamiiRawiId` TEXT,
                    `relatedNameArabic` TEXT NOT NULL,
                    `relatedNameEnglish` TEXT,
                    `relationType` TEXT NOT NULL,
                    `transmissionNoteArabic` TEXT,
                    `sourceReference` TEXT,
                    `relatedNarratorInternalId` INTEGER,
                    `sourceBookId` INTEGER,
                    `volumeNumber` TEXT,
                    `pageNumber` TEXT,
                    `sourceContentId` TEXT,
                    `contentHash` TEXT,
                    `importBatchId` INTEGER,
                    FOREIGN KEY(`narratorInternalId`) REFERENCES `jamii_narrators`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`relatedNarratorInternalId`) REFERENCES `jamii_narrators`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL,
                    FOREIGN KEY(`sourceBookId`) REFERENCES `jamii_sources`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL,
                    FOREIGN KEY(`importBatchId`) REFERENCES `jamii_import_batches`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO `jamii_teacher_student_relations_new` (
                    `id`, `narratorInternalId`, `jamiiRawiId`, `relatedJamiiRawiId`, `relatedNameArabic`,
                    `relatedNameEnglish`, `relationType`, `transmissionNoteArabic`, `sourceReference`,
                    `relatedNarratorInternalId`, `sourceBookId`, `volumeNumber`, `pageNumber`,
                    `sourceContentId`, `contentHash`, `importBatchId`
                )
                SELECT
                    `id`, `narratorInternalId`, `jamiiRawiId`, `relatedJamiiRawiId`, `relatedNameArabic`,
                    `relatedNameEnglish`, `relationType`, `transmissionNoteArabic`, `sourceReference`,
                    NULL, NULL, NULL, NULL,
                    NULL, NULL, NULL
                FROM `jamii_teacher_student_relations`
                """.trimIndent()
            )
            db.execSQL("DROP TABLE `jamii_teacher_student_relations`")
            db.execSQL("ALTER TABLE `jamii_teacher_student_relations_new` RENAME TO `jamii_teacher_student_relations`")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_jamii_teacher_student_relations_narratorInternalId_contentHash` ON `jamii_teacher_student_relations` (`narratorInternalId`, `contentHash`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_teacher_student_relations_narratorInternalId` ON `jamii_teacher_student_relations` (`narratorInternalId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_teacher_student_relations_jamiiRawiId` ON `jamii_teacher_student_relations` (`jamiiRawiId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_teacher_student_relations_relatedJamiiRawiId` ON `jamii_teacher_student_relations` (`relatedJamiiRawiId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_teacher_student_relations_relatedNarratorInternalId` ON `jamii_teacher_student_relations` (`relatedNarratorInternalId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_teacher_student_relations_relationType` ON `jamii_teacher_student_relations` (`relationType`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_teacher_student_relations_sourceBookId` ON `jamii_teacher_student_relations` (`sourceBookId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_teacher_student_relations_sourceContentId` ON `jamii_teacher_student_relations` (`sourceContentId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_teacher_student_relations_importBatchId` ON `jamii_teacher_student_relations` (`importBatchId`)")

            // 8. Rebuild jamii_transmission_evidence with source FK and contentHash dedupe index
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `jamii_transmission_evidence_new` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `narratorInternalId` INTEGER NOT NULL,
                    `jamiiRawiId` TEXT NOT NULL,
                    `sourceBookTitle` TEXT NOT NULL,
                    `authorName` TEXT NOT NULL,
                    `volumeNumber` TEXT,
                    `pageNumber` TEXT,
                    `hadithOrReferenceNumber` TEXT,
                    `originalContentSnippetArabic` TEXT,
                    `sourceContentId` TEXT,
                    `relatedJamiiRawiId` TEXT,
                    `transmissionType` TEXT,
                    `sourceBookId` INTEGER,
                    `editionNote` TEXT,
                    `contentHash` TEXT,
                    `importBatchId` INTEGER,
                    FOREIGN KEY(`narratorInternalId`) REFERENCES `jamii_narrators`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`sourceBookId`) REFERENCES `jamii_sources`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL,
                    FOREIGN KEY(`importBatchId`) REFERENCES `jamii_import_batches`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO `jamii_transmission_evidence_new` (
                    `id`, `narratorInternalId`, `jamiiRawiId`, `sourceBookTitle`, `authorName`,
                    `volumeNumber`, `pageNumber`, `hadithOrReferenceNumber`, `originalContentSnippetArabic`,
                    `sourceContentId`, `relatedJamiiRawiId`, `transmissionType`, `sourceBookId`,
                    `editionNote`, `contentHash`, `importBatchId`
                )
                SELECT
                    `id`, `narratorInternalId`, `jamiiRawiId`, `sourceBookTitle`, `authorName`,
                    `volumeNumber`, `pageNumber`, `hadithOrReferenceNumber`, `originalContentSnippetArabic`,
                    `sourceContentId`, NULL, NULL, NULL,
                    NULL, NULL, NULL
                FROM `jamii_transmission_evidence`
                """.trimIndent()
            )
            db.execSQL("DROP TABLE `jamii_transmission_evidence`")
            db.execSQL("ALTER TABLE `jamii_transmission_evidence_new` RENAME TO `jamii_transmission_evidence`")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_jamii_transmission_evidence_narratorInternalId_contentHash` ON `jamii_transmission_evidence` (`narratorInternalId`, `contentHash`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_transmission_evidence_narratorInternalId` ON `jamii_transmission_evidence` (`narratorInternalId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_transmission_evidence_jamiiRawiId` ON `jamii_transmission_evidence` (`jamiiRawiId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_transmission_evidence_relatedJamiiRawiId` ON `jamii_transmission_evidence` (`relatedJamiiRawiId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_transmission_evidence_sourceBookId` ON `jamii_transmission_evidence` (`sourceBookId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_transmission_evidence_sourceContentId` ON `jamii_transmission_evidence` (`sourceContentId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jamii_transmission_evidence_importBatchId` ON `jamii_transmission_evidence` (`importBatchId`)")
        }
    }

    /**
     * Additive Stage 2 migration (v6 -> v7) adding nullable `sourceUrl` provenance columns
     * to Al-Jāmiʿ source-linked tables without altering or recreating any Stage 1 table or data.
     */
    val MIGRATION_6_7 = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `jamii_sources` ADD COLUMN `sourceUrl` TEXT")
            db.execSQL("ALTER TABLE `jamii_narrator_alt_names` ADD COLUMN `sourceUrl` TEXT")
            db.execSQL("ALTER TABLE `jamii_narrator_attributes` ADD COLUMN `sourceUrl` TEXT")
            db.execSQL("ALTER TABLE `jamii_biographies` ADD COLUMN `sourceUrl` TEXT")
            db.execSQL("ALTER TABLE `jamii_vital_reports` ADD COLUMN `sourceUrl` TEXT")
            db.execSQL("ALTER TABLE `jamii_jarh_tadil` ADD COLUMN `sourceUrl` TEXT")
            db.execSQL("ALTER TABLE `jamii_teacher_student_relations` ADD COLUMN `sourceUrl` TEXT")
            db.execSQL("ALTER TABLE `jamii_transmission_evidence` ADD COLUMN `sourceUrl` TEXT")
        }
    }
}
