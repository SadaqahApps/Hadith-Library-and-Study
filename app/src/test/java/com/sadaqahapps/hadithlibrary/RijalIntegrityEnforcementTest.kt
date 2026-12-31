package com.sadaqahapps.hadithlibrary

import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalBiography
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalCritic
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalEvaluation
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalIdentityReview
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalRelationship
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalRights
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalSource
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalSourcePassage
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalTranscriptionReview
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.BiographyVerificationStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.IdentityReviewOutcome
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.PassageVerificationStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.RecordVerificationStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.RelationshipQualifications
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.RelationshipType
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.RightsStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.TranscriptionApprovalStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.repository.RawiLookupResult
import com.sadaqahapps.hadithlibrary.data.local.rijal.repository.RijalSupplementRepository
import com.sadaqahapps.hadithlibrary.data.local.rijal.util.TranscriptionHashUtil
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Stage 5 integrity enforcement test suite covering all 16 required negative tests,
 * positive end-to-end insertion, unsafe-default verification checks, fail-closed
 * `rawi_id` lookup behavior, and `getSupplementaryNarratorData` leak prevention.
 */
class RijalIntegrityEnforcementTest {

    private lateinit var dao: FakeRijalDao
    private lateinit var repo: RijalSupplementRepository
    private val validRawiIds = setOf(4698L, 14L)

    @Before
    fun setUp() {
        dao = FakeRijalDao()
        repo = RijalSupplementRepository(
            rijalDao = dao,
            rawiLookup = { id ->
                when {
                    id <= 0L -> RawiLookupResult.InvalidId(id)
                    id in validRawiIds -> RawiLookupResult.Exists("test-hadith-kg")
                    else -> RawiLookupResult.NotFound("rawi_id $id absent")
                }
            }
        )
    }

    private suspend fun createSource(rightsStatus: String? = RightsStatus.CLEARED.name): Long {
        val srcId = dao.insertSource(
            RijalSource(
                workTitleArabic = "تهذيب التهذيب",
                workTitleTransliteration = "Tahdhib al-Tahdhib",
                authorArabic = "ابن حجر العسقلاني",
                edition = "1325 AH"
            )
        )
        if (rightsStatus != null) {
            dao.insertRights(
                RijalRights(
                    sourceId = srcId,
                    originalWorkCopyright = "PUBLIC_DOMAIN",
                    editionCopyright = "PUBLIC_DOMAIN",
                    apkRedistributionPermission = rightsStatus
                )
            )
        }
        return srcId
    }

    private suspend fun createPassage(
        sourceId: Long,
        rawiId: Long = 4698L,
        humanStatus: String = PassageVerificationStatus.VERIFIED.name,
        textAr: String = "مالك بن أنس بن مالك الأصبحي"
    ): Long = dao.insertPassage(
        RijalSourcePassage(
            sourceId = sourceId,
            rawiId = rawiId,
            volume = "10",
            printedPage = "5",
            digitalPageOrLeaf = "12",
            entryNumber = "10",
            transcribedTextArabic = textAr,
            humanVerificationStatus = humanStatus
        )
    )

    private suspend fun createTranscriptionReview(
        passageId: Long,
        approvalStatus: String = TranscriptionApprovalStatus.APPROVED.name,
        method: String = "Manual visual verification against scan",
        reviewer: String = "Human Reviewer",
        timestamp: Long = 1000L,
        text: String = "مالك بن أنس بن مالك الأصبحي",
        reviewedHash: String? = TranscriptionHashUtil.computeSha256Hex(text)
    ): Long = dao.insertTranscriptionReview(
        RijalTranscriptionReview(
            sourcePassageId = passageId,
            transcribedText = text,
            verificationMethod = method,
            reviewer = reviewer,
            approvalStatus = approvalStatus,
            reviewDateEpochMs = timestamp,
            reviewedTextSha256 = reviewedHash
        )
    )

    private suspend fun createIdentityReview(
        rawiId: Long,
        outcome: String = IdentityReviewOutcome.VERIFIED.name,
        reviewer: String = "Human Reviewer",
        timestamp: Long = 1000L
    ): Long = dao.insertIdentityReview(
        RijalIdentityReview(
            rawiId = rawiId,
            candidateSourceEntry = "Entry #$rawiId",
            nameComparison = "Name, kunya, nasab, chronology verified",
            reviewOutcome = outcome,
            reviewer = reviewer,
            reviewDateEpochMs = timestamp
        )
    )

