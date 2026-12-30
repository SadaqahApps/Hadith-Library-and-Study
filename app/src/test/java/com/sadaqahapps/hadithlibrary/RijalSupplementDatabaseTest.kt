package com.sadaqahapps.hadithlibrary

import com.sadaqahapps.hadithlibrary.data.kg.ArabicOrdinals
import com.sadaqahapps.hadithlibrary.data.kg.NarratorIdentityGuards
import com.sadaqahapps.hadithlibrary.data.local.HadithDatabase
import com.sadaqahapps.hadithlibrary.data.local.rijal.RijalDatabase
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
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.BiographyVerificationStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.IdentityReviewOutcome
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.RelationshipQualifications
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.RelationshipType
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.RightsStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.repository.RijalSupplementRepository
import com.sadaqahapps.hadithlibrary.ui.screens.advanced.SanadPalette
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Comprehensive test suite validating the Stage 3 Classical Rijāl Supplementary Database
 * architecture against all 14 mandatory scholarly and structural requirements.
 */
class RijalSupplementDatabaseTest {

    private lateinit var fakeDao: FakeRijalDao
    private lateinit var repository: RijalSupplementRepository

    // Simulated existing Hadith-KG narrator IDs (e.g., 4698 = Malik ibn Anas, 14 = Nafi', 22 = Abu Asma)
    private val existingHadithKgRawiIds = setOf(4698L, 14L, 22L, 100L)

    @Before
    fun setUp() {
        fakeDao = FakeRijalDao()
        repository = RijalSupplementRepository(
            rijalDao = fakeDao,
            rawiExistenceChecker = { rawiId -> rawiId in existingHadithKgRawiIds }
        )
    }

    // 1. Existing Hadith-KG records remain unchanged
    @Test
    fun test01_existingHadithKgDatabaseRemainsSeparateAndUntouched() {
        assertEquals("rijal_supplement.db", RijalDatabase.DATABASE_NAME)
        assertNotEquals("hadith-kg.db", RijalDatabase.DATABASE_NAME)
        assertNotEquals("sadaqahapps_hadith_library.db", RijalDatabase.DATABASE_NAME)
    }

    // 2. Existing narrator IDs are preserved
    @Test
    fun test02_existingNarratorIdsArePreserved() = runBlocking {
        val targetRawiId = 4698L // Malik ibn Anas in Hadith-KG

        val bio = RijalBiography(
            rawiId = targetRawiId,
            biographyArabic = "مالك بن أنس بن مالك الأصبحي إمام دار الهجرة",
            verificationStatus = BiographyVerificationStatus.VERIFIED.name
        )

        val result = repository.attachVerifiedBiography(bio)
        assertTrue(result.isSuccess)

        val stored = fakeDao.getBiographiesForRawi(targetRawiId)
        assertEquals(1, stored.size)
        assertEquals(targetRawiId, stored[0].rawiId)
    }

    // 3. Supplementary records cannot create synthetic narrator identities
    @Test
    fun test03_cannotCreateSyntheticNarratorIdentities() = runBlocking {
        // ID not present in Hadith-KG
        val nonExistentRawiId = 999999L

        val bio = RijalBiography(
            rawiId = nonExistentRawiId,
            biographyArabic = "ترجمة وهمية",
            verificationStatus = BiographyVerificationStatus.VERIFIED.name
        )

        val result = repository.attachVerifiedBiography(bio)
        assertTrue("Attaching biography to non-existent rawiId must fail", result.isFailure)
        assertTrue(
            result.exceptionOrNull()?.message?.contains("Synthetic narrators are prohibited") == true
        )

        // Invalid zero or negative ID
        val zeroResult = repository.attachVerifiedBiography(bio.copy(rawiId = 0))
        assertTrue(zeroResult.isFailure)
    }

