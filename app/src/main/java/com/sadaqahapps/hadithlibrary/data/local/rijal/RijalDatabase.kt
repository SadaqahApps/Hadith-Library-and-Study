package com.sadaqahapps.hadithlibrary.data.local.rijal

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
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
    version = 1,
    exportSchema = true
)
abstract class RijalDatabase : RoomDatabase() {

    abstract fun rijalDao(): RijalDao

    companion object {
        const val DATABASE_NAME = "rijal_supplement.db"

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

                    // Retrieve inserted source ID
                    val idCursor = db.query("SELECT last_insert_rowid()")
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
                    .addCallback(object : Callback() {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            super.onCreate(db)
                            ensureInitialSourcesSeeded(db)
                        }

                        override fun onOpen(db: SupportSQLiteDatabase) {
                            super.onOpen(db)
                            ensureInitialSourcesSeeded(db)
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
