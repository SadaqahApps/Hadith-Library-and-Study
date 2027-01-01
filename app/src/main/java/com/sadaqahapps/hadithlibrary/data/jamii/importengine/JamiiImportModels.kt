package com.sadaqahapps.hadithlibrary.data.jamii.importengine

import com.sadaqahapps.hadithlibrary.data.local.model.JamiiImportStatus
import kotlinx.serialization.Serializable

/**
 * Local offline source data models for the Al-Jāmiʿ narrator bulk-import engine.
 *
 * These DTOs represent a neutral JSON / JSONL interchange format for local user-supplied
 * import files. They do NOT model any remote API endpoint or fabricated dataset.
 * All original Arabic fields are preserved verbatim without normalization or rewriting.
 */
@Serializable
data class JamiiSourceBookInput(
    val jamiiSourceId: String? = null,
    val titleArabic: String,
    val titleEnglish: String? = null,
    val authorArabic: String,
    val authorEnglish: String? = null,
    val authorDeathYearHijri: Int? = null,
    val editionNote: String? = null,
    val publisher: String? = null,
    val publicationYear: String? = null,
    val volumeCount: Int? = null,
    val originalReferenceCode: String? = null,
    val sourceUrl: String? = null
)

@Serializable
data class JamiiCriticInput(
    val jamiiCriticId: String? = null,
    val nameArabic: String,
    val nameEnglish: String? = null,
    val deathYearHijri: Int? = null,
    val deathYearRaw: String? = null,
    val biographicalNoteArabic: String? = null,
    val linkedJamiiRawiId: String? = null
)

@Serializable
data class JamiiAltNameInput(
    val nameArabic: String,
    val nameEnglish: String? = null,
    val nameFormType: String = "OTHER",
    val source: JamiiSourceBookInput? = null,
    val sourceContentId: String? = null,
    val sourceUrl: String? = null
)

@Serializable
data class JamiiAttributeInput(
    val attributeType: String,
    val valueArabic: String,
    val valueEnglish: String? = null,
    val attributionScholarName: String? = null,
    val source: JamiiSourceBookInput? = null,
    val sourceBookName: String? = null,
    val volumeNumber: String? = null,
    val pageNumber: String? = null,
    val sourceContentId: String? = null,
    val isContradictory: Boolean = false,
    val sourceUrl: String? = null
)

@Serializable
data class JamiiBiographyInput(
    val sourceBookName: String,
    val authorName: String,
    val volumeNumber: String? = null,
    val pageNumber: String? = null,
    val biographyArabic: String,
    val sourceContentId: String? = null,
    val editionNote: String? = null,
    val sourceUrl: String? = null,
    val source: JamiiSourceBookInput? = null
)

@Serializable
data class JamiiVitalReportInput(
    val reportType: String,
    val reportedYearValue: String? = null,
    val reportedYearHijriNumeric: Int? = null,
    val reportedPlaceArabic: String? = null,
    val attributionScholarName: String,
    val sourceBookName: String,
    val statementArabic: String,
    val isContradictoryReport: Boolean = false,
    val volumeNumber: String? = null,
    val pageNumber: String? = null,
    val sourceContentId: String? = null,
    val sourceUrl: String? = null,
    val source: JamiiSourceBookInput? = null,
    val critic: JamiiCriticInput? = null
)

@Serializable
data class JamiiJarhTadilInput(
    val criticNameArabic: String,
    val criticNameEnglish: String? = null,
    val evaluationCategory: String? = null,
    val statementArabic: String,
    val sourceBookName: String,
    val volumeNumber: String? = null,
    val pageNumber: String? = null,
    val sourceContentId: String? = null,
    val editionNote: String? = null,
    val sourceUrl: String? = null,
    val source: JamiiSourceBookInput? = null,
    val critic: JamiiCriticInput? = null
)

@Serializable
data class JamiiRelationInput(
    val relatedJamiiRawiId: String? = null,
    val relatedNameArabic: String,
    val relatedNameEnglish: String? = null,
    val relationType: String,
    val transmissionNoteArabic: String? = null,
    val sourceReference: String? = null,
    val volumeNumber: String? = null,
    val pageNumber: String? = null,
    val sourceContentId: String? = null,
    val sourceUrl: String? = null,
    val source: JamiiSourceBookInput? = null
)

@Serializable
data class JamiiTransmissionEvidenceInput(
    val sourceBookTitle: String,
    val authorName: String,
    val volumeNumber: String? = null,
    val pageNumber: String? = null,
    val hadithOrReferenceNumber: String? = null,
    val originalContentSnippetArabic: String? = null,
    val sourceContentId: String? = null,
    val relatedJamiiRawiId: String? = null,
    val transmissionType: String? = null,
    val editionNote: String? = null,
    val sourceUrl: String? = null,
    val source: JamiiSourceBookInput? = null
)