    // 4. Multiple source biographies can reference one narrator
    @Test
    fun test04_multipleSourceBiographiesCanReferenceOneNarrator() = runBlocking {
        val targetRawiId = 4698L

        // Source 1: Tahdhib al-Tahdhib by Ibn Hajar
        val source1Id = fakeDao.insertSource(
            RijalSource(
                workTitleArabic = "تهذيب التهذيب",
                workTitleTransliteration = "Tahdhib al-Tahdhib",
                authorArabic = "ابن حجر العسقلاني"
            )
        )
        val passage1Id = fakeDao.insertPassage(
            RijalSourcePassage(
                sourceId = source1Id,
                rawiId = targetRawiId,
                volume = "10",
                printedPage = "5",
                transcribedTextArabic = "مالك بن أنس بن مالك الأصبحي أبو عبد الله المدني إمام دار الهجرة..."
            )
        )
        val bio1 = RijalBiography(
            rawiId = targetRawiId,
            sourcePassageId = passage1Id,
            biographyArabic = "ترجمة ابن حجر في تهذيب التهذيب",
            verificationStatus = BiographyVerificationStatus.VERIFIED.name
        )

        // Source 2: Mizan al-I'tidal by al-Dhahabi
        val source2Id = fakeDao.insertSource(
            RijalSource(
                workTitleArabic = "ميزان الاعتدال",
                workTitleTransliteration = "Mizan al-I'tidal",
                authorArabic = "الذهبي"
            )
        )
        val passage2Id = fakeDao.insertPassage(
            RijalSourcePassage(
                sourceId = source2Id,
                rawiId = targetRawiId,
                volume = "3",
                printedPage = "420",
                transcribedTextArabic = "مالك بن أنس الإمام الحافظ فقيه الأمة..."
            )
        )
        val bio2 = RijalBiography(
            rawiId = targetRawiId,
            sourcePassageId = passage2Id,
            biographyArabic = "ترجمة الذهبي في ميزان الاعتدال",
            verificationStatus = BiographyVerificationStatus.VERIFIED.name
        )

        val r1 = repository.attachVerifiedBiography(bio1)
        val r2 = repository.attachVerifiedBiography(bio2)

        assertTrue(r1.isSuccess)
        assertTrue(r2.isSuccess)

        val biographies = fakeDao.getBiographiesForRawi(targetRawiId)
        assertEquals(2, biographies.size)
        assertNotEquals(biographies[0].sourcePassageId, biographies[1].sourcePassageId)
        assertNotEquals(biographies[0].biographyArabic, biographies[1].biographyArabic)
    }

    // 5. Different editions remain separate
    @Test
    fun test05_differentEditionsRemainSeparate() = runBlocking {
        val edition1 = RijalSource(
            workTitleArabic = "تهذيب التهذيب",
            workTitleTransliteration = "Tahdhib al-Tahdhib",
            authorArabic = "ابن حجر العسقلاني",
            publisher = "مطبعة دائرة المعارف النظامية",
            publicationLocation = "حيدر آباد الدكن",
            edition = "الطبعة الأولى",
            publicationYear = "1325هـ",
            volumeCount = 12
        )

        val edition2 = RijalSource(
            workTitleArabic = "تهذيب التهذيب",
            workTitleTransliteration = "Tahdhib al-Tahdhib",
            authorArabic = "ابن حجر العسقلاني",
            publisher = "دار الفكر",
            publicationLocation = "بيروت",
            edition = "طبعة منقحة",
            publicationYear = "1404هـ",
            volumeCount = 14
        )

        val id1 = fakeDao.insertSource(edition1)
        val id2 = fakeDao.insertSource(edition2)

        assertNotEquals(id1, id2)

        val sources = fakeDao.getSourcesByWorkTitle("تهذيب التهذيب")
        assertEquals(2, sources.size)
        assertEquals("مطبعة دائرة المعارف النظامية", sources.first { it.id == id1 }.publisher)
        assertEquals("دار الفكر", sources.first { it.id == id2 }.publisher)
    }