    private suspend fun createCritic(
        status: String = RecordVerificationStatus.VERIFIED.name
    ): Long = dao.insertCritic(
        RijalCritic(
            nameArabic = "يحيى بن معين",
            deathYear = 233,
            identityVerificationStatus = status
        )
    )

    // --- Unsafe Defaults Check ---

    @Test
    fun defaults_areNeverAutomaticallyVerified() {
        val critic = RijalCritic(nameArabic = "ناقد تجريبي")
        val evaluation = RijalEvaluation(rawiId = 4698L, evaluationArabic = "ثقة", sourcePassageId = 1L)
        val relationship = RijalRelationship(
            firstRawiId = 4698L,
            secondRawiId = 14L,
            exactArabicWording = RelationshipQualifications.ROWA_AN,
            sourcePassageId = 1L
        )
        val bio = RijalBiography(rawiId = 4698L, biographyArabic = "ترجمة")
        val passage = RijalSourcePassage(sourceId = 1L, transcribedTextArabic = "نص")
        val idReview = RijalIdentityReview(
            rawiId = 4698L,
            candidateSourceEntry = "c",
            nameComparison = "n",
            reviewer = "r"
        )
        val trReview = RijalTranscriptionReview(
            sourcePassageId = 1L,
            transcribedText = "t",
            verificationMethod = "m",
            reviewer = "r"
        )
        val rights = RijalRights(sourceId = 1L)

        assertNotEquals("VERIFIED", critic.identityVerificationStatus)
        assertNotEquals("VERIFIED", evaluation.verificationStatus)
        assertNotEquals("VERIFIED", relationship.verificationStatus)
        assertNotEquals("VERIFIED", bio.verificationStatus)
        assertNotEquals("VERIFIED", passage.humanVerificationStatus)
        assertNotEquals("VERIFIED", idReview.reviewOutcome)
        assertNotEquals("APPROVED", trReview.approvalStatus)
        assertNotEquals("CLEARED", rights.apkRedistributionPermission)
    }

    // --- 16 Required Negative Tests ---

    @Test
    fun negative01_biographyWithNoSourcePassage_isRejected() = runBlocking {
        val ir = createIdentityReview(4698L)
        val bio = RijalBiography(
            rawiId = 4698L,
            sourcePassageId = null,
            identityReviewId = ir,
            biographyArabic = "ترجمة بلا مصدر",
            verificationStatus = BiographyVerificationStatus.VERIFIED.name
        )
        assertTrue(repo.attachVerifiedBiography(bio).isFailure)
    }

    @Test
    fun negative02_biographyWithUnverifiedNarratorIdentity_isRejected() = runBlocking {
        val src = createSource()
        val p = createPassage(src)
        val tr = createTranscriptionReview(p)
        val bio = RijalBiography(
            rawiId = 4698L,
            sourcePassageId = p,
            transcriptionReviewId = tr,
            biographyArabic = "ترجمة بهوية غير مؤكدة",
            verificationStatus = BiographyVerificationStatus.VERIFIED.name
        )

        // Missing identity review
        assertTrue(repo.attachVerifiedBiography(bio).isFailure)

        // PROBABLE, AMBIGUOUS, UNMATCHED, REJECTED outcomes
        for (badOutcome in listOf(
            IdentityReviewOutcome.PROBABLE,
            IdentityReviewOutcome.AMBIGUOUS,
            IdentityReviewOutcome.UNMATCHED,
            IdentityReviewOutcome.REJECTED
        )) {
            val badIr = createIdentityReview(4698L, outcome = badOutcome.name, timestamp = 2000L + badOutcome.ordinal)
            assertTrue(
                "Outcome $badOutcome must be rejected",
                repo.attachVerifiedBiography(bio.copy(identityReviewId = badIr)).isFailure
            )
        }
    }

