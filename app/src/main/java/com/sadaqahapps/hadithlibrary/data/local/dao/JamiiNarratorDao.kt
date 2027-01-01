package com.sadaqahapps.hadithlibrary.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiBiographyEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiCriticEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiImportBatchEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiJarhTadilEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiNarratorAltNameEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiNarratorAttributeEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiNarratorEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiRelationEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiSourceBookEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiTransmissionEvidenceEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiVitalReportEntity
import com.sadaqahapps.hadithlibrary.data.local.model.JamiiNarratorFullRecord
import kotlinx.coroutines.flow.Flow

@Dao
interface JamiiNarratorDao {

    // -------------------------------------------------------------------------
    // Safe incremental narrator inserts & updates (never cascade-deletes children)
    // -------------------------------------------------------------------------

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertNarratorIgnore(narrator: JamiiNarratorEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertNarratorsIgnore(narrators: List<JamiiNarratorEntity>): List<Long>

    @Update
    suspend fun updateNarrator(narrator: JamiiNarratorEntity)

    /**
     * Legacy single-insert convenience that preserves existing child rows instead of
     * issuing a destructive SQLite REPLACE (which would trigger ON DELETE CASCADE).
     */
    @Transaction
    suspend fun insertNarrator(narrator: JamiiNarratorEntity): Long =
        upsertNarratorPreservingChildren(narrator)

    @Transaction
    suspend fun upsertNarratorPreservingChildren(narrator: JamiiNarratorEntity): Long {
        val insertedId = insertNarratorIgnore(narrator)
        if (insertedId != -1L) return insertedId

        val existing = getNarratorByRawiId(narrator.jamiiRawiId)
            ?: return insertNarratorIgnore(narrator)

        val merged = existing.copy(
            fullNameArabic = narrator.fullNameArabic,
            arabicNameNormalized = narrator.arabicNameNormalized,
            nameEnglish = narrator.nameEnglish ?: existing.nameEnglish,
            alternativeNamesJson = narrator.alternativeNamesJson ?: existing.alternativeNamesJson,
            kunyah = narrator.kunyah ?: existing.kunyah,
            lineage = narrator.lineage ?: existing.lineage,
            generationTabaqa = narrator.generationTabaqa ?: existing.generationTabaqa,
            primaryLocation = narrator.primaryLocation ?: existing.primaryLocation,
            classificationStatus = narrator.classificationStatus ?: existing.classificationStatus,
            isStub = existing.isStub && narrator.isStub,
            sourceDatasetId = narrator.sourceDatasetId ?: existing.sourceDatasetId,
            recordChecksumSha256 = narrator.recordChecksumSha256 ?: existing.recordChecksumSha256,
            importBatchId = narrator.importBatchId ?: existing.importBatchId,
            updatedAtEpochMs = narrator.updatedAtEpochMs ?: existing.updatedAtEpochMs
        )
        if (merged != existing) {
            updateNarrator(merged)
        }
        return existing.id
    }

    // -------------------------------------------------------------------------
    // Import batches (incremental import tracking & resume)
    // -------------------------------------------------------------------------

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertImportBatch(batch: JamiiImportBatchEntity): Long

    @Update
    suspend fun updateImportBatch(batch: JamiiImportBatchEntity)

    @Query("SELECT * FROM jamii_import_batches WHERE id = :batchId LIMIT 1")
    suspend fun getImportBatchById(batchId: Long): JamiiImportBatchEntity?

    @Query("SELECT * FROM jamii_import_batches WHERE datasetIdentifier = :datasetIdentifier ORDER BY startedAtEpochMs DESC LIMIT 1")
    suspend fun getLatestImportBatch(datasetIdentifier: String): JamiiImportBatchEntity?

    @Query("SELECT * FROM jamii_import_batches ORDER BY startedAtEpochMs DESC")
    fun observeImportBatches(): Flow<List<JamiiImportBatchEntity>>

    // -------------------------------------------------------------------------
    // Source books (normalized bibliography & provenance)
    // -------------------------------------------------------------------------

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSourceBookIgnore(source: JamiiSourceBookEntity): Long

    @Query("SELECT * FROM jamii_sources WHERE sourceKeyHash = :sourceKeyHash LIMIT 1")
    suspend fun getSourceBookByKeyHash(sourceKeyHash: String): JamiiSourceBookEntity?

    @Query("SELECT * FROM jamii_sources WHERE jamiiSourceId = :jamiiSourceId LIMIT 1")
    suspend fun getSourceBookByExternalId(jamiiSourceId: String): JamiiSourceBookEntity?

    @Query("SELECT * FROM jamii_sources ORDER BY titleArabicNormalized ASC")
    fun observeAllSourceBooks(): Flow<List<JamiiSourceBookEntity>>

    @Transaction
    suspend fun getOrInsertSourceBook(source: JamiiSourceBookEntity): Long {
        val insertedId = insertSourceBookIgnore(source)
        if (insertedId != -1L) return insertedId
        val byKey = getSourceBookByKeyHash(source.sourceKeyHash)
        if (byKey != null) return byKey.id
        if (!source.jamiiSourceId.isNullOrBlank()) {
            val byExt = getSourceBookByExternalId(source.jamiiSourceId)
            if (byExt != null) return byExt.id
        }
        return -1L
    }

    // -------------------------------------------------------------------------
    // Critics (normalized Jarḥ wa-Taʿdīl scholars)
    // -------------------------------------------------------------------------

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCriticIgnore(critic: JamiiCriticEntity): Long

    @Query("SELECT * FROM jamii_critics WHERE criticKeyHash = :criticKeyHash LIMIT 1")
    suspend fun getCriticByKeyHash(criticKeyHash: String): JamiiCriticEntity?

    @Query("SELECT * FROM jamii_critics WHERE jamiiCriticId = :jamiiCriticId LIMIT 1")
    suspend fun getCriticByExternalId(jamiiCriticId: String): JamiiCriticEntity?

    @Query("SELECT * FROM jamii_critics ORDER BY nameArabicNormalized ASC")
    fun observeAllCritics(): Flow<List<JamiiCriticEntity>>

    @Transaction
    suspend fun getOrInsertCritic(critic: JamiiCriticEntity): Long {
        val insertedId = insertCriticIgnore(critic)
        if (insertedId != -1L) return insertedId
        val byKey = getCriticByKeyHash(critic.criticKeyHash)
        if (byKey != null) return byKey.id
        if (!critic.jamiiCriticId.isNullOrBlank()) {
            val byExt = getCriticByExternalId(critic.jamiiCriticId)
            if (byExt != null) return byExt.id
        }
        return -1L
    }

    // -------------------------------------------------------------------------
    // Child records: duplicate-safe inserts (IGNORE preserves contradictory reports)
    // -------------------------------------------------------------------------

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertBiographies(biographies: List<JamiiBiographyEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertVitalReports(reports: List<JamiiVitalReportEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertJarhTadil(evaluations: List<JamiiJarhTadilEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRelations(relations: List<JamiiRelationEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTransmissionEvidence(evidence: List<JamiiTransmissionEvidenceEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAlternativeNames(altNames: List<JamiiNarratorAltNameEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAttributes(attributes: List<JamiiNarratorAttributeEntity>): List<Long>

    // -------------------------------------------------------------------------
    // Queries (suspend + reactive Flow + paginated offline access)
    // -------------------------------------------------------------------------

    @Query("SELECT * FROM jamii_narrators WHERE jamiiRawiId = :jamiiRawiId LIMIT 1")
    suspend fun getNarratorByRawiId(jamiiRawiId: String): JamiiNarratorEntity?

    @Query("SELECT * FROM jamii_narrators WHERE id = :internalId LIMIT 1")
    suspend fun getNarratorById(internalId: Long): JamiiNarratorEntity?

    @Transaction
    @Query("SELECT * FROM jamii_narrators WHERE jamiiRawiId = :jamiiRawiId LIMIT 1")
    suspend fun getFullNarratorRecord(jamiiRawiId: String): JamiiNarratorFullRecord?

    @Transaction
    @Query("SELECT * FROM jamii_narrators WHERE jamiiRawiId = :jamiiRawiId LIMIT 1")
    fun observeFullNarratorRecord(jamiiRawiId: String): Flow<JamiiNarratorFullRecord?>

    @Query("SELECT * FROM jamii_biographies WHERE narratorInternalId = :narratorId ORDER BY id ASC")
    suspend fun getBiographiesForNarrator(narratorId: Long): List<JamiiBiographyEntity>

    @Query("SELECT * FROM jamii_biographies WHERE narratorInternalId = :narratorId ORDER BY id ASC")
    fun observeBiographiesForNarrator(narratorId: Long): Flow<List<JamiiBiographyEntity>>

    @Query("SELECT * FROM jamii_vital_reports WHERE narratorInternalId = :narratorId ORDER BY reportType ASC, id ASC")
    suspend fun getVitalReportsForNarrator(narratorId: Long): List<JamiiVitalReportEntity>

    @Query("SELECT * FROM jamii_vital_reports WHERE narratorInternalId = :narratorId ORDER BY reportType ASC, id ASC")
    fun observeVitalReportsForNarrator(narratorId: Long): Flow<List<JamiiVitalReportEntity>>

    @Query("SELECT * FROM jamii_jarh_tadil WHERE narratorInternalId = :narratorId ORDER BY id ASC")
    suspend fun getJarhTadilForNarrator(narratorId: Long): List<JamiiJarhTadilEntity>

    @Query("SELECT * FROM jamii_jarh_tadil WHERE narratorInternalId = :narratorId ORDER BY id ASC")
    fun observeJarhTadilForNarrator(narratorId: Long): Flow<List<JamiiJarhTadilEntity>>

    @Query("SELECT * FROM jamii_jarh_tadil WHERE criticId = :criticId ORDER BY id ASC LIMIT :limit OFFSET :offset")
    suspend fun getJarhTadilByCritic(criticId: Long, limit: Int = 100, offset: Int = 0): List<JamiiJarhTadilEntity>

    @Query("SELECT * FROM jamii_teacher_student_relations WHERE narratorInternalId = :narratorId ORDER BY relationType ASC, id ASC")
    suspend fun getRelationsForNarrator(narratorId: Long): List<JamiiRelationEntity>

    @Query("SELECT * FROM jamii_teacher_student_relations WHERE narratorInternalId = :narratorId AND relationType = :relationType ORDER BY id ASC")
    fun observeRelationsByType(narratorId: Long, relationType: String): Flow<List<JamiiRelationEntity>>

    @Query("SELECT * FROM jamii_transmission_evidence WHERE narratorInternalId = :narratorId ORDER BY id ASC")
    suspend fun getTransmissionEvidenceForNarrator(narratorId: Long): List<JamiiTransmissionEvidenceEntity>

    @Query("SELECT * FROM jamii_transmission_evidence WHERE narratorInternalId = :narratorId ORDER BY id ASC")
    fun observeTransmissionEvidenceForNarrator(narratorId: Long): Flow<List<JamiiTransmissionEvidenceEntity>>

    @Query("SELECT * FROM jamii_narrator_alt_names WHERE narratorInternalId = :narratorId ORDER BY nameFormType ASC, id ASC")
    suspend fun getAlternativeNamesForNarrator(narratorId: Long): List<JamiiNarratorAltNameEntity>

    @Query("SELECT * FROM jamii_narrator_attributes WHERE narratorInternalId = :narratorId ORDER BY attributeType ASC, id ASC")
    suspend fun getAttributesForNarrator(narratorId: Long): List<JamiiNarratorAttributeEntity>

    @Query("SELECT * FROM jamii_narrator_attributes WHERE narratorInternalId = :narratorId AND attributeType = :attributeType ORDER BY id ASC")
    fun observeAttributesByType(narratorId: Long, attributeType: String): Flow<List<JamiiNarratorAttributeEntity>>

    @Query("SELECT COUNT(*) FROM jamii_narrators")
    suspend fun getNarratorCount(): Int

    @Query("SELECT COUNT(*) FROM jamii_narrators")
    fun observeNarratorCount(): Flow<Int>

    @Query("SELECT * FROM jamii_narrators ORDER BY id ASC LIMIT :limit OFFSET :offset")
    suspend fun getNarratorsPage(limit: Int, offset: Int): List<JamiiNarratorEntity>

    @Query(
        """
        SELECT DISTINCT n.* FROM jamii_narrators n
        LEFT JOIN jamii_narrator_alt_names a ON a.narratorInternalId = n.id
        WHERE n.jamiiRawiId = :query
           OR n.arabicNameNormalized LIKE '%' || :query || '%'
           OR n.fullNameArabic LIKE '%' || :query || '%'
           OR n.nameEnglish LIKE '%' || :query || '%'
           OR n.kunyah LIKE '%' || :query || '%'
           OR a.nameArabicNormalized LIKE '%' || :query || '%'
           OR a.nameEnglish LIKE '%' || :query || '%'
        ORDER BY n.id ASC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun searchNarrators(
        query: String,
        limit: Int = 100,
        offset: Int = 0
    ): List<JamiiNarratorEntity>

    @Query(
        """
        SELECT DISTINCT n.* FROM jamii_narrators n
        LEFT JOIN jamii_narrator_alt_names a ON a.narratorInternalId = n.id
        WHERE n.jamiiRawiId = :query
           OR n.arabicNameNormalized LIKE '%' || :query || '%'
           OR n.nameEnglish LIKE '%' || :query || '%'
           OR a.nameArabicNormalized LIKE '%' || :query || '%'
           OR a.nameEnglish LIKE '%' || :query || '%'
        ORDER BY n.id ASC
        LIMIT :limit
        """
    )
    fun observeSearchNarrators(query: String, limit: Int = 100): Flow<List<JamiiNarratorEntity>>
}