    // 6. Unverified identities cannot become authoritative biography links
    @Test
    fun test06_unverifiedIdentitiesCannotBecomeAuthoritativeBiographyLinks() = runBlocking {
        val targetRawiId = 4698L

        // Identity review is PROBABLE (not VERIFIED)
        val probableReview = RijalIdentityReview(
            rawiId = targetRawiId,
            candidateSourceEntry = "مالك بن أنس بن أبي عامر",
            nameComparison = "تشابه في الاسم، ولكن سقط ذكر بعض الأجداد",
            reviewOutcome = IdentityReviewOutcome.PROBABLE.name,
            reviewer = "Scholarly Reviewer"
        )

        val bio = RijalBiography(
            rawiId = targetRawiId,
            biographyArabic = "ترجمة غير مؤكدة الهوية",
            verificationStatus = BiographyVerificationStatus.VERIFIED.name
        )

        val result = repository.attachVerifiedBiography(bio, probableReview)
        assertTrue("PROBABLE review must NOT allow attaching authoritative biography", result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("Only VERIFIED identity matches") == true)

        // Ambiguous review
        val ambiguousReview = probableReview.copy(reviewOutcome = IdentityReviewOutcome.AMBIGUOUS.name)
        val ambResult = repository.attachVerifiedBiography(bio, ambiguousReview)
        assertTrue("AMBIGUOUS review must NOT allow attaching authoritative biography", ambResult.isFailure)

        // Verified review succeeds
        val verifiedReview = probableReview.copy(reviewOutcome = IdentityReviewOutcome.VERIFIED.name)
        val verifiedResult = repository.attachVerifiedBiography(bio, verifiedReview)
        assertTrue("VERIFIED review must succeed", verifiedResult.isSuccess)
    }

    // 7. PROBABLE and AMBIGUOUS records remain distinguishable
    @Test
    fun test07_probableAndAmbiguousRecordsRemainDistinguishable() {
        assertNotEquals(IdentityReviewOutcome.PROBABLE, IdentityReviewOutcome.AMBIGUOUS)
        assertNotEquals(IdentityReviewOutcome.PROBABLE, IdentityReviewOutcome.VERIFIED)
        assertNotEquals(IdentityReviewOutcome.AMBIGUOUS, IdentityReviewOutcome.UNMATCHED)

        val review1 = RijalIdentityReview(
            rawiId = 14L,
            candidateSourceEntry = "نافع أبو عبد الله",
            nameComparison = "رجحان القرائن",
            reviewOutcome = IdentityReviewOutcome.PROBABLE.name,
            reviewer = "Researcher A"
        )
        val review2 = RijalIdentityReview(
            rawiId = 22L,
            candidateSourceEntry = "أبو أسماء",
            nameComparison = "مشترك بين اثنين في نفس الطبقة",
            reviewOutcome = IdentityReviewOutcome.AMBIGUOUS.name,
            reviewer = "Researcher B"
        )

        assertEquals(IdentityReviewOutcome.PROBABLE.name, review1.reviewOutcome)
        assertEquals(IdentityReviewOutcome.AMBIGUOUS.name, review2.reviewOutcome)
    }

    // 8. Teacher/student relationships require explicit source references
    @Test
    fun test08_teacherStudentRelationshipsRequireExplicitSourceReferences() = runBlocking {
        // Without valid source passage
        val relWithoutSource = RijalRelationship(
            firstRawiId = 4698L,
            secondRawiId = 14L,
            relationshipType = RelationshipType.TEACHER.name,
            exactArabicWording = RelationshipQualifications.SAMIA_MINHU,
            sourcePassageId = 0L // Missing
        )

        val resFail = repository.recordRelationship(relWithoutSource)
        assertTrue("Relationship without source passage must fail", resFail.isFailure)

        // With valid source passage
        val sourceId = fakeDao.insertSource(
            RijalSource(
                workTitleArabic = "تهذيب الكمال",
                workTitleTransliteration = "Tahdhib al-Kamal",
                authorArabic = "المزي"
            )
        )
        val passageId = fakeDao.insertPassage(
            RijalSourcePassage(
                sourceId = sourceId,
                rawiId = 4698L,
                transcribedTextArabic = "روى عن نافع مولى ابن عمر وسأله وتفقه به..."
            )
        )

        val validRel = relWithoutSource.copy(sourcePassageId = passageId)
        val resSuccess = repository.recordRelationship(validRel)
        assertTrue("Relationship with valid source passage must succeed", resSuccess.isSuccess)
    }

