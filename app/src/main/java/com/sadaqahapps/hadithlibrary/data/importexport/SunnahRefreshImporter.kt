package com.sadaqahapps.hadithlibrary.data.importexport

import android.util.JsonReader
import android.util.JsonToken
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
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.math.BigDecimal
import java.util.zip.GZIPInputStream

/**
 * Non-destructive, ID-preserving streaming importer & monthly refresh engine for Sunnah.com bundles.
 *
 * Guarantees:
 * - Streams large JSON / gzipped JSON bundles book-by-book via [JsonReader] without loading
 *   the entire 108 MB payload into RAM.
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
        importBundleStream(ByteArrayInputStream(rawJson.toByteArray(Charsets.UTF_8)))

    suspend fun importBundleFile(file: File): Result<SunnahRefreshReport> =
        withContext(Dispatchers.IO) {
            runCatching {
                file.inputStream().use { rawStream ->
                    importBundleStream(rawStream).getOrThrow()
                }
            }
        }

    suspend fun importBundleStream(
        inputStream: InputStream,
        trackMissingIds: Boolean = true,
        onCollectionProgress: ((processedCollections: Int, totalCollections: Int?, collectionName: String) -> Unit)? = null
    ): Result<SunnahRefreshReport> =
        withContext(Dispatchers.IO) {
            runCatching {
                val buffered = BufferedInputStream(inputStream, 64 * 1024)
                val decodedStream: InputStream = if (isGzipStream(buffered)) {
                    GZIPInputStream(buffered, 64 * 1024)
                } else {
                    buffered
                }

                val acc = ImportAccumulator()
                var format = ""
                var schemaVersion = -1
                var sourceVersion = ""
                var generatedAtEpochMs = System.currentTimeMillis()
                var expectedCollectionsCount: Int? = null
                var processedCollections = 0

                JsonReader(BufferedReader(InputStreamReader(decodedStream, Charsets.UTF_8), 64 * 1024)).use { reader ->
                    reader.isLenient = true
                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "format" -> {
                                format = reader.nextStringOrNull().orEmpty()
                                if (format.isNotEmpty() && format != "sunnah_bundle") {
                                    throw IllegalArgumentException(
                                        "Unsupported bundle format '$format'. Expected 'sunnah_bundle'."
                                    )
                                }
                            }
                            "schemaVersion" -> {
                                schemaVersion = reader.nextIntOrNull() ?: -1
                                if (schemaVersion != 1) {
                                    throw IllegalArgumentException(
                                        "Unsupported Sunnah bundle schemaVersion $schemaVersion. Expected 1."
                                    )
                                }
                            }
                            "sourceVersion" -> {
                                sourceVersion = reader.nextStringOrNull().orEmpty()
                            }
                            "generatedAtEpochMs" -> {
                                generatedAtEpochMs = reader.nextLongOrNull() ?: generatedAtEpochMs
                            }
                            "counts" -> {
                                expectedCollectionsCount = parseCountsCollectionTotal(reader)
                            }
                            "collections" -> {
                                if (format != "sunnah_bundle") {
                                    throw IllegalArgumentException(
                                        "Unsupported bundle format '$format'. Expected 'sunnah_bundle'."
                                    )
                                }
                                if (schemaVersion != 1) {
                                    throw IllegalArgumentException(
                                        "Unsupported Sunnah bundle schemaVersion $schemaVersion. Expected 1."
                                    )
                                }
                                reader.beginArray()
                                while (reader.hasNext()) {
                                    val colHeader = streamAndImportCollection(
                                        reader = reader,
                                        bundleSourceVersion = sourceVersion,
                                        bundleGeneratedAtEpochMs = generatedAtEpochMs,
                                        trackMissingIds = trackMissingIds,
                                        acc = acc
                                    )
                                    if (colHeader != null) {
                                        processedCollections++
                                        onCollectionProgress?.invoke(
                                            processedCollections,
                                            expectedCollectionsCount,
                                            colHeader
                                        )
                                    }
                                }
                                reader.endArray()
                            }
                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()
                }

                validateHeaderFields(format, schemaVersion)
                acc.toReport(sourceVersion)
            }
        }

    suspend fun importBundle(
        payload: SunnahBundlePayload,
        trackMissingIds: Boolean = true
    ): SunnahRefreshReport =
        withContext(Dispatchers.IO) {
            validateHeaderFields(payload.format, payload.schemaVersion)
            val acc = ImportAccumulator()

            database.withTransaction {
                for (colPayload in payload.collections) {
                    val slug = colPayload.slug.trim()
                    if (slug.isEmpty()) {
                        acc.conflicts.add("Skipped collection with empty slug.")
                        continue
                    }

                    val syncTs = colPayload.lastSyncedAtEpochMs ?: payload.generatedAtEpochMs
                    val computedCount = colPayload.books.sumOf { it.hadiths.size }
                    val colCtx = prepareCollectionContext(
                        colMeta = colPayload,
                        slug = slug,
                        initialTotalCount = if (colPayload.totalHadithCount > 0) colPayload.totalHadithCount else computedCount,
                        bundleSourceVersion = payload.sourceVersion,
                        syncTs = syncTs,
                        acc = acc
                    )

                    for (bookPayload in colPayload.books) {
                        importBookIntoCollection(
                            ctx = colCtx,
                            bookPayload = bookPayload,
                            bundleSourceVersion = payload.sourceVersion,
                            syncTs = syncTs,
                            acc = acc
                        )
                    }

                    if (trackMissingIds) {
                        colCtx.recordMissingIds(acc)
                    }
                }
            }

            acc.toReport(payload.sourceVersion)
        }

    private suspend fun streamAndImportCollection(
        reader: JsonReader,
        bundleSourceVersion: String,
        bundleGeneratedAtEpochMs: Long,
        trackMissingIds: Boolean,
        acc: ImportAccumulator
    ): String? {
        var slug: String? = null
        var nameEnglish = ""
        var nameArabic: String? = null
        var shortIntroEnglish: String? = null
        var shortIntroArabic: String? = null
        var hasBooks: Boolean? = null
        var hasChapters: Boolean? = null
        var totalHadithCount = 0
        var totalAvailableHadith: Int? = null
        var sourceAttribution = "Sunnah.com API v1 (https://sunnah.com)"
        var licenseInfo = "Source rights retained by Sunnah.com and respective translators/publishers."
        var colSourceVersion: String? = null
        var lastSyncedAtEpochMs: Long? = null
        var deferredBooks: MutableList<SunnahBundleBook>? = null
        var sawBooksArray = false
        var computedHadiths = 0

        fun buildMeta() = SunnahBundleCollection(
            slug = slug.orEmpty(),
            nameEnglish = nameEnglish,
            nameArabic = nameArabic,
            shortIntroEnglish = shortIntroEnglish,
            shortIntroArabic = shortIntroArabic,
            hasBooks = hasBooks,
            hasChapters = hasChapters,
            totalHadithCount = totalHadithCount,
            totalAvailableHadith = totalAvailableHadith,
            sourceAttribution = sourceAttribution,
            licenseInfo = licenseInfo,
            sourceVersion = colSourceVersion,
            lastSyncedAtEpochMs = lastSyncedAtEpochMs
        )

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "slug" -> slug = reader.nextStringOrNull()
                "nameEnglish" -> nameEnglish = reader.nextStringOrNull().orEmpty()
                "nameArabic" -> nameArabic = reader.nextStringOrNull()
                "shortIntroEnglish" -> shortIntroEnglish = reader.nextStringOrNull()
                "shortIntroArabic" -> shortIntroArabic = reader.nextStringOrNull()
                "hasBooks" -> hasBooks = reader.nextBooleanOrNull()
                "hasChapters" -> hasChapters = reader.nextBooleanOrNull()
                "totalHadithCount" -> totalHadithCount = reader.nextIntOrNull() ?: 0
                "totalAvailableHadith" -> totalAvailableHadith = reader.nextIntOrNull()
                "sourceAttribution" -> sourceAttribution = reader.nextStringOrNull() ?: sourceAttribution
                "licenseInfo" -> licenseInfo = reader.nextStringOrNull() ?: licenseInfo
                "sourceVersion" -> colSourceVersion = reader.nextStringOrNull()
                "lastSyncedAtEpochMs" -> lastSyncedAtEpochMs = reader.nextLongOrNull()
                "books" -> {
                    sawBooksArray = true
                    val cleanSlug = slug?.trim().orEmpty()
                    if (cleanSlug.isEmpty()) {
                        // Unusual key ordering where books precedes slug; buffer for this collection.
                        val buffered = mutableListOf<SunnahBundleBook>()
                        reader.beginArray()
                        while (reader.hasNext()) {
                            val book = parseBook(reader)
                            computedHadiths += book.hadiths.size
                            buffered.add(book)
                        }
                        reader.endArray()
                        deferredBooks = buffered
                    } else {
                        val meta = buildMeta()
                        val syncTs = meta.lastSyncedAtEpochMs ?: bundleGeneratedAtEpochMs
                        database.withTransaction {
                            val colCtx = prepareCollectionContext(
                                colMeta = meta,
                                slug = cleanSlug,
                                initialTotalCount = meta.totalHadithCount,
                                bundleSourceVersion = bundleSourceVersion,
                                syncTs = syncTs,
                                acc = acc
                            )
                            reader.beginArray()
                            while (reader.hasNext()) {
                                val book = parseBook(reader)
                                computedHadiths += book.hadiths.size
                                importBookIntoCollection(
                                    ctx = colCtx,
                                    bookPayload = book,
                                    bundleSourceVersion = bundleSourceVersion,
                                    syncTs = syncTs,
                                    acc = acc
                                )
                            }
                            reader.endArray()

                            if (meta.totalHadithCount <= 0 && computedHadiths > 0) {
                                database.hadithDao().getCollectionById(colCtx.collectionId)?.let { colEntity ->
                                    database.hadithDao().updateCollection(
                                        colEntity.copy(totalHadithCount = computedHadiths)
                                    )
                                }
                            }
                            if (trackMissingIds) {
                                colCtx.recordMissingIds(acc)
                            }
                        }
                    }
                }
                else -> reader.skipValue()
            }
        }
        reader.endObject()

        val finalSlug = slug?.trim().orEmpty()
        if (finalSlug.isEmpty()) {
            acc.conflicts.add("Skipped collection with empty slug.")
            return null
        }

        if (!sawBooksArray || deferredBooks != null) {
            val meta = buildMeta()
            val syncTs = meta.lastSyncedAtEpochMs ?: bundleGeneratedAtEpochMs
            val booksList = deferredBooks.orEmpty()
            database.withTransaction {
                val colCtx = prepareCollectionContext(
                    colMeta = meta,
                    slug = finalSlug,
                    initialTotalCount = if (meta.totalHadithCount > 0) meta.totalHadithCount else computedHadiths,
                    bundleSourceVersion = bundleSourceVersion,
                    syncTs = syncTs,
                    acc = acc
                )
                for (book in booksList) {
                    importBookIntoCollection(
                        ctx = colCtx,
                        bookPayload = book,
                        bundleSourceVersion = bundleSourceVersion,
                        syncTs = syncTs,
                        acc = acc
                    )
                }
                if (trackMissingIds) {
                    colCtx.recordMissingIds(acc)
                }
            }
        }

        return nameEnglish.ifBlank { finalSlug }
    }

    private suspend fun prepareCollectionContext(
        colMeta: SunnahBundleCollection,
        slug: String,
        initialTotalCount: Int,
        bundleSourceVersion: String,
        syncTs: Long,
        acc: ImportAccumulator
    ): CollectionImportContext {
        val hadithDao = database.hadithDao()
        val gradeDao = database.hadithGradeDao()
        val existingCol = hadithDao.getCollectionBySlug(slug)
        val collectionId: Long

        if (existingCol == null) {
            val newCol = CollectionEntity(
                slug = slug,
                nameEnglish = colMeta.nameEnglish.trim(),
                nameArabic = colMeta.nameArabic?.trim(),
                compiler = null,
                description = HtmlDisplaySanitizer.toPlainText(colMeta.shortIntroEnglish),
                sourceAttribution = colMeta.sourceAttribution.trim(),
                licenseInfo = colMeta.licenseInfo.trim(),
                totalHadithCount = initialTotalCount,
                importedAtEpochMs = syncTs,
                sourceSlug = slug,
                sourceVersion = colMeta.sourceVersion ?: bundleSourceVersion.ifBlank { null },
                shortIntroEnglish = colMeta.shortIntroEnglish,
                shortIntroArabic = colMeta.shortIntroArabic,
                lastSyncedAtEpochMs = syncTs,
                hasBooks = colMeta.hasBooks,
                hasChapters = colMeta.hasChapters,
                totalAvailableHadith = colMeta.totalAvailableHadith
            )
            val insertedId = hadithDao.insertCollectionIgnore(newCol)
            collectionId = if (insertedId != -1L) {
                acc.collectionsInserted++
                insertedId
            } else {
                hadithDao.getCollectionBySlug(slug)?.id
                    ?: error("Failed to resolve collection '$slug' after IGNORE insert.")
            }
        } else {
            collectionId = existingCol.id
            hadithDao.updateCollection(
                existingCol.copy(
                    nameEnglish = colMeta.nameEnglish.trim(),
                    nameArabic = colMeta.nameArabic?.trim() ?: existingCol.nameArabic,
                    description = HtmlDisplaySanitizer.toPlainText(colMeta.shortIntroEnglish)
                        ?: existingCol.description,
                    sourceAttribution = colMeta.sourceAttribution.trim(),
                    licenseInfo = colMeta.licenseInfo.trim(),
                    totalHadithCount = if (initialTotalCount > 0) initialTotalCount else existingCol.totalHadithCount,
                    sourceSlug = slug,
                    sourceVersion = colMeta.sourceVersion ?: bundleSourceVersion.ifBlank { existingCol.sourceVersion },
                    shortIntroEnglish = colMeta.shortIntroEnglish ?: existingCol.shortIntroEnglish,
                    shortIntroArabic = colMeta.shortIntroArabic ?: existingCol.shortIntroArabic,
                    lastSyncedAtEpochMs = syncTs,
                    hasBooks = colMeta.hasBooks ?: existingCol.hasBooks,
                    hasChapters = colMeta.hasChapters ?: existingCol.hasChapters,
                    totalAvailableHadith = colMeta.totalAvailableHadith ?: existingCol.totalAvailableHadith
                )
            )
            acc.collectionsUpdated++
        }

        val existingHadiths = hadithDao.getHadithsForCollectionSnapshot(collectionId)
        val existingIdsBefore = HashSet<Long>(existingHadiths.size.coerceAtLeast(16))
        val byEnUrn = HashMap<Long, HadithEntity>(existingHadiths.size.coerceAtLeast(16))
        val byArUrn = HashMap<Long, HadithEntity>(existingHadiths.size.coerceAtLeast(16))
        val byNaturalKey = HashMap<Pair<Long, String>, HadithEntity>(existingHadiths.size.coerceAtLeast(16))

        for (h in existingHadiths) {
            existingIdsBefore.add(h.id)
            h.englishUrn?.let { byEnUrn.putIfAbsent(it, h) }
            h.arabicUrn?.let { byArUrn.putIfAbsent(it, h) }
            if (h.hadithNumber.isNotEmpty()) {
                byNaturalKey.putIfAbsent(h.bookId to h.hadithNumber, h)
            }
        }

        val existingGradesByHadithId: MutableMap<Long, List<HadithGradeEntity>> =
            if (existingHadiths.isEmpty()) {
                HashMap()
            } else {
                gradeDao.getGradesForCollectionSnapshot(collectionId)
                    .groupBy { it.hadithId }
                    .toMutableMap()
            }

        return CollectionImportContext(
            collectionId = collectionId,
            slug = slug,
            existingIdsBefore = existingIdsBefore,
            byEnUrn = byEnUrn,
            byArUrn = byArUrn,
            byNaturalKey = byNaturalKey,
            existingGradesByHadithId = existingGradesByHadithId
        )
    }

    private suspend fun importBookIntoCollection(
        ctx: CollectionImportContext,
        bookPayload: SunnahBundleBook,
        bundleSourceVersion: String,
        syncTs: Long,
        acc: ImportAccumulator
    ) {
        val hadithDao = database.hadithDao()
        val gradeDao = database.hadithGradeDao()
        val slug = ctx.slug
        val collectionId = ctx.collectionId

        val bookNumber = bookPayload.bookNumber.trim()
        if (bookNumber.isEmpty()) {
            acc.conflicts.add("$slug: skipped book with empty bookNumber.")
            return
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
                acc.booksInserted++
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
            acc.booksUpdated++
        }

        // Chapters for this book (batched inserts & updates)
        val chapterIdBySourceId = HashMap<String, Long>()
        val chapterIdByCanonicalDecimal = HashMap<String, Long>()
        val existingChapterMap = HashMap<String, ChapterEntity>()
        val existingBookChapters = hadithDao.getChaptersForBookSnapshot(collectionId, bookId)
        for (existingCh in existingBookChapters) {
            val existingSrcId = existingCh.sourceChapterId?.trim()?.takeIf { it.isNotEmpty() }
                ?: continue
            existingChapterMap[existingSrcId] = existingCh
            chapterIdBySourceId[existingSrcId] = existingCh.id
            val canonExisting = canonicalDecimal(existingSrcId)
            if (canonExisting != null) {
                val prev = chapterIdByCanonicalDecimal[canonExisting]
                chapterIdByCanonicalDecimal[canonExisting] =
                    if (prev == null || prev == existingCh.id) existingCh.id else AMBIGUOUS_CHAPTER_ID
            }
        }

        if (bookPayload.chapters.isNotEmpty()) {
            val chaptersToInsert = mutableListOf<ChapterEntity>()
            val chaptersToUpdate = mutableListOf<ChapterEntity>()
            val seenNewChapterSrcIds = HashSet<String>()

            for (chPayload in bookPayload.chapters) {
                val srcChapterId = chPayload.sourceChapterId.trim()
                if (srcChapterId.isEmpty()) {
                    acc.conflicts.add("$slug book '$bookNumber': skipped chapter with empty sourceChapterId.")
                    continue
                }
                val primaryNum = chPayload.chapterNumberEnglish?.trim()
                    ?: chPayload.chapterNumberArabic?.trim()
                    ?: srcChapterId
                val cleanTitleEn = HtmlDisplaySanitizer.toPlainText(chPayload.titleEnglish)
                    ?: chPayload.titleEnglish.trim()
                val cleanTitleAr = HtmlDisplaySanitizer.toPlainText(chPayload.titleArabic)
                    ?: chPayload.titleArabic?.trim()

                val existingChapter = existingChapterMap[srcChapterId]
                if (existingChapter == null && seenNewChapterSrcIds.add(srcChapterId)) {
                    chaptersToInsert.add(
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
                } else if (existingChapter != null) {
                    chaptersToUpdate.add(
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
                }
            }

            if (chaptersToInsert.isNotEmpty()) {
                val insertedChIds = hadithDao.insertChaptersIgnore(chaptersToInsert)
                for (i in chaptersToInsert.indices) {
                    val chEntity = chaptersToInsert[i]
                    val srcId = chEntity.sourceChapterId ?: continue
                    val rawId = insertedChIds[i]
                    val chId = if (rawId != -1L) {
                        acc.chaptersInserted++
                        rawId
                    } else {
                        hadithDao.getChapterBySourceId(collectionId, bookId, srcId)?.id
                            ?: error("Failed to resolve chapter '$slug:$bookNumber:$srcId'.")
                    }
                    chapterIdBySourceId[srcId] = chId
                    val canonChId = canonicalDecimal(srcId)
                    if (canonChId != null) {
                        val existingCanon = chapterIdByCanonicalDecimal[canonChId]
                        chapterIdByCanonicalDecimal[canonChId] =
                            if (existingCanon == null || existingCanon == chId) chId else AMBIGUOUS_CHAPTER_ID
                    }
                }
            }

            if (chaptersToUpdate.isNotEmpty()) {
                hadithDao.updateChapters(chaptersToUpdate)
                acc.chaptersUpdated += chaptersToUpdate.size
            }
        }

        // Hadiths + Grades (batched inserts & updates)
        val pendingInserts = mutableListOf<PendingHadithInsert>()
        val pendingUpdates = mutableListOf<HadithEntity>()
        val pendingEnUrns = HashSet<Long>()
        val pendingArUrns = HashSet<Long>()
        val pendingNaturalKeys = HashSet<Pair<Long, String>>()

        suspend fun flushPendingInserts() {
            if (pendingInserts.isEmpty()) return
            val entities = pendingInserts.map { it.entity }
            val insertedIds = hadithDao.insertHadithsIgnore(entities)
            val batchGrades = mutableListOf<HadithGradeEntity>()

            for (i in pendingInserts.indices) {
                val item = pendingInserts[i]
                val rawId = insertedIds[i]
                val targetId = if (rawId != -1L) {
                    acc.hadithsInserted++
                    rawId
                } else {
                    val h = item.entity
                    val hasUrn = h.englishUrn != null || h.arabicUrn != null
                    if (hasUrn) {
                        hadithDao.getHadithByUrn(collectionId, h.englishUrn, h.arabicUrn)?.id
                    } else {
                        hadithDao.getHadithByNaturalKey(collectionId, bookId, h.hadithNumber)?.id
                    } ?: error("Failed to resolve hadith '$slug:$bookNumber:${h.hadithNumber}'.")
                }

                val savedEntity = item.entity.copy(id = targetId)
                ctx.registerHadith(savedEntity)
                ctx.seenIdsInBundle.add(targetId)

                val gradeEntities = item.grades.mapIndexed { idx, g ->
                    HadithGradeEntity(
                        hadithId = targetId,
                        lang = g.lang.trim(),
                        gradedBy = g.gradedBy.trim(),
                        grade = g.grade.trim(),
                        sourceProvenance = g.sourceProvenance?.trim() ?: item.provenance,
                        sortOrder = if (g.sortOrder >= 0) g.sortOrder else idx
                    )
                }
                if (rawId != -1L) {
                    batchGrades.addAll(gradeEntities)
                    ctx.existingGradesByHadithId[targetId] = gradeEntities
                    acc.gradesWritten += gradeEntities.size
                } else {
                    gradeDao.replaceGradesForHadith(targetId, gradeEntities)
                    ctx.existingGradesByHadithId[targetId] = gradeEntities
                    acc.gradesWritten += gradeEntities.size
                }
            }

            if (batchGrades.isNotEmpty()) {
                for (chunk in batchGrades.chunked(500)) {
                    gradeDao.insertGradesIgnore(chunk)
                }
            }

            pendingInserts.clear()
            pendingEnUrns.clear()
            pendingArUrns.clear()
            pendingNaturalKeys.clear()
        }

        for (hPayload in bookPayload.hadiths) {
            val hadithNumber = hPayload.hadithNumber.trim()
            val hasIncomingUrn = hPayload.englishUrn != null || hPayload.arabicUrn != null
            if (hadithNumber.isEmpty() && !hasIncomingUrn) {
                acc.conflicts.add("$slug book '$bookNumber': skipped unidentifiable hadith missing both hadithNumber and URN.")
                continue
            }
            if (hadithNumber.isEmpty()) {
                acc.warnings.add(
                    "$slug book '$bookNumber': preserved hadith with empty hadithNumber via URN " +
                        "(en=${hPayload.englishUrn}, ar=${hPayload.arabicUrn}); no synthetic number invented."
                )
            }

            // Ensure in-book collisions against pending inserts see committed IDs
            val hitsPendingEn = hPayload.englishUrn != null && hPayload.englishUrn in pendingEnUrns
            val hitsPendingAr = hPayload.arabicUrn != null && hPayload.arabicUrn in pendingArUrns
            val hitsPendingNat = hadithNumber.isNotEmpty() && (bookId to hadithNumber) in pendingNaturalKeys
            if (hitsPendingEn || hitsPendingAr || hitsPendingNat || pendingInserts.size >= INSERT_BATCH_SIZE) {
                flushPendingInserts()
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
                            acc.warnings.add(
                                "$slug book '$bookNumber' hadith '${hadithNumber.ifEmpty { "urn:${hPayload.englishUrn ?: hPayload.arabicUrn}" }}': " +
                                    "sourceChapterId '$srcChId' linked via exact decimal equivalence; raw sourceChapterId preserved."
                            )
                            canonMapped
                        }
                        canonSrcCh == "0" -> {
                            acc.warnings.add(
                                "$slug book '$bookNumber' hadith '${hadithNumber.ifEmpty { "urn:${hPayload.englishUrn ?: hPayload.arabicUrn}" }}': " +
                                    "sentinel sourceChapterId '$srcChId' stored unlinked; raw sourceChapterId preserved."
                            )
                            null
                        }
                        chapterIdBySourceId.isEmpty() && bookPayload.chapters.isEmpty() -> {
                            acc.warnings.add(
                                "$slug book '$bookNumber' hadith '${hadithNumber.ifEmpty { "urn:${hPayload.englishUrn ?: hPayload.arabicUrn}" }}': " +
                                    "chapterless book has zero chapter records; stored directly under book with raw sourceChapterId '$srcChId' preserved."
                            )
                            null
                        }
                        else -> {
                            acc.warnings.add(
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
                ?: "Sunnah.com API v1 ($bundleSourceVersion)"

            // URN-first lookup when URNs exist so distinct narrations sharing a displayed
            // hadithNumber never overwrite each other.
            var existingHadith: HadithEntity? = null
            if (hasIncomingUrn) {
                val urnMatch = hPayload.englishUrn?.let { ctx.byEnUrn[it] }
                    ?: hPayload.arabicUrn?.let { ctx.byArUrn[it] }
                if (urnMatch != null) {
                    if (hasConflictingUrn(urnMatch, hPayload.englishUrn, hPayload.arabicUrn)) {
                        acc.conflicts.add(
                            "$slug book '$bookNumber': partial URN conflict for existing id=${urnMatch.id} " +
                                "(existing en=${urnMatch.englishUrn}, ar=${urnMatch.arabicUrn}; " +
                                "incoming en=${hPayload.englishUrn}, ar=${hPayload.arabicUrn}); preserved both records."
                        )
                    } else {
                        if (urnMatch.hadithNumber != hadithNumber) {
                            acc.conflicts.add(
                                "$slug: matched hadith via URN (existing id=${urnMatch.id}, " +
                                    "old=${urnMatch.hadithNumber}, new=$hadithNumber); preserved existing id."
                            )
                        }
                        existingHadith = urnMatch
                    }
                }
            }
            if (existingHadith == null && hadithNumber.isNotEmpty()) {
                val natMatch = ctx.byNaturalKey[bookId to hadithNumber]
                if (natMatch != null) {
                    val natHasUrn = natMatch.englishUrn != null || natMatch.arabicUrn != null
                    if (!hasIncomingUrn || !natHasUrn) {
                        existingHadith = natMatch
                    } else {
                        acc.warnings.add(
                            "$slug book '$bookNumber' hadith '$hadithNumber': distinct record with " +
                                "en_urn=${hPayload.englishUrn}, ar_urn=${hPayload.arabicUrn} kept separate from id=${natMatch.id} " +
                                "(en_urn=${natMatch.englishUrn}, ar_urn=${natMatch.arabicUrn})."
                        )
                    }
                }
            }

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
                pendingInserts.add(PendingHadithInsert(newEntity, hPayload.grades, provenance))
                hPayload.englishUrn?.let { pendingEnUrns.add(it) }
                hPayload.arabicUrn?.let { pendingArUrns.add(it) }
                if (hadithNumber.isNotEmpty()) {
                    pendingNaturalKeys.add(bookId to hadithNumber)
                }
            } else {
                val targetHadithId = existingHadith.id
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
                    pendingUpdates.add(updatedEntity)
                    ctx.registerHadith(updatedEntity)
                    acc.hadithsUpdated++
                } else {
                    acc.hadithsUnchanged++
                }
                ctx.seenIdsInBundle.add(targetHadithId)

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
                val existingGrades = ctx.existingGradesByHadithId[targetHadithId].orEmpty()
                if (!gradesEqual(existingGrades, gradeEntities)) {
                    gradeDao.replaceGradesForHadith(targetHadithId, gradeEntities)
                    ctx.existingGradesByHadithId[targetHadithId] = gradeEntities
                }
                acc.gradesWritten += gradeEntities.size
            }
        }

        flushPendingInserts()
        if (pendingUpdates.isNotEmpty()) {
            hadithDao.updateHadiths(pendingUpdates)
        }
    }

    private fun gradesEqual(
        existing: List<HadithGradeEntity>,
        incoming: List<HadithGradeEntity>
    ): Boolean {
        if (existing.size != incoming.size) return false
        for (i in existing.indices) {
            val a = existing[i]
            val b = incoming[i]
            if (a.lang != b.lang ||
                a.gradedBy != b.gradedBy ||
                a.grade != b.grade ||
                a.sourceProvenance != b.sourceProvenance ||
                a.sortOrder != b.sortOrder
            ) {
                return false
            }
        }
        return true
    }

    private fun validateHeaderFields(format: String, schemaVersion: Int) {
        require(format == "sunnah_bundle") {
            "Unsupported bundle format '$format'. Expected 'sunnah_bundle'."
        }
        require(schemaVersion == 1) {
            "Unsupported Sunnah bundle schemaVersion $schemaVersion. Expected 1."
        }
    }

    private fun parseCountsCollectionTotal(reader: JsonReader): Int? {
        if (reader.peek() == JsonToken.NULL) {
            reader.nextNull()
            return null
        }
        var collectionsCount: Int? = null
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "collections" -> collectionsCount = reader.nextIntOrNull()
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        return collectionsCount
    }

    private fun parseBook(reader: JsonReader): SunnahBundleBook {
        var bookNumber = ""
        var titleEnglish = ""
        var titleArabic: String? = null
        var hadithStartNumber: Int? = null
        var hadithEndNumber: Int? = null
        var numberOfHadith: Int? = null
        var sortOrder = 0
        val chapters = mutableListOf<SunnahBundleChapter>()
        val hadiths = mutableListOf<SunnahBundleHadith>()

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "bookNumber" -> bookNumber = reader.nextStringOrNull().orEmpty()
                "titleEnglish" -> titleEnglish = reader.nextStringOrNull().orEmpty()
                "titleArabic" -> titleArabic = reader.nextStringOrNull()
                "hadithStartNumber" -> hadithStartNumber = reader.nextIntOrNull()
                "hadithEndNumber" -> hadithEndNumber = reader.nextIntOrNull()
                "numberOfHadith" -> numberOfHadith = reader.nextIntOrNull()
                "sortOrder" -> sortOrder = reader.nextIntOrNull() ?: 0
                "chapters" -> {
                    if (reader.peek() == JsonToken.NULL) {
                        reader.nextNull()
                    } else {
                        reader.beginArray()
                        while (reader.hasNext()) {
                            chapters.add(parseChapter(reader))
                        }
                        reader.endArray()
                    }
                }
                "hadiths" -> {
                    if (reader.peek() == JsonToken.NULL) {
                        reader.nextNull()
                    } else {
                        reader.beginArray()
                        while (reader.hasNext()) {
                            hadiths.add(parseHadith(reader))
                        }
                        reader.endArray()
                    }
                }
                else -> reader.skipValue()
            }
        }
        reader.endObject()

        return SunnahBundleBook(
            bookNumber = bookNumber,
            titleEnglish = titleEnglish,
            titleArabic = titleArabic,
            hadithStartNumber = hadithStartNumber,
            hadithEndNumber = hadithEndNumber,
            numberOfHadith = numberOfHadith,
            sortOrder = sortOrder,
            chapters = chapters,
            hadiths = hadiths
        )
    }

    private fun parseChapter(reader: JsonReader): SunnahBundleChapter {
        var sourceChapterId = ""
        var chapterNumberEnglish: String? = null
        var chapterNumberArabic: String? = null
        var titleEnglish = ""
        var titleArabic: String? = null
        var introEnglish: String? = null
        var introArabic: String? = null
        var endingEnglish: String? = null
        var endingArabic: String? = null
        var sortOrder = 0

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "sourceChapterId" -> sourceChapterId = reader.nextStringOrNull().orEmpty()
                "chapterNumberEnglish" -> chapterNumberEnglish = reader.nextStringOrNull()
                "chapterNumberArabic" -> chapterNumberArabic = reader.nextStringOrNull()
                "titleEnglish" -> titleEnglish = reader.nextStringOrNull().orEmpty()
                "titleArabic" -> titleArabic = reader.nextStringOrNull()
                "introEnglish" -> introEnglish = reader.nextStringOrNull()
                "introArabic" -> introArabic = reader.nextStringOrNull()
                "endingEnglish" -> endingEnglish = reader.nextStringOrNull()
                "endingArabic" -> endingArabic = reader.nextStringOrNull()
                "sortOrder" -> sortOrder = reader.nextIntOrNull() ?: 0
                else -> reader.skipValue()
            }
        }
        reader.endObject()

        return SunnahBundleChapter(
            sourceChapterId = sourceChapterId,
            chapterNumberEnglish = chapterNumberEnglish,
            chapterNumberArabic = chapterNumberArabic,
            titleEnglish = titleEnglish,
            titleArabic = titleArabic,
            introEnglish = introEnglish,
            introArabic = introArabic,
            endingEnglish = endingEnglish,
            endingArabic = endingArabic,
            sortOrder = sortOrder
        )
    }

    private fun parseHadith(reader: JsonReader): SunnahBundleHadith {
        var hadithNumber = ""
        var sourceChapterId: String? = null
        var collectionReference: String? = null
        var englishUrn: Long? = null
        var arabicUrn: Long? = null
        var rawArabicBody: String? = null
        var rawEnglishBody: String? = null
        var sourceUrl: String? = null
        var sourceProvenance: String? = null
        var sortOrder = 0
        var grades: List<SunnahBundleGrade> = emptyList()

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "hadithNumber" -> hadithNumber = reader.nextStringOrNull().orEmpty()
                "sourceChapterId" -> sourceChapterId = reader.nextStringOrNull()
                "collectionReference" -> collectionReference = reader.nextStringOrNull()
                "englishUrn" -> englishUrn = reader.nextLongOrNull()
                "arabicUrn" -> arabicUrn = reader.nextLongOrNull()
                "rawArabicBody" -> rawArabicBody = reader.nextStringOrNull()
                "rawEnglishBody" -> rawEnglishBody = reader.nextStringOrNull()
                "sourceUrl" -> sourceUrl = reader.nextStringOrNull()
                "sourceProvenance" -> sourceProvenance = reader.nextStringOrNull()
                "sortOrder" -> sortOrder = reader.nextIntOrNull() ?: 0
                "grades" -> {
                    if (reader.peek() == JsonToken.NULL) {
                        reader.nextNull()
                    } else {
                        val list = mutableListOf<SunnahBundleGrade>()
                        reader.beginArray()
                        while (reader.hasNext()) {
                            list.add(parseGrade(reader))
                        }
                        reader.endArray()
                        grades = list
                    }
                }
                else -> reader.skipValue()
            }
        }
        reader.endObject()

        return SunnahBundleHadith(
            hadithNumber = hadithNumber,
            sourceChapterId = sourceChapterId,
            collectionReference = collectionReference,
            englishUrn = englishUrn,
            arabicUrn = arabicUrn,
            rawArabicBody = rawArabicBody,
            rawEnglishBody = rawEnglishBody,
            sourceUrl = sourceUrl,
            sourceProvenance = sourceProvenance,
            sortOrder = sortOrder,
            grades = grades
        )
    }

    private fun parseGrade(reader: JsonReader): SunnahBundleGrade {
        var lang = ""
        var gradedBy = ""
        var grade = ""
        var sourceProvenance: String? = null
        var sortOrder = 0

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "lang" -> lang = reader.nextStringOrNull().orEmpty()
                "gradedBy" -> gradedBy = reader.nextStringOrNull().orEmpty()
                "grade" -> grade = reader.nextStringOrNull().orEmpty()
                "sourceProvenance" -> sourceProvenance = reader.nextStringOrNull()
                "sortOrder" -> sortOrder = reader.nextIntOrNull() ?: 0
                else -> reader.skipValue()
            }
        }
        reader.endObject()

        return SunnahBundleGrade(
            lang = lang,
            gradedBy = gradedBy,
            grade = grade,
            sourceProvenance = sourceProvenance,
            sortOrder = sortOrder
        )
    }

    private fun JsonReader.nextStringOrNull(): String? = when (peek()) {
        JsonToken.NULL -> {
            nextNull()
            null
        }
        JsonToken.BOOLEAN -> nextBoolean().toString()
        else -> nextString()
    }

    private fun JsonReader.nextIntOrNull(): Int? = when (peek()) {
        JsonToken.NULL -> {
            nextNull()
            null
        }
        JsonToken.STRING -> nextString().trim().toIntOrNull()
        else -> nextInt()
    }

    private fun JsonReader.nextLongOrNull(): Long? = when (peek()) {
        JsonToken.NULL -> {
            nextNull()
            null
        }
        JsonToken.STRING -> nextString().trim().toLongOrNull()
        else -> nextLong()
    }

    private fun JsonReader.nextBooleanOrNull(): Boolean? = when (peek()) {
        JsonToken.NULL -> {
            nextNull()
            null
        }
        JsonToken.STRING -> nextString().toBooleanStrictOrNull()
        else -> nextBoolean()
    }

    private fun isGzipStream(stream: BufferedInputStream): Boolean {
        stream.mark(2)
        val b1 = stream.read()
        val b2 = stream.read()
        stream.reset()
        return b1 == 0x1f && b2 == 0x8b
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

    private class ImportAccumulator {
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

        fun toReport(sourceVersion: String): SunnahRefreshReport = SunnahRefreshReport(
            sourceVersion = sourceVersion,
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

    private class CollectionImportContext(
        val collectionId: Long,
        val slug: String,
        val existingIdsBefore: HashSet<Long>,
        val byEnUrn: HashMap<Long, HadithEntity>,
        val byArUrn: HashMap<Long, HadithEntity>,
        val byNaturalKey: HashMap<Pair<Long, String>, HadithEntity>,
        val existingGradesByHadithId: MutableMap<Long, List<HadithGradeEntity>>
    ) {
        val seenIdsInBundle = HashSet<Long>()

        fun registerHadith(entity: HadithEntity) {
            entity.englishUrn?.let { byEnUrn[it] = entity }
            entity.arabicUrn?.let { byArUrn[it] = entity }
            if (entity.hadithNumber.isNotEmpty()) {
                byNaturalKey[entity.bookId to entity.hadithNumber] = entity
            }
        }

        fun recordMissingIds(acc: ImportAccumulator) {
            for (oldId in existingIdsBefore) {
                if (oldId !in seenIdsInBundle) {
                    acc.missingIds.add(oldId)
                }
            }
        }
    }

    private data class PendingHadithInsert(
        val entity: HadithEntity,
        val grades: List<SunnahBundleGrade>,
        val provenance: String
    )

    companion object {
        private const val AMBIGUOUS_CHAPTER_ID = -1L
        private const val INSERT_BATCH_SIZE = 250
    }
}