@Serializable
data class JamiiNarratorImportRecord(
    val jamiiRawiId: String,
    val fullNameArabic: String,
    val nameEnglish: String? = null,
    val alternativeNamesRaw: List<String>? = null,
    val kunyah: String? = null,
    val lineage: String? = null,
    val generationTabaqa: String? = null,
    val primaryLocation: String? = null,
    val classificationStatus: String? = null,
    val isStub: Boolean = false,
    val sourceDatasetId: String? = null,
    val alternativeNames: List<JamiiAltNameInput> = emptyList(),
    val attributes: List<JamiiAttributeInput> = emptyList(),
    val biographies: List<JamiiBiographyInput> = emptyList(),
    val vitalReports: List<JamiiVitalReportInput> = emptyList(),
    val jarhTadilStatements: List<JamiiJarhTadilInput> = emptyList(),
    val relations: List<JamiiRelationInput> = emptyList(),
    val transmissionEvidence: List<JamiiTransmissionEvidenceInput> = emptyList()
)

@Serializable
data class JamiiImportEnvelope(
    val datasetIdentifier: String? = null,
    val datasetVersion: String? = null,
    val records: List<JamiiNarratorImportRecord> = emptyList()
)

enum class JamiiImportFormat {
    AUTO,
    JSON,
    JSONL
}

enum class JamiiErrorStage {
    PARSE,
    VALIDATION,
    PERSISTENCE
}

data class JamiiRecordError(
    val recordIndex: Long,
    val lineNumber: Long? = null,
    val jamiiRawiId: String? = null,
    val stage: JamiiErrorStage,
    val reason: String,
    val rawPreview: String? = null
)

data class JamiiImportOptions(
    val datasetIdentifier: String,
    val datasetVersion: String? = null,
    val sourceChecksumSha256: String? = null,
    val batchSize: Int = DEFAULT_BATCH_SIZE,
    val resumeFromCursor: String? = null,
    val format: JamiiImportFormat = JamiiImportFormat.AUTO,
    val stopAfterRecords: Long? = null
) {
    init {
        require(datasetIdentifier.isNotBlank()) { "datasetIdentifier must not be blank" }
        require(batchSize in 1..MAX_BATCH_SIZE) { "batchSize must be between 1 and $MAX_BATCH_SIZE" }
        if (stopAfterRecords != null) {
            require(stopAfterRecords > 0L) { "stopAfterRecords must be positive" }
        }
    }

    companion object {
        const val DEFAULT_BATCH_SIZE = 250
        const val MAX_BATCH_SIZE = 2000
    }
}

sealed interface JamiiParsedItem {
    val recordIndex: Long
    val lineNumber: Long?

    data class ValidRecord(
        override val recordIndex: Long,
        override val lineNumber: Long?,
        val record: JamiiNarratorImportRecord
    ) : JamiiParsedItem

    data class ParseFailure(
        override val recordIndex: Long,
        override val lineNumber: Long?,
        val error: JamiiRecordError
    ) : JamiiParsedItem
}

data class JamiiBatchCommitResult(
    val narratorsInserted: Int = 0,
    val narratorsUpdated: Int = 0,
    val narratorsSkipped: Int = 0,
    val childRecordsInserted: Int = 0,
    val duplicatesSkipped: Int = 0,
    val relationsLinked: Int = 0,
    val errors: List<JamiiRecordError> = emptyList()
)

data class JamiiImportProgress(
    val isRunning: Boolean = false,
    val batchId: Long? = null,
    val datasetIdentifier: String? = null,
    val status: String = JamiiImportStatus.IN_PROGRESS,
    val processedRecords: Long = 0,
    val narratorsInserted: Int = 0,
    val narratorsUpdated: Int = 0,
    val narratorsSkipped: Int = 0,
    val childRecordsInserted: Int = 0,
    val duplicatesSkipped: Int = 0,
    val failedRecords: Int = 0,
    val lastCursor: String? = null,
    val message: String? = null
)

data class JamiiImportReport(
    val batchId: Long,
    val datasetIdentifier: String,
    val status: String,
    val processedRecords: Long,
    val narratorsInserted: Int,
    val narratorsUpdated: Int,
    val narratorsSkipped: Int,
    val childRecordsInserted: Int,
    val duplicatesSkipped: Int,
    val failedRecords: Int,
    val resumeCursor: String?,
    val errors: List<JamiiRecordError>,
    val durationMs: Long,
    val cancelled: Boolean = false
)