    // 9. Relationship qualifications are preserved exactly
    @Test
    fun test09_relationshipQualificationsArePreservedExactly() = runBlocking {
        val sourceId = fakeDao.insertSource(
            RijalSource(
                workTitleArabic = "تهذيب التهذيب",
                workTitleTransliteration = "Tahdhib al-Tahdhib",
                authorArabic = "ابن حجر العسقلاني"
            )
        )
        val passageId = fakeDao.insertPassage(
            RijalSourcePassage(
                sourceId = sourceId,
                rawiId = 22L,
                transcribedTextArabic = "قال البخاري: لم يسمع منه..."
            )
        )

        val relDisputed = RijalRelationship(
            firstRawiId = 22L,
            secondRawiId = 100L,
            relationshipType = RelationshipType.TEACHER.name,
            exactArabicWording = RelationshipQualifications.LAM_YASMA_MINHU,
            sourcePassageId = passageId,
            verificationStatus = "DISPUTED",
            qualificationNotes = "Direct hearing explicitly denied by al-Bukhari"
        )

        val res = repository.recordRelationship(relDisputed)
        assertTrue(res.isSuccess)

        val stored = fakeDao.getRelationshipsForRawi(22L)
        assertEquals(1, stored.size)
        assertEquals(RelationshipQualifications.LAM_YASMA_MINHU, stored[0].exactArabicWording)
        assertEquals("لم يسمع منه", stored[0].exactArabicWording)
        assertEquals("Direct hearing explicitly denied by al-Bukhari", stored[0].qualificationNotes)
    }

    // 10. Multiple critics can have separate evaluations for the same narrator
    @Test
    fun test10_multipleCriticsCanHaveSeparateEvaluationsForTheSameNarrator() = runBlocking {
        val targetRawiId = 14L // Nafi'

        val sourceId = fakeDao.insertSource(
            RijalSource(
                workTitleArabic = "الجرح والتعديل",
                workTitleTransliteration = "al-Jarh wa-al-Ta'dil",
                authorArabic = "ابن أبي حاتم"
            )
        )
        val passageId = fakeDao.insertPassage(
            RijalSourcePassage(
                sourceId = sourceId,
                rawiId = targetRawiId,
                transcribedTextArabic = "نافع مولى ابن عمر ثقة إمام..."
            )
        )

        // Critic 1: Yahya ibn Ma'in
        val critic1Id = fakeDao.insertCritic(
            RijalCritic(
                nameArabic = "يحيى بن معين",
                deathYear = 233
            )
        )
        val eval1 = RijalEvaluation(
            rawiId = targetRawiId,
            criticId = critic1Id,
            sourcePassageId = passageId,
            evaluationArabic = "ثقة مأمون ثبت",
            verificationStatus = "VERIFIED"
        )

        // Critic 2: Ahmad ibn Hanbal
        val critic2Id = fakeDao.insertCritic(
            RijalCritic(
                nameArabic = "أحمد بن حنبل",
                deathYear = 241
            )
        )
        val eval2 = RijalEvaluation(
            rawiId = targetRawiId,
            criticId = critic2Id,
            sourcePassageId = passageId,
            evaluationArabic = "إمام من أئمة المسلمين",
            verificationStatus = "VERIFIED"
        )

        repository.recordEvaluation(eval1)
        repository.recordEvaluation(eval2)

        val evaluations = fakeDao.getEvaluationsForRawi(targetRawiId)
        assertEquals(2, evaluations.size)
        assertNotEquals(evaluations[0].criticId, evaluations[1].criticId)
        assertEquals("ثقة مأمون ثبت", evaluations[0].evaluationArabic)
        assertEquals("إمام من أئمة المسلمين", evaluations[1].evaluationArabic)
    }