    @Test
    fun negative03_biographyFromNotClearedRightsSource_isRejected() = runBlocking {
        for (status in listOf(
            null,
            RightsStatus.NOT_CLEARED.name,
            RightsStatus.PROHIBITED.name,
            RightsStatus.UNKNOWN.name,
            RightsStatus.PENDING.name,
            RightsStatus.RESTRICTED.name
        )) {
            val src = createSource(rightsStatus = status)
            val p = createPassage(src)
            val tr = createTranscriptionReview(p)
            val ir = createIdentityReview(4698L)
            val bio = RijalBiography(
                rawiId = 4698L,
                sourcePassageId = p,
                identityReviewId = ir,
                transcriptionReviewId = tr,
                biographyArabic = "ترجمة من مصدر غير مرخص",
                verificationStatus = BiographyVerificationStatus.VERIFIED.name
            )
            assertTrue("Rights $status must be rejected", repo.attachVerifiedBiography(bio).isFailure)
        }
    }

    @Test
    fun negative04_biographyBackedByUnverifiedOcr_isRejected() = runBlocking {
        val src = createSource()
        val ir = createIdentityReview(4698L)

        // Unverified passage human status
        val unverifiedPassage = createPassage(src, humanStatus = PassageVerificationStatus.UNVERIFIED.name)
        val approvedTr = createTranscriptionReview(unverifiedPassage)
        assertTrue(
            repo.attachVerifiedBiography(
                RijalBiography(
                    rawiId = 4698L,
                    sourcePassageId = unverifiedPassage,
                    identityReviewId = ir,
                    transcriptionReviewId = approvedTr,
                    biographyArabic = "ترجمة من OCR غير مراجع",
                    verificationStatus = BiographyVerificationStatus.VERIFIED.name
                )
            ).isFailure
        )

        // Verified passage flag, but automated OCR-only review method
        val p2 = createPassage(src, humanStatus = PassageVerificationStatus.VERIFIED.name)
        val ocrOnlyTr = createTranscriptionReview(p2, method = "AUTO_OCR confidence 98%")
        assertTrue(
            repo.attachVerifiedBiography(
                RijalBiography(
                    rawiId = 4698L,
                    sourcePassageId = p2,
                    identityReviewId = ir,
                    transcriptionReviewId = ocrOnlyTr,
                    biographyArabic = "ترجمة بثقة OCR فقط",
                    verificationStatus = BiographyVerificationStatus.VERIFIED.name
                )
            ).isFailure
        )

        // Verified passage flag, but PENDING transcription review
        val p3 = createPassage(src, humanStatus = PassageVerificationStatus.VERIFIED.name)
        val pendingTr = createTranscriptionReview(p3, approvalStatus = TranscriptionApprovalStatus.PENDING.name)
        assertTrue(
            repo.attachVerifiedBiography(
                RijalBiography(
                    rawiId = 4698L,
                    sourcePassageId = p3,
                    identityReviewId = ir,
                    transcriptionReviewId = pendingTr,
                    biographyArabic = "ترجمة بمراجعة معلقة",
                    verificationStatus = BiographyVerificationStatus.VERIFIED.name
                )
            ).isFailure
        )
    }

    @Test
    fun negative05_evaluationWithNoVerifiedCritic_isRejected() = runBlocking {
        val src = createSource()
        val p = createPassage(src)
        val tr = createTranscriptionReview(p)
        val ir = createIdentityReview(4698L)

        // Null critic
        assertTrue(
            repo.recordEvaluation(
                RijalEvaluation(
                    rawiId = 4698L,
                    criticId = null,
                    sourcePassageId = p,
                    identityReviewId = ir,
                    transcriptionReviewId = tr,
                    evaluationArabic = "ثقة",
                    verificationStatus = RecordVerificationStatus.VERIFIED.name
                )
            ).isFailure
        )

        // Unverified (default PENDING) critic
        val unverifiedCritic = createCritic(status = RecordVerificationStatus.PENDING.name)
        assertTrue(
            repo.recordEvaluation(
                RijalEvaluation(
                    rawiId = 4698L,
                    criticId = unverifiedCritic,
                    sourcePassageId = p,
                    identityReviewId = ir,
                    transcriptionReviewId = tr,
                    evaluationArabic = "ثقة",
                    verificationStatus = RecordVerificationStatus.VERIFIED.name
                )
            ).isFailure
        )
    }

