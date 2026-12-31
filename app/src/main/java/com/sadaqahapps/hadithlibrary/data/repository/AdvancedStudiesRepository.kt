package com.sadaqahapps.hadithlibrary.data.repository

import com.sadaqahapps.hadithlibrary.data.kg.SanadStructuralGuards

import com.sadaqahapps.hadithlibrary.data.kg.HadithKgExternalSqliteReader
import com.sadaqahapps.hadithlibrary.data.kg.NarratorIdentityGuards
import com.sadaqahapps.hadithlibrary.data.kg.remote.HadithKgOnlineClient
import com.sadaqahapps.hadithlibrary.data.local.HadithDatabase
import com.sadaqahapps.hadithlibrary.data.local.entity.AdvancedDatabaseEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.RecordIssueReportEntity
import com.sadaqahapps.hadithlibrary.data.local.model.AdditionalCollectionReference
import com.sadaqahapps.hadithlibrary.data.local.model.AqwalDisplayItem
import com.sadaqahapps.hadithlibrary.data.local.model.AssociatedHadithSanadItem
import com.sadaqahapps.hadithlibrary.data.local.model.ClassicalPassageSearchResult
import com.sadaqahapps.hadithlibrary.data.local.model.ClassicalReviewTierFilter
import com.sadaqahapps.hadithlibrary.data.local.model.ClassicalSourcesOverview
import com.sadaqahapps.hadithlibrary.data.local.model.HadithReferenceInfo
import com.sadaqahapps.hadithlibrary.data.local.model.KgHadithSummary
import com.sadaqahapps.hadithlibrary.data.local.model.KgHadithWithSanads
import com.sadaqahapps.hadithlibrary.data.local.model.NarratorFullProfile
import com.sadaqahapps.hadithlibrary.data.local.model.NarratorRelationItem
import com.sadaqahapps.hadithlibrary.data.local.model.NarratorSummaryItem
import com.sadaqahapps.hadithlibrary.data.local.model.OnlineConnectionInfo
import com.sadaqahapps.hadithlibrary.data.local.model.OnlineHadithPage
import com.sadaqahapps.hadithlibrary.data.local.model.OnlinePageResult
import com.sadaqahapps.hadithlibrary.data.local.model.SanadChainDetail
import com.sadaqahapps.hadithlibrary.data.local.model.SanadNarratorLink
import com.sadaqahapps.hadithlibrary.data.local.model.SanadSummaryItem
import com.sadaqahapps.hadithlibrary.data.local.model.SchemaTableInfo
import com.sadaqahapps.hadithlibrary.data.local.rijal.repository.RijalSupplementRepository
import com.sadaqahapps.hadithlibrary.data.search.ArabicTextNormalizer
import com.sadaqahapps.hadithlibrary.data.search.MultilingualHadithQueryEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json