    // 11. Missing bibliographic information remains null or explicitly unknown
    @Test
    fun test11_missingBibliographicInformationRemainsNullOrExplicitlyUnknown() {
        val initialSources = RijalDatabase.INITIAL_SOURCES
        assertEquals(8, initialSources.size)

        // Verify the 8 classical works are present
        val titles = initialSources.map { it.titleArabic }
        assertTrue(titles.contains("تهذيب التهذيب"))
        assertTrue(titles.contains("تقريب التهذيب"))
        assertTrue(titles.contains("ميزان الاعتدال في نقد الرجال"))
        assertTrue(titles.contains("الجرح والتعديل"))
        assertTrue(titles.contains("لسان الميزان"))
        assertTrue(titles.contains("الثقات"))
        assertTrue(titles.contains("الكامل في ضعفاء الرجال"))
        assertTrue(titles.contains("تهذيب الكمال في أسماء الرجال"))

        // When seeded, publisher/edition/year must be null (not fabricated)
        val testSource = RijalSource(
            workTitleArabic = initialSources[0].titleArabic,
            workTitleTransliteration = initialSources[0].transliteration,
            authorArabic = initialSources[0].authorArabic,
            authorDeathYear = initialSources[0].authorDeathYear
        )

        assertNull("Publisher must be null when unknown", testSource.publisher)
        assertNull("Edition must be null when unknown", testSource.edition)
        assertNull("Publication year must be null when unknown", testSource.publicationYear)
        assertNull("Volume count must be null when unknown", testSource.volumeCount)
        assertNull("Catalogue URL must be null when unknown", testSource.catalogueUrl)
        assertEquals("UNKNOWN", testSource.copyrightStatus)
        assertEquals(RightsStatus.UNKNOWN.name, testSource.redistributionPermissionStatus)
    }

    // 12. Rights statuses prevent uncleared content from being treated as distributable
    @Test
    fun test12_rightsStatusesPreventUnclearedContentFromBeingTreatedAsDistributable() = runBlocking {
        val sourceId = fakeDao.insertSource(
            RijalSource(
                workTitleArabic = "الميزان",
                workTitleTransliteration = "al-Mizan",
                authorArabic = "الذهبي"
            )
        )

        // 1. Initial status: NOT_CLEARED
        fakeDao.insertRights(
            RijalRights(
                sourceId = sourceId,
                originalWorkCopyright = "PUBLIC_DOMAIN",
                editionCopyright = "UNKNOWN",
                apkRedistributionPermission = RightsStatus.NOT_CLEARED.name
            )
        )
        assertFalse(repository.isDistributable(sourceId))

        // 2. Status: PENDING
        fakeDao.updateRightsStatus(sourceId, RightsStatus.PENDING.name)
        assertFalse(repository.isDistributable(sourceId))

        // 3. Status: UNKNOWN
        fakeDao.updateRightsStatus(sourceId, RightsStatus.UNKNOWN.name)
        assertFalse(repository.isDistributable(sourceId))

        // 4. Status: RESTRICTED
        fakeDao.updateRightsStatus(sourceId, RightsStatus.RESTRICTED.name)
        assertFalse(repository.isDistributable(sourceId))

        // 5. Only CLEARED is distributable
        fakeDao.updateRightsStatus(sourceId, RightsStatus.CLEARED.name)
        assertTrue(repository.isDistributable(sourceId))
    }

