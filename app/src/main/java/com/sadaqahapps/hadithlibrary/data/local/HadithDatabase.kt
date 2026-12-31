package com.sadaqahapps.hadithlibrary.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.sadaqahapps.hadithlibrary.data.local.dao.HadithDao
import com.sadaqahapps.hadithlibrary.data.local.dao.HadithKgDao
import com.sadaqahapps.hadithlibrary.data.local.dao.StudyDao
import com.sadaqahapps.hadithlibrary.data.local.entity.RecordIssueReportDao
import com.sadaqahapps.hadithlibrary.data.local.entity.RecordIssueReportEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.AdvancedDatabaseEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.BookEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.BookmarkEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.ChapterEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.CollectionEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.FolderHadithCrossRef
import com.sadaqahapps.hadithlibrary.data.local.entity.HadithEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.HadithFtsEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.KgAqwalEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.KgHadithEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.KgRawiEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.KgRawiRelationEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.KgSanadEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.KgSanadRawiEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.KgScholarEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.MemorisationProgressEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.NoteEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.QuizAttemptEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.StudyFolderEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.UserPreferencesEntity

@Database(
    entities = [
        CollectionEntity::class,
        BookEntity::class,
        ChapterEntity::class,
        HadithEntity::class,
        HadithFtsEntity::class,
        BookmarkEntity::class,
        NoteEntity::class,
        StudyFolderEntity::class,
        FolderHadithCrossRef::class,
        MemorisationProgressEntity::class,
        QuizAttemptEntity::class,
        UserPreferencesEntity::class,
        AdvancedDatabaseEntity::class,
        KgRawiEntity::class,
        KgScholarEntity::class,
        KgHadithEntity::class,
        KgSanadEntity::class,
        KgSanadRawiEntity::class,
        KgAqwalEntity::class,
        KgRawiRelationEntity::class,
        RecordIssueReportEntity::class
    ],
    version = 4,
    exportSchema = true
)
abstract class HadithDatabase : RoomDatabase() {
    abstract fun hadithDao(): HadithDao
    abstract fun studyDao(): StudyDao
    abstract fun hadithKgDao(): HadithKgDao
    abstract fun recordIssueReportDao(): RecordIssueReportDao

