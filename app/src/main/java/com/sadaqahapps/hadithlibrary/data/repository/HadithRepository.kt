package com.sadaqahapps.hadithlibrary.data.repository

import com.sadaqahapps.hadithlibrary.data.local.HadithDatabase
import com.sadaqahapps.hadithlibrary.data.local.entity.BookEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.BookmarkEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.ChapterEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.CollectionEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.FolderHadithCrossRef
import com.sadaqahapps.hadithlibrary.data.local.entity.HadithEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.HadithGradeEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.MemorisationProgressEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.NoteEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.QuizAttemptEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.StudyFolderEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.UserPreferencesEntity
import com.sadaqahapps.hadithlibrary.data.local.model.FolderWithCounts
import com.sadaqahapps.hadithlibrary.data.local.model.HadithSearchResult
import com.sadaqahapps.hadithlibrary.data.local.model.HadithWithContext
import com.sadaqahapps.hadithlibrary.data.local.model.LibraryProgressStats
import com.sadaqahapps.hadithlibrary.data.local.model.NoteWithHadithSummary
import com.sadaqahapps.hadithlibrary.data.local.model.SearchFilter
import com.sadaqahapps.hadithlibrary.data.local.model.SearchMatchType
import com.sadaqahapps.hadithlibrary.data.search.ArabicTextNormalizer
import com.sadaqahapps.hadithlibrary.data.search.MultilingualHadithQueryEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate

class HadithRepository(
    private val database: HadithDatabase
) {
    private val hadithDao = database.hadithDao()
    private val hadithGradeDao = database.hadithGradeDao()
    private val studyDao = database.studyDao()

    fun observeCollections(): Flow<List<CollectionEntity>> = hadithDao.observeCollections()

    fun observeBooksForCollection(collectionId: Long): Flow<List<BookEntity>> =
        hadithDao.observeBooksForCollection(collectionId)

    fun observeChaptersForBook(bookId: Long): Flow<List<ChapterEntity>> =
        hadithDao.observeChaptersForBook(bookId)

    fun observeChapterById(chapterId: Long): Flow<ChapterEntity?> =
        hadithDao.observeChapterById(chapterId)

    suspend fun getCollectionById(collectionId: Long): CollectionEntity? =
        hadithDao.getCollectionById(collectionId)

    suspend fun getBookById(bookId: Long): BookEntity? =
        hadithDao.getBookById(bookId)

    suspend fun countUnlinkedHadithsInBook(bookId: Long): Int =
        hadithDao.countUnlinkedHadithsInBook(bookId)

    suspend fun deleteCollection(collectionId: Long) =
        hadithDao.deleteCollectionById(collectionId)

    suspend fun getHadithsForBookPaged(
        bookId: Long,
        chapterId: Long?,
        limit: Int = 40,
        offset: Int = 0
    ): List<HadithWithContext> = hadithDao.getHadithsForBookPaged(bookId, chapterId, limit, offset)

    fun observeHadith(hadithId: Long): Flow<HadithWithContext?> =
        hadithDao.observeHadithWithContext(hadithId)

    fun observeHadithEntity(hadithId: Long): Flow<HadithEntity?> =
        hadithDao.observeHadithEntity(hadithId)

    fun observeGradesForHadith(hadithId: Long): Flow<List<HadithGradeEntity>> =
        hadithGradeDao.observeGradesForHadith(hadithId)

    suspend fun getHadithOfTheDayId(): Long? {
        val total = hadithDao.getTotalHadithCountSnapshot()
        if (total <= 0) return null
        val daySeed = LocalDate.now().toEpochDay()
        val offset = ((daySeed % total) + total).toInt() % total
        return hadithDao.getHadithIdAtOffset(offset)
    }

    fun observeDistinctTopics(): Flow<List<String>> =
        hadithDao.observeRawTopicStrings().map { rawList ->
            rawList.flatMap { it.split(",") }
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .sorted()
        }

    suspend fun searchHadiths(
        filter: SearchFilter,
        limit: Int = 60,
        offset: Int = 0
    ): List<HadithSearchResult> {
        val raw = filter.query.trim()
        val normalizedArabic = ArabicTextNormalizer.normalizeForSearch(raw)

        val exactMatches = hadithDao.searchExactMatches(
            rawQuery = raw,
            normalizedArabicQuery = normalizedArabic,
            collectionId = filter.collectionId,
            bookId = filter.bookId,
            chapterId = filter.chapterId,
            narrator = filter.narratorQuery.trim(),
            topic = filter.topicQuery.trim(),
            limit = limit,
            offset = offset
        )

        val results = exactMatches.map { HadithSearchResult(it, SearchMatchType.EXACT) }.toMutableList()
        if (filter.exactPhraseOnly || raw.isBlank()) {
            return results
        }

        val seenIds = exactMatches.map { it.id }.toHashSet()
        val plan = MultilingualHadithQueryEngine.analyzeQuery(raw)

        // Prioritize citation-resolved collection + hadithNumber matches (e.g., "Bukhari 1", "Muslim 5")
        val citation = plan.parsedCitation
        if (citation != null && citation.matchedCollection != null && citation.hadithNumber != null && filter.collectionId == null) {
            val allCols = hadithDao.observeCollections().first()
            val targetEntry = citation.matchedCollection
            val targetNormEn = MultilingualHadithQueryEngine.foldLatinDiacritics(targetEntry.englishName)
            val targetNormAr = ArabicTextNormalizer.normalizeForSearch(targetEntry.arabicName)
            val resolvedCol = allCols.firstOrNull { col ->
                val colEn = MultilingualHadithQueryEngine.foldLatinDiacritics(col.nameEnglish)
                val colAr = col.nameArabic?.let { ArabicTextNormalizer.normalizeForSearch(it) }.orEmpty()
                colEn.contains(targetNormEn) || targetNormEn.contains(colEn) ||
                    (colAr.isNotEmpty() && colAr == targetNormAr) ||
                    targetEntry.aliases.any { alias ->
                        col.slug.equals(alias.replace(" ", ""), ignoreCase = true)
                    }
            }
            if (resolvedCol != null && offset == 0) {
                hadithDao.searchExactMatches(
                    rawQuery = citation.hadithNumber,
                    normalizedArabicQuery = citation.hadithNumber,
                    collectionId = resolvedCol.id,
                    bookId = filter.bookId,
                    chapterId = filter.chapterId,
                    narrator = filter.narratorQuery.trim(),
                    topic = filter.topicQuery.trim(),
                    limit = limit,
                    offset = 0
                ).forEach { item ->
                    if (seenIds.add(item.id)) {
                        results.add(HadithSearchResult(item, SearchMatchType.EXACT))
                    }
                }
            }
        }

        val ftsTokens = ArabicTextNormalizer.buildSafeFtsMatchQuery(raw)
        if (ftsTokens.isNotBlank() && results.size < limit) {
            val approxMatches = runCatching {
                hadithDao.searchFtsMatches(
                    ftsMatchQuery = ftsTokens,
                    collectionId = filter.collectionId,
                    bookId = filter.bookId,
                    chapterId = filter.chapterId,
                    narrator = filter.narratorQuery.trim(),
                    topic = filter.topicQuery.trim(),
                    limit = limit,
                    offset = offset
                )
            }.getOrDefault(emptyList())

            approxMatches.forEach { item ->
                if (seenIds.add(item.id)) {
                    results.add(HadithSearchResult(item, SearchMatchType.APPROXIMATE))
                }
            }
        }

        // Multilingual concept / narrator / citation expansion (English, French, transliteration, Arabic)
        val extraTerms = (plan.arabicKeywords + plan.latinVariants + listOfNotNull(plan.parsedCitation?.hadithNumber))
            .map { it.trim() }
            .filter { it.length >= 2 && it != raw }
            .distinct()
            .take(8)
        for (term in extraTerms) {
            if (results.size >= limit) break
            val termNorm = ArabicTextNormalizer.normalizeForSearch(term)
            hadithDao.searchExactMatches(
                rawQuery = term,
                normalizedArabicQuery = termNorm,
                collectionId = filter.collectionId,
                bookId = filter.bookId,
                chapterId = filter.chapterId,
                narrator = filter.narratorQuery.trim(),
                topic = filter.topicQuery.trim(),
                limit = limit - results.size,
                offset = 0
            ).forEach { item ->
                if (seenIds.add(item.id)) {
                    results.add(HadithSearchResult(item, SearchMatchType.APPROXIMATE))
                }
            }
            val termFts = ArabicTextNormalizer.buildSafeFtsMatchQuery(term)
            if (termFts.isNotBlank() && results.size < limit) {
                runCatching {
                    hadithDao.searchFtsMatches(
                        ftsMatchQuery = termFts,
                        collectionId = filter.collectionId,
                        bookId = filter.bookId,
                        chapterId = filter.chapterId,
                        narrator = filter.narratorQuery.trim(),
                        topic = filter.topicQuery.trim(),
                        limit = limit - results.size,
                        offset = 0
                    )
                }.getOrDefault(emptyList()).forEach { item ->
                    if (seenIds.add(item.id)) {
                        results.add(HadithSearchResult(item, SearchMatchType.APPROXIMATE))
                    }
                }
            }
        }
        return results
    }

    suspend fun setBookmarked(hadithId: Long, bookmarked: Boolean) {
        if (bookmarked) {
            studyDao.insertBookmark(BookmarkEntity(hadithId = hadithId))
        } else {
            studyDao.deleteBookmarkByHadithId(hadithId)
        }
    }

    fun observeBookmarkedHadiths(filterQuery: String = ""): Flow<List<HadithWithContext>> =
        studyDao.observeBookmarkedHadiths(filterQuery)

    fun observeNotesForHadith(hadithId: Long): Flow<List<NoteEntity>> =
        studyDao.observeNotesForHadith(hadithId)

    fun observeAllNotes(filterQuery: String = ""): Flow<List<NoteWithHadithSummary>> =
        studyDao.observeAllNotesWithSummary(filterQuery)

    suspend fun saveNote(hadithId: Long, title: String, content: String, noteId: Long = 0) {
        val now = System.currentTimeMillis()
        studyDao.upsertNote(
            NoteEntity(
                id = noteId,
                hadithId = hadithId,
                title = title.trim().ifBlank { "Study Note" },
                content = content.trim(),
                createdAtEpochMs = now,
                updatedAtEpochMs = now
            )
        )
    }

    suspend fun deleteNote(noteId: Long) = studyDao.deleteNoteById(noteId)

    fun observeChildFolders(parentFolderId: Long?): Flow<List<FolderWithCounts>> =
        studyDao.observeChildFolders(parentFolderId)

    fun observeAllFolders(): Flow<List<StudyFolderEntity>> = studyDao.observeAllFolders()

    suspend fun getFolderById(folderId: Long): StudyFolderEntity? = studyDao.getFolderById(folderId)

    suspend fun createFolder(name: String, description: String, parentFolderId: Long?): Long {
        val now = System.currentTimeMillis()
        return studyDao.insertFolder(
            StudyFolderEntity(
                parentFolderId = parentFolderId,
                name = name.trim(),
                description = description.trim(),
                createdAtEpochMs = now,
                updatedAtEpochMs = now
            )
        )
    }

    suspend fun renameFolder(folder: StudyFolderEntity, newName: String, newDescription: String) {
        studyDao.updateFolder(
            folder.copy(
                name = newName.trim(),
                description = newDescription.trim(),
                updatedAtEpochMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun moveFolder(folder: StudyFolderEntity, newParentFolderId: Long?) {
        if (folder.id == newParentFolderId) return
        var cursorId = newParentFolderId
        while (cursorId != null) {
            if (cursorId == folder.id) return
            cursorId = studyDao.getFolderById(cursorId)?.parentFolderId
        }
        studyDao.updateFolder(
            folder.copy(
                parentFolderId = newParentFolderId,
                updatedAtEpochMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun moveHadithBetweenFolders(hadithId: Long, fromFolderId: Long, toFolderId: Long) {
        if (fromFolderId == toFolderId) return
        studyDao.addHadithToFolder(FolderHadithCrossRef(folderId = toFolderId, hadithId = hadithId))
        studyDao.removeHadithFromFolder(fromFolderId, hadithId)
    }

    suspend fun deleteFolder(folderId: Long) = studyDao.deleteFolderById(folderId)

    fun observeFolderIdsForHadith(hadithId: Long): Flow<List<Long>> =
        studyDao.observeFolderIdsForHadith(hadithId)

    fun observeHadithsInFolder(folderId: Long, filterQuery: String = ""): Flow<List<HadithWithContext>> =
        studyDao.observeHadithsInFolder(folderId, filterQuery)

    suspend fun addHadithToFolder(folderId: Long, hadithId: Long) =
        studyDao.addHadithToFolder(FolderHadithCrossRef(folderId = folderId, hadithId = hadithId))

    suspend fun removeHadithFromFolder(folderId: Long, hadithId: Long) =
        studyDao.removeHadithFromFolder(folderId, hadithId)

    fun observeMemorisationProgress(hadithId: Long): Flow<MemorisationProgressEntity?> =
        studyDao.observeMemorisationProgress(hadithId)

    suspend fun updateMemorisationEntity(entity: MemorisationProgressEntity) {
        studyDao.upsertMemorisationProgress(entity)
    }

    suspend fun getHadithsForQuiz(
        collectionId: Long? = null,
        bookId: Long? = null,
        chapterId: Long? = null,
        topic: String = "",
        folderId: Long? = null,
        bookmarksOnly: Boolean = false,
        limit: Int = 20
    ): List<HadithWithContext> {
        return when {
            bookmarksOnly -> studyDao.getBookmarkedHadithsForQuiz(limit)
            folderId != null -> studyDao.getFolderHadithsForQuiz(folderId, limit)
            else -> hadithDao.getRandomHadithsForQuiz(collectionId, bookId, chapterId, topic.trim(), limit)
        }
    }

    suspend fun recordQuizAttempt(scopeTitle: String, totalQuestions: Int, correctAnswers: Int) {
        studyDao.insertQuizAttempt(
            QuizAttemptEntity(
                scopeTitle = scopeTitle,
                totalQuestions = totalQuestions,
                correctAnswers = correctAnswers
            )
        )
    }

    fun observeRecentQuizAttempts(): Flow<List<QuizAttemptEntity>> =
        studyDao.observeRecentQuizAttempts()

    fun observePreferences(): Flow<UserPreferencesEntity> =
        studyDao.observePreferences().map { it ?: UserPreferencesEntity() }

    fun observeStoredPreferences(): Flow<UserPreferencesEntity?> =
        studyDao.observePreferences()

    suspend fun savePreferences(prefs: UserPreferencesEntity) =
        studyDao.savePreferences(prefs)

    suspend fun acknowledgeScholarlyDisclaimer() {
        val current = studyDao.observePreferences().first() ?: UserPreferencesEntity()
        studyDao.savePreferences(
            current.copy(
                hasAcknowledgedScholarlyDisclaimer = true,
                scholarlyDisclaimerAcknowledgedAtEpochMs = System.currentTimeMillis()
            )
        )
    }

    fun observeLibraryProgressStats(): Flow<LibraryProgressStats> {
        val baseCounts = combine(
            hadithDao.observeTotalHadithCount(),
            hadithDao.observeTotalCollectionCount(),
            studyDao.observeBookmarksCount(),
            studyDao.observeNotesCount(),
            studyDao.observeFoldersCount()
        ) { hadiths, collections, bookmarks, notes, folders ->
            listOf(hadiths, collections, bookmarks, notes, folders)
        }

        val studyCounts = combine(
            studyDao.observeMemorisedCount(),
            studyDao.observeMasteredCount(),
            studyDao.observeRecentQuizAttempts()
        ) { memorised, mastered, quizAttempts ->
            val avg = if (quizAttempts.isEmpty()) 0 else {
                val totalQ = quizAttempts.sumOf { it.totalQuestions }.coerceAtLeast(1)
                val totalC = quizAttempts.sumOf { it.correctAnswers }
                ((totalC.toFloat() / totalQ.toFloat()) * 100f).toInt()
            }
            Triple(memorised, mastered, Pair(quizAttempts.size, avg))
        }

        return combine(baseCounts, studyCounts) { base, study ->
            LibraryProgressStats(
                totalHadithsInstalled = base[0],
                totalCollectionsInstalled = base[1],
                bookmarksCount = base[2],
                notesCount = base[3],
                foldersCount = base[4],
                memorisedHadithsCount = study.first,
                masteredHadithsCount = study.second,
                quizzesTakenCount = study.third.first,
                averageQuizAccuracyPercent = study.third.second
            )
        }
    }
}
