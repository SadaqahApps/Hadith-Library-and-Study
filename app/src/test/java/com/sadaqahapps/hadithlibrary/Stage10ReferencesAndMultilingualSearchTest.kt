package com.sadaqahapps.hadithlibrary

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.sadaqahapps.hadithlibrary.data.local.HadithDatabase
import com.sadaqahapps.hadithlibrary.data.local.entity.AdvancedDatabaseEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.KgHadithEntity
import com.sadaqahapps.hadithlibrary.data.local.model.AdditionalCollectionReference
import com.sadaqahapps.hadithlibrary.data.local.model.AqwalDisplayItem
import com.sadaqahapps.hadithlibrary.data.local.model.HadithReferenceInfo
import com.sadaqahapps.hadithlibrary.data.local.model.KgHadithWithSanads
import com.sadaqahapps.hadithlibrary.data.local.model.NarratorFullProfile
import com.sadaqahapps.hadithlibrary.data.local.model.SanadChainDetail
import com.sadaqahapps.hadithlibrary.data.local.model.SanadNarratorLink
import com.sadaqahapps.hadithlibrary.data.repository.AdvancedStudiesRepository
import com.sadaqahapps.hadithlibrary.data.search.MultilingualHadithQueryEngine
import com.sadaqahapps.hadithlibrary.ui.screens.advanced.ActiveReportTarget
import com.sadaqahapps.hadithlibrary.ui.screens.advanced.HadithReferencesSectionCard
import com.sadaqahapps.hadithlibrary.ui.screens.advanced.RecordActionsBar
import com.sadaqahapps.hadithlibrary.ui.screens.advanced.RecordExportFormatter
import com.sadaqahapps.hadithlibrary.ui.screens.advanced.RecordReportCategory
import com.sadaqahapps.hadithlibrary.ui.screens.advanced.RecordReportTargetType
import com.sadaqahapps.hadithlibrary.ui.screens.advanced.ReportIssueDialog
import com.sadaqahapps.hadithlibrary.ui.theme.SadaqahHadithTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Stage10ReferencesAndMultilingualSearchTest {

    @get:Rule
    val composeRule = createComposeRule()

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

    private fun openHadithDb(name: String): HadithDatabase {
        val dbFile = context.getDatabasePath(name)
        dbFile.parentFile?.mkdirs()
        tempDbFiles.add(dbFile)
        return Room.databaseBuilder(context, HadithDatabase::class.java, name)
            .addMigrations(
                HadithDatabase.MIGRATION_1_2,
                HadithDatabase.MIGRATION_2_3,
                HadithDatabase.MIGRATION_3_4
            )
            .build()
    }

    // =========================================================================
    // 1. Database Schema & Room Migration MIGRATION_3_4
    // =========================================================================

    @Test
    fun migration3to4_createsRecordIssueReportsTableAndAddsNullableReferenceColumns() {
        val dbFile = context.getDatabasePath("migration_3_4_test_${UUID.randomUUID()}.db")
        dbFile.parentFile?.mkdirs()
        tempDbFiles.add(dbFile)

        // 1. Create SQLite DB at version 3
        val sqliteDb = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        try {
            sqliteDb.version = 3
            sqliteDb.execSQL(
                """
                CREATE TABLE `kg_databases` (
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
            sqliteDb.execSQL("CREATE UNIQUE INDEX `index_kg_databases_slug` ON `kg_databases` (`slug`)")

            sqliteDb.execSQL(
                """
                CREATE TABLE `kg_hadiths` (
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
            sqliteDb.execSQL("INSERT INTO `kg_databases` (id, slug, nameEnglish, description, repositoryUrl, authorAttribution, licenseInfo, storageMode, fileSizeBytes, isInstalled, hadithCount, sanadCount, rawiCount, scholarCount, aqwalCount) VALUES (1, 'hadith-kg', 'Hadith KG', 'Test', 'url', 'auth', 'lic', 'ROOM', 100, 1, 1, 0, 0, 0, 0)")
            sqliteDb.execSQL("INSERT INTO `kg_hadiths` (id, databaseId, externalId, matnArabic, arabicTextNormalized, hadithNumber, sourceReference) VALUES (1, 1, '3456', 'إِنَّمَا الأَعْمَالُ بِالنِّيَّاتِ', 'انما الاعمال بالنيات', '1', 'Sahih al-Bukhari 1')")
        } finally {
            sqliteDb.close()
        }

        // 2. Run MIGRATION_3_4 using SupportSQLiteDatabase
        val supportDb = androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory()
            .create(
                androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                    .name(dbFile.absolutePath)
                    .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(3) {
                        override fun onCreate(db: SupportSQLiteDatabase) {}
                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                    })
                    .build()
            ).writableDatabase

        try {
            HadithDatabase.MIGRATION_3_4.migrate(supportDb)

            // Verify record_issue_reports exists and accepts insert
            supportDb.execSQL(
                """
                INSERT INTO `record_issue_reports` (targetType, databaseId, targetExternalId, recordTitle, issueCategory, description, submittedAtEpochMs)
                VALUES ('HADITH', 1, '3456', 'Sahih al-Bukhari 1', 'Incorrect reference', 'Test note', 123456789)
                """.trimIndent()
            )
            supportDb.query("SELECT targetType, targetExternalId, issueCategory, description FROM `record_issue_reports` WHERE targetExternalId = '3456'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("HADITH", c.getString(0))
                assertEquals("3456", c.getString(1))
                assertEquals("Incorrect reference", c.getString(2))
                assertEquals("Test note", c.getString(3))
            }

            // Verify new nullable columns in kg_hadiths
            supportDb.query("SELECT id, externalId, originalBookId, inBookReference, uscMsaReference, verifiedSunnahUrl, additionalReferencesJson FROM `kg_hadiths` WHERE id = 1").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("3456", c.getString(1))
                assertTrue("originalBookId must be NULL for existing row", c.isNull(2))
                assertTrue("inBookReference must be NULL for existing row", c.isNull(3))
                assertTrue("uscMsaReference must be NULL for existing row", c.isNull(4))
                assertTrue("verifiedSunnahUrl must be NULL for existing row", c.isNull(5))
                assertTrue("additionalReferencesJson must be NULL for existing row", c.isNull(6))
            }
        } finally {
            supportDb.close()
        }
    }

    // =========================================================================
    // 2. Visible Hadith References UI Component & External URL Handling
    // =========================================================================

    @Test
    fun hadithReferencesSectionCard_rendersAllSubsectionsAndLaunchesVerifiedUrl() {
        val sampleDetail = KgHadithWithSanads(
            databaseId = 1L,
            hadithExternalId = "1343",
            collectionArabic = "صحيح البخاري",
            collectionEnglish = "Sahih al-Bukhari",
            hadithNumber = "1343",
            bookTitle = null,
            chapterTitle = null,
            matnArabic = "مَا مِنْ مُسْلِمٍ يَمُوتُ يَوْمَ الْجُمُعَةِ إِلَّا وَقَاهُ اللَّهُ فِتْنَةَ الْقَبْرِ",
            matnEnglish = "No Muslim dies on Friday except that Allah protects him from the trial of the grave.",
            hadithGrading = null,
            hadithGradingScholar = null,
            hadithGradingSource = null,
            sourceReference = "Sunnah.com verified link https://sunnah.com/bukhari:1343",
            chains = emptyList(),
            referenceInfo = HadithReferenceInfo(
                primaryReferenceLabel = "Sahih al-Bukhari 1343",
                inBookReference = "Book 23, Hadith 104",
                uscMsaReference = "Vol. 2, Book 23, Hadith 450",
                verifiedSunnahUrl = "https://sunnah.com/bukhari:1343",
                originalHadithId = "1343",
                originalBookId = "bukhari_raw_01",
                originalPageNumber = "245",
                originalEditionNote = "Dar al-Kutub al-Ilmiyyah",
                takhrijId = "takhrij_cluster_89",
                meaningGroupId = "meaning_grp_55",
                hadithTypeLabel = "Marfu",
                additionalCollectionReferences = listOf(
                    AdditionalCollectionReference(
                        collectionEnglish = "Jami` at-Tirmidhi",
                        collectionArabic = "جامع الترمذي",
                        hadithExternalId = "1074",
                        hadithNumber = "1074",
                        inBookReference = "Book 10, Hadith 110",
                        uscMsaReference = "Vol. 2, Book 5, Hadith 1074",
                        verifiedSunnahUrl = "https://sunnah.com/tirmidhi:1074"
                    )
                )
            )
        )

        composeRule.setContent {
            SadaqahHadithTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                ) {
                    HadithReferencesSectionCard(detail = sampleDetail)
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Card heading
        composeRule.onNodeWithTag("hadith_references_section").assertIsDisplayed()
        composeRule.onNode(hasText("Hadith References | مراجع الحديث", substring = true)).assertIsDisplayed()

        // 2. Primary Reference & Verified Clickable Link
        composeRule.onNodeWithTag("hadith_primary_reference").assertIsDisplayed()
        composeRule.onNodeWithTag("hadith_primary_reference_link").assertIsDisplayed()
        composeRule.onNode(hasText("Sahih al-Bukhari 1343", substring = true)).assertIsDisplayed()

        // Click verified URL link -> test Intent.ACTION_VIEW launched with sunnah.com url
        composeRule.onNodeWithTag("hadith_primary_reference_link").performClick()
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadowApp = Shadows.shadowOf(app)
        val startedIntent = shadowApp.nextStartedActivity
        assertNotNull("Clicking verified URL link must launch an activity intent", startedIntent)
        assertEquals(Intent.ACTION_VIEW, startedIntent.action)
        assertEquals("https://sunnah.com/bukhari:1343", startedIntent.dataString)

        // 3. In-book reference
        composeRule.onNodeWithTag("hadith_in_book_reference").performScrollTo().assertIsDisplayed()
        composeRule.onNode(hasText("Book 23, Hadith 104", substring = true)).performScrollTo().assertIsDisplayed()

        // 4. USC-MSA web reference
        composeRule.onNodeWithTag("hadith_usc_msa_reference").performScrollTo().assertIsDisplayed()
        composeRule.onNode(hasText("Vol. 2, Book 23, Hadith 450", substring = true)).performScrollTo().assertIsDisplayed()

        // 5. Original database reference
        composeRule.onNodeWithTag("hadith_original_db_reference").performScrollTo().assertIsDisplayed()
        composeRule.onNode(hasText("Hadith-KG ID: #1343", substring = true)).performScrollTo().assertIsDisplayed()
        composeRule.onNode(hasText("Book ID: bukhari_raw_01", substring = true)).performScrollTo().assertIsDisplayed()
        composeRule.onNode(hasText("Takhrij Cluster: takhrij_cluster_89", substring = true)).performScrollTo().assertIsDisplayed()

        // 6. Additional collection references (kept strictly separate)
        composeRule.onNodeWithTag("hadith_additional_collection_refs").performScrollTo().assertIsDisplayed()
        composeRule.onNode(hasText("Jami` at-Tirmidhi", substring = true)).performScrollTo().assertIsDisplayed()
        composeRule.onNode(hasText("In-book: Book 10, Hadith 110", substring = true)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("hadith_additional_ref_link_1074").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun hadithReferencesSectionCard_whenNoVerifiedUrlOrSubReferences_rendersHonestNoticeWithoutFabrication() {
        val sampleWithoutUrl = KgHadithWithSanads(
            databaseId = 1L,
            hadithExternalId = "9999",
            collectionArabic = "سنن الدارمي",
            collectionEnglish = "Sunan al-Darimi",
            hadithNumber = "55",
            bookTitle = null,
            chapterTitle = null,
            matnArabic = "العِلْمُ قَبْلَ القَوْلِ وَالعَمَلِ",
            matnEnglish = null,
            hadithGrading = null,
            hadithGradingScholar = null,
            hadithGradingSource = null,
            sourceReference = null,
            chains = emptyList(),
            referenceInfo = null // Fallback triggers honest empty notices
        )

        composeRule.setContent {
            SadaqahHadithTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                ) {
                    HadithReferencesSectionCard(detail = sampleWithoutUrl)
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("hadith_references_section").assertIsDisplayed()
        composeRule.onNode(hasText("Sunan al-Darimi", substring = true)).performScrollTo().assertIsDisplayed()
        composeRule.onNode(hasText("No verified Sunnah.com URL recorded in source.", substring = true)).performScrollTo().assertIsDisplayed()
        assertTrue(
            "Must NOT render a clickable link when no verified URL exists in source",
            composeRule.onAllNodes(hasTestTag("hadith_primary_reference_link")).fetchSemanticsNodes().isEmpty()
        )
        composeRule.onNode(hasText("Not recorded separately in Hadith-KG source", substring = true)).performScrollTo().assertIsDisplayed()
        composeRule.onNode(hasText("Not recorded in Hadith-KG source", substring = true)).performScrollTo().assertIsDisplayed()
        composeRule.onNode(hasText("Hadith-KG ID: #9999", substring = true)).performScrollTo().assertIsDisplayed()
        composeRule.onNode(hasText("No additional parallel collection references recorded in source.", substring = true)).performScrollTo().assertIsDisplayed()
    }

    // =========================================================================
    // 3. Report | Share | Copy Actions & Data-Layer Report Persistence
    // =========================================================================

    @Test
    fun reportIssueDialog_persistsReportInDatabaseWithoutModifyingHadithRecord() {
        val hadithDb = openHadithDb("stage10_reports_${UUID.randomUUID()}.db")
        try {
            val advRepo = AdvancedStudiesRepository(database = hadithDb)
            val target = ActiveReportTarget(
                targetType = RecordReportTargetType.HADITH,
                databaseId = 1L,
                targetExternalId = "1343",
                recordTitle = "Sahih al-Bukhari 1343"
            )

            var submittedCategory: RecordReportCategory? = null
            var submittedNotes: String? = null

            composeRule.setContent {
                SadaqahHadithTheme {
                    ReportIssueDialog(
                        target = target,
                        isSubmitting = false,
                        onDismiss = {},
                        onSubmit = { cat, notes ->
                            submittedCategory = cat
                            submittedNotes = notes
                            runBlocking {
                                advRepo.submitIssueReport(
                                    targetType = target.targetType.storageKey,
                                    databaseId = target.databaseId,
                                    targetExternalId = target.targetExternalId,
                                    recordTitle = target.recordTitle,
                                    category = cat.label,
                                    notes = notes
                                )
                            }
                        }
                    )
                }
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("report_issue_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("report_category_text_issue").performClick()
            composeRule.onNodeWithTag("report_notes_input").performTextInput("Diacritic mark missing on word")
            composeRule.onNodeWithTag("report_submit_button").performClick()

            assertEquals(RecordReportCategory.TEXT_ISSUE, submittedCategory)
            assertEquals("Diacritic mark missing on word", submittedNotes)

            // Verify persisted in Room table record_issue_reports
            val reports = runBlocking { advRepo.getReportsForRecord("HADITH", "1343") }
            assertEquals(1, reports.size)
            val r = reports[0]
            assertEquals("HADITH", r.targetType)
            assertEquals("1343", r.targetExternalId)
            assertEquals("Sahih al-Bukhari 1343", r.recordTitle)
            assertEquals("Text issue", r.issueCategory)
            assertEquals("Diacritic mark missing on word", r.description)
        } finally {
            hadithDb.close()
        }
    }

    @Test
    fun recordExportFormatter_formatsHadithNarratorAndSanadVerbatim() {
        // 1. Hadith formatting
        val hadithDetail = KgHadithWithSanads(
            databaseId = 1L,
            hadithExternalId = "42",
            collectionArabic = "صحيح مسلم",
            collectionEnglish = "Sahih Muslim",
            hadithNumber = "42",
            bookTitle = null,
            chapterTitle = null,
            matnArabic = "الدِّينُ النَّصِيحَةُ",
            matnEnglish = "Religion is sincerity.",
            hadithGrading = "Sahih",
            hadithGradingScholar = null,
            hadithGradingSource = null,
            sourceReference = null,
            chains = emptyList(),
            referenceInfo = HadithReferenceInfo(
                primaryReferenceLabel = "Sahih Muslim 42",
                originalHadithId = "42",
                verifiedSunnahUrl = "https://sunnah.com/muslim:42"
            )
        )
        val formattedHadith = RecordExportFormatter.formatHadithText(hadithDetail)
        assertTrue(formattedHadith.contains("Sahih Muslim 42"))
        assertTrue(formattedHadith.contains("Hadith-KG ID: #42"))
        assertTrue(formattedHadith.contains("الدِّينُ النَّصِيحَةُ"))
        assertTrue(formattedHadith.contains("Religion is sincerity."))
        assertTrue(formattedHadith.contains("Hadith References | مراجع الحديث"))
        assertTrue(formattedHadith.contains("https://sunnah.com/muslim:42"))

        // 2. Narrator formatting
        val profile = NarratorFullProfile(
            databaseId = 1L,
            externalId = "31692",
            fullNameArabic = "مصعب بن عبد الرحمن بن عوف",
            nameEnglish = "Mus'ab ibn 'Abd al-Rahman ibn 'Awf",
            alternativeNames = null,
            kunyah = "أبو زرارة",
            lineage = "القرشي الزهري",
            birthDate = null,
            deathDate = null,
            generationTabaqa = "Tabi'i",
            locationPlaces = null,
            biographyArabic = null,
            biographyEnglish = null,
            familyInfo = null,
            recordedGrade = "Thiqah",
            tadlisFlag = null,
            ikhtilatFlag = null,
            isStub = false,
            isUnmatched = false,
            sourceReference = null,
            additionalFields = emptyList(),
            teachers = emptyList(),
            students = emptyList(),
            familyMembers = emptyList(),
            aqwal = listOf(
                AqwalDisplayItem(
                    idKey = "aqwal_1",
                    scholarNameArabic = "ابن حجر",
                    scholarNameEnglish = "Ibn Hajar",
                    statementArabic = "ثقة",
                    statementEnglishVerified = null,
                    sourceReference = "Tahdhib",
                    recordedEvaluation = "Thiqah"
                )
            )
        )
        val formattedNarrator = RecordExportFormatter.formatNarratorText(profile)
        assertTrue(formattedNarrator.contains("مصعب بن عبد الرحمن بن عوف"))
        assertTrue(formattedNarrator.contains("Mus'ab ibn 'Abd al-Rahman ibn 'Awf"))
        assertTrue(formattedNarrator.contains("Narrator Rawi ID: #31692"))
        assertTrue(formattedNarrator.contains("Kunyah: أبو زرارة"))
        assertTrue(formattedNarrator.contains("Recorded Grade: Thiqah"))
        assertTrue(formattedNarrator.contains("ابن حجر: ثقة"))

        // 3. Sanad formatting
        val chain = SanadChainDetail(
            databaseId = 1L,
            sanadExternalId = "777",
            label = "Kufan route",
            recordedDirectionNote = null,
            maxRank = null,
            narrators = listOf(
                SanadNarratorLink(
                    position = 0,
                    sequenceNumber = 1,
                    rawiExternalId = "4667",
                    nameArabic = "عبد الله بن إدريس",
                    nameEnglish = "Abdullah ibn Idris",
                    transmissionPhraseArabic = "حَدَّثَنَا",
                    isStub = false,
                    isUnmatched = false,
                    aqwalCount = 1
                ),
                SanadNarratorLink(
                    position = 1,
                    sequenceNumber = 2,
                    rawiExternalId = "909",
                    nameArabic = "إدريس بن يزيد",
                    nameEnglish = "Idris ibn Yazid",
                    transmissionPhraseArabic = "عَنْ",
                    isStub = false,
                    isUnmatched = false,
                    aqwalCount = 1
                )
            )
        )
        val formattedSanad = RecordExportFormatter.formatSanadText(hadithDetail, chain)
        assertTrue(formattedSanad.contains("Sanad Chain #777"))
        assertTrue(formattedSanad.contains("Linked Hadith: Sahih Muslim"))
        assertTrue(formattedSanad.contains("Hadith #42"))
        assertTrue(formattedSanad.contains("0. عبد الله بن إدريس [rawi_id #4667] — حَدَّثَنَا"))
        assertTrue(formattedSanad.contains("1. إدريس بن يزيد [rawi_id #909] — عَنْ"))
    }

    // =========================================================================
    // 4. Multilingual Search Query Engine
    // =========================================================================

    @Test
    fun multilingualQueryEngine_parsesEnglishFrenchConceptsTransliterationsAndCitations() {
        // Concept 1: Ramadan (English/French -> Arabic)
        val ramadanPlan = MultilingualHadithQueryEngine.analyzeQuery("Ramadan")
        assertTrue("Must extract normalized Arabic for Ramadan", ramadanPlan.arabicKeywords.contains("رمضان"))
        assertTrue(
            MultilingualHadithQueryEngine.matchesFields(
                ramadanPlan,
                "شَهْرُ رَمَضَانَ الَّذِي أُنْزِلَ فِيهِ الْقُرْآنُ"
            )
        )

        // Concept 2: Fasting / Jeûne
        val fastingPlan = MultilingualHadithQueryEngine.analyzeQuery("fasting")
        assertTrue("fasting must expand to صيام / صوم", fastingPlan.arabicKeywords.any { it == "صيام" || it == "صوم" })

        // Transliteration 1: Aisha / Aïcha
        val aishaPlan = MultilingualHadithQueryEngine.analyzeQuery("Aïcha")
        assertTrue("Aïcha must match Aisha and expand to عائشة", aishaPlan.arabicKeywords.any { it.contains("عائشة") || it.contains("عائشه") })
        assertTrue(
            MultilingualHadithQueryEngine.matchesFields(
                aishaPlan,
                "عَنْ عَائِشَةَ رَضِيَ اللَّهُ عَنْهَا قَالَتْ"
            )
        )

        // Transliteration 2: Abu Hurairah / Abou Hourayra
        val abuHurairahPlan = MultilingualHadithQueryEngine.analyzeQuery("Abou Hourayra")
        assertTrue("Abou Hourayra must expand to أبو هريرة", abuHurairahPlan.arabicKeywords.any { it.contains("أبو هريرة") || it.contains("ابو هريرة") })
        assertTrue(
            MultilingualHadithQueryEngine.matchesFields(
                abuHurairahPlan,
                "حَدَّثَنَا أَبُو هُرَيْرَةَ"
            )
        )

        // Citation 1: Sahih al-Bukhari 3456
        val bukhariCitation = MultilingualHadithQueryEngine.parseCitationQuery("Sahih al-Bukhari 3456")
        assertNotNull(bukhariCitation)
        assertEquals("3456", bukhariCitation?.hadithNumber)
        assertEquals("Sahih al-Bukhari", bukhariCitation?.matchedCollection?.englishName)

        // Citation 2: Boukhari 123 (French alias)
        val frenchCitation = MultilingualHadithQueryEngine.parseCitationQuery("Boukhari 123")
        assertNotNull(frenchCitation)
        assertEquals("123", frenchCitation?.hadithNumber)
        assertEquals("Sahih al-Bukhari", frenchCitation?.matchedCollection?.englishName)

        // Citation 3: Muslim Vol. 4, Book 34, Hadith 123
        val uscCitation = MultilingualHadithQueryEngine.parseCitationQuery("Muslim Vol. 4, Book 34, Hadith 123")
        assertNotNull(uscCitation)
        assertEquals("123", uscCitation?.hadithNumber)
        assertEquals("4", uscCitation?.volumeNumber)
        assertEquals("34", uscCitation?.bookNumber)
        assertEquals("Sahih Muslim", uscCitation?.matchedCollection?.englishName)

        // Numeric ID: 4567
        val idPlan = MultilingualHadithQueryEngine.analyzeQuery("4567")
        assertTrue(idPlan.numericIds.contains("4567"))
    }

    @Test
    fun multilingualSearchInRepository_findsMatchesAcrossLanguagesAndKeepsArabicUntouched() {
        val hadithDb = openHadithDb("stage10_search_${UUID.randomUUID()}.db")
        try {
            val advRepo = AdvancedStudiesRepository(database = hadithDb)
            val kgDao = hadithDb.hadithKgDao()

            runBlocking {
                kgDao.upsertDatabase(
                    AdvancedDatabaseEntity(
                        id = 1L,
                        slug = "bukhari-db",
                        nameEnglish = "Sahih al-Bukhari",
                        nameArabic = "صحيح البخاري",
                        description = "Bukhari",
                        repositoryUrl = "url",
                        authorAttribution = "Imam Bukhari",
                        licenseInfo = "Public Domain",
                        storageMode = "ROOM",
                        isInstalled = true
                    )
                )
                kgDao.upsertDatabase(
                    AdvancedDatabaseEntity(
                        id = 2L,
                        slug = "muslim-db",
                        nameEnglish = "Sahih Muslim",
                        nameArabic = "صحيح مسلم",
                        description = "Muslim",
                        repositoryUrl = "url",
                        authorAttribution = "Imam Muslim",
                        licenseInfo = "Public Domain",
                        storageMode = "ROOM",
                        isInstalled = true
                    )
                )

                kgDao.insertHadiths(
                    listOf(
                        KgHadithEntity(
                            databaseId = 1L,
                            externalId = "1899",
                            collectionNameArabic = "صحيح البخاري",
                            collectionNameEnglish = "Sahih al-Bukhari",
                            hadithNumber = "1899",
                            matnArabic = "مَنْ صَامَ رَمَضَانَ إِيمَانًا وَاحْتِسَابًا غُفِرَ لَهُ مَا تَقَدَّمَ مِنْ ذَنْبِهِ",
                            arabicTextNormalized = "من صام رمضان ايمانا واحتسابا غفر له ما تقدم من ذنبه",
                            matnEnglish = "Whoever observes fasts during the month of Ramadan...",
                            hadithGrading = "Sahih"
                        )
                    )
                )
                kgDao.insertHadiths(
                    listOf(
                        KgHadithEntity(
                            databaseId = 2L,
                            externalId = "2560",
                            collectionNameArabic = "صحيح مسلم",
                            collectionNameEnglish = "Sahih Muslim",
                            hadithNumber = "2560",
                            matnArabic = "إِذَا دَخَلَ رَمَضَانُ فُتِّحَتْ أَبْوَابُ الْجَنَّةِ",
                            arabicTextNormalized = "اذا دخل رمضان فتحت ابواب الجنة",
                            matnEnglish = "When Ramadan begins the gates of Paradise are opened...",
                            hadithGrading = "Sahih"
                        )
                    )
                )

                // Search by English concept "Ramadan"
                val ramadanResults = advRepo.searchHadiths("Ramadan")
                assertEquals("Search by 'Ramadan' must find both records across collections", 2, ramadanResults.size)
                // Assert collections kept separate
                val dbIds = ramadanResults.map { it.databaseId }.toSet()
                assertEquals(setOf(1L, 2L), dbIds)
                // Assert original Arabic matn is verbatim
                assertTrue(ramadanResults.any { it.matnArabic.contains("مَنْ صَامَ رَمَضَانَ") })
                assertTrue(ramadanResults.any { it.matnArabic.contains("إِذَا دَخَلَ رَمَضَانُ") })

                // Search by citation "Bukhari 1899"
                val citationResults = advRepo.searchHadiths("Bukhari 1899")
                assertEquals(1, citationResults.size)
                assertEquals("1899", citationResults[0].hadithExternalId)
                assertEquals(1L, citationResults[0].databaseId)

                // Search by numeric ID "2560"
                val idResults = advRepo.searchHadiths("2560")
                assertEquals(1, idResults.size)
                assertEquals("2560", idResults[0].hadithExternalId)
                assertEquals(2L, idResults[0].databaseId)
            }
        } finally {
            hadithDb.close()
        }
    }
}