    @Test
    fun negative06_evaluationWithNoValidSourcePassage_isRejected() = runBlocking {
        val critic = createCritic()
        val ir = createIdentityReview(4698L)
        assertTrue(
            repo.recordEvaluation(
                RijalEvaluation(
                    rawiId = 4698L,
                    criticId = critic,
                    sourcePassageId = 0L,
                    identityReviewId = ir,
                    evaluationArabic = "ثقة",
                    verificationStatus = RecordVerificationStatus.VERIFIED.name
                )
            ).isFailure
        )
        assertTrue(
            repo.recordEvaluation(
                RijalEvaluation(
                    rawiId = 4698L,
                    criticId = critic,
                    sourcePassageId = 999L,
                    identityReviewId = ir,
                    evaluationArabic = "ثقة",
                    verificationStatus = RecordVerificationStatus.VERIFIED.name
                )
            ).isFailure
        )
    }

    @Test
    fun negative07_evaluationWithUnverifiedNarratorIdentity_isRejected() = runBlocking {
        val src = createSource()
        val p = createPassage(src)
        val tr = createTranscriptionReview(p)
        val critic = createCritic()
        val badIr = createIdentityReview(4698L, outcome = IdentityReviewOutcome.AMBIGUOUS.name)

        assertTrue(
            repo.recordEvaluation(
                RijalEvaluation(
                    rawiId = 4698L,
                    criticId = critic,
                    sourcePassageId = p,
                    identityReviewId = badIr,
                    transcriptionReviewId = tr,
                    evaluationArabic = "ثقة",
                    verificationStatus = RecordVerificationStatus.VERIFIED.name
                )
            ).isFailure
        )
    }

    @Test
    fun negative08_evaluationFromUnclearedSource_isRejected() = runBlocking {
        val src = createSource(rightsStatus = RightsStatus.NOT_CLEARED.name)
        val p = createPassage(src)
        val tr = createTranscriptionReview(p)
        val ir = createIdentityReview(4698L)
        val critic = createCritic()

        assertTrue(
            repo.recordEvaluation(
                RijalEvaluation(
                    rawiId = 4698L,
                    criticId = critic,
                    sourcePassageId = p,
                    identityReviewId = ir,
                    transcriptionReviewId = tr,
                    evaluationArabic = "ثقة",
                    verificationStatus = RecordVerificationStatus.VERIFIED.name
                )
            ).isFailure
        )
    }

    @Test
    fun negative09_relationshipWithUnverifiedFirstNarrator_isRejected() = runBlocking {
        val src = createSource()
        val p = createPassage(src)
        val tr = createTranscriptionReview(p)
        val badFirst = createIdentityReview(4698L, outcome = IdentityReviewOutcome.PROBABLE.name)
        val goodSecond = createIdentityReview(14L, outcome = IdentityReviewOutcome.VERIFIED.name)

        assertTrue(
            repo.recordRelationship(
                RijalRelationship(
                    firstRawiId = 4698L,
                    secondRawiId = 14L,
                    relationshipType = RelationshipType.TEACHER.name,
                    exactArabicWording = RelationshipQualifications.ROWA_AN,
                    sourcePassageId = p,
                    firstIdentityReviewId = badFirst,
                    secondIdentityReviewId = goodSecond,
                    transcriptionReviewId = tr,
                    verificationStatus = RecordVerificationStatus.VERIFIED.name
                )
            ).isFailure
        )
    }

    @Test
    fun negative10_relationshipWithUnverifiedSecondNarrator_isRejected() = runBlocking {
        val src = createSource()
        val p = createPassage(src)
        val tr = createTranscriptionReview(p)
        val goodFirst = createIdentityReview(4698L, outcome = IdentityReviewOutcome.VERIFIED.name)
        val badSecond = createIdentityReview(14L, outcome = IdentityReviewOutcome.AMBIGUOUS.name)

        assertTrue(
            repo.recordRelationship(
                RijalRelationship(
                    firstRawiId = 4698L,
                    secondRawiId = 14L,
                    relationshipType = RelationshipType.TEACHER.name,
                    exactArabicWording = RelationshipQualifications.ROWA_AN,
                    sourcePassageId = p,
                    firstIdentityReviewId = goodFirst,
                    secondIdentityReviewId = badSecond,
                    transcriptionReviewId = tr,
                    verificationStatus = RecordVerificationStatus.VERIFIED.name
                )
            ).isFailure
        )
    }

