package com.sadaqahapps.hadithlibrary.data.local.rijal.repository

import com.sadaqahapps.hadithlibrary.data.local.model.ClassicalEvidenceClassifier
import com.sadaqahapps.hadithlibrary.data.local.model.ClassicalPassageSearchResult
import com.sadaqahapps.hadithlibrary.data.local.model.ClassicalReviewTier
import com.sadaqahapps.hadithlibrary.data.local.model.ClassicalReviewTierFilter
import com.sadaqahapps.hadithlibrary.data.local.model.ClassicalSourceRegistryItem
import com.sadaqahapps.hadithlibrary.data.local.model.ClassicalSourcesOverview
import com.sadaqahapps.hadithlibrary.data.local.model.EvidenceClassification
import com.sadaqahapps.hadithlibrary.data.local.model.RijalStagingStatusSummary
import com.sadaqahapps.hadithlibrary.data.local.model.SourceBackedBiographyItem
import com.sadaqahapps.hadithlibrary.data.local.model.SourceBackedEvaluationItem
import com.sadaqahapps.hadithlibrary.data.local.model.SourceBackedIdentityReviewItem
import com.sadaqahapps.hadithlibrary.data.local.model.SourceBackedNarratorResearchData
import com.sadaqahapps.hadithlibrary.data.local.model.SourceBackedRelationshipItem
import com.sadaqahapps.hadithlibrary.data.local.model.SupplementaryNarratorData
import com.sadaqahapps.hadithlibrary.data.local.model.VerifiedClassicalBiographyDto
import com.sadaqahapps.hadithlibrary.data.local.model.VerifiedClassicalEvaluationDto
import com.sadaqahapps.hadithlibrary.data.local.model.VerifiedDocumentedRelationshipDto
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
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.PassageVerificationStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.RecordVerificationStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.RightsStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.TranscriptionApprovalStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.seed.Stage7ReviewMetadataBundle
import com.sadaqahapps.hadithlibrary.data.local.rijal.util.TranscriptionHashUtil
import com.sadaqahapps.hadithlibrary.data.search.ArabicTextNormalizer
import com.sadaqahapps.hadithlibrary.data.search.MultilingualHadithQueryEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/**
 * Outcome of validating a numeric Hadith-KG `rawi_id` against an authoritative narrator table.
 * Network, database, or index failures NEVER resolve to [Exists].
 */
sealed interface RawiLookupResult {
    data class Exists(val sourceLabel: String) : RawiLookupResult
    data class NotFound(val reason: String) : RawiLookupResult
    data class InvalidId(val rawiId: Long) : RawiLookupResult
    data class Unavailable(val reason: String) : RawiLookupResult
}

/**
 * Repository enforcing scholarly rigor, mandatory source provenance, narrator identity
 * verification, human transcription review, critic verification, Hadith-KG `rawi_id`
 * existence checks, and fail-closed APK redistribution rights clearance.
 */
