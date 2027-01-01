package com.sadaqahapps.hadithlibrary.data.importexport

import android.content.Context
import com.sadaqahapps.hadithlibrary.data.local.HadithDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

sealed class SunnahInstallState {
    data object Idle : SunnahInstallState()
    data class CheckingManifest(val manifestUrl: String) : SunnahInstallState()
    data class Downloading(val bytesDownloaded: Long, val totalBytes: Long) : SunnahInstallState()
    data object VerifyingChecksum : SunnahInstallState()
    data class Importing(val sourceVersion: String) : SunnahInstallState()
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
 * 1) Optional pre-bundled APK asset (`assets/sunnah/sunnah_bundle.json`), checked safely once per version.
 * 2) User-triggered HTTPS download from a published `manifest.json` (e.g., GitHub Release `sunnah-data-latest`),
 *    with strict SHA-256 checksum verification before any database write.
 *
 * Never contains API keys, never fabricates data, and delegates all writes to the non-destructive
 * ID-preserving [SunnahRefreshImporter].
 */
class SunnahBundleInstaller(
    private val context: Context,
    database: HadithDatabase,
    private val refreshImporter: SunnahRefreshImporter = SunnahRefreshImporter(database),
    private val fetchText: suspend (String) -> String = ::defaultFetchText,
    private val downloadToFile: suspend (String, File, (Long, Long) -> Unit) -> Unit = ::defaultDownloadToFile
) {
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
            val assetFiles = runCatching {
                context.assets.list(ASSET_DIR)?.toSet().orEmpty()
            }.getOrDefault(emptySet())

            if (ASSET_BUNDLE_NAME !in assetFiles) {
                return@withContext SunnahAssetCheckResult.NoBundledAsset
            }

            val assetVersion = if (ASSET_MANIFEST_NAME in assetFiles) {
                runCatching {
                    val manifestJson = context.assets.open("$ASSET_DIR/$ASSET_MANIFEST_NAME")
                        .bufferedReader(Charsets.UTF_8)
                        .use { it.readText() }
                    val manifest = json.decodeFromString<SunnahBundleManifest>(manifestJson)
                    manifest.sourceVersion.ifBlank { null }
                }.getOrNull()
            } else {
                null
            } ?: ASSET_DEFAULT_VERSION

            val alreadyKey = prefs.getString(KEY_BUNDLED_VERSION, null)
            if (alreadyKey == assetVersion) {
                return@withContext SunnahAssetCheckResult.AlreadyInstalled(assetVersion)
            }

            _state.value = SunnahInstallState.Importing(assetVersion)
            val result = runCatching {
                context.assets.open("$ASSET_DIR/$ASSET_BUNDLE_NAME").use { stream ->
                    refreshImporter.importBundleStream(stream).getOrThrow()
                }
            }
            return@withContext result.fold(
                onSuccess = { report ->
                    prefs.edit()
                        .putString(KEY_BUNDLED_VERSION, assetVersion)
                        .putString(KEY_INSTALLED_VERSION, report.sourceVersion.ifBlank { assetVersion })
                        .apply()
                    _state.value = SunnahInstallState.Installed(report)
                    SunnahAssetCheckResult.Imported(report)
                },
                onFailure = { err ->
                    val msg = err.localizedMessage ?: "Failed to import bundled Sunnah.com asset."
                    _state.value = SunnahInstallState.Error(msg)
                    SunnahAssetCheckResult.Failed(msg)
                }
            )
        }

    suspend fun downloadAndInstallFromManifestUrl(rawUrl: String): Result<SunnahRefreshReport> =
        withContext(Dispatchers.IO) {
            val manifestUrl = rawUrl.trim()
            if (!manifestUrl.startsWith("https://", ignoreCase = true)) {
                val err = IllegalArgumentException("Manifest URL must use https:// (e.g. GitHub Release manifest.json URL).")
                _state.value = SunnahInstallState.Error(err.message!!)
                return@withContext Result.failure(err)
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

                _state.value = SunnahInstallState.Importing(manifest.sourceVersion)
                val report = refreshImporter.importBundleFile(tempBundleFile).getOrThrow()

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

    companion object {
        private const val PREFS_NAME = "sunnah_bundle_installer"
        private const val KEY_MANIFEST_URL = "saved_manifest_url"
        private const val KEY_INSTALLED_VERSION = "last_installed_version"
        private const val KEY_BUNDLED_VERSION = "last_bundled_asset_version"
        private const val ASSET_DIR = "sunnah"
        private const val ASSET_BUNDLE_NAME = "sunnah_bundle.json"
        private const val ASSET_MANIFEST_NAME = "manifest.json"
        private const val ASSET_DEFAULT_VERSION = "bundled-v1"
        private val HEX_SHA256_REGEX = Regex("^[0-9a-fA-F]{64}$")

        fun resolveSiblingUrl(manifestUrl: String, bundleFile: String): String {
            val base = manifestUrl.substringBefore('?').substringBeforeLast('/')
            return "$base/$bundleFile"
        }

        fun sha256Hex(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().buffered().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        private suspend fun defaultFetchText(url: String): String = withContext(Dispatchers.IO) {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "SadaqahApps-HadithLibrary/1.0")
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("HTTP $code while fetching manifest.")
                }
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } finally {
                conn.disconnect()
            }
        }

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
