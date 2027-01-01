package com.sadaqahapps.hadithlibrary.data.importexport

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.sadaqahapps.hadithlibrary.data.local.HadithDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.coroutineContext

/**
 * Verifies and imports multi-part chunked Sunnah.com bundles (`chunks_manifest.json` +
 * `sunnah_bundle_<version>.partXXXofYYY.json`) as ONE logical library.
 *
 * Guarantees:
 * - Pre-validates manifest schema, part completeness (`1..totalParts`), unique file names,
 *   file sizes, SHA-256 checksums, and per-part snapshot identity headers BEFORE writing a
 *   single row to Room.
 * - Rejects missing, duplicate, mismatched, oversized, or corrupted parts atomically.
 * - Imports parts sequentially using the non-destructive, ID-preserving [SunnahRefreshImporter]
 *   with `trackMissingIds = false` so split collections and split books merge seamlessly into
 *   one logical library without deleting existing Sunnah.com, Hadith-KG, Al-Jami, or user study data.
 * - Persists lightweight resume checkpoints keyed by `chunkManifestId` so an interrupted import
 *   safely skips already-committed parts and resumes at the next part.
 */
class SunnahChunkedImporter(
    private val context: Context,
    database: HadithDatabase,
    private val refreshImporter: SunnahRefreshImporter = SunnahRefreshImporter(database)
) {
    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    data class VerifiedPart(
        val entry: SunnahChunkPartEntry,
        val file: File
    )

    data class VerifiedChunkSet(
        val manifest: SunnahChunkManifest,
        val parts: List<VerifiedPart>
    )

    /**
     * Validates a chunk directory containing `chunks_manifest.json` and all referenced parts
     * without touching the database.
     */
    suspend fun verifyChunkDirectory(
        directory: File,
        manifestFileName: String = DEFAULT_MANIFEST_NAME,
        maxAllowedBytes: Long = HARD_MAX_CHUNK_BYTES
    ): Result<VerifiedChunkSet> = withContext(Dispatchers.IO) {
        runCatching {
            val manifestFile = File(directory, manifestFileName)
            require(manifestFile.exists() && manifestFile.isFile) {
                "Chunk manifest not found: ${manifestFile.name}"
            }
            val manifest = json.decodeFromString<SunnahChunkManifest>(manifestFile.readText(Charsets.UTF_8))
            val filesByName = manifest.parts.associate { entry ->
                entry.fileName to File(directory, entry.fileName)
            }
            verifyManifestAndFiles(manifest, filesByName, maxAllowedBytes)
        }
    }

    /**
     * Verifies and imports all chunk files in [directory] as a single logical Sunnah.com library.
     */
    suspend fun importChunkDirectory(
        directory: File,
        manifestFileName: String = DEFAULT_MANIFEST_NAME,
        resume: Boolean = true,
        maxAllowedBytes: Long = HARD_MAX_CHUNK_BYTES,
        onPartProgress: ((completedPart: Int, totalParts: Int) -> Unit)? = null
    ): Result<SunnahChunkImportReport> = withContext(Dispatchers.IO) {
        runCatching {
            val verified = verifyChunkDirectory(directory, manifestFileName, maxAllowedBytes).getOrThrow()
            importVerifiedSet(verified, resume = resume, onPartProgress = onPartProgress)
        }
    }

    /**
     * Verifies and imports manually picked chunk files (manifest URI + all part URIs).
     * Files are staged temporarily in cacheDir for checksum verification and always cleaned up.
     */
    suspend fun importFromUris(
        manifestUri: Uri,
        partUris: List<Uri>,
        resume: Boolean = true,
        maxAllowedBytes: Long = HARD_MAX_CHUNK_BYTES,
        onPartProgress: ((completedPart: Int, totalParts: Int) -> Unit)? = null
    ): Result<SunnahChunkImportReport> = withContext(Dispatchers.IO) {
        val stagingDir = File(context.cacheDir, "sunnah_chunk_staging_${System.nanoTime()}")
        runCatching {
            stagingDir.mkdirs()
            val manifestRaw = context.contentResolver.openInputStream(manifestUri)?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }
                ?: error("Unable to open chunk manifest file.")
            val manifest = json.decodeFromString<SunnahChunkManifest>(manifestRaw)

            val stagedFilesByName = HashMap<String, File>()
            val expectedNames = manifest.parts.map { it.fileName }.toSet()
            for (uri in partUris) {
                val displayName = resolveDisplayName(uri)
                    ?: error("Unable to determine file name for a selected chunk part.")
                require(displayName !in stagedFilesByName) {
                    "Duplicate chunk part selected: '$displayName'."
                }
                require(displayName in expectedNames) {
                    "Unexpected file '$displayName' does not belong to manifest '${manifest.snapshotId}'."
                }
                val target = File(stagingDir, displayName)
                context.contentResolver.openInputStream(uri)?.buffered()?.use { input ->
                    FileOutputStream(target).buffered().use { output ->
                        input.copyTo(output, bufferSize = 64 * 1024)
                    }
                } ?: error("Unable to read selected chunk part '$displayName'.")
                stagedFilesByName[displayName] = target
            }

            val verified = verifyManifestAndFiles(manifest, stagedFilesByName, maxAllowedBytes)
            importVerifiedSet(verified, resume = resume, onPartProgress = onPartProgress)
        }.also {
            stagingDir.deleteRecursively()
        }
    }

    suspend fun importVerifiedSet(
        verified: VerifiedChunkSet,
        resume: Boolean = true,
        onPartProgress: ((completedPart: Int, totalParts: Int) -> Unit)? = null
    ): SunnahChunkImportReport = withContext(Dispatchers.IO) {
        val manifest = verified.manifest
        val completedParts = if (resume) {
            loadCompletedParts(manifest.chunkManifestId).toMutableSet()
        } else {
            clearResumeState()
            mutableSetOf()
        }

        var partsImportedNow = 0
        var partsSkipped = 0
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
        val conflicts = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        for (verifiedPart in verified.parts) {
            coroutineContext.ensureActive()
            val partNum = verifiedPart.entry.partNumber
            if (resume && partNum in completedParts) {
                partsSkipped++
                onPartProgress?.invoke(partNum, manifest.totalParts)
                continue
            }

            val payload = decodeChunkFile(verifiedPart.file)
            validateDecodedChunkMatchesEntry(payload, manifest, verifiedPart.entry)

            // Import as part of ONE logical library: never report missing hadiths per slice,
            // never delete existing Sunnah.com / Hadith-KG / Al-Jami / user study records.
            val partReport = refreshImporter.importBundle(payload, trackMissingIds = false)
            partsImportedNow++
            collectionsInserted += partReport.collectionsInserted
            collectionsUpdated += partReport.collectionsUpdated
            booksInserted += partReport.booksInserted
            booksUpdated += partReport.booksUpdated
            chaptersInserted += partReport.chaptersInserted
            chaptersUpdated += partReport.chaptersUpdated
            hadithsInserted += partReport.hadithsInserted
            hadithsUpdated += partReport.hadithsUpdated
            hadithsUnchanged += partReport.hadithsUnchanged
            gradesWritten += partReport.gradesWritten
            conflicts.addAll(partReport.conflicts)
            warnings.addAll(partReport.warnings)

            completedParts.add(partNum)
            saveCompletedParts(manifest.chunkManifestId, manifest.sourceVersion, completedParts)
            onPartProgress?.invoke(partNum, manifest.totalParts)
        }

        // Clear partial resume marker ONLY once every sequential part 1..totalParts has succeeded.
        val allPartsDone = (1..manifest.totalParts).all { it in completedParts }
        if (allPartsDone) {
            prefs.edit()
                .remove(KEY_ACTIVE_MANIFEST_ID)
                .remove(KEY_COMPLETED_PARTS)
                .putString(KEY_LAST_COMPLETED_MANIFEST_ID, manifest.chunkManifestId)
                .putString(KEY_LAST_COMPLETED_VERSION, manifest.sourceVersion)
                .apply()
        }

        SunnahChunkImportReport(
            sourceVersion = manifest.sourceVersion,
            snapshotId = manifest.snapshotId,
            chunkManifestId = manifest.chunkManifestId,
            totalParts = manifest.totalParts,
            partsImportedNow = partsImportedNow,
            partsSkippedAsAlreadyCompleted = partsSkipped,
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
            conflicts = conflicts,
            warnings = warnings
        )
    }

    fun getActiveResumeManifestId(): String? =
        prefs.getString(KEY_ACTIVE_MANIFEST_ID, null)

    fun getCompletedPartsFor(manifestId: String): Set<Int> =
        loadCompletedParts(manifestId)

    fun clearResumeState() {
        prefs.edit()
            .remove(KEY_ACTIVE_MANIFEST_ID)
            .remove(KEY_COMPLETED_PARTS)
            .apply()
    }

    private fun verifyManifestAndFiles(
        manifest: SunnahChunkManifest,
        filesByName: Map<String, File>,
        maxAllowedBytes: Long
    ): VerifiedChunkSet {
        require(manifest.format == EXPECTED_MANIFEST_FORMAT) {
            "Unsupported chunk manifest format '${manifest.format}'. Expected '$EXPECTED_MANIFEST_FORMAT'."
        }
        require(manifest.schemaVersion == 1) {
            "Unsupported chunk manifest schemaVersion ${manifest.schemaVersion}. Expected 1."
        }
        require(manifest.source == "sunnah.com") {
            "Unexpected chunk manifest source '${manifest.source}'. Expected 'sunnah.com'."
        }
        require(manifest.sourceVersion.isNotBlank()) {
            "Chunk manifest is missing sourceVersion."
        }
        require(manifest.chunkManifestId.matches(HEX_SHA256_REGEX)) {
            "Chunk manifest is missing a valid chunkManifestId SHA-256."
        }
        require(manifest.totalParts >= 1 && manifest.parts.size == manifest.totalParts) {
            "Chunk manifest part count mismatch: totalParts=${manifest.totalParts}, entries=${manifest.parts.size}."
        }

        val effectiveMaxBytes = minOf(maxAllowedBytes, manifest.maxChunkBytes.takeIf { it > 0L } ?: maxAllowedBytes)
        val seenPartNumbers = HashSet<Int>()
        val seenFileNames = HashSet<String>()
        val verifiedParts = ArrayList<VerifiedPart>(manifest.totalParts)

        val sortedEntries = manifest.parts.sortedBy { it.partNumber }
        for (entry in sortedEntries) {
            require(entry.partNumber in 1..manifest.totalParts) {
                "Chunk partNumber ${entry.partNumber} is out of range 1..${manifest.totalParts}."
            }
            require(seenPartNumbers.add(entry.partNumber)) {
                "Duplicate chunk partNumber ${entry.partNumber} in manifest."
            }
            val safeName = entry.fileName
            require(
                safeName.isNotBlank() &&
                    !safeName.contains("..") &&
                    !safeName.contains('/') &&
                    !safeName.contains('\\')
            ) {
                "Invalid chunk fileName '$safeName'."
            }
            require(seenFileNames.add(safeName)) {
                "Duplicate chunk fileName '$safeName' in manifest."
            }
            require(entry.sha256.matches(HEX_SHA256_REGEX)) {
                "Invalid SHA-256 digest in manifest for '$safeName'."
            }
            val file = filesByName[safeName]
                ?: error("Missing chunk part file: '$safeName'.")
            require(file.exists() && file.isFile) {
                "Missing chunk part file on disk: '$safeName'."
            }
            val actualSize = file.length()
            require(actualSize == entry.sizeBytes) {
                "File size mismatch for '$safeName': expected=${entry.sizeBytes}, actual=$actualSize."
            }
            require(actualSize <= effectiveMaxBytes) {
                "Chunk '$safeName' exceeds max allowed size ($actualSize > $effectiveMaxBytes bytes)."
            }
            val actualSha = SunnahBundleInstaller.sha256Hex(file)
            if (!actualSha.equals(entry.sha256, ignoreCase = true)) {
                throw SecurityException(
                    "SHA-256 checksum mismatch for '$safeName'. Expected ${entry.sha256.take(12)}…, got ${actualSha.take(12)}…."
                )
            }

            // Validate header identity before writing any data into Room.
            val payload = decodeChunkFile(file)
            validateDecodedChunkMatchesEntry(payload, manifest, entry)
            verifiedParts.add(VerifiedPart(entry = entry, file = file))
        }

        // Check no extra unexpected files were passed in filesByName.
        val extraFiles = filesByName.keys - seenFileNames
        require(extraFiles.isEmpty()) {
            "Unexpected extra chunk files not in manifest: ${extraFiles.joinToString(", ")}."
        }

        // Verify all sequential part numbers 1..totalParts are present.
        require(seenPartNumbers == (1..manifest.totalParts).toSet()) {
            "Chunk set is incomplete: expected parts 1..${manifest.totalParts}."
        }

        return VerifiedChunkSet(manifest = manifest, parts = verifiedParts)
    }

    private fun validateDecodedChunkMatchesEntry(
        payload: SunnahBundlePayload,
        manifest: SunnahChunkManifest,
        entry: SunnahChunkPartEntry
    ) {
        require(payload.format == "sunnah_bundle" && payload.schemaVersion == 1) {
            "Invalid chunk header in '${entry.fileName}': expected sunnah_bundle v1."
        }
        require(payload.sourceVersion == manifest.sourceVersion) {
            "Mismatched sourceVersion in '${entry.fileName}': expected '${manifest.sourceVersion}', got '${payload.sourceVersion}'."
        }
        require(payload.chunkManifestId == manifest.chunkManifestId) {
            "Mismatched chunkManifestId in '${entry.fileName}'."
        }
        require(payload.chunkPart == entry.partNumber && payload.chunkTotalParts == manifest.totalParts) {
            "Mismatched chunk numbering metadata in '${entry.fileName}'."
        }
        val actualChapters = payload.collections.sumOf { col -> col.books.sumOf { it.chapters.size } }
        val actualHadiths = payload.collections.sumOf { col -> col.books.sumOf { it.hadiths.size } }
        val actualGrades = payload.collections.sumOf { col ->
            col.books.sumOf { book -> book.hadiths.sumOf { it.grades.size } }
        }
        require(
            actualChapters == entry.counts.chapters &&
                actualHadiths == entry.counts.hadiths &&
                actualGrades == entry.counts.grades
        ) {
            "Record count mismatch inside '${entry.fileName}': " +
                "actual=($actualChapters ch, $actualHadiths h, $actualGrades g), " +
                "manifest=(${entry.counts.chapters} ch, ${entry.counts.hadiths} h, ${entry.counts.grades} g)."
        }
    }

    @OptIn(ExperimentalSerializationApi::class)
    private fun decodeChunkFile(file: File): SunnahBundlePayload {
        return file.inputStream().buffered().use { stream ->
            json.decodeFromStream<SunnahBundlePayload>(stream)
        }
    }

    private fun loadCompletedParts(manifestId: String): Set<Int> {
        val activeId = prefs.getString(KEY_ACTIVE_MANIFEST_ID, null)
        if (activeId != manifestId) return emptySet()
        val raw = prefs.getString(KEY_COMPLETED_PARTS, "").orEmpty()
        return raw.split(',')
            .mapNotNull { it.trim().toIntOrNull() }
            .toSet()
    }

    private fun saveCompletedParts(manifestId: String, sourceVersion: String, completed: Set<Int>) {
        prefs.edit()
            .putString(KEY_ACTIVE_MANIFEST_ID, manifestId)
            .putString(KEY_ACTIVE_VERSION, sourceVersion)
            .putString(KEY_COMPLETED_PARTS, completed.sorted().joinToString(","))
            .apply()
    }

    private fun resolveDisplayName(uri: Uri): String? {
        if (uri.scheme == "file") {
            return uri.lastPathSegment?.substringAfterLast('/')
        }
        return context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            } ?: uri.lastPathSegment?.substringAfterLast('/')
    }

    companion object {
        const val DEFAULT_MANIFEST_NAME = "chunks_manifest.json"
        const val EXPECTED_MANIFEST_FORMAT = "sunnah_bundle_chunked_manifest"
        const val HARD_MAX_CHUNK_BYTES = 50_000_000L

        private const val PREFS_NAME = "sunnah_chunk_import_state"
        private const val KEY_ACTIVE_MANIFEST_ID = "active_chunk_manifest_id"
        private const val KEY_ACTIVE_VERSION = "active_chunk_version"
        private const val KEY_COMPLETED_PARTS = "completed_chunk_parts"
        private const val KEY_LAST_COMPLETED_MANIFEST_ID = "last_completed_chunk_manifest_id"
        private const val KEY_LAST_COMPLETED_VERSION = "last_completed_chunk_version"
        private val HEX_SHA256_REGEX = Regex("^[0-9a-fA-F]{64}$")
    }
}
