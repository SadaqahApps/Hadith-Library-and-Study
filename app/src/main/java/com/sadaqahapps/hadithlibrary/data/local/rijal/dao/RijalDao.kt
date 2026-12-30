package com.sadaqahapps.hadithlibrary.data.local.rijal.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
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

    @Query("SELECT * FROM rijal_rights WHERE sourceId = :sourceId LIMIT 1")
    suspend fun getRightsBySourceId(sourceId: Long): RijalRights?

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

    @Query("SELECT * FROM rijal_biographies WHERE rawiId = :rawiId AND verificationStatus = 'VERIFIED' ORDER BY id ASC")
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

    @Query("SELECT * FROM rijal_evaluations WHERE rawiId = :rawiId AND verificationStatus = 'VERIFIED' ORDER BY id ASC")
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

    @Query(
        """
        SELECT * FROM rijal_relationships
        WHERE firstRawiId = :rawiId AND relationshipType = 'TEACHER' AND verificationStatus = 'VERIFIED'
        ORDER BY id ASC
        """
    )
    suspend fun getVerifiedTeachersForRawi(rawiId: Long): List<RijalRelationship>

    @Query(
        """
        SELECT * FROM rijal_relationships
        WHERE secondRawiId = :rawiId AND relationshipType = 'TEACHER' AND verificationStatus = 'VERIFIED'
        ORDER BY id ASC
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

    @Query("SELECT * FROM rijal_identity_reviews WHERE rawiId = :rawiId ORDER BY reviewDateEpochMs DESC")
    suspend fun getIdentityReviewsForRawi(rawiId: Long): List<RijalIdentityReview>

    @Query(
        """
        SELECT * FROM rijal_identity_reviews
        WHERE rawiId = :rawiId AND reviewOutcome = 'VERIFIED'
        ORDER BY reviewDateEpochMs DESC LIMIT 1
        """
    )
    suspend fun getLatestVerifiedReview(rawiId: Long): RijalIdentityReview?

    // --- RijalTranscriptionReview ---
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTranscriptionReview(review: RijalTranscriptionReview): Long

    @Query("SELECT * FROM rijal_transcription_reviews WHERE sourcePassageId = :sourcePassageId ORDER BY reviewDateEpochMs DESC")
    suspend fun getReviewsForPassage(sourcePassageId: Long): List<RijalTranscriptionReview>
}
