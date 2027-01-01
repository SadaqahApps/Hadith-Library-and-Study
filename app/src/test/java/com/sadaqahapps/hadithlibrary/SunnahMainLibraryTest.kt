package com.sadaqahapps.hadithlibrary

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahAssetCheckResult
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundleInstaller
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahInstallState
import java.security.MessageDigest
import com.sadaqahapps.hadithlibrary.data.importexport.DatasetImportResult
import com.sadaqahapps.hadithlibrary.data.importexport.HadithDatasetImporter
import com.sadaqahapps.hadithlibrary.data.importexport.HtmlDisplaySanitizer
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundleBook
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundleChapter
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundleCollection
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundleCounts
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundleGrade
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundleHadith
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundlePayload
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahChunkManifest
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahChunkPartEntry
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahChunkedImporter
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahRefreshImporter
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import com.sadaqahapps.hadithlibrary.data.local.HadithDatabase
import com.sadaqahapps.hadithlibrary.data.local.entity.AdvancedDatabaseEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.BookEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.ChapterEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.CollectionEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.HadithEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiNarratorEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.KgRawiEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.MemorisationProgressEntity
import com.sadaqahapps.hadithlibrary.data.local.model.SearchFilter
import com.sadaqahapps.hadithlibrary.data.repository.HadithRepository
import com.sadaqahapps.hadithlibrary.data.search.ArabicTextNormalizer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

