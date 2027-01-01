package com.sadaqahapps.hadithlibrary.data.jamii.importengine

import androidx.room.withTransaction
import com.sadaqahapps.hadithlibrary.data.local.HadithDatabase
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiBiographyEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiCriticEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiImportBatchEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiJarhTadilEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiNarratorAltNameEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiNarratorAttributeEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiNarratorEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiRelationEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiSourceBookEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiTransmissionEvidenceEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiVitalReportEntity
import com.sadaqahapps.hadithlibrary.data.local.model.JamiiAttributeType
import com.sadaqahapps.hadithlibrary.data.local.model.JamiiContentHasher
import com.sadaqahapps.hadithlibrary.data.local.model.JamiiImportStatus
import com.sadaqahapps.hadithlibrary.data.local.model.JamiiNameFormType
import com.sadaqahapps.hadithlibrary.data.local.model.JamiiNarratorFullRecord
import com.sadaqahapps.hadithlibrary.data.local.model.JamiiRelationType
import com.sadaqahapps.hadithlibrary.data.local.model.JamiiVitalReportType
import com.sadaqahapps.hadithlibrary.data.search.ArabicTextNormalizer
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Transactional repository backing the Stage 2 Al-Jāmiʿ narrator bulk-import engine.
 *
 * Guarantees:
 * - Strictly reads and writes only `jamii_*` tables; never modifies Hadith-KG (`kg_*`) records.
 * - Preserves all original Arabic text verbatim (only `*Normalized` search columns are normalized).
 * - Preserves all source identifiers (`jamiiRawiId`, `sourceContentId`, `jamiiSourceId`, `jamiiCriticId`, `sourceUrl`).
 * - Uses cascade-safe upserts and `OnConflictStrategy.IGNORE` duplicate detection via SHA-256 content hashes.
 * - Wraps each batch in a Room transaction, falling back to per-record transactions on failure
 *   so valid records are never lost due to a single offending record.
 */
