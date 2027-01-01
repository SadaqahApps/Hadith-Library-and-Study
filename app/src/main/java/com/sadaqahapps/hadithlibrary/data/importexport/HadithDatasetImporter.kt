package com.sadaqahapps.hadithlibrary.data.importexport

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.sadaqahapps.hadithlibrary.data.local.HadithDatabase
import com.sadaqahapps.hadithlibrary.data.local.entity.BookEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.ChapterEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.CollectionEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.HadithEntity
import com.sadaqahapps.hadithlibrary.data.search.ArabicTextNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class ImportedCollectionPayload(
    val slug: String,
    val nameEnglish: String,
    val nameArabic: String? = null,
    val compiler: String? = null,
    val description: String? = null,
    val sourceAttribution: String,
    val licenseInfo: String,
    val books: List<ImportedBookPayload>
)

@Serializable
data class ImportedBookPayload(
    val bookNumber: String,
    val titleEnglish: String,
    val titleArabic: String? = null,
    val chapters: List<ImportedChapterPayload> = emptyList(),
    val hadiths: List<ImportedHadithPayload> = emptyList()
)

@Serializable
data class ImportedChapterPayload(
    val chapterNumber: String? = null,
    val titleEnglish: String,
    val titleArabic: String? = null,
    val hadiths: List<ImportedHadithPayload> = emptyList()
)

@Serializable
data class ImportedHadithPayload(
    val hadithNumber: String,
    val collectionReference: String? = null,
    val arabicText: String? = null,
    val englishText: String? = null,
    val narrator: String? = null,
    val topics: String? = null,
    val grading: String? = null,
    val gradingScholar: String? = null
)

sealed class DatasetImportResult {
    data class Success(val collectionName: String, val hadithCount: Int) : DatasetImportResult()
    data class Failure(val reason: String) : DatasetImportResult()
}