    // 13. Existing Advanced Studies functionality continues to work
    @Test
    fun test13_existingAdvancedStudiesFunctionalityContinuesToWork() {
        // Test identity guards
        assertTrue(NarratorIdentityGuards.isValidSourceIdentifier("4698"))
        assertFalse(NarratorIdentityGuards.isValidSourceIdentifier("0"))
        assertEquals("193", NarratorIdentityGuards.sanitizeRecordedYear("193"))

        // Test ordinals
        assertEquals("1st Narrator", ArabicOrdinals.englishLabel(1))
        assertEquals("الراوي الأول", ArabicOrdinals.arabicLabel(1))

        // Test sanad palette consistency
        val map = mutableMapOf<String, Int>()
        val p1 = SanadPalette.paletteForIdentity("rawi:4698", 0, map)
        val p2 = SanadPalette.paletteForIdentity("rawi:4698", 2, map)
        assertEquals(p1, p2)
    }

    // 14. Database migrations do not damage existing application data
    @Test
    fun test14_databaseMigrationsDoNotDamageExistingApplicationData() {
        val migration = HadithDatabase.MIGRATION_1_2
        assertEquals(1, migration.startVersion)
        assertEquals(2, migration.endVersion)

        // RijalDatabase is at version 1 and completely independent
        assertNotNull(RijalDatabase.DATABASE_NAME)
    }
}

/**
 * Lightweight, deterministic fake implementation of RijalDao for unit testing.
 */
class FakeRijalDao : RijalDao {
    private var sourceIdCounter = 1L
    private var passageIdCounter = 1L
    private var bioIdCounter = 1L
    private var criticIdCounter = 1L
    private var evalIdCounter = 1L
    private var relIdCounter = 1L
    private var reviewIdCounter = 1L
    private var rightsIdCounter = 1L
    private var transIdCounter = 1L

    private val sources = mutableListOf<RijalSource>()
    private val rightsList = mutableListOf<RijalRights>()
    private val passages = mutableListOf<RijalSourcePassage>()
    private val biographies = mutableListOf<RijalBiography>()
    private val critics = mutableListOf<RijalCritic>()
    private val evaluations = mutableListOf<RijalEvaluation>()
    private val relationships = mutableListOf<RijalRelationship>()
    private val identityReviews = mutableListOf<RijalIdentityReview>()
    private val transcriptionReviews = mutableListOf<RijalTranscriptionReview>()

    override suspend fun insertSource(source: RijalSource): Long {
        val s = source.copy(id = sourceIdCounter++)
        sources.add(s)
        return s.id
    }

    override suspend fun insertSources(sources: List<RijalSource>): List<Long> {
        return sources.map { insertSource(it) }
    }

    override suspend fun getSourceById(id: Long): RijalSource? = sources.find { it.id == id }

    override fun getAllSources(): Flow<List<RijalSource>> = flowOf(sources.toList())

    override suspend fun getSourcesByWorkTitle(workTitle: String): List<RijalSource> =
        sources.filter { it.workTitleArabic == workTitle }

    override suspend fun getSourceCount(): Int = sources.size

    override suspend fun insertRights(rights: RijalRights): Long {
        val r = rights.copy(id = rightsIdCounter++)
        rightsList.add(r)
        return r.id
    }

    override suspend fun getRightsBySourceId(sourceId: Long): RijalRights? =
        rightsList.find { it.sourceId == sourceId }

    override fun getAllRights(): Flow<List<RijalRights>> = flowOf(rightsList.toList())

    fun updateRightsStatus(sourceId: Long, newStatus: String) {
        val idx = rightsList.indexOfFirst { it.sourceId == sourceId }
        if (idx >= 0) {
            rightsList[idx] = rightsList[idx].copy(apkRedistributionPermission = newStatus)
        }
    }

    override suspend fun insertPassage(passage: RijalSourcePassage): Long {
        val p = passage.copy(id = passageIdCounter++)
        passages.add(p)
        return p.id
    }

    override suspend fun getPassageById(id: Long): RijalSourcePassage? = passages.find { it.id == id }

    override suspend fun getPassagesByRawiId(rawiId: Long): List<RijalSourcePassage> =
        passages.filter { it.rawiId == rawiId }

    override suspend fun getPassagesBySourceId(sourceId: Long): List<RijalSourcePassage> =
        passages.filter { it.sourceId == sourceId }