class RijalSupplementRepository(
    private val rijalDao: RijalDao,
    private val rawiExistenceChecker: (suspend (Long) -> Boolean)? = null,
    private val rawiLookup: (suspend (Long) -> RawiLookupResult)? = null,
    private val onBeforeRead: (suspend () -> Unit)? = null,
    private val stage7MetadataProvider: (() -> Stage7ReviewMetadataBundle?)? = null
) {

    val allSources: Flow<List<RijalSource>> = rijalDao.getAllSources()
    val allRights: Flow<List<RijalRights>> = rijalDao.getAllRights()

    suspend fun getSourceById(id: Long): RijalSource? = rijalDao.getSourceById(id)
    suspend fun getRightsBySourceId(sourceId: Long): RijalRights? = rijalDao.getRightsBySourceId(sourceId)
    suspend fun getPassageById(id: Long): RijalSourcePassage? = rijalDao.getPassageById(id)

    /**
     * Fail-closed check verifying whether a classical source has explicit, unambiguous
     * clearance for APK redistribution.
     *
     * Rules:
     * - Missing rights rows => NOT distributable.
     * - Any conflicting row with status != CLEARED => NOT distributable.
     * - Public domain status of the ancient work or downloadable PDF scans does NOT imply clearance.
     */
    suspend fun isDistributable(sourceId: Long): Boolean {
        if (sourceId <= 0) return false
        val all = rijalDao.getAllRightsForSource(sourceId)
        if (all.isEmpty()) return false
        return all.all { it.apkRedistributionPermission == RightsStatus.CLEARED.name }
    }

    /**
     * Validates that [rawiId] actually exists in authoritative Hadith-KG narrator records.
     * Fails closed when no validator is configured or when lookup encounters a DB/network error.
     */
    suspend fun validateHadithKgRawiExists(rawiId: Long): Result<Unit> {
        if (rawiId <= 0) {
            return Result.failure(IllegalArgumentException("Invalid Hadith-KG rawiId: $rawiId"))
        }

        val outcome: RawiLookupResult = try {
            when {
                rawiLookup != null -> rawiLookup.invoke(rawiId)
                rawiExistenceChecker != null -> {
                    if (rawiExistenceChecker.invoke(rawiId)) {
                        RawiLookupResult.Exists("configured validator")
                    } else {
                        RawiLookupResult.NotFound("rawi_id $rawiId not found")
                    }
                }
                else -> RawiLookupResult.Unavailable(
                    "No authoritative Hadith-KG rawi_id validator is configured."
                )
            }
        } catch (err: Exception) {
            RawiLookupResult.Unavailable(
                "Hadith-KG lookup failed: ${err.localizedMessage ?: err.javaClass.simpleName}"
            )
        }

        return when (outcome) {
            is RawiLookupResult.Exists -> Result.success(Unit)
            is RawiLookupResult.InvalidId -> Result.failure(
                IllegalArgumentException("Invalid Hadith-KG rawiId: ${outcome.rawiId}")
            )
            is RawiLookupResult.NotFound -> Result.failure(
                IllegalArgumentException(
                    "Referenced Hadith-KG rawiId $rawiId does not exist in hadith-kg.db. Synthetic narrators are prohibited."
                )
            )
            is RawiLookupResult.Unavailable -> Result.failure(
                IllegalStateException(
                    "Cannot verify Hadith-KG rawiId $rawiId existence (${outcome.reason}). Lookup failure is never treated as existence."
                )
            )
        }
    }

    /**
     * Attaches an independently verified classical biography to an existing Hadith-KG narrator.
     *
     * Mandatory safeguards (all fail closed):
     * 1. Non-blank Arabic biography text and explicit VERIFIED verificationStatus.
     * 2. Existing Hadith-KG rawiId verified against authoritative narrator records.
     * 3. Mandatory source passage with humanVerificationStatus == VERIFIED.
     * 4. Explicit APPROVED human transcription review for that passage (and no newer failing review).
     * 5. Explicit VERIFIED identity review for rawiId (and no newer non-VERIFIED review).
     * 6. Source has unambiguous CLEARED APK redistribution rights.
     */
    suspend fun attachVerifiedBiography(
        biography: RijalBiography,
        identityReview: RijalIdentityReview? = null,
        transcriptionReview: RijalTranscriptionReview? = null
    ): Result<Long> {
        if (biography.biographyArabic.isBlank()) {
            return Result.failure(IllegalArgumentException("Biography Arabic text cannot be blank."))
        }
        if (biography.verificationStatus != BiographyVerificationStatus.VERIFIED.name) {
            return Result.failure(
                IllegalStateException(
                    "Biography verificationStatus is ${biography.verificationStatus}. Only explicitly VERIFIED biographies may be attached as authoritative."
                )
            )
        }

        validateHadithKgRawiExists(biography.rawiId).getOrElse { return Result.failure(it) }

        val (passage, resolvedTranscriptionReview) = validateVerifiedPassageAndTranscription(
            passageId = biography.sourcePassageId,
            explicitReview = transcriptionReview,
            explicitReviewId = biography.transcriptionReviewId
        ).getOrElse { return Result.failure(it) }

        val resolvedIdentityReview = validateVerifiedIdentity(
            rawiId = biography.rawiId,
            explicitReview = identityReview,
            explicitReviewId = biography.identityReviewId
        ).getOrElse { return Result.failure(it) }

        val savedIdentityReviewId = if (resolvedIdentityReview.id > 0) {
            resolvedIdentityReview.id
        } else {
            rijalDao.insertIdentityReview(resolvedIdentityReview)
        }

        val savedTranscriptionReviewId = if (resolvedTranscriptionReview.id > 0) {
            resolvedTranscriptionReview.id
        } else {
            rijalDao.insertTranscriptionReview(resolvedTranscriptionReview)
        }

        val bioToInsert = biography.copy(
            sourcePassageId = passage.id,
            identityReviewId = savedIdentityReviewId,
            transcriptionReviewId = savedTranscriptionReviewId
        )
        return Result.success(rijalDao.insertBiography(bioToInsert))
    }

    /**
     * Records a scholarly evaluation (Jarh wa Ta'dil) with mandatory provenance, critic
     * verification, narrator identity verification, human transcription verification, and
     * CLEARED distribution rights.
     *
     * Note: Non-VERIFIED statuses (e.g. PENDING, UNDER_REVIEW, DISPUTED) are never returned by
     * authoritative reads (`getVerifiedEvaluationsForRawi` / `getSupplementaryNarratorData`).
     */
    suspend fun recordEvaluation(
        evaluation: RijalEvaluation,
        identityReview: RijalIdentityReview? = null,
        transcriptionReview: RijalTranscriptionReview? = null
    ): Result<Long> {
        if (evaluation.evaluationArabic.isBlank()) {
            return Result.failure(IllegalArgumentException("Evaluation Arabic statement cannot be blank."))
        }
        val statusValid = RecordVerificationStatus.entries.any { it.name == evaluation.verificationStatus }
        if (!statusValid) {
            return Result.failure(
                IllegalArgumentException("Invalid evaluation verificationStatus: '${evaluation.verificationStatus}'.")
            )
        }

        // Validate critic exists and is explicitly verified
        val criticId = evaluation.criticId
            ?: return Result.failure(
                IllegalArgumentException("An evaluation requires a verified criticId attribution.")
            )
        if (criticId <= 0) {
            return Result.failure(IllegalArgumentException("Invalid criticId: $criticId"))
        }
        val critic = rijalDao.getCriticById(criticId)
            ?: return Result.failure(
                IllegalArgumentException("Referenced critic $criticId does not exist.")
            )
        if (critic.nameArabic.isBlank()) {
            return Result.failure(IllegalStateException("Critic $criticId has a blank Arabic name."))
        }
        if (critic.identityVerificationStatus != RecordVerificationStatus.VERIFIED.name) {
            return Result.failure(
                IllegalStateException(
                    "Critic $criticId identityVerificationStatus is ${critic.identityVerificationStatus}. Only VERIFIED critics may be attributed on authoritative evaluations."
                )
            )
        }

        validateHadithKgRawiExists(evaluation.rawiId).getOrElse { return Result.failure(it) }

        val (passage, resolvedTranscriptionReview) = validateVerifiedPassageAndTranscription(
            passageId = evaluation.sourcePassageId,
            explicitReview = transcriptionReview,
            explicitReviewId = evaluation.transcriptionReviewId
        ).getOrElse { return Result.failure(it) }

        val resolvedIdentityReview = validateVerifiedIdentity(
            rawiId = evaluation.rawiId,
            explicitReview = identityReview,
            explicitReviewId = evaluation.identityReviewId
        ).getOrElse { return Result.failure(it) }

        val savedIdentityReviewId = if (resolvedIdentityReview.id > 0) {
            resolvedIdentityReview.id
        } else {
            rijalDao.insertIdentityReview(resolvedIdentityReview)
        }

        val savedTranscriptionReviewId = if (resolvedTranscriptionReview.id > 0) {
            resolvedTranscriptionReview.id
        } else {
            rijalDao.insertTranscriptionReview(resolvedTranscriptionReview)
        }

        val evalToInsert = evaluation.copy(
            sourcePassageId = passage.id,
            identityReviewId = savedIdentityReviewId,
            transcriptionReviewId = savedTranscriptionReviewId
        )
        return Result.success(rijalDao.insertEvaluation(evalToInsert))
    }

    /**
     * Records an explicitly documented narrator relationship (teacher, student, peer, family).
     *
     * Mandatory safeguards:
     * 1. Valid, distinct existing Hadith-KG rawiIds for BOTH narrators.
     * 2. Explicit VERIFIED identity reviews for BOTH narrators independently.
     * 3. Non-blank exact Arabic transmission wording (never inferred from sanad co-occurrence).
     * 4. Verified source passage + APPROVED human transcription review + CLEARED rights.
     */
    suspend fun recordRelationship(
        relationship: RijalRelationship,
        firstIdentityReview: RijalIdentityReview? = null,
        secondIdentityReview: RijalIdentityReview? = null,
        transcriptionReview: RijalTranscriptionReview? = null
    ): Result<Long> {
        if (relationship.firstRawiId <= 0 || relationship.secondRawiId <= 0) {
            return Result.failure(IllegalArgumentException("Invalid narrator identifiers in relationship."))
        }
        if (relationship.firstRawiId == relationship.secondRawiId) {
            return Result.failure(IllegalArgumentException("Relationship cannot link a narrator to themselves."))
        }
        if (relationship.exactArabicWording.isBlank()) {
            return Result.failure(
                IllegalArgumentException("Exact Arabic source wording (e.g., روى عن, روى عنه) must be recorded.")
            )
        }
        val statusValid = RecordVerificationStatus.entries.any { it.name == relationship.verificationStatus }
        if (!statusValid) {
            return Result.failure(
                IllegalArgumentException("Invalid relationship verificationStatus: '${relationship.verificationStatus}'.")
            )
        }

        validateHadithKgRawiExists(relationship.firstRawiId).getOrElse { return Result.failure(it) }
        validateHadithKgRawiExists(relationship.secondRawiId).getOrElse { return Result.failure(it) }

        val (passage, resolvedTranscriptionReview) = validateVerifiedPassageAndTranscription(
            passageId = relationship.sourcePassageId,
            explicitReview = transcriptionReview,
            explicitReviewId = relationship.transcriptionReviewId
        ).getOrElse { return Result.failure(it) }

        val resolvedFirstReview = validateVerifiedIdentity(
            rawiId = relationship.firstRawiId,
            explicitReview = firstIdentityReview,
            explicitReviewId = relationship.firstIdentityReviewId
        ).getOrElse { return Result.failure(it) }

        val resolvedSecondReview = validateVerifiedIdentity(
            rawiId = relationship.secondRawiId,
            explicitReview = secondIdentityReview,
            explicitReviewId = relationship.secondIdentityReviewId
        ).getOrElse { return Result.failure(it) }

        val savedFirstId = if (resolvedFirstReview.id > 0) {
            resolvedFirstReview.id
        } else {
            rijalDao.insertIdentityReview(resolvedFirstReview)
        }
        val savedSecondId = if (resolvedSecondReview.id > 0) {
            resolvedSecondReview.id
        } else {
            rijalDao.insertIdentityReview(resolvedSecondReview)
        }
        val savedTranscriptionId = if (resolvedTranscriptionReview.id > 0) {
            resolvedTranscriptionReview.id
        } else {
            rijalDao.insertTranscriptionReview(resolvedTranscriptionReview)
        }

        val relToInsert = relationship.copy(
            sourcePassageId = passage.id,
            firstIdentityReviewId = savedFirstId,
            secondIdentityReviewId = savedSecondId,
            transcriptionReviewId = savedTranscriptionId
        )
        return Result.success(rijalDao.insertRelationship(relToInsert))
    }

    // --- Authoritative Read Queries (double-filtered in DAO SQL + Kotlin) ---

    suspend fun getVerifiedBiographiesForRawi(rawiId: Long): List<RijalBiography> {
        if (rawiId <= 0) return emptyList()
        return rijalDao.getVerifiedBiographiesForRawi(rawiId).filter { isBiographyFullyCleared(it) }
    }

    suspend fun getVerifiedEvaluationsForRawi(rawiId: Long): List<RijalEvaluation> {
        if (rawiId <= 0) return emptyList()
        return rijalDao.getVerifiedEvaluationsForRawi(rawiId).filter { isEvaluationFullyCleared(it) }
    }

    suspend fun getVerifiedTeachersForRawi(rawiId: Long): List<RijalRelationship> {
        if (rawiId <= 0) return emptyList()
        return rijalDao.getVerifiedTeachersForRawi(rawiId).filter { isRelationshipFullyCleared(it) }
    }

    suspend fun getVerifiedStudentsForRawi(rawiId: Long): List<RijalRelationship> {
        if (rawiId <= 0) return emptyList()
        return rijalDao.getVerifiedStudentsForRawi(rawiId).filter { isRelationshipFullyCleared(it) }
    }

    fun observeBiographiesForRawi(rawiId: Long): Flow<List<RijalBiography>> =
        rijalDao.observeBiographiesForRawi(rawiId)

    fun observeEvaluationsForRawi(rawiId: Long): Flow<List<RijalEvaluation>> =
        rijalDao.observeEvaluationsForRawi(rawiId)

    fun observeRelationshipsForRawi(rawiId: Long): Flow<List<RijalRelationship>> =
        rijalDao.observeRelationshipsForRawi(rawiId)

    suspend fun getSupplementaryNarratorData(
        rawiId: Long,
        rawiNameLookup: suspend (Long) -> String?
    ): SupplementaryNarratorData? {
        if (rawiId <= 0) return null
        onBeforeRead?.invoke()

        val verifiedBios = getVerifiedBiographiesForRawi(rawiId)
        val verifiedEvals = getVerifiedEvaluationsForRawi(rawiId)
        val verifiedTeachers = getVerifiedTeachersForRawi(rawiId)
        val verifiedStudents = getVerifiedStudentsForRawi(rawiId)

        if (verifiedBios.isEmpty() && verifiedEvals.isEmpty() && verifiedTeachers.isEmpty() && verifiedStudents.isEmpty()) {
            return null
        }

        val bioDtos = verifiedBios.mapNotNull { bio ->
            val passage = bio.sourcePassageId?.let { rijalDao.getPassageById(it) } ?: return@mapNotNull null
            val src = rijalDao.getSourceById(passage.sourceId) ?: return@mapNotNull null
            if (!isDistributable(src.id)) return@mapNotNull null
            VerifiedClassicalBiographyDto(
                id = bio.id,
                sourceTitleArabic = src.workTitleArabic,
                authorArabic = src.authorArabic,
                volume = passage.volume,
                printedPage = passage.printedPage,
                digitalPageOrLeaf = passage.digitalPageOrLeaf,
                entryNumber = passage.entryNumber,
                edition = src.edition,
                biographyArabic = bio.biographyArabic,
                verificationStatus = bio.verificationStatus,
                rightsCleared = true
            )
        }

        val evalDtos = verifiedEvals.mapNotNull { ev ->
            val critic = ev.criticId?.let { rijalDao.getCriticById(it) } ?: return@mapNotNull null
            val passage = rijalDao.getPassageById(ev.sourcePassageId) ?: return@mapNotNull null
            val src = rijalDao.getSourceById(passage.sourceId) ?: return@mapNotNull null
            if (!isDistributable(src.id)) return@mapNotNull null
            VerifiedClassicalEvaluationDto(
                id = ev.id,
                criticNameArabic = critic.nameArabic,
                sourceTitleArabic = src.workTitleArabic,
                evaluationArabic = ev.evaluationArabic,
                verificationStatus = ev.verificationStatus,
                volume = passage.volume,
                printedPage = passage.printedPage,
                digitalPageOrLeaf = passage.digitalPageOrLeaf,
                rightsCleared = true
            )
        }

        val teacherDtos = verifiedTeachers.mapNotNull { rel ->
            val otherId = rel.secondRawiId
            val passage = rijalDao.getPassageById(rel.sourcePassageId) ?: return@mapNotNull null
            val src = rijalDao.getSourceById(passage.sourceId) ?: return@mapNotNull null
            if (!isDistributable(src.id)) return@mapNotNull null
            VerifiedDocumentedRelationshipDto(
                id = rel.id,
                relatedRawiId = otherId,
                relatedRawiNameArabic = rawiNameLookup(otherId),
                relationshipType = rel.relationshipType,
                exactArabicWording = rel.exactArabicWording,
                sourceTitleArabic = src.workTitleArabic,
                verificationStatus = rel.verificationStatus,
                qualificationNotes = rel.qualificationNotes,
                volume = passage.volume,
                printedPage = passage.printedPage,
                digitalPageOrLeaf = passage.digitalPageOrLeaf,
                rightsCleared = true
            )
        }

        val studentDtos = verifiedStudents.mapNotNull { rel ->
            val otherId = rel.firstRawiId
            val passage = rijalDao.getPassageById(rel.sourcePassageId) ?: return@mapNotNull null
            val src = rijalDao.getSourceById(passage.sourceId) ?: return@mapNotNull null
            if (!isDistributable(src.id)) return@mapNotNull null
            VerifiedDocumentedRelationshipDto(
                id = rel.id,
                relatedRawiId = otherId,
                relatedRawiNameArabic = rawiNameLookup(otherId),
                relationshipType = rel.relationshipType,
                exactArabicWording = rel.exactArabicWording,
                sourceTitleArabic = src.workTitleArabic,
                verificationStatus = rel.verificationStatus,
                qualificationNotes = rel.qualificationNotes,
                volume = passage.volume,
                printedPage = passage.printedPage,
                digitalPageOrLeaf = passage.digitalPageOrLeaf,
                rightsCleared = true
            )
        }

        if (bioDtos.isEmpty() && evalDtos.isEmpty() && teacherDtos.isEmpty() && studentDtos.isEmpty()) {
            return null
        }

        return SupplementaryNarratorData(
            verifiedBiographies = bioDtos,
            verifiedEvaluations = evalDtos,
            verifiedTeachers = teacherDtos,
            verifiedStudents = studentDtos
        )
    }

    /**
     * Returns aggregate non-content status counts for a narrator's supplementary classical
     * Rijāl records. Zero unverified Arabic text is returned by this method.
     */
    suspend fun getStagingStatusForRawi(rawiId: Long): RijalStagingStatusSummary {
        onBeforeRead?.invoke()
        val sources = rijalDao.getAllSources().first()
        val rightsBySource = rijalDao.getAllRights().first().groupBy { it.sourceId }

        var clearedSourceCount = 0
        var blockedSourceCount = 0
        val clearedTitles = mutableListOf<String>()
        for (src in sources) {
            val sRights = rightsBySource[src.id].orEmpty()
            val cleared = sRights.isNotEmpty() &&
                sRights.all { it.apkRedistributionPermission == RightsStatus.CLEARED.name }
            if (cleared) {
                clearedSourceCount++
                clearedTitles.add(src.workTitleArabic)
            } else {
                blockedSourceCount++
            }
        }

        if (rawiId <= 0) {
            return RijalStagingStatusSummary(
                clearedSourceCount = clearedSourceCount,
                rightsBlockedSourceCount = blockedSourceCount,
                clearedSourceTitlesArabic = clearedTitles
            )
        }

        val passages = rijalDao.getPassagesByRawiId(rawiId)
        val bios = rijalDao.getBiographiesForRawi(rawiId)
        val evals = rijalDao.getEvaluationsForRawi(rawiId)
        val rels = rijalDao.getRelationshipsForRawi(rawiId)
        val reviews = rijalDao.getIdentityReviewsForRawi(rawiId)

        return RijalStagingStatusSummary(
            clearedSourceCount = clearedSourceCount,
            rightsBlockedSourceCount = blockedSourceCount,
            pendingPassagesCount = passages.count { it.humanVerificationStatus != PassageVerificationStatus.VERIFIED.name },
            pendingBiographiesCount = bios.count { it.verificationStatus != BiographyVerificationStatus.VERIFIED.name },
            pendingEvaluationsCount = evals.count { it.verificationStatus != RecordVerificationStatus.VERIFIED.name },
            pendingRelationshipsCount = rels.count { it.verificationStatus != RecordVerificationStatus.VERIFIED.name },
            probableIdentityCount = reviews.count { it.reviewOutcome == IdentityReviewOutcome.PROBABLE.name },
            unresolvedIdentityCount = reviews.count {
                it.reviewOutcome == IdentityReviewOutcome.AMBIGUOUS.name ||
                    it.reviewOutcome == IdentityReviewOutcome.UNMATCHED.name ||
                    it.reviewOutcome == IdentityReviewOutcome.REJECTED.name
            },
            clearedSourceTitlesArabic = clearedTitles
        )
    }

    // --- Stage 9 Source-Backed Research Queries (Rights-Gated, Transparently Attributed) ---

    suspend fun getClassicalSourcesOverview(): ClassicalSourcesOverview {
        onBeforeRead?.invoke()
        val sources = rijalDao.getAllSources().first()
        val rightsBySource = rijalDao.getAllRights().first().groupBy { it.sourceId }
        val passageCountBySource = rijalDao.getAllPassages().groupingBy { it.sourceId }.eachCount()

        val cleared = mutableListOf<ClassicalSourceRegistryItem>()
        val blocked = mutableListOf<ClassicalSourceRegistryItem>()

        for (src in sources) {
            val sRights = rightsBySource[src.id].orEmpty()
            val isCleared = sRights.isNotEmpty() &&
                sRights.all { it.apkRedistributionPermission == RightsStatus.CLEARED.name }
            val primaryRight = sRights.firstOrNull()
            val item = ClassicalSourceRegistryItem(
                sourceId = src.id,
                workTitleArabic = src.workTitleArabic,
                workTitleTransliteration = src.workTitleTransliteration,
                authorArabic = src.authorArabic,
                authorDeathYear = src.authorDeathYear,
                edition = src.edition,
                publicationLocation = src.publicationLocation,
                publicationYear = src.publicationYear,
                sourceInstitution = src.sourceInstitution,
                catalogueUrl = src.catalogueUrl,
                digitalEditionUrl = src.digitalEditionUrl,
                copyrightStatus = src.copyrightStatus,
                redistributionStatus = primaryRight?.apkRedistributionPermission
                    ?: src.redistributionPermissionStatus,
                attributionRequirements = primaryRight?.attributionRequirements ?: src.attributionRequirements,
                passageCountInDb = if (isCleared) passageCountBySource[src.id] ?: 0 else 0,
                notes = src.notes
            )
            if (isCleared) cleared.add(item) else blocked.add(item)
        }

        return ClassicalSourcesOverview(
            clearedSources = cleared,
            blockedCanonicalSources = blocked
        )
    }

    suspend fun searchClassicalPassages(
        query: String = "",
        tierFilter: ClassicalReviewTierFilter = ClassicalReviewTierFilter.ALL
    ): List<ClassicalPassageSearchResult> {
        onBeforeRead?.invoke()
        val sourcesById = rijalDao.getAllSources().first().associateBy { it.id }
        val allPassages = rijalDao.getAllPassages()
        val allBios = rijalDao.getAllBiographies().groupBy { it.sourcePassageId }
        val allEvals = rijalDao.getAllEvaluations().groupBy { it.sourcePassageId }
        val allRels = rijalDao.getAllRelationships()
        val relsByPassageId = allRels.groupBy { it.sourcePassageId }
        val criticsById = rijalDao.getAllCritics().associateBy { it.id }
        val latestIdentityByRawi = rijalDao.getAllIdentityReviews().groupBy { it.rawiId }
        val stage7Bundle = stage7MetadataProvider?.invoke()

        // Only CLEARED sources can ever be exposed.
        val clearedPassages = allPassages.filter { isDistributable(it.sourceId) }
        val clearedSourceIdsByRawi = clearedPassages
            .filter { it.rawiId != null }
            .groupBy { it.rawiId!! }
            .mapValues { (_, list) -> list.map { it.sourceId }.distinct() }

        val results = mutableListOf<ClassicalPassageSearchResult>()
        for (passage in clearedPassages) {
            val source = sourcesById[passage.sourceId] ?: continue
            val sha = TranscriptionHashUtil.computeSha256Hex(passage.transcribedTextArabic).lowercase()
            val meta = stage7Bundle?.entriesBySha256?.get(sha)
            val bios = allBios[passage.id].orEmpty()
            val evals = allEvals[passage.id].orEmpty()
            val rels = relsByPassageId[passage.id].orEmpty()
            val trReview = rijalDao.getReviewsForPassage(passage.id).firstOrNull()
            val idReview = passage.rawiId?.let { latestIdentityByRawi[it]?.firstOrNull() }

            val tier = meta?.tier ?: inferReviewTier(passage.rawiId, idReview?.reviewOutcome)
            val matchCategory = meta?.matchCategory ?: when {
                passage.rawiId == null -> IdentityReviewOutcome.UNMATCHED.name
                idReview != null -> idReview.reviewOutcome
                else -> "STAGED"
            }

            if (!matchesTierFilter(tier, tierFilter)) continue

            val studentCount = passage.rawiId?.let { rid ->
                allRels.count { it.secondRawiId == rid && isDistributableByMap(it.sourcePassageId, clearedPassages) }
            } ?: 0

            val conflicting = meta?.conflictingEvidence ?: idReview?.conflictingEvidence
            val identifying = meta?.independentIdentifyingEvidence ?: idReview?.independentIdentifyingEvidence
            val urwaAddendum = meta?.urwaAddendum ?: if (passage.rawiId == 5594L) stage7Bundle?.urwaCompletionAddendum else null

            val hasAmbiguityOrUnmatched = passage.rawiId == null ||
                tier == ClassicalReviewTier.TIER_3A_AMBIGUOUS ||
                tier == ClassicalReviewTier.TIER_3B_UNMATCHED ||
                idReview?.reviewOutcome == IdentityReviewOutcome.AMBIGUOUS.name ||
                idReview?.reviewOutcome == IdentityReviewOutcome.UNMATCHED.name ||
                idReview?.reviewOutcome == IdentityReviewOutcome.REJECTED.name

            val hasUncertainCritic = evals.any { ev ->
                val critic = ev.criticId?.let { criticsById[it] }
                isUncertainCriticAttribution(critic, ev)
            }

            val sourceIdsForClassification = passage.rawiId?.let { clearedSourceIdsByRawi[it] }
                ?: listOf(passage.sourceId)

            val evidenceClass = ClassicalEvidenceClassifier.classifyRecord(
                distinctClearedSourceIds = sourceIdsForClassification,
                hasIdentityAmbiguityOrUnmatched = hasAmbiguityOrUnmatched,
                hasConflictOrOrthographyFlag = !conflicting.isNullOrBlank(),
                hasUncertainCriticAttribution = hasUncertainCritic,
                hasIncompleteContinuation = urwaAddendum != null && !urwaAddendum.biographyComplete
            )

            val kunya = meta?.kunya ?: bios.firstOrNull()?.kunya
            val nasab = meta?.nasab ?: bios.firstOrNull()?.nasab
            val deathInfo = meta?.deathInfo ?: bios.firstOrNull()?.deathInfo
            val heading = meta?.entryHeadingArabic ?: passage.entryHeadingArabic.orEmpty()

            if (query.isNotBlank() && !matchesSearchQuery(
                    query = query,
                    rawiId = passage.rawiId,
                    entryKey = meta?.entryKey,
                    heading = heading,
                    textArabic = passage.transcribedTextArabic,
                    kunya = kunya,
                    nasab = nasab,
                    deathInfo = deathInfo,
                    sourceTitleArabic = source.workTitleArabic,
                    authorArabic = source.authorArabic,
                    printedPage = passage.printedPage,
                    digitalPage = passage.digitalPageOrLeaf,
                    identifyingEvidence = identifying,
                    conflictingEvidence = conflicting
                )
            ) {
                continue
            }

            results.add(
                ClassicalPassageSearchResult(
                    passageId = passage.id,
                    entryKey = meta?.entryKey ?: "passage_${passage.id}",
                    rawiId = passage.rawiId,
                    reviewTier = tier,
                    matchCategory = matchCategory,
                    entryHeadingArabic = heading.ifBlank { "Unnamed Classical Entry" },
                    sourceId = source.id,
                    sourceTitleArabic = source.workTitleArabic,
                    authorArabic = source.authorArabic,
                    edition = source.edition,
                    volume = passage.volume,
                    printedPage = meta?.printedPage ?: passage.printedPage,
                    digitalPageOrLeaf = passage.digitalPageOrLeaf,
                    wellcomeIiifUrl = meta?.wellcomeIiifUrl ?: passage.pageUrl,
                    rightsCleared = true,
                    evidenceClassification = evidenceClass,
                    passageHumanStatus = passage.humanVerificationStatus,
                    transcriptionApprovalStatus = trReview?.approvalStatus ?: TranscriptionApprovalStatus.PENDING.name,
                    biographyStatus = bios.firstOrNull()?.verificationStatus,
                    sha256Utf8 = sha,
                    transcribedTextArabic = passage.transcribedTextArabic,
                    kunya = kunya,
                    nasab = nasab,
                    deathInfo = deathInfo,
                    independentIdentifyingEvidence = identifying,
                    conflictingEvidence = conflicting,
                    notes = meta?.notes,
                    evaluationsCount = evals.size,
                    teachersCount = rels.size,
                    studentsCount = studentCount,
                    urwaAddendum = urwaAddendum
                )
            )
        }

        return results.sortedWith(
            compareBy<ClassicalPassageSearchResult> { it.reviewTier.ordinal }
                .thenBy { it.printedPage?.toIntOrNull() ?: Int.MAX_VALUE }
                .thenBy { it.passageId }
        )
    }

    suspend fun getSourceBackedResearchData(
        rawiId: Long,
        rawiNameLookup: suspend (Long) -> String? = { null }
    ): SourceBackedNarratorResearchData? {
        if (rawiId <= 0) return null
        onBeforeRead?.invoke()

        val sourcesById = rijalDao.getAllSources().first().associateBy { it.id }
        val rightsBySource = rijalDao.getAllRights().first().groupBy { it.sourceId }
        val stage7Bundle = stage7MetadataProvider?.invoke()
        val criticsById = rijalDao.getAllCritics().associateBy { it.id }

        val passages = rijalDao.getPassagesByRawiId(rawiId).filter { isDistributable(it.sourceId) }
        val bios = rijalDao.getBiographiesForRawi(rawiId)
        val evals = rijalDao.getEvaluationsForRawi(rawiId)
        val rawRels = rijalDao.getRelationshipsForRawi(rawiId)
        val idReviews = rijalDao.getIdentityReviewsForRawi(rawiId)

        if (passages.isEmpty() && bios.isEmpty() && evals.isEmpty() && rawRels.isEmpty() && idReviews.isEmpty()) {
            return null
        }

        val allClearedPassagesById = rijalDao.getAllPassages()
            .filter { isDistributable(it.sourceId) }
            .associateBy { it.id }
        val headingByRawiId = allClearedPassagesById.values
            .filter { it.rawiId != null && !it.entryHeadingArabic.isNullOrBlank() }
            .associate { it.rawiId!! to it.entryHeadingArabic!! }

        val latestIdReview = idReviews.firstOrNull()
        val distinctClearedSourceIds = passages.map { it.sourceId }.distinct()
        val urwaAddendum = if (rawiId == 5594L) {
            stage7Bundle?.urwaCompletionAddendum
                ?: stage7Bundle?.entriesByRawiId?.get(5594L)?.firstOrNull()?.urwaAddendum
        } else {
            null
        }

        val bioItems = mutableListOf<SourceBackedBiographyItem>()
        val coveredPassageIds = mutableSetOf<Long>()

        for (bio in bios) {
            val passageId = bio.sourcePassageId ?: continue
            val passage = allClearedPassagesById[passageId] ?: rijalDao.getPassageById(passageId) ?: continue
            if (!isDistributable(passage.sourceId)) continue
            val source = sourcesById[passage.sourceId] ?: continue
            val sRights = rightsBySource[source.id].orEmpty()
            val primaryRight = sRights.firstOrNull()
            val trReview = rijalDao.getReviewsForPassage(passage.id).firstOrNull()
            val idReview = bio.identityReviewId?.let { rijalDao.getIdentityReviewById(it) } ?: latestIdReview
            val sha = trReview?.reviewedTextSha256
                ?: TranscriptionHashUtil.computeSha256Hex(passage.transcribedTextArabic).lowercase()
            val meta = stage7Bundle?.entriesBySha256?.get(sha.lowercase())
            val tier = meta?.tier ?: inferReviewTier(rawiId, idReview?.reviewOutcome)
            val conflicting = meta?.conflictingEvidence ?: idReview?.conflictingEvidence

            val evidenceClass = ClassicalEvidenceClassifier.classifyRecord(
                distinctClearedSourceIds = distinctClearedSourceIds,
                hasIdentityAmbiguityOrUnmatched = tier == ClassicalReviewTier.TIER_3A_AMBIGUOUS ||
                    idReview?.reviewOutcome == IdentityReviewOutcome.AMBIGUOUS.name ||
                    idReview?.reviewOutcome == IdentityReviewOutcome.REJECTED.name,
                hasConflictOrOrthographyFlag = !conflicting.isNullOrBlank(),
                hasIncompleteContinuation = urwaAddendum != null && !urwaAddendum.biographyComplete
            )

            bioItems.add(
                SourceBackedBiographyItem(
                    passageId = passage.id,
                    biographyId = bio.id,
                    sourceId = source.id,
                    sourceTitleArabic = source.workTitleArabic,
                    sourceTitleTransliteration = source.workTitleTransliteration,
                    authorArabic = source.authorArabic,
                    authorDeathYear = source.authorDeathYear,
                    edition = source.edition,
                    volume = passage.volume,
                    printedPage = meta?.printedPage ?: passage.printedPage,
                    digitalPageOrLeaf = passage.digitalPageOrLeaf,
                    wellcomeIiifUrl = meta?.wellcomeIiifUrl ?: passage.pageUrl,
                    rightsCleared = true,
                    copyrightStatus = source.copyrightStatus,
                    attributionRequirements = primaryRight?.attributionRequirements ?: source.attributionRequirements,
                    biographyArabic = bio.biographyArabic,
                    kunya = meta?.kunya ?: bio.kunya,
                    nasab = meta?.nasab ?: bio.nasab,
                    deathInfo = meta?.deathInfo ?: bio.deathInfo,
                    sha256Utf8 = sha,
                    evidenceClassification = evidenceClass,
                    technicalStatus = bio.verificationStatus,
                    passageHumanStatus = passage.humanVerificationStatus,
                    transcriptionApprovalStatus = trReview?.approvalStatus ?: TranscriptionApprovalStatus.PENDING.name,
                    reviewTier = tier,
                    independentIdentifyingEvidence = meta?.independentIdentifyingEvidence ?: idReview?.independentIdentifyingEvidence,
                    conflictingEvidence = conflicting,
                    notes = meta?.notes,
                    corroboratingSourcesCount = distinctClearedSourceIds.size.coerceAtLeast(1),
                    corroborationCaveat = if (distinctClearedSourceIds.size >= 2) {
                        "Corroborated across ${distinctClearedSourceIds.size} distinct rights-cleared sources; verify whether later works transmit independently or quote the earlier compilation."
                    } else null
                )
            )
            coveredPassageIds.add(passage.id)
        }

        // Also expose cleared unlinked candidate passages (e.g. Tier 3A AMBIGUOUS like 59415 or 4615)
        // strictly marked UNRESOLVED without promoting them into linked RijalBiography records.
        for (passage in passages) {
            if (passage.id in coveredPassageIds) continue
            val source = sourcesById[passage.sourceId] ?: continue
            val sRights = rightsBySource[source.id].orEmpty()
            val primaryRight = sRights.firstOrNull()
            val trReview = rijalDao.getReviewsForPassage(passage.id).firstOrNull()
            val sha = trReview?.reviewedTextSha256
                ?: TranscriptionHashUtil.computeSha256Hex(passage.transcribedTextArabic).lowercase()
            val meta = stage7Bundle?.entriesBySha256?.get(sha.lowercase())
            val tier = meta?.tier ?: inferReviewTier(rawiId, latestIdReview?.reviewOutcome)
            val conflicting = meta?.conflictingEvidence ?: latestIdReview?.conflictingEvidence

            val evidenceClass = ClassicalEvidenceClassifier.classifyRecord(
                distinctClearedSourceIds = distinctClearedSourceIds,
                hasIdentityAmbiguityOrUnmatched = true,
                hasConflictOrOrthographyFlag = !conflicting.isNullOrBlank()
            )
            bioItems.add(
                SourceBackedBiographyItem(
                    passageId = passage.id,
                    biographyId = null,
                    sourceId = source.id,
                    sourceTitleArabic = source.workTitleArabic,
                    sourceTitleTransliteration = source.workTitleTransliteration,
                    authorArabic = source.authorArabic,
                    authorDeathYear = source.authorDeathYear,
                    edition = source.edition,
                    volume = passage.volume,
                    printedPage = meta?.printedPage ?: passage.printedPage,
                    digitalPageOrLeaf = passage.digitalPageOrLeaf,
                    wellcomeIiifUrl = meta?.wellcomeIiifUrl ?: passage.pageUrl,
                    rightsCleared = true,
                    copyrightStatus = source.copyrightStatus,
                    attributionRequirements = primaryRight?.attributionRequirements ?: source.attributionRequirements,
                    biographyArabic = passage.transcribedTextArabic,
                    kunya = meta?.kunya,
                    nasab = meta?.nasab,
                    deathInfo = meta?.deathInfo,
                    sha256Utf8 = sha,
                    evidenceClassification = evidenceClass,
                    technicalStatus = latestIdReview?.reviewOutcome ?: IdentityReviewOutcome.AMBIGUOUS.name,
                    passageHumanStatus = passage.humanVerificationStatus,
                    transcriptionApprovalStatus = trReview?.approvalStatus ?: TranscriptionApprovalStatus.PENDING.name,
                    reviewTier = tier,
                    independentIdentifyingEvidence = meta?.independentIdentifyingEvidence ?: latestIdReview?.independentIdentifyingEvidence,
                    conflictingEvidence = conflicting,
                    notes = meta?.notes ?: "Candidate classical passage kept unlinked due to unresolved narrator identity."
                )
            )
        }

        val preserveEvalDifferenceNote = if (evals.size >= 2) {
            "Multiple individual scholar/critic evaluations (${evals.size}) are preserved separately without synthesizing or averaging grades."
        } else null

        val evalItems = evals.mapNotNull { ev ->
            val passage = allClearedPassagesById[ev.sourcePassageId] ?: rijalDao.getPassageById(ev.sourcePassageId)
                ?: return@mapNotNull null
            if (!isDistributable(passage.sourceId)) return@mapNotNull null
            val source = sourcesById[passage.sourceId] ?: return@mapNotNull null
            val critic = ev.criticId?.let { criticsById[it] } ?: RijalCritic(
                nameArabic = "غير محدد",
                identityVerificationStatus = RecordVerificationStatus.PENDING.name
            )
            val trReview = rijalDao.getReviewsForPassage(passage.id).firstOrNull()
            val sha = TranscriptionHashUtil.computeSha256Hex(passage.transcribedTextArabic).lowercase()
            val meta = stage7Bundle?.entriesBySha256?.get(sha)
            val uncertainAttribution = isUncertainCriticAttribution(critic, ev)
            val uncertainNote = if (uncertainAttribution) {
                "Attribution / death-report transmission note: verify direct vs. intermediate attribution (e.g. al-Wāqidī d. 207 AH reported within Ibn Saʿd) before citing as direct evaluation."
            } else null

            val evalClass = ClassicalEvidenceClassifier.classifyRecord(
                distinctClearedSourceIds = distinctClearedSourceIds,
                hasIdentityAmbiguityOrUnmatched = latestIdReview?.reviewOutcome == IdentityReviewOutcome.AMBIGUOUS.name,
                hasUncertainCriticAttribution = uncertainAttribution
            )

            SourceBackedEvaluationItem(
                evaluationId = ev.id,
                criticNameArabic = critic.nameArabic,
                criticKunyaAndNisba = critic.kunyaAndNisba,
                criticDeathYear = critic.deathYear,
                criticVerificationStatus = critic.identityVerificationStatus,
                uncertainAttributionNote = uncertainNote,
                evaluationArabic = ev.evaluationArabic,
                evaluationClassification = ev.evaluationClassification,
                sourceId = source.id,
                sourceTitleArabic = source.workTitleArabic,
                authorArabic = source.authorArabic,
                volume = passage.volume,
                printedPage = meta?.printedPage ?: passage.printedPage,
                digitalPageOrLeaf = passage.digitalPageOrLeaf,
                wellcomeIiifUrl = meta?.wellcomeIiifUrl ?: passage.pageUrl,
                evidenceClassification = evalClass,
                technicalStatus = ev.verificationStatus,
                transcriptionApprovalStatus = trReview?.approvalStatus ?: TranscriptionApprovalStatus.PENDING.name,
                preserveDifferenceNote = preserveEvalDifferenceNote
            )
        }

        val teachers = mutableListOf<SourceBackedRelationshipItem>()
        val students = mutableListOf<SourceBackedRelationshipItem>()
        val nameCache = mutableMapOf<Long, String?>()

        for (rel in rawRels) {
            val passage = allClearedPassagesById[rel.sourcePassageId] ?: rijalDao.getPassageById(rel.sourcePassageId)
                ?: continue
            if (!isDistributable(passage.sourceId)) continue
            val source = sourcesById[passage.sourceId] ?: continue
            val isTeacherOfTarget = rel.firstRawiId == rawiId
            val otherId = if (isTeacherOfTarget) rel.secondRawiId else rel.firstRawiId

            val resolvedName = nameCache.getOrPut(otherId) {
                rawiNameLookup(otherId)?.takeIf { it.isNotBlank() }
                    ?: headingByRawiId[otherId]?.takeIf { it.isNotBlank() }
                    ?: if (isTeacherOfTarget) extractTeacherLabelFromNotes(rel.qualificationNotes) else null
            } ?: "Narrator #$otherId"

            val otherIdentityReview = if (isTeacherOfTarget) {
                rel.secondIdentityReviewId?.let { rijalDao.getIdentityReviewById(it) }
                    ?: rijalDao.getIdentityReviewsForRawi(otherId).firstOrNull()
            } else {
                rel.firstIdentityReviewId?.let { rijalDao.getIdentityReviewById(it) }
                    ?: rijalDao.getIdentityReviewsForRawi(otherId).firstOrNull()
            }
            val otherIdentityStatus = otherIdentityReview?.reviewOutcome ?: "PENDING_VERIFICATION"

            val sha = TranscriptionHashUtil.computeSha256Hex(passage.transcribedTextArabic).lowercase()
            val meta = stage7Bundle?.entriesBySha256?.get(sha)
            val relClass = ClassicalEvidenceClassifier.classifyRecord(
                distinctClearedSourceIds = listOf(source.id),
                hasIdentityAmbiguityOrUnmatched = otherIdentityStatus == IdentityReviewOutcome.AMBIGUOUS.name ||
                    otherIdentityStatus == IdentityReviewOutcome.REJECTED.name ||
                    rel.verificationStatus == RecordVerificationStatus.DISPUTED.name
            )

            val item = SourceBackedRelationshipItem(
                relationshipId = rel.id,
                relatedRawiId = otherId,
                relatedRawiNameArabic = resolvedName,
                isTeacherOfTarget = isTeacherOfTarget,
                relationshipType = rel.relationshipType,
                exactArabicWording = rel.exactArabicWording,
                sourceId = source.id,
                sourceTitleArabic = source.workTitleArabic,
                volume = passage.volume,
                printedPage = meta?.printedPage ?: passage.printedPage,
                digitalPageOrLeaf = passage.digitalPageOrLeaf,
                wellcomeIiifUrl = meta?.wellcomeIiifUrl ?: passage.pageUrl,
                qualificationNotes = rel.qualificationNotes,
                evidenceClassification = relClass,
                technicalStatus = rel.verificationStatus,
                secondNarratorIdentityStatus = otherIdentityStatus
            )
            if (isTeacherOfTarget) teachers.add(item) else students.add(item)
        }

        val reviewItems = idReviews.map { rev ->
            SourceBackedIdentityReviewItem(
                reviewId = rev.id,
                candidateSourceEntry = rev.candidateSourceEntry,
                nameComparison = rev.nameComparison,
                kunyaComparison = rev.kunyaComparison,
                nasabComparison = rev.nasabComparison,
                chronologicalComparison = rev.chronologicalComparison,
                independentIdentifyingEvidence = rev.independentIdentifyingEvidence,
                conflictingEvidence = rev.conflictingEvidence,
                reviewOutcome = rev.reviewOutcome,
                supportingSourceReferences = rev.supportingSourceReferences
            )
        }

        val allClassifications = bioItems.map { it.evidenceClassification } +
            evalItems.map { it.evidenceClassification } +
            teachers.map { it.evidenceClassification } +
            students.map { it.evidenceClassification }

        val summaryClassification = when {
            bioItems.any { it.evidenceClassification == EvidenceClassification.UNRESOLVED } ||
                idReviews.any { it.reviewOutcome == IdentityReviewOutcome.AMBIGUOUS.name || it.reviewOutcome == IdentityReviewOutcome.UNMATCHED.name } ->
                EvidenceClassification.UNRESOLVED
            bioItems.any { it.evidenceClassification == EvidenceClassification.CROSS_SOURCE_CORROBORATED } ->
                EvidenceClassification.CROSS_SOURCE_CORROBORATED
            allClassifications.any { it == EvidenceClassification.SOURCE_ATTESTED } ->
                EvidenceClassification.SOURCE_ATTESTED
            else -> EvidenceClassification.UNRESOLVED
        }

        val sourcesOverview = getClassicalSourcesOverview()

        return SourceBackedNarratorResearchData(
            rawiId = rawiId,
            summaryClassification = summaryClassification,
            biographies = bioItems,
            evaluations = evalItems,
            teachers = teachers,
            students = students,
            identityReviews = reviewItems,
            sourcesOverview = sourcesOverview,
            urwaAddendum = urwaAddendum
        )
    }

    private fun inferReviewTier(rawiId: Long?, identityOutcome: String?): ClassicalReviewTier =
        when {
            rawiId == null || identityOutcome == IdentityReviewOutcome.UNMATCHED.name -> ClassicalReviewTier.TIER_3B_UNMATCHED
            identityOutcome == IdentityReviewOutcome.AMBIGUOUS.name -> ClassicalReviewTier.TIER_3A_AMBIGUOUS
            else -> ClassicalReviewTier.UNSPECIFIED
        }

    private fun matchesTierFilter(tier: ClassicalReviewTier, filter: ClassicalReviewTierFilter): Boolean =
        when (filter) {
            ClassicalReviewTierFilter.ALL -> true
            ClassicalReviewTierFilter.TIER_1 -> tier == ClassicalReviewTier.TIER_1_STRONGEST
            ClassicalReviewTierFilter.TIER_2 -> tier == ClassicalReviewTier.TIER_2_FLAGGED
            ClassicalReviewTierFilter.TIER_3A_AMBIGUOUS -> tier == ClassicalReviewTier.TIER_3A_AMBIGUOUS
            ClassicalReviewTierFilter.TIER_3B_UNMATCHED -> tier == ClassicalReviewTier.TIER_3B_UNMATCHED
        }

    private fun isDistributableByMap(passageId: Long, clearedPassages: List<RijalSourcePassage>): Boolean =
        clearedPassages.any { it.id == passageId }

    private fun isUncertainCriticAttribution(critic: RijalCritic?, ev: RijalEvaluation): Boolean {
        val criticName = critic?.nameArabic.orEmpty()
        val classification = ev.evaluationClassification.orEmpty()
        return criticName.contains("الواقدي") ||
            criticName.contains("محمد بن عمر") ||
            critic?.deathYear == 207 ||
            classification.contains("confirm", ignoreCase = true) ||
            classification.contains("uncertain", ignoreCase = true)
    }

    private fun extractTeacherLabelFromNotes(notes: String?): String? {
        if (notes.isNullOrBlank()) return null
        val match = Regex("teacher label:\\s*(.+?)(?:\\.|$)").find(notes) ?: return null
        return match.groupValues.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
    }

    private fun matchesSearchQuery(
        query: String,
        rawiId: Long?,
        entryKey: String?,
        heading: String,
        textArabic: String,
        kunya: String?,
        nasab: String?,
        deathInfo: String?,
        sourceTitleArabic: String,
        authorArabic: String,
        printedPage: String?,
        digitalPage: String?,
        identifyingEvidence: String?,
        conflictingEvidence: String?
    ): Boolean {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return true
        val normQuery = ArabicTextNormalizer.normalizeForSearch(trimmed)
        val lowerQuery = trimmed.lowercase()

        val arabicFields = listOfNotNull(
            heading,
            textArabic,
            kunya,
            nasab,
            deathInfo,
            sourceTitleArabic,
            authorArabic
        )
        if (normQuery.isNotEmpty() && arabicFields.any {
                ArabicTextNormalizer.normalizeForSearch(it).contains(normQuery)
            }
        ) {
            return true
        }
        val literalFields = listOfNotNull(
            rawiId?.toString(),
            entryKey,
            printedPage,
            digitalPage,
            identifyingEvidence,
            conflictingEvidence
        )
        if (literalFields.any { it.lowercase().contains(lowerQuery) }) return true
        if (!trimmed.any { it in 'a'..'z' || it in 'A'..'Z' }) return false

        val plan = MultilingualHadithQueryEngine.analyzeQuery(trimmed)
        return MultilingualHadithQueryEngine.matchesFields(
            plan,
            rawiId?.toString(),
            entryKey,
            heading,
            textArabic,
            kunya,
            nasab,
            deathInfo,
            sourceTitleArabic,
            authorArabic,
            printedPage,
            digitalPage,
            identifyingEvidence,
            conflictingEvidence
        )
    }

    // --- Internal Fail-Closed Validation Helpers ---

    private suspend fun isBiographyFullyCleared(bio: RijalBiography): Boolean {
        if (bio.verificationStatus != BiographyVerificationStatus.VERIFIED.name) return false
        if (bio.biographyArabic.isBlank()) return false
        val passageId = bio.sourcePassageId ?: return false
        val passageOk = validateVerifiedPassageAndTranscription(
            passageId = passageId,
            explicitReview = null,
            explicitReviewId = bio.transcriptionReviewId
        ).isSuccess
        if (!passageOk) return false
        val idReviewId = bio.identityReviewId ?: return false
        return validateVerifiedIdentity(bio.rawiId, null, idReviewId).isSuccess
    }

    private suspend fun isEvaluationFullyCleared(ev: RijalEvaluation): Boolean {
        if (ev.verificationStatus != RecordVerificationStatus.VERIFIED.name) return false
        if (ev.evaluationArabic.isBlank()) return false
        val criticId = ev.criticId ?: return false
        val critic = rijalDao.getCriticById(criticId) ?: return false
        if (critic.identityVerificationStatus != RecordVerificationStatus.VERIFIED.name || critic.nameArabic.isBlank()) {
            return false
        }
        val passageOk = validateVerifiedPassageAndTranscription(
            passageId = ev.sourcePassageId,
            explicitReview = null,
            explicitReviewId = ev.transcriptionReviewId
        ).isSuccess
        if (!passageOk) return false
        val idReviewId = ev.identityReviewId ?: return false
        return validateVerifiedIdentity(ev.rawiId, null, idReviewId).isSuccess
    }

    private suspend fun isRelationshipFullyCleared(rel: RijalRelationship): Boolean {
        if (rel.verificationStatus != RecordVerificationStatus.VERIFIED.name) return false
        if (rel.exactArabicWording.isBlank()) return false
        if (rel.firstRawiId <= 0 || rel.secondRawiId <= 0 || rel.firstRawiId == rel.secondRawiId) return false
        val passageOk = validateVerifiedPassageAndTranscription(
            passageId = rel.sourcePassageId,
            explicitReview = null,
            explicitReviewId = rel.transcriptionReviewId
        ).isSuccess
        if (!passageOk) return false
        val firstIdReviewId = rel.firstIdentityReviewId ?: return false
        val secondIdReviewId = rel.secondIdentityReviewId ?: return false
        return validateVerifiedIdentity(rel.firstRawiId, null, firstIdReviewId).isSuccess &&
            validateVerifiedIdentity(rel.secondRawiId, null, secondIdReviewId).isSuccess
    }

    private suspend fun validateVerifiedPassageAndTranscription(
        passageId: Long?,
        explicitReview: RijalTranscriptionReview?,
        explicitReviewId: Long?
    ): Result<Pair<RijalSourcePassage, RijalTranscriptionReview>> {
        if (passageId == null || passageId <= 0) {
            return Result.failure(
                IllegalArgumentException("A valid sourcePassageId is mandatory for authoritative records.")
            )
        }
        val passage = rijalDao.getPassageById(passageId)
            ?: return Result.failure(
                IllegalArgumentException("Source passage $passageId does not exist in supplementary database.")
            )
        if (passage.sourceId <= 0) {
            return Result.failure(
                IllegalArgumentException("Source passage $passageId has an invalid sourceId.")
            )
        }
        rijalDao.getSourceById(passage.sourceId)
            ?: return Result.failure(
                IllegalArgumentException("Source ${passage.sourceId} referenced by passage $passageId does not exist.")
            )

        // Rights check (fail-closed)
        if (!isDistributable(passage.sourceId)) {
            val statusSummary = rijalDao.getAllRightsForSource(passage.sourceId)
                .joinToString(",") { it.apkRedistributionPermission }
                .ifBlank { "MISSING" }
            return Result.failure(
                IllegalStateException(
                    "Source ${passage.sourceId} is not cleared for APK redistribution (rights status: $statusSummary)."
                )
            )
        }

        // Passage human verification check
        if (passage.humanVerificationStatus != PassageVerificationStatus.VERIFIED.name) {
            return Result.failure(
                IllegalStateException(
                    "Source passage $passageId has humanVerificationStatus=${passage.humanVerificationStatus}. Only VERIFIED human-checked passages are accepted."
                )
            )
        }
        if (passage.transcribedTextArabic.isBlank()) {
            return Result.failure(
                IllegalArgumentException("Source passage $passageId has blank transcribedTextArabic.")
            )
        }

        // Existing latest review check: a newer failed/incomplete review blocks authoritative use
        val existingReviews = rijalDao.getReviewsForPassage(passageId)
        val latestExisting = existingReviews.firstOrNull()
        if (explicitReview == null && latestExisting != null &&
            latestExisting.approvalStatus != TranscriptionApprovalStatus.APPROVED.name
        ) {
            return Result.failure(
                IllegalStateException(
                    "Latest transcription review for passage $passageId has status ${latestExisting.approvalStatus}. Only APPROVED human reviews qualify."
                )
            )
        }

        val review = when {
            explicitReview != null -> explicitReview
            explicitReviewId != null && explicitReviewId > 0 -> {
                val found = rijalDao.getTranscriptionReviewById(explicitReviewId)
                    ?: return Result.failure(
                        IllegalArgumentException("Transcription review $explicitReviewId does not exist.")
                    )
                // If a newer review exists for the same passage and is not APPROVED, block use
                if (latestExisting != null && latestExisting.id != found.id &&
                    latestExisting.reviewDateEpochMs >= found.reviewDateEpochMs &&
                    latestExisting.approvalStatus != TranscriptionApprovalStatus.APPROVED.name
                ) {
                    return Result.failure(
                        IllegalStateException(
                            "Passage $passageId has a newer non-APPROVED transcription review (${latestExisting.approvalStatus})."
                        )
                    )
                }
                found
            }
            else -> latestExisting
                ?: return Result.failure(
                    IllegalStateException(
                        "No human transcription verification review exists for source passage $passageId. Unverified OCR is prohibited."
                    )
                )
        }

        if (review.sourcePassageId != passageId) {
            return Result.failure(
                IllegalArgumentException(
                    "Transcription review targets passage ${review.sourcePassageId}, not $passageId."
                )
            )
        }
        if (review.approvalStatus != TranscriptionApprovalStatus.APPROVED.name) {
            return Result.failure(
                IllegalStateException(
                    "Transcription review approvalStatus is ${review.approvalStatus}. Only APPROVED human transcription reviews are accepted."
                )
            )
        }
        if (review.reviewer.isBlank()) {
            return Result.failure(IllegalArgumentException("Transcription review must name a human reviewer."))
        }
        if (review.verificationMethod.isBlank() || isAutomatedOcrOnlyMethod(review.verificationMethod)) {
            return Result.failure(
                IllegalStateException(
                    "Transcription verificationMethod '${review.verificationMethod}' does not document human verification against the source."
                )
            )
        }
        if (review.transcribedText.isBlank() && review.correctedText.isNullOrBlank()) {
            return Result.failure(IllegalArgumentException("Transcription review must contain verified text."))
        }
        if (!TranscriptionHashUtil.isValidSha256Hex(review.reviewedTextSha256)) {
            return Result.failure(
                IllegalStateException(
                    "Transcription review for passage $passageId lacks a valid 64-character hex SHA-256 reviewedTextSha256 content hash."
                )
            )
        }
        if (!TranscriptionHashUtil.matches(passage.transcribedTextArabic, review.reviewedTextSha256)) {
            return Result.failure(
                IllegalStateException(
                    "Transcription review hash mismatch for passage $passageId: passage text does not match the human-reviewed SHA-256 digest. Renewed human verification is required."
                )
            )
        }
        val expectedReviewText = review.correctedText?.takeIf { it.isNotBlank() } ?: review.transcribedText
        if (!TranscriptionHashUtil.matches(expectedReviewText, review.reviewedTextSha256)) {
            return Result.failure(
                IllegalStateException(
                    "Transcription review hash mismatch for passage $passageId: recorded review text does not match its reviewedTextSha256 digest."
                )
            )
        }

        return Result.success(passage to review)
    }

    private suspend fun validateVerifiedIdentity(
        rawiId: Long,
        explicitReview: RijalIdentityReview?,
        explicitReviewId: Long?
    ): Result<RijalIdentityReview> {
        val existingReviews = rijalDao.getIdentityReviewsForRawi(rawiId)
        val latestExisting = existingReviews.firstOrNull()

        val review = when {
            explicitReview != null -> explicitReview
            explicitReviewId != null && explicitReviewId > 0 -> {
                val found = rijalDao.getIdentityReviewById(explicitReviewId)
                    ?: return Result.failure(
                        IllegalArgumentException("Identity review $explicitReviewId does not exist.")
                    )
                if (latestExisting != null && latestExisting.id != found.id &&
                    latestExisting.reviewDateEpochMs >= found.reviewDateEpochMs &&
                    latestExisting.reviewOutcome != IdentityReviewOutcome.VERIFIED.name
                ) {
                    return Result.failure(
                        IllegalStateException(
                            "Narrator $rawiId has a newer non-VERIFIED identity review (${latestExisting.reviewOutcome})."
                        )
                    )
                }
                found
            }
            else -> latestExisting
                ?: return Result.failure(
                    IllegalStateException(
                        "No identity review exists for rawiId $rawiId. Explicit VERIFIED identity review is mandatory."
                    )
                )
        }

        if (review.rawiId != rawiId) {
            return Result.failure(
                IllegalArgumentException("Identity review rawiId ${review.rawiId} does not match expected rawiId $rawiId.")
            )
        }
        if (review.reviewOutcome != IdentityReviewOutcome.VERIFIED.name) {
            return Result.failure(
                IllegalStateException(
                    "Identity review outcome is ${review.reviewOutcome}. Only VERIFIED identity matches may attach authoritative records."
                )
            )
        }
        if (review.reviewer.isBlank()) {
            return Result.failure(IllegalArgumentException("Identity review must name a human reviewer."))
        }
        return Result.success(review)
    }

    private fun isAutomatedOcrOnlyMethod(method: String): Boolean {
        val normalized = method.trim().lowercase()
        val hasHumanIndicator = normalized.contains("human") ||
            normalized.contains("manual") ||
            normalized.contains("visual") ||
            normalized.contains("character-level") ||
            normalized.contains("proofread")
        if (hasHumanIndicator) return false
        return normalized.contains("ocr") ||
            normalized.contains("auto") ||
            normalized.contains("confidence") ||
            normalized.contains("machine") ||
            normalized.contains("unverified")
    }
}
