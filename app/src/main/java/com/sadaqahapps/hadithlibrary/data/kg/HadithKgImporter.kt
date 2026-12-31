package com.sadaqahapps.hadithlibrary.data.kg

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.sadaqahapps.hadithlibrary.data.local.HadithDatabase
import com.sadaqahapps.hadithlibrary.data.local.entity.AdvancedDatabaseEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.KgAqwalEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.KgHadithEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.KgRawiEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.KgRawiRelationEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.KgSanadEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.KgSanadRawiEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.KgScholarEntity
import com.sadaqahapps.hadithlibrary.data.local.model.AdditionalCollectionReference
import com.sadaqahapps.hadithlibrary.data.local.model.KgImportProgress
import com.sadaqahapps.hadithlibrary.data.search.ArabicTextNormalizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

@Serializable
data class KgJsonPackagePayload(
    val slug: String,
    val nameEnglish: String,
    val nameArabic: String? = null,
    val description: String = "Imported Hadith KG structured package.",
    val repositoryUrl: String = HadithDatabase.HADITH_KG_REPO_URL,
    val authorAttribution: String,
    val licenseInfo: String,
    val rawis: List<KgRawiPayload> = emptyList(),
    val scholars: List<KgScholarPayload> = emptyList(),
    val hadiths: List<KgHadithPayload> = emptyList(),
    val aqwal: List<KgAqwalPayload> = emptyList(),
    val relations: List<KgRelationPayload> = emptyList()
)

@Serializable
data class KgRawiPayload(
    val externalId: String,
    val fullNameArabic: String,
    val nameEnglish: String? = null,
    val alternativeNames: String? = null,
    val kunyah: String? = null,
    val lineage: String? = null,
    val birthDate: String? = null,
    val deathDate: String? = null,
    val generationTabaqa: String? = null,
    val locationPlaces: String? = null,
    val biographyArabic: String? = null,
    val biographyEnglish: String? = null,
    val familyInfo: String? = null,
    val recordedGrade: String? = null,
    val tadlisFlag: String? = null,
    val ikhtilatFlag: String? = null,
    val isStub: Boolean = false,
    val sourceReference: String? = null
)

@Serializable
data class KgScholarPayload(
    val externalId: String,
    val nameArabic: String,
    val nameEnglish: String? = null,
    val deathDate: String? = null,
    val biographicalNote: String? = null
)

@Serializable
data class KgHadithPayload(
    val externalId: String,
    val collectionNameArabic: String? = null,
    val collectionNameEnglish: String? = null,
    val hadithNumber: String? = null,
    val bookTitle: String? = null,
    val chapterTitle: String? = null,
    val matnArabic: String,
    val matnEnglish: String? = null,
    val hadithGrading: String? = null,
    val hadithGradingScholar: String? = null,
    val hadithGradingSource: String? = null,
    val sourceReference: String? = null,
    val originalBookId: String? = null,
    val pageNumber: String? = null,
    val editionNote: String? = null,
    val takhrijId: String? = null,
    val meaningGroupId: String? = null,
    val hadithTypeLabel: String? = null,
    val inBookReference: String? = null,
    val uscMsaReference: String? = null,
    val verifiedSunnahUrl: String? = null,
    val additionalReferences: List<AdditionalCollectionReference> = emptyList(),
    val sanads: List<KgSanadPayload> = emptyList()
)

@Serializable
data class KgSanadPayload(
    val externalId: String,
    val label: String? = null,
    val maxRank: Int? = null,
    val recordedDirectionNote: String? = null,
    val narrators: List<KgSanadRawiPayload> = emptyList()
)

@Serializable
data class KgSanadRawiPayload(
    val position: Int,
    val rawiExternalId: String? = null,
    val displayNameArabic: String,
    val displayNameEnglish: String? = null,
    val transmissionPhraseArabic: String? = null,
    val isUnmatched: Boolean = false
)

@Serializable
data class KgAqwalPayload(
    val externalId: String? = null,
    val rawiExternalId: String,
    val scholarExternalId: String? = null,
    val scholarNameArabic: String,
    val scholarNameEnglish: String? = null,
    val statementArabic: String,
    val statementEnglishVerified: String? = null,
    val sourceReference: String? = null,
    val recordedEvaluation: String? = null
)

