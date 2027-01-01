package com.sadaqahapps.hadithlibrary.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Purely additive Room schema migrations for the main Hadith Library (Sunnah.com).
 * Preserves all existing tables, hadith primary keys, and user study data.
 */
object LibrarySchemaMigrations {
    val MIGRATION_7_8 = object : Migration(7, 8) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // collections — additive nullable Sunnah.com metadata columns
            db.execSQL("ALTER TABLE `collections` ADD COLUMN `sourceSlug` TEXT")
            db.execSQL("ALTER TABLE `collections` ADD COLUMN `sourceVersion` TEXT")
            db.execSQL("ALTER TABLE `collections` ADD COLUMN `shortIntroEnglish` TEXT")
            db.execSQL("ALTER TABLE `collections` ADD COLUMN `shortIntroArabic` TEXT")
            db.execSQL("ALTER TABLE `collections` ADD COLUMN `lastSyncedAtEpochMs` INTEGER")
            db.execSQL("ALTER TABLE `collections` ADD COLUMN `hasBooks` INTEGER")
            db.execSQL("ALTER TABLE `collections` ADD COLUMN `hasChapters` INTEGER")
            db.execSQL("ALTER TABLE `collections` ADD COLUMN `totalAvailableHadith` INTEGER")

            // books — additive nullable Sunnah.com range metadata columns
            db.execSQL("ALTER TABLE `books` ADD COLUMN `hadithStartNumber` INTEGER")
            db.execSQL("ALTER TABLE `books` ADD COLUMN `hadithEndNumber` INTEGER")
            db.execSQL("ALTER TABLE `books` ADD COLUMN `numberOfHadith` INTEGER")

            // chapters — additive nullable source ID and separate EN/AR metadata
            db.execSQL("ALTER TABLE `chapters` ADD COLUMN `sourceChapterId` TEXT")
            db.execSQL("ALTER TABLE `chapters` ADD COLUMN `chapterNumberEnglish` TEXT")
            db.execSQL("ALTER TABLE `chapters` ADD COLUMN `chapterNumberArabic` TEXT")
            db.execSQL("ALTER TABLE `chapters` ADD COLUMN `introEnglish` TEXT")
            db.execSQL("ALTER TABLE `chapters` ADD COLUMN `introArabic` TEXT")
            db.execSQL("ALTER TABLE `chapters` ADD COLUMN `endingEnglish` TEXT")
            db.execSQL("ALTER TABLE `chapters` ADD COLUMN `endingArabic` TEXT")
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_chapters_collectionId_bookId_sourceChapterId` " +
                    "ON `chapters` (`collectionId`, `bookId`, `sourceChapterId`)"
            )

            // hadiths — additive nullable URNs, raw HTML bodies, provenance URL, and sync timestamp
            db.execSQL("ALTER TABLE `hadiths` ADD COLUMN `englishUrn` INTEGER")
            db.execSQL("ALTER TABLE `hadiths` ADD COLUMN `arabicUrn` INTEGER")
            db.execSQL("ALTER TABLE `hadiths` ADD COLUMN `sourceChapterId` TEXT")
            db.execSQL("ALTER TABLE `hadiths` ADD COLUMN `rawArabicBody` TEXT")
            db.execSQL("ALTER TABLE `hadiths` ADD COLUMN `rawEnglishBody` TEXT")
            db.execSQL("ALTER TABLE `hadiths` ADD COLUMN `lastSyncedAtEpochMs` INTEGER")
            db.execSQL("ALTER TABLE `hadiths` ADD COLUMN `sourceUrl` TEXT")
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_hadiths_collectionId_bookId_hadithNumber` " +
                    "ON `hadiths` (`collectionId`, `bookId`, `hadithNumber`)"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_hadiths_englishUrn` ON `hadiths` (`englishUrn`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_hadiths_arabicUrn` ON `hadiths` (`arabicUrn`)")

            // hadith_grades — multi-grade preservation table linked to hadiths(id)
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `hadith_grades` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `hadithId` INTEGER NOT NULL,
                    `lang` TEXT NOT NULL,
                    `gradedBy` TEXT NOT NULL,
                    `grade` TEXT NOT NULL,
                    `sourceProvenance` TEXT,
                    `sortOrder` INTEGER NOT NULL,
                    FOREIGN KEY(`hadithId`) REFERENCES `hadiths`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_hadith_grades_hadithId` ON `hadith_grades` (`hadithId`)"
            )
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_hadith_grades_hadithId_lang_gradedBy_grade` " +
                    "ON `hadith_grades` (`hadithId`, `lang`, `gradedBy`, `grade`)"
            )
        }
    }
}
