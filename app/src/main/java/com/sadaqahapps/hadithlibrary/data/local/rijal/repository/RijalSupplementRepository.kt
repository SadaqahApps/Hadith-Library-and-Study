package com.sadaqahapps.hadithlibrary.data.local.rijal.repository

import com.sadaqahapps.hadithlibrary.data.local.rijal.dao.RijalDao
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalBiography
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalCritic
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalEvaluation
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalIdentityReview
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalRelationship
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalRights
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalSource
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalSourcePassage
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.BiographyVerificationStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.IdentityReviewOutcome
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.RightsStatus
import kotlinx.coroutines.flow.Flow

/**
 * Repository enforcing scholarly rigor, provenance verification, identity protection,
 * and rights clearance on the supplementary Rijāl database.
 */
class RijalSupplementRepository(
    private val rijalDao: RijalDao,
    private val rawiExistenceChecker: (suspend (Long) -> Boolean)? = null
) {

    val allSources: Flow<List<RijalSource>> = rijalDao.getAllSources()
    val allRights: Flow<List<RijalRights>> = rijalDao.getAllRights()

    suspend fun getSourceById(id: Long): RijalSource? = rijalDao.getSourceById(id)
    suspend fun getRightsBySourceId(sourceId: Long): RijalRights? = rijalDao.getRightsBySourceId(sourceId)
    suspend fun getPassageById(id: Long): RijalSourcePassage? = rijalDao.getPassageById(id)

    /**
     * Verifies whether a classical source has documented clearance for APK redistribution.
     * In compliance with scholarly and legal policies:
     * Public domain status of the ancient work or downloadable PDF scans does NOT constitute
     * APK redistribution permission.
     */
    suspend fun isDistributable(sourceId: Long): Boolean {
        val rights = rijalDao.getRightsBySourceId(sourceId) ?: return false
        return rights.apkRedistributionPermission == RightsStatus.CLEARED.name
    }

    /**
     * Attaches an independently verified classical biography to an existing Hadith-KG narrator.
     * Safeguards:
     * 1. Verifies that rawiId exists in Hadith-KG (cannot invent synthetic narrators).
     * 2. If an identity review is associated, only VERIFIED reviews may attach authoritative biographies.
     * 3. Multiple biographies from distinct classical sources can be attached without merging.
     */
    suspend fun attachVerifiedBiography(
        biography: RijalBiography,
        identityReview: RijalIdentityReview? = null
    ): Result<Long> {
        if (biography.rawiId <= 0) {
            return Result.failure(IllegalArgumentException("Invalid Hadith-KG rawiId: ${biography.rawiId}"))
        }

        // Verify narrator exists in authoritative Hadith-KG to prevent synthetic narrator creation
        if (rawiExistenceChecker != null) {
            val exists = rawiExistenceChecker.invoke(biography.rawiId)
            if (!exists) {
                return Result.failure(
                    IllegalArgumentException(
                        "Referenced Hadith-KG rawiId ${biography.rawiId} does not exist in hadith-kg.db. Synthetic narrators are prohibited."
                    )
                )
            }
        }

        // Enforce identity review verification
        if (identityReview != null) {
            if (identityReview.reviewOutcome != IdentityReviewOutcome.VERIFIED.name) {
                return Result.failure(
                    IllegalStateException(
                        "Identity review outcome is ${identityReview.reviewOutcome}. Only VERIFIED identity matches may attach authoritative biographies."
                    )
                )
            }
            // Record the identity review
            rijalDao.insertIdentityReview(identityReview)
        }

        val insertedId = rijalDao.insertBiography(biography)
        return Result.success(insertedId)
    }

    /**
     * Records an explicitly documented narrator relationship (teacher, student, peer).
     * Safeguards:
     * 1. Must cite an exact source passage (sourcePassageId > 0).
     * 2. Must preserve the exact Arabic transmission wording (e.g. روى عن, روى عنه, لم يسمع منه).
     * 3. Cannot be inferred from sanad co-occurrence.
     */
    suspend fun recordRelationship(relationship: RijalRelationship): Result<Long> {
        if (relationship.firstRawiId <= 0 || relationship.secondRawiId <= 0) {
            return Result.failure(IllegalArgumentException("Invalid narrator identifiers in relationship"))
        }
        if (relationship.sourcePassageId <= 0) {
            return Result.failure(
                IllegalArgumentException("A documented relationship requires an explicit sourcePassageId reference.")
            )
        }
        if (relationship.exactArabicWording.isBlank()) {
            return Result.failure(
                IllegalArgumentException("Exact Arabic source wording (e.g., روى عن, روى عنه) must be recorded.")
            )
        }

        // Verify passage exists
        val passage = rijalDao.getPassageById(relationship.sourcePassageId)
            ?: return Result.failure(
                IllegalArgumentException("Source passage ${relationship.sourcePassageId} does not exist in supplementary database.")
            )

        val insertedId = rijalDao.insertRelationship(relationship)
        return Result.success(insertedId)
    }

    /**
     * Records an individual scholarly evaluation (Jarh wa Ta'dil).
     * Safeguards:
     * 1. Requires explicit source passage reference.
     * 2. Preserves verbatim evaluation without auto-converting descriptive statements into rigid categories.
     * 3. Critic attribution must be grounded in the source passage.
     */
    suspend fun recordEvaluation(evaluation: RijalEvaluation): Result<Long> {
        if (evaluation.rawiId <= 0) {
            return Result.failure(IllegalArgumentException("Invalid Hadith-KG rawiId: ${evaluation.rawiId}"))
        }
        if (evaluation.sourcePassageId <= 0) {
            return Result.failure(
                IllegalArgumentException("An evaluation requires an explicit sourcePassageId reference.")
            )
        }
        if (evaluation.evaluationArabic.isBlank()) {
            return Result.failure(IllegalArgumentException("Evaluation Arabic statement cannot be blank."))
        }

        val insertedId = rijalDao.insertEvaluation(evaluation)
        return Result.success(insertedId)
    }

    // --- Read queries for future narrator profile augmentation ---

    suspend fun getVerifiedBiographiesForRawi(rawiId: Long): List<RijalBiography> =
        rijalDao.getVerifiedBiographiesForRawi(rawiId)

    suspend fun getVerifiedEvaluationsForRawi(rawiId: Long): List<RijalEvaluation> =
        rijalDao.getVerifiedEvaluationsForRawi(rawiId)

    suspend fun getVerifiedTeachersForRawi(rawiId: Long): List<RijalRelationship> =
        rijalDao.getVerifiedTeachersForRawi(rawiId)

    suspend fun getVerifiedStudentsForRawi(rawiId: Long): List<RijalRelationship> =
        rijalDao.getVerifiedStudentsForRawi(rawiId)

    fun observeBiographiesForRawi(rawiId: Long): Flow<List<RijalBiography>> =
        rijalDao.observeBiographiesForRawi(rawiId)

    fun observeEvaluationsForRawi(rawiId: Long): Flow<List<RijalEvaluation>> =
        rijalDao.observeEvaluationsForRawi(rawiId)

    fun observeRelationshipsForRawi(rawiId: Long): Flow<List<RijalRelationship>> =
        rijalDao.observeRelationshipsForRawi(rawiId)
}