/**
 * Robolectric verification suite for the Sunnah.com Main Hadith Library (Room v7 -> v8,
 * non-destructive refresh, raw HTML preservation, multi-grades, and offline search).
 *
 * Uses synthetic fixture payloads strictly for automated testing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SunnahMainLibraryTest {

    private lateinit var context: Context
    private val tempDbFiles = mutableListOf<File>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        for (f in tempDbFiles) {
            f.delete()
            File("${f.path}-wal").delete()
            File("${f.path}-shm").delete()
        }
        tempDbFiles.clear()
    }

    private fun openFreshDb(name: String): HadithDatabase {
        val dbFile = context.getDatabasePath(name)
        dbFile.parentFile?.mkdirs()
        tempDbFiles.add(dbFile)
        return Room.databaseBuilder(context, HadithDatabase::class.java, name)
            .addMigrations(
                HadithDatabase.MIGRATION_1_2,
                HadithDatabase.MIGRATION_2_3,
                HadithDatabase.MIGRATION_3_4,
                HadithDatabase.MIGRATION_4_5,
                HadithDatabase.MIGRATION_5_6,
                HadithDatabase.MIGRATION_6_7,
                HadithDatabase.MIGRATION_7_8
            )
            .build()
    }

    @Test
    fun htmlDisplaySanitizer_cleansTagsAndEntitiesWhilePreservingArabicDiacriticsAndLigature() {
        val raw = "<p>إِنَّمَا الأَعْمَالُ بِالنِّيَّاتِ ﷺ &amp; <b>النِّيَّةُ</b><br/>السطر الثاني &#39;خير&#39;</p>"
        val clean = HtmlDisplaySanitizer.toPlainText(raw)
        assertNotNull(clean)
        assertTrue(clean!!.contains("إِنَّمَا"))
        assertTrue(clean.contains("ﷺ"))
        assertTrue(clean.contains("&"))
        assertTrue(clean.contains("'خير'"))
        assertTrue(!clean.contains("<p>"))
        assertTrue(!clean.contains("<b>"))
        assertTrue(!clean.contains("&amp;"))
    }

    @Test
    fun migration7To8_preservesAllExistingLibraryAndUserStudyRows() = runBlocking {
        val dbName = "sunnah_mig_7_8_${UUID.randomUUID()}.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()
        tempDbFiles.add(dbFile)

        // Create minimal v7 core library + user study tables directly (matching 7.json schema).
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(7) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `collections` (
                                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                                `slug` TEXT NOT NULL,
                                `nameEnglish` TEXT NOT NULL,
                                `nameArabic` TEXT,
                                `compiler` TEXT,
                                `description` TEXT,
                                `sourceAttribution` TEXT NOT NULL,
                                `licenseInfo` TEXT NOT NULL,
                                `totalHadithCount` INTEGER NOT NULL,
                                `importedAtEpochMs` INTEGER NOT NULL
                            )
                            """.trimIndent()
                        )
                        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_collections_slug` ON `collections` (`slug`)")
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `books` (
                                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                                `collectionId` INTEGER NOT NULL,
                                `bookNumber` TEXT NOT NULL,
                                `titleEnglish` TEXT NOT NULL,
                                `titleArabic` TEXT,
                                `sortOrder` INTEGER NOT NULL,
                                FOREIGN KEY(`collectionId`) REFERENCES `collections`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                            )
                            """.trimIndent()
                        )
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_books_collectionId_bookNumber` ON `books` (`collectionId`, `bookNumber`)")
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `chapters` (
                                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                                `collectionId` INTEGER NOT NULL,
                                `bookId` INTEGER NOT NULL,
                                `chapterNumber` TEXT,
                                `titleEnglish` TEXT NOT NULL,
                                `titleArabic` TEXT,
                                `sortOrder` INTEGER NOT NULL,
                                FOREIGN KEY(`collectionId`) REFERENCES `collections`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                                FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                            )
                            """.trimIndent()
                        )
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_chapters_collectionId` ON `chapters` (`collectionId`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_chapters_bookId_sortOrder` ON `chapters` (`bookId`, `sortOrder`)")
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `hadiths` (
                                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                                `collectionId` INTEGER NOT NULL,
                                `bookId` INTEGER NOT NULL,
                                `chapterId` INTEGER,
                                `hadithNumber` TEXT NOT NULL,
                                `collectionReference` TEXT,
                                `arabicText` TEXT,
                                `arabicTextNormalized` TEXT,
                                `englishText` TEXT,
                                `narrator` TEXT,
                                `topics` TEXT,
                                `grading` TEXT,
                                `gradingScholar` TEXT,
                                `sourceProvenance` TEXT,
                                `sortOrder` INTEGER NOT NULL,
                                FOREIGN KEY(`collectionId`) REFERENCES `collections`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                                FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                                FOREIGN KEY(`chapterId`) REFERENCES `chapters`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                            )
                            """.trimIndent()
                        )
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_hadiths_collectionId_sortOrder` ON `hadiths` (`collectionId`, `sortOrder`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_hadiths_bookId_sortOrder` ON `hadiths` (`bookId`, `sortOrder`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_hadiths_chapterId` ON `hadiths` (`chapterId`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_hadiths_hadithNumber` ON `hadiths` (`hadithNumber`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_hadiths_narrator` ON `hadiths` (`narrator`)")
                        db.execSQL(
                            """
                            CREATE VIRTUAL TABLE IF NOT EXISTS `hadiths_fts` USING FTS4(
                                `hadithNumber` TEXT NOT NULL,
                                `collectionReference` TEXT,
                                `arabicText` TEXT,
                                `arabicTextNormalized` TEXT,
                                `englishText` TEXT,
                                `narrator` TEXT,
                                `topics` TEXT,
                                content=`hadiths`
                            )
                            """.trimIndent()
                        )
                        db.execSQL("CREATE TABLE IF NOT EXISTS `bookmarks` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `hadithId` INTEGER NOT NULL, `createdAtEpochMs` INTEGER NOT NULL, FOREIGN KEY(`hadithId`) REFERENCES `hadiths`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
                        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_bookmarks_hadithId` ON `bookmarks` (`hadithId`)")
                        db.execSQL("INSERT INTO collections VALUES (1, 'bukhari', 'Sahih al-Bukhari', 'صحيح البخاري', NULL, NULL, 'Sunnah.com', 'Rights retained', 1, 1000)")
                        db.execSQL("INSERT INTO books VALUES (1, 1, 'introduction', 'Introduction', 'مقدمة', 0)")
                        db.execSQL("INSERT INTO chapters VALUES (1, 1, 1, '1', 'Revelation', 'الوحي', 0)")
                        db.execSQL("INSERT INTO hadiths VALUES (42, 1, 1, 1, '1', 'Bukhari 1', 'إنما الأعمال بالنيات', 'انما الاعمال بالنيات', 'Actions are by intentions', NULL, NULL, 'Sahih', 'Al-Albani', 'Sunnah.com', 0)")
                        db.execSQL("INSERT INTO bookmarks VALUES (1, 42, 2000)")
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        helper.writableDatabase.use { db ->
            val v7 = db.version
            assertEquals(7, v7)
            HadithDatabase.MIGRATION_7_8.migrate(db)
            db.query("SELECT id, rawArabicBody, englishUrn FROM hadiths WHERE id = 42").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(42L, cursor.getLong(0))
                assertTrue(cursor.isNull(1))
                assertTrue(cursor.isNull(2))
            }
            db.query("SELECT hadithId FROM bookmarks").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(42L, cursor.getLong(0))
            }
            db.query("SELECT name FROM sqlite_master WHERE type='table' AND name='hadith_grades'").use { cursor ->
                assertTrue(cursor.moveToFirst())
            }
        }
    }

    @Test
    fun fullImport_repeatIdempotency_monthlyRefreshPreservesStudyDataAndExactIds() = runBlocking {
        val db = openFreshDb("sunnah_refresh_${UUID.randomUUID()}.db")
        try {
            val importer = SunnahRefreshImporter(db)
            val repository = HadithRepository(db)

            val v1Bundle = SunnahBundlePayload(
                format = "sunnah_bundle",
                schemaVersion = 1,
                source = "sunnah.com",
                sourceVersion = "2027.01.01",
                generatedAtUtc = "2027-01-01T00:00:00Z",
                generatedAtEpochMs = 1_700_000_000_000L,
                collections = listOf(
                    SunnahBundleCollection(
                        slug = "bukhari",
                        nameEnglish = "Sahih al-Bukhari",
                        nameArabic = "صحيح البخاري",
                        shortIntroEnglish = "Compiled by Imam al-Bukhari.",
                        hasBooks = true,
                        hasChapters = true,
                        totalHadithCount = 3,
                        totalAvailableHadith = 7563,
                        books = listOf(
                            SunnahBundleBook(
                                bookNumber = "introduction",
                                titleEnglish = "Introduction",
                                titleArabic = "مقدمة",
                                hadithStartNumber = 1,
                                hadithEndNumber = 1,
                                numberOfHadith = 1,
                                sortOrder = 0,
                                chapters = listOf(
                                    SunnahBundleChapter(
                                        sourceChapterId = "1.00",
                                        chapterNumberEnglish = "1",
                                        chapterNumberArabic = "1أ",
                                        titleEnglish = "How Revelation Began",
                                        titleArabic = "كيف كان بدء الوحي",
                                        introEnglish = "Opening chapter intro.",
                                        endingEnglish = "Opening chapter ending.",
                                        sortOrder = 0
                                    )
                                ),
                                hadiths = listOf(
                                    SunnahBundleHadith(
                                        hadithNumber = "1",
                                        sourceChapterId = "1.00",
                                        collectionReference = "Sahih al-Bukhari 1",
                                        englishUrn = 1L,
                                        arabicUrn = 10001L,
                                        rawArabicBody = "<p>إِنَّمَا الأَعْمَالُ بِالنِّيَّاتِ &amp; وَإِنَّمَا لِكُلِّ امْرِئٍ مَا نَوَى</p>",
                                        rawEnglishBody = "<p>Actions are <b>judged</b> by intentions.</p>",
                                        sourceUrl = "https://sunnah.com/bukhari:1",
                                        sortOrder = 0,
                                        grades = listOf(
                                            SunnahBundleGrade("en", "Al-Albani", "Sahih", sortOrder = 0),
                                            SunnahBundleGrade("en", "Darussalam", "Sahih", sortOrder = 1)
                                        )
                                    )
                                )
                            ),
                            SunnahBundleBook(
                                bookNumber = "8b",
                                titleEnglish = "Sutra of the Worshipper",
                                titleArabic = "كتاب السترة",
                                hadithStartNumber = 6924,
                                hadithEndNumber = 6926,
                                numberOfHadith = 2,
                                sortOrder = 1,
                                chapters = emptyList(), // Chapterless book
                                hadiths = listOf(
                                    SunnahBundleHadith(
                                        hadithNumber = "6924, 6925",
                                        sourceChapterId = null, // Chapterless hadith
                                        collectionReference = "Sahih al-Bukhari 6924, 6925",
                                        englishUrn = 6924L,
                                        arabicUrn = 16924L,
                                        rawArabicBody = "<p>حديث مدمج عن الصلاة والسترة</p>",
                                        rawEnglishBody = "<p>Combined report on prayer sutra.</p>",
                                        sourceUrl = "https://sunnah.com/bukhari:6924",
                                        sortOrder = 1,
                                        grades = emptyList()
                                    ),
                                    SunnahBundleHadith(
                                        hadithNumber = "6926",
                                        sourceChapterId = null,
                                        collectionReference = "Sahih al-Bukhari 6926",
                                        englishUrn = 6926L,
                                        arabicUrn = 16926L,
                                        rawArabicBody = "<p>حديث ثالث</p>",
                                        rawEnglishBody = "<p>Third hadith kept in DB even if omitted later.</p>",
                                        sourceUrl = "https://sunnah.com/bukhari:6926",
                                        sortOrder = 2,
                                        grades = emptyList()
                                    )
                                )
                            )
                        )
                    )
                )
            )

            // 1. Initial full import
            val report1 = importer.importBundle(v1Bundle)
            assertEquals(1, report1.collectionsInserted)
            assertEquals(2, report1.booksInserted)
            assertEquals(1, report1.chaptersInserted)
            assertEquals(3, report1.hadithsInserted)
            assertEquals(2, report1.gradesWritten)

            val h1 = db.hadithDao().getHadithByNaturalKey(
                collectionId = db.hadithDao().getCollectionBySlug("bukhari")!!.id,
                bookId = db.hadithDao().getBookByNaturalKey(1L, "introduction")!!.id,
                hadithNumber = "1"
            )!!
            val originalId = h1.id

            // Raw HTML preserved untouched; display text cleaned
            assertEquals("<p>Actions are <b>judged</b> by intentions.</p>", h1.rawEnglishBody)
            assertEquals("Actions are judged by intentions.", h1.englishText)
            assertEquals("<p>إِنَّمَا الأَعْمَالُ بِالنِّيَّاتِ &amp; وَإِنَّمَا لِكُلِّ امْرِئٍ مَا نَوَى</p>", h1.rawArabicBody)
            assertTrue(h1.arabicText!!.contains("إِنَّمَا"))
            assertTrue(h1.arabicText.contains("&"))
            assertTrue(!h1.arabicText.contains("<p>"))
            assertEquals("1", db.hadithDao().getChapterBySourceId(1L, 1L, "1.00")!!.chapterNumberEnglish)
            assertEquals("1أ", db.hadithDao().getChapterBySourceId(1L, 1L, "1.00")!!.chapterNumberArabic)
            assertEquals(2, db.hadithGradeDao().getGradesForHadith(originalId).size)

            // Attach ALL 5 user study tables to hadith #1
            repository.setBookmarked(originalId, true)
            repository.saveNote(originalId, "Sincerity", "Foundation of all deeds.")
            val folderId = repository.createFolder("Core Fiqh", "Essential traditions", null)
            repository.addHadithToFolder(folderId, originalId)
            repository.updateMemorisationEntity(
                MemorisationProgressEntity(
                    hadithId = originalId,
                    difficultyPercent = 50,
                    repetitionsCompleted = 3,
                    isMastered = false
                )
            )

            // 2. Repeat import idempotency
            val reportRepeat = importer.importBundle(v1Bundle)
            assertEquals(0, reportRepeat.hadithsInserted)
            assertEquals(0, reportRepeat.hadithsUpdated)
            assertEquals(3, reportRepeat.hadithsUnchanged)
            assertEquals(3, db.hadithDao().getTotalHadithCountSnapshot())

            // 3. Monthly refresh updating text & grades while omitting hadith 6926
            val v2Bundle = v1Bundle.copy(
                sourceVersion = "2027.02.01",
                generatedAtEpochMs = 1_702_600_000_000L,
                collections = listOf(
                    v1Bundle.collections.first().copy(
                        books = listOf(
                            v1Bundle.collections.first().books[0].copy(
                                hadiths = listOf(
                                    v1Bundle.collections.first().books[0].hadiths.first().copy(
                                        rawEnglishBody = "<p>Actions are <b>judged solely</b> by intentions.</p>",
                                        grades = listOf(
                                            SunnahBundleGrade("en", "Al-Albani", "Sahih", sortOrder = 0),
                                            SunnahBundleGrade("en", "Darussalam", "Sahih", sortOrder = 1),
                                            SunnahBundleGrade("ar", "محقق", "صحيح", sortOrder = 2)
                                        )
                                    )
                                )
                            ),
                            v1Bundle.collections.first().books[1].copy(
                                hadiths = listOf(v1Bundle.collections.first().books[1].hadiths.first())
                            )
                        )
                    )
                )
            )

            val reportRefresh = importer.importBundle(v2Bundle)
            assertEquals(0, reportRefresh.hadithsInserted)
            // Both hadiths present in v2 updated (h1 text + grades + provenance; h6924 provenance bumped to 2027.02.01).
            assertEquals(2, reportRefresh.hadithsUpdated)
            assertEquals(0, reportRefresh.hadithsUnchanged)
            assertEquals(1, reportRefresh.missingFromBundleHadithIds.size)
            // Missing hadith is REPORTED, never deleted!
            assertEquals(3, db.hadithDao().getTotalHadithCountSnapshot())

            val refreshedH1 = db.hadithDao().getHadithEntityById(originalId)!!
            assertEquals(originalId, refreshedH1.id)
            assertEquals("Actions are judged solely by intentions.", refreshedH1.englishText)
            assertEquals(3, db.hadithGradeDao().getGradesForHadith(originalId).size)

            // Verify ALL 5 user study tables survived untouched!
            assertEquals(1, repository.observeBookmarkedHadiths().first().size)
            assertEquals(1, repository.observeNotesForHadith(originalId).first().size)
            assertEquals(1, repository.observeAllFolders().first().size)
            assertEquals(1, repository.observeHadithsInFolder(folderId).first().size)
            val mem = repository.observeMemorisationProgress(originalId).first()
            assertNotNull(mem)
            assertEquals(50, mem!!.difficultyPercent)

            // 4. Offline Arabic, English, hadith #, reference, and chapter-filtered search
            val ch1Id = db.hadithDao().getChapterBySourceId(1L, 1L, "1.00")!!.id
            val arabicRes = repository.searchHadiths(SearchFilter(query = "الاعمال بالنيات"))
            assertTrue(arabicRes.any { it.hadith.id == originalId })

            val englishRes = repository.searchHadiths(SearchFilter(query = "solely by intentions", chapterId = ch1Id))
            assertEquals(1, englishRes.size)
            assertEquals(originalId, englishRes.first().hadith.id)

            val combinedNumRes = repository.searchHadiths(SearchFilter(query = "6924, 6925"))
            assertEquals(1, combinedNumRes.size)
            assertNull(combinedNumRes.first().hadith.chapterId)
        } finally {
            db.close()
        }
    }

    @Test
    fun datasetImporter_delegatesSunnahBundleJson() = runBlocking {
        val db = openFreshDb("sunnah_delegate_${UUID.randomUUID()}.db")
        try {
            val importer = HadithDatasetImporter(context, db)
            val rawJson = """
                {
                  "format": "sunnah_bundle",
                  "schemaVersion": 1,
                  "source": "sunnah.com",
                  "sourceVersion": "2027.01.15",
                  "collections": [
                    {
                      "slug": "nawawi40",
                      "nameEnglish": "40 Hadith Nawawi",
                      "nameArabic": "الأربعون النووية",
                      "hasBooks": true,
                      "hasChapters": false,
                      "books": [
                        {
                          "bookNumber": "1",
                          "titleEnglish": "Forty Hadith",
                          "chapters": [],
                          "hadiths": [
                            {
                              "hadithNumber": "1",
                              "rawArabicBody": "<p>إنما الأعمال بالنيات</p>",
                              "rawEnglishBody": "<p>Actions are but by intentions.</p>",
                              "grades": []
                            }
                          ]
                        }
                      ]
                    }
                  ]
                }
            """.trimIndent()
            val result = importer.importFromJsonString(rawJson)
            assertTrue(result is DatasetImportResult.Success)
            assertEquals(1, (result as DatasetImportResult.Success).hadithCount)
            assertNotNull(db.hadithDao().getCollectionBySlug("nawawi40"))
        } finally {
            db.close()
        }
    }

    @Test
    fun bundleInstaller_returnsNoAssetWhenUnbundled_verifiesSha256AndRejectsTampering() = runBlocking {
        val db = openFreshDb("sunnah_installer_${UUID.randomUUID()}.db")
        try {
            val validBundleJson = """
                {
                  "format": "sunnah_bundle",
                  "schemaVersion": 1,
                  "source": "sunnah.com",
                  "sourceVersion": "2027.03.01",
                  "collections": [
                    {
                      "slug": "nawawi40",
                      "nameEnglish": "40 Hadith Nawawi",
                      "nameArabic": "الأربعون النووية",
                      "hasBooks": true,
                      "hasChapters": false,
                      "books": [
                        {
                          "bookNumber": "1",
                          "titleEnglish": "Forty Hadith",
                          "chapters": [],
                          "hadiths": [
                            {
                              "hadithNumber": "1",
                              "rawArabicBody": "<p>إنما الأعمال بالنيات</p>",
                              "rawEnglishBody": "<p>Actions are by intentions.</p>",
                              "grades": []
                            }
                          ]
                        }
                      ]
                    }
                  ]
                }
            """.trimIndent()
            val validBytes = validBundleJson.toByteArray(Charsets.UTF_8)
            val validSha = MessageDigest.getInstance("SHA-256")
                .digest(validBytes)
                .joinToString("") { "%02x".format(it) }

            val manifestJson = """
                {
                  "schemaVersion": 1,
                  "source": "sunnah.com",
                  "sourceVersion": "2027.03.01",
                  "generatedAtUtc": "2027-03-01T03:00:00Z",
                  "bundleFile": "sunnah_bundle_2027.03.01.json",
                  "bundleSha256": "$validSha",
                  "bundleSizeBytes": ${validBytes.size},
                  "counts": { "collections": 1, "books": 1, "chapters": 0, "hadiths": 1, "grades": 0 },
                  "attribution": "Sunnah.com API v1"
                }
            """.trimIndent()

            // 1. Tampered payload MUST fail checksum check without inserting anything into Room.
            val badInstaller = SunnahBundleInstaller(
                context = context,
                database = db,
                fetchText = { manifestJson },
                downloadToFile = { _, target, onProgress ->
                    val tampered = "{}".toByteArray(Charsets.UTF_8)
                    target.writeBytes(tampered)
                    onProgress(tampered.size.toLong(), tampered.size.toLong())
                },
                assetDir = "sunnah_unbundled_test"
            )
            assertEquals(SunnahAssetCheckResult.NoBundledAsset, badInstaller.installBundledAssetIfPresent())
            val failedResult = badInstaller.downloadAndInstallFromManifestUrl(
                "https://github.com/example/hadith/releases/download/sunnah-data-latest/manifest.json"
            )
            assertTrue(failedResult.isFailure)
            assertTrue(badInstaller.state.value is SunnahInstallState.Error)
            assertEquals(0, db.hadithDao().getTotalHadithCountSnapshot())

            // 2. Valid payload passes SHA-256 check, streams into Room, and saves manifest URL.
            val goodInstaller = SunnahBundleInstaller(
                context = context,
                database = db,
                fetchText = { manifestJson },
                downloadToFile = { _, target, onProgress ->
                    target.writeBytes(validBytes)
                    onProgress(validBytes.size.toLong(), validBytes.size.toLong())
                }
            )
            val manifestUrl = "https://github.com/example/hadith/releases/download/sunnah-data-latest/manifest.json"
            val okResult = goodInstaller.downloadAndInstallFromManifestUrl(manifestUrl)
            assertTrue(okResult.isSuccess)
            assertEquals(1, okResult.getOrThrow().hadithsInserted)
            assertEquals(1, db.hadithDao().getTotalHadithCountSnapshot())
            assertEquals(manifestUrl, goodInstaller.getSavedManifestUrl())
            assertEquals("2027.03.01", goodInstaller.getLastInstalledVersion())
        } finally {
            db.close()
        }
    }

    @Test
    fun sharedNumbers_missingNumberWithUrn_andCanonicalChapterId_arePreservedAndLinked() = runBlocking {
        val db = openFreshDb("sunnah_identity_${UUID.randomUUID()}.db")
        try {
            val importer = SunnahRefreshImporter(db)
            val bundle = SunnahBundlePayload(
                format = "sunnah_bundle",
                schemaVersion = 1,
                source = "sunnah.com",
                sourceVersion = "2027.01.01",
                generatedAtUtc = "2027-01-01T00:00:00Z",
                generatedAtEpochMs = 1_700_000_000_000L,
                collections = listOf(
                    SunnahBundleCollection(
                        slug = "mishkat",
                        nameEnglish = "Mishkat al-Masabih",
                        nameArabic = "مشكاة المصابيح",
                        hasBooks = true,
                        hasChapters = true,
                        totalHadithCount = 4,
                        books = listOf(
                            SunnahBundleBook(
                                bookNumber = "1",
                                titleEnglish = "Faith",
                                titleArabic = "كتاب الإيمان",
                                sortOrder = 0,
                                chapters = listOf(
                                    SunnahBundleChapter(
                                        sourceChapterId = "1.00",
                                        chapterNumberEnglish = "1",
                                        titleEnglish = "Belief",
                                        sortOrder = 0
                                    )
                                ),
                                hadiths = listOf(
                                    // Two distinct narrations sharing hadithNumber "42" with distinct URNs
                                    SunnahBundleHadith(
                                        hadithNumber = "42",
                                        sourceChapterId = "1", // Format difference vs "1.00"
                                        englishUrn = 100L,
                                        arabicUrn = 1000L,
                                        rawArabicBody = "<p>رواية أولى</p>",
                                        rawEnglishBody = "<p>First narration numbered 42.</p>",
                                        sortOrder = 0
                                    ),
                                    SunnahBundleHadith(
                                        hadithNumber = "42",
                                        sourceChapterId = "0.00", // Sentinel zero -> unlinked, raw preserved
                                        englishUrn = 101L,
                                        arabicUrn = 1001L,
                                        rawArabicBody = "<p>رواية ثانية</p>",
                                        rawEnglishBody = "<p>Second distinct narration numbered 42.</p>",
                                        sortOrder = 1
                                    ),
                                    // Missing hadithNumber with valid URN -> preserved without synthetic number
                                    SunnahBundleHadith(
                                        hadithNumber = "",
                                        sourceChapterId = "1.00",
                                        englishUrn = 200L,
                                        arabicUrn = 2000L,
                                        rawArabicBody = "<p>حديث بلا رقم</p>",
                                        rawEnglishBody = "<p>Hadith missing displayed number but carrying URN.</p>",
                                        sourceUrl = "https://sunnah.com/urn/200",
                                        sortOrder = 2
                                    ),
                                    // Missing both hadithNumber and URN -> rejected as conflict
                                    SunnahBundleHadith(
                                        hadithNumber = "",
                                        sourceChapterId = null,
                                        englishUrn = null,
                                        arabicUrn = null,
                                        rawArabicBody = "<p>مجهول</p>",
                                        rawEnglishBody = "<p>Unidentifiable.</p>",
                                        sortOrder = 3
                                    )
                                )
                            )
                        )
                    )
                )
            )

            val initialReport = importer.importBundle(bundle)
            assertEquals(3, initialReport.hadithsInserted)
            assertEquals(1, initialReport.conflicts.size)
            assertTrue(initialReport.warnings.any { it.contains("empty hadithNumber via URN") })
            assertTrue(initialReport.warnings.any { it.contains("exact decimal equivalence") })
            assertTrue(initialReport.warnings.any { it.contains("sentinel sourceChapterId '0.00'") })
            assertEquals(3, db.hadithDao().getTotalHadithCountSnapshot())

            val colId = db.hadithDao().getCollectionBySlug("mishkat")!!.id
            val bookId = db.hadithDao().getBookByNaturalKey(colId, "1")!!.id
            val chapterId = db.hadithDao().getChapterBySourceId(colId, bookId, "1.00")!!.id

            val first42 = db.hadithDao().getHadithByUrn(colId, 100L, 1000L)!!
            val second42 = db.hadithDao().getHadithByUrn(colId, 101L, 1001L)!!
            val missingNum = db.hadithDao().getHadithByUrn(colId, 200L, 2000L)!!

            assertTrue(first42.id != second42.id)
            assertEquals("First narration numbered 42.", first42.englishText)
            assertEquals("Second distinct narration numbered 42.", second42.englishText)
            assertEquals(chapterId, first42.chapterId)
            assertEquals("1", first42.sourceChapterId) // Raw string preserved untouched
            assertNull(second42.chapterId)
            assertEquals("0.00", second42.sourceChapterId) // Raw sentinel preserved untouched
            assertEquals("", missingNum.hadithNumber) // Never invented
            assertEquals(chapterId, missingNum.chapterId)

            // Re-importing updated text for only second narration must NOT touch first narration
            val refreshBundle = bundle.copy(
                sourceVersion = "2027.02.01",
                collections = listOf(
                    bundle.collections.first().copy(
                        books = listOf(
                            bundle.collections.first().books.first().copy(
                                hadiths = listOf(
                                    bundle.collections.first().books.first().hadiths[0],
                                    bundle.collections.first().books.first().hadiths[1].copy(
                                        rawEnglishBody = "<p>Second narration updated.</p>"
                                    ),
                                    bundle.collections.first().books.first().hadiths[2]
                                )
                            )
                        )
                    )
                )
            )
            val refreshReport = importer.importBundle(refreshBundle)
            assertEquals(0, refreshReport.hadithsInserted)
            assertEquals(3, db.hadithDao().getTotalHadithCountSnapshot())
            assertEquals("First narration numbered 42.", db.hadithDao().getHadithByUrn(colId, 100L, 1000L)!!.englishText)
            assertEquals("Second narration updated.", db.hadithDao().getHadithByUrn(colId, 101L, 1001L)!!.englishText)
            assertEquals("", db.hadithDao().getHadithByUrn(colId, 200L, 2000L)!!.hadithNumber)
        } finally {
            db.close()
        }
    }

    @Test
    fun chapterlessBooks_shamailFortyQudsi40_preserveSourceChapterIdAndAllowDirectBookAccess() = runBlocking {
        val db = openFreshDb("sunnah_chapterless_${UUID.randomUUID()}.db")
        try {
            val importer = SunnahRefreshImporter(db)
            val repository = HadithRepository(db)

            fun buildChapterlessCollection(
                slug: String,
                title: String,
                count: Int,
                baseUrn: Long
            ): SunnahBundleCollection = SunnahBundleCollection(
                slug = slug,
                nameEnglish = title,
                hasBooks = true,
                hasChapters = false,
                totalHadithCount = count,
                books = listOf(
                    SunnahBundleBook(
                        bookNumber = "1",
                        titleEnglish = title,
                        sortOrder = 0,
                        chapters = emptyList(),
                        hadiths = (1..count).map { idx ->
                            SunnahBundleHadith(
                                hadithNumber = idx.toString(),
                                sourceChapterId = if (idx % 2 == 1) "1.00" else "56.00",
                                englishUrn = baseUrn + idx,
                                arabicUrn = baseUrn + 10_000L + idx,
                                rawArabicBody = "<p>حديث $idx</p>",
                                rawEnglishBody = "<p>$slug hadith $idx</p>",
                                sortOrder = idx - 1
                            )
                        }
                    )
                )
            )

            val bundle = SunnahBundlePayload(
                format = "sunnah_bundle",
                schemaVersion = 1,
                source = "sunnah.com",
                sourceVersion = "2027.01.01",
                generatedAtUtc = "2027-01-01T00:00:00Z",
                generatedAtEpochMs = 1_700_000_000_000L,
                collections = listOf(
                    buildChapterlessCollection("shamail", "Ash-Shama'il Al-Muhammadiyah", 402, 500_000L),
                    buildChapterlessCollection("forty", "40 Hadith an-Nawawi", 40, 600_000L),
                    buildChapterlessCollection("qudsi40", "40 Hadith Qudsi", 40, 700_000L)
                )
            )

            val report = importer.importBundle(bundle)
            assertEquals(3, report.collectionsInserted)
            assertEquals(3, report.booksInserted)
            assertEquals(0, report.chaptersInserted) // No fabricated chapters
            assertEquals(482, report.hadithsInserted)
            assertEquals(0, report.conflicts.size)
            assertEquals(482, report.warnings.count { it.contains("chapterless book has zero chapter records") })
            assertEquals(482, db.hadithDao().getTotalHadithCountSnapshot())

            for ((slug, expectedCount) in listOf("shamail" to 402, "forty" to 40, "qudsi40" to 40)) {
                val col = db.hadithDao().getCollectionBySlug(slug)!!
                val books = repository.observeBooksForCollection(col.id).first()
                assertEquals(1, books.size)
                val book = books.first()
                assertTrue(repository.observeChaptersForBook(book.id).first().isEmpty())

                // Accessible directly under the parent book without any chapter record.
                val bookHadiths = repository.getHadithsForBookPaged(book.id, chapterId = null, limit = 500, offset = 0)
                assertEquals(expectedCount, bookHadiths.size)
                assertTrue(bookHadiths.all { it.chapterId == null })

                val firstEntity = db.hadithDao().getHadithEntityById(bookHadiths.first().id)!!
                val secondEntity = db.hadithDao().getHadithEntityById(bookHadiths[1].id)!!
                assertEquals("1.00", firstEntity.sourceChapterId)
                assertEquals("56.00", secondEntity.sourceChapterId)
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun chunkedImporter_verifiesManifest_splitsBooks_rejectsTampering_andResumesSafely() = runBlocking {
        val db = openFreshDb("sunnah_chunked_${UUID.randomUUID()}.db")
        val chunkDir = File(context.cacheDir, "sunnah_chunk_test_${UUID.randomUUID()}").apply { mkdirs() }
        val jsonFmt = Json { encodeDefaults = true }
        try {
            val manifestId = "a".repeat(64)
            fun sha256(file: File): String = SunnahBundleInstaller.sha256Hex(file)

            // Part 1 contains Bukhari Book 1 chapters + hadith #1, plus collections 2..15.
            val part1Collections = mutableListOf(
                SunnahBundleCollection(
                    slug = "bukhari",
                    nameEnglish = "Sahih al-Bukhari",
                    hasBooks = true,
                    hasChapters = true,
                    totalHadithCount = 2,
                    books = listOf(
                        SunnahBundleBook(
                            bookNumber = "1",
                            titleEnglish = "Revelation",
                            sortOrder = 0,
                            chapters = listOf(
                                SunnahBundleChapter(
                                    sourceChapterId = "1.00",
                                    chapterNumberEnglish = "1",
                                    titleEnglish = "How Revelation Began",
                                    sortOrder = 0
                                )
                            ),
                            hadiths = listOf(
                                SunnahBundleHadith(
                                    hadithNumber = "1",
                                    sourceChapterId = "1.00",
                                    englishUrn = 1L,
                                    arabicUrn = 10001L,
                                    rawArabicBody = "<p>إنما الأعمال بالنيات</p>",
                                    rawEnglishBody = "<p>Actions are by intentions.</p>",
                                    sortOrder = 0,
                                    grades = listOf(SunnahBundleGrade("en", "Al-Albani", "Sahih"))
                                )
                            )
                        )
                    )
                )
            )
            for (idx in 2..15) {
                part1Collections.add(
                    SunnahBundleCollection(
                        slug = "col_$idx",
                        nameEnglish = "Collection $idx",
                        hasBooks = true,
                        hasChapters = false,
                        totalHadithCount = 1,
                        books = listOf(
                            SunnahBundleBook(
                                bookNumber = "1",
                                titleEnglish = "Book $idx",
                                chapters = emptyList(),
                                hadiths = listOf(
                                    SunnahBundleHadith(
                                        hadithNumber = "1",
                                        sourceChapterId = "1.00",
                                        englishUrn = idx * 100L,
                                        rawArabicBody = "<p>حديث $idx</p>",
                                        rawEnglishBody = "<p>Hadith $idx</p>"
                                    )
                                )
                            )
                        )
                    )
                )
            }

            // Part 2 contains Bukhari Book 1 hadith #2 WITHOUT repeating chapters (split book!),
            // plus collections 16..29.
            val part2Collections = mutableListOf(
                SunnahBundleCollection(
                    slug = "bukhari",
                    nameEnglish = "Sahih al-Bukhari",
                    hasBooks = true,
                    hasChapters = true,
                    totalHadithCount = 2,
                    books = listOf(
                        SunnahBundleBook(
                            bookNumber = "1",
                            titleEnglish = "Revelation",
                            sortOrder = 0,
                            chapters = emptyList(), // Intentionally in Part 1 only
                            hadiths = listOf(
                                SunnahBundleHadith(
                                    hadithNumber = "2",
                                    sourceChapterId = "1.00",
                                    englishUrn = 2L,
                                    arabicUrn = 10002L,
                                    rawArabicBody = "<p>حديث الوحي الثاني</p>",
                                    rawEnglishBody = "<p>Second revelation hadith in Part 2.</p>",
                                    sortOrder = 1
                                )
                            )
                        )
                    )
                )
            )
            for (idx in 16..29) {
                part2Collections.add(
                    SunnahBundleCollection(
                        slug = "col_$idx",
                        nameEnglish = "Collection $idx",
                        hasBooks = true,
                        hasChapters = false,
                        totalHadithCount = 1,
                        books = listOf(
                            SunnahBundleBook(
                                bookNumber = "1",
                                titleEnglish = "Book $idx",
                                chapters = emptyList(),
                                hadiths = listOf(
                                    SunnahBundleHadith(
                                        hadithNumber = "1",
                                        sourceChapterId = "0.00",
                                        englishUrn = idx * 100L,
                                        rawArabicBody = "<p>حديث $idx</p>",
                                        rawEnglishBody = "<p>Hadith $idx</p>"
                                    )
                                )
                            )
                        )
                    )
                )
            }

            val part1Payload = SunnahBundlePayload(
                format = "sunnah_bundle",
                schemaVersion = 1,
                sourceVersion = "2027.01.01",
                snapshotId = "2027-01-01",
                chunkManifestId = manifestId,
                chunkPart = 1,
                chunkTotalParts = 2,
                counts = SunnahBundleCounts(15, 15, 1, 15, 1),
                collections = part1Collections
            )
            val part2Payload = SunnahBundlePayload(
                format = "sunnah_bundle",
                schemaVersion = 1,
                sourceVersion = "2027.01.01",
                snapshotId = "2027-01-01",
                chunkManifestId = manifestId,
                chunkPart = 2,
                chunkTotalParts = 2,
                counts = SunnahBundleCounts(15, 15, 0, 15, 0),
                collections = part2Collections
            )

            val part1File = File(chunkDir, "sunnah_bundle_2027.01.01.part001of002.json")
            val part2File = File(chunkDir, "sunnah_bundle_2027.01.01.part002of002.json")
            part1File.writeText(jsonFmt.encodeToString(part1Payload), Charsets.UTF_8)
            part2File.writeText(jsonFmt.encodeToString(part2Payload), Charsets.UTF_8)

            val manifest = SunnahChunkManifest(
                format = "sunnah_bundle_chunked_manifest",
                schemaVersion = 1,
                source = "sunnah.com",
                sourceVersion = "2027.01.01",
                snapshotId = "2027-01-01",
                chunkManifestId = manifestId,
                maxChunkBytes = 24_000_000L,
                totalParts = 2,
                totalCounts = SunnahBundleCounts(29, 29, 1, 30, 1),
                parts = listOf(
                    SunnahChunkPartEntry(1, part1File.name, part1File.length(), sha256(part1File), SunnahBundleCounts(15, 15, 1, 15, 1)),
                    SunnahChunkPartEntry(2, part2File.name, part2File.length(), sha256(part2File), SunnahBundleCounts(15, 15, 0, 15, 0))
                )
            )
            val manifestFile = File(chunkDir, "chunks_manifest.json")
            manifestFile.writeText(jsonFmt.encodeToString(manifest), Charsets.UTF_8)

            val chunkedImporter = SunnahChunkedImporter(context, db)
            chunkedImporter.clearResumeState()

            // 1. Corrupted part MUST be rejected before any DB write.
            val origPart2 = part2File.readBytes()
            part2File.writeBytes(origPart2 + " ".toByteArray())
            assertTrue(chunkedImporter.importChunkDirectory(chunkDir).isFailure)
            assertEquals(0, db.hadithDao().getTotalHadithCountSnapshot())
            part2File.writeBytes(origPart2)

            // 2. Missing part MUST be rejected before any DB write.
            part2File.delete()
            assertTrue(chunkedImporter.importChunkDirectory(chunkDir).isFailure)
            assertEquals(0, db.hadithDao().getTotalHadithCountSnapshot())
            part2File.writeBytes(origPart2)

            // 3. Resume test: simulate Part 1 committed previously while interrupted before Part 2.
            val verifiedFull = chunkedImporter.verifyChunkDirectory(chunkDir).getOrThrow()
            val firstOnly = verifiedFull.copy(parts = verifiedFull.parts.take(1))
            val partialReport = chunkedImporter.importVerifiedSet(firstOnly, resume = true)
            assertEquals(1, partialReport.partsImportedNow)
            assertEquals(15, db.hadithDao().getTotalHadithCountSnapshot())
            assertEquals(setOf(1), chunkedImporter.getCompletedPartsFor(manifestId))

            // Resume full manifest: Part 1 skipped, Part 2 finishes cleanly as one logical library.
            val resumedReport = chunkedImporter.importChunkDirectory(chunkDir, resume = true).getOrThrow()
            assertEquals(1, resumedReport.partsImportedNow)
            assertEquals(1, resumedReport.partsSkippedAsAlreadyCompleted)
            assertNull(chunkedImporter.getActiveResumeManifestId())

            // Verify all 29 collections, 30 hadiths, and split-book chapter linkage in Bukhari!
            assertEquals(29, db.hadithDao().observeCollections().first().size)
            assertEquals(30, db.hadithDao().getTotalHadithCountSnapshot())
            val bukhariCol = db.hadithDao().getCollectionBySlug("bukhari")!!
            val bukhariBook = db.hadithDao().getBookByNaturalKey(bukhariCol.id, "1")!!
            val bukhariCh = db.hadithDao().getChapterBySourceId(bukhariCol.id, bukhariBook.id, "1.00")!!
            val h1 = db.hadithDao().getHadithByUrn(bukhariCol.id, 1L, 10001L)!!
            val h2 = db.hadithDao().getHadithByUrn(bukhariCol.id, 2L, 10002L)!!
            assertEquals(bukhariCh.id, h1.chapterId)
            assertEquals(bukhariCh.id, h2.chapterId) // Linked cleanly across chunk boundary!
        } finally {
            chunkDir.deleteRecursively()
            db.close()
        }
    }

    @Test
    fun realSunnahBundleAndBundledAsset_importIntoRoom_verifyAllCountsExceptionsSearchAndProtection() = runBlocking {
        val db = openFreshDb("sunnah_full_e2e_${UUID.randomUUID()}.db")
        try {
            val repository = HadithRepository(db)

            // 1. Seed pre-existing Bukhari #1 with all 5 study tables, plus Hadith-KG and Al-Jamii records.
            val preColId = db.hadithDao().insertCollectionIgnore(
                CollectionEntity(
                    slug = "bukhari",
                    nameEnglish = "Sahih al-Bukhari",
                    nameArabic = "صحيح البخاري",
                    compiler = null,
                    description = null,
                    sourceAttribution = "Sunnah.com",
                    licenseInfo = "All rights reserved",
                    totalHadithCount = 1,
                    importedAtEpochMs = 1_000L
                )
            )
            val preBookId = db.hadithDao().insertBookIgnore(
                BookEntity(
                    collectionId = preColId,
                    bookNumber = "1",
                    titleEnglish = "Revelation",
                    titleArabic = null,
                    sortOrder = 0
                )
            )
            val preChId = db.hadithDao().insertChapterIgnore(
                ChapterEntity(
                    collectionId = preColId,
                    bookId = preBookId,
                    sourceChapterId = "1.00",
                    chapterNumber = "1",
                    titleEnglish = "Revelation",
                    titleArabic = null,
                    sortOrder = 0
                )
            )
            val preHadithId = db.hadithDao().insertHadithIgnore(
                HadithEntity(
                    collectionId = preColId,
                    bookId = preBookId,
                    chapterId = preChId,
                    hadithNumber = "1",
                    collectionReference = null,
                    englishUrn = 10L,
                    arabicUrn = 100010L,
                    arabicText = "إنما الأعمال بالنيات",
                    arabicTextNormalized = ArabicTextNormalizer.normalizeForSearch("إنما الأعمال بالنيات"),
                    englishText = "Placeholder before full import",
                    narrator = null,
                    topics = null,
                    grading = null,
                    gradingScholar = null,
                    sourceProvenance = null,
                    sortOrder = 0
                )
            )
            repository.setBookmarked(preHadithId, true)
            repository.saveNote(preHadithId, "Pre-existing note", "Must survive bundle import.")
            val preFolderId = repository.createFolder("Protected Study", "Must stay intact", null)
            repository.addHadithToFolder(preFolderId, preHadithId)
            repository.updateMemorisationEntity(
                MemorisationProgressEntity(
                    hadithId = preHadithId,
                    difficultyPercent = 35,
                    repetitionsCompleted = 4,
                    isMastered = false
                )
            )

            val kgDbId = db.hadithKgDao().upsertDatabase(
                AdvancedDatabaseEntity(
                    slug = HadithDatabase.HADITH_KG_SLUG,
                    nameEnglish = "Hadith KG",
                    description = "Protected research graph",
                    repositoryUrl = HadithDatabase.HADITH_KG_REPO_URL,
                    authorAttribution = "EmadJumaah",
                    licenseInfo = "CC-BY",
                    storageMode = "ROOM",
                    isInstalled = true,
                    rawiCount = 1
                )
            )
            db.hadithKgDao().insertRawis(
                listOf(
                    KgRawiEntity(
                        databaseId = kgDbId,
                        externalId = "kg_rawi_1",
                        fullNameArabic = "يحيى بن سعيد الأنصاري",
                        arabicNameNormalized = ArabicTextNormalizer.normalizeForSearch("يحيى بن سعيد الأنصاري")
                    )
                )
            )
            db.jamiiNarratorDao().insertNarratorIgnore(
                JamiiNarratorEntity(
                    jamiiRawiId = "jamii_9001",
                    fullNameArabic = "عمر بن الخطاب",
                    arabicNameNormalized = ArabicTextNormalizer.normalizeForSearch("عمر بن الخطاب")
                )
            )

            // Clear any cached installed version from prior tests using fresh prefs key check via context
            context.getSharedPreferences("sunnah_bundle_installer", Context.MODE_PRIVATE)
                .edit().clear().commit()

            // 2. Verify direct asset stream & install from pre-bundled APK offline asset (`assets/sunnah/sunnah_bundle.json.gzbin`)
            val directSha = context.assets.open("sunnah/sunnah_bundle.json.gzbin").use { SunnahBundleInstaller.sha256Hex(it) }
            assertEquals("ca5bfeae5ea7e7726f47b3625de95ef4e0f9d90fbaf814949b5c5720e08c00ee", directSha)
            val installer = SunnahBundleInstaller(context, db)
            val assetResult = installer.installBundledAssetIfPresent()
            assertTrue("Expected Imported result, got $assetResult", assetResult is SunnahAssetCheckResult.Imported)
            val importReport = (assetResult as SunnahAssetCheckResult.Imported).report
            assertEquals("Conflicts detected: ${importReport.conflicts}", 0, importReport.conflicts.size)
            assertEquals("2027.01.01", installer.getLastInstalledVersion())

            // 3. Verify exact Room SQLite counts across all 5 core library tables
            fun countQuery(sql: String): Int {
                db.openHelper.readableDatabase.query(sql).use { c ->
                    assertTrue(c.moveToFirst())
                    return c.getInt(0)
                }
            }
            assertEquals(29, countQuery("SELECT COUNT(*) FROM collections"))
            assertEquals(513, countQuery("SELECT COUNT(*) FROM books"))
            assertEquals(15_588, countQuery("SELECT COUNT(*) FROM chapters"))
            assertEquals(45_350, countQuery("SELECT COUNT(*) FROM hadiths"))
            assertEquals(62_257, countQuery("SELECT COUNT(*) FROM hadith_grades"))

            // 4. Verify chapterless books (72 total) and direct hadith browsing under book (e.g. shamail)
            assertEquals(
                72,
                countQuery("SELECT COUNT(*) FROM books b WHERE NOT EXISTS (SELECT 1 FROM chapters c WHERE c.bookId = b.id)")
            )
            val shamailCol = db.hadithDao().getCollectionBySlug("shamail")!!
            val shamailBooks = repository.observeBooksForCollection(shamailCol.id).first()
            assertEquals(57, shamailBooks.size)
            val shamailFirstBookHadiths = repository.getHadithsForBookPaged(shamailBooks.first().id, chapterId = null, limit = 100, offset = 0)
            assertTrue(shamailFirstBookHadiths.isNotEmpty())
            assertTrue(shamailFirstBookHadiths.all { it.chapterId == null })

            // 5. Verify sentinel sourceChapterId="0.00" preservation (1,564 unlinked + 5 linked in bukhari book 96)
            assertEquals(
                1_564,
                countQuery("SELECT COUNT(*) FROM hadiths WHERE chapterId IS NULL AND sourceChapterId = '0.00'")
            )
            val bukhariCol = db.hadithDao().getCollectionBySlug("bukhari")!!
            val bukhariBook96 = db.hadithDao().getBookByNaturalKey(bukhariCol.id, "96")!!
            assertEquals(0, repository.countUnlinkedHadithsInBook(bukhariBook96.id))
            val bulughCol = db.hadithDao().getCollectionBySlug("bulugh")!!
            val bulughBook14 = db.hadithDao().getBookByNaturalKey(bulughCol.id, "14")!!
            assertEquals(17, repository.countUnlinkedHadithsInBook(bulughBook14.id))
            val bulughUnlinked = repository.getHadithsForBookPaged(bulughBook14.id, chapterId = -1L, limit = 50, offset = 0)
            assertEquals(17, bulughUnlinked.size)
            assertTrue(bulughUnlinked.all { it.chapterId == null })

            // 6. Verify distinct records sharing displayed hadithNumber with distinct URNs (e.g. bulugh #6)
            val bulugh6a = db.hadithDao().getHadithByUrn(bulughCol.id, 2_000_060L, 2_100_060L)
            val bulugh6b = db.hadithDao().getHadithByUrn(bulughCol.id, 2_000_070L, 2_100_070L)
            assertNotNull(bulugh6a)
            assertNotNull(bulugh6b)
            assertTrue(bulugh6a!!.id != bulugh6b!!.id)
            assertEquals("6", bulugh6a.hadithNumber)
            assertEquals("6", bulugh6b.hadithNumber)

            // 7. Verify the 1 record with empty displayed hadithNumber and valid URNs (mishkat)
            val mishkatCol = db.hadithDao().getCollectionBySlug("mishkat")!!
            val mishkatEmpty = db.hadithDao().getHadithByUrn(mishkatCol.id, 5_711_540L, 5_601_605L)
            assertNotNull(mishkatEmpty)
            assertEquals("", mishkatEmpty!!.hadithNumber)
            assertNotNull(mishkatEmpty.chapterId)
            assertEquals(2, db.hadithGradeDao().getGradesForHadith(mishkatEmpty.id).size)

            // 8. Verify Bukhari #1 preserved exact pre-existing ID, text, gradings, and ALL protected data
            val refreshedBukhari1 = db.hadithDao().getHadithEntityById(preHadithId)!!
            assertEquals(preHadithId, refreshedBukhari1.id)
            assertNotNull(refreshedBukhari1.rawArabicBody)
            assertNotNull(refreshedBukhari1.rawEnglishBody)
            assertTrue(refreshedBukhari1.englishText!!.contains("intentions", ignoreCase = true))
            assertEquals(2, db.hadithGradeDao().getGradesForHadith(preHadithId).size)

            assertEquals(1, repository.observeBookmarkedHadiths().first().size)
            assertEquals(1, repository.observeNotesForHadith(preHadithId).first().size)
            assertEquals(1, repository.observeAllFolders().first().size)
            assertEquals(1, repository.observeHadithsInFolder(preFolderId).first().size)
            assertEquals(35, repository.observeMemorisationProgress(preHadithId).first()!!.difficultyPercent)
            assertEquals(1, countQuery("SELECT COUNT(*) FROM kg_databases"))
            assertEquals(1, countQuery("SELECT COUNT(*) FROM kg_rawis"))
            assertEquals(1, countQuery("SELECT COUNT(*) FROM jamii_narrators"))

            // 9. Verify offline Arabic, English, and citation search
            val arSearch = repository.searchHadiths(SearchFilter(query = "انما الاعمال بالنيات"), limit = 20)
            assertTrue(arSearch.any { it.hadith.id == preHadithId })
            val enSearch = repository.searchHadiths(SearchFilter(query = "Actions are judged by intentions"), limit = 20)
            assertTrue(enSearch.isNotEmpty())
            val citationSearch = repository.searchHadiths(SearchFilter(query = "Bukhari 1"), limit = 20)
            assertTrue(citationSearch.any { it.hadith.id == preHadithId })

            // 10. Verify bundled installer skips cleanly on subsequent launch
            assertEquals(
                SunnahAssetCheckResult.AlreadyInstalled("2027.01.01"),
                installer.installBundledAssetIfPresent()
            )

            // 11. Verify direct streaming against the workspace 108 MB JSON bundle is 100% idempotent
            val workspaceBundle = listOf(
                File("tools/sunnah_sync/dist/2027.01.01/sunnah_bundle_2027.01.01.json"),
                File("../tools/sunnah_sync/dist/2027.01.01/sunnah_bundle_2027.01.01.json")
            ).firstOrNull { it.exists() }
            assertNotNull("Verified workspace JSON bundle must exist", workspaceBundle)
            val reimportReport = SunnahRefreshImporter(db).importBundleFile(workspaceBundle!!).getOrThrow()
            assertEquals(0, reimportReport.conflicts.size)
            assertEquals(0, reimportReport.hadithsInserted)
            assertEquals(0, reimportReport.hadithsUpdated)
            assertEquals(45_350, reimportReport.hadithsUnchanged)
            assertEquals(45_350, countQuery("SELECT COUNT(*) FROM hadiths"))
            assertEquals(62_257, countQuery("SELECT COUNT(*) FROM hadith_grades"))
        } finally {
            db.close()
        }
    }
}
