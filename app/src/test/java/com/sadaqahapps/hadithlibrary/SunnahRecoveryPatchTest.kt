package com.sadaqahapps.hadithlibrary

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundleBook
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundleChapter
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundleCollection
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundleGrade
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundleHadith
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundlePayload
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahRefreshImporter
import com.sadaqahapps.hadithlibrary.data.local.HadithDatabase
import com.sadaqahapps.hadithlibrary.data.local.entity.CollectionEntity
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream

@RunWith(RobolectricTestRunner::class)
class SunnahRecoveryPatchTest {
    private lateinit var context: Context
    private lateinit var db: HadithDatabase
    private lateinit var importer: SunnahRefreshImporter
    private val json = Json { encodeDefaults = true }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, HadithDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        importer = SunnahRefreshImporter(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun malikRecoveryPatch_preservesExistingIds_preventsDuplicates_andUpdatesFtsSearch() = runTest {
        // Seed existing 2027.01.01 state: malik header with 0 books/hadiths + another collection.
        val existingOtherId = db.hadithDao().insertCollectionIgnore(
            CollectionEntity(
                slug = "bukhari",
                nameEnglish = "Sahih al-Bukhari",
                nameArabic = "صحيح البخاري",
                compiler = null,
                description = null,
                sourceAttribution = "Sunnah.com API v1",
                licenseInfo = "Sunnah.com",
                totalHadithCount = 7291,
                totalAvailableHadith = 7277
            )
        )
        val existingMalikId = db.hadithDao().insertCollectionIgnore(
            CollectionEntity(
                slug = "malik",
                nameEnglish = "Muwatta Malik",
                nameArabic = "موطأ مالك",
                compiler = null,
                description = null,
                sourceAttribution = "Sunnah.com API v1",
                licenseInfo = "Sunnah.com",
                totalHadithCount = 1973,
                totalAvailableHadith = 1973
            )
        )

        val recoveryBundle = SunnahBundlePayload(
            format = "sunnah_bundle",
            schemaVersion = 1,
            source = "sunnah.com",
            sourceVersion = "2027.01.02-recovery",
            collections = listOf(
                SunnahBundleCollection(
                    slug = "malik",
                    nameEnglish = "Muwatta Malik",
                    nameArabic = "موطأ مالك",
                    hasBooks = true,
                    hasChapters = true,
                    totalHadithCount = 1973,
                    totalAvailableHadith = 1973,
                    books = listOf(
                        SunnahBundleBook(
                            bookNumber = "1",
                            titleEnglish = "The Times of Prayer",
                            titleArabic = "كتاب وقوت الصلاة",
                            hadithStartNumber = 1,
                            hadithEndNumber = 2,
                            numberOfHadith = 2,
                            sortOrder = 0,
                            chapters = listOf(
                                SunnahBundleChapter(
                                    sourceChapterId = "1.00",
                                    chapterNumberEnglish = "1",
                                    chapterNumberArabic = "1",
                                    titleEnglish = "Times of Prayer",
                                    titleArabic = "باب وقوت الصلاة",
                                    sortOrder = 0
                                )
                            ),
                            hadiths = listOf(
                                SunnahBundleHadith(
                                    hadithNumber = "1",
                                    sourceChapterId = "1.00",
                                    englishUrn = 500010L,
                                    arabicUrn = 400010L,
                                    rawArabicBody = "<p>أخر الصلاة يوما فدخل عليه عروة بن الزبير</p>",
                                    rawEnglishBody = "<p>Urwa ibn az-Zubayr came regarding Jibril prayer timing.</p>",
                                    sortOrder = 0,
                                    grades = listOf(
                                        SunnahBundleGrade(
                                            lang = "en",
                                            gradedBy = "Sample Verifier",
                                            grade = "Sahih",
                                            sortOrder = 0
                                        )
                                    )
                                ),
                                SunnahBundleHadith(
                                    hadithNumber = "2",
                                    sourceChapterId = "1.00",
                                    englishUrn = 500020L,
                                    arabicUrn = 400020L,
                                    rawArabicBody = "<p>حدثنا يحيى عن مالك</p>",
                                    rawEnglishBody = "<p>Yahya related to me from Malik.</p>",
                                    sortOrder = 1
                                )
                            )
                        )
                    )
                )
            )
        )

        val bytes = json.encodeToString(recoveryBundle).toByteArray(Charsets.UTF_8)

        // First import adds malik books/chapters/hadiths/grades without changing existing IDs.
        val firstReport = importer.importBundleStream(ByteArrayInputStream(bytes), trackMissingIds = false).getOrThrow()
        assertEquals(1, firstReport.booksInserted)
        assertEquals(1, firstReport.chaptersInserted)
        assertEquals(2, firstReport.hadithsInserted)
        assertEquals(1, firstReport.gradesWritten)

        // Existing collection IDs are preserved untouched.
        assertEquals(existingOtherId, db.hadithDao().getCollectionBySlug("bukhari")?.id)
        assertEquals(existingMalikId, db.hadithDao().getCollectionBySlug("malik")?.id)

        val malikHadiths = db.hadithDao().getHadithsForCollectionSnapshot(existingMalikId)
        assertEquals(2, malikHadiths.size)
        val h1 = malikHadiths.first { it.englishUrn == 500010L }
        assertNotNull(h1.chapterId)
        assertEquals(400010L, h1.arabicUrn)

        // FTS4 search index contains recovered hadith.
        val ftsHits = db.hadithDao().searchFtsMatches(
            ftsMatchQuery = "Jibril",
            collectionId = existingMalikId,
            bookId = null,
            chapterId = null,
            narrator = "",
            topic = "",
            limit = 10,
            offset = 0
        )
        assertTrue(ftsHits.any { it.id == h1.id })

        // Re-running the same patch is idempotent and creates zero duplicates.
        val secondReport = importer.importBundleStream(ByteArrayInputStream(bytes), trackMissingIds = false).getOrThrow()
        assertEquals(0, secondReport.booksInserted)
        assertEquals(0, secondReport.chaptersInserted)
        assertEquals(0, secondReport.hadithsInserted)
        assertEquals(2, db.hadithDao().getHadithsForCollectionSnapshot(existingMalikId).size)
    }
}
