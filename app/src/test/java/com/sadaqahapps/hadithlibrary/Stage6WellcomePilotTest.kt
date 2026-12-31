package com.sadaqahapps.hadithlibrary

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.sadaqahapps.hadithlibrary.data.local.rijal.RijalDatabase
import com.sadaqahapps.hadithlibrary.data.local.rijal.RijalDatabaseTriggers
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalBiography
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalCritic
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalEvaluation
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalIdentityReview
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalSourcePassage
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalTranscriptionReview
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.BiographyVerificationStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.IdentityReviewOutcome
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.PassageVerificationStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.RecordVerificationStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.RightsStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.TranscriptionApprovalStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.repository.RawiLookupResult
import com.sadaqahapps.hadithlibrary.data.local.rijal.repository.RijalSupplementRepository
import com.sadaqahapps.hadithlibrary.data.local.rijal.seed.WellcomePdmPilotSeeder
import com.sadaqahapps.hadithlibrary.data.local.rijal.util.TranscriptionHashUtil
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * Stage 6 verification suite exercising the real Wellcome Collection PDM 1.0 asset bundle
 * against actual Android SQLite / Room v3 via Robolectric.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Stage6WellcomePilotTest {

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

    private fun openFileDb(name: String): RijalDatabase {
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

    private fun loadPilotJson(): String {
        val assetFile = File("src/main/assets/${WellcomePdmPilotSeeder.ASSET_PATH}")
        if (assetFile.exists()) return assetFile.readText(Charsets.UTF_8)
        return context.assets.open(WellcomePdmPilotSeeder.ASSET_PATH)
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
    }

    @Test
    fun seedRegistersTwoClearedSourcesAndKeepsAllEightCanonicalSourcesBlocked() = runBlocking {
        val dbName = "stage6_rights_${UUID.randomUUID()}.db"
        val db = openFileDb(dbName)
        try {
            val json = loadPilotJson()
            val summary = WellcomePdmPilotSeeder.seedFromJson(db, json)
            assertFalse(summary.skippedAlreadySeeded)
            assertEquals(2, summary.clearedSourcesInserted)

            val dao = db.rijalDao()
            val repo = RijalSupplementRepository(dao)
            val sources = dao.getAllSources().first()
            assertEquals(10, sources.size)

            val canonicalTitles = RijalDatabase.INITIAL_SOURCES.map { it.titleArabic }.toSet()
            var blockedCount = 0
            var clearedCount = 0
            for (src in sources) {
                if (src.workTitleArabic in canonicalTitles) {
                    assertFalse("Canonical source ${src.workTitleArabic} must remain NOT_CLEARED", repo.isDistributable(src.id))
                    val rights = dao.getRightsBySourceId(src.id)
                    assertEquals(RightsStatus.NOT_CLEARED.name, rights?.apkRedistributionPermission)
                    blockedCount++
                } else {
                    assertTrue("Wellcome PDM source ${src.workTitleArabic} must be CLEARED", repo.isDistributable(src.id))
                    val rights = dao.getRightsBySourceId(src.id)
                    assertEquals(RightsStatus.CLEARED.name, rights?.apkRedistributionPermission)
                    assertNotNull(rights?.permissionDocumentReference)
                    assertTrue(rights!!.permissionDocumentReference!!.contains("creativecommons.org/publicdomain/mark/1.0/"))
                    clearedCount++
                }
            }
            assertEquals(8, blockedCount)
            assertEquals(2, clearedCount)

            // Idempotency check
            val second = WellcomePdmPilotSeeder.seedFromJson(db, json)
            assertTrue(second.skippedAlreadySeeded)
            assertEquals(10, dao.getSourceCount())
        } finally {
            db.close()
        }
    }

    @Test
    fun stagedEntriesMatchHashesPersistAcrossReopenAndAreExcludedFromVerifiedReads() = runBlocking {
        val dbName = "stage6_staging_${UUID.randomUUID()}.db"
        val json = loadPilotJson()
        val db1 = openFileDb(dbName)
        val summary = WellcomePdmPilotSeeder.seedFromJson(db1, json)
        assertEquals(29, summary.passagesInserted)
        assertEquals(29, summary.transcriptionReviewsInserted)
        assertEquals(22, summary.identityReviewsInserted)
        assertEquals(2, summary.criticsInserted)
        assertEquals(20, summary.biographiesInserted)
        assertEquals(14, summary.evaluationsInserted)
        assertEquals(51, summary.relationshipsInserted)
        db1.close()

        // Reopen DB from disk to prove SQLite persistence
        val db2 = openFileDb(dbName)
        try {
            val dao = db2.rijalDao()
            val repo = RijalSupplementRepository(dao)

            val ibnsad = dao.getSourcesByWorkTitle("الطبقات الكبير (الجزء الخامس)").first()
            val passages = dao.getPassagesBySourceId(ibnsad.id)
            assertEquals(29, passages.size)

            // Every passage must remain UNVERIFIED and have a matching exact UTF-8 SHA-256 review
            for (p in passages) {
                assertEquals(PassageVerificationStatus.UNVERIFIED.name, p.humanVerificationStatus)
                val reviews = dao.getReviewsForPassage(p.id)
                assertEquals(1, reviews.size)
                val rev = reviews.first()
                assertEquals(TranscriptionApprovalStatus.PENDING.name, rev.approvalStatus)
                assertTrue(rev.reviewer.contains("AI Visual Inspection"))
                assertTrue(TranscriptionHashUtil.matches(p.transcribedTextArabic, rev.reviewedTextSha256))
            }

            // ZERO staged entries may leak into authoritative verified reads!
            val sampleMatchedIds = listOf(31692L, 4016L, 7744L, 6313L, 6984L, 5640L, 3634L, 5594L)
            for (rawiId in sampleMatchedIds) {
                assertNull(
                    "Unverified AI-staged data must NOT appear as authoritative for rawi_id=$rawiId",
                    repo.getSupplementaryNarratorData(rawiId) { null }
                )
            }

            // Part 7 honest non-content status counts distinguish all cases:
            val musabStatus = repo.getStagingStatusForRawi(31692L)
            assertEquals(2, musabStatus.clearedSourceCount)
            assertEquals(8, musabStatus.rightsBlockedSourceCount)
            assertTrue(musabStatus.hasAwaitingHumanVerification)
            assertEquals(1, musabStatus.pendingBiographiesCount)
            assertEquals(1, musabStatus.pendingEvaluationsCount)
            assertEquals(1, musabStatus.probableIdentityCount)
            assertFalse(musabStatus.hasUnresolvedIdentity)

            val urwaStatus = repo.getStagingStatusForRawi(5594L)
            assertEquals(1, urwaStatus.pendingBiographiesCount)
            assertEquals(1, urwaStatus.pendingEvaluationsCount)
            assertTrue(urwaStatus.pendingRelationshipsCount >= 20)

            val ibrahimAmbiguous = repo.getStagingStatusForRawi(59415L)
            assertTrue(ibrahimAmbiguous.hasUnresolvedIdentity)
            assertEquals(1, ibrahimAmbiguous.unresolvedIdentityCount)
            assertEquals(0, ibrahimAmbiguous.pendingBiographiesCount)

            val abdAllahAmbiguous = repo.getStagingStatusForRawi(4615L)
            assertTrue(abdAllahAmbiguous.hasUnresolvedIdentity)
            assertEquals(0, abdAllahAmbiguous.pendingBiographiesCount)

            val notFoundStatus = repo.getStagingStatusForRawi(999999L)
            assertFalse(notFoundStatus.hasAwaitingHumanVerification)
            assertFalse(notFoundStatus.hasUnresolvedIdentity)
            assertEquals(2, notFoundStatus.clearedSourceCount)
            assertEquals(8, notFoundStatus.rightsBlockedSourceCount)

            // Both critics remain PENDING (not human-verified)
            val critics = dao.getAllCritics()
            assertEquals(2, critics.size)
            assertTrue(critics.all { it.identityVerificationStatus == RecordVerificationStatus.PENDING.name })

            // Exact unmatched count (7 passages have rawiId == null)
            assertEquals(7, passages.count { it.rawiId == null })
        } finally {
            db2.close()
        }
    }

    @Test
    fun humanVerifiedPromotionAgainstClearedWellcomeSourcePassesV3TriggersAndSurfacesInRepo() = runBlocking {
        // Isolated in-memory test DB ONLY — proves the v3 pipeline accepts genuine future human sign-off
        // on the registered Wellcome PDM 1.0 source without modifying production staging rules.
        val db = Room.inMemoryDatabaseBuilder(context, RijalDatabase::class.java)
            .addCallback(object : androidx.room.RoomDatabase.Callback() {
                override fun onCreate(sdb: SupportSQLiteDatabase) {
                    super.onCreate(sdb)
                    RijalDatabase.ensureInitialSourcesSeeded(sdb)
                    RijalDatabaseTriggers.installTriggers(sdb)
                }
            })
            .build()
        try {
            WellcomePdmPilotSeeder.seedFromJson(db, loadPilotJson())
            val dao = db.rijalDao()
            val repo = RijalSupplementRepository(
                rijalDao = dao,
                rawiLookup = { id ->
                    if (id == 31692L) RawiLookupResult.Exists("test-fixture") else RawiLookupResult.NotFound("missing")
                }
            )
            val ibnsad = dao.getSourcesByWorkTitle("الطبقات الكبير (الجزء الخامس)").first()
            val text = "وكان وفاة مصعب بن عبد الرحمن بمكة في سنة أربع وستين وكان ثقة قليل الحديث."
            val sha = TranscriptionHashUtil.computeSha256Hex(text)

            val passageId = dao.insertPassage(
                RijalSourcePassage(
                    sourceId = ibnsad.id,
                    rawiId = 31692L,
                    volume = "5",
                    printedPage = "119",
                    digitalPageOrLeaf = "scan_idx 451",
                    entryHeadingArabic = "مصعب بن عبد الرحمن",
                    transcribedTextArabic = text,
                    transcriptionStatus = "HUMAN_VERIFIED",
                    humanVerificationStatus = PassageVerificationStatus.VERIFIED.name
                )
            )
            val idReview = RijalIdentityReview(
                rawiId = 31692L,
                candidateSourceEntry = "مصعب بن عبد الرحمن (Ibn Saʿd 5:119)",
                nameComparison = "Exact match in isolated test",
                reviewOutcome = IdentityReviewOutcome.VERIFIED.name,
                reviewer = "Test Fixture Human Reviewer"
            )
            val trReview = RijalTranscriptionReview(
                sourcePassageId = passageId,
                transcribedText = text,
                verificationMethod = "Human visual check of Wellcome IIIF scan",
                reviewer = "Test Fixture Human Reviewer",
                approvalStatus = TranscriptionApprovalStatus.APPROVED.name,
                reviewedTextSha256 = sha
            )
            val criticId = dao.insertCritic(
                RijalCritic(
                    nameArabic = "محمد بن سعد بن منيع",
                    deathYear = 230,
                    identityVerificationStatus = RecordVerificationStatus.VERIFIED.name
                )
            )

            val bioRes = repo.attachVerifiedBiography(
                biography = RijalBiography(
                    rawiId = 31692L,
                    sourcePassageId = passageId,
                    biographyArabic = text,
                    verificationStatus = BiographyVerificationStatus.VERIFIED.name,
                    reviewer = "Test Fixture Human Reviewer"
                ),
                identityReview = idReview,
                transcriptionReview = trReview
            )
            assertTrue("Expected promotion to succeed: ${bioRes.exceptionOrNull()}", bioRes.isSuccess)

            val savedBio = dao.getBiographiesForRawi(31692L).first { it.verificationStatus == BiographyVerificationStatus.VERIFIED.name }
            val evalRes = repo.recordEvaluation(
                evaluation = RijalEvaluation(
                    rawiId = 31692L,
                    evaluationArabic = "وكان ثقة قليل الحديث",
                    criticId = criticId,
                    sourcePassageId = passageId,
                    identityReviewId = savedBio.identityReviewId,
                    transcriptionReviewId = savedBio.transcriptionReviewId,
                    verificationStatus = RecordVerificationStatus.VERIFIED.name
                )
            )
            assertTrue("Expected evaluation promotion to succeed: ${evalRes.exceptionOrNull()}", evalRes.isSuccess)

            val supp = repo.getSupplementaryNarratorData(31692L) { null }
            assertNotNull(supp)
            assertEquals(1, supp!!.verifiedBiographies.size)
            assertEquals(1, supp.verifiedEvaluations.size)
            assertEquals("5", supp.verifiedBiographies.first().volume)
            assertEquals("119", supp.verifiedBiographies.first().printedPage)
            assertTrue(supp.verifiedBiographies.first().rightsCleared)
        } finally {
            db.close()
        }
    }
}
