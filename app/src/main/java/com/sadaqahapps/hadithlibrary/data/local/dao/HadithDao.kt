package com.sadaqahapps.hadithlibrary.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.sadaqahapps.hadithlibrary.data.local.entity.BookEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.ChapterEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.CollectionEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.HadithEntity
import com.sadaqahapps.hadithlibrary.data.local.model.HadithWithContext
import kotlinx.coroutines.flow.Flow

@Dao
interface HadithDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCollection(collection: CollectionEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBooks(books: List<BookEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChapters(chapters: List<ChapterEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHadiths(hadiths: List<HadithEntity>)

    // ID-preserving non-destructive helpers used by SunnahRefreshImporter
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCollectionIgnore(collection: CollectionEntity): Long

    @Update
    suspend fun updateCollection(collection: CollectionEntity)

    @Query("SELECT * FROM collections WHERE slug = :slug LIMIT 1")
    suspend fun getCollectionBySlug(slug: String): CollectionEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertBookIgnore(book: BookEntity): Long

    @Update
    suspend fun updateBook(book: BookEntity)

    @Query("SELECT * FROM books WHERE collectionId = :collectionId AND bookNumber = :bookNumber LIMIT 1")
    suspend fun getBookByNaturalKey(collectionId: Long, bookNumber: String): BookEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertChapterIgnore(chapter: ChapterEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertChaptersIgnore(chapters: List<ChapterEntity>): List<Long>

    @Update
    suspend fun updateChapter(chapter: ChapterEntity)

    @Update
    suspend fun updateChapters(chapters: List<ChapterEntity>)

    @Query("SELECT * FROM chapters WHERE collectionId = :collectionId AND bookId = :bookId AND sourceChapterId = :sourceChapterId LIMIT 1")
    suspend fun getChapterBySourceId(collectionId: Long, bookId: Long, sourceChapterId: String): ChapterEntity?

    @Query("SELECT * FROM chapters WHERE id = :chapterId LIMIT 1")
    fun observeChapterById(chapterId: Long): Flow<ChapterEntity?>

    @Query("SELECT * FROM chapters WHERE collectionId = :collectionId AND bookId = :bookId")
    suspend fun getChaptersForBookSnapshot(collectionId: Long, bookId: Long): List<ChapterEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertHadithIgnore(hadith: HadithEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertHadithsIgnore(hadiths: List<HadithEntity>): List<Long>

    @Update
    suspend fun updateHadith(hadith: HadithEntity)

    @Update
    suspend fun updateHadiths(hadiths: List<HadithEntity>)

    @Query("SELECT * FROM hadiths WHERE collectionId = :collectionId")
    suspend fun getHadithsForCollectionSnapshot(collectionId: Long): List<HadithEntity>

    @Query("SELECT * FROM hadiths WHERE collectionId = :collectionId AND bookId = :bookId AND hadithNumber = :hadithNumber LIMIT 1")
    suspend fun getHadithByNaturalKey(collectionId: Long, bookId: Long, hadithNumber: String): HadithEntity?

    @Query(
        """
        SELECT * FROM hadiths
        WHERE collectionId = :collectionId
          AND ((:englishUrn IS NOT NULL AND englishUrn = :englishUrn)
               OR (:arabicUrn IS NOT NULL AND arabicUrn = :arabicUrn))
        LIMIT 1
        """
    )
    suspend fun getHadithByUrn(collectionId: Long, englishUrn: Long?, arabicUrn: Long?): HadithEntity?

    @Query("SELECT id FROM hadiths WHERE collectionId = :collectionId")
    suspend fun getHadithIdsForCollection(collectionId: Long): List<Long>

    @Query("SELECT * FROM hadiths WHERE id = :hadithId LIMIT 1")
    fun observeHadithEntity(hadithId: Long): Flow<HadithEntity?>

    @Query("SELECT * FROM hadiths WHERE id = :hadithId LIMIT 1")
    suspend fun getHadithEntityById(hadithId: Long): HadithEntity?

    @Query("SELECT * FROM collections ORDER BY id ASC")
    fun observeCollections(): Flow<List<CollectionEntity>>

    @Query("SELECT * FROM collections WHERE id = :collectionId LIMIT 1")
    suspend fun getCollectionById(collectionId: Long): CollectionEntity?

    @Query("DELETE FROM collections WHERE id = :collectionId")
    suspend fun deleteCollectionById(collectionId: Long)

    @Query("SELECT * FROM books WHERE collectionId = :collectionId ORDER BY sortOrder ASC, id ASC")
    fun observeBooksForCollection(collectionId: Long): Flow<List<BookEntity>>

    @Query("SELECT * FROM books WHERE id = :bookId LIMIT 1")
    suspend fun getBookById(bookId: Long): BookEntity?

    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY sortOrder ASC, id ASC")
    fun observeChaptersForBook(bookId: Long): Flow<List<ChapterEntity>>

    @Query("SELECT COUNT(*) FROM hadiths WHERE bookId = :bookId AND chapterId IS NULL")
    suspend fun countUnlinkedHadithsInBook(bookId: Long): Int

    @Query("SELECT COUNT(*) FROM hadiths")
    fun observeTotalHadithCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM collections")
    fun observeTotalCollectionCount(): Flow<Int>

    @Query("SELECT id FROM hadiths ORDER BY id ASC LIMIT 1 OFFSET :offset")
    suspend fun getHadithIdAtOffset(offset: Int): Long?

    @Query("SELECT COUNT(*) FROM hadiths")
    suspend fun getTotalHadithCountSnapshot(): Int

    @Query(
        """
        SELECT h.id, h.collectionId, c.nameEnglish AS collectionNameEnglish, c.nameArabic AS collectionNameArabic,
               h.bookId, b.bookNumber, b.titleEnglish AS bookTitleEnglish,
               h.chapterId, ch.chapterNumber, ch.titleEnglish AS chapterTitleEnglish,
               h.hadithNumber, h.collectionReference, h.arabicText, h.englishText,
               h.narrator, h.topics, h.grading, h.gradingScholar, h.sourceProvenance,
               EXISTS(SELECT 1 FROM bookmarks bm WHERE bm.hadithId = h.id) AS isBookmarked
        FROM hadiths h
        INNER JOIN collections c ON h.collectionId = c.id
        INNER JOIN books b ON h.bookId = b.id
        LEFT JOIN chapters ch ON h.chapterId = ch.id
        WHERE h.id = :hadithId
        LIMIT 1
        """
    )
    fun observeHadithWithContext(hadithId: Long): Flow<HadithWithContext?>

    @Query(
        """
        SELECT h.id, h.collectionId, c.nameEnglish AS collectionNameEnglish, c.nameArabic AS collectionNameArabic,
               h.bookId, b.bookNumber, b.titleEnglish AS bookTitleEnglish,
               h.chapterId, ch.chapterNumber, ch.titleEnglish AS chapterTitleEnglish,
               h.hadithNumber, h.collectionReference, h.arabicText, h.englishText,
               h.narrator, h.topics, h.grading, h.gradingScholar, h.sourceProvenance,
               EXISTS(SELECT 1 FROM bookmarks bm WHERE bm.hadithId = h.id) AS isBookmarked
        FROM hadiths h
        INNER JOIN collections c ON h.collectionId = c.id
        INNER JOIN books b ON h.bookId = b.id
        LEFT JOIN chapters ch ON h.chapterId = ch.id
        WHERE h.bookId = :bookId
          AND (
              :chapterId IS NULL
              OR (:chapterId = -1 AND h.chapterId IS NULL)
              OR h.chapterId = :chapterId
          )
        ORDER BY h.sortOrder ASC, h.id ASC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun getHadithsForBookPaged(
        bookId: Long,
        chapterId: Long?,
        limit: Int,
        offset: Int
    ): List<HadithWithContext>

    @Query(
        """
        SELECT h.id, h.collectionId, c.nameEnglish AS collectionNameEnglish, c.nameArabic AS collectionNameArabic,
               h.bookId, b.bookNumber, b.titleEnglish AS bookTitleEnglish,
               h.chapterId, ch.chapterNumber, ch.titleEnglish AS chapterTitleEnglish,
               h.hadithNumber, h.collectionReference, h.arabicText, h.englishText,
               h.narrator, h.topics, h.grading, h.gradingScholar, h.sourceProvenance,
               EXISTS(SELECT 1 FROM bookmarks bm WHERE bm.hadithId = h.id) AS isBookmarked
        FROM hadiths h
        INNER JOIN collections c ON h.collectionId = c.id
        INNER JOIN books b ON h.bookId = b.id
        LEFT JOIN chapters ch ON h.chapterId = ch.id
        WHERE (:collectionId IS NULL OR h.collectionId = :collectionId)
          AND (:bookId IS NULL OR h.bookId = :bookId)
          AND (:chapterId IS NULL OR h.chapterId = :chapterId)
          AND (:narrator = '' OR LOWER(COALESCE(h.narrator, '')) LIKE '%' || LOWER(:narrator) || '%')
          AND (:topic = '' OR LOWER(COALESCE(h.topics, '')) LIKE '%' || LOWER(:topic) || '%')
          AND (
              :rawQuery = ''
              OR h.hadithNumber = :rawQuery
              OR LOWER(COALESCE(h.collectionReference, '')) LIKE '%' || LOWER(:rawQuery) || '%'
              OR LOWER(COALESCE(h.englishText, '')) LIKE '%' || LOWER(:rawQuery) || '%'
              OR COALESCE(h.arabicText, '') LIKE '%' || :rawQuery || '%'
              OR COALESCE(h.arabicTextNormalized, '') LIKE '%' || :normalizedArabicQuery || '%'
              OR LOWER(COALESCE(h.narrator, '')) LIKE '%' || LOWER(:rawQuery) || '%'
          )
        ORDER BY h.collectionId ASC, h.sortOrder ASC, h.id ASC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun searchExactMatches(
        rawQuery: String,
        normalizedArabicQuery: String,
        collectionId: Long?,
        bookId: Long?,
        chapterId: Long? = null,
        narrator: String,
        topic: String,
        limit: Int,
        offset: Int
    ): List<HadithWithContext>

    @Query(
        """
        SELECT h.id, h.collectionId, c.nameEnglish AS collectionNameEnglish, c.nameArabic AS collectionNameArabic,
               h.bookId, b.bookNumber, b.titleEnglish AS bookTitleEnglish,
               h.chapterId, ch.chapterNumber, ch.titleEnglish AS chapterTitleEnglish,
               h.hadithNumber, h.collectionReference, h.arabicText, h.englishText,
               h.narrator, h.topics, h.grading, h.gradingScholar, h.sourceProvenance,
               EXISTS(SELECT 1 FROM bookmarks bm WHERE bm.hadithId = h.id) AS isBookmarked
        FROM hadiths h
        INNER JOIN hadiths_fts fts ON h.id = fts.rowid
        INNER JOIN collections c ON h.collectionId = c.id
        INNER JOIN books b ON h.bookId = b.id
        LEFT JOIN chapters ch ON h.chapterId = ch.id
        WHERE hadiths_fts MATCH :ftsMatchQuery
          AND (:collectionId IS NULL OR h.collectionId = :collectionId)
          AND (:bookId IS NULL OR h.bookId = :bookId)
          AND (:chapterId IS NULL OR h.chapterId = :chapterId)
          AND (:narrator = '' OR LOWER(COALESCE(h.narrator, '')) LIKE '%' || LOWER(:narrator) || '%')
          AND (:topic = '' OR LOWER(COALESCE(h.topics, '')) LIKE '%' || LOWER(:topic) || '%')
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun searchFtsMatches(
        ftsMatchQuery: String,
        collectionId: Long?,
        bookId: Long?,
        chapterId: Long? = null,
        narrator: String,
        topic: String,
        limit: Int,
        offset: Int
    ): List<HadithWithContext>

    @Query("SELECT DISTINCT topics FROM hadiths WHERE topics IS NOT NULL AND topics != ''")
    fun observeRawTopicStrings(): Flow<List<String>>

    @Query(
        """
        SELECT h.id, h.collectionId, c.nameEnglish AS collectionNameEnglish, c.nameArabic AS collectionNameArabic,
               h.bookId, b.bookNumber, b.titleEnglish AS bookTitleEnglish,
               h.chapterId, ch.chapterNumber, ch.titleEnglish AS chapterTitleEnglish,
               h.hadithNumber, h.collectionReference, h.arabicText, h.englishText,
               h.narrator, h.topics, h.grading, h.gradingScholar, h.sourceProvenance,
               EXISTS(SELECT 1 FROM bookmarks bm WHERE bm.hadithId = h.id) AS isBookmarked
        FROM hadiths h
        INNER JOIN collections c ON h.collectionId = c.id
        INNER JOIN books b ON h.bookId = b.id
        LEFT JOIN chapters ch ON h.chapterId = ch.id
        WHERE (:collectionId IS NULL OR h.collectionId = :collectionId)
          AND (:bookId IS NULL OR h.bookId = :bookId)
          AND (:chapterId IS NULL OR h.chapterId = :chapterId)
          AND (:topic = '' OR LOWER(COALESCE(h.topics, '')) LIKE '%' || LOWER(:topic) || '%')
        ORDER BY RANDOM()
        LIMIT :limit
        """
    )
    suspend fun getRandomHadithsForQuiz(
        collectionId: Long?,
        bookId: Long?,
        chapterId: Long?,
        topic: String,
        limit: Int
    ): List<HadithWithContext>
}
