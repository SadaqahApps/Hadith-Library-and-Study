package com.sadaqahapps.hadithlibrary.data.importexport

import androidx.room.withTransaction
import com.sadaqahapps.hadithlibrary.data.local.HadithDatabase
import com.sadaqahapps.hadithlibrary.data.local.entity.BookEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.ChapterEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.CollectionEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.HadithEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.HadithGradeEntity
import com.sadaqahapps.hadithlibrary.data.search.ArabicTextNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import java.io.File
import java.io.InputStream
import java.math.BigDecimal

/**
 * Non-destructive, ID-preserving importer & monthly refresh engine for Sunnah.com bundles.
 *
 * Guarantees:
 * - Never uses OnConflictStrategy.REPLACE on collections, books, chapters, or hadiths.
 * - Matches existing hadiths by collection-scoped URN first when available, falling back to
 *   natural key (collectionId, bookId, hadithNumber) only when no conflicting URN exists, so
 *   distinct narrations sharing a displayed hadithNumber never overwrite each other.
 * - Preserves records with an empty hadithNumber when a valid englishUrn or arabicUrn is present
 *   without inventing a synthetic number.
 * - Links sourceChapterId by exact string first, with an exact canonical decimal fallback
 *   (e.g. "1" <-> "1.00") while storing the unmodified raw sourceChapterId verbatim.
 * - Preserves existing hadiths.id so bookmarks, notes, study_folders, folder_hadith_refs,
 *   and memorisation_progress NEVER cascade-delete.
 * - Preserves raw HTML verbatim in rawArabicBody / rawEnglishBody and derives clean display/FTS text.
 * - Preserves ALL grading entries in hadith_grades.
 * - Reports missing, changed, and conflicting records without silently deleting anything.
 */
