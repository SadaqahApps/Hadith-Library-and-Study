package com.sadaqahapps.hadithlibrary.data.local.model

import com.sadaqahapps.hadithlibrary.data.kg.SanadNodeKind
import kotlinx.serialization.Serializable

data class SchemaTableInfo(
    val tableName: String,
    val rowCount: Long,
    val columns: List<String>
)

data class KgHadithSummary(
    val databaseId: Long,
    val hadithExternalId: String,
    val collectionArabic: String?,
    val collectionEnglish: String?,
    val hadithNumber: String?,
    val matnArabic: String,
    val matnEnglish: String?,
    val hadithGrading: String?,
    val sanadCount: Int,
    val primaryChainLength: Int
)

data class SanadNarratorLink(
    val position: Int, // Recorded order from database (0-based or 1-based)
    val sequenceNumber: Int, // 1-based UI sequence in this chain
    val rawiExternalId: String?,
    val nameArabic: String,
    val nameEnglish: String?,
    val transmissionPhraseArabic: String?,
    val isStub: Boolean,
    val isUnmatched: Boolean,
    val aqwalCount: Int,
    val nodeKind: SanadNodeKind = SanadNodeKind.NARRATOR,
    val isCompilerAuthor: Boolean = false,
    val transmitterNumber: Int? = null
)

data class SanadChainDetail(
    val databaseId: Long,
    val sanadExternalId: String,
    val label: String?,
    val recordedDirectionNote: String?,
    val maxRank: Int?,
    val narrators: List<SanadNarratorLink>,
    val chainGradeLabel: String? = null,
    val chainAssessmentArabic: String? = null,
    val structuralNote: String? = null
)

@Serializable
data class AdditionalCollectionReference(
    val collectionArabic: String? = null,
    val collectionEnglish: String? = null,
    val hadithNumber: String? = null,
    val hadithExternalId: String? = null,
    val bookId: String? = null,
    val inBookReference: String? = null,
    val uscMsaReference: String? = null,
    val verifiedSunnahUrl: String? = null,
    val takhrijId: String? = null
) {
    fun displayLabel(): String {
        val name = listOfNotNull(
            collectionEnglish?.takeIf { it.isNotBlank() },
            collectionArabic?.takeIf { it.isNotBlank() && it != collectionEnglish }
        ).joinToString(" | ")
        return buildString {
            append(name.ifBlank { "Collection #${bookId ?: "—"}" })
            hadithNumber?.takeIf { it.isNotBlank() }?.let { append(" #$it") }
            inBookReference?.takeIf { it.isNotBlank() }?.let { append(" ($it)") }
            uscMsaReference?.takeIf { it.isNotBlank() }?.let { append(" · USC-MSA: $it") }
            hadithExternalId?.takeIf { it.isNotBlank() }?.let { append(" · Hadith-KG ID #$it") }
        }
    }
}

data class HadithReferenceInfo(
    val primaryReferenceLabel: String?,
    val verifiedSunnahUrl: String? = null,
    val inBookReference: String? = null,
    val uscMsaReference: String? = null,
    val originalHadithId: String,
    val originalBookId: String? = null,
    val originalPageNumber: String? = null,
    val originalEditionNote: String? = null,
    val takhrijId: String? = null,
    val meaningGroupId: String? = null,
    val hadithTypeLabel: String? = null,
    val additionalSourceIdentifiers: List<String> = emptyList(),
    val additionalCollectionReferences: List<AdditionalCollectionReference> = emptyList()
)

data class KgHadithWithSanads(
    val databaseId: Long,
    val hadithExternalId: String,
    val collectionArabic: String?,
    val collectionEnglish: String?,
    val hadithNumber: String?,
    val bookTitle: String?,
    val chapterTitle: String?,
    val matnArabic: String,
    val matnEnglish: String?,
    val hadithGrading: String?,
    val hadithGradingScholar: String?,
    val hadithGradingSource: String?,
    val sourceReference: String?,
    val chains: List<SanadChainDetail>,
    val referenceInfo: HadithReferenceInfo? = null
)

data class NarratorRelationItem(
    val relatedExternalId: String?,
    val nameArabic: String,
    val nameEnglish: String?,
    val relationType: String // "TEACHER", "STUDENT", "FAMILY"
)

