package com.sadaqahapps.hadithlibrary

import com.sadaqahapps.hadithlibrary.data.local.model.HadithWithContext
import com.sadaqahapps.hadithlibrary.ui.screens.study.VerifiedQuizGenerator
import org.junit.Assert.assertTrue
import org.junit.Test

class VerifiedQuizGeneratorTest {
    @Test
    fun buildQuestions_returnsEmptyWhenInsufficientRecords() {
        val single = listOf(
            HadithWithContext(
                id = 1,
                collectionId = 1,
                collectionNameEnglish = "Sample Collection",
                collectionNameArabic = null,
                bookId = 1,
                bookNumber = "1",
                bookTitleEnglish = "Book One",
                chapterId = null,
                chapterNumber = null,
                chapterTitleEnglish = null,
                hadithNumber = "1",
                collectionReference = "Sample 1",
                arabicText = "نص تجريبي",
                englishText = "Sample verified record text for unit testing.",
                narrator = "Narrator A",
                topics = "Knowledge",
                grading = null,
                gradingScholar = null,
                sourceProvenance = "Test Fixture",
                isBookmarked = false
            )
        )
        assertTrue(VerifiedQuizGenerator.buildQuestions(single).isEmpty())
    }

    @Test
    fun buildQuestions_derivesAnswersStrictlyFromProvidedRecords() {
        val records = listOf(
            HadithWithContext(
                id = 1,
                collectionId = 1,
                collectionNameEnglish = "Collection Alpha",
                collectionNameArabic = null,
                bookId = 1,
                bookNumber = "1",
                bookTitleEnglish = "Book 1",
                chapterId = null,
                chapterNumber = null,
                chapterTitleEnglish = null,
                hadithNumber = "10",
                collectionReference = "Alpha 10",
                arabicText = "العبارة الأولى للتجربة",
                englishText = "First test translation containing enough words to extract a middle phrase safely.",
                narrator = "Narrator One",
                topics = "Ethics",
                grading = null,
                gradingScholar = null,
                sourceProvenance = "Fixture",
                isBookmarked = false
            ),
            HadithWithContext(
                id = 2,
                collectionId = 2,
                collectionNameEnglish = "Collection Beta",
                collectionNameArabic = null,
                bookId = 2,
                bookNumber = "2",
                bookTitleEnglish = "Book 2",
                chapterId = null,
                chapterNumber = null,
                chapterTitleEnglish = null,
                hadithNumber = "20",
                collectionReference = "Beta 20",
                arabicText = "العبارة الثانية للتجربة",
                englishText = "Second test translation with distinct wording and sufficient length for phrase tests.",
                narrator = "Narrator Two",
                topics = "Worship",
                grading = null,
                gradingScholar = null,
                sourceProvenance = "Fixture",
                isBookmarked = false
            )
        )

        val questions = VerifiedQuizGenerator.buildQuestions(records)
        assertTrue(questions.isNotEmpty())
        questions.forEach { q ->
            assertTrue(q.options.contains(q.correctOption))
            assertTrue(q.sourceCitation.contains("Collection"))
        }
    }
}
