package com.sadaqahapps.hadithlibrary.data.local.rijal.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalBiography
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalCritic
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalEvaluation
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalIdentityReview
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalRelationship
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalRights
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalSource
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalSourcePassage
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalTranscriptionReview
import kotlinx.coroutines.flow.Flow

@Dao
interface RijalDao {

    // --- RijalSource ---
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSource(source: RijalSource): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSources(sources: List<RijalSource>): List<Long>

    @Query("SELECT * FROM rijal_sources WHERE id = :id LIMIT 1")
    suspend fun getSourceById(id: Long): RijalSource?

    @Query("SELECT * FROM rijal_sources ORDER BY id ASC")
    fun getAllSources(): Flow<List<RijalSource>>

    @Query("SELECT * FROM rijal_sources WHERE workTitleArabic = :workTitle ORDER BY id ASC")
    suspend fun getSourcesByWorkTitle(workTitle: String): List<RijalSource>

    @Query("SELECT COUNT(*) FROM rijal_sources")
    suspend fun getSourceCount(): Int

    // --- RijalRights ---
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertRights(rights: RijalRights): Long

    @Query("SELECT * FROM rijal_rights WHERE sourceId = :sourceId ORDER BY id DESC LIMIT 1")
    suspend fun getRightsBySourceId(sourceId: Long): RijalRights?

    @Query("SELECT * FROM rijal_rights WHERE sourceId = :sourceId ORDER BY id ASC")
    suspend fun getAllRightsForSource(sourceId: Long): List<RijalRights>

    @Query("SELECT * FROM rijal_rights ORDER BY id ASC")
    fun getAllRights(): Flow<List<RijalRights>>

    // --- RijalSourcePassage ---
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPassage(passage: RijalSourcePassage): Long

    @Query("SELECT * FROM rijal_source_passages WHERE id = :id LIMIT 1")
    suspend fun getPassageById(id: Long): RijalSourcePassage?

    @Query("SELECT * FROM rijal_source_passages WHERE rawiId = :rawiId ORDER BY id ASC")
    suspend fun getPassagesByRawiId(rawiId: Long): List<RijalSourcePassage>

    @Query("SELECT * FROM rijal_source_passages WHERE sourceId = :sourceId ORDER BY id ASC")
    suspend fun getPassagesBySourceId(sourceId: Long): List<RijalSourcePassage>

    // --- RijalBiography ---
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertBiography(biography: RijalBiography): Long

    @Query("SELECT * FROM rijal_biographies WHERE rawiId = :rawiId ORDER BY id ASC")
    suspend fun getBiographiesForRawi(rawiId: Long): List<RijalBiography>

    /**
     * Authoritative query enforcing source passage provenance, human transcription verification,
     * identity review verification, and fail-closed CLEARED redistribution rights in SQLite.
     */
    @Query(
        """
        SELECT DISTINCT b.* FROM rijal_biographies b
        INNER JOIN rijal_source_passages p ON p.id = b.sourcePassageId
        INNER JOIN rijal_sources s ON s.id = p.sourceId
        INNER JOIN rijal_rights r ON r.sourceId = s.id
        INNER JOIN rijal_identity_reviews ir ON ir.id = b.identityReviewId
        INNER JOIN rijal_transcription_reviews tr ON tr.id = b.transcriptionReviewId
        WHERE b.rawiId = :rawiId
          AND b.sourcePassageId IS NOT NULL
          AND b.verificationStatus = 'VERIFIED'
          AND p.humanVerificationStatus = 'VERIFIED'
          AND r.apkRedistributionPermission = 'CLEARED'
          AND NOT EXISTS (
              SELECT 1 FROM rijal_rights r2
              WHERE r2.sourceId = s.id AND r2.apkRedistributionPermission != 'CLEARED'
          )
          AND ir.rawiId = b.rawiId
          AND ir.reviewOutcome = 'VERIFIED'
          AND tr.sourcePassageId = p.id
          AND tr.approvalStatus = 'APPROVED'
          AND tr.reviewedTextSha256 IS NOT NULL
          AND LENGTH(tr.reviewedTextSha256) = 64
          AND tr.reviewedTextSha256 NOT GLOB '*[^0-9a-fA-F]*'
        ORDER BY b.id ASC
        """
    )
    suspend fun getVerifiedBiographiesForRawi(rawiId: Long): List<RijalBiography>

    @Query("SELECT * FROM rijal_biographies WHERE rawiId = :rawiId ORDER BY id ASC")
    fun observeBiographiesForRawi(rawiId: Long): Flow<List<RijalBiography>>

    // --- RijalCritic ---
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCritic(critic: RijalCritic): Long

    @Query("SELECT * FROM rijal_critics WHERE id = :id LIMIT 1")
    suspend fun getCriticById(id: Long): RijalCritic?

