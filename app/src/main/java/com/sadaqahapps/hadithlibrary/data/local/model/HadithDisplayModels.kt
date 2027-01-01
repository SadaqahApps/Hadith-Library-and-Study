package com.sadaqahapps.hadithlibrary.data.local.model

import com.sadaqahapps.hadithlibrary.data.local.entity.HadithEntity

data class HadithWithContext(
    val id: Long,
    val collectionId: Long,
    val collectionNameEnglish: String,
    val collectionNameArabic: String?,
    val bookId: Long,
    val bookNumber: String,
    val bookTitleEnglish: String,
    val chapterId: Long?,
    val chapterNumber: String?,
    val chapterTitleEnglish: String?,
    val hadithNumber: String,
    val collectionReference: String?,
    val arabicText: String?,
    val englishText: String?,
    val narrator: String?,
    val topics: String?,
    val grading: String?,
    val gradingScholar: String?,
    val sourceProvenance: String?,
    val isBookmarked: Boolean
)

enum class SearchMatchType {
    EXACT,
    APPROXIMATE
}

data class HadithSearchResult(
    val hadith: HadithWithContext,
    val matchType: SearchMatchType
)

data class SearchFilter(
    val query: String = "",
    val collectionId: Long? = null,
    val bookId: Long? = null,
    val chapterId: Long? = null,
    val narratorQuery: String = "",
    val topicQuery: String = "",
    val exactPhraseOnly: Boolean = false
)

data class FolderWithCounts(
    val id: Long,
    val parentFolderId: Long?,
    val name: String,
    val description: String,
    val subfolderCount: Int,
    val hadithCount: Int
)

data class LibraryProgressStats(
    val totalHadithsInstalled: Int = 0,
    val totalCollectionsInstalled: Int = 0,
    val bookmarksCount: Int = 0,
    val notesCount: Int = 0,
    val foldersCount: Int = 0,
    val memorisedHadithsCount: Int = 0,
    val masteredHadithsCount: Int = 0,
    val quizzesTakenCount: Int = 0,
    val averageQuizAccuracyPercent: Int = 0
)

data class NoteWithHadithSummary(
    val noteId: Long,
    val hadithId: Long,
    val title: String,
    val content: String,
    val updatedAtEpochMs: Long,
    val hadithNumber: String,
    val collectionName: String
)

fun HadithEntity.hasAvailableGrading(): Boolean = !grading.isNullOrBlank()
