package com.sadaqahapps.hadithlibrary

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.sadaqahapps.hadithlibrary.data.kg.remote.HadithKgOnlineClient
import com.sadaqahapps.hadithlibrary.data.local.HadithDatabase
import com.sadaqahapps.hadithlibrary.data.local.model.ClassicalEvidenceClassifier
import com.sadaqahapps.hadithlibrary.data.local.model.ClassicalReviewTier
import com.sadaqahapps.hadithlibrary.data.local.model.ClassicalReviewTierFilter
import com.sadaqahapps.hadithlibrary.data.local.model.ClassicalUserFacingText
import com.sadaqahapps.hadithlibrary.data.local.model.EvidenceClassification
import com.sadaqahapps.hadithlibrary.data.local.rijal.RijalDatabase
import com.sadaqahapps.hadithlibrary.data.local.rijal.RijalDatabaseTriggers
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalBiography
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalIdentityReview
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalSourcePassage
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalTranscriptionReview
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.BiographyVerificationStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.IdentityReviewOutcome
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.PassageVerificationStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.RightsStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.TranscriptionApprovalStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.repository.RawiLookupResult
import com.sadaqahapps.hadithlibrary.data.local.rijal.repository.RijalSupplementRepository
import com.sadaqahapps.hadithlibrary.data.local.rijal.seed.Stage7ReviewMetadataBundle
import com.sadaqahapps.hadithlibrary.data.local.rijal.seed.Stage7ReviewMetadataLoader
import com.sadaqahapps.hadithlibrary.data.local.rijal.seed.WellcomePdmPilotSeeder
import com.sadaqahapps.hadithlibrary.data.local.rijal.util.TranscriptionHashUtil
import com.sadaqahapps.hadithlibrary.data.repository.AdvancedStudiesRepository
import com.sadaqahapps.hadithlibrary.data.repository.HadithRepository
import com.sadaqahapps.hadithlibrary.ui.screens.advanced.NarratorProfileScreen
import com.sadaqahapps.hadithlibrary.ui.screens.advanced.SearchNarratorsScreen
import com.sadaqahapps.hadithlibrary.ui.screens.settings.AboutSadaqahAppsScreen
import com.sadaqahapps.hadithlibrary.ui.screens.settings.FirstLaunchScholarlyDisclaimerDialog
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
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Stage9ClassicalResearchTest {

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

    private fun openRijalDb(name: String): RijalDatabase {
        val dbFile = context.getDatabasePath(name)
        dbFile.parentFile?.mkdirs()
        tempDbFiles.add(dbFile)
        return Room.databaseBuilder(context, RijalDatabase::class.java, name)
            .addCallback(object : androidx.room.RoomDatabase.Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    super.onCreate(db)
                    RijalDatabase.ensureInitialSourcesSeeded(db)
                    RijalDatabaseTriggers.installTriggers(db)
                }

                override fun onOpen(db: SupportSQLiteDatabase) {
                    super.onOpen(db)
                    RijalDatabase.ensureInitialSourcesSeeded(db)
                    RijalDatabaseTriggers.installTriggers(db)
                }
            })
            .build()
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
            .addCallback(object : androidx.room.RoomDatabase.Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    super.onCreate(db)
                    db.execSQL(
                        """
                        INSERT OR IGNORE INTO user_preferences
                        (id, arabicFontSizeSp, englishFontSizeSp, arabicFontChoice, themePreference, showArabicDiacritics, readingLayout, hasAcknowledgedScholarlyDisclaimer, scholarlyDisclaimerAcknowledgedAtEpochMs)
                        VALUES (1, 22.0, 15.5, 'CLASSIC_NASKH', 'LIGHT', 1, 'STACKED', 0, NULL)
                        """.trimIndent()
                    )
                }
            })
            .build()
    }

    private fun loadAssetText(path: String): String {
        val local = File("src/main/assets/$path")
        if (local.exists()) return local.readText(Charsets.UTF_8)
        return context.assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    private fun loadStage7Bundle(): Stage7ReviewMetadataBundle =
        Stage7ReviewMetadataLoader.parseJson(loadAssetText(Stage7ReviewMetadataLoader.ASSET_PATH))

    private fun createSeededRijalRepository(db: RijalDatabase): RijalSupplementRepository {
        val pilotJson = loadAssetText(WellcomePdmPilotSeeder.ASSET_PATH)
        val stage7Bundle = loadStage7Bundle()
        return RijalSupplementRepository(
            rijalDao = db.rijalDao(),
            rawiLookup = { id -> RawiLookupResult.Exists("test-$id") },
            onBeforeRead = { WellcomePdmPilotSeeder.seedFromJson(db, pilotJson) },
            stage7MetadataProvider = { stage7Bundle }
        )
    }

    @Test
    fun all29PassagesAreSearchableWithExactTiersAndZeroBlockedCanonicalExposure() = runBlocking {
        val db = openRijalDb("stage9_search_${UUID.randomUUID()}.db")
        try {
            val repo = createSeededRijalRepository(db)

            val allPassages = repo.searchClassicalPassages()
            assertEquals(29, allPassages.size)

            val tier1 = repo.searchClassicalPassages(tierFilter = ClassicalReviewTierFilter.TIER_1)
            val tier2 = repo.searchClassicalPassages(tierFilter = ClassicalReviewTierFilter.TIER_2)
            val tier3a = repo.searchClassicalPassages(tierFilter = ClassicalReviewTierFilter.TIER_3A_AMBIGUOUS)
            val tier3b = repo.searchClassicalPassages(tierFilter = ClassicalReviewTierFilter.TIER_3B_UNMATCHED)

            assertEquals(12, tier1.size)
            assertEquals(8, tier2.size)
            assertEquals(2, tier3a.size)
            assertEquals(7, tier3b.size)

            // Tier 3B unmatched passages must preserve rawiId == null without invented synthetic IDs.
            assertTrue(tier3b.all { it.rawiId == null && it.evidenceClassification == EvidenceClassification.UNRESOLVED })
            // Tier 3A ambiguous passages (59415 & 4615) stay UNRESOLVED.
            assertEquals(setOf(59415L, 4615L), tier3a.mapNotNull { it.rawiId }.toSet())
            assertTrue(tier3a.all { it.evidenceClassification == EvidenceClassification.UNRESOLVED })

            // Zero technical auto-promotion
            assertTrue(allPassages.all { it.passageHumanStatus == PassageVerificationStatus.UNVERIFIED.name })
            assertTrue(allPassages.all { it.transcriptionApprovalStatus == TranscriptionApprovalStatus.PENDING.name })

            // Query by Arabic without diacritics, printed page, and rawi_id
            val qabisahByArabic = repo.searchClassicalPassages(query = "قبيصة بن ذؤيب")
            assertEquals(1, qabisahByArabic.size)
            assertEquals(6453L, qabisahByArabic.first().rawiId)
            assertEquals(EvidenceClassification.UNRESOLVED, qabisahByArabic.first().evidenceClassification)
            assertFalse(qabisahByArabic.first().conflictingEvidence.isNullOrBlank())

            val urwaById = repo.searchClassicalPassages(query = "5594")
            assertEquals(1, urwaById.size)
            assertEquals("132–133", urwaById.first().printedPage)
            assertNotNull(urwaById.first().urwaAddendum)

            // Classical sources overview preserves 2 cleared vs 8 blocked canonical sources with 0 blocked text
            val sourcesOverview = repo.getClassicalSourcesOverview()
            assertEquals(2, sourcesOverview.clearedSources.size)
            assertEquals(8, sourcesOverview.blockedCanonicalSources.size)
            assertTrue(sourcesOverview.blockedCanonicalSources.all {
                it.redistributionStatus == RightsStatus.NOT_CLEARED.name && it.passageCountInDb == 0
            })
        } finally {
            db.close()
        }
    }

    @Test
    fun urwaProfile5594ExposesFiveStructuredSectionsAndAddendumWhileKeepingVerifiedQueriesFailClosed() = runBlocking {
        val db = openRijalDb("stage9_urwa_${UUID.randomUUID()}.db")
        try {
            val repo = createSeededRijalRepository(db)

            // Fail-closed verified APIs MUST remain strictly empty/null until human review approves records
            assertNull(repo.getSupplementaryNarratorData(5594L) { null })
            assertTrue(repo.getVerifiedBiographiesForRawi(5594L).isEmpty())

            // Stage 9 transparent source-backed research data returns all 5 structured sections
            val research = repo.getSourceBackedResearchData(5594L)
            assertNotNull(research)
            research!!

            assertEquals(1, research.biographies.size)
            val bio = research.biographies.first()
            assertEquals(EvidenceClassification.UNRESOLVED, bio.evidenceClassification)
            assertEquals("UNDER_REVIEW", bio.technicalStatus)
            assertEquals(PassageVerificationStatus.UNVERIFIED.name, bio.passageHumanStatus)

            // Continuation addendum pp. 134–135 preserved cleanly
            val addendum = research.urwaAddendum
            assertNotNull(addendum)
            assertEquals("134–135", addendum!!.pagesInspected)
            assertTrue(addendum.biographyComplete)
            assertTrue(addendum.deathReportArabicExcerpt.contains("سنة اربع وتسعين"))
            assertTrue(addendum.deathReportNote.contains("بمحاج"))

            // Evaluations strictly preserve al-Wāqidī (d. 207) attribution & caution
            assertTrue(research.evaluations.isNotEmpty())
            val waqidiEval = research.evaluations.first()
            assertTrue(
                waqidiEval.criticNameArabic.contains("واقد") ||
                    waqidiEval.criticKunyaAndNisba.orEmpty().contains("الواقدي")
            )
            assertNotNull(waqidiEval.uncertainAttributionNote)
            assertEquals(EvidenceClassification.UNRESOLVED, waqidiEval.evidenceClassification)

            // Teachers & reverse-lookup students present with exact Arabic wording
            assertTrue(research.teachers.isNotEmpty())
            assertTrue(research.teachers.all { it.exactArabicWording.isNotBlank() })
            assertTrue(research.students.isNotEmpty())
            assertTrue(research.students.all { !it.isTeacherOfTarget && it.exactArabicWording.isNotBlank() })

            // Sources registry covers both cleared and blocked canonical works
            assertEquals(2, research.sourcesOverview.clearedSources.size)
            assertEquals(8, research.sourcesOverview.blockedCanonicalSources.size)
        } finally {
            db.close()
        }
    }

    @Test
    fun tier3aAmbiguousNarrator59415ExposesUnlinkedCandidateNoticeWithZeroLinkedBiographyRows() = runBlocking {
        val db = openRijalDb("stage9_ambig_${UUID.randomUUID()}.db")
        try {
            val repo = createSeededRijalRepository(db)
            val research = repo.getSourceBackedResearchData(59415L)
            assertNotNull(research)
            research!!
            assertEquals(EvidenceClassification.UNRESOLVED, research.summaryClassification)
            assertEquals(1, research.biographies.size)
            assertNull(research.biographies.first().biographyId)
            assertEquals(ClassicalReviewTier.TIER_3A_AMBIGUOUS, research.biographies.first().reviewTier)
            assertTrue(research.evaluations.isEmpty())
            assertTrue(research.teachers.isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun evidenceClassificationDistinguishesSingleSourceAttestedFromCrossSourceCorroboratedWithoutReviewPromotion() = runBlocking {
        // Pure epistemic classifier checks
        assertEquals(
            EvidenceClassification.SOURCE_ATTESTED,
            ClassicalEvidenceClassifier.classifyRecord(distinctClearedSourceIds = listOf(9L))
        )
        assertEquals(
            EvidenceClassification.CROSS_SOURCE_CORROBORATED,
            ClassicalEvidenceClassifier.classifyRecord(distinctClearedSourceIds = listOf(9L, 10L))
        )
        assertEquals(
            EvidenceClassification.UNRESOLVED,
            ClassicalEvidenceClassifier.classifyRecord(
                distinctClearedSourceIds = listOf(9L, 10L),
                hasConflictOrOrthographyFlag = true
            )
        )

        // End-to-end DB check: two distinct CLEARED sources (Ibn Saʿd + al-Nawawī) yield CROSS_SOURCE_CORROBORATED
        // even though technical review statuses remain UNVERIFIED / UNDER_REVIEW.
        val db = openRijalDb("stage9_corrob_${UUID.randomUUID()}.db")
        try {
            val repo = createSeededRijalRepository(db)
            val pilotSummaryFirst = repo.getClassicalSourcesOverview()
            val nawawiSource = pilotSummaryFirst.clearedSources.first { it.workTitleArabic.contains("تهذيب") }

            val dao = db.rijalDao()
            val secondPassageText = "ترجمة ثانية من تهذيب الأسماء واللغات لبيان تعدد المصادر."
            val secondSha = TranscriptionHashUtil.computeSha256Hex(secondPassageText)
            val passage2Id = dao.insertPassage(
                RijalSourcePassage(
                    sourceId = nawawiSource.sourceId,
                    rawiId = 31692L,
                    volume = "1",
                    printedPage = "45",
                    digitalPageOrLeaf = "scan 25",
                    entryHeadingArabic = "مصعب بن عبد الرحمن",
                    transcribedTextArabic = secondPassageText,
                    humanVerificationStatus = PassageVerificationStatus.UNVERIFIED.name
                )
            )
            val tr2Id = dao.insertTranscriptionReview(
                RijalTranscriptionReview(
                    sourcePassageId = passage2Id,
                    transcribedText = secondPassageText,
                    verificationMethod = "AI_IMAGE_INSPECTION_OF_IIIF_SCAN",
                    reviewer = "Test Visual Review",
                    approvalStatus = TranscriptionApprovalStatus.PENDING.name,
                    reviewedTextSha256 = secondSha
                )
            )
            val ir2Id = dao.insertIdentityReview(
                RijalIdentityReview(
                    rawiId = 31692L,
                    candidateSourceEntry = "مصعب بن عبد الرحمن (Tahdhīb)",
                    nameComparison = "Exact match",
                    reviewOutcome = IdentityReviewOutcome.PROBABLE.name,
                    reviewer = "Test"
                )
            )
            dao.insertBiography(
                RijalBiography(
                    rawiId = 31692L,
                    sourcePassageId = passage2Id,
                    identityReviewId = ir2Id,
                    transcriptionReviewId = tr2Id,
                    biographyArabic = secondPassageText,
                    verificationStatus = BiographyVerificationStatus.UNDER_REVIEW.name
                )
            )

            // 31692 is Tier 1 with no conflicts and now attested in BOTH Ibn Saʿd and al-Nawawī:
            val research31692 = repo.getSourceBackedResearchData(31692L)
            assertNotNull(research31692)
            assertEquals(2, research31692!!.biographies.size)
            assertEquals(EvidenceClassification.CROSS_SOURCE_CORROBORATED, research31692.summaryClassification)
            assertTrue(research31692.biographies.all { it.technicalStatus == BiographyVerificationStatus.UNDER_REVIEW.name })
            // Fail-closed verified read still refuses both unapproved records:
            assertNull(repo.getSupplementaryNarratorData(31692L) { null })
        } finally {
            db.close()
        }
    }

    @Test
    fun advancedRepositoryAttachesClassicalEvidenceInOnlineOfflineFallbackMode() = runBlocking {
        val rijalDb = openRijalDb("stage9_adv_rijal_${UUID.randomUUID()}.db")
        val hadithDb = openHadithDb("stage9_adv_hadith_${UUID.randomUUID()}.db")
        try {
            val rijalRepo = createSeededRijalRepository(rijalDb)
            // Unreachable local closed port ensures online client fails cleanly without external network.
            val unreachableClient = HadithKgOnlineClient(sourceUrl = "http://127.0.0.1:1/hadith-kg.db")
            val advRepo = AdvancedStudiesRepository(
                database = hadithDb,
                rijalSupplementRepository = rijalRepo,
                onlineClient = unreachableClient
            )

            val profile = advRepo.getNarratorProfile(
                databaseId = HadithKgOnlineClient.ONLINE_DATABASE_ID,
                rawiExternalId = "5594",
                fallbackNameArabic = "عروة بن الزبير بن العوام"
            )
            assertNotNull(profile)
            val loadedResearch = profile!!.sourceBackedResearch
            assertNotNull(loadedResearch)
            assertEquals(1, loadedResearch!!.biographies.size)
            assertNotNull(loadedResearch.urwaAddendum)
            assertNull(profile.supplementaryData)
        } finally {
            hadithDb.close()
            rijalDb.close()
        }
    }

    @Test
    fun scholarlyDisclaimerFlagMigratesAndPersistsAfterAcknowledgement() = runBlocking {
        val dbName = "stage9_disclaimer_${UUID.randomUUID()}.db"
        val db = openHadithDb(dbName)
        try {
            val repo = HadithRepository(db)
            val initialStored = repo.observeStoredPreferences().first()
            assertNotNull(initialStored)
            assertFalse(initialStored!!.hasAcknowledgedScholarlyDisclaimer)

            repo.acknowledgeScholarlyDisclaimer()
            val updatedStored = repo.observeStoredPreferences().first()
            assertNotNull(updatedStored)
            assertTrue(updatedStored!!.hasAcknowledgedScholarlyDisclaimer)
            assertNotNull(updatedStored.scholarlyDisclaimerAcknowledgedAtEpochMs)
        } finally {
            db.close()
        }
    }

    @Test
    fun hadithDatabaseMigration2To3PreservesExistingPreferencesAndAddsDisclaimerColumns() {
        val dbFile = context.getDatabasePath("stage9_mig23_${UUID.randomUUID()}.db")
        dbFile.parentFile?.mkdirs()
        tempDbFiles.add(dbFile)

        val sqliteDb = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        try {
            sqliteDb.execSQL(
                """
                CREATE TABLE user_preferences (
                    id INTEGER NOT NULL PRIMARY KEY,
                    arabicFontSizeSp REAL NOT NULL,
                    englishFontSizeSp REAL NOT NULL,
                    arabicFontChoice TEXT NOT NULL,
                    themePreference TEXT NOT NULL,
                    showArabicDiacritics INTEGER NOT NULL,
                    readingLayout TEXT NOT NULL
                )
                """.trimIndent()
            )
            sqliteDb.execSQL(
                """
                INSERT INTO user_preferences VALUES (1, 26.0, 16.0, 'CLASSIC_NASKH', 'DARK', 1, 'STACKED')
                """.trimIndent()
            )
            val supportDb = androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory()
                .create(
                    androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                        .name(dbFile.absolutePath)
                        .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(2) {
                            override fun onCreate(db: SupportSQLiteDatabase) {}
                            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                        })
                        .build()
                ).writableDatabase
            try {
                HadithDatabase.MIGRATION_2_3.migrate(supportDb)
                supportDb.query(
                    "SELECT arabicFontSizeSp, themePreference, hasAcknowledgedScholarlyDisclaimer, scholarlyDisclaimerAcknowledgedAtEpochMs FROM user_preferences WHERE id = 1"
                ).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals(26.0, cursor.getDouble(0), 0.01)
                    assertEquals("DARK", cursor.getString(1))
                    assertEquals(0, cursor.getInt(2))
                    assertTrue(cursor.isNull(3))
                }
            } finally {
                supportDb.close()
            }
        } finally {
            sqliteDb.close()
        }
    }

    private fun assertNoHumanReviewWorkflowInUi() {
        val forbiddenTerms = listOf(
            "Pending Human Verification",
            "pending human",
            "Awaiting human verification",
            "UNVERIFIED",
            "UNDER_REVIEW",
            "Human Status:",
            "Human:",
            "Bio Status:",
            "Eval Status:",
            "Pending Peer Identity",
            "human scholarly approval",
            "human scholar",
            "human reviewer",
            "Stage 6 pilot",
            "Tier 1 ·",
            "Tier 2 ·",
            "Tier 3A",
            "Tier 3B",
            "Blocked from verification"
        )
        for (term in forbiddenTerms) {
            val matches = composeRule.onAllNodes(
                hasText(term, substring = true, ignoreCase = true),
                useUnmergedTree = true
            ).fetchSemanticsNodes()
            assertTrue(
                "Unexpected internal human-review workflow text visible in UI: '$term'",
                matches.isEmpty()
            )
        }
    }

    @Test
    fun firstLaunchDisclaimerAndAboutScreenAndClassicalPassageSearchUiBehaveCorrectly() {
        var acknowledged = false
        composeRule.setContent {
            SadaqahHadithTheme {
                FirstLaunchScholarlyDisclaimerDialog(
                    onAcknowledge = { acknowledged = true }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("scholarly_disclaimer_dialog").assertIsDisplayed()
        composeRule.onNode(
            hasText("Source-Attributed Classical Biographies", substring = true)
        ).assertIsDisplayed()
        assertNoHumanReviewWorkflowInUi()
        composeRule.onNodeWithTag("acknowledge_scholarly_disclaimer_button").assertIsDisplayed()
        composeRule.onNodeWithTag("acknowledge_scholarly_disclaimer_button").performClick()
        composeRule.waitForIdle()
        assertTrue(acknowledged)
    }

    @Test
    fun aboutScreenDisplaysPermanentScholarlyDisclaimerCardWithoutHumanReviewWorkflow() {
        composeRule.setContent {
            SadaqahHadithTheme {
                AboutSadaqahAppsScreen(
                    collections = emptyList(),
                    onBackClick = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("about_scholarly_disclaimer_card").performScrollTo().assertIsDisplayed()
        composeRule.onNode(
            hasText("Source-Attributed Classical Biographies", substring = true)
        ).performScrollTo().assertIsDisplayed()
        assertNoHumanReviewWorkflowInUi()
    }

    @Test
    fun searchNarratorsScreenSwitchesToClassicalPassagesAndOpensDetailDialogWithoutReviewQueueText() {
        val rijalDb = openRijalDb("stage9_ui_rijal_${UUID.randomUUID()}.db")
        val hadithDb = openHadithDb("stage9_ui_hadith_${UUID.randomUUID()}.db")
        try {
            val rijalRepo = createSeededRijalRepository(rijalDb)
            // Pre-seed synchronously before Compose test renders so coroutine queries finish fast.
            runBlocking { rijalRepo.searchClassicalPassages() }
            val advRepo = AdvancedStudiesRepository(
                database = hadithDb,
                rijalSupplementRepository = rijalRepo
            )
            composeRule.setContent {
                SadaqahHadithTheme {
                    SearchNarratorsScreen(
                        databases = emptyList(),
                        repository = advRepo,
                        initialOnlineMode = false,
                        onBackClick = {},
                        onOpenDatabasesClick = {},
                        onNarratorClick = { _, _, _ -> }
                    )
                }
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("search_scope_classical_passages").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodes(hasTestTag("classical_passages_list"))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("classical_passages_notice_banner").assertIsDisplayed()
            assertNoHumanReviewWorkflowInUi()

            // Scroll to ordinary classical passage (Mus'ab ibn 'Abd al-Rahman) and inspect dialog
            composeRule.onNodeWithTag("classical_passages_list")
                .performScrollToNode(hasTestTag("classical_passage_card_musab_ibn_abd_al_rahman"))
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("classical_passage_inspect_musab_ibn_abd_al_rahman")
                .performScrollTo()
                .performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodes(hasTestTag("classical_passage_detail_dialog"))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("classical_passage_detail_dialog").assertIsDisplayed()
            assertNoHumanReviewWorkflowInUi()
            composeRule.onNodeWithTag("passage_dialog_close_button")
                .performScrollTo()
                .performClick()
            composeRule.waitForIdle()

            // Filter to unmatched classical references
            composeRule.onNodeWithTag("classical_tier_filter_tier_3b_unmatched").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodes(hasTestTag("classical_passages_list"))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("classical_passages_list").assertIsDisplayed()
            composeRule.onNode(
                hasText("Reference Only (No Hadith-KG ID)", substring = true),
                useUnmergedTree = true
            ).performScrollTo().assertIsDisplayed()
            assertNoHumanReviewWorkflowInUi()
        } finally {
            hadithDb.close()
            rijalDb.close()
        }
    }

    @Test
    fun narratorProfile31692DisplaysClassicalBiographyNormallyWithZeroHumanReviewBanner() {
        val rijalDb = openRijalDb("stage9_ui_31692_${UUID.randomUUID()}.db")
        val hadithDb = openHadithDb("stage9_ui_hadith_31692_${UUID.randomUUID()}.db")
        try {
            val rijalRepo = createSeededRijalRepository(rijalDb)
            runBlocking { rijalRepo.searchClassicalPassages() }
            val unreachableClient = HadithKgOnlineClient(sourceUrl = "http://127.0.0.1:1/hadith-kg.db")
            val advRepo = AdvancedStudiesRepository(
                database = hadithDb,
                rijalSupplementRepository = rijalRepo,
                onlineClient = unreachableClient
            )
            composeRule.setContent {
                SadaqahHadithTheme {
                    NarratorProfileScreen(
                        databaseId = HadithKgOnlineClient.ONLINE_DATABASE_ID,
                        rawiExternalId = "31692",
                        fallbackNameArabic = "مصعب بن عبد الرحمن بن عوف",
                        repository = advRepo,
                        onBackClick = {},
                        onRelatedNarratorClick = { _, _, _ -> },
                        onAssociatedSanadClick = { _, _, _ -> }
                    )
                }
            }
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodes(hasTestTag("narrator_profile_list"))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("narrator_profile_list")
                .performScrollToNode(hasTestTag("narrator_section_bio"))
            composeRule.waitForIdle()
            assertTrue(
                composeRule.onAllNodes(hasTestTag("rijal_staging_status_banner"))
                    .fetchSemanticsNodes().isEmpty()
            )
            assertNoHumanReviewWorkflowInUi()

            composeRule.onNodeWithTag("narrator_profile_list")
                .performScrollToNode(hasTestTag("narrator_section_aqwal"))
            composeRule.waitForIdle()
            composeRule.onNode(
                hasText("وكان ثقة قليل الحديث", substring = true),
                useUnmergedTree = true
            ).assertIsDisplayed()
            assertNoHumanReviewWorkflowInUi()
        } finally {
            hadithDb.close()
            rijalDb.close()
        }
    }

    @Test
    fun narratorProfile5594UrwaDisplaysSectionsAndAddendumWithoutHumanReviewWorkflow() {
        val rijalDb = openRijalDb("stage9_ui_5594_${UUID.randomUUID()}.db")
        val hadithDb = openHadithDb("stage9_ui_hadith_5594_${UUID.randomUUID()}.db")
        try {
            val rijalRepo = createSeededRijalRepository(rijalDb)
            runBlocking { rijalRepo.searchClassicalPassages() }
            val unreachableClient = HadithKgOnlineClient(sourceUrl = "http://127.0.0.1:1/hadith-kg.db")
            val advRepo = AdvancedStudiesRepository(
                database = hadithDb,
                rijalSupplementRepository = rijalRepo,
                onlineClient = unreachableClient
            )
            composeRule.setContent {
                SadaqahHadithTheme {
                    NarratorProfileScreen(
                        databaseId = HadithKgOnlineClient.ONLINE_DATABASE_ID,
                        rawiExternalId = "5594",
                        fallbackNameArabic = "عروة بن الزبير بن العوام",
                        repository = advRepo,
                        onBackClick = {},
                        onRelatedNarratorClick = { _, _, _ -> },
                        onAssociatedSanadClick = { _, _, _ -> }
                    )
                }
            }
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodes(hasTestTag("narrator_profile_list"))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            for (sectionTag in listOf(
                "narrator_section_bio",
                "urwa_continuation_addendum_card",
                "narrator_section_teachers",
                "narrator_section_students",
                "narrator_section_aqwal"
            )) {
                composeRule.onNodeWithTag("narrator_profile_list")
                    .performScrollToNode(hasTestTag(sectionTag))
                composeRule.waitForIdle()
                assertNoHumanReviewWorkflowInUi()
            }
        } finally {
            hadithDb.close()
            rijalDb.close()
        }
    }

    @Test
    fun narratorProfile59415DisplaysIdentityUnresolvedNoticeWithoutHumanReviewPhrasing() {
        val rijalDb = openRijalDb("stage9_ui_59415_${UUID.randomUUID()}.db")
        val hadithDb = openHadithDb("stage9_ui_hadith_59415_${UUID.randomUUID()}.db")
        try {
            val rijalRepo = createSeededRijalRepository(rijalDb)
            runBlocking { rijalRepo.searchClassicalPassages() }
            val unreachableClient = HadithKgOnlineClient(sourceUrl = "http://127.0.0.1:1/hadith-kg.db")
            val advRepo = AdvancedStudiesRepository(
                database = hadithDb,
                rijalSupplementRepository = rijalRepo,
                onlineClient = unreachableClient
            )
            composeRule.setContent {
                SadaqahHadithTheme {
                    NarratorProfileScreen(
                        databaseId = HadithKgOnlineClient.ONLINE_DATABASE_ID,
                        rawiExternalId = "59415",
                        fallbackNameArabic = "إبراهيم بن نعيم النحام",
                        repository = advRepo,
                        onBackClick = {},
                        onRelatedNarratorClick = { _, _, _ -> },
                        onAssociatedSanadClick = { _, _, _ -> }
                    )
                }
            }
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodes(hasTestTag("narrator_profile_list"))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("narrator_profile_list")
                .performScrollToNode(hasTestTag("narrator_section_bio"))
            composeRule.onNodeWithTag("rijal_staging_status_banner")
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNode(
                hasText("Identity unresolved", substring = true),
                useUnmergedTree = true
            ).assertIsDisplayed()
            assertNoHumanReviewWorkflowInUi()
        } finally {
            hadithDb.close()
            rijalDb.close()
        }
    }

    @Test
    fun classicalUserFacingTextCleansInternalReviewPhrasingAcrossAllStage7Notes() {
        val bundle = loadStage7Bundle()
        for (entry in bundle.entriesBySha256.values) {
            val cleaned = ClassicalUserFacingText.formatIssueNote(entry.conflictingEvidence)
            assertFalse("human scholar leaked in: $cleaned", cleaned.contains("human scholar", ignoreCase = true))
            assertFalse("human reviewer leaked in: $cleaned", cleaned.contains("human reviewer", ignoreCase = true))
            assertFalse("pending review leaked in: $cleaned", cleaned.contains("pending human", ignoreCase = true))
            assertFalse("blocked verification leaked in: $cleaned", cleaned.contains("Blocked from verification", ignoreCase = true))
        }
        val addendumNote = ClassicalUserFacingText.formatIssueNote(bundle.urwaCompletionAddendum?.deathReportNote)
        assertFalse(addendumNote.contains("human scholar", ignoreCase = true))
        assertFalse(addendumNote.contains("Stage 6 pilot", ignoreCase = true))
        assertTrue(addendumNote.contains("بمحاج"))
    }
}