    @Query("SELECT * FROM rijal_critics ORDER BY id ASC")
    suspend fun getAllCritics(): List<RijalCritic>

    // --- RijalEvaluation ---
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertEvaluation(evaluation: RijalEvaluation): Long

    @Query("SELECT * FROM rijal_evaluations WHERE rawiId = :rawiId ORDER BY id ASC")
    suspend fun getEvaluationsForRawi(rawiId: Long): List<RijalEvaluation>

    /**
     * Authoritative query enforcing verified critic attribution, source passage provenance,
     * human transcription verification, identity review verification, and CLEARED rights.
     */
    @Query(
        """
        SELECT DISTINCT e.* FROM rijal_evaluations e
        INNER JOIN rijal_critics c ON c.id = e.criticId
        INNER JOIN rijal_source_passages p ON p.id = e.sourcePassageId
        INNER JOIN rijal_sources s ON s.id = p.sourceId
        INNER JOIN rijal_rights r ON r.sourceId = s.id
        INNER JOIN rijal_identity_reviews ir ON ir.id = e.identityReviewId
        INNER JOIN rijal_transcription_reviews tr ON tr.id = e.transcriptionReviewId
        WHERE e.rawiId = :rawiId
          AND e.criticId IS NOT NULL
          AND c.identityVerificationStatus = 'VERIFIED'
          AND e.verificationStatus = 'VERIFIED'
          AND p.humanVerificationStatus = 'VERIFIED'
          AND r.apkRedistributionPermission = 'CLEARED'
          AND NOT EXISTS (
              SELECT 1 FROM rijal_rights r2
              WHERE r2.sourceId = s.id AND r2.apkRedistributionPermission != 'CLEARED'
          )
          AND ir.rawiId = e.rawiId
          AND ir.reviewOutcome = 'VERIFIED'
          AND tr.sourcePassageId = p.id
          AND tr.approvalStatus = 'APPROVED'
          AND tr.reviewedTextSha256 IS NOT NULL
          AND LENGTH(tr.reviewedTextSha256) = 64
          AND tr.reviewedTextSha256 NOT GLOB '*[^0-9a-fA-F]*'
        ORDER BY e.id ASC
        """
    )
    suspend fun getVerifiedEvaluationsForRawi(rawiId: Long): List<RijalEvaluation>

    @Query("SELECT * FROM rijal_evaluations WHERE rawiId = :rawiId ORDER BY id ASC")
    fun observeEvaluationsForRawi(rawiId: Long): Flow<List<RijalEvaluation>>

    // --- RijalRelationship ---
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertRelationship(relationship: RijalRelationship): Long

    @Query(
        """
        SELECT * FROM rijal_relationships
        WHERE firstRawiId = :rawiId OR secondRawiId = :rawiId
        ORDER BY id ASC
        """
    )
    suspend fun getRelationshipsForRawi(rawiId: Long): List<RijalRelationship>

    /**
     * Authoritative query enforcing verified identities for BOTH narrators, explicit Arabic
     * transmission wording, verified source passage/transcription, and CLEARED rights.
     */
    @Query(
        """
        SELECT DISTINCT rel.* FROM rijal_relationships rel
        INNER JOIN rijal_source_passages p ON p.id = rel.sourcePassageId
        INNER JOIN rijal_sources s ON s.id = p.sourceId
        INNER JOIN rijal_rights r ON r.sourceId = s.id
        INNER JOIN rijal_identity_reviews ir1 ON ir1.id = rel.firstIdentityReviewId
        INNER JOIN rijal_identity_reviews ir2 ON ir2.id = rel.secondIdentityReviewId
        INNER JOIN rijal_transcription_reviews tr ON tr.id = rel.transcriptionReviewId
        WHERE rel.firstRawiId = :rawiId
          AND rel.relationshipType = 'TEACHER'
          AND rel.verificationStatus = 'VERIFIED'
          AND LENGTH(TRIM(rel.exactArabicWording)) > 0
          AND p.humanVerificationStatus = 'VERIFIED'
          AND r.apkRedistributionPermission = 'CLEARED'
          AND NOT EXISTS (
              SELECT 1 FROM rijal_rights r2
              WHERE r2.sourceId = s.id AND r2.apkRedistributionPermission != 'CLEARED'
          )
          AND ir1.rawiId = rel.firstRawiId
          AND ir1.reviewOutcome = 'VERIFIED'
          AND ir2.rawiId = rel.secondRawiId
          AND ir2.reviewOutcome = 'VERIFIED'
          AND tr.sourcePassageId = p.id
          AND tr.approvalStatus = 'APPROVED'
          AND tr.reviewedTextSha256 IS NOT NULL
          AND LENGTH(tr.reviewedTextSha256) = 64
          AND tr.reviewedTextSha256 NOT GLOB '*[^0-9a-fA-F]*'
        ORDER BY rel.id ASC
        """
    )
    suspend fun getVerifiedTeachersForRawi(rawiId: Long): List<RijalRelationship>