    @Test
    fun negative11_relationshipWithoutExplicitSourceEvidence_isRejected() = runBlocking {
        val src = createSource()
        val p = createPassage(src)
        val tr = createTranscriptionReview(p)
        val ir1 = createIdentityReview(4698L)
        val ir2 = createIdentityReview(14L)

        // Blank wording
        assertTrue(
            repo.recordRelationship(
                RijalRelationship(
                    firstRawiId = 4698L,
                    secondRawiId = 14L,
                    exactArabicWording = "   ",
                    sourcePassageId = p,
                    firstIdentityReviewId = ir1,
                    secondIdentityReviewId = ir2,
                    transcriptionReviewId = tr,
                    verificationStatus = RecordVerificationStatus.VERIFIED.name
                )
            ).isFailure
        )
        // Missing passage
        assertTrue(
            repo.recordRelationship(
                RijalRelationship(
                    firstRawiId = 4698L,
                    secondRawiId = 14L,
                    exactArabicWording = RelationshipQualifications.ROWA_AN,
                    sourcePassageId = 0L,
                    firstIdentityReviewId = ir1,
                    secondIdentityReviewId = ir2,
                    verificationStatus = RecordVerificationStatus.VERIFIED.name
                )
            ).isFailure
        )
    }

    @Test
    fun negative12_relationshipBackedByUnverifiedPassage_isRejected() = runBlocking {
        val src = createSource()
        val unverifiedPassage = createPassage(src, humanStatus = PassageVerificationStatus.IN_REVIEW.name)
        val tr = createTranscriptionReview(unverifiedPassage)
        val ir1 = createIdentityReview(4698L)
        val ir2 = createIdentityReview(14L)

        assertTrue(
            repo.recordRelationship(
                RijalRelationship(
                    firstRawiId = 4698L,
                    secondRawiId = 14L,
                    exactArabicWording = RelationshipQualifications.ROWA_AN,
                    sourcePassageId = unverifiedPassage,
                    firstIdentityReviewId = ir1,
                    secondIdentityReviewId = ir2,
                    transcriptionReviewId = tr,
                    verificationStatus = RecordVerificationStatus.VERIFIED.name
                )
            ).isFailure
        )
    }

    @Test
    fun negative13_relationshipFromUnclearedSource_isRejected() = runBlocking {
        val src = createSource(rightsStatus = RightsStatus.PROHIBITED.name)
        val p = createPassage(src)
        val tr = createTranscriptionReview(p)
        val ir1 = createIdentityReview(4698L)
        val ir2 = createIdentityReview(14L)

        assertTrue(
            repo.recordRelationship(
                RijalRelationship(
                    firstRawiId = 4698L,
                    secondRawiId = 14L,
                    exactArabicWording = RelationshipQualifications.ROWA_AN,
                    sourcePassageId = p,
                    firstIdentityReviewId = ir1,
                    secondIdentityReviewId = ir2,
                    transcriptionReviewId = tr,
                    verificationStatus = RecordVerificationStatus.VERIFIED.name
                )
            ).isFailure
        )
    }

    @Test
    fun negative14_narratorIdNotInHadithKg_isRejected() = runBlocking {
        val src = createSource()
        val p = createPassage(src, rawiId = -5L)
        val tr = createTranscriptionReview(p)
        val bio = RijalBiography(
            rawiId = -5L,
            sourcePassageId = p,
            transcriptionReviewId = tr,
            biographyArabic = "ترجمة",
            verificationStatus = BiographyVerificationStatus.VERIFIED.name
        )
        assertTrue(repo.attachVerifiedBiography(bio).isFailure)
    }

