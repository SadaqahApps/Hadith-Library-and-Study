package com.sadaqahapps.hadithlibrary.data.repository

import com.sadaqahapps.hadithlibrary.data.kg.HadithKgExternalSqliteReader
import com.sadaqahapps.hadithlibrary.data.kg.NarratorIdentityGuards
import com.sadaqahapps.hadithlibrary.data.kg.remote.HadithKgOnlineClient
import com.sadaqahapps.hadithlibrary.data.local.HadithDatabase
import com.sadaqahapps.hadithlibrary.data.local.entity.AdvancedDatabaseEntity
import com.sadaqahapps.hadithlibrary.data.local.model.AqwalDisplayItem
import com.sadaqahapps.hadithlibrary.data.local.model.AssociatedHadithSanadItem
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
import com.sadaqahapps.hadithlibrary.data.search.ArabicTextNormalizer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

class AdvancedStudiesRepository(
    private val database: HadithDatabase,
    private val sqliteReader: HadithKgExternalSqliteReader = HadithKgExternalSqliteReader(),
    val onlineClient: HadithKgOnlineClient = HadithKgOnlineClient()
) {
    private val kgDao = database.hadithKgDao()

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

        val normalized = ArabicTextNormalizer.normalizeForSearch(query.trim())
        val allResults = mutableListOf<KgHadithSummary>()

        for (db in targets) {
            if (db.storageMode == "EXTERNAL_SQLITE" && !db.localFilePath.isNullOrBlank()) {
                allResults.addAll(
                    sqliteReader.searchHadiths(db.localFilePath, db.id, query, limit = limit)
                )
            } else {
                val roomRows = kgDao.searchHadiths(db.id, query.trim(), normalized, limit = limit)
                for (row in roomRows) {
                    val sanads = kgDao.getSanadsForHadith(row.id)
                    val maxLen = sanads.maxOfOrNull { it.chainLength } ?: 0
                    allResults.add(
                        KgHadithSummary(
                            databaseId = row.databaseId,
                            hadithExternalId = row.externalId,
                            collectionArabic = row.collectionNameArabic,
                            collectionEnglish = row.collectionNameEnglish,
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
        val out = mutableListOf<NarratorSummaryItem>()
        for (db in targets) {
            if (db.storageMode == "EXTERNAL_SQLITE" && !db.localFilePath.isNullOrBlank()) {
                out.addAll(sqliteReader.searchNarrators(db.localFilePath, db.id, trimmed, limit = limit))
            } else {
                val rows = kgDao.searchRawis(db.id, trimmed, normalized, limit = limit)
                out.addAll(
                    rows.map { r ->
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
                    }
                )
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
        val out = mutableListOf<SanadSummaryItem>()
        for (db in targets) {
            if (db.storageMode == "EXTERNAL_SQLITE" && !db.localFilePath.isNullOrBlank()) {
                out.addAll(sqliteReader.searchSanads(db.localFilePath, db.id, trimmed, limit = limit))
            } else {
                val sanads = kgDao.searchSanads(db.id, trimmed, limit = limit)
                for (s in sanads) {
                    val hadith = kgDao.getHadithById(s.hadithId) ?: continue
                    val links = kgDao.getSanadLinks(s.id)
                    out.add(
                        SanadSummaryItem(
                            databaseId = s.databaseId,
                            sanadExternalId = s.externalId,
                            hadithExternalId = hadith.externalId,
                            label = s.label,
                            collectionName = hadith.collectionNameEnglish ?: hadith.collectionNameArabic,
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
            SanadChainDetail(
                databaseId = databaseId,
                sanadExternalId = s.externalId,
                label = s.label,
                recordedDirectionNote = s.recordedDirectionNote
                    ?: "Ordered strictly by recorded database position ascending.",
                maxRank = s.maxRank,
                narrators = links.mapIndexed { idx, link ->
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
            )
        }

        return KgHadithWithSanads(
            databaseId = databaseId,
            hadithExternalId = hadith.externalId,
            collectionArabic = hadith.collectionNameArabic,
            collectionEnglish = hadith.collectionNameEnglish,
            hadithNumber = hadith.hadithNumber,
            bookTitle = hadith.bookTitle,
            chapterTitle = hadith.chapterTitle,
            matnArabic = hadith.matnArabic,
            matnEnglish = hadith.matnEnglish,
            hadithGrading = hadith.hadithGrading,
            hadithGradingScholar = hadith.hadithGradingScholar,
            hadithGradingSource = hadith.hadithGradingSource,
            sourceReference = hadith.sourceReference,
            chains = chains
        )
    }

    suspend fun getNarratorProfile(
        databaseId: Long,
        rawiExternalId: String,
        fallbackNameArabic: String = ""
    ): NarratorFullProfile? {
        if (isOnlineDatabaseId(databaseId)) {
            return onlineClient.getNarratorProfile(rawiExternalId, fallbackNameArabic)
        }
        val db = kgDao.getDatabaseById(databaseId) ?: return null
        if (!db.isInstalled) return null

        if (!NarratorIdentityGuards.isValidSourceIdentifier(rawiExternalId)) {
            return NarratorFullProfile(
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
        }

        if (db.storageMode == "EXTERNAL_SQLITE" && !db.localFilePath.isNullOrBlank()) {
            return sqliteReader.getNarratorProfile(db.localFilePath, db.id, rawiExternalId, fallbackNameArabic)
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
            return NarratorFullProfile(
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
        }

        return NarratorFullProfile(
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
    }
}
