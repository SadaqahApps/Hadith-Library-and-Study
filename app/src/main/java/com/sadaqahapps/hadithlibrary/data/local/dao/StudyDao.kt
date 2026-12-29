package com.sadaqahapps.hadithlibrary.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.sadaqahapps.hadithlibrary.data.local.entity.BookmarkEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.FolderHadithCrossRef
import com.sadaqahapps.hadithlibrary.data.local.entity.MemorisationProgressEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.NoteEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.QuizAttemptEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.StudyFolderEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.UserPreferencesEntity
import com.sadaqahapps.hadithlibrary.data.local.model.FolderWithCounts
import com.sadaqahapps.hadithlibrary.data.local.model.HadithWithContext
import com.sadaqahapps.hadithlibrary.data.local.model.NoteWithHadithSummary
import kotlinx.coroutines.flow.Flow

@Dao
interface StudyDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertBookmark(bookmark: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE hadithId = :hadithId")
    suspend fun deleteBookmarkByHadithId(hadithId: Long)

    @Query("SELECT EXISTS(SELECT 1 FROM bookmarks WHERE hadithId = :hadithId)")
    fun observeIsBookmarked(hadithId: Long): Flow<Boolean>

    @Query("SELECT COUNT(*) FROM bookmarks")
    fun observeBookmarksCount(): Flow<Int>

    @Query(
        """
        SELECT h.id, h.collectionId, c.nameEnglish AS collectionNameEnglish, c.nameArabic AS collectionNameArabic,
               h.bookId, b.bookNumber, b.titleEnglish AS bookTitleEnglish,
               h.chapterId, ch.chapterNumber, ch.titleEnglish AS chapterTitleEnglish,
               h.hadithNumber, h.collectionReference, h.arabicText, h.englishText,
               h.narrator, h.topics, h.grading, h.gradingScholar, h.sourceProvenance,
               1 AS isBookmarked
        FROM bookmarks bm
        INNER JOIN hadiths h ON bm.hadithId = h.id
        INNER JOIN collections c ON h.collectionId = c.id
        INNER JOIN books b ON h.bookId = b.id
        LEFT JOIN chapters ch ON h.chapterId = ch.id
        WHERE (:filterQuery = ''
               OR LOWER(COALESCE(h.englishText, '')) LIKE '%' || LOWER(:filterQuery) || '%'
               OR COALESCE(h.arabicText, '') LIKE '%' || :filterQuery || '%'
               OR LOWER(COALESCE(h.narrator, '')) LIKE '%' || LOWER(:filterQuery) || '%'
               OR h.hadithNumber = :filterQuery)
        ORDER BY bm.createdAtEpochMs DESC
        """
    )
    fun observeBookmarkedHadiths(filterQuery: String = ""): Flow<List<HadithWithContext>>

    @Query(
        """
        SELECT h.id, h.collectionId, c.nameEnglish AS collectionNameEnglish, c.nameArabic AS collectionNameArabic,
               h.bookId, b.bookNumber, b.titleEnglish AS bookTitleEnglish,
               h.chapterId, ch.chapterNumber, ch.titleEnglish AS chapterTitleEnglish,
               h.hadithNumber, h.collectionReference, h.arabicText, h.englishText,
               h.narrator, h.topics, h.grading, h.gradingScholar, h.sourceProvenance,
               1 AS isBookmarked
        FROM bookmarks bm
        INNER JOIN hadiths h ON bm.hadithId = h.id
        INNER JOIN collections c ON h.collectionId = c.id
        INNER JOIN books b ON h.bookId = b.id
        LEFT JOIN chapters ch ON h.chapterId = ch.id
        ORDER BY RANDOM()
        LIMIT :limit
        """
    )
    suspend fun getBookmarkedHadithsForQuiz(limit: Int): List<HadithWithContext>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNote(note: NoteEntity): Long

    @Query("DELETE FROM notes WHERE id = :noteId")
    suspend fun deleteNoteById(noteId: Long)

    @Query("SELECT * FROM notes WHERE hadithId = :hadithId ORDER BY updatedAtEpochMs DESC")
    fun observeNotesForHadith(hadithId: Long): Flow<List<NoteEntity>>

    @Query("SELECT COUNT(*) FROM notes")
    fun observeNotesCount(): Flow<Int>

    @Query(
        """
        SELECT n.id AS noteId, n.hadithId, n.title, n.content, n.updatedAtEpochMs,
               h.hadithNumber, c.nameEnglish AS collectionName
        FROM notes n
        INNER JOIN hadiths h ON n.hadithId = h.id
        INNER JOIN collections c ON h.collectionId = c.id
        WHERE (:filterQuery = ''
               OR LOWER(n.title) LIKE '%' || LOWER(:filterQuery) || '%'
               OR LOWER(n.content) LIKE '%' || LOWER(:filterQuery) || '%')
        ORDER BY n.updatedAtEpochMs DESC
        """
    )
    fun observeAllNotesWithSummary(filterQuery: String = ""): Flow<List<NoteWithHadithSummary>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFolder(folder: StudyFolderEntity): Long

    @Update
    suspend fun updateFolder(folder: StudyFolderEntity)

    @Query("SELECT * FROM study_folders WHERE id = :folderId LIMIT 1")
    suspend fun getFolderById(folderId: Long): StudyFolderEntity?

    @Query("SELECT * FROM study_folders ORDER BY name ASC")
    fun observeAllFolders(): Flow<List<StudyFolderEntity>>

    @Query("DELETE FROM study_folders WHERE id = :folderId")
    suspend fun deleteFolderById(folderId: Long)

    @Query("SELECT COUNT(*) FROM study_folders")
    fun observeFoldersCount(): Flow<Int>

    @Query(
        """
        SELECT f.id, f.parentFolderId, f.name, f.description,
               (SELECT COUNT(*) FROM study_folders sf WHERE sf.parentFolderId = f.id) AS subfolderCount,
               (SELECT COUNT(*) FROM folder_hadith_refs fhr WHERE fhr.folderId = f.id) AS hadithCount
        FROM study_folders f
        WHERE (:parentId IS NULL AND f.parentFolderId IS NULL)
           OR (:parentId IS NOT NULL AND f.parentFolderId = :parentId)
        ORDER BY f.name ASC
        """
    )
    fun observeChildFolders(parentId: Long?): Flow<List<FolderWithCounts>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addHadithToFolder(ref: FolderHadithCrossRef)

    @Query("DELETE FROM folder_hadith_refs WHERE folderId = :folderId AND hadithId = :hadithId")
    suspend fun removeHadithFromFolder(folderId: Long, hadithId: Long)

    @Query("SELECT folderId FROM folder_hadith_refs WHERE hadithId = :hadithId")
    fun observeFolderIdsForHadith(hadithId: Long): Flow<List<Long>>

    @Query(
        """
        SELECT h.id, h.collectionId, c.nameEnglish AS collectionNameEnglish, c.nameArabic AS collectionNameArabic,
               h.bookId, b.bookNumber, b.titleEnglish AS bookTitleEnglish,
               h.chapterId, ch.chapterNumber, ch.titleEnglish AS chapterTitleEnglish,
               h.hadithNumber, h.collectionReference, h.arabicText, h.englishText,
               h.narrator, h.topics, h.grading, h.gradingScholar, h.sourceProvenance,
               EXISTS(SELECT 1 FROM bookmarks bm WHERE bm.hadithId = h.id) AS isBookmarked
        FROM folder_hadith_refs fhr
        INNER JOIN hadiths h ON fhr.hadithId = h.id
        INNER JOIN collections c ON h.collectionId = c.id
        INNER JOIN books b ON h.bookId = b.id
        LEFT JOIN chapters ch ON h.chapterId = ch.id
        WHERE fhr.folderId = :folderId
          AND (:filterQuery = ''
               OR LOWER(COALESCE(h.englishText, '')) LIKE '%' || LOWER(:filterQuery) || '%'
               OR COALESCE(h.arabicText, '') LIKE '%' || :filterQuery || '%'
               OR LOWER(COALESCE(h.narrator, '')) LIKE '%' || LOWER(:filterQuery) || '%'
               OR h.hadithNumber = :filterQuery)
        ORDER BY fhr.addedAtEpochMs DESC
        """
    )
    fun observeHadithsInFolder(folderId: Long, filterQuery: String = ""): Flow<List<HadithWithContext>>

    @Query(
        """
        SELECT h.id, h.collectionId, c.nameEnglish AS collectionNameEnglish, c.nameArabic AS collectionNameArabic,
               h.bookId, b.bookNumber, b.titleEnglish AS bookTitleEnglish,
               h.chapterId, ch.chapterNumber, ch.titleEnglish AS chapterTitleEnglish,
               h.hadithNumber, h.collectionReference, h.arabicText, h.englishText,
               h.narrator, h.topics, h.grading, h.gradingScholar, h.sourceProvenance,
               EXISTS(SELECT 1 FROM bookmarks bm WHERE bm.hadithId = h.id) AS isBookmarked
        FROM folder_hadith_refs fhr
        INNER JOIN hadiths h ON fhr.hadithId = h.id
        INNER JOIN collections c ON h.collectionId = c.id
        INNER JOIN books b ON h.bookId = b.id
        LEFT JOIN chapters ch ON h.chapterId = ch.id
        WHERE fhr.folderId = :folderId
        ORDER BY RANDOM()
        LIMIT :limit
        """
    )
    suspend fun getFolderHadithsForQuiz(folderId: Long, limit: Int): List<HadithWithContext>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMemorisationProgress(progress: MemorisationProgressEntity)

    @Query("SELECT * FROM memorisation_progress WHERE hadithId = :hadithId LIMIT 1")
    fun observeMemorisationProgress(hadithId: Long): Flow<MemorisationProgressEntity?>

    @Query("SELECT COUNT(*) FROM memorisation_progress")
    fun observeMemorisedCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM memorisation_progress WHERE isMastered = 1")
    fun observeMasteredCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQuizAttempt(attempt: QuizAttemptEntity)

    @Query("SELECT * FROM quiz_attempts ORDER BY completedAtEpochMs DESC LIMIT 25")
    fun observeRecentQuizAttempts(): Flow<List<QuizAttemptEntity>>

    @Query("SELECT COUNT(*) FROM quiz_attempts")
    fun observeQuizAttemptCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun savePreferences(preferences: UserPreferencesEntity)

    @Query("SELECT * FROM user_preferences WHERE id = 1 LIMIT 1")
    fun observePreferences(): Flow<UserPreferencesEntity?>
}