    companion object {
        const val HADITH_KG_SLUG = "emadjumaah-hadith-kg"
        const val HADITH_KG_REPO_URL = "https://huggingface.co/datasets/EmadJumaah/hadith-kg"
        const val HADITH_KG_DIRECT_DB_URL =
            "https://huggingface.co/datasets/EmadJumaah/hadith-kg/resolve/main/hadith-kg.db"

        @Volatile
        private var INSTANCE: HadithDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `kg_databases` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `slug` TEXT NOT NULL,
                        `nameEnglish` TEXT NOT NULL,
                        `nameArabic` TEXT,
                        `description` TEXT NOT NULL,
                        `repositoryUrl` TEXT NOT NULL,
                        `authorAttribution` TEXT NOT NULL,
                        `licenseInfo` TEXT NOT NULL,
                        `storageMode` TEXT NOT NULL,
                        `localFilePath` TEXT,
                        `fileSizeBytes` INTEGER NOT NULL,
                        `isInstalled` INTEGER NOT NULL,
                        `hadithCount` INTEGER NOT NULL,
                        `sanadCount` INTEGER NOT NULL,
                        `rawiCount` INTEGER NOT NULL,
                        `scholarCount` INTEGER NOT NULL,
                        `aqwalCount` INTEGER NOT NULL,
                        `schemaSummaryJson` TEXT,
                        `installedAtEpochMs` INTEGER
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_kg_databases_slug` ON `kg_databases` (`slug`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `kg_rawis` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `databaseId` INTEGER NOT NULL,
                        `externalId` TEXT NOT NULL,
                        `fullNameArabic` TEXT NOT NULL,
                        `arabicNameNormalized` TEXT NOT NULL,
                        `nameEnglish` TEXT,
                        `alternativeNames` TEXT,
                        `kunyah` TEXT,
                        `lineage` TEXT,
                        `birthDate` TEXT,
                        `deathDate` TEXT,
                        `generationTabaqa` TEXT,
                        `locationPlaces` TEXT,
                        `biographyArabic` TEXT,
                        `biographyEnglish` TEXT,
                        `familyInfo` TEXT,
                        `recordedGrade` TEXT,
                        `tadlisFlag` TEXT,
                        `ikhtilatFlag` TEXT,
                        `isStub` INTEGER NOT NULL,
                        `sourceReference` TEXT,
                        `extraFieldsJson` TEXT,
                        FOREIGN KEY(`databaseId`) REFERENCES `kg_databases`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_kg_rawis_databaseId_externalId` ON `kg_rawis` (`databaseId`, `externalId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_kg_rawis_databaseId` ON `kg_rawis` (`databaseId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_kg_rawis_arabicNameNormalized` ON `kg_rawis` (`arabicNameNormalized`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `kg_scholars` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `databaseId` INTEGER NOT NULL,
                        `externalId` TEXT NOT NULL,
                        `nameArabic` TEXT NOT NULL,
                        `nameEnglish` TEXT,
                        `deathDate` TEXT,
                        `biographicalNote` TEXT,
                        FOREIGN KEY(`databaseId`) REFERENCES `kg_databases`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_kg_scholars_databaseId_externalId` ON `kg_scholars` (`databaseId`, `externalId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_kg_scholars_databaseId` ON `kg_scholars` (`databaseId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `kg_hadiths` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `databaseId` INTEGER NOT NULL,
                        `externalId` TEXT NOT NULL,
                        `collectionNameArabic` TEXT,
                        `collectionNameEnglish` TEXT,
                        `hadithNumber` TEXT,
                        `bookTitle` TEXT,
                        `chapterTitle` TEXT,
                        `matnArabic` TEXT NOT NULL,
                        `arabicTextNormalized` TEXT NOT NULL,
                        `matnEnglish` TEXT,
                        `hadithGrading` TEXT,
                        `hadithGradingScholar` TEXT,
                        `hadithGradingSource` TEXT,
                        `sourceReference` TEXT,
                        FOREIGN KEY(`databaseId`) REFERENCES `kg_databases`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_kg_hadiths_databaseId_externalId` ON `kg_hadiths` (`databaseId`, `externalId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_kg_hadiths_databaseId` ON `kg_hadiths` (`databaseId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_kg_hadiths_arabicTextNormalized` ON `kg_hadiths` (`arabicTextNormalized`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `kg_sanads` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `databaseId` INTEGER NOT NULL,
                        `hadithId` INTEGER NOT NULL,
                        `externalId` TEXT NOT NULL,
                        `label` TEXT,
                        `chainLength` INTEGER NOT NULL,
                        `maxRank` INTEGER,
                        `recordedDirectionNote` TEXT,
                        FOREIGN KEY(`databaseId`) REFERENCES `kg_databases`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`hadithId`) REFERENCES `kg_hadiths`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_kg_sanads_databaseId_externalId` ON `kg_sanads` (`databaseId`, `externalId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_kg_sanads_hadithId` ON `kg_sanads` (`hadithId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `kg_sanad_rawis` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `databaseId` INTEGER NOT NULL,
                        `sanadId` INTEGER NOT NULL,
                        `position` INTEGER NOT NULL,
                        `rawiExternalId` TEXT,
                        `displayNameArabic` TEXT NOT NULL,
                        `displayNameEnglish` TEXT,
                        `transmissionPhraseArabic` TEXT,
                        `isUnmatched` INTEGER NOT NULL,
                        FOREIGN KEY(`sanadId`) REFERENCES `kg_sanads`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_kg_sanad_rawis_sanadId_position` ON `kg_sanad_rawis` (`sanadId`, `position`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_kg_sanad_rawis_rawiExternalId` ON `kg_sanad_rawis` (`rawiExternalId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `kg_aqwal` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `databaseId` INTEGER NOT NULL,
                        `externalId` TEXT,
                        `rawiExternalId` TEXT NOT NULL,
                        `scholarExternalId` TEXT,
                        `scholarNameArabic` TEXT NOT NULL,
                        `scholarNameEnglish` TEXT,
                        `statementArabic` TEXT NOT NULL,
                        `statementEnglishVerified` TEXT,
                        `sourceReference` TEXT,
                        `recordedEvaluation` TEXT,
                        FOREIGN KEY(`databaseId`) REFERENCES `kg_databases`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_kg_aqwal_databaseId` ON `kg_aqwal` (`databaseId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_kg_aqwal_rawiExternalId` ON `kg_aqwal` (`rawiExternalId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `kg_rawi_relations` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `databaseId` INTEGER NOT NULL,
                        `rawiExternalId` TEXT NOT NULL,
                        `relatedExternalId` TEXT,
                        `relatedNameArabic` TEXT NOT NULL,
                        `relatedNameEnglish` TEXT,
                        `relationType` TEXT NOT NULL,
                        FOREIGN KEY(`databaseId`) REFERENCES `kg_databases`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_kg_rawi_relations_databaseId_rawiExternalId` ON `kg_rawi_relations` (`databaseId`, `rawiExternalId`)")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `user_preferences` ADD COLUMN `hasAcknowledgedScholarlyDisclaimer` INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE `user_preferences` ADD COLUMN `scholarlyDisclaimerAcknowledgedAtEpochMs` INTEGER"
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `record_issue_reports` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `targetType` TEXT NOT NULL,
                        `databaseId` INTEGER NOT NULL,
                        `targetExternalId` TEXT NOT NULL,
                        `secondaryExternalId` TEXT,
                        `recordTitle` TEXT NOT NULL,
                        `issueCategory` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `submittedAtEpochMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_record_issue_reports_targetType` ON `record_issue_reports` (`targetType`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_record_issue_reports_targetExternalId` ON `record_issue_reports` (`targetExternalId`)")

                val nullableCols = listOf(
                    "originalBookId",
                    "pageNumber",
                    "editionNote",
                    "takhrijId",
                    "meaningGroupId",
                    "hadithTypeLabel",
                    "inBookReference",
                    "uscMsaReference",
                    "verifiedSunnahUrl",
                    "additionalReferencesJson"
                )
                nullableCols.forEach { col ->
                    db.execSQL("ALTER TABLE `kg_hadiths` ADD COLUMN `$col` TEXT DEFAULT NULL")
                }
            }
        }

        private val MIGRATIONS = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)

        private fun ensureCatalogSeeded(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                INSERT OR IGNORE INTO user_preferences
                (id, arabicFontSizeSp, englishFontSizeSp, arabicFontChoice, themePreference, showArabicDiacritics, readingLayout, hasAcknowledgedScholarlyDisclaimer, scholarlyDisclaimerAcknowledgedAtEpochMs)
                VALUES (1, 22.0, 15.5, 'CLASSIC_NASKH', 'LIGHT', 1, 'STACKED', 0, NULL)
                """.trimIndent()
            )
            // Register Hadith KG repository metadata ONLY (uninstalled, zero fabricated records).
            db.execSQL(
                """
                INSERT OR IGNORE INTO kg_databases (
                    slug, nameEnglish, nameArabic, description, repositoryUrl, authorAttribution,
                    licenseInfo, storageMode, localFilePath, fileSizeBytes, isInstalled,
                    hadithCount, sanadCount, rawiCount, scholarCount, aqwalCount,
                    schemaSummaryJson, installedAtEpochMs
                ) VALUES (
                    ?, ?, ?, ?, ?, ?,
                    ?, ?, NULL, 0, 0,
                    0, 0, 0, 0, 0,
                    NULL, NULL
                )
                """.trimIndent(),
                arrayOf<Any>(
                    HADITH_KG_SLUG,
                    "Hadith KG (Al-Jāmiʿ)",
                    "الجامع — رسم المعرفة الحديثي",
                    "Canonical relational Hadith Knowledge Graph containing classical Hadith collections, ordered Sanad transmission chains, narrator biographies (Ruwat), scholars/critics (A'lam), and entity-linked Jarḥ wa Taʿdīl evaluations (Aqwal). Download hadith-kg.db (~1.6 GB) or import a local SQLite/JSON package for offline research.",
                    HADITH_KG_REPO_URL,
                    "Emad Jumaah — Al-Jāmiʿ Hadith Knowledge Graph",
                    "CC-BY-4.0",
                    "EXTERNAL_SQLITE"
                )
            )
        }

        fun getInstance(context: Context): HadithDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    HadithDatabase::class.java,
                    "sadaqahapps_hadith_library.db"
                )
                    .addMigrations(*MIGRATIONS)
                    .addCallback(object : Callback() {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            super.onCreate(db)
                            ensureCatalogSeeded(db)
                        }

                        override fun onOpen(db: SupportSQLiteDatabase) {
                            super.onOpen(db)
                            ensureCatalogSeeded(db)
                        }
                    })
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
