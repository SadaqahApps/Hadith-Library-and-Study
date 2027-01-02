package com.sadaqahapps.hadithlibrary.data.importexport

import android.content.Context
import android.util.Log
import com.sadaqahapps.hadithlibrary.data.local.HadithDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import androidx.room.withTransaction
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

sealed class SunnahInstallState {
    data object Idle : SunnahInstallState()
    data class CheckingManifest(val manifestUrl: String) : SunnahInstallState()
    data class Downloading(val bytesDownloaded: Long, val totalBytes: Long) : SunnahInstallState()
    data object VerifyingChecksum : SunnahInstallState()
    data class Importing(
        val sourceVersion: String,
        val processedCollections: Int = 0,
        val totalCollections: Int? = null,
        val currentCollectionName: String? = null
    ) : SunnahInstallState()
    data class Installed(val report: SunnahRefreshReport) : SunnahInstallState()
    data class Error(val message: String) : SunnahInstallState()
}

sealed class SunnahAssetCheckResult {
    data object NoBundledAsset : SunnahAssetCheckResult()
    data class AlreadyInstalled(val version: String) : SunnahAssetCheckResult()
    data class Imported(val report: SunnahRefreshReport) : SunnahAssetCheckResult()
    data class Failed(val message: String) : SunnahAssetCheckResult()
}

/**
 * Installs validated Sunnah.com bundles into the main Hadith Library Room database via:
 * 1) Pre-bundled offline APK asset (`assets/sunnah/sunnah_bundle.json.gz` or `sunnah_bundle.json`),
 *    verified via SHA-256 against `assets/sunnah/manifest.json` and checked safely once per version.
 * 2) User-triggered HTTPS download from a published `manifest.json` (e.g., GitHub Release `sunnah-data-latest`),
 *    with strict SHA-256 checksum verification before any database write.
 *
 * Never contains API keys, never fabricates data, and delegates all writes to the non-destructive
 * ID-preserving [SunnahRefreshImporter].
 */
