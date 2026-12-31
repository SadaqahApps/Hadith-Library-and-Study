package com.sadaqahapps.hadithlibrary.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.sadaqahapps.hadithlibrary.data.local.entity.AdvancedDatabaseEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.KgAqwalEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.KgHadithEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.KgRawiEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.KgRawiRelationEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.KgSanadEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.KgSanadRawiEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.KgScholarEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface HadithKgDao {

    @Query("SELECT * FROM kg_databases ORDER BY isInstalled DESC, id ASC")
    fun observeDatabases(): Flow<List<AdvancedDatabaseEntity>>

    @Query("SELECT * FROM kg_databases WHERE slug = :slug LIMIT 1")
    suspend fun getDatabaseBySlug(slug: String): AdvancedDatabaseEntity?

    @Query("SELECT * FROM kg_databases WHERE id = :id LIMIT 1")
    suspend fun getDatabaseById(id: Long): AdvancedDatabaseEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDatabase(database: AdvancedDatabaseEntity): Long

    @Query("DELETE FROM kg_databases WHERE id = :id")
    suspend fun deleteDatabaseById(id: Long)

    @Query("DELETE FROM kg_hadiths WHERE databaseId = :databaseId")
    suspend fun clearHadithsForDatabase(databaseId: Long)

    @Query("DELETE FROM kg_rawis WHERE databaseId = :databaseId")
    suspend fun clearRawisForDatabase(databaseId: Long)

    @Query("DELETE FROM kg_scholars WHERE databaseId = :databaseId")
    suspend fun clearScholarsForDatabase(databaseId: Long)

    @Query("DELETE FROM kg_aqwal WHERE databaseId = :databaseId")
    suspend fun clearAqwalForDatabase(databaseId: Long)

    @Query("DELETE FROM kg_rawi_relations WHERE databaseId = :databaseId")
    suspend fun clearRelationsForDatabase(databaseId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRawis(rawis: List<KgRawiEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScholars(scholars: List<KgScholarEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHadiths(hadiths: List<KgHadithEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSanads(sanads: List<KgSanadEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSanadRawis(links: List<KgSanadRawiEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAqwal(items: List<KgAqwalEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRelations(relations: List<KgRawiRelationEntity>)

    @Query(
        """
        SELECT * FROM kg_hadiths
        WHERE (:databaseId IS NULL OR databaseId = :databaseId)
          AND (
            :rawQuery = ''
            OR matnArabic LIKE '%' || :rawQuery || '%'
            OR arabicTextNormalized LIKE '%' || :normalizedQuery || '%'
            OR COALESCE(matnEnglish, '') LIKE '%' || :rawQuery || '%'
            OR COALESCE(collectionNameEnglish, '') LIKE '%' || :rawQuery || '%'
            OR COALESCE(collectionNameArabic, '') LIKE '%' || :rawQuery || '%'
            OR COALESCE(hadithNumber, '') LIKE '%' || :rawQuery || '%'
            OR COALESCE(inBookReference, '') LIKE '%' || :rawQuery || '%'
            OR COALESCE(uscMsaReference, '') LIKE '%' || :rawQuery || '%'
            OR COALESCE(takhrijId, '') = :rawQuery
            OR COALESCE(meaningGroupId, '') = :rawQuery
            OR externalId LIKE '%' || :rawQuery || '%'
            OR EXISTS (
                SELECT 1 FROM kg_sanads s
                INNER JOIN kg_sanad_rawis sr ON sr.sanadId = s.id
                WHERE s.hadithId = kg_hadiths.id
                  AND (sr.displayNameArabic LIKE '%' || :rawQuery || '%' OR COALESCE(sr.displayNameEnglish, '') LIKE '%' || :rawQuery || '%')
            )
          )
        ORDER BY id ASC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun searchHadiths(
        databaseId: Long?,
        rawQuery: String,
        normalizedQuery: String,
        limit: Int = 50,
        offset: Int = 0
    ): List<KgHadithEntity>

    @Query("SELECT * FROM kg_hadiths WHERE databaseId = :databaseId AND externalId = :externalId LIMIT 1")
    suspend fun getHadithByExternalId(databaseId: Long, externalId: String): KgHadithEntity?

    @Query(
        """
        SELECT * FROM kg_hadiths
        WHERE databaseId = :databaseId
          AND meaningGroupId = :meaningGroupId
          AND externalId != :excludeExternalId
        ORDER BY id ASC
        LIMIT :limit
        """
    )
    suspend fun findHadithsByGroupId(
        databaseId: Long,
        meaningGroupId: String,
        excludeExternalId: String,
        limit: Int = 25
    ): List<KgHadithEntity>

    @Query(
        """
        SELECT * FROM kg_hadiths
        WHERE databaseId = :databaseId
          AND takhrijId = :takhrijId
          AND externalId != :excludeExternalId
        ORDER BY id ASC
        LIMIT :limit
        """
    )
    suspend fun findHadithsByTakhrijId(
        databaseId: Long,
        takhrijId: String,
        excludeExternalId: String,
        limit: Int = 25
    ): List<KgHadithEntity>

    @Query(
        """
        SELECT * FROM kg_hadiths
        WHERE (:databaseId IS NULL OR databaseId = :databaseId)
          AND (
            COALESCE(hadithNumber, '') = :hadithNumber
            OR externalId = :hadithNumber
            OR COALESCE(inBookReference, '') LIKE '%' || :hadithNumber || '%'
            OR COALESCE(uscMsaReference, '') LIKE '%' || :hadithNumber || '%'
          )
          AND (
            :collectionArabic = ''
            OR COALESCE(collectionNameArabic, '') LIKE '%' || :collectionArabic || '%'
            OR COALESCE(collectionNameEnglish, '') LIKE '%' || :collectionEnglish || '%'
            OR COALESCE(originalBookId, '') = :bookId
          )
        ORDER BY id ASC
        LIMIT :limit
        """
    )
    suspend fun findHadithsByCollectionAndNumber(
        databaseId: Long?,
        collectionArabic: String,
        collectionEnglish: String,
        bookId: String,
        hadithNumber: String,
        limit: Int = 50
    ): List<KgHadithEntity>

    @Query("SELECT * FROM kg_sanads WHERE hadithId = :hadithId ORDER BY id ASC")
    suspend fun getSanadsForHadith(hadithId: Long): List<KgSanadEntity>

    @Query("SELECT COUNT(*) FROM kg_sanads WHERE hadithId = :hadithId")
    suspend fun countSanadsForHadith(hadithId: Long): Int

    @Query("SELECT * FROM kg_sanad_rawis WHERE sanadId = :sanadId ORDER BY position ASC")
    suspend fun getSanadLinks(sanadId: Long): List<KgSanadRawiEntity>

    @Query("SELECT * FROM kg_rawis WHERE databaseId = :databaseId AND externalId = :externalId LIMIT 1")
    suspend fun getRawiByExternalId(databaseId: Long, externalId: String): KgRawiEntity?

    @Query("SELECT COUNT(*) FROM kg_aqwal WHERE databaseId = :databaseId AND rawiExternalId = :rawiExternalId")
    suspend fun countAqwalForRawi(databaseId: Long, rawiExternalId: String): Int

    @Query("SELECT * FROM kg_aqwal WHERE databaseId = :databaseId AND rawiExternalId = :rawiExternalId ORDER BY id ASC")
    suspend fun getAqwalForRawi(databaseId: Long, rawiExternalId: String): List<KgAqwalEntity>

    @Query("SELECT * FROM kg_rawi_relations WHERE databaseId = :databaseId AND rawiExternalId = :rawiExternalId ORDER BY id ASC")
    suspend fun getRelationsForRawi(databaseId: Long, rawiExternalId: String): List<KgRawiRelationEntity>

    @Query(
        """
        SELECT * FROM kg_rawis
        WHERE (:databaseId IS NULL OR databaseId = :databaseId)
          AND (
            :rawQuery = ''
            OR fullNameArabic LIKE '%' || :rawQuery || '%'
            OR arabicNameNormalized LIKE '%' || :normalizedQuery || '%'
            OR COALESCE(nameEnglish, '') LIKE '%' || :rawQuery || '%'
            OR COALESCE(alternativeNames, '') LIKE '%' || :rawQuery || '%'
            OR COALESCE(kunyah, '') LIKE '%' || :rawQuery || '%'
            OR COALESCE(lineage, '') LIKE '%' || :rawQuery || '%'
            OR externalId = :rawQuery
          )
        ORDER BY isStub ASC, id ASC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun searchRawis(
        databaseId: Long?,
        rawQuery: String,
        normalizedQuery: String,
        limit: Int = 50,
        offset: Int = 0
    ): List<KgRawiEntity>

    @Query("SELECT * FROM kg_hadiths WHERE id = :hadithId LIMIT 1")
    suspend fun getHadithById(hadithId: Long): KgHadithEntity?

    @Query("SELECT * FROM kg_sanads WHERE id = :sanadId LIMIT 1")
    suspend fun getSanadById(sanadId: Long): KgSanadEntity?

    @Query(
        """
        SELECT * FROM kg_sanads
        WHERE (:databaseId IS NULL OR databaseId = :databaseId)
          AND (
            :rawQuery = ''
            OR externalId = :rawQuery
            OR COALESCE(label, '') LIKE '%' || :rawQuery || '%'
            OR EXISTS (
                SELECT 1 FROM kg_sanad_rawis sr
                WHERE sr.sanadId = kg_sanads.id
                  AND (
                    sr.displayNameArabic LIKE '%' || :rawQuery || '%'
                    OR sr.displayNameArabic LIKE '%' || :normalizedQuery || '%'
                    OR COALESCE(sr.displayNameEnglish, '') LIKE '%' || :rawQuery || '%'
                  )
            )
            OR EXISTS (
                SELECT 1 FROM kg_hadiths h
                WHERE h.id = kg_sanads.hadithId
                  AND (
                    COALESCE(h.hadithNumber, '') LIKE '%' || :rawQuery || '%'
                    OR h.externalId = :rawQuery
                    OR COALESCE(h.collectionNameEnglish, '') LIKE '%' || :rawQuery || '%'
                    OR COALESCE(h.collectionNameArabic, '') LIKE '%' || :rawQuery || '%'
                    OR COALESCE(h.inBookReference, '') LIKE '%' || :rawQuery || '%'
                    OR COALESCE(h.uscMsaReference, '') LIKE '%' || :rawQuery || '%'
                    OR h.matnArabic LIKE '%' || :rawQuery || '%'
                    OR h.arabicTextNormalized LIKE '%' || :normalizedQuery || '%'
                    OR COALESCE(h.matnEnglish, '') LIKE '%' || :rawQuery || '%'
                  )
            )
          )
        ORDER BY id ASC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun searchSanads(
        databaseId: Long?,
        rawQuery: String,
        normalizedQuery: String = rawQuery,
        limit: Int = 50,
        offset: Int = 0
    ): List<KgSanadEntity>

    @Query(
        """
        SELECT * FROM kg_sanad_rawis
        WHERE databaseId = :databaseId AND rawiExternalId = :rawiExternalId
        ORDER BY id ASC
        LIMIT :limit
        """
    )
    suspend fun getSanadLinksForRawi(
        databaseId: Long,
        rawiExternalId: String,
        limit: Int = 60
    ): List<KgSanadRawiEntity>
}