data class AqwalDisplayItem(
    val idKey: String,
    val scholarNameArabic: String,
    val scholarNameEnglish: String?,
    val statementArabic: String,
    val statementEnglishVerified: String?,
    val sourceReference: String?,
    val recordedEvaluation: String?,
    val scholarAttributionVerified: Boolean = true,
    val scholarExternalId: String? = null,
    val scholarDeathYear: String? = null,
    val statementScopeLabel: String = "Individual scholar statement (qawl)",
    val citationLimitationNote: String? = null
)

data class NarratorSummaryItem(
    val databaseId: Long,
    val externalId: String,
    val fullNameArabic: String,
    val nameEnglish: String?,
    val kunyah: String?,
    val lineage: String?,
    val birthDate: String?,
    val deathDate: String?,
    val generationTabaqa: String?,
    val recordedGrade: String?,
    val isStub: Boolean = false,
    val alternativeNames: String? = null
)

data class SanadSummaryItem(
    val databaseId: Long,
    val sanadExternalId: String,
    val hadithExternalId: String,
    val label: String?,
    val collectionName: String?,
    val hadithNumber: String?,
    val chainLength: Int,
    val narratorPreviewArabic: List<String>
)

data class AssociatedHadithSanadItem(
    val databaseId: Long,
    val hadithExternalId: String,
    val sanadExternalId: String,
    val collectionName: String?,
    val hadithNumber: String?,
    val matnPreviewArabic: String,
    val narratorPositionInChain: Int
)

data class NarratorFullProfile(
    val databaseId: Long,
    val externalId: String,
    val fullNameArabic: String,
    val nameEnglish: String?,
    val alternativeNames: String?,
    val kunyah: String?,
    val lineage: String?,
    val birthDate: String?,
    val deathDate: String?,
    val generationTabaqa: String?,
    val locationPlaces: String?,
    val biographyArabic: String?,
    val biographyEnglish: String?,
    val familyInfo: String?,
    val recordedGrade: String?,
    val tadlisFlag: String?,
    val ikhtilatFlag: String?,
    val isStub: Boolean,
    val isUnmatched: Boolean,
    val sourceReference: String?,
    val additionalFields: List<Pair<String, String>>,
    val teachers: List<NarratorRelationItem>,
    val students: List<NarratorRelationItem>,
    val familyMembers: List<NarratorRelationItem>,
    val aqwal: List<AqwalDisplayItem>,
    val associatedHadiths: List<AssociatedHadithSanadItem> = emptyList(),
    val availabilityNote: String? = null,
    val identityMatchBasis: String? = null,
    val sourceAttribution: String? = null,
    val aqwalTruncated: Boolean = false,
    val associatedHadithsTruncated: Boolean = false,
    val supplementaryData: SupplementaryNarratorData? = null,
    val rijalStatus: RijalStagingStatusSummary? = null,
    val sourceBackedResearch: SourceBackedNarratorResearchData? = null
)

data class OnlineConnectionInfo(
    val remoteUrl: String,
    val remoteFileSizeBytes: Long,
    val bytesFetched: Long,
    val requestCount: Int,
    val pageSize: Int,
    val discoveredTables: List<SchemaTableInfo>,
    val metaEntries: List<Pair<String, String>>,
    val indexedCapabilities: List<String>
)

enum class OnlineSearchStatus {
    MATCH_FOUND,
    NO_MATCH_COMPLETE,
    INCOMPLETE_SEARCH,
    PAGES_UNAVAILABLE,
    CONNECTION_FAILED,
    UNSUPPORTED_OPERATION
}

data class OnlineHadithPage(
    val items: List<KgHadithSummary>,
    val nextAfterRowId: Long?,
    val reachedEnd: Boolean,
    val statusNote: String?,
    val bytesFetchedTotal: Long,
    val requestCountTotal: Int,
    val searchStatus: OnlineSearchStatus = if (items.isNotEmpty()) OnlineSearchStatus.MATCH_FOUND else OnlineSearchStatus.NO_MATCH_COMPLETE
)

data class OnlinePageResult<T>(
    val items: List<T>,
    val nextAfterRowId: Long?,
    val reachedEnd: Boolean,
    val statusNote: String?,
    val bytesFetchedTotal: Long,
    val requestCountTotal: Int
)

sealed class KgImportProgress {
    data object Idle : KgImportProgress()
    data class Working(
        val phase: String,
        val bytesDone: Long = 0L,
        val totalBytes: Long = -1L
    ) : KgImportProgress()
    data class Completed(val message: String) : KgImportProgress()
    data class Failed(val reason: String) : KgImportProgress()
}