@Serializable
data class KgRelationPayload(
    val rawiExternalId: String,
    val relatedExternalId: String? = null,
    val relatedNameArabic: String,
    val relatedNameEnglish: String? = null,
    val relationType: String // TEACHER, STUDENT, FAMILY
)

class HadithKgImporter(
    private val context: Context,
    private val database: HadithDatabase,
    private val sqliteReader: HadithKgExternalSqliteReader = HadithKgExternalSqliteReader()
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val _progress = MutableStateFlow<KgImportProgress>(KgImportProgress.Idle)
    val progress: StateFlow<KgImportProgress> = _progress.asStateFlow()

    @Volatile
    private var cancelRequested = false

    fun clearStatus() {
        _progress.value = KgImportProgress.Idle
    }

    fun requestCancel() {
        cancelRequested = true
    }

    private fun storageDir(): File =
        File(context.filesDir, "hadith_kg").apply { mkdirs() }

    /**
     * Copies a user-selected real SQLite database (e.g., hadith-kg.db) to app-private offline
     * storage, introspects its actual tables/columns/counts, and registers it in Room.
     */
    suspend fun attachSqliteFromUri(
        uri: Uri,
        targetSlug: String = HadithDatabase.HADITH_KG_SLUG
    ) = withContext(Dispatchers.IO) {
        cancelRequested = false
        val tempFile = File(storageDir(), "${targetSlug}.tmp.db")
        val finalFile = File(storageDir(), "${targetSlug}.db")
        try {
            _progress.value = KgImportProgress.Working("Copying SQLite database for offline use…")
            var totalRead = 0L
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        if (cancelRequested) throw CancellationException("Import cancelled.")
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        totalRead += read
                        _progress.value = KgImportProgress.Working(
                            phase = "Copying SQLite database for offline use…",
                            bytesDone = totalRead,
                            totalBytes = -1L
                        )
                    }
                }
            } ?: throw IllegalStateException("Unable to open the selected SQLite database file.")

            finalizeSqliteFile(tempFile, finalFile, targetSlug)
        } catch (ce: CancellationException) {
            tempFile.delete()
            _progress.value = KgImportProgress.Failed("Import cancelled by user.")
            throw ce
        } catch (e: Exception) {
            tempFile.delete()
            _progress.value = KgImportProgress.Failed(
                e.localizedMessage ?: "Failed to inspect or import SQLite database."
            )
        }
    }

    /**
     * Downloads the official `hadith-kg.db` from Hugging Face into app-private offline storage.
     */
    suspend fun downloadOfficialHadithKg(
        urlString: String = HadithDatabase.HADITH_KG_DIRECT_DB_URL,
        targetSlug: String = HadithDatabase.HADITH_KG_SLUG
    ) = withContext(Dispatchers.IO) {
        cancelRequested = false
        val tempFile = File(storageDir(), "${targetSlug}.download.tmp")
        val finalFile = File(storageDir(), "${targetSlug}.db")
        var connection: HttpURLConnection? = null
        try {
            _progress.value = KgImportProgress.Working("Connecting to Hugging Face…")
            connection = openFollowingRedirects(urlString)
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("Download failed with HTTP status $code.")
            }

            val totalBytes = connection.contentLengthLong
            var downloaded = 0L
            connection.inputStream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var lastEmitMs = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        if (cancelRequested) throw CancellationException("Download cancelled.")
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmitMs > 180L) {
                            lastEmitMs = now
                            _progress.value = KgImportProgress.Working(
                                phase = "Downloading hadith-kg.db for offline use…",
                                bytesDone = downloaded,
                                totalBytes = totalBytes
                            )
                        }
                    }
                }
            }

            finalizeSqliteFile(tempFile, finalFile, targetSlug)
        } catch (ce: CancellationException) {
            tempFile.delete()
            _progress.value = KgImportProgress.Failed("Download cancelled.")
            throw ce
        } catch (e: Exception) {
            tempFile.delete()
            _progress.value = KgImportProgress.Failed(
                e.localizedMessage ?: "Failed to download Hadith KG database."
            )
        } finally {
            connection?.disconnect()
        }
    }

    private fun openFollowingRedirects(initialUrl: String, maxRedirects: Int = 5): HttpURLConnection {
        var currentUrl = initialUrl
        for (hop in 0..maxRedirects) {
            val parsed = URL(currentUrl)
            if (!parsed.protocol.equals("https", ignoreCase = true)) {
                throw IllegalStateException("Only HTTPS downloads are permitted.")
            }
            val conn = (parsed.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 20_000
                readTimeout = 60_000
                requestMethod = "GET"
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
        throw IllegalStateException("Too many redirects while downloading Hadith KG database.")
    }

    private suspend fun finalizeSqliteFile(tempFile: File, finalFile: File, targetSlug: String) {
        val originalFile = File(storageDir(), "${targetSlug}.original.db")
        if (originalFile.exists()) originalFile.delete()
        if (!tempFile.renameTo(originalFile)) {
            tempFile.copyTo(originalFile, overwrite = true)
            tempFile.delete()
        }

        _progress.value = KgImportProgress.Working("Inspecting original SQLite schema before creating working copy…")
        val originalCounts = sqliteReader.inspectAndCount(originalFile.absolutePath)
        val originalIndexName = originalCounts.sanadRawisRawiIndexName

        val workingFile: File
        val indexAudit: IndexAuditResult
        val requiredBytes = originalFile.length() + (64L * 1024L * 1024L)
        if (storageDir().usableSpace >= requiredBytes) {
            _progress.value = KgImportProgress.Working("Creating local working SQLite copy (keeping original untouched)…")
            if (finalFile.exists()) finalFile.delete()
            originalFile.copyTo(finalFile, overwrite = true)
            workingFile = finalFile
            _progress.value = KgImportProgress.Working("Verifying sanad_rawis.rawi_id index on working copy…")
            indexAudit = sqliteReader.ensureSanadRawisRawiIndex(workingFile.absolutePath)
        } else {
            // Do not mutate the untouched original copy when disk space cannot hold a working copy.
            workingFile = originalFile
            indexAudit = if (originalIndexName != null) {
                IndexAuditResult(
                    tableName = "sanad_rawis",
                    columnName = "rawi_id",
                    alreadyExisted = true,
                    created = false,
                    indexName = originalIndexName,
                    note = "Original already indexed ($originalIndexName); skipped duplicate working copy due to low storage."
                )
            } else {
                IndexAuditResult(
                    tableName = "sanad_rawis",
                    columnName = "rawi_id",
                    alreadyExisted = false,
                    created = false,
                    indexName = null,
                    note = "Insufficient storage to create writable working copy; original file kept untouched."
                )
            }
        }

        val counts = sqliteReader.inspectAndCount(workingFile.absolutePath, indexAudit)

        val dao = database.hadithKgDao()
        val existing = dao.getDatabaseBySlug(targetSlug)
        val now = System.currentTimeMillis()
        dao.upsertDatabase(
            (existing ?: AdvancedDatabaseEntity(
                slug = targetSlug,
                nameEnglish = "Hadith KG (Al-Jāmiʿ)",
                nameArabic = "الجامع — رسم المعرفة الحديثي",
                description = "Canonical relational Hadith Knowledge Graph.",
                repositoryUrl = HadithDatabase.HADITH_KG_REPO_URL,
                authorAttribution = "Emad Jumaah — Al-Jāmiʿ Hadith Knowledge Graph",
                licenseInfo = "CC-BY-4.0",
                storageMode = "EXTERNAL_SQLITE"
            )).copy(
                storageMode = "EXTERNAL_SQLITE",
                localFilePath = workingFile.absolutePath,
                fileSizeBytes = workingFile.length(),
                isInstalled = true,
                hadithCount = counts.hadithCount,
                sanadCount = counts.sanadCount,
                rawiCount = counts.rawiCount,
                scholarCount = counts.scholarCount,
                aqwalCount = counts.aqwalCount,
                schemaSummaryJson = counts.schemaSummaryJson,
                installedAtEpochMs = now
            )
        )
        val indexStatusLabel = when {
            indexAudit.alreadyExisted -> "sanad_rawis.rawi_id index verified (${indexAudit.indexName ?: "existing"})."
            indexAudit.created -> "sanad_rawis.rawi_id index created on working copy (${indexAudit.indexName})."
            else -> indexAudit.note
        }
        _progress.value = KgImportProgress.Completed(
            "Hadith KG installed offline (original preserved): ${counts.hadithCount} hadiths, ${counts.sanadCount} sanads, ${counts.rawiCount} narrators, ${counts.aqwalCount} evaluations. $indexStatusLabel"
        )
    }

    suspend fun importJsonFromUri(uri: Uri) = withContext(Dispatchers.IO) {
        try {
            _progress.value = KgImportProgress.Working("Reading JSON package…")
            val rawJson = context.contentResolver.openInputStream(uri)?.use {
                it.bufferedReader(Charsets.UTF_8).readText()
            } ?: throw IllegalStateException("Unable to open the selected JSON file.")
            importJsonString(rawJson)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            _progress.value = KgImportProgress.Failed(e.localizedMessage ?: "Failed to read JSON file.")
        }
    }

    suspend fun importJsonString(rawJson: String) = withContext(Dispatchers.IO) {
        try {
            _progress.value = KgImportProgress.Working("Parsing structured Hadith KG records…")
            val payload = json.decodeFromString<KgJsonPackagePayload>(rawJson)
            if (payload.slug.isBlank() || payload.nameEnglish.isBlank()) {
                throw IllegalArgumentException("Missing required metadata: slug or nameEnglish.")
            }
            if (payload.authorAttribution.isBlank() || payload.licenseInfo.isBlank()) {
                throw IllegalArgumentException("Attribution and licenseInfo are required for scholarly provenance.")
            }

            val dao = database.hadithKgDao()
            val sanadTotal = payload.hadiths.sumOf { it.sanads.size }
            val now = System.currentTimeMillis()

            database.withTransaction {
                val existing = dao.getDatabaseBySlug(payload.slug.trim())
                val dbId = dao.upsertDatabase(
                    (existing ?: AdvancedDatabaseEntity(
                        slug = payload.slug.trim(),
                        nameEnglish = payload.nameEnglish.trim(),
                        nameArabic = payload.nameArabic?.trim(),
                        description = payload.description.trim(),
                        repositoryUrl = payload.repositoryUrl.trim(),
                        authorAttribution = payload.authorAttribution.trim(),
                        licenseInfo = payload.licenseInfo.trim(),
                        storageMode = "ROOM"
                    )).copy(
                        storageMode = "ROOM",
                        localFilePath = null,
                        fileSizeBytes = rawJson.toByteArray(Charsets.UTF_8).size.toLong(),
                        isInstalled = true,
                        hadithCount = payload.hadiths.size,
                        sanadCount = sanadTotal,
                        rawiCount = payload.rawis.size,
                        scholarCount = payload.scholars.size,
                        aqwalCount = payload.aqwal.size,
                        installedAtEpochMs = now
                    )
                )

                // Clear prior imported rows for this slug before replacing atomically.
                dao.clearHadithsForDatabase(dbId)
                dao.clearRawisForDatabase(dbId)
                dao.clearScholarsForDatabase(dbId)
                dao.clearAqwalForDatabase(dbId)
                dao.clearRelationsForDatabase(dbId)

                if (payload.rawis.isNotEmpty()) {
                    dao.insertRawis(payload.rawis.map { r ->
                        KgRawiEntity(
                            databaseId = dbId,
                            externalId = r.externalId.trim(),
                            fullNameArabic = r.fullNameArabic.trim(),
                            arabicNameNormalized = ArabicTextNormalizer.normalizeForSearch(r.fullNameArabic),
                            nameEnglish = r.nameEnglish?.trim()?.takeIf { it.isNotEmpty() },
                            alternativeNames = r.alternativeNames?.trim()?.takeIf { it.isNotEmpty() },
                            kunyah = r.kunyah?.trim()?.takeIf { it.isNotEmpty() },
                            lineage = r.lineage?.trim()?.takeIf { it.isNotEmpty() },
                            birthDate = r.birthDate?.trim()?.takeIf { it.isNotEmpty() },
                            deathDate = r.deathDate?.trim()?.takeIf { it.isNotEmpty() },
                            generationTabaqa = r.generationTabaqa?.trim()?.takeIf { it.isNotEmpty() },
                            locationPlaces = r.locationPlaces?.trim()?.takeIf { it.isNotEmpty() },
                            biographyArabic = r.biographyArabic?.trim()?.takeIf { it.isNotEmpty() },
                            biographyEnglish = r.biographyEnglish?.trim()?.takeIf { it.isNotEmpty() },
                            familyInfo = r.familyInfo?.trim()?.takeIf { it.isNotEmpty() },
                            recordedGrade = r.recordedGrade?.trim()?.takeIf { it.isNotEmpty() },
                            tadlisFlag = r.tadlisFlag?.trim()?.takeIf { it.isNotEmpty() },
                            ikhtilatFlag = r.ikhtilatFlag?.trim()?.takeIf { it.isNotEmpty() },
                            isStub = r.isStub,
                            sourceReference = r.sourceReference?.trim()?.takeIf { it.isNotEmpty() }
                        )
                    })
                }

                if (payload.scholars.isNotEmpty()) {
                    dao.insertScholars(payload.scholars.map { s ->
                        KgScholarEntity(
                            databaseId = dbId,
                            externalId = s.externalId.trim(),
                            nameArabic = s.nameArabic.trim(),
                            nameEnglish = s.nameEnglish?.trim()?.takeIf { it.isNotEmpty() },
                            deathDate = s.deathDate?.trim()?.takeIf { it.isNotEmpty() },
                            biographicalNote = s.biographicalNote?.trim()?.takeIf { it.isNotEmpty() }
                        )
                    })
                }

                payload.hadiths.forEach { h ->
                    val insertedIds = dao.insertHadiths(
                        listOf(
                            KgHadithEntity(
                                databaseId = dbId,
                                externalId = h.externalId.trim(),
                                collectionNameArabic = h.collectionNameArabic?.trim()?.takeIf { it.isNotEmpty() },
                                collectionNameEnglish = h.collectionNameEnglish?.trim()?.takeIf { it.isNotEmpty() },
                                hadithNumber = h.hadithNumber?.trim()?.takeIf { it.isNotEmpty() },
                                bookTitle = h.bookTitle?.trim()?.takeIf { it.isNotEmpty() },
                                chapterTitle = h.chapterTitle?.trim()?.takeIf { it.isNotEmpty() },
                                matnArabic = h.matnArabic.trim(),
                                arabicTextNormalized = ArabicTextNormalizer.normalizeForSearch(h.matnArabic),
                                matnEnglish = h.matnEnglish?.trim()?.takeIf { it.isNotEmpty() },
                                hadithGrading = h.hadithGrading?.trim()?.takeIf { it.isNotEmpty() },
                                hadithGradingScholar = h.hadithGradingScholar?.trim()?.takeIf { it.isNotEmpty() },
                                hadithGradingSource = h.hadithGradingSource?.trim()?.takeIf { it.isNotEmpty() },
                                sourceReference = h.sourceReference?.trim()?.takeIf { it.isNotEmpty() },
                                originalBookId = h.originalBookId?.trim()?.takeIf { it.isNotEmpty() },
                                pageNumber = h.pageNumber?.trim()?.takeIf { it.isNotEmpty() },
                                editionNote = h.editionNote?.trim()?.takeIf { it.isNotEmpty() },
                                takhrijId = h.takhrijId?.trim()?.takeIf { it.isNotEmpty() },
                                meaningGroupId = h.meaningGroupId?.trim()?.takeIf { it.isNotEmpty() },
                                hadithTypeLabel = h.hadithTypeLabel?.trim()?.takeIf { it.isNotEmpty() },
                                inBookReference = h.inBookReference?.trim()?.takeIf { it.isNotEmpty() },
                                uscMsaReference = h.uscMsaReference?.trim()?.takeIf { it.isNotEmpty() },
                                verifiedSunnahUrl = h.verifiedSunnahUrl?.trim()?.takeIf { it.isNotEmpty() },
                                additionalReferencesJson = h.additionalReferences.takeIf { it.isNotEmpty() }?.let {
                                    json.encodeToString(it)
                                }
                            )
                        )
                    )
                    val hadithId = insertedIds.first()
                    h.sanads.forEach { s ->
                        val sanadIds = dao.insertSanads(
                            listOf(
                                KgSanadEntity(
                                    databaseId = dbId,
                                    hadithId = hadithId,
                                    externalId = s.externalId.trim(),
                                    label = s.label?.trim()?.takeIf { it.isNotEmpty() },
                                    chainLength = s.narrators.size,
                                    maxRank = s.maxRank,
                                    recordedDirectionNote = s.recordedDirectionNote?.trim()?.takeIf { it.isNotEmpty() }
                                )
                            )
                        )
                        val sanadId = sanadIds.first()
                        if (s.narrators.isNotEmpty()) {
                            dao.insertSanadRawis(
                                s.narrators.sortedBy { it.position }.map { link ->
                                    KgSanadRawiEntity(
                                        databaseId = dbId,
                                        sanadId = sanadId,
                                        position = link.position,
                                        rawiExternalId = link.rawiExternalId?.trim()?.takeIf { it.isNotEmpty() },
                                        displayNameArabic = link.displayNameArabic.trim(),
                                        displayNameEnglish = link.displayNameEnglish?.trim()?.takeIf { it.isNotEmpty() },
                                        transmissionPhraseArabic = link.transmissionPhraseArabic?.trim()?.takeIf { it.isNotEmpty() },
                                        isUnmatched = link.isUnmatched || link.rawiExternalId.isNullOrBlank()
                                    )
                                }
                            )
                        }
                    }
                }

                if (payload.aqwal.isNotEmpty()) {
                    dao.insertAqwal(payload.aqwal.map { q ->
                        KgAqwalEntity(
                            databaseId = dbId,
                            externalId = q.externalId?.trim()?.takeIf { it.isNotEmpty() },
                            rawiExternalId = q.rawiExternalId.trim(),
                            scholarExternalId = q.scholarExternalId?.trim()?.takeIf { it.isNotEmpty() },
                            scholarNameArabic = q.scholarNameArabic.trim(),
                            scholarNameEnglish = q.scholarNameEnglish?.trim()?.takeIf { it.isNotEmpty() },
                            statementArabic = q.statementArabic.trim(),
                            statementEnglishVerified = q.statementEnglishVerified?.trim()?.takeIf { it.isNotEmpty() },
                            sourceReference = q.sourceReference?.trim()?.takeIf { it.isNotEmpty() },
                            recordedEvaluation = q.recordedEvaluation?.trim()?.takeIf { it.isNotEmpty() }
                        )
                    })
                }

                if (payload.relations.isNotEmpty()) {
                    dao.insertRelations(payload.relations.map { rel ->
                        KgRawiRelationEntity(
                            databaseId = dbId,
                            rawiExternalId = rel.rawiExternalId.trim(),
                            relatedExternalId = rel.relatedExternalId?.trim()?.takeIf { it.isNotEmpty() },
                            relatedNameArabic = rel.relatedNameArabic.trim(),
                            relatedNameEnglish = rel.relatedNameEnglish?.trim()?.takeIf { it.isNotEmpty() },
                            relationType = rel.relationType.trim().uppercase()
                        )
                    })
                }
            }

            _progress.value = KgImportProgress.Completed(
                "Imported ${payload.nameEnglish}: ${payload.hadiths.size} hadiths, ${payload.rawis.size} narrators, ${payload.aqwal.size} scholarly statements."
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            _progress.value = KgImportProgress.Failed(e.localizedMessage ?: "Invalid Hadith KG JSON format.")
        }
    }

    suspend fun removeDatabase(db: AdvancedDatabaseEntity) = withContext(Dispatchers.IO) {
        db.localFilePath?.let { path ->
            runCatching { File(path).delete() }
        }
        runCatching { File(storageDir(), "${db.slug}.original.db").delete() }
        runCatching { File(storageDir(), "${db.slug}.db").delete() }
        val dao = database.hadithKgDao()
        if (db.slug == HadithDatabase.HADITH_KG_SLUG) {
            // Keep catalog entry for Hadith KG visible as uninstalled
            dao.clearHadithsForDatabase(db.id)
            dao.clearRawisForDatabase(db.id)
            dao.clearScholarsForDatabase(db.id)
            dao.clearAqwalForDatabase(db.id)
            dao.clearRelationsForDatabase(db.id)
            dao.upsertDatabase(
                db.copy(
                    localFilePath = null,
                    fileSizeBytes = 0L,
                    isInstalled = false,
                    hadithCount = 0,
                    sanadCount = 0,
                    rawiCount = 0,
                    scholarCount = 0,
                    aqwalCount = 0,
                    schemaSummaryJson = null,
                    installedAtEpochMs = null
                )
            )
        } else {
            dao.deleteDatabaseById(db.id)
        }
    }
}