class JamiiImportRepository(
    private val database: HadithDatabase,
    private val json: Json = JamiiImportParser.defaultJson
) {
    private val dao = database.jamiiNarratorDao()

    fun observeImportHistory(): Flow<List<JamiiImportBatchEntity>> =
        dao.observeImportBatches()

    suspend fun getImportBatchById(batchId: Long): JamiiImportBatchEntity? =
        dao.getImportBatchById(batchId)

    suspend fun getLatestImportBatch(datasetIdentifier: String): JamiiImportBatchEntity? =
        dao.getLatestImportBatch(datasetIdentifier)

    suspend fun getNarratorCount(): Int =
        dao.getNarratorCount()

    suspend fun getFullNarratorRecord(jamiiRawiId: String): JamiiNarratorFullRecord? =
        dao.getFullNarratorRecord(jamiiRawiId)

    suspend fun startImportBatch(
        datasetIdentifier: String,
        datasetVersion: String?,
        sourceChecksumSha256: String?,
        initialResumeCursor: String?,
        startedAtEpochMs: Long = System.currentTimeMillis()
    ): Long {
        return dao.insertImportBatch(
            JamiiImportBatchEntity(
                datasetIdentifier = datasetIdentifier,
                datasetVersion = datasetVersion,
                sourceChecksumSha256 = sourceChecksumSha256,
                status = JamiiImportStatus.IN_PROGRESS,
                startedAtEpochMs = startedAtEpochMs,
                resumeCursor = initialResumeCursor
            )
        )
    }

    suspend fun updateImportBatch(
        batchId: Long,
        status: String,
        resumeCursor: String?,
        narratorsInserted: Int,
        narratorsUpdated: Int,
        narratorsSkipped: Int,
        childRecordsInserted: Int,
        duplicatesSkipped: Int,
        errorMessage: String? = null,
        completedAtEpochMs: Long? = null
    ) {
        val existing = dao.getImportBatchById(batchId) ?: return
        dao.updateImportBatch(
            existing.copy(
                status = status,
                resumeCursor = resumeCursor,
                narratorsInserted = narratorsInserted,
                narratorsUpdated = narratorsUpdated,
                narratorsSkipped = narratorsSkipped,
                childRecordsInserted = childRecordsInserted,
                duplicatesSkipped = duplicatesSkipped,
                errorMessage = errorMessage,
                completedAtEpochMs = completedAtEpochMs
            )
        )
    }

    /**
     * Commits a chunk of parsed narrator records inside a single database transaction.
     * If a database-level exception aborts the batch, automatically retries each record in its
     * own transaction so valid records succeed and only failing records are reported.
     */
    suspend fun commitBatch(
        batchId: Long,
        datasetIdentifier: String,
        items: List<JamiiParsedItem.ValidRecord>,
        nowEpochMs: Long = System.currentTimeMillis()
    ): JamiiBatchCommitResult {
        if (items.isEmpty()) return JamiiBatchCommitResult()

        return try {
            database.withTransaction {
                val accumulator = MutableBatchAccumulator()
                val sourceCache = HashMap<String, Long>()
                val criticCache = HashMap<String, Long>()
                for (item in items) {
                    persistSingleRecordLocked(
                        batchId = batchId,
                        datasetIdentifier = datasetIdentifier,
                        item = item,
                        nowEpochMs = nowEpochMs,
                        sourceCache = sourceCache,
                        criticCache = criticCache,
                        accumulator = accumulator
                    )
                }
                accumulator.relationsLinked += linkPendingRelationsWithinJamii()
                accumulator.toResult()
            }
        } catch (_: Exception) {
            // Isolate failing record(s) without losing valid records in this batch
            val accumulator = MutableBatchAccumulator()
            for (item in items) {
                try {
                    database.withTransaction {
                        val sourceCache = HashMap<String, Long>()
                        val criticCache = HashMap<String, Long>()
                        persistSingleRecordLocked(
                            batchId = batchId,
                            datasetIdentifier = datasetIdentifier,
                            item = item,
                            nowEpochMs = nowEpochMs,
                            sourceCache = sourceCache,
                            criticCache = criticCache,
                            accumulator = accumulator
                        )
                    }
                } catch (recordEx: Exception) {
                    accumulator.errors.add(
                        JamiiRecordError(
                            recordIndex = item.recordIndex,
                            lineNumber = item.lineNumber,
                            jamiiRawiId = item.record.jamiiRawiId.takeIf { it.isNotBlank() },
                            stage = JamiiErrorStage.PERSISTENCE,
                            reason = recordEx.message ?: recordEx::class.java.simpleName
                        )
                    )
                }
            }
            accumulator.relationsLinked += linkPendingRelationsWithinJamii()
            accumulator.toResult()
        }
    }

    /**
     * Resolves `relatedNarratorInternalId` strictly within `jamii_narrators` for relations whose
     * target Al-Jāmiʿ narrator arrived after the relation itself (forward references across batches).
     * Never touches Hadith-KG identifiers.
     */
    suspend fun linkPendingRelationsWithinJamii(): Int {
        val db = database.openHelper.writableDatabase
        db.execSQL(
            """
            UPDATE jamii_teacher_student_relations
            SET relatedNarratorInternalId = (
                SELECT n.id
                FROM jamii_narrators n
                WHERE n.jamiiRawiId = jamii_teacher_student_relations.relatedJamiiRawiId
                LIMIT 1
            )
            WHERE relatedNarratorInternalId IS NULL
              AND relatedJamiiRawiId IS NOT NULL
              AND EXISTS (
                  SELECT 1
                  FROM jamii_narrators n
                  WHERE n.jamiiRawiId = jamii_teacher_student_relations.relatedJamiiRawiId
              )
            """.trimIndent()
        )
        return db.compileStatement("SELECT changes()").use { it.simpleQueryForLong().toInt() }
    }

    private suspend fun persistSingleRecordLocked(
        batchId: Long,
        datasetIdentifier: String,
        item: JamiiParsedItem.ValidRecord,
        nowEpochMs: Long,
        sourceCache: MutableMap<String, Long>,
        criticCache: MutableMap<String, Long>,
        accumulator: MutableBatchAccumulator
    ) {
        val record = item.record
        val rawiId = record.jamiiRawiId.trim()
        if (rawiId.isEmpty()) {
            accumulator.errors.add(
                JamiiRecordError(
                    recordIndex = item.recordIndex,
                    lineNumber = item.lineNumber,
                    stage = JamiiErrorStage.VALIDATION,
                    reason = "jamiiRawiId must not be blank"
                )
            )
            return
        }
        if (record.fullNameArabic.isBlank()) {
            accumulator.errors.add(
                JamiiRecordError(
                    recordIndex = item.recordIndex,
                    lineNumber = item.lineNumber,
                    jamiiRawiId = rawiId,
                    stage = JamiiErrorStage.VALIDATION,
                    reason = "fullNameArabic must not be blank"
                )
            )
            return
        }

        val altNamesJson = record.alternativeNamesRaw?.takeIf { it.isNotEmpty() }?.let {
            json.encodeToString(it)
        }
        val normalizedName = ArabicTextNormalizer.normalizeForSearch(record.fullNameArabic)
        val effectiveDatasetId = record.sourceDatasetId?.takeIf { it.isNotBlank() } ?: datasetIdentifier
        val recordChecksum = JamiiContentHasher.sha256Hex(
            "NARRATOR",
            rawiId,
            record.fullNameArabic,
            record.nameEnglish,
            altNamesJson,
            record.kunyah,
            record.lineage,
            record.generationTabaqa,
            record.primaryLocation,
            record.classificationStatus,
            record.isStub.toString(),
            effectiveDatasetId
        )

        val existing = dao.getNarratorByRawiId(rawiId)
        val narratorInternalId: Long
        if (existing == null) {
            narratorInternalId = dao.upsertNarratorPreservingChildren(
                JamiiNarratorEntity(
                    jamiiRawiId = rawiId,
                    fullNameArabic = record.fullNameArabic, // Verbatim Arabic preserved
                    arabicNameNormalized = normalizedName,
                    nameEnglish = record.nameEnglish,
                    alternativeNamesJson = altNamesJson,
                    kunyah = record.kunyah,
                    lineage = record.lineage,
                    generationTabaqa = record.generationTabaqa,
                    primaryLocation = record.primaryLocation,
                    classificationStatus = record.classificationStatus,
                    isStub = record.isStub,
                    sourceDatasetId = effectiveDatasetId,
                    recordChecksumSha256 = recordChecksum,
                    importBatchId = batchId,
                    updatedAtEpochMs = nowEpochMs
                )
            )
            accumulator.narratorsInserted++
        } else {
            val merged = existing.copy(
                fullNameArabic = record.fullNameArabic,
                arabicNameNormalized = normalizedName,
                nameEnglish = record.nameEnglish ?: existing.nameEnglish,
                alternativeNamesJson = altNamesJson ?: existing.alternativeNamesJson,
                kunyah = record.kunyah ?: existing.kunyah,
                lineage = record.lineage ?: existing.lineage,
                generationTabaqa = record.generationTabaqa ?: existing.generationTabaqa,
                primaryLocation = record.primaryLocation ?: existing.primaryLocation,
                classificationStatus = record.classificationStatus ?: existing.classificationStatus,
                isStub = existing.isStub && record.isStub,
                sourceDatasetId = effectiveDatasetId,
                recordChecksumSha256 = recordChecksum,
                importBatchId = batchId,
                updatedAtEpochMs = nowEpochMs
            )
            val contentChanged =
                merged.fullNameArabic != existing.fullNameArabic ||
                    merged.nameEnglish != existing.nameEnglish ||
                    merged.alternativeNamesJson != existing.alternativeNamesJson ||
                    merged.kunyah != existing.kunyah ||
                    merged.lineage != existing.lineage ||
                    merged.generationTabaqa != existing.generationTabaqa ||
                    merged.primaryLocation != existing.primaryLocation ||
                    merged.classificationStatus != existing.classificationStatus ||
                    merged.isStub != existing.isStub ||
                    merged.recordChecksumSha256 != existing.recordChecksumSha256

            if (contentChanged) {
                dao.updateNarrator(merged)
                accumulator.narratorsUpdated++
            } else {
                accumulator.narratorsSkipped++
            }
            narratorInternalId = existing.id
        }

        // 1. Alternative names
        if (record.alternativeNames.isNotEmpty()) {
            val entities = ArrayList<JamiiNarratorAltNameEntity>(record.alternativeNames.size)
            for (alt in record.alternativeNames) {
                if (alt.nameArabic.isBlank()) {
                    accumulator.errors.add(
                        JamiiRecordError(
                            recordIndex = item.recordIndex,
                            lineNumber = item.lineNumber,
                            jamiiRawiId = rawiId,
                            stage = JamiiErrorStage.VALIDATION,
                            reason = "Alternative nameArabic must not be blank"
                        )
                    )
                    continue
                }
                val sourceId = resolveSourceBookId(alt.source, sourceCache)
                val formType = normalizeNameFormType(alt.nameFormType)
                val effectiveUrl = alt.sourceUrl ?: alt.source?.sourceUrl
                entities.add(
                    JamiiNarratorAltNameEntity(
                        narratorInternalId = narratorInternalId,
                        jamiiRawiId = rawiId,
                        nameArabic = alt.nameArabic, // Verbatim
                        nameArabicNormalized = ArabicTextNormalizer.normalizeForSearch(alt.nameArabic),
                        nameEnglish = alt.nameEnglish,
                        nameFormType = formType,
                        sourceBookId = sourceId,
                        sourceContentId = alt.sourceContentId,
                        contentHash = JamiiContentHasher.sha256Hex(
                            "ALT",
                            rawiId,
                            alt.nameArabic,
                            alt.nameEnglish,
                            formType,
                            alt.source?.jamiiSourceId,
                            alt.sourceContentId,
                            effectiveUrl
                        ),
                        importBatchId = batchId,
                        sourceUrl = effectiveUrl
                    )
                )
            }
            recordChildInsertResults(dao.insertAlternativeNames(entities), accumulator)
        }

        // 2. Classifications, generations, and locations
        if (record.attributes.isNotEmpty()) {
            val entities = ArrayList<JamiiNarratorAttributeEntity>(record.attributes.size)
            for (attr in record.attributes) {
                val normalizedType = normalizeAttributeType(attr.attributeType)
                if (normalizedType == null) {
                    accumulator.errors.add(
                        JamiiRecordError(
                            recordIndex = item.recordIndex,
                            lineNumber = item.lineNumber,
                            jamiiRawiId = rawiId,
                            stage = JamiiErrorStage.VALIDATION,
                            reason = "Unsupported attributeType '${attr.attributeType}'"
                        )
                    )
                    continue
                }
                if (attr.valueArabic.isBlank()) {
                    accumulator.errors.add(
                        JamiiRecordError(
                            recordIndex = item.recordIndex,
                            lineNumber = item.lineNumber,
                            jamiiRawiId = rawiId,
                            stage = JamiiErrorStage.VALIDATION,
                            reason = "Attribute valueArabic must not be blank"
                        )
                    )
                    continue
                }
                val sourceId = resolveSourceBookId(attr.source, sourceCache)
                val effectiveSourceName = attr.sourceBookName ?: attr.source?.titleArabic
                val effectiveUrl = attr.sourceUrl ?: attr.source?.sourceUrl
                entities.add(
                    JamiiNarratorAttributeEntity(
                        narratorInternalId = narratorInternalId,
                        jamiiRawiId = rawiId,
                        attributeType = normalizedType,
                        valueArabic = attr.valueArabic, // Verbatim
                        valueArabicNormalized = ArabicTextNormalizer.normalizeForSearch(attr.valueArabic),
                        valueEnglish = attr.valueEnglish,
                        attributionScholarName = attr.attributionScholarName,
                        sourceBookId = sourceId,
                        sourceBookName = effectiveSourceName,
                        volumeNumber = attr.volumeNumber,
                        pageNumber = attr.pageNumber,
                        sourceContentId = attr.sourceContentId,
                        isContradictory = attr.isContradictory,
                        contentHash = JamiiContentHasher.sha256Hex(
                            "ATTR",
                            rawiId,
                            normalizedType,
                            attr.valueArabic,
                            attr.valueEnglish,
                            attr.attributionScholarName,
                            effectiveSourceName,
                            attr.volumeNumber,
                            attr.pageNumber,
                            attr.sourceContentId,
                            effectiveUrl
                        ),
                        importBatchId = batchId,
                        sourceUrl = effectiveUrl
                    )
                )
            }
            recordChildInsertResults(dao.insertAttributes(entities), accumulator)
        }

        // 3. Multiple biographies per narrator
        if (record.biographies.isNotEmpty()) {
            val entities = ArrayList<JamiiBiographyEntity>(record.biographies.size)
            for (bio in record.biographies) {
                if (bio.sourceBookName.isBlank() || bio.authorName.isBlank() || bio.biographyArabic.isBlank()) {
                    accumulator.errors.add(
                        JamiiRecordError(
                            recordIndex = item.recordIndex,
                            lineNumber = item.lineNumber,
                            jamiiRawiId = rawiId,
                            stage = JamiiErrorStage.VALIDATION,
                            reason = "Biography requires non-blank sourceBookName, authorName, and biographyArabic"
                        )
                    )
                    continue
                }
                val sourceId = resolveSourceBookId(bio.source, sourceCache)
                val effectiveUrl = bio.sourceUrl ?: bio.source?.sourceUrl
                entities.add(
                    JamiiBiographyEntity(
                        narratorInternalId = narratorInternalId,
                        jamiiRawiId = rawiId,
                        sourceBookName = bio.sourceBookName, // Verbatim
                        authorName = bio.authorName, // Verbatim
                        volumeNumber = bio.volumeNumber,
                        pageNumber = bio.pageNumber,
                        biographyArabic = bio.biographyArabic, // Verbatim
                        sourceContentId = bio.sourceContentId,
                        editionNote = bio.editionNote ?: bio.source?.editionNote,
                        sourceBookId = sourceId,
                        contentHash = JamiiContentHasher.sha256Hex(
                            "BIO",
                            rawiId,
                            bio.source?.jamiiSourceId,
                            bio.sourceBookName,
                            bio.authorName,
                            bio.volumeNumber,
                            bio.pageNumber,
                            bio.sourceContentId,
                            bio.editionNote,
                            effectiveUrl,
                            bio.biographyArabic
                        ),
                        importBatchId = batchId,
                        sourceUrl = effectiveUrl
                    )
                )
            }
            recordChildInsertResults(dao.insertBiographies(entities), accumulator)
        }

        // 4. Birth and death reports (preserving contradictory reports side-by-side)
        if (record.vitalReports.isNotEmpty()) {
            val entities = ArrayList<JamiiVitalReportEntity>(record.vitalReports.size)
            for (report in record.vitalReports) {
                val normalizedType = normalizeVitalReportType(report.reportType)
                if (normalizedType == null) {
                    accumulator.errors.add(
                        JamiiRecordError(
                            recordIndex = item.recordIndex,
                            lineNumber = item.lineNumber,
                            jamiiRawiId = rawiId,
                            stage = JamiiErrorStage.VALIDATION,
                            reason = "Unsupported vital reportType '${report.reportType}'"
                        )
                    )
                    continue
                }
                if (report.attributionScholarName.isBlank() ||
                    report.sourceBookName.isBlank() ||
                    report.statementArabic.isBlank()
                ) {
                    accumulator.errors.add(
                        JamiiRecordError(
                            recordIndex = item.recordIndex,
                            lineNumber = item.lineNumber,
                            jamiiRawiId = rawiId,
                            stage = JamiiErrorStage.VALIDATION,
                            reason = "Vital report requires non-blank attributionScholarName, sourceBookName, and statementArabic"
                        )
                    )
                    continue
                }
                val sourceId = resolveSourceBookId(report.source, sourceCache)
                val criticId = resolveCriticId(report.critic, criticCache)
                val effectiveUrl = report.sourceUrl ?: report.source?.sourceUrl
                entities.add(
                    JamiiVitalReportEntity(
                        narratorInternalId = narratorInternalId,
                        jamiiRawiId = rawiId,
                        reportType = normalizedType,
                        reportedYearValue = report.reportedYearValue,
                        attributionScholarName = report.attributionScholarName, // Verbatim
                        sourceBookName = report.sourceBookName, // Verbatim
                        statementArabic = report.statementArabic, // Verbatim
                        isContradictoryReport = report.isContradictoryReport,
                        sourceBookId = sourceId,
                        criticId = criticId,
                        volumeNumber = report.volumeNumber,
                        pageNumber = report.pageNumber,
                        sourceContentId = report.sourceContentId,
                        reportedYearHijriNumeric = report.reportedYearHijriNumeric,
                        reportedPlaceArabic = report.reportedPlaceArabic, // Verbatim
                        contentHash = JamiiContentHasher.sha256Hex(
                            "VITAL",
                            rawiId,
                            normalizedType,
                            report.reportedYearValue,
                            report.reportedYearHijriNumeric?.toString(),
                            report.reportedPlaceArabic,
                            report.critic?.jamiiCriticId,
                            report.attributionScholarName,
                            report.source?.jamiiSourceId,
                            report.sourceBookName,
                            report.volumeNumber,
                            report.pageNumber,
                            report.sourceContentId,
                            effectiveUrl,
                            report.statementArabic
                        ),
                        importBatchId = batchId,
                        sourceUrl = effectiveUrl
                    )
                )
            }
            recordChildInsertResults(dao.insertVitalReports(entities), accumulator)
        }

        // 5. Jarḥ wa-Taʿdīl statements with exact Arabic wording and critic identities
        if (record.jarhTadilStatements.isNotEmpty()) {
            val entities = ArrayList<JamiiJarhTadilEntity>(record.jarhTadilStatements.size)
            for (jt in record.jarhTadilStatements) {
                if (jt.criticNameArabic.isBlank() || jt.statementArabic.isBlank() || jt.sourceBookName.isBlank()) {
                    accumulator.errors.add(
                        JamiiRecordError(
                            recordIndex = item.recordIndex,
                            lineNumber = item.lineNumber,
                            jamiiRawiId = rawiId,
                            stage = JamiiErrorStage.VALIDATION,
                            reason = "Jarh wa-Tadil statement requires non-blank criticNameArabic, statementArabic, and sourceBookName"
                        )
                    )
                    continue
                }
                val sourceId = resolveSourceBookId(jt.source, sourceCache)
                val effectiveCriticInput = jt.critic ?: JamiiCriticInput(
                    nameArabic = jt.criticNameArabic,
                    nameEnglish = jt.criticNameEnglish
                )
                val criticId = resolveCriticId(effectiveCriticInput, criticCache)
                val effectiveUrl = jt.sourceUrl ?: jt.source?.sourceUrl
                entities.add(
                    JamiiJarhTadilEntity(
                        narratorInternalId = narratorInternalId,
                        jamiiRawiId = rawiId,
                        criticNameArabic = jt.criticNameArabic, // Verbatim
                        criticNameEnglish = jt.criticNameEnglish,
                        evaluationCategory = jt.evaluationCategory,
                        statementArabic = jt.statementArabic, // Verbatim
                        sourceBookName = jt.sourceBookName, // Verbatim
                        volumeNumber = jt.volumeNumber,
                        pageNumber = jt.pageNumber,
                        sourceContentId = jt.sourceContentId,
                        criticId = criticId,
                        sourceBookId = sourceId,
                        editionNote = jt.editionNote ?: jt.source?.editionNote,
                        contentHash = JamiiContentHasher.sha256Hex(
                            "JT",
                            rawiId,
                            effectiveCriticInput.jamiiCriticId,
                            jt.criticNameArabic,
                            jt.evaluationCategory,
                            jt.source?.jamiiSourceId,
                            jt.sourceBookName,
                            jt.volumeNumber,
                            jt.pageNumber,
                            jt.sourceContentId,
                            jt.editionNote,
                            effectiveUrl,
                            jt.statementArabic
                        ),
                        importBatchId = batchId,
                        sourceUrl = effectiveUrl
                    )
                )
            }
            recordChildInsertResults(dao.insertJarhTadil(entities), accumulator)
        }

        // 6. Teacher / student relations (strictly linked to Al-Jāmiʿ IDs only)
        if (record.relations.isNotEmpty()) {
            val entities = ArrayList<JamiiRelationEntity>(record.relations.size)
            for (rel in record.relations) {
                val normalizedType = normalizeRelationType(rel.relationType)
                if (normalizedType == null) {
                    accumulator.errors.add(
                        JamiiRecordError(
                            recordIndex = item.recordIndex,
                            lineNumber = item.lineNumber,
                            jamiiRawiId = rawiId,
                            stage = JamiiErrorStage.VALIDATION,
                            reason = "Unsupported relationType '${rel.relationType}'"
                        )
                    )
                    continue
                }
                if (rel.relatedNameArabic.isBlank()) {
                    accumulator.errors.add(
                        JamiiRecordError(
                            recordIndex = item.recordIndex,
                            lineNumber = item.lineNumber,
                            jamiiRawiId = rawiId,
                            stage = JamiiErrorStage.VALIDATION,
                            reason = "Relation relatedNameArabic must not be blank"
                        )
                    )
                    continue
                }
                val sourceId = resolveSourceBookId(rel.source, sourceCache)
                val targetRawiId = rel.relatedJamiiRawiId?.trim()?.takeIf { it.isNotEmpty() }
                val targetInternalId = targetRawiId?.let { dao.getNarratorByRawiId(it)?.id }
                val effectiveUrl = rel.sourceUrl ?: rel.source?.sourceUrl
                entities.add(
                    JamiiRelationEntity(
                        narratorInternalId = narratorInternalId,
                        jamiiRawiId = rawiId,
                        relatedJamiiRawiId = targetRawiId,
                        relatedNameArabic = rel.relatedNameArabic, // Verbatim
                        relatedNameEnglish = rel.relatedNameEnglish,
                        relationType = normalizedType,
                        transmissionNoteArabic = rel.transmissionNoteArabic, // Verbatim
                        sourceReference = rel.sourceReference,
                        relatedNarratorInternalId = targetInternalId,
                        sourceBookId = sourceId,
                        volumeNumber = rel.volumeNumber,
                        pageNumber = rel.pageNumber,
                        sourceContentId = rel.sourceContentId,
                        contentHash = JamiiContentHasher.sha256Hex(
                            "REL",
                            rawiId,
                            normalizedType,
                            targetRawiId,
                            rel.relatedNameArabic,
                            rel.transmissionNoteArabic,
                            rel.sourceReference,
                            rel.source?.jamiiSourceId,
                            rel.volumeNumber,
                            rel.pageNumber,
                            rel.sourceContentId,
                            effectiveUrl
                        ),
                        importBatchId = batchId,
                        sourceUrl = effectiveUrl
                    )
                )
            }
            recordChildInsertResults(dao.insertRelations(entities), accumulator)
        }

        // 7. Extended transmission evidence
        if (record.transmissionEvidence.isNotEmpty()) {
            val entities = ArrayList<JamiiTransmissionEvidenceEntity>(record.transmissionEvidence.size)
            for (ev in record.transmissionEvidence) {
                if (ev.sourceBookTitle.isBlank() || ev.authorName.isBlank()) {
                    accumulator.errors.add(
                        JamiiRecordError(
                            recordIndex = item.recordIndex,
                            lineNumber = item.lineNumber,
                            jamiiRawiId = rawiId,
                            stage = JamiiErrorStage.VALIDATION,
                            reason = "Transmission evidence requires non-blank sourceBookTitle and authorName"
                        )
                    )
                    continue
                }
                val sourceId = resolveSourceBookId(ev.source, sourceCache)
                val effectiveUrl = ev.sourceUrl ?: ev.source?.sourceUrl
                entities.add(
                    JamiiTransmissionEvidenceEntity(
                        narratorInternalId = narratorInternalId,
                        jamiiRawiId = rawiId,
                        sourceBookTitle = ev.sourceBookTitle, // Verbatim
                        authorName = ev.authorName, // Verbatim
                        volumeNumber = ev.volumeNumber,
                        pageNumber = ev.pageNumber,
                        hadithOrReferenceNumber = ev.hadithOrReferenceNumber,
                        originalContentSnippetArabic = ev.originalContentSnippetArabic, // Verbatim
                        sourceContentId = ev.sourceContentId,
                        relatedJamiiRawiId = ev.relatedJamiiRawiId?.trim()?.takeIf { it.isNotEmpty() },
                        transmissionType = ev.transmissionType,
                        sourceBookId = sourceId,
                        editionNote = ev.editionNote ?: ev.source?.editionNote,
                        contentHash = JamiiContentHasher.sha256Hex(
                            "EV",
                            rawiId,
                            ev.source?.jamiiSourceId,
                            ev.sourceBookTitle,
                            ev.authorName,
                            ev.volumeNumber,
                            ev.pageNumber,
                            ev.hadithOrReferenceNumber,
                            ev.sourceContentId,
                            ev.relatedJamiiRawiId,
                            ev.transmissionType,
                            effectiveUrl,
                            ev.originalContentSnippetArabic
                        ),
                        importBatchId = batchId,
                        sourceUrl = effectiveUrl
                    )
                )
            }
            recordChildInsertResults(dao.insertTransmissionEvidence(entities), accumulator)
        }
    }

    private suspend fun resolveSourceBookId(
        input: JamiiSourceBookInput?,
        cache: MutableMap<String, Long>
    ): Long? {
        if (input == null) return null
        if (input.titleArabic.isBlank() || input.authorArabic.isBlank()) return null

        val sourceKey = JamiiContentHasher.sourceKey(
            jamiiSourceId = input.jamiiSourceId,
            titleArabic = input.titleArabic,
            authorArabic = input.authorArabic,
            editionNote = input.editionNote
        )
        cache[sourceKey]?.let { return it }

        val id = dao.getOrInsertSourceBook(
            JamiiSourceBookEntity(
                jamiiSourceId = input.jamiiSourceId,
                titleArabic = input.titleArabic, // Verbatim
                titleArabicNormalized = ArabicTextNormalizer.normalizeForSearch(input.titleArabic),
                titleEnglish = input.titleEnglish,
                authorArabic = input.authorArabic, // Verbatim
                authorArabicNormalized = ArabicTextNormalizer.normalizeForSearch(input.authorArabic),
                authorEnglish = input.authorEnglish,
                authorDeathYearHijri = input.authorDeathYearHijri,
                editionNote = input.editionNote,
                publisher = input.publisher,
                publicationYear = input.publicationYear,
                volumeCount = input.volumeCount,
                originalReferenceCode = input.originalReferenceCode,
                sourceKeyHash = sourceKey,
                sourceUrl = input.sourceUrl
            )
        )
        return if (id > 0L) {
            cache[sourceKey] = id
            id
        } else {
            null
        }
    }

    private suspend fun resolveCriticId(
        input: JamiiCriticInput?,
        cache: MutableMap<String, Long>
    ): Long? {
        if (input == null || input.nameArabic.isBlank()) return null
        val criticKey = JamiiContentHasher.criticKey(
            jamiiCriticId = input.jamiiCriticId,
            nameArabic = input.nameArabic,
            deathYearRaw = input.deathYearRaw
        )
        cache[criticKey]?.let { return it }

        val id = dao.getOrInsertCritic(
            JamiiCriticEntity(
                jamiiCriticId = input.jamiiCriticId,
                nameArabic = input.nameArabic, // Verbatim
                nameArabicNormalized = ArabicTextNormalizer.normalizeForSearch(input.nameArabic),
                nameEnglish = input.nameEnglish,
                deathYearHijri = input.deathYearHijri,
                deathYearRaw = input.deathYearRaw,
                biographicalNoteArabic = input.biographicalNoteArabic, // Verbatim
                linkedJamiiRawiId = input.linkedJamiiRawiId,
                criticKeyHash = criticKey
            )
        )
        return if (id > 0L) {
            cache[criticKey] = id
            id
        } else {
            null
        }
    }

    private fun recordChildInsertResults(results: List<Long>, accumulator: MutableBatchAccumulator) {
        for (rowId in results) {
            if (rowId == -1L) {
                accumulator.duplicatesSkipped++
            } else {
                accumulator.childRecordsInserted++
            }
        }
    }

    private fun normalizeVitalReportType(raw: String): String? = when (raw.trim().uppercase()) {
        JamiiVitalReportType.BIRTH -> JamiiVitalReportType.BIRTH
        JamiiVitalReportType.DEATH -> JamiiVitalReportType.DEATH
        else -> null
    }

    private fun normalizeRelationType(raw: String): String? = when (raw.trim().uppercase()) {
        JamiiRelationType.TEACHER -> JamiiRelationType.TEACHER
        JamiiRelationType.STUDENT -> JamiiRelationType.STUDENT
        else -> null
    }

    private fun normalizeAttributeType(raw: String): String? = when (raw.trim().uppercase()) {
        JamiiAttributeType.CLASSIFICATION -> JamiiAttributeType.CLASSIFICATION
        JamiiAttributeType.GENERATION -> JamiiAttributeType.GENERATION
        JamiiAttributeType.LOCATION -> JamiiAttributeType.LOCATION
        else -> null
    }

    private fun normalizeNameFormType(raw: String): String = when (raw.trim().uppercase()) {
        JamiiNameFormType.FULL_NAME -> JamiiNameFormType.FULL_NAME
        JamiiNameFormType.KUNYAH -> JamiiNameFormType.KUNYAH
        JamiiNameFormType.LAQAB -> JamiiNameFormType.LAQAB
        JamiiNameFormType.NISBAH -> JamiiNameFormType.NISBAH
        JamiiNameFormType.NASAB -> JamiiNameFormType.NASAB
        JamiiNameFormType.ALIAS -> JamiiNameFormType.ALIAS
        JamiiNameFormType.VARIANT_SPELLING -> JamiiNameFormType.VARIANT_SPELLING
        else -> JamiiNameFormType.OTHER
    }

    private class MutableBatchAccumulator {
        var narratorsInserted: Int = 0
        var narratorsUpdated: Int = 0
        var narratorsSkipped: Int = 0
        var childRecordsInserted: Int = 0
        var duplicatesSkipped: Int = 0
        var relationsLinked: Int = 0
        val errors = mutableListOf<JamiiRecordError>()

        fun toResult() = JamiiBatchCommitResult(
            narratorsInserted = narratorsInserted,
            narratorsUpdated = narratorsUpdated,
            narratorsSkipped = narratorsSkipped,
            childRecordsInserted = childRecordsInserted,
            duplicatesSkipped = duplicatesSkipped,
            relationsLinked = relationsLinked,
            errors = errors.toList()
        )
    }
}
