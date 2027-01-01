package com.sadaqahapps.hadithlibrary.data.importexport

import kotlinx.serialization.Serializable

@Serializable
data class SunnahBundleCounts(
    val collections: Int = 0,
    val books: Int = 0,
    val chapters: Int = 0,
    val hadiths: Int = 0,
    val grades: Int = 0
)

@Serializable
data class SunnahBundleManifest(
    val schemaVersion: Int = 1,
    val source: String = "",
    val sourceVersion: String = "",
    val generatedAtUtc: String = "",
    val bundleFile: String = "",
    val bundleSha256: String = "",
    val bundleSizeBytes: Long = 0L,
    val counts: SunnahBundleCounts = SunnahBundleCounts(),
    val attribution: String = ""
)

@Serializable
data class SunnahBundlePayload(
    val format: String = "",
    val schemaVersion: Int = 1,
    val source: String = "sunnah.com",
    val sourceVersion: String = "",
    val generatedAtUtc: String = "",
    val generatedAtEpochMs: Long = System.currentTimeMillis(),
    val attribution: String = "Sunnah.com API v1 (https://sunnah.com)",
    val collections: List<SunnahBundleCollection> = emptyList()
)

@Serializable
data class SunnahBundleCollection(
    val slug: String,
    val nameEnglish: String,
    val nameArabic: String? = null,
    val shortIntroEnglish: String? = null,
    val shortIntroArabic: String? = null,
    val hasBooks: Boolean? = null,
    val hasChapters: Boolean? = null,
    val totalHadithCount: Int = 0,
    val totalAvailableHadith: Int? = null,
    val sourceAttribution: String = "Sunnah.com API v1 (https://sunnah.com)",
    val licenseInfo: String = "Source rights retained by Sunnah.com and respective translators/publishers.",
    val sourceVersion: String? = null,
    val lastSyncedAtEpochMs: Long? = null,
    val books: List<SunnahBundleBook> = emptyList()
)

@Serializable
data class SunnahBundleBook(
    val bookNumber: String,
    val titleEnglish: String,
    val titleArabic: String? = null,
    val hadithStartNumber: Int? = null,
    val hadithEndNumber: Int? = null,
    val numberOfHadith: Int? = null,
    val sortOrder: Int = 0,
    val chapters: List<SunnahBundleChapter> = emptyList(),
    val hadiths: List<SunnahBundleHadith> = emptyList()
)

@Serializable
data class SunnahBundleChapter(
    val sourceChapterId: String,
    val chapterNumberEnglish: String? = null,
    val chapterNumberArabic: String? = null,
    val titleEnglish: String,
    val titleArabic: String? = null,
    val introEnglish: String? = null,
    val introArabic: String? = null,
    val endingEnglish: String? = null,
    val endingArabic: String? = null,
    val sortOrder: Int = 0
)

@Serializable
data class SunnahBundleHadith(
    val hadithNumber: String,
    val sourceChapterId: String? = null,
    val collectionReference: String? = null,
    val englishUrn: Long? = null,
    val arabicUrn: Long? = null,
    val rawArabicBody: String? = null,
    val rawEnglishBody: String? = null,
    val sourceUrl: String? = null,
    val sourceProvenance: String? = null,
    val sortOrder: Int = 0,
    val grades: List<SunnahBundleGrade> = emptyList()
)

@Serializable
data class SunnahBundleGrade(
    val lang: String,
    val gradedBy: String,
    val grade: String,
    val sourceProvenance: String? = null,
    val sortOrder: Int = 0
)

data class SunnahRefreshReport(
    val sourceVersion: String,
    val collectionsInserted: Int = 0,
    val collectionsUpdated: Int = 0,
    val booksInserted: Int = 0,
    val booksUpdated: Int = 0,
    val chaptersInserted: Int = 0,
    val chaptersUpdated: Int = 0,
    val hadithsInserted: Int = 0,
    val hadithsUpdated: Int = 0,
    val hadithsUnchanged: Int = 0,
    val gradesWritten: Int = 0,
    val missingFromBundleHadithIds: List<Long> = emptyList(),
    val conflicts: List<String> = emptyList(),
    val warnings: List<String> = emptyList()
) {
    val totalHadithsProcessed: Int
        get() = hadithsInserted + hadithsUpdated + hadithsUnchanged
}