    @Test
    fun negative15_positiveNonExistentRawiId_isRejected() = runBlocking {
        val positiveMissingId = 777777L
        val src = createSource()
        val p = createPassage(src, rawiId = positiveMissingId)
        val tr = createTranscriptionReview(p)
        val ir = createIdentityReview(positiveMissingId)
        val bio = RijalBiography(
            rawiId = positiveMissingId,
            sourcePassageId = p,
            identityReviewId = ir,
            transcriptionReviewId = tr,
            biographyArabic = "ترجمة لمعرف موجب غير موجود",
            verificationStatus = BiographyVerificationStatus.VERIFIED.name
        )
        assertTrue(repo.attachVerifiedBiography(bio).isFailure)
    }

    @Test
    fun negative16_recordWithMissingVerificationInfo_isRejected() = runBlocking {
        val src = createSource()
        val p = createPassage(src)
        val tr = createTranscriptionReview(p)
        val ir = createIdentityReview(4698L)

        // Default UNDER_REVIEW biography cannot pass attachVerifiedBiography
        val defaultBio = RijalBiography(
            rawiId = 4698L,
            sourcePassageId = p,
            identityReviewId = ir,
            transcriptionReviewId = tr,
            biographyArabic = "ترجمة بحالة افتراضية"
        )
        assertTrue(repo.attachVerifiedBiography(defaultBio).isFailure)

        // Unavailable Hadith-KG validator fails closed (never assumes exists)
        val noValidatorRepo = RijalSupplementRepository(rijalDao = dao)
        assertTrue(noValidatorRepo.validateHadithKgRawiExists(4698L).isFailure)

        // Network/DB exception during lookup fails closed
        val failingRepo = RijalSupplementRepository(
            rijalDao = dao,
            rawiLookup = { throw java.io.IOException("Offline") }
        )
        assertTrue(failingRepo.validateHadithKgRawiExists(4698L).isFailure)
    }

    // --- Positive End-to-End & Read Leak Prevention Tests ---

    @Test
    fun positive_allPrerequisitesSatisfied_insertsAndAppearsInSupplementaryData() = runBlocking {
        val src = createSource(rightsStatus = RightsStatus.CLEARED.name)
        val p = createPassage(src, rawiId = 4698L)
        val tr = createTranscriptionReview(p)
        val ir1 = createIdentityReview(4698L)
        val ir2 = createIdentityReview(14L)
        val critic = createCritic()

        assertTrue(
            repo.attachVerifiedBiography(
                RijalBiography(
                    rawiId = 4698L,
                    sourcePassageId = p,
                    identityReviewId = ir1,
                    transcriptionReviewId = tr,
                    biographyArabic = "مالك بن أنس إمام دار الهجرة",
                    verificationStatus = BiographyVerificationStatus.VERIFIED.name
                )
            ).isSuccess
        )

        assertTrue(
            repo.recordEvaluation(
                RijalEvaluation(
                    rawiId = 4698L,
                    criticId = critic,
                    sourcePassageId = p,
                    identityReviewId = ir1,
                    transcriptionReviewId = tr,
                    evaluationArabic = "ثقة ثبت",
                    verificationStatus = RecordVerificationStatus.VERIFIED.name
                )
            ).isSuccess
        )

        assertTrue(
            repo.recordRelationship(
                RijalRelationship(
                    firstRawiId = 4698L,
                    secondRawiId = 14L,
                    relationshipType = RelationshipType.TEACHER.name,
                    exactArabicWording = RelationshipQualifications.SAMIA_MINHU,
                    sourcePassageId = p,
                    firstIdentityReviewId = ir1,
                    secondIdentityReviewId = ir2,
                    transcriptionReviewId = tr,
                    verificationStatus = RecordVerificationStatus.VERIFIED.name
                )
            ).isSuccess
        )

        val supp = repo.getSupplementaryNarratorData(4698L) { id -> if (id == 14L) "نافع" else null }
        assertNotNull(supp)
        assertEquals(1, supp!!.verifiedBiographies.size)
        assertEquals(1, supp.verifiedEvaluations.size)
        assertEquals(1, supp.verifiedTeachers.size)
        assertTrue(supp.verifiedBiographies[0].rightsCleared)
        assertEquals("10", supp.verifiedBiographies[0].volume)
        assertEquals("5", supp.verifiedBiographies[0].printedPage)
        assertEquals("12", supp.verifiedBiographies[0].digitalPageOrLeaf)
    }