class SunnahRefreshImporter(
    private val database: HadithDatabase
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    suspend fun importBundleJson(rawJson: String): Result<SunnahRefreshReport> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = json.decodeFromString<SunnahBundlePayload>(rawJson)
                validatePayloadHeader(payload)
                importBundle(payload)
            }
        }

    suspend fun importBundleFile(file: File): Result<SunnahRefreshReport> =
        withContext(Dispatchers.IO) {
            runCatching {
                file.inputStream().buffered().use { stream ->
                    decodeAndValidateStream(stream)
                }.let { payload ->
                    importBundle(payload)
                }
            }
        }

    suspend fun importBundleStream(inputStream: InputStream): Result<SunnahRefreshReport> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = decodeAndValidateStream(inputStream.buffered())
                importBundle(payload)
            }
        }

    @OptIn(ExperimentalSerializationApi::class)
    private fun decodeAndValidateStream(stream: InputStream): SunnahBundlePayload {
        val payload = json.decodeFromStream<SunnahBundlePayload>(stream)
        validatePayloadHeader(payload)
        return payload
    }

    private fun validatePayloadHeader(payload: SunnahBundlePayload) {
        require(payload.format == "sunnah_bundle") {
            "Unsupported bundle format '${payload.format}'. Expected 'sunnah_bundle'."
        }
        require(payload.schemaVersion == 1) {
            "Unsupported Sunnah bundle schemaVersion ${payload.schemaVersion}. Expected 1."
        }
    }

    suspend fun importBundle(
        payload: SunnahBundlePayload,
        trackMissingIds: Boolean = true
    ): SunnahRefreshReport =
        withContext(Dispatchers.IO) {
            val hadithDao = database.hadithDao()
            val gradeDao = database.hadithGradeDao()

            var collectionsInserted = 0
            var collectionsUpdated = 0
            var booksInserted = 0
            var booksUpdated = 0
            var chaptersInserted = 0
            var chaptersUpdated = 0
            var hadithsInserted = 0
            var hadithsUpdated = 0
            var hadithsUnchanged = 0
            var gradesWritten = 0
            val missingIds = mutableListOf<Long>()
            val conflicts = mutableListOf<String>()
            val warnings = mutableListOf<String>()

            database.withTransaction {
                for (colPayload in payload.collections) {
                    val slug = colPayload.slug.trim()
                    if (slug.isEmpty()) {
                        conflicts.add("Skipped collection with empty slug.")
                        continue
                    }

                    val syncTs = colPayload.lastSyncedAtEpochMs ?: payload.generatedAtEpochMs
                    val computedCount = colPayload.books.sumOf { it.hadiths.size }
                    val existingCol = hadithDao.getCollectionBySlug(slug)
                    val collectionId: Long

                    if (existingCol == null) {
                        val newCol = CollectionEntity(
                            slug = slug,
                            nameEnglish = colPayload.nameEnglish.trim(),
                            nameArabic = colPayload.nameArabic?.trim(),
                            compiler = null,
                            description = HtmlDisplaySanitizer.toPlainText(colPayload.shortIntroEnglish),
                            sourceAttribution = colPayload.sourceAttribution.trim(),
                            licenseInfo = colPayload.licenseInfo.trim(),
                            totalHadithCount = if (colPayload.totalHadithCount > 0) colPayload.totalHadithCount else computedCount,
                            importedAtEpochMs = syncTs,
                            sourceSlug = slug,
                            sourceVersion = colPayload.sourceVersion ?: payload.sourceVersion.ifBlank { null },
                            shortIntroEnglish = colPayload.shortIntroEnglish,
                            shortIntroArabic = colPayload.shortIntroArabic,
                            lastSyncedAtEpochMs = syncTs,
                            hasBooks = colPayload.hasBooks,
                            hasChapters = colPayload.hasChapters,
                            totalAvailableHadith = colPayload.totalAvailableHadith
                        )
                        val insertedId = hadithDao.insertCollectionIgnore(newCol)
                        collectionId = if (insertedId != -1L) {
                            collectionsInserted++
                            insertedId
                        } else {
                            hadithDao.getCollectionBySlug(slug)?.id
                                ?: error("Failed to resolve collection '$slug' after IGNORE insert.")
                        }
                    } else {
                        collectionId = existingCol.id
                        hadithDao.updateCollection(
                            existingCol.copy(
                                nameEnglish = colPayload.nameEnglish.trim(),
                                nameArabic = colPayload.nameArabic?.trim() ?: existingCol.nameArabic,
                                description = HtmlDisplaySanitizer.toPlainText(colPayload.shortIntroEnglish)
                                    ?: existingCol.description,
                                sourceAttribution = colPayload.sourceAttribution.trim(),
                                licenseInfo = colPayload.licenseInfo.trim(),
                                totalHadithCount = if (colPayload.totalHadithCount > 0) colPayload.totalHadithCount else computedCount,
                                sourceSlug = slug,
                                sourceVersion = colPayload.sourceVersion ?: payload.sourceVersion.ifBlank { existingCol.sourceVersion },
                                shortIntroEnglish = colPayload.shortIntroEnglish ?: existingCol.shortIntroEnglish,
                                shortIntroArabic = colPayload.shortIntroArabic ?: existingCol.shortIntroArabic,
                                lastSyncedAtEpochMs = syncTs,
                                hasBooks = colPayload.hasBooks ?: existingCol.hasBooks,
                                hasChapters = colPayload.hasChapters ?: existingCol.hasChapters,
                                totalAvailableHadith = colPayload.totalAvailableHadith ?: existingCol.totalAvailableHadith
                            )
                        )
                        collectionsUpdated++
                    }

                    val existingIdsBefore = hadithDao.getHadithIdsForCollection(collectionId).toHashSet()
                    val seenIdsInBundle = HashSet<Long>()

                    for (bookPayload in colPayload.books) {
                        val bookNumber = bookPayload.bookNumber.trim()
                        if (bookNumber.isEmpty()) {
                            conflicts.add("$slug: skipped book with empty bookNumber.")
                            continue
                        }

                        val existingBook = hadithDao.getBookByNaturalKey(collectionId, bookNumber)
                        val bookId: Long
                        if (existingBook == null) {
                            val insertedBookId = hadithDao.insertBookIgnore(
                                BookEntity(
                                    collectionId = collectionId,
                                    bookNumber = bookNumber,
                                    titleEnglish = bookPayload.titleEnglish.trim(),
                                    titleArabic = bookPayload.titleArabic?.trim(),
                                    sortOrder = bookPayload.sortOrder,
                                    hadithStartNumber = bookPayload.hadithStartNumber,
                                    hadithEndNumber = bookPayload.hadithEndNumber,
                                    numberOfHadith = bookPayload.numberOfHadith
                                )
                            )
                            bookId = if (insertedBookId != -1L) {
                                booksInserted++
                                insertedBookId
                            } else {
                                hadithDao.getBookByNaturalKey(collectionId, bookNumber)?.id
                                    ?: error("Failed to resolve book '$slug:$bookNumber'.")
                            }
                        } else {
                            bookId = existingBook.id
                            hadithDao.updateBook(
                                existingBook.copy(
                                    titleEnglish = bookPayload.titleEnglish.trim(),
                                    titleArabic = bookPayload.titleArabic?.trim() ?: existingBook.titleArabic,
                                    sortOrder = bookPayload.sortOrder,
                                    hadithStartNumber = bookPayload.hadithStartNumber ?: existingBook.hadithStartNumber,
                                    hadithEndNumber = bookPayload.hadithEndNumber ?: existingBook.hadithEndNumber,
                                    numberOfHadith = bookPayload.numberOfHadith ?: existingBook.numberOfHadith
                                )
                            )
                            booksUpdated++
                        }

                        // Map exact sourceChapterId -> local Room chapters.id (never fuzzy matched),
                        // plus an unambiguous exact canonical-decimal fallback (e.g. "56" <-> "56.00").
                        // Pre-load existing chapters for this book so books split across chunk files
                        // keep resolving chapters imported in earlier parts.
                        val chapterIdBySourceId = HashMap<String, Long>()
                        val chapterIdByCanonicalDecimal = HashMap<String, Long>()
                        val existingBookChapters = hadithDao.getChaptersForBookSnapshot(collectionId, bookId)
                        for (existingCh in existingBookChapters) {
                            val existingSrcId = existingCh.sourceChapterId?.trim()?.takeIf { it.isNotEmpty() }
                                ?: continue
                            chapterIdBySourceId[existingSrcId] = existingCh.id
                            val canonExisting = canonicalDecimal(existingSrcId)
                            if (canonExisting != null) {
                                val prev = chapterIdByCanonicalDecimal[canonExisting]
                                chapterIdByCanonicalDecimal[canonExisting] =
                                    if (prev == null || prev == existingCh.id) existingCh.id else AMBIGUOUS_CHAPTER_ID
                            }
                        }
                        for (chPayload in bookPayload.chapters) {
                            val srcChapterId = chPayload.sourceChapterId.trim()
                            if (srcChapterId.isEmpty()) {
                                conflicts.add("$slug book '$bookNumber': skipped chapter with empty sourceChapterId.")
                                continue
                            }

                            val existingChapter = hadithDao.getChapterBySourceId(
                                collectionId = collectionId,
                                bookId = bookId,
                                sourceChapterId = srcChapterId
                            )
                            val chId: Long
                            val primaryNum = chPayload.chapterNumberEnglish?.trim()
                                ?: chPayload.chapterNumberArabic?.trim()
                                ?: srcChapterId
                            val cleanTitleEn = HtmlDisplaySanitizer.toPlainText(chPayload.titleEnglish)
                                ?: chPayload.titleEnglish.trim()
                            val cleanTitleAr = HtmlDisplaySanitizer.toPlainText(chPayload.titleArabic)
                                ?: chPayload.titleArabic?.trim()

                            if (existingChapter == null) {
                                val insertedChId = hadithDao.insertChapterIgnore(
                                    ChapterEntity(
                                        collectionId = collectionId,
                                        bookId = bookId,
                                        chapterNumber = primaryNum,
                                        titleEnglish = cleanTitleEn,
                                        titleArabic = cleanTitleAr,
                                        sortOrder = chPayload.sortOrder,
                                        sourceChapterId = srcChapterId,
                                        chapterNumberEnglish = chPayload.chapterNumberEnglish?.trim(),
                                        chapterNumberArabic = chPayload.chapterNumberArabic?.trim(),
                                        introEnglish = chPayload.introEnglish,
                                        introArabic = chPayload.introArabic,
                                        endingEnglish = chPayload.endingEnglish,
                                        endingArabic = chPayload.endingArabic
                                    )
                                )
                                chId = if (insertedChId != -1L) {
                                    chaptersInserted++
                                    insertedChId
                                } else {
                                    hadithDao.getChapterBySourceId(collectionId, bookId, srcChapterId)?.id
                                        ?: error("Failed to resolve chapter '$slug:$bookNumber:$srcChapterId'.")
                                }
                            } else {
                                chId = existingChapter.id
                                hadithDao.updateChapter(
                                    existingChapter.copy(
                                        chapterNumber = primaryNum,
                                        titleEnglish = cleanTitleEn,
                                        titleArabic = cleanTitleAr,
                                        sortOrder = chPayload.sortOrder,
                                        sourceChapterId = srcChapterId,
                                        chapterNumberEnglish = chPayload.chapterNumberEnglish?.trim(),
                                        chapterNumberArabic = chPayload.chapterNumberArabic?.trim(),
                                        introEnglish = chPayload.introEnglish,
                                        introArabic = chPayload.introArabic,
                                        endingEnglish = chPayload.endingEnglish,
                                        endingArabic = chPayload.endingArabic
                                    )
                                )
                                chaptersUpdated++
                            }
                            chapterIdBySourceId[srcChapterId] = chId
                            val canonChId = canonicalDecimal(srcChapterId)
                            if (canonChId != null) {
                                val existingCanon = chapterIdByCanonicalDecimal[canonChId]
                                chapterIdByCanonicalDecimal[canonChId] =
                                    if (existingCanon == null || existingCanon == chId) chId else AMBIGUOUS_CHAPTER_ID
                            }
                        }

                        for (hPayload in bookPayload.hadiths) {
                            val hadithNumber = hPayload.hadithNumber.trim()
                            val hasIncomingUrn = hPayload.englishUrn != null || hPayload.arabicUrn != null
                            if (hadithNumber.isEmpty() && !hasIncomingUrn) {
                                conflicts.add("$slug book '$bookNumber': skipped unidentifiable hadith missing both hadithNumber and URN.")
                                continue
                            }
                            if (hadithNumber.isEmpty()) {
                                warnings.add(
                                    "$slug book '$bookNumber': preserved hadith with empty hadithNumber via URN " +
                                        "(en=${hPayload.englishUrn}, ar=${hPayload.arabicUrn}); no synthetic number invented."
                                )
                            }

                            val srcChId = hPayload.sourceChapterId?.trim()?.takeIf { it.isNotEmpty() }
                            val resolvedChapterId = if (srcChId != null) {
                                val exactMapped = chapterIdBySourceId[srcChId]
                                if (exactMapped != null) {
                                    exactMapped
                                } else {
                                    val canonSrcCh = canonicalDecimal(srcChId)
                                    val canonMapped = canonSrcCh?.let { chapterIdByCanonicalDecimal[it] }
                                        ?.takeIf { it != AMBIGUOUS_CHAPTER_ID }
                                    when {
                                        canonMapped != null -> {
                                            warnings.add(
                                                "$slug book '$bookNumber' hadith '${hadithNumber.ifEmpty { "urn:${hPayload.englishUrn ?: hPayload.arabicUrn}" }}': " +
                                                    "sourceChapterId '$srcChId' linked via exact decimal equivalence; raw sourceChapterId preserved."
                                            )
                                            canonMapped
                                        }
                                        canonSrcCh == "0" -> {
                                            warnings.add(
                                                "$slug book '$bookNumber' hadith '${hadithNumber.ifEmpty { "urn:${hPayload.englishUrn ?: hPayload.arabicUrn}" }}': " +
                                                    "sentinel sourceChapterId '$srcChId' stored unlinked; raw sourceChapterId preserved."
                                            )
                                            null
                                        }
                                        chapterIdBySourceId.isEmpty() && bookPayload.chapters.isEmpty() -> {
                                            warnings.add(
                                                "$slug book '$bookNumber' hadith '${hadithNumber.ifEmpty { "urn:${hPayload.englishUrn ?: hPayload.arabicUrn}" }}': " +
                                                    "chapterless book has zero chapter records; stored directly under book with raw sourceChapterId '$srcChId' preserved."
                                            )
                                            null
                                        }
                                        else -> {
                                            warnings.add(
                                                "$slug book '$bookNumber' hadith '${hadithNumber.ifEmpty { "urn:${hPayload.englishUrn ?: hPayload.arabicUrn}" }}': " +
                                                    "sourceChapterId '$srcChId' not present in book chapters; stored unlinked."
                                            )
                                            null
                                        }
                                    }
                                }
                            } else {
                                null
                            }

                            val cleanArabic = HtmlDisplaySanitizer.toPlainText(hPayload.rawArabicBody)
                            val cleanEnglish = HtmlDisplaySanitizer.toPlainText(hPayload.rawEnglishBody)
                            val normalizedArabic = cleanArabic?.let { ArabicTextNormalizer.normalizeForSearch(it) }
                            val primaryGrade = hPayload.grades.firstOrNull { it.grade.isNotBlank() }
                            val primaryGradeLabel = primaryGrade?.grade?.trim()?.takeIf { it.isNotEmpty() }
                            val primaryScholar = primaryGrade?.gradedBy?.trim()?.takeIf { it.isNotEmpty() }
                            val provenance = hPayload.sourceProvenance?.trim()
                                ?: "Sunnah.com API v1 (${payload.sourceVersion})"

                            // URN-first lookup when URNs exist so distinct narrations sharing a displayed
                            // hadithNumber never overwrite each other.
                            var existingHadith: HadithEntity? = null
                            if (hasIncomingUrn) {
                                val urnMatch = hadithDao.getHadithByUrn(
                                    collectionId = collectionId,
                                    englishUrn = hPayload.englishUrn,
                                    arabicUrn = hPayload.arabicUrn
                                )
                                if (urnMatch != null) {
                                    if (hasConflictingUrn(urnMatch, hPayload.englishUrn, hPayload.arabicUrn)) {
                                        conflicts.add(
                                            "$slug book '$bookNumber': partial URN conflict for existing id=${urnMatch.id} " +
                                                "(existing en=${urnMatch.englishUrn}, ar=${urnMatch.arabicUrn}; " +
                                                "incoming en=${hPayload.englishUrn}, ar=${hPayload.arabicUrn}); preserved both records."
                                        )
                                    } else {
                                        if (urnMatch.hadithNumber != hadithNumber) {
                                            conflicts.add(
                                                "$slug: matched hadith via URN (existing id=${urnMatch.id}, " +
                                                    "old=${urnMatch.hadithNumber}, new=$hadithNumber); preserved existing id."
                                            )
                                        }
                                        existingHadith = urnMatch
                                    }
                                }
                            }
                            if (existingHadith == null && hadithNumber.isNotEmpty()) {
                                val natMatch = hadithDao.getHadithByNaturalKey(
                                    collectionId = collectionId,
                                    bookId = bookId,
                                    hadithNumber = hadithNumber
                                )
                                if (natMatch != null) {
                                    val natHasUrn = natMatch.englishUrn != null || natMatch.arabicUrn != null
                                    if (!hasIncomingUrn || !natHasUrn) {
                                        existingHadith = natMatch
                                    } else {
                                        warnings.add(
                                            "$slug book '$bookNumber' hadith '$hadithNumber': distinct record with " +
                                                "en_urn=${hPayload.englishUrn}, ar_urn=${hPayload.arabicUrn} kept separate from id=${natMatch.id} " +
                                                "(en_urn=${natMatch.englishUrn}, ar_urn=${natMatch.arabicUrn})."
                                        )
                                    }
                                }
                            }

                            val targetHadithId: Long
                            if (existingHadith == null) {
                                val newEntity = HadithEntity(
                                    collectionId = collectionId,
                                    bookId = bookId,
                                    chapterId = resolvedChapterId,
                                    hadithNumber = hadithNumber,
                                    collectionReference = hPayload.collectionReference?.trim(),
                                    arabicText = cleanArabic,
                                    arabicTextNormalized = normalizedArabic,
                                    englishText = cleanEnglish,
                                    narrator = null,
                                    topics = null,
                                    grading = primaryGradeLabel,
                                    gradingScholar = primaryScholar,
                                    sourceProvenance = provenance,
                                    sortOrder = hPayload.sortOrder,
                                    englishUrn = hPayload.englishUrn,
                                    arabicUrn = hPayload.arabicUrn,
                                    sourceChapterId = srcChId,
                                    rawArabicBody = hPayload.rawArabicBody,
                                    rawEnglishBody = hPayload.rawEnglishBody,
                                    lastSyncedAtEpochMs = syncTs,
                                    sourceUrl = hPayload.sourceUrl?.trim()
                                )
                                val insertedId = hadithDao.insertHadithIgnore(newEntity)
                                targetHadithId = if (insertedId != -1L) {
                                    hadithsInserted++
                                    insertedId
                                } else {
                                    if (hasIncomingUrn) {
                                        hadithDao.getHadithByUrn(collectionId, hPayload.englishUrn, hPayload.arabicUrn)?.id
                                    } else {
                                        hadithDao.getHadithByNaturalKey(collectionId, bookId, hadithNumber)?.id
                                    } ?: error("Failed to resolve hadith '$slug:$bookNumber:$hadithNumber'.")
                                }
                            } else {
                                targetHadithId = existingHadith.id
                                val updatedEntity = existingHadith.copy(
                                    bookId = bookId,
                                    chapterId = resolvedChapterId,
                                    hadithNumber = hadithNumber,
                                    collectionReference = hPayload.collectionReference?.trim()
                                        ?: existingHadith.collectionReference,
                                    arabicText = cleanArabic,
                                    arabicTextNormalized = normalizedArabic,
                                    englishText = cleanEnglish,
                                    grading = primaryGradeLabel,
                                    gradingScholar = primaryScholar,
                                    sourceProvenance = provenance,
                                    sortOrder = hPayload.sortOrder,
                                    englishUrn = hPayload.englishUrn ?: existingHadith.englishUrn,
                                    arabicUrn = hPayload.arabicUrn ?: existingHadith.arabicUrn,
                                    sourceChapterId = srcChId,
                                    rawArabicBody = hPayload.rawArabicBody,
                                    rawEnglishBody = hPayload.rawEnglishBody,
                                    lastSyncedAtEpochMs = syncTs,
                                    sourceUrl = hPayload.sourceUrl?.trim() ?: existingHadith.sourceUrl
                                )
                                val contentChanged = updatedEntity.copy(lastSyncedAtEpochMs = existingHadith.lastSyncedAtEpochMs) != existingHadith
                                if (contentChanged) {
                                    hadithDao.updateHadith(updatedEntity)
                                    hadithsUpdated++
                                } else {
                                    hadithsUnchanged++
                                }
                            }

                            seenIdsInBundle.add(targetHadithId)

                            val gradeEntities = hPayload.grades.mapIndexed { idx, g ->
                                HadithGradeEntity(
                                    hadithId = targetHadithId,
                                    lang = g.lang.trim(),
                                    gradedBy = g.gradedBy.trim(),
                                    grade = g.grade.trim(),
                                    sourceProvenance = g.sourceProvenance?.trim() ?: provenance,
                                    sortOrder = if (g.sortOrder >= 0) g.sortOrder else idx
                                )
                            }
                            gradeDao.replaceGradesForHadith(targetHadithId, gradeEntities)
                            gradesWritten += gradeEntities.size
                        }
                    }

                    // Record previously imported hadiths absent from this refresh bundle; NEVER delete them.
                    if (trackMissingIds) {
                        existingIdsBefore.forEach { oldId ->
                            if (oldId !in seenIdsInBundle) {
                                missingIds.add(oldId)
                            }
                        }
                    }
                }
            }

            SunnahRefreshReport(
                sourceVersion = payload.sourceVersion,
                collectionsInserted = collectionsInserted,
                collectionsUpdated = collectionsUpdated,
                booksInserted = booksInserted,
                booksUpdated = booksUpdated,
                chaptersInserted = chaptersInserted,
                chaptersUpdated = chaptersUpdated,
                hadithsInserted = hadithsInserted,
                hadithsUpdated = hadithsUpdated,
                hadithsUnchanged = hadithsUnchanged,
                gradesWritten = gradesWritten,
                missingFromBundleHadithIds = missingIds,
                conflicts = conflicts,
                warnings = warnings
            )
        }

    private fun hasConflictingUrn(
        existing: HadithEntity,
        incomingEn: Long?,
        incomingAr: Long?
    ): Boolean {
        val enConflict = incomingEn != null && existing.englishUrn != null && existing.englishUrn != incomingEn
        val arConflict = incomingAr != null && existing.arabicUrn != null && existing.arabicUrn != incomingAr
        return enConflict || arConflict
    }

    private fun canonicalDecimal(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        return try {
            val bd = BigDecimal(trimmed)
            if (bd.compareTo(BigDecimal.ZERO) == 0) "0" else bd.stripTrailingZeros().toPlainString()
        } catch (_: NumberFormatException) {
            null
        }
    }

    companion object {
        private const val AMBIGUOUS_CHAPTER_ID = -1L
    }
}