class HadithDatasetImporter(
    private val context: Context,
    private val database: HadithDatabase
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val sunnahImporter = SunnahRefreshImporter(database)

    suspend fun importFromUri(uri: Uri): DatasetImportResult = withContext(Dispatchers.IO) {
        try {
            val isSunnahBundle = context.contentResolver.openInputStream(uri)?.use { stream ->
                val headBytes = ByteArray(2048)
                val read = stream.read(headBytes)
                if (read > 0) String(headBytes, 0, read, Charsets.UTF_8).contains("\"sunnah_bundle\"") else false
            } ?: return@withContext DatasetImportResult.Failure("Unable to open the selected dataset file.")

            if (isSunnahBundle) {
                val report = context.contentResolver.openInputStream(uri)?.use { stream ->
                    sunnahImporter.importBundleStream(stream).getOrElse { err ->
                        return@withContext DatasetImportResult.Failure(
                            err.localizedMessage ?: "Failed to import Sunnah.com bundle."
                        )
                    }
                } ?: return@withContext DatasetImportResult.Failure("Unable to re-open the selected Sunnah.com bundle.")
                return@withContext DatasetImportResult.Success(
                    collectionName = "Sunnah.com Bundle (${report.sourceVersion.ifBlank { "latest" }})",
                    hadithCount = report.totalHadithsProcessed
                )
            }

            val rawJson = context.contentResolver.openInputStream(uri)?.use { stream ->
                stream.bufferedReader(Charsets.UTF_8).readText()
            } ?: return@withContext DatasetImportResult.Failure("Unable to open the selected dataset file.")

            importFromJsonString(rawJson)
        } catch (e: Exception) {
            DatasetImportResult.Failure(e.localizedMessage ?: "Failed to parse the dataset JSON.")
        }
    }

    suspend fun importFromJsonString(rawJson: String): DatasetImportResult = withContext(Dispatchers.IO) {
        try {
            if (rawJson.contains("\"sunnah_bundle\"")) {
                val report = sunnahImporter.importBundleJson(rawJson).getOrElse { err ->
                    return@withContext DatasetImportResult.Failure(
                        err.localizedMessage ?: "Failed to import Sunnah.com bundle."
                    )
                }
                return@withContext DatasetImportResult.Success(
                    collectionName = "Sunnah.com Bundle (${report.sourceVersion.ifBlank { "latest" }})",
                    hadithCount = report.totalHadithsProcessed
                )
            }

            val payload = json.decodeFromString<ImportedCollectionPayload>(rawJson)
            if (payload.slug.isBlank() || payload.nameEnglish.isBlank()) {
                return@withContext DatasetImportResult.Failure("Dataset is missing required collection metadata (slug or nameEnglish).")
            }
            if (payload.sourceAttribution.isBlank() || payload.licenseInfo.isBlank()) {
                return@withContext DatasetImportResult.Failure("Dataset must include sourceAttribution and licenseInfo for scholarly provenance.")
            }

            val totalCount = payload.books.sumOf { book ->
                book.hadiths.size + book.chapters.sumOf { it.hadiths.size }
            }

            val dao = database.hadithDao()
            database.withTransaction {
                val collectionId = dao.insertCollection(
                    CollectionEntity(
                        slug = payload.slug.trim(),
                        nameEnglish = payload.nameEnglish.trim(),
                        nameArabic = payload.nameArabic?.trim(),
                        compiler = payload.compiler?.trim(),
                        description = payload.description?.trim(),
                        sourceAttribution = payload.sourceAttribution.trim(),
                        licenseInfo = payload.licenseInfo.trim(),
                        totalHadithCount = totalCount
                    )
                )

                var globalSortOrder = 0
                val batchBuffer = ArrayList<HadithEntity>(500)

                payload.books.forEachIndexed { bookIdx, bookPayload ->
                    val bookIds = dao.insertBooks(
                        listOf(
                            BookEntity(
                                collectionId = collectionId,
                                bookNumber = bookPayload.bookNumber.trim(),
                                titleEnglish = bookPayload.titleEnglish.trim(),
                                titleArabic = bookPayload.titleArabic?.trim(),
                                sortOrder = bookIdx
                            )
                        )
                    )
                    val bookId = bookIds.first()

                    bookPayload.hadiths.forEach { h ->
                        batchBuffer.add(
                            buildHadithEntity(
                                collectionId = collectionId,
                                bookId = bookId,
                                chapterId = null,
                                payload = h,
                                provenance = payload.sourceAttribution,
                                sortOrder = globalSortOrder++
                            )
                        )
                        if (batchBuffer.size >= 500) {
                            dao.insertHadiths(batchBuffer.toList())
                            batchBuffer.clear()
                        }
                    }

                    bookPayload.chapters.forEachIndexed { chIdx, chapterPayload ->
                        val chapterIds = dao.insertChapters(
                            listOf(
                                ChapterEntity(
                                    collectionId = collectionId,
                                    bookId = bookId,
                                    chapterNumber = chapterPayload.chapterNumber?.trim(),
                                    titleEnglish = chapterPayload.titleEnglish.trim(),
                                    titleArabic = chapterPayload.titleArabic?.trim(),
                                    sortOrder = chIdx
                                )
                            )
                        )
                        val chapterId = chapterIds.first()
                        chapterPayload.hadiths.forEach { h ->
                            batchBuffer.add(
                                buildHadithEntity(
                                    collectionId = collectionId,
                                    bookId = bookId,
                                    chapterId = chapterId,
                                    payload = h,
                                    provenance = payload.sourceAttribution,
                                    sortOrder = globalSortOrder++
                                )
                            )
                            if (batchBuffer.size >= 500) {
                                dao.insertHadiths(batchBuffer.toList())
                                batchBuffer.clear()
                            }
                        }
                    }
                }

                if (batchBuffer.isNotEmpty()) {
                    dao.insertHadiths(batchBuffer)
                }
            }

            DatasetImportResult.Success(payload.nameEnglish, totalCount)
        } catch (e: Exception) {
            DatasetImportResult.Failure(e.localizedMessage ?: "Invalid dataset format.")
        }
    }

    private fun buildHadithEntity(
        collectionId: Long,
        bookId: Long,
        chapterId: Long?,
        payload: ImportedHadithPayload,
        provenance: String,
        sortOrder: Int
    ): HadithEntity {
        val rawArabic = payload.arabicText?.trim()?.takeIf { it.isNotEmpty() }
        val cleanGrading = payload.grading?.trim()?.takeIf { it.isNotEmpty() }
        val cleanScholar = if (cleanGrading != null) {
            payload.gradingScholar?.trim()?.takeIf { it.isNotEmpty() }
        } else {
            null
        }
        return HadithEntity(
            collectionId = collectionId,
            bookId = bookId,
            chapterId = chapterId,
            hadithNumber = payload.hadithNumber.trim(),
            collectionReference = payload.collectionReference?.trim(),
            arabicText = rawArabic,
            arabicTextNormalized = rawArabic?.let { ArabicTextNormalizer.normalizeForSearch(it) },
            englishText = payload.englishText?.trim()?.takeIf { it.isNotEmpty() },
            narrator = payload.narrator?.trim()?.takeIf { it.isNotEmpty() },
            topics = payload.topics?.trim()?.takeIf { it.isNotEmpty() },
            grading = cleanGrading,
            gradingScholar = cleanScholar,
            sourceProvenance = provenance.trim(),
            sortOrder = sortOrder
        )
    }
}
