package com.sadaqahapps.hadithlibrary.data.jamii.importengine

import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiImportBatchEntity
import com.sadaqahapps.hadithlibrary.data.local.model.JamiiImportStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.Reader
import java.io.StringReader
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Coordinates chunked, resumable, incremental bulk imports for the Al-Jāmiʿ narrator database.
 *
 * - Processes local JSON / JSONL streams in bounded batches (no full-file RAM buffering).
 * - Persists batch history and resume cursors in `jamii_import_batches` after every batch.
 * - Isolates malformed lines and invalid records into [JamiiImportReport.errors] without
 *   aborting or losing successfully committed records.
 * - Emits live progress updates via [progress] `StateFlow`.
 * - Never performs network calls, scraping, or modifications to Hadith-KG (`kg_*`) tables.
 */
class JamiiImportCoordinator(
    private val repository: JamiiImportRepository,
    private val parser: JamiiImportParser = JamiiImportParser(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val _progress = MutableStateFlow(JamiiImportProgress())
    val progress: StateFlow<JamiiImportProgress> = _progress.asStateFlow()

    private val cancelRequested = AtomicBoolean(false)

    fun observeImportHistory(): Flow<List<JamiiImportBatchEntity>> =
        repository.observeImportHistory()

    fun requestCancel() {
        cancelRequested.set(true)
    }

    suspend fun importFile(
        file: File,
        options: JamiiImportOptions
    ): JamiiImportReport = withContext(ioDispatcher) {
        val resolvedChecksum = options.sourceChecksumSha256 ?: JamiiImportParser.computeFileSha256(file)
        val resolvedFormat = when (options.format) {
            JamiiImportFormat.AUTO -> JamiiImportParser.inferFormatFromFileName(file.name)
            else -> options.format
        }
        val effectiveOptions = options.copy(
            sourceChecksumSha256 = resolvedChecksum,
            format = resolvedFormat
        )
        file.bufferedReader(Charsets.UTF_8).use { reader ->
            runImport(reader, effectiveOptions)
        }
    }

    /**
     * Resumes a dataset import from the `resumeCursor` stored in its latest import batch row.
     * If no prior cursor exists, begins from record 0.
     */
    suspend fun resumeFile(
        file: File,
        datasetIdentifier: String,
        datasetVersion: String? = null,
        batchSize: Int = JamiiImportOptions.DEFAULT_BATCH_SIZE,
        format: JamiiImportFormat = JamiiImportFormat.AUTO,
        stopAfterRecords: Long? = null
    ): JamiiImportReport = withContext(ioDispatcher) {
        val latest = repository.getLatestImportBatch(datasetIdentifier)
        val resumeCursor = if (latest != null && latest.status != JamiiImportStatus.COMPLETED) {
            latest.resumeCursor
        } else {
            null
        }
        importFile(
            file = file,
            options = JamiiImportOptions(
                datasetIdentifier = datasetIdentifier,
                datasetVersion = datasetVersion ?: latest?.datasetVersion,
                batchSize = batchSize,
                resumeFromCursor = resumeCursor,
                format = format,
                stopAfterRecords = stopAfterRecords
            )
        )
    }

    suspend fun importString(
        content: String,
        options: JamiiImportOptions
    ): JamiiImportReport = withContext(ioDispatcher) {
        StringReader(content).use { reader ->
            runImport(reader, options)
        }
    }

    suspend fun importReader(
        reader: Reader,
        options: JamiiImportOptions
    ): JamiiImportReport = withContext(ioDispatcher) {
        runImport(reader, options)
    }

    private suspend fun runImport(
        reader: Reader,
        options: JamiiImportOptions
    ): JamiiImportReport {
        cancelRequested.set(false)
        val startMs = System.currentTimeMillis()
        val startIndex = parseCursorToStartIndex(options.resumeFromCursor)
        val batchId = repository.startImportBatch(
            datasetIdentifier = options.datasetIdentifier,
            datasetVersion = options.datasetVersion,
            sourceChecksumSha256 = options.sourceChecksumSha256,
            initialResumeCursor = options.resumeFromCursor,
            startedAtEpochMs = startMs
        )

        var processedThisRun = 0L
        var narratorsInserted = 0
        var narratorsUpdated = 0
        var narratorsSkipped = 0
        var childRecordsInserted = 0
        var duplicatesSkipped = 0
        val errors = mutableListOf<JamiiRecordError>()
        var nextCursorIndex = startIndex
        var stoppedEarly = false
        var wasCancelled = false
        val pendingChunk = ArrayList<JamiiParsedItem.ValidRecord>(options.batchSize)
        val callerContext = currentCoroutineContext()

        _progress.value = JamiiImportProgress(
            isRunning = true,
            batchId = batchId,
            datasetIdentifier = options.datasetIdentifier,
            status = JamiiImportStatus.IN_PROGRESS,
            lastCursor = formatCursor(nextCursorIndex),
            message = if (startIndex > 0L) "Resuming import from record $startIndex" else "Starting import"
        )

        suspend fun flushChunk() {
            if (pendingChunk.isEmpty()) return
            val chunkResult = repository.commitBatch(
                batchId = batchId,
                datasetIdentifier = options.datasetIdentifier,
                items = pendingChunk
            )
            pendingChunk.clear()
            narratorsInserted += chunkResult.narratorsInserted
            narratorsUpdated += chunkResult.narratorsUpdated
            narratorsSkipped += chunkResult.narratorsSkipped
            childRecordsInserted += chunkResult.childRecordsInserted
            duplicatesSkipped += chunkResult.duplicatesSkipped
            errors.addAll(chunkResult.errors)

            val cursor = formatCursor(nextCursorIndex)
            repository.updateImportBatch(
                batchId = batchId,
                status = JamiiImportStatus.IN_PROGRESS,
                resumeCursor = cursor,
                narratorsInserted = narratorsInserted,
                narratorsUpdated = narratorsUpdated,
                narratorsSkipped = narratorsSkipped,
                childRecordsInserted = childRecordsInserted,
                duplicatesSkipped = duplicatesSkipped
            )
            _progress.value = JamiiImportProgress(
                isRunning = true,
                batchId = batchId,
                datasetIdentifier = options.datasetIdentifier,
                status = JamiiImportStatus.IN_PROGRESS,
                processedRecords = processedThisRun,
                narratorsInserted = narratorsInserted,
                narratorsUpdated = narratorsUpdated,
                narratorsSkipped = narratorsSkipped,
                childRecordsInserted = childRecordsInserted,
                duplicatesSkipped = duplicatesSkipped,
                failedRecords = errors.size,
                lastCursor = cursor
            )
        }

        try {
            parser.parseReader(reader, options.format) { item ->
                if (cancelRequested.get() || !callerContext.isActive) {
                    wasCancelled = true
                    return@parseReader false
                }
                if (item.recordIndex < startIndex) {
                    return@parseReader true
                }
                val limit = options.stopAfterRecords
                if (limit != null && processedThisRun >= limit) {
                    stoppedEarly = true
                    return@parseReader false
                }

                processedThisRun++
                nextCursorIndex = item.recordIndex + 1L

                when (item) {
                    is JamiiParsedItem.ParseFailure -> {
                        errors.add(item.error)
                    }
                    is JamiiParsedItem.ValidRecord -> {
                        pendingChunk.add(item)
                        if (pendingChunk.size >= options.batchSize) {
                            flushChunk()
                        }
                    }
                }
                true
            }

            if (pendingChunk.isNotEmpty()) {
                flushChunk()
            }
        } catch (cancelEx: CancellationException) {
            wasCancelled = true
            val cursor = formatCursor(nextCursorIndex)
            repository.updateImportBatch(
                batchId = batchId,
                status = JamiiImportStatus.PARTIAL,
                resumeCursor = cursor,
                narratorsInserted = narratorsInserted,
                narratorsUpdated = narratorsUpdated,
                narratorsSkipped = narratorsSkipped,
                childRecordsInserted = childRecordsInserted,
                duplicatesSkipped = duplicatesSkipped,
                errorMessage = "Import cancelled; resumable from $cursor",
                completedAtEpochMs = System.currentTimeMillis()
            )
            _progress.value = JamiiImportProgress(
                isRunning = false,
                batchId = batchId,
                datasetIdentifier = options.datasetIdentifier,
                status = JamiiImportStatus.PARTIAL,
                processedRecords = processedThisRun,
                narratorsInserted = narratorsInserted,
                narratorsUpdated = narratorsUpdated,
                narratorsSkipped = narratorsSkipped,
                childRecordsInserted = childRecordsInserted,
                duplicatesSkipped = duplicatesSkipped,
                failedRecords = errors.size,
                lastCursor = cursor,
                message = "Import cancelled"
            )
            throw cancelEx
        } catch (ex: Exception) {
            val cursor = formatCursor(nextCursorIndex)
            errors.add(
                JamiiRecordError(
                    recordIndex = nextCursorIndex,
                    stage = JamiiErrorStage.PERSISTENCE,
                    reason = ex.message ?: ex::class.java.simpleName
                )
            )
            val status = if (narratorsInserted > 0 || narratorsUpdated > 0 || childRecordsInserted > 0) {
                JamiiImportStatus.PARTIAL
            } else {
                JamiiImportStatus.FAILED
            }
            val completedAt = System.currentTimeMillis()
            repository.updateImportBatch(
                batchId = batchId,
                status = status,
                resumeCursor = cursor,
                narratorsInserted = narratorsInserted,
                narratorsUpdated = narratorsUpdated,
                narratorsSkipped = narratorsSkipped,
                childRecordsInserted = childRecordsInserted,
                duplicatesSkipped = duplicatesSkipped,
                errorMessage = ex.message ?: ex::class.java.simpleName,
                completedAtEpochMs = completedAt
            )
            _progress.value = JamiiImportProgress(
                isRunning = false,
                batchId = batchId,
                datasetIdentifier = options.datasetIdentifier,
                status = status,
                processedRecords = processedThisRun,
                narratorsInserted = narratorsInserted,
                narratorsUpdated = narratorsUpdated,
                narratorsSkipped = narratorsSkipped,
                childRecordsInserted = childRecordsInserted,
                duplicatesSkipped = duplicatesSkipped,
                failedRecords = errors.size,
                lastCursor = cursor,
                message = ex.message
            )
            return JamiiImportReport(
                batchId = batchId,
                datasetIdentifier = options.datasetIdentifier,
                status = status,
                processedRecords = processedThisRun,
                narratorsInserted = narratorsInserted,
                narratorsUpdated = narratorsUpdated,
                narratorsSkipped = narratorsSkipped,
                childRecordsInserted = childRecordsInserted,
                duplicatesSkipped = duplicatesSkipped,
                failedRecords = errors.size,
                resumeCursor = cursor,
                errors = errors.toList(),
                durationMs = completedAt - startMs,
                cancelled = false
            )
        }

        val completedAt = System.currentTimeMillis()
        val anyDataHandled =
            narratorsInserted > 0 || narratorsUpdated > 0 || narratorsSkipped > 0 || childRecordsInserted > 0
        val finalStatus = when {
            wasCancelled || stoppedEarly -> JamiiImportStatus.PARTIAL
            errors.isEmpty() -> JamiiImportStatus.COMPLETED
            anyDataHandled -> JamiiImportStatus.PARTIAL
            else -> JamiiImportStatus.FAILED
        }
        val finalCursor = if (finalStatus == JamiiImportStatus.COMPLETED) {
            null
        } else {
            formatCursor(nextCursorIndex)
        }
        val summaryError = errors.firstOrNull()?.let { first ->
            "${errors.size} error(s); first at record ${first.recordIndex}: ${first.reason}"
        }

        repository.updateImportBatch(
            batchId = batchId,
            status = finalStatus,
            resumeCursor = finalCursor,
            narratorsInserted = narratorsInserted,
            narratorsUpdated = narratorsUpdated,
            narratorsSkipped = narratorsSkipped,
            childRecordsInserted = childRecordsInserted,
            duplicatesSkipped = duplicatesSkipped,
            errorMessage = summaryError,
            completedAtEpochMs = completedAt
        )

        _progress.value = JamiiImportProgress(
            isRunning = false,
            batchId = batchId,
            datasetIdentifier = options.datasetIdentifier,
            status = finalStatus,
            processedRecords = processedThisRun,
            narratorsInserted = narratorsInserted,
            narratorsUpdated = narratorsUpdated,
            narratorsSkipped = narratorsSkipped,
            childRecordsInserted = childRecordsInserted,
            duplicatesSkipped = duplicatesSkipped,
            failedRecords = errors.size,
            lastCursor = finalCursor,
            message = when {
                wasCancelled -> "Import cancelled; resumable from $finalCursor"
                stoppedEarly -> "Import paused after $processedThisRun records; resumable from $finalCursor"
                errors.isNotEmpty() -> summaryError
                else -> "Import completed"
            }
        )

        return JamiiImportReport(
            batchId = batchId,
            datasetIdentifier = options.datasetIdentifier,
            status = finalStatus,
            processedRecords = processedThisRun,
            narratorsInserted = narratorsInserted,
            narratorsUpdated = narratorsUpdated,
            narratorsSkipped = narratorsSkipped,
            childRecordsInserted = childRecordsInserted,
            duplicatesSkipped = duplicatesSkipped,
            failedRecords = errors.size,
            resumeCursor = finalCursor,
            errors = errors.toList(),
            durationMs = completedAt - startMs,
            cancelled = wasCancelled
        )
    }

    companion object {
        private const val CURSOR_PREFIX = "record:"

        fun formatCursor(nextRecordIndex: Long): String = "$CURSOR_PREFIX$nextRecordIndex"

        fun parseCursorToStartIndex(cursor: String?): Long {
            if (cursor.isNullOrBlank()) return 0L
            val trimmed = cursor.trim()
            val numeric = if (trimmed.startsWith(CURSOR_PREFIX)) {
                trimmed.removePrefix(CURSOR_PREFIX)
            } else {
                trimmed
            }
            return numeric.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
        }
    }
}