class AdvancedStudiesRepository(
    private val database: HadithDatabase,
    private val rijalSupplementRepository: RijalSupplementRepository? = null,
    private val sqliteReader: HadithKgExternalSqliteReader = HadithKgExternalSqliteReader(),
    val onlineClient: HadithKgOnlineClient = HadithKgOnlineClient()
) {
    private val kgDao = database.hadithKgDao()
    private val reportDao = database.recordIssueReportDao()
    private val refJson = Json { ignoreUnknownKeys = true }

    suspend fun submitIssueReport(
        targetType: String,
        targetExternalId: String,
        databaseId: Long,
        recordTitle: String,
        category: String,
        notes: String
    ): Long {
        return reportDao.insertReport(
            RecordIssueReportEntity(
                targetType = targetType,
                databaseId = databaseId,
                targetExternalId = targetExternalId,
                recordTitle = recordTitle.take(200),
                issueCategory = category,
                description = notes.trim()
            )
        )
    }

    fun observeAllReports(): Flow<List<RecordIssueReportEntity>> =
        reportDao.observeAllReports()

    suspend fun getReportsForRecord(targetType: String, targetExternalId: String): List<RecordIssueReportEntity> =
        reportDao.getReportsForRecord(targetType, targetExternalId)

    fun isOnlineDatabaseId(databaseId: Long): Boolean =
        databaseId == HadithKgOnlineClient.ONLINE_DATABASE_ID

    suspend fun connectAndInspectOnline(): OnlineConnectionInfo =
        onlineClient.connectAndInspect()

    suspend fun browseHadithsOnline(afterRowId: Long? = null, limit: Int = 20): OnlineHadithPage =
        onlineClient.browseHadiths(afterRowId = afterRowId, limit = limit)

    suspend fun searchHadithsOnline(query: String, limit: Int = 20): OnlineHadithPage =
        onlineClient.searchHadithsOnline(query = query, limit = limit)

    suspend fun searchNarratorsOnline(
        query: String,
        afterRowId: Long? = null,
        limit: Int = 20
    ): OnlinePageResult<NarratorSummaryItem> =
        onlineClient.searchNarratorsOnline(query = query, afterRowId = afterRowId, limit = limit)

    suspend fun searchSanadsOnline(
        query: String,
        afterRowId: Long? = null,
        limit: Int = 15
    ): OnlinePageResult<SanadSummaryItem> =
        onlineClient.searchSanadsOnline(query = query, afterRowId = afterRowId, limit = limit)

    fun onlineBytesFetched(): Long = onlineClient.bytesFetched
    fun onlineRequestCount(): Int = onlineClient.requestCount
    fun onlineTotalRemoteBytes(): Long = onlineClient.totalRemoteBytes

    fun observeDatabases(): Flow<List<AdvancedDatabaseEntity>> = kgDao.observeDatabases()

    suspend fun getDatabaseById(id: Long): AdvancedDatabaseEntity? = kgDao.getDatabaseById(id)

    fun parseSchemaSummary(db: AdvancedDatabaseEntity): Pair<List<SchemaTableInfo>, List<Pair<String, String>>> =
        sqliteReader.parseSchemaSummary(db.schemaSummaryJson)

    suspend fun searchClassicalPassages(
        query: String = "",
        tierFilter: ClassicalReviewTierFilter = ClassicalReviewTierFilter.ALL
    ): List<ClassicalPassageSearchResult> =
        rijalSupplementRepository?.searchClassicalPassages(query, tierFilter).orEmpty()

    suspend fun getClassicalSourcesOverview(): ClassicalSourcesOverview =
        rijalSupplementRepository?.getClassicalSourcesOverview() ?: ClassicalSourcesOverview()

    suspend fun searchHadiths(
        query: String,
        selectedDatabaseId: Long? = null,
        limit: Int = 50
    ): List<KgHadithSummary> {
        val installed = kgDao.observeDatabases().first().filter { it.isInstalled }
        val targets = if (selectedDatabaseId != null) {
            installed.filter { it.id == selectedDatabaseId }
        } else {
            installed
        }
        if (targets.isEmpty()) return emptyList()

        val trimmed = query.trim()
        val normalized = ArabicTextNormalizer.normalizeForSearch(trimmed)
        val plan = if (trimmed.isNotEmpty()) MultilingualHadithQueryEngine.analyzeQuery(trimmed) else null
        val allResults = mutableListOf<KgHadithSummary>()
        val seenKeys = mutableSetOf<String>()

        for (db in targets) {
            if (db.storageMode == "EXTERNAL_SQLITE" && !db.localFilePath.isNullOrBlank()) {
                sqliteReader.searchHadiths(db.localFilePath, db.id, trimmed, limit = limit).forEach { item ->
                    if (seenKeys.add("${item.databaseId}:${item.hadithExternalId}")) {
                        allResults.add(item)
                    }
                }
            } else {
                val roomRows = linkedMapOf<String, com.sadaqahapps.hadithlibrary.data.local.entity.KgHadithEntity>()
                if (trimmed.isEmpty()) {
                    kgDao.searchHadiths(db.id, "", "", limit = limit).forEach { roomRows.putIfAbsent(it.externalId, it) }
                } else {
                    kgDao.searchHadiths(db.id, trimmed, normalized, limit = limit)
                        .forEach { roomRows.putIfAbsent(it.externalId, it) }

                    val citation = plan?.parsedCitation
                    if (citation?.matchedCollection != null && citation.hadithNumber != null && roomRows.size < limit) {
                        val col = citation.matchedCollection
                        kgDao.findHadithsByCollectionAndNumber(
                            databaseId = db.id,
                            collectionArabic = col.arabicName,
                            collectionEnglish = col.englishName,
                            bookId = col.bookId,
                            hadithNumber = citation.hadithNumber,
                            limit = limit
                        ).forEach { roomRows.putIfAbsent(it.externalId, it) }
                    }

                    val extraTerms = ((plan?.arabicKeywords ?: emptyList()) + (plan?.latinVariants ?: emptyList()))
                        .map { it.trim() }
                        .filter { it.length >= 2 && it != trimmed }
                        .distinct()
                        .take(8)
                    for (term in extraTerms) {
                        if (roomRows.size >= limit) break
                        kgDao.searchHadiths(
                            databaseId = db.id,
                            rawQuery = term,
                            normalizedQuery = ArabicTextNormalizer.normalizeForSearch(term),
                            limit = limit - roomRows.size
                        ).forEach { roomRows.putIfAbsent(it.externalId, it) }
                    }
                }

                for (row in roomRows.values) {
                    if (!seenKeys.add("${row.databaseId}:${row.externalId}")) continue
                    val sanads = kgDao.getSanadsForHadith(row.id)
                    val maxLen = sanads.maxOfOrNull { it.chainLength } ?: 0
                    val collEn = row.collectionNameEnglish
                        ?: MultilingualHadithQueryEngine.englishNameForCollection(row.collectionNameArabic, row.originalBookId)
                    allResults.add(
                        KgHadithSummary(
                            databaseId = row.databaseId,
                            hadithExternalId = row.externalId,
                            collectionArabic = row.collectionNameArabic,
                            collectionEnglish = collEn,
                            hadithNumber = row.hadithNumber,
                            matnArabic = row.matnArabic,
                            matnEnglish = row.matnEnglish,
                            hadithGrading = row.hadithGrading,
                            sanadCount = sanads.size,
                            primaryChainLength = maxLen
                        )
                    )
                }
            }
        }
        return allResults
    }

    suspend fun searchNarrators(
        query: String,
        selectedDatabaseId: Long? = null,
        limit: Int = 50
    ): List<NarratorSummaryItem> {
        val installed = kgDao.observeDatabases().first().filter { it.isInstalled }
        val targets = if (selectedDatabaseId != null) {
            installed.filter { it.id == selectedDatabaseId }
        } else {
            installed
        }
        if (targets.isEmpty()) return emptyList()

        val trimmed = query.trim()
        val normalized = ArabicTextNormalizer.normalizeForSearch(trimmed)
        val plan = if (trimmed.isNotEmpty()) MultilingualHadithQueryEngine.analyzeQuery(trimmed) else null
        val out = mutableListOf<NarratorSummaryItem>()
        val seenKeys = mutableSetOf<String>()

        for (db in targets) {
            if (db.storageMode == "EXTERNAL_SQLITE" && !db.localFilePath.isNullOrBlank()) {
                sqliteReader.searchNarrators(db.localFilePath, db.id, trimmed, limit = limit).forEach { item ->
                    if (seenKeys.add("${item.databaseId}:${item.externalId}")) out.add(item)
                }
            } else {
                val collected = linkedMapOf<String, com.sadaqahapps.hadithlibrary.data.local.entity.KgRawiEntity>()
                kgDao.searchRawis(db.id, trimmed, normalized, limit = limit)
                    .forEach { collected.putIfAbsent(it.externalId, it) }

                if (trimmed.isNotEmpty() && plan != null) {
                    val terms = (plan.arabicNarratorNames + plan.arabicKeywords + plan.latinVariants)
                        .map { it.trim() }
                        .filter { it.length >= 2 && it != trimmed }
                        .distinct()
                        .take(8)
                    for (term in terms) {
                        if (collected.size >= limit) break
                        kgDao.searchRawis(db.id, term, ArabicTextNormalizer.normalizeForSearch(term), limit = limit - collected.size)
                            .forEach { collected.putIfAbsent(it.externalId, it) }
                    }
                }

                collected.values.forEach { r ->
                    if (seenKeys.add("${r.databaseId}:${r.externalId}")) {
                        out.add(
                            NarratorSummaryItem(
                                databaseId = r.databaseId,
                                externalId = r.externalId,
                                fullNameArabic = r.fullNameArabic,
                                nameEnglish = r.nameEnglish,
                                kunyah = r.kunyah,
                                lineage = r.lineage,
                                birthDate = NarratorIdentityGuards.sanitizeRecordedYear(r.birthDate),
                                deathDate = NarratorIdentityGuards.sanitizeRecordedYear(r.deathDate),
                                generationTabaqa = r.generationTabaqa,
                                recordedGrade = r.recordedGrade,
                                isStub = r.isStub,
                                alternativeNames = r.alternativeNames
                            )
                        )
                    }
                }
            }
        }
        return out
    }

    suspend fun searchSanads(
        query: String,
        selectedDatabaseId: Long? = null,
        limit: Int = 35
    ): List<SanadSummaryItem> {
        val installed = kgDao.observeDatabases().first().filter { it.isInstalled }
        val targets = if (selectedDatabaseId != null) {
            installed.filter { it.id == selectedDatabaseId }
        } else {
            installed
        }
        if (targets.isEmpty()) return emptyList()

        val trimmed = query.trim()
        val normalized = ArabicTextNormalizer.normalizeForSearch(trimmed)
        val plan = if (trimmed.isNotEmpty()) MultilingualHadithQueryEngine.analyzeQuery(trimmed) else null
        val out = mutableListOf<SanadSummaryItem>()
        val seenKeys = mutableSetOf<String>()

        for (db in targets) {
            if (db.storageMode == "EXTERNAL_SQLITE" && !db.localFilePath.isNullOrBlank()) {
                sqliteReader.searchSanads(db.localFilePath, db.id, trimmed, limit = limit).forEach { item ->
                    if (seenKeys.add("${item.databaseId}:${item.sanadExternalId}")) out.add(item)
                }
            } else {
                val collected = linkedMapOf<String, com.sadaqahapps.hadithlibrary.data.local.entity.KgSanadEntity>()
                kgDao.searchSanads(db.id, trimmed, normalized, limit = limit)
                    .forEach { collected.putIfAbsent(it.externalId, it) }

                if (trimmed.isNotEmpty() && plan != null) {
                    val citation = plan.parsedCitation
                    if (citation?.matchedCollection != null && citation.hadithNumber != null && collected.size < limit) {
                        val col = citation.matchedCollection
                        val matchedHadiths = kgDao.findHadithsByCollectionAndNumber(
                            databaseId = db.id,
                            collectionArabic = col.arabicName,
                            collectionEnglish = col.englishName,
                            bookId = col.bookId,
                            hadithNumber = citation.hadithNumber,
                            limit = 10
                        )
                        for (h in matchedHadiths) {
                            kgDao.getSanadsForHadith(h.id).forEach { s ->
                                collected.putIfAbsent(s.externalId, s)
                            }
                        }
                    }

                    val terms = (plan.arabicNarratorNames + plan.arabicKeywords + plan.latinVariants)
                        .map { it.trim() }
                        .filter { it.length >= 2 && it != trimmed }
                        .distinct()
                        .take(8)
                    for (term in terms) {
                        if (collected.size >= limit) break
                        kgDao.searchSanads(db.id, term, ArabicTextNormalizer.normalizeForSearch(term), limit = limit - collected.size)
                            .forEach { collected.putIfAbsent(it.externalId, it) }
                    }
                }

                for (s in collected.values) {
                    if (!seenKeys.add("${s.databaseId}:${s.externalId}")) continue
                    val hadith = kgDao.getHadithById(s.hadithId) ?: continue
                    val links = kgDao.getSanadLinks(s.id)
                    val en = hadith.collectionNameEnglish
                        ?: MultilingualHadithQueryEngine.englishNameForCollection(hadith.collectionNameArabic, hadith.originalBookId)
                    val collLabel = listOfNotNull(en, hadith.collectionNameArabic?.takeIf { it != en })
                        .joinToString(" | ")
                        .takeIf { it.isNotBlank() }
                    out.add(
                        SanadSummaryItem(
                            databaseId = s.databaseId,
                            sanadExternalId = s.externalId,
                            hadithExternalId = hadith.externalId,
                            label = s.label,
                            collectionName = collLabel,
                            hadithNumber = hadith.hadithNumber,
                            chainLength = links.size,
                            narratorPreviewArabic = links.take(4).map { it.displayNameArabic }
                        )
                    )
                }
            }
        }
        return out
    }

    suspend fun getHadithWithSanads(databaseId: Long, hadithExternalId: String): KgHadithWithSanads? {
        if (isOnlineDatabaseId(databaseId)) {
            return onlineClient.getHadithWithSanads(hadithExternalId)
        }
        val db = kgDao.getDatabaseById(databaseId) ?: return null
        if (!db.isInstalled) return null

        if (db.storageMode == "EXTERNAL_SQLITE" && !db.localFilePath.isNullOrBlank()) {
            return sqliteReader.getHadithWithSanads(db.localFilePath, db.id, hadithExternalId)
        }

        val hadith = kgDao.getHadithByExternalId(databaseId, hadithExternalId) ?: return null
        val sanadEntities = kgDao.getSanadsForHadith(hadith.id)
        val chains = sanadEntities.map { s ->
            val links = kgDao.getSanadLinks(s.id)
            val rawLinks = links.mapIndexed { idx, link ->
                val rawi = link.rawiExternalId?.let { kgDao.getRawiByExternalId(databaseId, it) }
                val aqwalCount = link.rawiExternalId?.let { kgDao.countAqwalForRawi(databaseId, it) } ?: 0
                SanadNarratorLink(
                    position = link.position,
                    sequenceNumber = idx + 1,
                    rawiExternalId = link.rawiExternalId,
                    nameArabic = rawi?.fullNameArabic ?: link.displayNameArabic,
                    nameEnglish = rawi?.nameEnglish ?: link.displayNameEnglish,
                    transmissionPhraseArabic = link.transmissionPhraseArabic,
                    isStub = rawi?.isStub ?: false,
                    isUnmatched = link.isUnmatched || rawi == null,
                    aqwalCount = aqwalCount
                )
            }
            val annotatedLinks = SanadStructuralGuards.annotateChainNodes(rawLinks)
            val structuralNote = SanadStructuralGuards.buildStructuralNote(annotatedLinks, s.label)
            SanadChainDetail(
                databaseId = databaseId,
                sanadExternalId = s.externalId,
                label = s.label,
                recordedDirectionNote = s.recordedDirectionNote
                    ?: "Ordered strictly by recorded database position ascending (pos = 0 is compiler/author in Hadith KG).",
                maxRank = s.maxRank,
                narrators = annotatedLinks,
                chainGradeLabel = s.label?.takeIf { it.length <= 24 },
                chainAssessmentArabic = s.label?.takeIf { it.length > 24 },
                structuralNote = structuralNote
            )
        }

        val collEn = hadith.collectionNameEnglish
            ?: MultilingualHadithQueryEngine.englishNameForCollection(hadith.collectionNameArabic, hadith.originalBookId)

        val decodedJsonRefs = hadith.additionalReferencesJson?.takeIf { it.isNotBlank() }?.let { raw ->
            runCatching { refJson.decodeFromString<List<AdditionalCollectionReference>>(raw) }.getOrDefault(emptyList())
        }.orEmpty()

        val siblingEntities = buildList {
            hadith.meaningGroupId?.takeIf { it.isNotBlank() }?.let { gid ->
                addAll(kgDao.findHadithsByGroupId(databaseId, gid, hadith.externalId))
            }
            hadith.takhrijId?.takeIf { it.isNotBlank() }?.let { tid ->
                addAll(kgDao.findHadithsByTakhrijId(databaseId, tid, hadith.externalId))
            }
        }
        val siblingRefs = siblingEntities.map { sib ->
            AdditionalCollectionReference(
                collectionArabic = sib.collectionNameArabic,
                collectionEnglish = sib.collectionNameEnglish
                    ?: MultilingualHadithQueryEngine.englishNameForCollection(sib.collectionNameArabic, sib.originalBookId),
                hadithNumber = sib.hadithNumber,
                hadithExternalId = sib.externalId,
                bookId = sib.originalBookId,
                inBookReference = sib.inBookReference,
                uscMsaReference = sib.uscMsaReference,
                verifiedSunnahUrl = MultilingualHadithQueryEngine.extractVerifiedUrl(sib.verifiedSunnahUrl, sib.sourceReference),
                takhrijId = sib.takhrijId
            )
        }

        val combinedAdditionalRefs = (decodedJsonRefs + siblingRefs).distinctBy { ref ->
            "${ref.bookId.orEmpty()}|${ref.collectionArabic.orEmpty()}|${ref.collectionEnglish.orEmpty()}|${ref.hadithNumber.orEmpty()}|${ref.hadithExternalId.orEmpty()}"
        }

        val verifiedUrl = MultilingualHadithQueryEngine.extractVerifiedUrl(
            hadith.verifiedSunnahUrl,
            hadith.sourceReference
        )

        val referenceInfo = HadithReferenceInfo(
            primaryReferenceLabel = MultilingualHadithQueryEngine.buildPrimaryReferenceLabel(
                collectionArabic = hadith.collectionNameArabic,
                collectionEnglish = collEn,
                hadithNumber = hadith.hadithNumber,
                bookId = hadith.originalBookId
            ),
            verifiedSunnahUrl = verifiedUrl,
            inBookReference = hadith.inBookReference,
            uscMsaReference = hadith.uscMsaReference,
            originalHadithId = hadith.externalId,
            originalBookId = hadith.originalBookId,
            originalPageNumber = hadith.pageNumber,
            originalEditionNote = hadith.editionNote,
            takhrijId = hadith.takhrijId,
            meaningGroupId = hadith.meaningGroupId,
            hadithTypeLabel = hadith.hadithTypeLabel,
            additionalSourceIdentifiers = listOfNotNull(
                hadith.takhrijId?.let { "Takhrij cluster: $it" },
                hadith.meaningGroupId?.let { "Meaning group: $it" },
                hadith.sourceReference?.takeIf { it != verifiedUrl && it != hadith.takhrijId }?.let { "Source ref: $it" }
            ).distinct(),
            additionalCollectionReferences = combinedAdditionalRefs
        )

        return KgHadithWithSanads(
            databaseId = databaseId,
            hadithExternalId = hadith.externalId,
            collectionArabic = hadith.collectionNameArabic,
            collectionEnglish = collEn,
            hadithNumber = hadith.hadithNumber,
            bookTitle = hadith.bookTitle,
            chapterTitle = hadith.chapterTitle,
            matnArabic = hadith.matnArabic,
            matnEnglish = hadith.matnEnglish,
            hadithGrading = hadith.hadithGrading,
            hadithGradingScholar = hadith.hadithGradingScholar,
            hadithGradingSource = hadith.hadithGradingSource,
            sourceReference = hadith.sourceReference,
            chains = chains,
            referenceInfo = referenceInfo
        )
    }

    suspend fun getNarratorProfile(
        databaseId: Long,
        rawiExternalId: String,
        fallbackNameArabic: String = ""
    ): NarratorFullProfile? {
        if (isOnlineDatabaseId(databaseId)) {
            val onlineProfile = runCatching {
                onlineClient.getNarratorProfile(rawiExternalId, fallbackNameArabic)
            }.getOrNull()
            if (onlineProfile != null) {
                return attachSupplementaryDataIfAvailable(onlineProfile)
            }
            val numericId = rawiExternalId.toLongOrNull()
            if (numericId != null && numericId > 0L && rijalSupplementRepository != null) {
                val fallbackProfile = NarratorFullProfile(
                    databaseId = databaseId,
                    externalId = rawiExternalId,
                    fullNameArabic = fallbackNameArabic.ifBlank { "Narrator #$rawiExternalId" },
                    nameEnglish = null,
                    alternativeNames = null,
                    kunyah = null,
                    lineage = null,
                    birthDate = null,
                    deathDate = null,
                    generationTabaqa = null,
                    locationPlaces = null,
                    biographyArabic = null,
                    biographyEnglish = null,
                    familyInfo = null,
                    recordedGrade = null,
                    tadlisFlag = null,
                    ikhtilatFlag = null,
                    isStub = true,
                    isUnmatched = false,
                    sourceReference = null,
                    additionalFields = emptyList(),
                    teachers = emptyList(),
                    students = emptyList(),
                    familyMembers = emptyList(),
                    aqwal = emptyList(),
                    associatedHadiths = emptyList(),
                    availabilityNote = "Hadith-KG online lookup is unavailable right now; displaying local classical Rijāl research evidence only.",
                    identityMatchBasis = "Hadith-KG rawi_id #$rawiExternalId (online KG unreachable; offline classical Rijāl supplement active)",
                    sourceAttribution = "Classical Rijāl Supplement (Offline)"
                )
                val enriched = attachSupplementaryDataIfAvailable(fallbackProfile)
                if (enriched?.sourceBackedResearch?.hasAnyContent == true || enriched?.supplementaryData != null) {
                    return enriched
                }
            }
            return null
        }
        val db = kgDao.getDatabaseById(databaseId) ?: return null
        if (!db.isInstalled) return null

        if (!NarratorIdentityGuards.isValidSourceIdentifier(rawiExternalId)) {
            val unmatchedProfile = NarratorFullProfile(
                databaseId = databaseId,
                externalId = rawiExternalId,
                fullNameArabic = fallbackNameArabic.ifBlank { "Unmatched narrator" },
                nameEnglish = null,
                alternativeNames = null,
                kunyah = null,
                lineage = null,
                birthDate = null,
                deathDate = null,
                generationTabaqa = null,
                locationPlaces = null,
                biographyArabic = null,
                biographyEnglish = null,
                familyInfo = null,
                recordedGrade = null,
                tadlisFlag = null,
                ikhtilatFlag = null,
                isStub = true,
                isUnmatched = true,
                sourceReference = null,
                additionalFields = emptyList(),
                teachers = emptyList(),
                students = emptyList(),
                familyMembers = emptyList(),
                aqwal = emptyList(),
                associatedHadiths = emptyList(),
                availabilityNote = "No verified source rawi_id is linked to this narrator node. Identities are never guessed by Arabic name similarity.",
                identityMatchBasis = NarratorIdentityGuards.buildIdentityMatchBasis(
                    externalId = rawiExternalId,
                    isUnmatched = true,
                    isStub = true,
                    sourceLabel = db.nameEnglish
                ),
                sourceAttribution = db.authorAttribution
            )
            return attachSupplementaryDataIfAvailable(unmatchedProfile)
        }

        if (db.storageMode == "EXTERNAL_SQLITE" && !db.localFilePath.isNullOrBlank()) {
            val sqliteP = sqliteReader.getNarratorProfile(db.localFilePath, db.id, rawiExternalId, fallbackNameArabic)
            return attachSupplementaryDataIfAvailable(sqliteP)
        }

        val rawi = kgDao.getRawiByExternalId(databaseId, rawiExternalId)
        val aqwal = kgDao.getAqwalForRawi(databaseId, rawiExternalId).map { q ->
            val validScholarId = q.scholarExternalId?.takeIf { NarratorIdentityGuards.isValidSourceIdentifier(it) }
            val (verifiedAttr, resolvedScholarName) = NarratorIdentityGuards.classifyScholarAttribution(
                scholarExternalId = validScholarId,
                resolvedScholarNameArabic = q.scholarNameArabic
            )
            AqwalDisplayItem(
                idKey = q.id.toString(),
                scholarNameArabic = resolvedScholarName,
                scholarNameEnglish = q.scholarNameEnglish,
                statementArabic = q.statementArabic,
                statementEnglishVerified = q.statementEnglishVerified,
                sourceReference = q.sourceReference,
                recordedEvaluation = q.recordedEvaluation,
                scholarAttributionVerified = verifiedAttr,
                scholarExternalId = validScholarId,
                statementScopeLabel = "Individual critic statement (qawl)",
                citationLimitationNote = NarratorIdentityGuards.buildAqwalCitationLimitation(
                    sourceReference = q.sourceReference,
                    statementArabic = q.statementArabic
                )
            )
        }
        val relations = kgDao.getRelationsForRawi(databaseId, rawiExternalId).map { r ->
            NarratorRelationItem(
                relatedExternalId = r.relatedExternalId,
                nameArabic = r.relatedNameArabic,
                nameEnglish = r.relatedNameEnglish,
                relationType = r.relationType
            )
        }
        val linkRows = kgDao.getSanadLinksForRawi(databaseId, rawiExternalId, limit = 40)
        val seenAssoc = mutableSetOf<String>()
        val associated = mutableListOf<AssociatedHadithSanadItem>()
        for (link in linkRows) {
            val sanad = kgDao.getSanadById(link.sanadId) ?: continue
            val hadith = kgDao.getHadithById(sanad.hadithId) ?: continue
            val key = "${hadith.externalId}:${sanad.externalId}"
            if (!seenAssoc.add(key)) continue
            associated.add(
                AssociatedHadithSanadItem(
                    databaseId = databaseId,
                    hadithExternalId = hadith.externalId,
                    sanadExternalId = sanad.externalId,
                    collectionName = hadith.collectionNameEnglish ?: hadith.collectionNameArabic,
                    hadithNumber = hadith.hadithNumber,
                    matnPreviewArabic = hadith.matnArabic,
                    narratorPositionInChain = link.position
                )
            )
        }

        if (rawi == null) {
            val stubP = NarratorFullProfile(
                databaseId = databaseId,
                externalId = rawiExternalId,
                fullNameArabic = fallbackNameArabic.ifBlank { "Unmatched narrator (#$rawiExternalId)" },
                nameEnglish = null,
                alternativeNames = null,
                kunyah = null,
                lineage = null,
                birthDate = null,
                deathDate = null,
                generationTabaqa = null,
                locationPlaces = null,
                biographyArabic = null,
                biographyEnglish = null,
                familyInfo = null,
                recordedGrade = null,
                tadlisFlag = null,
                ikhtilatFlag = null,
                isStub = true,
                isUnmatched = true,
                sourceReference = null,
                additionalFields = emptyList(),
                teachers = relations.filter { it.relationType == "TEACHER" },
                students = relations.filter { it.relationType == "STUDENT" },
                familyMembers = relations.filter { it.relationType == "FAMILY" },
                aqwal = aqwal,
                associatedHadiths = associated,
                identityMatchBasis = NarratorIdentityGuards.buildIdentityMatchBasis(
                    externalId = rawiExternalId,
                    isUnmatched = true,
                    isStub = true,
                    sourceLabel = db.nameEnglish
                ),
                sourceAttribution = db.authorAttribution
            )
            return attachSupplementaryDataIfAvailable(stubP)
        }

        val roomP = NarratorFullProfile(
            databaseId = databaseId,
            externalId = rawi.externalId,
            fullNameArabic = rawi.fullNameArabic,
            nameEnglish = rawi.nameEnglish,
            alternativeNames = rawi.alternativeNames,
            kunyah = rawi.kunyah,
            lineage = rawi.lineage,
            birthDate = NarratorIdentityGuards.sanitizeRecordedYear(rawi.birthDate),
            deathDate = NarratorIdentityGuards.sanitizeRecordedYear(rawi.deathDate),
            generationTabaqa = rawi.generationTabaqa,
            locationPlaces = rawi.locationPlaces,
            biographyArabic = rawi.biographyArabic,
            biographyEnglish = rawi.biographyEnglish,
            familyInfo = rawi.familyInfo,
            recordedGrade = rawi.recordedGrade,
            tadlisFlag = rawi.tadlisFlag,
            ikhtilatFlag = rawi.ikhtilatFlag,
            isStub = rawi.isStub,
            isUnmatched = false,
            sourceReference = rawi.sourceReference,
            additionalFields = emptyList(),
            teachers = relations.filter { it.relationType == "TEACHER" },
            students = relations.filter { it.relationType == "STUDENT" },
            familyMembers = relations.filter { it.relationType == "FAMILY" },
            aqwal = aqwal,
            associatedHadiths = associated,
            identityMatchBasis = NarratorIdentityGuards.buildIdentityMatchBasis(
                externalId = rawi.externalId,
                isUnmatched = false,
                isStub = rawi.isStub,
                sourceLabel = db.nameEnglish
            ),
            sourceAttribution = db.authorAttribution
        )
        return attachSupplementaryDataIfAvailable(roomP)
    }

    private suspend fun attachSupplementaryDataIfAvailable(profile: NarratorFullProfile?): NarratorFullProfile? {
        if (profile == null || rijalSupplementRepository == null) return profile
        val rawiId = profile.externalId.toLongOrNull() ?: return profile
        if (rawiId <= 0) return profile

        val nameLookup: suspend (Long) -> String? = { otherId ->
            if (profile.databaseId > 0L) {
                kgDao.getRawiByExternalId(profile.databaseId, otherId.toString())?.fullNameArabic
            } else {
                null
            }
        }

        val supp = rijalSupplementRepository.getSupplementaryNarratorData(rawiId, nameLookup)
        val status = rijalSupplementRepository.getStagingStatusForRawi(rawiId)
        val sourceBacked = rijalSupplementRepository.getSourceBackedResearchData(rawiId, nameLookup)
        return profile.copy(
            supplementaryData = supp?.takeIf { !it.isEmpty },
            rijalStatus = status,
            sourceBackedResearch = sourceBacked?.takeIf { it.hasAnyContent }
        )
    }
}