    @Query(
        """
        SELECT DISTINCT rel.* FROM rijal_relationships rel
        INNER JOIN rijal_source_passages p ON p.id = rel.sourcePassageId
        INNER JOIN rijal_sources s ON s.id = p.sourceId
        INNER JOIN rijal_rights r ON r.sourceId = s.id
        INNER JOIN rijal_identity_reviews ir1 ON ir1.id = rel.firstIdentityReviewId
        INNER JOIN rijal_identity_reviews ir2 ON ir2.id = rel.secondIdentityReviewId
        INNER JOIN rijal_transcription_reviews tr ON tr.id = rel.transcriptionReviewId
        WHERE rel.secondRawiId = :rawiId
          AND rel.relationshipType = 'TEACHER'
          AND rel.verificationStatus = 'VERIFIED'
          AND LENGTH(TRIM(rel.exactArabicWording)) > 0
          AND p.humanVerificationStatus = 'VERIFIED'
          AND r.apkRedistributionPermission = 'CLEARED'
          AND NOT EXISTS (
              SELECT 1 FROM rijal_rights r2
              WHERE r2.sourceId = s.id AND r2.apkRedistributionPermission != 'CLEARED'
          )
          AND ir1.rawiId = rel.firstRawiId
          AND ir1.reviewOutcome = 'VERIFIED'
          AND ir2.rawiId = rel.secondRawiId
          AND ir2.reviewOutcome = 'VERIFIED'
          AND tr.sourcePassageId = p.id
          AND tr.approvalStatus = 'APPROVED'
          AND tr.reviewedTextSha256 IS NOT NULL
          AND LENGTH(tr.reviewedTextSha256) = 64
          AND tr.reviewedTextSha256 NOT GLOB '*[^0-9a-fA-F]*'
        ORDER BY rel.id ASC
        """
    )
    suspend fun getVerifiedStudentsForRawi(rawiId: Long): List<RijalRelationship>

    @Query(
        """
        SELECT * FROM rijal_relationships
        WHERE firstRawiId = :rawiId OR secondRawiId = :rawiId
        ORDER BY id ASC
        """
    )
    fun observeRelationshipsForRawi(rawiId: Long): Flow<List<RijalRelationship>>

    // --- RijalIdentityReview ---
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertIdentityReview(review: RijalIdentityReview): Long

    @Query("SELECT * FROM rijal_identity_reviews WHERE id = :id LIMIT 1")
    suspend fun getIdentityReviewById(id: Long): RijalIdentityReview?

    @Query("SELECT * FROM rijal_identity_reviews WHERE rawiId = :rawiId ORDER BY reviewDateEpochMs DESC, id DESC")
    suspend fun getIdentityReviewsForRawi(rawiId: Long): List<RijalIdentityReview>

    @Query(
        """
        SELECT * FROM rijal_identity_reviews
        WHERE rawiId = :rawiId AND reviewOutcome = 'VERIFIED'
        ORDER BY reviewDateEpochMs DESC, id DESC LIMIT 1
        """
    )
    suspend fun getLatestVerifiedReview(rawiId: Long): RijalIdentityReview?

    // --- Stage 9 Source-Backed Research Read Queries ---
    @Query("SELECT * FROM rijal_source_passages ORDER BY id ASC")
    suspend fun getAllPassages(): List<RijalSourcePassage>

    @Query("SELECT * FROM rijal_biographies ORDER BY id ASC")
    suspend fun getAllBiographies(): List<RijalBiography>

    @Query("SELECT * FROM rijal_evaluations ORDER BY id ASC")
    suspend fun getAllEvaluations(): List<RijalEvaluation>

    @Query("SELECT * FROM rijal_relationships ORDER BY id ASC")
    suspend fun getAllRelationships(): List<RijalRelationship>

    @Query("SELECT * FROM rijal_identity_reviews ORDER BY reviewDateEpochMs DESC, id DESC")
    suspend fun getAllIdentityReviews(): List<RijalIdentityReview>

    // --- RijalTranscriptionReview ---
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTranscriptionReview(review: RijalTranscriptionReview): Long

    @Query("SELECT * FROM rijal_transcription_reviews WHERE id = :id LIMIT 1")
    suspend fun getTranscriptionReviewById(id: Long): RijalTranscriptionReview?

    @Query("SELECT * FROM rijal_transcription_reviews WHERE sourcePassageId = :sourcePassageId ORDER BY reviewDateEpochMs DESC, id DESC")
    suspend fun getReviewsForPassage(sourcePassageId: Long): List<RijalTranscriptionReview>
}