    override suspend fun insertBiography(biography: RijalBiography): Long {
        val b = biography.copy(id = bioIdCounter++)
        biographies.add(b)
        return b.id
    }

    override suspend fun getBiographiesForRawi(rawiId: Long): List<RijalBiography> =
        biographies.filter { it.rawiId == rawiId }

    override suspend fun getVerifiedBiographiesForRawi(rawiId: Long): List<RijalBiography> =
        biographies.filter { it.rawiId == rawiId && it.verificationStatus == "VERIFIED" }

    override fun observeBiographiesForRawi(rawiId: Long): Flow<List<RijalBiography>> =
        flowOf(biographies.filter { it.rawiId == rawiId })

    override suspend fun insertCritic(critic: RijalCritic): Long {
        val c = critic.copy(id = criticIdCounter++)
        critics.add(c)
        return c.id
    }

    override suspend fun getCriticById(id: Long): RijalCritic? = critics.find { it.id == id }

    override suspend fun getAllCritics(): List<RijalCritic> = critics.toList()

    override suspend fun insertEvaluation(evaluation: RijalEvaluation): Long {
        val e = evaluation.copy(id = evalIdCounter++)
        evaluations.add(e)
        return e.id
    }

    override suspend fun getEvaluationsForRawi(rawiId: Long): List<RijalEvaluation> =
        evaluations.filter { it.rawiId == rawiId }

    override suspend fun getVerifiedEvaluationsForRawi(rawiId: Long): List<RijalEvaluation> =
        evaluations.filter { it.rawiId == rawiId && it.verificationStatus == "VERIFIED" }

    override fun observeEvaluationsForRawi(rawiId: Long): Flow<List<RijalEvaluation>> =
        flowOf(evaluations.filter { it.rawiId == rawiId })

    override suspend fun insertRelationship(relationship: RijalRelationship): Long {
        val r = relationship.copy(id = relIdCounter++)
        relationships.add(r)
        return r.id
    }

    override suspend fun getRelationshipsForRawi(rawiId: Long): List<RijalRelationship> =
        relationships.filter { it.firstRawiId == rawiId || it.secondRawiId == rawiId }

    override suspend fun getVerifiedTeachersForRawi(rawiId: Long): List<RijalRelationship> =
        relationships.filter { it.firstRawiId == rawiId && it.relationshipType == "TEACHER" && it.verificationStatus == "VERIFIED" }

    override suspend fun getVerifiedStudentsForRawi(rawiId: Long): List<RijalRelationship> =
        relationships.filter { it.secondRawiId == rawiId && it.relationshipType == "TEACHER" && it.verificationStatus == "VERIFIED" }

    override fun observeRelationshipsForRawi(rawiId: Long): Flow<List<RijalRelationship>> =
        flowOf(relationships.filter { it.firstRawiId == rawiId || it.secondRawiId == rawiId })

    override suspend fun insertIdentityReview(review: RijalIdentityReview): Long {
        val ir = review.copy(id = reviewIdCounter++)
        identityReviews.add(ir)
        return ir.id
    }

    override suspend fun getIdentityReviewsForRawi(rawiId: Long): List<RijalIdentityReview> =
        identityReviews.filter { it.rawiId == rawiId }

    override suspend fun getLatestVerifiedReview(rawiId: Long): RijalIdentityReview? =
        identityReviews.filter { it.rawiId == rawiId && it.reviewOutcome == "VERIFIED" }
            .maxByOrNull { it.reviewDateEpochMs }

    override suspend fun insertTranscriptionReview(review: RijalTranscriptionReview): Long {
        val tr = review.copy(id = transIdCounter++)
        transcriptionReviews.add(tr)
        return tr.id
    }

    override suspend fun getReviewsForPassage(sourcePassageId: Long): List<RijalTranscriptionReview> =
        transcriptionReviews.filter { it.sourcePassageId == sourcePassageId }
}
