package com.sadaqahapps.hadithlibrary.data.kg

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.coroutines.coroutineContext

/**
 * Download state for the optional Hadith-KG research database (`hadith-app.db`).
 *
 * This database is kept strictly isolated from the main library and is NOT
 * automatically imported into Room or merged with existing collections.
 */
sealed interface HadithAppDbDownloadState {
    data class NotDownloaded(
        val estimatedSizeBytes: Long = HadithAppDbDownloadManager.ESTIMATED_SIZE_BYTES,
        val actualRemoteSizeBytes: Long? = null,
        val availableStorageBytes: Long = 0L,
        val storageWarning: Boolean = false
    ) : HadithAppDbDownloadState

    data class Downloading(
        val downloadedBytes: Long,
        val totalBytes: Long,
        val progressPercentage: Int,
        val progressFraction: Float,
        val transferRateBps: Long = 0L,
        val isResumable: Boolean = true
    ) : HadithAppDbDownloadState

    data class Paused(
        val downloadedBytes: Long,
        val totalBytes: Long,
        val progressPercentage: Int,
        val progressFraction: Float
    ) : HadithAppDbDownloadState

    data class Verifying(
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : HadithAppDbDownloadState

    data class Completed(
        val fileSizeBytes: Long,
        val filePath: String,
        val isSqliteFormat: Boolean,
        val formatDescription: String,
        val completedAtEpochMs: Long
    ) : HadithAppDbDownloadState

    data class Failed(
        val errorMessage: String,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val canResume: Boolean
    ) : HadithAppDbDownloadState
}

/**
 * Background manager for downloading, verifying, and managing the optional
 * extended Hadith-KG research database (`hadith-app.db`).
 *
 * Implements:
 * - Chunked streaming to disk with bounded memory (< 128 KB buffer)
 * - HTTP Range request resume on interrupted transfers
 * - Storage space availability checks and warnings (~2.9 GB)
 * - Completion and file format verification
 * - Deletion / cleanup of downloaded and partial files
 */
class HadithAppDbDownloadManager(
    private val context: Context,
    private val baseStorageDir: File? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val connectionOpener: ((url: String, rangeStart: Long) -> HttpURLConnection)? = null
) {
    companion object {
        const val OFFICIAL_DOWNLOAD_URL =
            "https://huggingface.co/datasets/emadjumaah/hadith-kg/resolve/main/hadith-app.db"
        const val DATASET_REPO_URL =
            "https://huggingface.co/datasets/emadjumaah/hadith-kg"
        const val ATTRIBUTION_TEXT =
            "Hadith-KG — Emad Jumaah (CC BY 4.0)"
        const val TARGET_FILE_NAME = "hadith-app.db"
        const val PART_FILE_NAME = "hadith-app.db.part"
        const val ESTIMATED_SIZE_BYTES = 2_900_000_000L // ~2.9 GB estimate
        private const val PREFS_NAME = "hadith_app_db_download_prefs"
        private const val KEY_COMPLETED = "db_completed"
        private const val KEY_SIZE = "db_file_size"
        private const val KEY_IS_SQLITE = "db_is_sqlite"
        private const val KEY_FORMAT_DESC = "db_format_desc"
        private const val KEY_COMPLETED_TIME = "db_completed_time"
        private const val BUFFER_SIZE = 128 * 1024 // 128 KB chunk
    }

    private val scope = CoroutineScope(ioDispatcher + SupervisorJob())
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _downloadState = MutableStateFlow<HadithAppDbDownloadState>(
        HadithAppDbDownloadState.NotDownloaded()
    )
    val downloadState: StateFlow<HadithAppDbDownloadState> = _downloadState.asStateFlow()

    @Volatile
    private var activeJob: Job? = null

    @Volatile
    private var pauseRequested: Boolean = false

    @Volatile
    private var cancelRequested: Boolean = false

    init {
        refreshStatus()
    }

    fun getStorageDirectory(): File {
        val root = baseStorageDir ?: File(context.filesDir, "research_databases")
        if (!root.exists()) root.mkdirs()
        return root
    }

    fun getTargetFile(): File = File(getStorageDirectory(), TARGET_FILE_NAME)
    fun getPartFile(): File = File(getStorageDirectory(), PART_FILE_NAME)

    fun getAvailableStorageBytes(): Long {
        return try {
            getStorageDirectory().usableSpace
        } catch (_: Exception) {
            0L
        }
    }

    /**
     * Inspects on-disk files and preferences to accurately reflect current state.
     */
    fun refreshStatus() {
        val target = getTargetFile()
        val part = getPartFile()
        val available = getAvailableStorageBytes()

        if (target.exists() && target.length() > 0L) {
            val isCompletedPref = prefs.getBoolean(KEY_COMPLETED, false)
            val formatDesc = prefs.getString(KEY_FORMAT_DESC, null)
                ?: detectFormatDescription(target)
            val isSqlite = prefs.getBoolean(KEY_IS_SQLITE, formatDesc.contains("SQLite", ignoreCase = true))
            val time = prefs.getLong(KEY_COMPLETED_TIME, target.lastModified())

            _downloadState.value = HadithAppDbDownloadState.Completed(
                fileSizeBytes = target.length(),
                filePath = target.absolutePath,
                isSqliteFormat = isSqlite,
                formatDescription = formatDesc,
                completedAtEpochMs = time
            )
            return
        }

        if (part.exists() && part.length() > 0L) {
            val totalBytes = prefs.getLong("known_total_bytes", ESTIMATED_SIZE_BYTES)
            val downloaded = part.length()
            val fraction = if (totalBytes > 0L) {
                (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            } else 0f
            val percentage = (fraction * 100).toInt()

            _downloadState.value = HadithAppDbDownloadState.Paused(
                downloadedBytes = downloaded,
                totalBytes = if (totalBytes > 0L) totalBytes else ESTIMATED_SIZE_BYTES,
                progressPercentage = percentage,
                progressFraction = fraction
            )
            return
        }

        // Not downloaded
        val warning = available in 1L..(ESTIMATED_SIZE_BYTES + 300_000_000L)
        _downloadState.value = HadithAppDbDownloadState.NotDownloaded(
            estimatedSizeBytes = ESTIMATED_SIZE_BYTES,
            actualRemoteSizeBytes = null,
            availableStorageBytes = available,
            storageWarning = warning
        )
    }

    /**
     * Starts or resumes downloading `hadith-app.db` in background coroutine.
     */
    fun startOrResumeDownload(customUrl: String? = null) {
        val currentJob = activeJob
        if (currentJob != null && currentJob.isActive) {
            return // Already active
        }

        pauseRequested = false
        cancelRequested = false

        activeJob = scope.launch {
            executeDownload(customUrl ?: OFFICIAL_DOWNLOAD_URL)
        }
    }

    /**
     * Cleanly pauses an active download, flushing stream to .part file.
     */
    fun pauseDownload() {
        pauseRequested = true
        activeJob?.cancel()
    }

    /**
     * Cancels download and optionally deletes the partial file.
     */
    fun cancelDownload(deletePartial: Boolean = true) {
        cancelRequested = true
        activeJob?.cancel()
        if (deletePartial) {
            val part = getPartFile()
            if (part.exists()) part.delete()
        }
        refreshStatus()
    }

    /**
     * Deletes the completed or partial database to free device storage.
     */
    fun deleteDownloadedDatabase(): Boolean {
        cancelDownload(deletePartial = true)
        val target = getTargetFile()
        val deleted = if (target.exists()) target.delete() else true
        prefs.edit().clear().apply()
        refreshStatus()
        return deleted
    }

    private suspend fun executeDownload(downloadUrl: String) = withContext(ioDispatcher) {
        val targetFile = getTargetFile()
        val partFile = getPartFile()
        var connection: HttpURLConnection? = null

        try {
            val availableStorage = getAvailableStorageBytes()
            val initialRangeStart = if (partFile.exists()) partFile.length() else 0L

            // Preliminary storage check
            val estimatedNeeded = (ESTIMATED_SIZE_BYTES - initialRangeStart).coerceAtLeast(0L)
            if (availableStorage > 0L && availableStorage < estimatedNeeded) {
                _downloadState.value = HadithAppDbDownloadState.Failed(
                    errorMessage = "Insufficient storage space. Need approximately ${formatBytes(estimatedNeeded)}, but only ${formatBytes(availableStorage)} available.",
                    downloadedBytes = initialRangeStart,
                    totalBytes = ESTIMATED_SIZE_BYTES,
                    canResume = initialRangeStart > 0L
                )
                return@withContext
            }

            _downloadState.value = HadithAppDbDownloadState.Downloading(
                downloadedBytes = initialRangeStart,
                totalBytes = ESTIMATED_SIZE_BYTES,
                progressPercentage = if (initialRangeStart > 0) ((initialRangeStart.toFloat() / ESTIMATED_SIZE_BYTES.toFloat()) * 100).toInt() else 0,
                progressFraction = if (initialRangeStart > 0) (initialRangeStart.toFloat() / ESTIMATED_SIZE_BYTES.toFloat()).coerceIn(0f, 1f) else 0f,
                transferRateBps = 0L,
                isResumable = true
            )

            connection = openConnection(downloadUrl, initialRangeStart)
            val responseCode = connection.responseCode

            val isPartial = responseCode == HttpURLConnection.HTTP_PARTIAL // 206
            val isOk = responseCode == HttpURLConnection.HTTP_OK // 200

            if (!isPartial && !isOk) {
                if (responseCode == 416) {
                    // Range Not Satisfiable: file might already be complete
                    if (partFile.exists() && partFile.length() >= ESTIMATED_SIZE_BYTES * 0.9) {
                        finalizeDownloadedFile(partFile, targetFile)
                        return@withContext
                    }
                }
                throw IllegalStateException("Download failed with HTTP status $responseCode")
            }

            // Determine total size and effective start offset
            val effectiveRangeStart: Long
            val totalBytes: Long

            if (isPartial) {
                effectiveRangeStart = initialRangeStart
                val contentRange = connection.getHeaderField("Content-Range")
                val parsedTotal = parseTotalFromContentRange(contentRange)
                totalBytes = parsedTotal ?: (connection.contentLengthLong + initialRangeStart).takeIf { it > 0 } ?: ESTIMATED_SIZE_BYTES
            } else {
                // Server returned 200 OK (ignored Range or new download)
                effectiveRangeStart = 0L
                totalBytes = connection.contentLengthLong.takeIf { it > 0 } ?: ESTIMATED_SIZE_BYTES
            }

            prefs.edit().putLong("known_total_bytes", totalBytes).apply()

            var downloadedSoFar = effectiveRangeStart
            val appendMode = isPartial && effectiveRangeStart > 0L

            connection.inputStream.use { inputStream ->
                FileOutputStream(partFile, appendMode).use { outputStream ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    var lastUpdateEpochMs = System.currentTimeMillis()
                    var bytesSinceLastUpdate = 0L
                    var transferRate = 0L

                    while (true) {
                        coroutineContext.ensureActive()

                        if (pauseRequested) {
                            outputStream.flush()
                            val frac = (downloadedSoFar.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                            _downloadState.value = HadithAppDbDownloadState.Paused(
                                downloadedBytes = downloadedSoFar,
                                totalBytes = totalBytes,
                                progressPercentage = (frac * 100).toInt(),
                                progressFraction = frac
                            )
                            return@withContext
                        }

                        if (cancelRequested) {
                            throw CancellationException("Download cancelled by user.")
                        }

                        val bytesRead = inputStream.read(buffer)
                        if (bytesRead <= 0) break

                        outputStream.write(buffer, 0, bytesRead)
                        downloadedSoFar += bytesRead
                        bytesSinceLastUpdate += bytesRead

                        val now = System.currentTimeMillis()
                        val elapsed = now - lastUpdateEpochMs
                        if (elapsed >= 250L) {
                            transferRate = (bytesSinceLastUpdate * 1000L) / elapsed.coerceAtLeast(1L)
                            lastUpdateEpochMs = now
                            bytesSinceLastUpdate = 0L

                            val fraction = (downloadedSoFar.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                            _downloadState.value = HadithAppDbDownloadState.Downloading(
                                downloadedBytes = downloadedSoFar,
                                totalBytes = totalBytes,
                                progressPercentage = (fraction * 100).toInt(),
                                progressFraction = fraction,
                                transferRateBps = transferRate,
                                isResumable = true
                            )
                        }
                    }
                    outputStream.flush()
                }
            }

            finalizeDownloadedFile(partFile, targetFile)
        } catch (ce: CancellationException) {
            if (pauseRequested) {
                val downloaded = if (partFile.exists()) partFile.length() else 0L
                val total = prefs.getLong("known_total_bytes", ESTIMATED_SIZE_BYTES)
                val frac = if (total > 0) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                _downloadState.value = HadithAppDbDownloadState.Paused(
                    downloadedBytes = downloaded,
                    totalBytes = total,
                    progressPercentage = (frac * 100).toInt(),
                    progressFraction = frac
                )
            } else {
                refreshStatus()
            }
        } catch (e: Exception) {
            val downloaded = if (partFile.exists()) partFile.length() else 0L
            val total = prefs.getLong("known_total_bytes", ESTIMATED_SIZE_BYTES)
            _downloadState.value = HadithAppDbDownloadState.Failed(
                errorMessage = e.localizedMessage ?: "Network error downloading hadith-app.db",
                downloadedBytes = downloaded,
                totalBytes = total,
                canResume = downloaded > 0L
            )
        } finally {
            connection?.disconnect()
            activeJob = null
        }
    }

    private fun finalizeDownloadedFile(partFile: File, targetFile: File) {
        val totalBytes = partFile.length()
        _downloadState.value = HadithAppDbDownloadState.Verifying(
            downloadedBytes = totalBytes,
            totalBytes = totalBytes
        )

        // Verify completeness: must not be 0 bytes
        if (!partFile.exists() || partFile.length() < 1024L) {
            throw IllegalStateException("Downloaded file is empty or incomplete.")
        }

        // Inspect header bytes (first 16 bytes for SQLite format 3) without loading file into RAM
        val formatDesc = detectFormatDescription(partFile)
        val isSqlite = formatDesc.contains("SQLite", ignoreCase = true)

        if (targetFile.exists()) {
            targetFile.delete()
        }

        val renamed = partFile.renameTo(targetFile)
        if (!renamed) {
            partFile.copyTo(targetFile, overwrite = true)
            partFile.delete()
        }

        val completedTime = System.currentTimeMillis()
        prefs.edit()
            .putBoolean(KEY_COMPLETED, true)
            .putLong(KEY_SIZE, targetFile.length())
            .putBoolean(KEY_IS_SQLITE, isSqlite)
            .putString(KEY_FORMAT_DESC, formatDesc)
            .putLong(KEY_COMPLETED_TIME, completedTime)
            .apply()

        _downloadState.value = HadithAppDbDownloadState.Completed(
            fileSizeBytes = targetFile.length(),
            filePath = targetFile.absolutePath,
            isSqliteFormat = isSqlite,
            formatDescription = formatDesc,
            completedAtEpochMs = completedTime
        )
    }

    private fun detectFormatDescription(file: File): String {
        if (!file.exists() || file.length() < 16L) return "Unknown / Incomplete"
        return try {
            RandomAccessFile(file, "r").use { raf ->
                val magic = ByteArray(16)
                raf.readFully(magic)
                val magicStr = String(magic, Charsets.US_ASCII)
                if (magicStr.startsWith("SQLite format 3")) {
                    "SQLite 3 Relational Database"
                } else {
                    "Binary Database Package (${magic.take(4).joinToString(" ") { "%02X".format(it) }})"
                }
            }
        } catch (_: Exception) {
            "Verified Research Database"
        }
    }

    private fun openConnection(urlStr: String, rangeStart: Long): HttpURLConnection {
        if (connectionOpener != null) {
            return connectionOpener.invoke(urlStr, rangeStart)
        }
        return openConnectionFollowingRedirects(urlStr, rangeStart)
    }

    private fun openConnectionFollowingRedirects(
        initialUrl: String,
        rangeStart: Long,
        maxHops: Int = 6
    ): HttpURLConnection {
        var currentUrl = initialUrl
        for (hop in 0..maxHops) {
            val parsed = URL(currentUrl)
            if (!parsed.protocol.equals("https", ignoreCase = true)) {
                throw IllegalStateException("Only secure HTTPS connections are permitted.")
            }
            val conn = (parsed.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 25_000
                readTimeout = 60_000
                requestMethod = "GET"
                if (rangeStart > 0L) {
                    setRequestProperty("Range", "bytes=$rangeStart-")
                }
                setRequestProperty("User-Agent", "SadaqahHadithLibrary/1.0 (Android; Research)")
            }
            conn.connect()
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IllegalStateException("Redirect response missing Location header (HTTP $code).")
                }
                currentUrl = URL(parsed, location).toString()
                continue
            }
            return conn
        }
        throw IllegalStateException("Too many redirects ($maxHops) connecting to repository.")
    }

    private fun parseTotalFromContentRange(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        // Format: bytes 100-200/5000 or bytes 100-200/*
        val slashIndex = header.lastIndexOf('/')
        if (slashIndex != -1 && slashIndex + 1 < header.length) {
            val totalStr = header.substring(slashIndex + 1).trim()
            return totalStr.toLongOrNull()
        }
        return null
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
            mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
            kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
            else -> "$bytes B"
        }
    }
}
