package com.sadaqahapps.hadithlibrary.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.sadaqahapps.hadithlibrary.data.local.entity.HadithGradeEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface HadithGradeDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertGradesIgnore(grades: List<HadithGradeEntity>): List<Long>

    @Query("SELECT * FROM hadith_grades WHERE hadithId = :hadithId ORDER BY sortOrder ASC, id ASC")
    suspend fun getGradesForHadith(hadithId: Long): List<HadithGradeEntity>

    @Query("SELECT * FROM hadith_grades WHERE hadithId = :hadithId ORDER BY sortOrder ASC, id ASC")
    fun observeGradesForHadith(hadithId: Long): Flow<List<HadithGradeEntity>>

    @Query("SELECT COUNT(*) FROM hadith_grades")
    suspend fun countAllGrades(): Int

    @Query(
        """
        SELECT g.* FROM hadith_grades g
        INNER JOIN hadiths h ON g.hadithId = h.id
        WHERE h.collectionId = :collectionId
        ORDER BY g.hadithId ASC, g.sortOrder ASC, g.id ASC
        """
    )
    suspend fun getGradesForCollectionSnapshot(collectionId: Long): List<HadithGradeEntity>

    @Query("DELETE FROM hadith_grades WHERE hadithId = :hadithId")
    suspend fun deleteGradesForHadith(hadithId: Long)

    @Transaction
    suspend fun replaceGradesForHadith(hadithId: Long, grades: List<HadithGradeEntity>) {
        // Deletes only child grade rows; never touches the parent hadiths row or its PK.
        deleteGradesForHadith(hadithId)
        if (grades.isNotEmpty()) {
            insertGradesIgnore(grades.map { it.copy(id = 0L, hadithId = hadithId) })
        }
    }
}