class SunnahBundleInstaller(
    private val context: Context,
    private val database: HadithDatabase,
    private val refreshImporter: SunnahRefreshImporter = SunnahRefreshImporter(database),
    private val fetchText: suspend (String) -> String = ::defaultFetchText,
    private val fetchBytes: suspend (String) -> ByteArray = ::defaultFetchBytes,
    private val downloadToFile: suspend (String, File, (Long, Long) -> Unit) -> Unit = ::defaultDownloadToFile,
    private val recoverySignatureVerifier: SunnahRecoverySignatureVerifier = SunnahRecoverySignatureVerifier(),
    private val assetDir: String = ASSET_DIR
) {
    private val installMutex = Mutex()
    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val _state = MutableStateFlow<SunnahInstallState>(SunnahInstallState.Idle)
    val state: StateFlow<SunnahInstallState> = _state.asStateFlow()

    fun getSavedManifestUrl(): String =
        prefs.getString(KEY_MANIFEST_URL, "").orEmpty()

    fun getLastInstalledVersion(): String? =
        prefs.getString(KEY_INSTALLED_VERSION, null)

    fun resetState() {
        _state.value = SunnahInstallState.Idle
    }

    suspend fun installBundledAssetIfPresent(): SunnahAssetCheckResult =
        withContext(Dispatchers.IO) {
            installMutex.withLock {
                val assetFiles = runCatching {
                    context.assets.list(assetDir)?.toSet().orEmpty()
                }.getOrDefault(emptySet())

                val manifest: SunnahBundleManifest? = if (ASSET_MANIFEST_NAME in assetFiles) {
                    runCatching {
                        val manifestJson = context.assets.open("$assetDir/$ASSET_MANIFEST_NAME")
                            .bufferedReader(Charsets.UTF_8)
                            .use { it.readText() }
                        json.decodeFromString<SunnahBundleManifest>(manifestJson)
                    }.getOrNull()
                } else {
                    null
                }

                val candidateAssetName = listOfNotNull(
                    manifest?.bundleFile?.takeIf {
                        it.isNotBlank() && !it.contains("..") && !it.contains('/') && it in assetFiles
                    },
                    ASSET_BUNDLE_GZ_NAME.takeIf { it in assetFiles },
                    ASSET_BUNDLE_NAME.takeIf { it in assetFiles }
                ).firstOrNull()
                    ?: return@withLock SunnahAssetCheckResult.NoBundledAsset

                val assetVersion = manifest?.sourceVersion?.ifBlank { null } ?: ASSET_DEFAULT_VERSION
                val existingHadithsCount = database.hadithDao().getTotalHadithCountSnapshot()
                val alreadyKey = prefs.getString(KEY_BUNDLED_VERSION, null)
                if (alreadyKey == assetVersion && existingHadithsCount > 0) {
                    applyBundledRecoveryPatchesLocked()
                    return@withLock SunnahAssetCheckResult.AlreadyInstalled(assetVersion)
                }

                if (manifest != null && manifest.bundleSha256.matches(HEX_SHA256_REGEX)) {
                    _state.value = SunnahInstallState.VerifyingChecksum
                    val actualSha = runCatching {
                        context.assets.open("$assetDir/$candidateAssetName").use { sha256Hex(it) }
                    }.getOrElse { err ->
                        Log.e("SunnahBundleInstaller", "Failed to verify bundled Sunnah.com asset", err)
                        val msg = err.localizedMessage ?: "Failed to verify bundled Sunnah.com asset."
                        _state.value = SunnahInstallState.Error(msg)
                        return@withLock SunnahAssetCheckResult.Failed(msg)
                    }
                    if (!actualSha.equals(manifest.bundleSha256, ignoreCase = true)) {
                        val msg = "Bundled asset SHA-256 mismatch. Database was not modified."
                        _state.value = SunnahInstallState.Error(msg)
                        return@withLock SunnahAssetCheckResult.Failed(msg)
                    }
                }

                _state.value = SunnahInstallState.Importing(
                    sourceVersion = assetVersion,
                    processedCollections = 0,
                    totalCollections = manifest?.counts?.collections?.takeIf { it > 0 }
                )
                val result = runCatching {
                    context.assets.open("$assetDir/$candidateAssetName").use { stream ->
                        refreshImporter.importBundleStream(
                            inputStream = stream,
                            trackMissingIds = false,
                            onCollectionProgress = { processed, total, colName ->
                                _state.value = SunnahInstallState.Importing(
                                    sourceVersion = assetVersion,
                                    processedCollections = processed,
                                    totalCollections = total ?: manifest?.counts?.collections?.takeIf { it > 0 },
                                    currentCollectionName = colName
                                )
                            }
                        ).getOrThrow()
                    }
                }
                return@withLock result.fold(
                    onSuccess = { report ->
                        prefs.edit()
                            .putString(KEY_BUNDLED_VERSION, assetVersion)
                            .putString(KEY_INSTALLED_VERSION, report.sourceVersion.ifBlank { assetVersion })
                            .apply()
                        applyBundledRecoveryPatchesLocked()
                        _state.value = SunnahInstallState.Installed(report)
                        SunnahAssetCheckResult.Imported(report)
                    },
                    onFailure = { err ->
                        Log.e("SunnahBundleInstaller", "Failed to import bundled Sunnah.com asset", err)
                        val msg = err.localizedMessage ?: "Failed to import bundled Sunnah.com asset."
                        _state.value = SunnahInstallState.Error(msg)
                        SunnahAssetCheckResult.Failed(msg)
                    }
                )
            }
        }

    suspend fun applyBundledRecoveryPatches(): List<SunnahRefreshReport> =
        withContext(Dispatchers.IO) {
            installMutex.withLock {
                applyBundledRecoveryPatchesLocked()
            }
        }

    private suspend fun applyBundledRecoveryPatchesLocked(): List<SunnahRefreshReport> {
        val recoveryDir = "$assetDir/$RECOVERY_SUBDIR"
        val recoveryFiles = runCatching {
            context.assets.list(recoveryDir)?.toSet().orEmpty()
        }.getOrDefault(emptySet())
        if (ASSET_MANIFEST_NAME !in recoveryFiles) return emptyList()

        val manifest = runCatching {
            val raw = context.assets.open("$recoveryDir/$ASSET_MANIFEST_NAME")
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
            json.decodeFromString<SunnahRecoveryManifest>(raw)
        }.getOrElse { err ->
            Log.e("SunnahBundleInstaller", "Failed to parse recovery manifest", err)
            return emptyList()
        }
        if (manifest.schemaVersion != 1 || manifest.source != "sunnah.com") {
            return emptyList()
        }

        val applied = prefs.getStringSet(KEY_APPLIED_RECOVERY_PATCHES, emptySet())?.toMutableSet()
            ?: mutableSetOf()
        val reports = mutableListOf<SunnahRefreshReport>()

        for (patch in manifest.patches) {
            val patchId = patch.patchId.trim()
            val fileName = patch.bundleFile.trim()
            if (patchId.isEmpty() || patchId in applied) continue
            if (fileName.isEmpty() || fileName.contains("..") || fileName.contains('/') || fileName !in recoveryFiles) {
                Log.w("SunnahBundleInstaller", "Skipping invalid recovery patch entry: $patchId")
                continue
            }
            if (!patch.bundleSha256.matches(HEX_SHA256_REGEX)) {
                Log.w("SunnahBundleInstaller", "Skipping recovery patch without valid SHA-256: $patchId")
                continue
            }

            val actualSha = runCatching {
                context.assets.open("$recoveryDir/$fileName").use { sha256Hex(it) }
            }.getOrNull() ?: continue
            if (!actualSha.equals(patch.bundleSha256, ignoreCase = true)) {
                Log.e("SunnahBundleInstaller", "SHA-256 mismatch for recovery patch '$patchId'; skipped.")
                continue
            }

            val importResult = runCatching {
                context.assets.open("$recoveryDir/$fileName").use { stream ->
                    refreshImporter.importBundleStream(
                        inputStream = stream,
                        trackMissingIds = false
                    ).getOrThrow()
                }
            }
            importResult.onSuccess { report ->
                applied.add(patchId)
                prefs.edit().putStringSet(KEY_APPLIED_RECOVERY_PATCHES, applied.toSet()).apply()
                reports.add(report)
            }.onFailure { err ->
                Log.e("SunnahBundleInstaller", "Failed to apply recovery patch '$patchId'", err)
            }
        }
        return reports
    }

    /**
     * Fetches, cryptographically verifies (ECDSA P-256 detached signature on raw manifest bytes),
     * validates, and atomically applies unapplied recovery patches from the dedicated rolling
     * GitHub Release (`sunnah-recovery-latest`) without requiring an APK rebuild or any API key.
     */
    suspend fun downloadAndApplyRecoveryPatchesFromManifestUrl(
        rawManifestUrl: String
    ): Result<SunnahRecoverySyncResult> = withContext(Dispatchers.IO) {
        installMutex.withLock {
            try {
                val manifestUrl = validateTrustedRecoveryManifestUrl(rawManifestUrl)
                if (!recoverySignatureVerifier.isConfigured()) {
                    throw SecurityException(
                        "Recovery manifest verification key is not configured. Remote recovery patches cannot be trusted."
                    )
                }

                _state.value = SunnahInstallState.CheckingManifest(manifestUrl)
                val manifestBytes = try {
                    fetchBytes(manifestUrl)
                } catch (err: Throwable) {
                    if (isHttpNotFound(err)) {
                        Log.i(
                            "SunnahBundleInstaller",
                            "No recovery manifest published yet at $manifestUrl (HTTP 404); skipping."
                        )
                        _state.value = SunnahInstallState.Idle
                        return@withLock Result.success(SunnahRecoverySyncResult())
                    }
                    throw err
                }
                if (manifestBytes.isEmpty() || manifestBytes.size > MAX_MANIFEST_BYTES) {
                    throw SecurityException("Recovery manifest size is invalid (${manifestBytes.size} bytes).")
                }

                val sigUrl = resolveSiblingUrl(manifestUrl, RECOVERY_SIGNATURE_FILE)
                val signatureBase64 = fetchBytes(sigUrl).toString(Charsets.UTF_8)
                if (!recoverySignatureVerifier.verify(manifestBytes, signatureBase64)) {
                    throw SecurityException(
                        "Recovery manifest signature verification failed. Database was not modified."
                    )
                }

                val manifest = json.decodeFromString<SunnahRecoveryManifest>(
                    manifestBytes.toString(Charsets.UTF_8)
                )
                validateRecoveryManifestStructure(manifest)

                val applied = prefs.getStringSet(KEY_APPLIED_RECOVERY_PATCHES, emptySet())
                    ?.toMutableSet() ?: mutableSetOf()
                val appliedNow = mutableListOf<String>()
                val skippedNow = mutableListOf<String>()
                val reports = mutableListOf<SunnahRefreshReport>()

                for (entry in manifest.patches) {
                    val patchId = entry.patchId.trim()
                    if (patchId in applied) {
                        skippedNow.add(patchId)
                        continue
                    }

                    val patchUrl = resolveSiblingUrl(manifestUrl, entry.bundleFile.trim())
                    val tempPatchFile = File(context.cacheDir, "sunnah_recovery_${patchId}.tmp")
                    try {
                        _state.value = SunnahInstallState.Downloading(0L, entry.bundleSizeBytes)
                        downloadToFile(patchUrl, tempPatchFile) { downloaded, total ->
                            _state.value = SunnahInstallState.Downloading(
                                downloaded,
                                if (total > 0L) total else entry.bundleSizeBytes
                            )
                        }

                        _state.value = SunnahInstallState.VerifyingChecksum
                        val actualSize = tempPatchFile.length()
                        if (actualSize != entry.bundleSizeBytes) {
                            throw SecurityException(
                                "Patch '$patchId' byte size mismatch: expected ${entry.bundleSizeBytes}, got $actualSize."
                            )
                        }
                        val actualSha = sha256Hex(tempPatchFile)
                        if (!actualSha.equals(entry.bundleSha256, ignoreCase = true)) {
                            throw SecurityException(
                                "Patch '$patchId' SHA-256 mismatch. Database was not modified."
                            )
                        }

                        validatePatchPayloadIdentity(tempPatchFile, entry)

                        _state.value = SunnahInstallState.Importing(
                            sourceVersion = entry.sourceVersion,
                            processedCollections = 0,
                            totalCollections = 1,
                            currentCollectionName = entry.targetCollection
                        )
                        val report = database.withTransaction {
                            tempPatchFile.inputStream().use { stream ->
                                refreshImporter.importBundleStream(
                                    inputStream = stream,
                                    trackMissingIds = false
                                ).getOrThrow()
                            }
                        }

                        applied.add(patchId)
                        prefs.edit()
                            .putStringSet(KEY_APPLIED_RECOVERY_PATCHES, applied.toSet())
                            .apply()
                        appliedNow.add(patchId)
                        reports.add(report)
                    } finally {
                        if (tempPatchFile.exists()) {
                            tempPatchFile.delete()
                        }
                    }
                }

                val lastReport = reports.lastOrNull()
                if (lastReport != null) {
                    _state.value = SunnahInstallState.Installed(lastReport)
                } else {
                    _state.value = SunnahInstallState.Idle
                }

                Result.success(
                    SunnahRecoverySyncResult(
                        appliedPatches = appliedNow,
                        skippedPatches = skippedNow,
                        reports = reports,
                        totalHadithsInserted = reports.sumOf { it.hadithsInserted },
                        totalBooksInserted = reports.sumOf { it.booksInserted },
                        totalChaptersInserted = reports.sumOf { it.chaptersInserted },
                        totalGradesWritten = reports.sumOf { it.gradesWritten }
                    )
                )
            } catch (err: Throwable) {
                val msg = err.localizedMessage ?: "Failed to retrieve or verify recovery patches."
                _state.value = SunnahInstallState.Error(msg)
                Result.failure(err)
            }
        }
    }

    private fun validatePatchPayloadIdentity(patchFile: File, entry: SunnahRecoveryPatchEntry) {
        val rawJson = patchFile.inputStream().use { raw ->
            val buffered = BufferedInputStream(raw, 64 * 1024)
            val decoded = if (isGzipFile(buffered)) GZIPInputStream(buffered, 64 * 1024) else buffered
            decoded.bufferedReader(Charsets.UTF_8).use { it.readText() }
        }
        val root = json.parseToJsonElement(rawJson).jsonObject
        val format = root["format"]?.jsonPrimitive?.content.orEmpty()
        val schemaVersion = root["schemaVersion"]?.jsonPrimitive?.content?.toIntOrNull() ?: -1
        val sourceVersion = root["sourceVersion"]?.jsonPrimitive?.content.orEmpty()
        val collections = root["collections"]?.jsonArray
            ?: throw IllegalArgumentException("Patch '${entry.patchId}' is missing 'collections' array.")

        require(format == "sunnah_bundle" && schemaVersion == 1) {
            "Patch '${entry.patchId}' must use sunnah_bundle schemaVersion 1."
        }
        require(sourceVersion == entry.sourceVersion) {
            "Patch '${entry.patchId}' sourceVersion mismatch: expected '${entry.sourceVersion}', got '$sourceVersion'."
        }
        require(collections.size == 1) {
            "Patch '${entry.patchId}' must contain exactly 1 collection (found ${collections.size})."
        }
        val actualSlug = collections[0].jsonObject["slug"]?.jsonPrimitive?.content.orEmpty()
        require(actualSlug == entry.targetCollection) {
            "Patch '${entry.patchId}' collection mismatch: expected '${entry.targetCollection}', got '$actualSlug'."
        }
    }

    private fun isGzipFile(buffered: BufferedInputStream): Boolean {
        buffered.mark(2)
        val b1 = buffered.read()
        val b2 = buffered.read()
        buffered.reset()
        return b1 == 0x1f && b2 == 0x8b
    }

    suspend fun downloadAndInstallFromManifestUrl(rawUrl: String): Result<SunnahRefreshReport> =
        withContext(Dispatchers.IO) {
            installMutex.withLock {
                val manifestUrl = rawUrl.trim()
                if (!manifestUrl.startsWith("https://", ignoreCase = true)) {
                    val err = IllegalArgumentException("Manifest URL must use https:// (e.g. GitHub Release manifest.json URL).")
                    _state.value = SunnahInstallState.Error(err.message!!)
                    return@withLock Result.failure(err)
                }

                val tempBundleFile = File(context.cacheDir, "sunnah_bundle_download.json.tmp")
                try {
                    _state.value = SunnahInstallState.CheckingManifest(manifestUrl)
                    val manifestRaw = fetchText(manifestUrl)
                    val manifest = json.decodeFromString<SunnahBundleManifest>(manifestRaw)

                    require(manifest.schemaVersion == 1) {
                        "Unsupported manifest schemaVersion ${manifest.schemaVersion} (expected 1)."
                    }
                    require(manifest.source == "sunnah.com") {
                        "Unexpected manifest source '${manifest.source}' (expected 'sunnah.com')."
                    }
                    require(manifest.bundleFile.isNotBlank() && !manifest.bundleFile.contains("..") && !manifest.bundleFile.contains('/')) {
                        "Manifest contains an invalid bundleFile name '${manifest.bundleFile}'."
                    }
                    require(manifest.bundleSha256.matches(HEX_SHA256_REGEX)) {
                        "Manifest is missing a valid SHA-256 checksum."
                    }

                    val bundleUrl = resolveSiblingUrl(manifestUrl, manifest.bundleFile)
                    _state.value = SunnahInstallState.Downloading(0L, manifest.bundleSizeBytes)
                    downloadToFile(bundleUrl, tempBundleFile) { downloaded, total ->
                        _state.value = SunnahInstallState.Downloading(
                            downloaded,
                            if (total > 0L) total else manifest.bundleSizeBytes
                        )
                    }

                    _state.value = SunnahInstallState.VerifyingChecksum
                    val actualSha = sha256Hex(tempBundleFile)
                    if (!actualSha.equals(manifest.bundleSha256, ignoreCase = true)) {
                        throw SecurityException(
                            "SHA-256 checksum mismatch. Expected ${manifest.bundleSha256.take(12)}…, got ${actualSha.take(12)}…. Database was not modified."
                        )
                    }

                    _state.value = SunnahInstallState.Importing(
                        sourceVersion = manifest.sourceVersion,
                        processedCollections = 0,
                        totalCollections = manifest.counts.collections.takeIf { it > 0 }
                    )
                    val report = tempBundleFile.inputStream().use { stream ->
                        refreshImporter.importBundleStream(
                            inputStream = stream,
                            trackMissingIds = true,
                            onCollectionProgress = { processed, total, colName ->
                                _state.value = SunnahInstallState.Importing(
                                    sourceVersion = manifest.sourceVersion,
                                    processedCollections = processed,
                                    totalCollections = total ?: manifest.counts.collections.takeIf { it > 0 },
                                    currentCollectionName = colName
                                )
                            }
                        ).getOrThrow()
                    }

                    prefs.edit()
                        .putString(KEY_MANIFEST_URL, manifestUrl)
                        .putString(KEY_INSTALLED_VERSION, report.sourceVersion.ifBlank { manifest.sourceVersion })
                        .apply()

                    _state.value = SunnahInstallState.Installed(report)
                    Result.success(report)
                } catch (err: Throwable) {
                    val msg = err.localizedMessage ?: "Failed to download or verify Sunnah.com bundle."
                    _state.value = SunnahInstallState.Error(msg)
                    Result.failure(err)
                } finally {
                    if (tempBundleFile.exists()) {
                        tempBundleFile.delete()
                    }
                }
            }
        }

    companion object {
        private const val PREFS_NAME = "sunnah_bundle_installer"
        private const val KEY_MANIFEST_URL = "saved_manifest_url"
        private const val KEY_INSTALLED_VERSION = "last_installed_version"
        private const val KEY_BUNDLED_VERSION = "last_bundled_asset_version"
        private const val KEY_APPLIED_RECOVERY_PATCHES = "applied_recovery_patch_ids"
        private const val ASSET_DIR = "sunnah"
        private const val RECOVERY_SUBDIR = "recovery"
        private const val RECOVERY_SIGNATURE_FILE = "manifest.json.sig"
        private const val ASSET_BUNDLE_GZ_NAME = "sunnah_bundle.json.gzbin"
        private const val ASSET_BUNDLE_NAME = "sunnah_bundle.json"
        private const val ASSET_MANIFEST_NAME = "manifest.json"
        private const val ASSET_DEFAULT_VERSION = "bundled-v1"
        private const val MAX_MANIFEST_BYTES = 1_048_576
        private const val MAX_PATCH_BYTES = 100L * 1024L * 1024L
        private val HEX_SHA256_REGEX = Regex("^[0-9a-fA-F]{64}$")
        private val SAFE_PATCH_ID_REGEX = Regex("^[A-Za-z0-9._-]+$")
        private val SAFE_SLUG_REGEX = Regex("^[a-z0-9_-]+$")
        private val SAFE_PATCH_FILE_REGEX = Regex("^[A-Za-z0-9._-]+\\.(json|gzbin)$")
        private val TRUSTED_RECOVERY_PATH_REGEX = Regex(
            "^/[A-Za-z0-9._-]+/[A-Za-z0-9._-]+/releases/download/sunnah-recovery-latest/manifest\\.json$"
        )

        fun validateTrustedRecoveryManifestUrl(rawUrl: String): String {
            val trimmed = rawUrl.trim()
            val uri = runCatching { URI(trimmed) }.getOrElse {
                throw IllegalArgumentException("Invalid recovery manifest URL.")
            }
            require("https".equals(uri.scheme, ignoreCase = true)) {
                "Recovery manifest URL must use https://."
            }
            require(uri.userInfo == null) {
                "Recovery manifest URL must not include embedded credentials."
            }
            require("github.com".equals(uri.host, ignoreCase = true)) {
                "Recovery manifest must be hosted on trusted host github.com."
            }
            require(uri.rawQuery == null && uri.rawFragment == null) {
                "Recovery manifest URL must not include query parameters or fragments."
            }
            val path = uri.rawPath.orEmpty()
            require(!path.contains("..") && TRUSTED_RECOVERY_PATH_REGEX.matches(path)) {
                "Recovery manifest URL must point to /<owner>/<repo>/releases/download/sunnah-recovery-latest/manifest.json."
            }
            return trimmed
        }

        fun validateRecoveryManifestStructure(manifest: SunnahRecoveryManifest) {
            require(manifest.schemaVersion == 1) {
                "Unsupported recovery manifest schemaVersion ${manifest.schemaVersion} (expected 1)."
            }
            require(manifest.source == "sunnah.com") {
                "Unexpected recovery manifest source '${manifest.source}' (expected 'sunnah.com')."
            }
            val seenIds = HashSet<String>()
            for (patch in manifest.patches) {
                val patchId = patch.patchId.trim()
                val slug = patch.targetCollection.trim()
                val version = patch.sourceVersion.trim()
                val fileName = patch.bundleFile.trim()
                require(patchId.isNotEmpty() && SAFE_PATCH_ID_REGEX.matches(patchId)) {
                    "Invalid recovery patchId '$patchId'."
                }
                require(seenIds.add(patchId)) {
                    "Duplicate patchId '$patchId' in recovery manifest."
                }
                require(slug.isNotEmpty() && SAFE_SLUG_REGEX.matches(slug)) {
                    "Invalid targetCollection slug '$slug' in patch '$patchId'."
                }
                require(version.isNotEmpty()) {
                    "Missing sourceVersion in patch '$patchId'."
                }
                require(SAFE_PATCH_FILE_REGEX.matches(fileName) && !fileName.contains("..")) {
                    "Invalid bundleFile '$fileName' in patch '$patchId'."
                }
                require(patch.bundleSha256.matches(HEX_SHA256_REGEX)) {
                    "Invalid SHA-256 checksum in patch '$patchId'."
                }
                require(patch.bundleSizeBytes in 1L..MAX_PATCH_BYTES) {
                    "Invalid bundleSizeBytes (${patch.bundleSizeBytes}) in patch '$patchId'."
                }
            }
        }

        fun resolveSiblingUrl(manifestUrl: String, bundleFile: String): String {
            val base = manifestUrl.substringBefore('?').substringBeforeLast('/')
            return "$base/$bundleFile"
        }

        fun sha256Hex(file: File): String =
            file.inputStream().use { sha256Hex(it) }

        fun sha256Hex(stream: InputStream): String {
            val digest = MessageDigest.getInstance("SHA-256")
            val input = stream.buffered()
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        private val HTTP_NOT_FOUND_REGEX = Regex("^HTTP\\s+404\\b")

        private fun isHttpNotFound(error: Throwable): Boolean =
            HTTP_NOT_FOUND_REGEX.containsMatchIn(error.message.orEmpty())

        private suspend fun defaultFetchBytes(url: String): ByteArray = withContext(Dispatchers.IO) {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/json, text/plain, application/octet-stream")
                setRequestProperty("User-Agent", "SadaqahApps-HadithLibrary/1.0")
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("HTTP $code while fetching recovery metadata.")
                }
                conn.inputStream.buffered().use { it.readBytes() }
            } finally {
                conn.disconnect()
            }
        }

        private suspend fun defaultFetchText(url: String): String =
            defaultFetchBytes(url).toString(Charsets.UTF_8)

        private suspend fun defaultDownloadToFile(
            url: String,
            target: File,
            onProgress: (Long, Long) -> Unit
        ) = withContext(Dispatchers.IO) {
            target.parentFile?.mkdirs()
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 120_000
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/json, application/octet-stream")
                setRequestProperty("User-Agent", "SadaqahApps-HadithLibrary/1.0")
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("HTTP $code while downloading Sunnah.com bundle.")
                }
                val total = conn.contentLengthLong
                var downloaded = 0L
                conn.inputStream.buffered().use { input ->
                    FileOutputStream(target).buffered().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            onProgress(downloaded, total)
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }
        }
    }
}