    @Test
    fun leakPrevention_revokedRightsOrNewerFailedReview_hidesFromSupplementaryData() = runBlocking {
        val src = createSource(rightsStatus = RightsStatus.CLEARED.name)
        val p = createPassage(src, rawiId = 4698L)
        val tr = createTranscriptionReview(p, timestamp = 1000L)
        val ir = createIdentityReview(4698L, timestamp = 1000L)

        assertTrue(
            repo.attachVerifiedBiography(
                RijalBiography(
                    rawiId = 4698L,
                    sourcePassageId = p,
                    identityReviewId = ir,
                    transcriptionReviewId = tr,
                    biographyArabic = "ترجمة محققة سابقاً",
                    verificationStatus = BiographyVerificationStatus.VERIFIED.name
                )
            ).isSuccess
        )
        assertNotNull(repo.getSupplementaryNarratorData(4698L) { null })

        // Conflicting second NOT_CLEARED rights row => fail closed!
        dao.insertRights(
            RijalRights(
                sourceId = src,
                apkRedistributionPermission = RightsStatus.NOT_CLEARED.name
            )
        )
        assertNull(repo.getSupplementaryNarratorData(4698L) { null })
    }

    @Test
    fun leakPrevention_unverifiedRawDaoRows_neverAppearInSupplementaryData() = runBlocking {
        val src = createSource(rightsStatus = RightsStatus.NOT_CLEARED.name)
        val p = createPassage(src, humanStatus = PassageVerificationStatus.UNVERIFIED.name)
        // Simulate raw unverified/legacy rows injected directly into storage
        dao.insertBiography(
            RijalBiography(
                rawiId = 4698L,
                sourcePassageId = null,
                biographyArabic = "legacy row",
                verificationStatus = "VERIFIED"
            )
        )
        dao.insertEvaluation(
            RijalEvaluation(
                rawiId = 4698L,
                sourcePassageId = p,
                evaluationArabic = "raw ocr eval",
                verificationStatus = "VERIFIED"
            )
        )
        dao.insertRelationship(
            RijalRelationship(
                firstRawiId = 4698L,
                secondRawiId = 14L,
                exactArabicWording = RelationshipQualifications.ROWA_AN,
                sourcePassageId = p,
                verificationStatus = "VERIFIED"
            )
        )

        assertNull(repo.getSupplementaryNarratorData(4698L) { null })
        assertTrue(repo.getVerifiedBiographiesForRawi(4698L).isEmpty())
        assertTrue(repo.getVerifiedEvaluationsForRawi(4698L).isEmpty())
        assertTrue(repo.getVerifiedTeachersForRawi(4698L).isEmpty())
    }

    // --- Stage 5.1 SHA-256 Content-Hash Traceability & Re-review Tests ---

    @Test
    fun transcriptionHash_missingOrMalformedHash_isRejected() = runBlocking {
        val src = createSource()
        val p = createPassage(src)
        val ir = createIdentityReview(4698L)

        for (badHash in listOf(null, "", "abc123", "z".repeat(64), " " + "a".repeat(63))) {
            val tr = createTranscriptionReview(p, reviewedHash = badHash, timestamp = 1000L + (badHash?.length ?: 0))
            val res = repo.attachVerifiedBiography(
                RijalBiography(
                    rawiId = 4698L,
                    sourcePassageId = p,
                    identityReviewId = ir,
                    transcriptionReviewId = tr,
                    biographyArabic = "ترجمة بهاش غير صالح",
                    verificationStatus = BiographyVerificationStatus.VERIFIED.name
                )
            )
            assertTrue("Hash '$badHash' must be rejected", res.isFailure)
        }
    }

    @Test
    fun transcriptionHash_singleDiacriticOrLetterChange_invalidatesApprovalUntilReReviewed() = runBlocking {
        val original = "مالك بن أنس بن مالك الأصبحي"
        val alteredDiacritic = "مَالِك بن أنس بن مالك الأصبحي"
        assertNotEquals(
            TranscriptionHashUtil.computeSha256Hex(original),
            TranscriptionHashUtil.computeSha256Hex(alteredDiacritic)
        )

        val src = createSource()
        val p = createPassage(src, textAr = alteredDiacritic)
        val ir = createIdentityReview(4698L)

        // Old review hashed the un-diacritized original text => must fail!
        val staleTr = createTranscriptionReview(
            p,
            text = original,
            reviewedHash = TranscriptionHashUtil.computeSha256Hex(original),
            timestamp = 1000L
        )
        assertTrue(
            repo.attachVerifiedBiography(
                RijalBiography(
                    rawiId = 4698L,
                    sourcePassageId = p,
                    identityReviewId = ir,
                    transcriptionReviewId = staleTr,
                    biographyArabic = "ترجمة بنص معدل",
                    verificationStatus = BiographyVerificationStatus.VERIFIED.name
                )
            ).isFailure
        )

        // Renewed human review with exact hash of altered text => succeeds!
        val renewedTr = createTranscriptionReview(
            p,
            text = alteredDiacritic,
            reviewedHash = TranscriptionHashUtil.computeSha256Hex(alteredDiacritic),
            timestamp = 2000L
        )
        assertTrue(
            repo.attachVerifiedBiography(
                RijalBiography(
                    rawiId = 4698L,
                    sourcePassageId = p,
                    identityReviewId = ir,
                    transcriptionReviewId = renewedTr,
                    biographyArabic = "ترجمة بعد إعادة المراجعة",
                    verificationStatus = BiographyVerificationStatus.VERIFIED.name
                )
            ).isSuccess
        )
    }

    @Test
    fun transcriptionHash_correctedTextHashTakesPrecedenceOverRawText() = runBlocking {
        val rawOcr = "مالل بن أنس"
        val corrected = "مالك بن أنس"
        val src = createSource()
        val p = createPassage(src, textAr = corrected)
        val ir = createIdentityReview(4698L)

        val tr = dao.insertTranscriptionReview(
            RijalTranscriptionReview(
                sourcePassageId = p,
                transcribedText = rawOcr,
                correctedText = corrected,
                characterLevelCorrections = "ل -> ك",
                verificationMethod = "Human character-level proofreading against scan",
                reviewer = "Human Reviewer",
                approvalStatus = TranscriptionApprovalStatus.APPROVED.name,
                reviewedTextSha256 = TranscriptionHashUtil.computeSha256Hex(corrected)
            )
        )
        val res = repo.attachVerifiedBiography(
            RijalBiography(
                rawiId = 4698L,
                sourcePassageId = p,
                identityReviewId = ir,
                transcriptionReviewId = tr,
                biographyArabic = "مالك بن أنس",
                verificationStatus = BiographyVerificationStatus.VERIFIED.name
            )
        )
        assertTrue(res.isSuccess)
    }

    @Test
    fun rightsLifecycle_clearedThenRevokedThenConflictThenRestored() = runBlocking {
        val src = createSource(rightsStatus = RightsStatus.CLEARED.name)
        val p = createPassage(src)
        val tr = createTranscriptionReview(p)
        val ir = createIdentityReview(4698L)

        assertTrue(
            repo.attachVerifiedBiography(
                RijalBiography(
                    rawiId = 4698L,
                    sourcePassageId = p,
                    identityReviewId = ir,
                    transcriptionReviewId = tr,
                    biographyArabic = "مالك بن أنس إمام دار الهجرة",
                    verificationStatus = BiographyVerificationStatus.VERIFIED.name
                )
            ).isSuccess
        )
        // 1. CLEARED => visible
        assertNotNull(repo.getSupplementaryNarratorData(4698L) { null })

        // 2. Revoked to NOT_CLEARED => excluded
        dao.updateRightsStatus(src, RightsStatus.NOT_CLEARED.name)
        assertNull(repo.getSupplementaryNarratorData(4698L) { null })

        // 3. Restored to CLEARED => eligible again (all other checks still pass)
        dao.updateRightsStatus(src, RightsStatus.CLEARED.name)
        assertNotNull(repo.getSupplementaryNarratorData(4698L) { null })

        // 4. Conflicting second PROHIBITED row => excluded
        dao.insertRights(
            RijalRights(
                sourceId = src,
                apkRedistributionPermission = RightsStatus.PROHIBITED.name
            )
        )
        assertNull(repo.getSupplementaryNarratorData(4698L) { null })
    }
}
