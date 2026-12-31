package com.sadaqahapps.hadithlibrary.data.kg.remote

import com.sadaqahapps.hadithlibrary.data.kg.NarratorIdentityGuards
import com.sadaqahapps.hadithlibrary.data.kg.SanadStructuralGuards
import com.sadaqahapps.hadithlibrary.data.local.HadithDatabase
import com.sadaqahapps.hadithlibrary.data.local.model.AdditionalCollectionReference
import com.sadaqahapps.hadithlibrary.data.local.model.AqwalDisplayItem
import com.sadaqahapps.hadithlibrary.data.local.model.AssociatedHadithSanadItem
import com.sadaqahapps.hadithlibrary.data.local.model.HadithReferenceInfo
import com.sadaqahapps.hadithlibrary.data.local.model.KgHadithSummary
import com.sadaqahapps.hadithlibrary.data.local.model.KgHadithWithSanads
import com.sadaqahapps.hadithlibrary.data.local.model.NarratorFullProfile
import com.sadaqahapps.hadithlibrary.data.local.model.NarratorRelationItem
import com.sadaqahapps.hadithlibrary.data.local.model.NarratorSummaryItem
import com.sadaqahapps.hadithlibrary.data.local.model.OnlineConnectionInfo
import com.sadaqahapps.hadithlibrary.data.local.model.OnlineHadithPage
import com.sadaqahapps.hadithlibrary.data.local.model.OnlinePageResult
import com.sadaqahapps.hadithlibrary.data.local.model.OnlineSearchStatus
import com.sadaqahapps.hadithlibrary.data.local.model.SanadChainDetail
import com.sadaqahapps.hadithlibrary.data.local.model.SanadNarratorLink
import com.sadaqahapps.hadithlibrary.data.local.model.SanadSummaryItem
import com.sadaqahapps.hadithlibrary.data.local.model.SchemaTableInfo
import com.sadaqahapps.hadithlibrary.data.search.ArabicTextNormalizer
import com.sadaqahapps.hadithlibrary.data.search.MultilingualHadithQueryEngine
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Live online Hadith KG client that queries `EmadJumaah/hadith-kg/resolve/main/hadith-kg.db`
 * directly on Hugging Face using HTTP `206 Partial Content` byte-range B-tree reads.
 *
 * Hugging Face Datasets Server API does NOT support `.db` / SQLite files, so HTTP Range B-tree
 * traversal is the valid native mechanism for retrieving individual records without downloading
 * the full ~1.6 GB file.
 */
class HadithKgOnlineClient(
    private val sourceUrl: String = HadithDatabase.HADITH_KG_DIRECT_DB_URL,
    private val byteRangeSource: ByteRangeSource = HttpByteRangeSource(sourceUrl),
    private val fts5Search: HadithKgFts5OnlineSearch = HadithKgFts5OnlineSearch()
) {
    private val reader = RemoteSqliteBTreeReader(byteRangeSource)

    private data class BookMeta(
        val id: String,
        val arabicName: String,
        val englishName: String?,
        val editionNote: String?
    )

    @Volatile
    private var cachedCollections: Map<String, String>? = null

    @Volatile
    private var cachedBookMeta: Map<String, BookMeta>? = null

    private data class ScholarInfo(
        val nameArabic: String,
        val nameEnglish: String?,
        val deathYear: String?
    )

    private val scholarCache = ConcurrentHashMap<String, ScholarInfo>()

    val bytesFetched: Long
        get() = reader.bytesFetched + fts5Search.bytesFetched

    val requestCount: Int
        get() = reader.requestCount + fts5Search.requestCount

    val totalRemoteBytes: Long
        get() = reader.totalRemoteBytes

    suspend fun connectAndInspect(): OnlineConnectionInfo = withContext(Dispatchers.IO) {
        reader.ensureInitialized()
        val hdr = reader.header!!
        val discovered = reader.tables.values.sortedBy { it.name }.map { table ->
            SchemaTableInfo(
                tableName = table.name,
                rowCount = -1L, // Not scanned to avoid downloading the entire file
                columns = table.columns.map { it.name }
            )
        }
        val metaEntries = readMetaEntries()
        val capabilities = buildList {
            findHadithsTable()?.let { h ->
                val idCol = findCol(h, "id", "hadith_id", "uid")
                if (idCol != null && (reader.isIntegerPrimaryKey(h, idCol) || reader.findIndexForLeadingColumn(h, idCol) != null)) {
                    add("Fast online Hadith ID lookup (indexed)")
                } else {
                    add("Paginated online Hadith browsing")
                }
                add("Full-corpus Arabic/English search (FTS5 index)")
            }
            findSanadsTable()?.let { s ->
                val fk = findCol(s, "hadith_id", "hadith_uid")
                if (fk != null && reader.findIndexForLeadingColumn(s, fk) != null) {
                    add("Live Sanad lookup by hadith_id (indexed)")
                }
            }
            findSanadRawisTable()?.let { sr ->
                val fk = findCol(sr, "sanad_id", "chain_id", "isnad_id")
                if (fk != null && (reader.isLeadingPrimaryKey(sr, fk) || reader.findIndexForLeadingColumn(sr, fk) != null)) {
                    add("Live ordered narrator chain lookup (indexed)")
                }
                val rawiFk = findCol(sr, "rawi_id", "narrator_id", "rawis_id")
                if (rawiFk != null && (reader.isLeadingPrimaryKey(sr, rawiFk) || reader.findIndexForLeadingColumn(sr, rawiFk) != null)) {
                    add("Live narrator → sanad/hadith lookup (indexed)")
                }
            }
            findRawisTable()?.let { r ->
                val idCol = findCol(r, "id", "rawi_id", "narrator_id", "uid")
                if (idCol != null && (reader.isIntegerPrimaryKey(r, idCol) || reader.findIndexForLeadingColumn(r, idCol) != null)) {
                    add("Live narrator biography lookup (indexed)")
                }
            }
            findAqwalTable()?.let { a ->
                val fk = findCol(a, "rawi_id", "narrator_id", "rawis_id")
                if (fk != null && reader.findIndexForLeadingColumn(a, fk) != null) {
                    add("Live Jarḥ wa Taʿdīl statements (indexed)")
                }
            }
        }

        OnlineConnectionInfo(
            remoteUrl = sourceUrl,
            remoteFileSizeBytes = reader.totalRemoteBytes,
            bytesFetched = reader.bytesFetched,
            requestCount = reader.requestCount,
            pageSize = hdr.pageSize,
            discoveredTables = discovered,
            metaEntries = metaEntries,
            indexedCapabilities = capabilities
        )
    }

    suspend fun browseHadiths(
        afterRowId: Long? = null,
        limit: Int = 20
    ): OnlineHadithPage = withContext(Dispatchers.IO) {
        reader.ensureInitialized()
        val hTable = findHadithsTable()
            ?: throw IllegalStateException("No hadiths table discovered in remote Hadith KG database.")

        val cols = resolveHadithColumns(hTable)
            ?: throw IllegalStateException("No Arabic text column discovered in '${hTable.name}'.")

        val collections = loadCollectionsIfNeeded()
        val scan = reader.scanTablePage(
            table = hTable,
            afterRowId = afterRowId,
            limit = limit,
            maxLeafPages = 16
        )

        val items = scan.rows.map { row -> rowToSummary(row, cols, collections) }

        OnlineHadithPage(
            items = items,
            nextAfterRowId = scan.nextAfterRowId,
            reachedEnd = scan.reachedEnd,
            statusNote = "Fetched ${items.size} live record(s) directly from Hugging Face via HTTPS Range.",
            bytesFetchedTotal = bytesFetched,
            requestCountTotal = requestCount,
            searchStatus = when {
                items.isNotEmpty() -> OnlineSearchStatus.MATCH_FOUND
                scan.reachedEnd -> OnlineSearchStatus.NO_MATCH_COMPLETE
                else -> OnlineSearchStatus.INCOMPLETE_SEARCH
            }
        )
    }

    suspend fun searchHadithsOnline(
        query: String,
        limit: Int = 20
    ): OnlineHadithPage = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext browseHadiths(afterRowId = null, limit = limit)

        try {
            reader.ensureInitialized()
        } catch (e: IOException) {
            return@withContext errorPage(
                OnlineSearchStatus.CONNECTION_FAILED,
                "Unable to connect to online Hadith KG: ${e.localizedMessage ?: "network error"}."
            )
        } catch (e: IllegalArgumentException) {
            return@withContext errorPage(
                OnlineSearchStatus.PAGES_UNAVAILABLE,
                e.message ?: "Remote Hadith KG database header is invalid."
            )
        } catch (e: Exception) {
            return@withContext errorPage(
                OnlineSearchStatus.CONNECTION_FAILED,
                "Unable to initialize online Hadith KG: ${e.localizedMessage ?: "unexpected error"}."
            )
        }

        val hTable = findHadithsTable()
            ?: return@withContext errorPage(
                OnlineSearchStatus.PAGES_UNAVAILABLE,
                "Required hadiths table is unavailable in the remote Hadith KG database."
            )

        val cols = resolveHadithColumns(hTable)
            ?: return@withContext errorPage(
                OnlineSearchStatus.PAGES_UNAVAILABLE,
                "No Arabic text column discovered in '${hTable.name}'."
            )

        val collections = try {
            loadCollectionsIfNeeded()
        } catch (_: Exception) {
            emptyMap()
        }

        // 1. Exact numeric ID lookup via O(log N) B-tree traversal on hadith-kg.db
        if (trimmed.all { it.isDigit() } && cols.idCol != null) {
            val direct = try {
                reader.findRowsByIndexedColumn(hTable, cols.idCol, trimmed, maxRows = 5)
            } catch (e: IOException) {
                return@withContext errorPage(
                    OnlineSearchStatus.CONNECTION_FAILED,
                    "Connection failed while looking up Hadith ID #$trimmed: ${e.localizedMessage ?: "network error"}."
                )
            } catch (e: Exception) {
                return@withContext errorPage(
                    OnlineSearchStatus.PAGES_UNAVAILABLE,
                    "Unable to read B-tree pages for Hadith ID #$trimmed: ${e.localizedMessage ?: "unexpected error"}."
                )
            }

            if (!direct.isNullOrEmpty()) {
                val items = direct.map { row -> rowToSummary(row, cols, collections) }
                return@withContext OnlineHadithPage(
                    items = items,
                    nextAfterRowId = null,
                    reachedEnd = true,
                    statusNote = "Exact indexed online lookup for Hadith ID #$trimmed.",
                    bytesFetchedTotal = bytesFetched,
                    requestCountTotal = requestCount,
                    searchStatus = OnlineSearchStatus.MATCH_FOUND
                )
            }
            return@withContext OnlineHadithPage(
                items = emptyList(),
                nextAfterRowId = null,
                reachedEnd = true,
                statusNote = "Completed exact ID lookup — no hadith exists with ID #$trimmed in Hadith KG.",
                bytesFetchedTotal = bytesFetched,
                requestCountTotal = requestCount,
                searchStatus = OnlineSearchStatus.NO_MATCH_COMPLETE
            )
        }

        // 2. Multilingual & Citation query analysis
        val plan = MultilingualHadithQueryEngine.analyzeQuery(trimmed)
        val citation = plan.parsedCitation
        if (citation?.matchedCollection != null &&
            citation.hadithNumber != null &&
            cols.collIdCol != null &&
            cols.numCol != null
        ) {
            val targetEntry = citation.matchedCollection
            val targetNum = citation.hadithNumber
            val bookMeta = cachedBookMeta.orEmpty()
            val candidateBookIds = bookMeta.values
                .filter { meta ->
                    meta.id == targetEntry.bookId ||
                        ArabicTextNormalizer.normalizeForSearch(meta.arabicName)
                            .contains(ArabicTextNormalizer.normalizeForSearch(targetEntry.arabicName))
                }
                .map { it.id }
                .ifEmpty { listOf(targetEntry.bookId) }
                .distinct()

            val matchedRows = mutableListOf<SqliteRow>()
            for (bid in candidateBookIds) {
                val rows = runCatching {
                    reader.findRowsByCompositeIndex(
                        table = hTable,
                        columnNames = listOf(cols.collIdCol, cols.numCol),
                        targetValues = listOf(bid, targetNum),
                        maxRows = limit
                    )
                }.getOrNull()
                if (!rows.isNullOrEmpty()) {
                    matchedRows.addAll(rows)
                }
            }
            if (matchedRows.isNotEmpty()) {
                val items = matchedRows.distinctBy { it.rowId }.map { row -> rowToSummary(row, cols, collections) }
                return@withContext OnlineHadithPage(
                    items = items,
                    nextAfterRowId = null,
                    reachedEnd = true,
                    statusNote = "Indexed citation lookup for ${targetEntry.englishName} #$targetNum (${items.size} match(es)).",
                    bytesFetchedTotal = bytesFetched,
                    requestCountTotal = requestCount,
                    searchStatus = OnlineSearchStatus.MATCH_FOUND
                )
            }
        }

        // 3. Full-corpus Arabic/English/French/transliteration indexed search via hadith-app.db FTS5 B-tree
        val ftsResult = if (plan.ftsArabicGroups.size > 1) {
            fts5Search.searchHadithIdsForGroups(plan.ftsArabicGroups, limit = limit)
        } else if (plan.ftsArabicGroups.size == 1) {
            fts5Search.searchHadithIds(plan.ftsArabicGroups.first().joinToString(" "), limit = limit)
        } else {
            fts5Search.searchHadithIds(trimmed, limit = limit)
        }

        if (ftsResult.status != OnlineSearchStatus.MATCH_FOUND) {
            return@withContext OnlineHadithPage(
                items = emptyList(),
                nextAfterRowId = null,
                reachedEnd = ftsResult.status == OnlineSearchStatus.NO_MATCH_COMPLETE,
                statusNote = ftsResult.diagnosticNote,
                bytesFetchedTotal = bytesFetched,
                requestCountTotal = requestCount,
                searchStatus = ftsResult.status
            )
        }

        // 4. Fetch authoritative full records from hadith-kg.db for every matched hadith_id
        val items = mutableListOf<KgHadithSummary>()
        var fetchFailure: Throwable? = null
        for (hadithId in ftsResult.hadithIds) {
            try {
                val row = if (cols.idCol != null && reader.isIntegerPrimaryKey(hTable, cols.idCol)) {
                    reader.getRowByRowId(hTable, hadithId)
                } else if (cols.idCol != null) {
                    reader.findRowsByIndexedColumn(hTable, cols.idCol, hadithId.toString(), maxRows = 1)?.firstOrNull()
                        ?: reader.getRowByRowId(hTable, hadithId)
                } else {
                    reader.getRowByRowId(hTable, hadithId)
                }
                if (row != null) {
                    items.add(rowToSummary(row, cols, collections))
                }
            } catch (e: Exception) {
                fetchFailure = e
                break
            }
        }

        if (items.isEmpty()) {
            return@withContext if (fetchFailure is IOException) {
                errorPage(
                    OnlineSearchStatus.CONNECTION_FAILED,
                    "Found matching hadith ID(s) online, but failed to retrieve their records: ${fetchFailure.localizedMessage ?: "network error"}."
                )
            } else {
                errorPage(
                    OnlineSearchStatus.PAGES_UNAVAILABLE,
                    "Index matched ${ftsResult.hadithIds.size} hadith ID(s), but the corresponding record pages in hadith-kg.db could not be retrieved."
                )
            }
        }

        val partialFetch = fetchFailure != null
        val note = if (fetchFailure != null) {
            "Loaded ${items.size} matching hadith(s), but retrieval stopped early (${fetchFailure.localizedMessage ?: "error"})."
        } else {
            ftsResult.diagnosticNote
        }

        OnlineHadithPage(
            items = items,
            nextAfterRowId = null,
            reachedEnd = !ftsResult.incomplete && !partialFetch && ftsResult.totalMatchedFtsRows <= items.size,
            statusNote = note,
            bytesFetchedTotal = bytesFetched,
            requestCountTotal = requestCount,
            searchStatus = OnlineSearchStatus.MATCH_FOUND
        )
    }

    suspend fun getHadithWithSanads(hadithExternalId: String): KgHadithWithSanads? =
        withContext(Dispatchers.IO) {
            reader.ensureInitialized()
            val hTable = findHadithsTable() ?: return@withContext null
            val cols = resolveHadithColumns(hTable) ?: return@withContext null
            val gradeScholarCol = findCol(hTable, "grade_scholar", "grading_scholar", "muhaddith", "ruling_by")
            val gradeSourceCol = findCol(hTable, "grade_source", "grading_source", "ruling_source")
            val bookCol = findCol(hTable, "book_title", "chapter", "bab", "kitab", "type")
            val chapterCol = findCol(hTable, "chapter_title", "chapter", "bab")
            val refCol = findCol(hTable, "takhrij", "source_ref", "reference", "ref", "url")
            val pageCol = findCol(hTable, "page_no", "page", "page_number")
            val typeCol = findCol(hTable, "type", "hadith_type")
            val takhrijCol = findCol(hTable, "takhrij")
            val groupCol = findCol(hTable, "group_id", "meaning_group_id")
            val inBookCol = findCol(hTable, "in_book_ref", "in_book_reference")
            val uscCol = findCol(hTable, "usc_msa_ref", "usc_msa_reference")
            val urlCol = findCol(hTable, "sunnah_url", "verified_url", "url", "source_url")

            val hadithRow = if (cols.idCol != null) {
                reader.findRowsByIndexedColumn(hTable, cols.idCol, hadithExternalId, maxRows = 1)?.firstOrNull()
                    ?: hadithExternalId.toLongOrNull()?.let { reader.getRowByRowId(hTable, it) }
            } else {
                hadithExternalId.toLongOrNull()?.let { reader.getRowByRowId(hTable, it) }
            } ?: return@withContext null

            val collections = loadCollectionsIfNeeded()
            val bookMeta = cachedBookMeta.orEmpty()
            val rowValues = hadithRow.values
            val collId = cols.collIdCol?.let { rowValues[it]?.trim()?.takeIf { s -> s.isNotEmpty() } }
            val meta = collId?.let { bookMeta[it] }
            val collName = cols.collNameCol?.let { rowValues[it] }?.takeIf { it.isNotBlank() }
                ?: collId?.let { collections[it] }
            val collEn = meta?.englishName ?: MultilingualHadithQueryEngine.englishNameForCollection(collName, collId)
            val hadithNum = cols.numCol?.let { rowValues[it]?.trim()?.takeIf { s -> s.isNotEmpty() } }
            val pageNo = pageCol?.let { rowValues[it]?.trim()?.takeIf { s -> s.isNotEmpty() } }
            val typeLabel = typeCol?.let { rowValues[it]?.trim()?.takeIf { s -> s.isNotEmpty() } }
            val takhrijId = takhrijCol?.let { rowValues[it]?.trim()?.takeIf { s -> s.isNotEmpty() } }
            val groupId = groupCol?.let { rowValues[it]?.trim()?.takeIf { s -> s.isNotEmpty() } }
            val inBookRef = inBookCol?.let { rowValues[it]?.trim()?.takeIf { s -> s.isNotEmpty() } }
            val uscMsaRef = uscCol?.let { rowValues[it]?.trim()?.takeIf { s -> s.isNotEmpty() } }
            val rawRef = refCol?.let { rowValues[it]?.trim()?.takeIf { s -> s.isNotEmpty() } }
            val verifiedUrl = MultilingualHadithQueryEngine.extractVerifiedUrl(
                urlCol?.let { rowValues[it] },
                rawRef
            )

            // Fetch parallel collection references in the same meaning group (`group_id` index)
            val additionalRefs = mutableListOf<AdditionalCollectionReference>()
            val seenKeys = mutableSetOf<String>()
            if (groupCol != null && !groupId.isNullOrBlank()) {
                val parallelRows = runCatching {
                    reader.findRowsByIndexedColumn(hTable, groupCol, groupId, maxRows = 12)
                }.getOrNull().orEmpty()
                for (pRow in parallelRows) {
                    val pExtId = cols.idCol?.let { pRow.values[it]?.trim() } ?: pRow.rowId.toString()
                    if (pExtId == hadithExternalId) continue
                    val pCid = cols.collIdCol?.let { pRow.values[it]?.trim()?.takeIf { s -> s.isNotEmpty() } }
                    val pMeta = pCid?.let { bookMeta[it] }
                    val pAr = cols.collNameCol?.let { pRow.values[it]?.trim()?.takeIf { s -> s.isNotEmpty() } }
                        ?: pCid?.let { collections[it] }
                    val pEn = pMeta?.englishName ?: MultilingualHadithQueryEngine.englishNameForCollection(pAr, pCid)
                    val pNum = cols.numCol?.let { pRow.values[it]?.trim()?.takeIf { s -> s.isNotEmpty() } }
                    val key = "${pCid.orEmpty()}|${pAr.orEmpty()}|${pNum.orEmpty()}|$pExtId"
                    if (seenKeys.add(key)) {
                        additionalRefs.add(
                            AdditionalCollectionReference(
                                collectionArabic = pAr,
                                collectionEnglish = pEn,
                                hadithNumber = pNum,
                                hadithExternalId = pExtId,
                                bookId = pCid,
                                inBookReference = inBookCol?.let { pRow.values[it]?.trim()?.takeIf { s -> s.isNotEmpty() } },
                                uscMsaReference = uscCol?.let { pRow.values[it]?.trim()?.takeIf { s -> s.isNotEmpty() } },
                                verifiedSunnahUrl = MultilingualHadithQueryEngine.extractVerifiedUrl(urlCol?.let { pRow.values[it] }),
                                takhrijId = takhrijCol?.let { pRow.values[it]?.trim()?.takeIf { s -> s.isNotEmpty() } }
                            )
                        )
                    }
                }
            }

            val referenceInfo = HadithReferenceInfo(
                primaryReferenceLabel = MultilingualHadithQueryEngine.buildPrimaryReferenceLabel(
                    collectionArabic = collName,
                    collectionEnglish = collEn,
                    hadithNumber = hadithNum,
                    bookId = collId
                ),
                verifiedSunnahUrl = verifiedUrl,
                inBookReference = inBookRef,
                uscMsaReference = uscMsaRef,
                originalHadithId = hadithExternalId,
                originalBookId = collId,
                originalPageNumber = pageNo,
                originalEditionNote = meta?.editionNote,
                takhrijId = takhrijId,
                meaningGroupId = groupId,
                hadithTypeLabel = typeLabel,
                additionalSourceIdentifiers = listOfNotNull(
                    takhrijId?.let { "Takhrij cluster: $it" },
                    groupId?.let { "Meaning group: $it" },
                    rawRef?.takeIf { it != takhrijId && it != verifiedUrl }?.let { "Source ref: $it" }
                ).distinct(),
                additionalCollectionReferences = additionalRefs
            )

            val chains = loadSanadsForHadith(hadithExternalId)

            KgHadithWithSanads(
                databaseId = ONLINE_DATABASE_ID,
                hadithExternalId = hadithExternalId,
                collectionArabic = collName,
                collectionEnglish = collEn,
                hadithNumber = hadithNum,
                bookTitle = bookCol?.let { rowValues[it] },
                chapterTitle = chapterCol?.let { rowValues[it] },
                matnArabic = extractHadithArabicText(rowValues, cols),
                matnEnglish = cols.matnEnCol?.let { rowValues[it] },
                hadithGrading = cols.gradeCol?.let { rowValues[it] }?.takeIf { it.isNotBlank() },
                hadithGradingScholar = gradeScholarCol?.let { rowValues[it] },
                hadithGradingSource = gradeSourceCol?.let { rowValues[it] },
                sourceReference = rawRef,
                chains = chains,
                referenceInfo = referenceInfo
            )
        }

    suspend fun getNarratorProfile(
        rawiExternalId: String,
        fallbackNameArabic: String = ""
    ): NarratorFullProfile? = withContext(Dispatchers.IO) {
        if (!NarratorIdentityGuards.isValidSourceIdentifier(rawiExternalId)) {
            return@withContext NarratorFullProfile(
                databaseId = ONLINE_DATABASE_ID,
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
                    sourceLabel = "hadith-kg.db (online)"
                ),
                sourceAttribution = ONLINE_SOURCE_ATTRIBUTION
            )
        }

        reader.ensureInitialized()
        val rTable = findRawisTable() ?: return@withContext null
        val idCol = findCol(rTable, "id", "rawi_id", "narrator_id", "uid")

        val rawiRow = if (idCol != null) {
            reader.findRowsByIndexedColumn(rTable, idCol, rawiExternalId, maxRows = 1)?.firstOrNull()
        } else {
            rawiExternalId.toLongOrNull()?.let { reader.getRowByRowId(rTable, it) }
        }

        val notes = mutableListOf<String>()
        val aqwalResult = loadAqwalForRawi(rawiExternalId)
        if (aqwalResult.note != null) notes.add(aqwalResult.note)

        val relationsResult = loadRelationsForRawi(rawiExternalId)
        if (relationsResult.second != null) notes.add(relationsResult.second!!)

        val associatedResult = loadAssociatedHadithsForRawi(rawiExternalId)
        if (associatedResult.note != null) notes.add(associatedResult.note)

        if (rawiRow == null) {
            return@withContext NarratorFullProfile(
                databaseId = ONLINE_DATABASE_ID,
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
                teachers = relationsResult.first.filter { it.relationType == "TEACHER" },
                students = relationsResult.first.filter { it.relationType == "STUDENT" },
                familyMembers = relationsResult.first.filter { it.relationType == "FAMILY" },
                aqwal = aqwalResult.items,
                associatedHadiths = associatedResult.items,
                availabilityNote = notes.joinToString("\n").takeIf { it.isNotBlank() },
                identityMatchBasis = NarratorIdentityGuards.buildIdentityMatchBasis(
                    externalId = rawiExternalId,
                    isUnmatched = true,
                    isStub = true,
                    sourceLabel = "hadith-kg.db (online)"
                ),
                sourceAttribution = ONLINE_SOURCE_ATTRIBUTION,
                aqwalTruncated = aqwalResult.truncated,
                associatedHadithsTruncated = associatedResult.truncated
            )
        }

        val values = rawiRow.values
        val mappedKeys = mutableSetOf<String>()
        idCol?.let { mappedKeys.add(it) }

        fun take(vararg candidates: String): String? {
            val col = findCol(rTable, *candidates) ?: return null
            mappedKeys.add(col)
            return values[col]?.trim()?.takeIf { it.isNotEmpty() }
        }

        val fullNameAr = take("full_name", "name_ar", "arabic_name", "name", "display_name", "title")
            ?: fallbackNameArabic.ifBlank { "Unknown narrator (#$rawiExternalId)" }
        val nameEn = take("name_en", "english_name", "transliteration")
        val altNames = take("alt_names", "alternative_names", "aliases", "nickname", "laqab", "shuhra", "fame_name")
        val kunyah = take("kunyah", "kunya", "kunya_ar")
        val lineage = take("nasab", "lineage", "nisba", "nisbah", "full_lineage")
        val birthDate = NarratorIdentityGuards.sanitizeRecordedYear(
            take("birth_year_raw", "birth_date", "birth_year", "born", "birth")
        )
        val deathDate = NarratorIdentityGuards.sanitizeRecordedYear(
            take("death_year_raw", "death_date", "death_year", "died", "death")
        )
        val tabaqa = take("tabaka", "tabaqa", "tabaqah", "generation", "tier")
        val residence = take("iqama", "places", "location", "city", "region", "country", "countries", "cities")
        val deathPlace = take("death_place")
        val places = listOfNotNull(
            residence,
            deathPlace?.takeIf { it != residence }?.let { "Died: $it" }
        ).joinToString(" · ").takeIf { it.isNotBlank() }
        val bioAr = take("biography", "bio", "bio_ar", "tarjama", "description", "notes")
        val bioEn = take("biography_en", "bio_en", "description_en")
        val familyInfo = take("family", "family_info", "relatives", "relations")
        val grade = take("rank", "grade", "grading", "rank_label", "reliability", "status", "jarh_tadil")
        val tadlis = take("has_tadlis", "tadlis", "is_mudallis", "tadlis_flag", "tadlis_level")
        val ikhtilat = take("has_ikhtilat", "ikhtilat", "ikhtilat_flag")
        val isStubRaw = take("is_stub", "stub")
        val isStub = isStubRaw == "1" || isStubRaw.equals("true", ignoreCase = true)
        val sourceRef = take("source", "source_ref", "reference", "source_url")

        val extraFields = values.entries
            .filter { it.key !in mappedKeys && !it.value.isNullOrBlank() }
            .map { it.key to it.value!! }

        NarratorFullProfile(
            databaseId = ONLINE_DATABASE_ID,
            externalId = rawiExternalId,
            fullNameArabic = fullNameAr,
            nameEnglish = nameEn,
            alternativeNames = altNames,
            kunyah = kunyah,
            lineage = lineage,
            birthDate = birthDate,
            deathDate = deathDate,
            generationTabaqa = tabaqa,
            locationPlaces = places,
            biographyArabic = bioAr,
            biographyEnglish = bioEn,
            familyInfo = familyInfo,
            recordedGrade = grade,
            tadlisFlag = tadlis,
            ikhtilatFlag = ikhtilat,
            isStub = isStub,
            isUnmatched = false,
            sourceReference = sourceRef,
            additionalFields = extraFields,
            teachers = relationsResult.first.filter { it.relationType == "TEACHER" },
            students = relationsResult.first.filter { it.relationType == "STUDENT" },
            familyMembers = relationsResult.first.filter { it.relationType == "FAMILY" },
            aqwal = aqwalResult.items,
            associatedHadiths = associatedResult.items,
            availabilityNote = notes.joinToString("\n").takeIf { it.isNotBlank() },
            identityMatchBasis = NarratorIdentityGuards.buildIdentityMatchBasis(
                externalId = rawiExternalId,
                isUnmatched = false,
                isStub = isStub,
                sourceLabel = "hadith-kg.db (online)"
            ),
            sourceAttribution = ONLINE_SOURCE_ATTRIBUTION,
            aqwalTruncated = aqwalResult.truncated,
            associatedHadithsTruncated = associatedResult.truncated
        )
    }

    suspend fun searchNarratorsOnline(
        query: String,
        afterRowId: Long? = null,
        limit: Int = 20
    ): OnlinePageResult<NarratorSummaryItem> = withContext(Dispatchers.IO) {
        reader.ensureInitialized()
        val rTable = findRawisTable()
            ?: throw IllegalStateException("No narrators table discovered in remote Hadith KG database.")
        val idCol = findCol(rTable, "id", "rawi_id", "narrator_id", "uid")
        val nameArCol = findCol(rTable, "full_name", "name_ar", "arabic_name", "name", "display_name", "title")
            ?: throw IllegalStateException("No Arabic name column discovered in '${rTable.name}'.")
        val nameEnCol = findCol(rTable, "name_en", "english_name", "transliteration")
        val altCol = findCol(rTable, "alt_names", "alternative_names", "aliases", "nickname", "laqab", "shuhra", "fame_name")
        val kunyahCol = findCol(rTable, "kunyah", "kunya", "kunya_ar")
        val lineageCol = findCol(rTable, "nasab", "lineage", "nisba", "nisbah", "full_lineage")
        val birthCol = findCol(rTable, "birth_year_raw", "birth_date", "birth_year", "born", "birth")
        val deathCol = findCol(rTable, "death_year_raw", "death_date", "death_year", "died", "death")
        val tabaqaCol = findCol(rTable, "tabaka", "tabaqa", "tabaqah", "generation", "tier")
        val gradeCol = findCol(rTable, "rank", "grade", "grading", "rank_label", "reliability", "status", "jarh_tadil")
        val stubCol = findCol(rTable, "is_stub", "stub")

        val trimmed = query.trim()

        // Fast exact ID lookup if numeric
        if (trimmed.isNotEmpty() && trimmed.all { it.isDigit() } && idCol != null && afterRowId == null) {
            val direct = reader.findRowsByIndexedColumn(rTable, idCol, trimmed, maxRows = 5)
            if (!direct.isNullOrEmpty()) {
                val items = direct.map { row ->
                    rawiRowToSummary(row, idCol, nameArCol, nameEnCol, altCol, kunyahCol, lineageCol, birthCol, deathCol, tabaqaCol, gradeCol, stubCol)
                }
                return@withContext OnlinePageResult(
                    items = items,
                    nextAfterRowId = null,
                    reachedEnd = true,
                    statusNote = "Exact online narrator ID lookup (#$trimmed).",
                    bytesFetchedTotal = bytesFetched,
                    requestCountTotal = requestCount
                )
            }
        }

        val plan = if (trimmed.isNotEmpty()) MultilingualHadithQueryEngine.analyzeQuery(trimmed) else null

        // Fast O(log N) Arabic prefix lookup via companion hadith-app.db `rawis.name` / `rawis.nickname` index
        if (trimmed.isNotEmpty() && afterRowId == null && plan != null) {
            val prefixCandidates = buildList {
                if (trimmed.any { it in '\u0600'..'\u06FF' }) add(trimmed)
                addAll(plan.arabicNarratorNames)
                addAll(plan.arabicKeywords)
            }.distinct().take(6)

            if (prefixCandidates.isNotEmpty()) {
                val matchedIds = fts5Search.searchRawiIdsByArabicPrefix(prefixCandidates, limit = limit)
                if (matchedIds.isNotEmpty()) {
                    val fetchedRows = matchedIds.mapNotNull { rid ->
                        if (idCol != null && reader.isIntegerPrimaryKey(rTable, idCol)) {
                            reader.getRowByRowId(rTable, rid)
                        } else if (idCol != null) {
                            reader.findRowsByIndexedColumn(rTable, idCol, rid.toString(), maxRows = 1)?.firstOrNull()
                        } else {
                            reader.getRowByRowId(rTable, rid)
                        }
                    }
                    if (fetchedRows.isNotEmpty()) {
                        val items = fetchedRows.map { row ->
                            rawiRowToSummary(row, idCol, nameArCol, nameEnCol, altCol, kunyahCol, lineageCol, birthCol, deathCol, tabaqaCol, gradeCol, stubCol)
                        }
                        return@withContext OnlinePageResult(
                            items = items,
                            nextAfterRowId = null,
                            reachedEnd = true,
                            statusNote = "Indexed multilingual narrator lookup (${items.size} match(es)).",
                            bytesFetchedTotal = bytesFetched,
                            requestCountTotal = requestCount
                        )
                    }
                }
            }
        }

        val scan = reader.scanTablePage(
            table = rTable,
            afterRowId = afterRowId,
            limit = limit,
            maxLeafPages = if (trimmed.isEmpty()) 12 else 28
        ) { row ->
            if (trimmed.isEmpty()) true else {
                val extId = idCol?.let { row.values[it] } ?: row.rowId.toString()
                val nameAr = row.values[nameArCol]
                val nameEn = nameEnCol?.let { row.values[it] }
                val alt = altCol?.let { row.values[it] }
                val kunyah = kunyahCol?.let { row.values[it] }
                val lineage = lineageCol?.let { row.values[it] }
                extId == trimmed || (plan != null && MultilingualHadithQueryEngine.matchesFields(plan, extId, nameAr, nameEn, alt, kunyah, lineage))
            }
        }

        val items = scan.rows.map { row ->
            rawiRowToSummary(row, idCol, nameArCol, nameEnCol, altCol, kunyahCol, lineageCol, birthCol, deathCol, tabaqaCol, gradeCol, stubCol)
        }
        val note = when {
            trimmed.isEmpty() -> "Showing ${items.size} live narrator record(s) from Hadith KG."
            scan.reachedEnd -> "Online search checked all records (${items.size} match(es))."
            else -> "Scanned ${scan.pagesVisited} online pages to avoid downloading the full database. Download for complete offline narrator search."
        }
        OnlinePageResult(
            items = items,
            nextAfterRowId = scan.nextAfterRowId,
            reachedEnd = scan.reachedEnd,
            statusNote = note,
            bytesFetchedTotal = bytesFetched,
            requestCountTotal = requestCount
        )
    }

    suspend fun searchSanadsOnline(
        query: String,
        afterRowId: Long? = null,
        limit: Int = 15
    ): OnlinePageResult<SanadSummaryItem> = withContext(Dispatchers.IO) {
        reader.ensureInitialized()
        val sTable = findSanadsTable()
            ?: throw IllegalStateException("No sanads table discovered in remote Hadith KG database.")
        val srTable = findSanadRawisTable()
            ?: throw IllegalStateException("No sanad-narrator link table discovered in remote Hadith KG database.")
        val sIdCol = findCol(sTable, "id", "sanad_id")
        val sHadithFk = findCol(sTable, "hadith_id", "hadith_uid")
            ?: throw IllegalStateException("No hadith_id column found in '${sTable.name}'.")
        val sLabelCol = findCol(sTable, "label", "name", "type", "hukum", "matn")

        val srSanadFk = findCol(srTable, "sanad_id", "chain_id", "isnad_id")
        val srPosCol = findCol(srTable, "pos", "position", "order_index", "seq", "rank")
        val srRawiFk = findCol(srTable, "rawi_id", "narrator_id", "rawis_id")
        val srNameCol = findCol(srTable, "rawi_name", "name", "narrator_name", "display_name")

        val hTable = findHadithsTable()
        val hIdCol = hTable?.let { findCol(it, "id", "hadith_id", "uid") }
        val hNumCol = hTable?.let { findCol(it, "no_inbook", "hadith_number", "number", "num", "hadith_no") }
        val hCollIdCol = hTable?.let { findCol(it, "collection_id", "book_id", "source_id") }
        val hCollNameCol = hTable?.let { findCol(it, "collection_name", "collection", "book_name", "source") }
        val rTable = findRawisTable()
        val rIdCol = rTable?.let { findCol(it, "id", "rawi_id", "narrator_id") }
        val rNameArCol = rTable?.let { findCol(it, "full_name", "name_ar", "arabic_name", "name") }

        val collections = loadCollectionsIfNeeded()
        val bookMeta = cachedBookMeta.orEmpty()
        val trimmed = query.trim()
        val plan = if (trimmed.isNotEmpty()) MultilingualHadithQueryEngine.analyzeQuery(trimmed) else null

        var sanadRows: List<SqliteRow> = emptyList()
        var nextCursor: Long? = null
        var reachedEnd = true
        var note = ""

        if (trimmed.isNotEmpty() && trimmed.all { it.isDigit() } && afterRowId == null) {
            val byHadith = reader.findRowsByIndexedColumn(sTable, sHadithFk, trimmed, maxRows = limit).orEmpty()
            val bySanad = if (sIdCol != null) reader.findRowsByIndexedColumn(sTable, sIdCol, trimmed, maxRows = 3).orEmpty() else emptyList()
            sanadRows = (bySanad + byHadith).distinctBy { it.rowId }
            note = "Exact online lookup for chain / hadith ID #$trimmed (${sanadRows.size} chain(s))."
        } else if (trimmed.isNotEmpty() && afterRowId == null && plan != null) {
            val resolvedSanadRows = linkedMapOf<Long, SqliteRow>()

            // A. Citation match (e.g. "Sahih al-Bukhari 3456", "Boukhari 123") -> composite index on hadiths -> sanads
            val citation = plan.parsedCitation
            if (citation?.matchedCollection != null && citation.hadithNumber != null &&
                hTable != null && hCollIdCol != null && hNumCol != null
            ) {
                val targetEntry = citation.matchedCollection
                val candidateBookIds = bookMeta.values
                    .filter { meta ->
                        meta.id == targetEntry.bookId ||
                            ArabicTextNormalizer.normalizeForSearch(meta.arabicName)
                                .contains(ArabicTextNormalizer.normalizeForSearch(targetEntry.arabicName))
                    }
                    .map { it.id }
                    .ifEmpty { listOf(targetEntry.bookId) }
                    .distinct()
                for (bid in candidateBookIds) {
                    val hRows = runCatching {
                        reader.findRowsByCompositeIndex(hTable, listOf(hCollIdCol, hNumCol), listOf(bid, citation.hadithNumber), maxRows = 5)
                    }.getOrNull().orEmpty()
                    for (hRow in hRows) {
                        val hid = hIdCol?.let { hRow.values[it] } ?: hRow.rowId.toString()
                        reader.findRowsByIndexedColumn(sTable, sHadithFk, hid, maxRows = limit)
                            .orEmpty()
                            .forEach { sr -> resolvedSanadRows.putIfAbsent(sr.rowId, sr) }
                    }
                }
            }

            // B. Narrator name / transliteration -> companion rawis index -> sanad_rawis -> sanads
            val rawiPrefixes = buildList {
                if (trimmed.any { it in '\u0600'..'\u06FF' }) add(trimmed)
                addAll(plan.arabicNarratorNames)
            }.distinct().take(5)
            if (rawiPrefixes.isNotEmpty() && srRawiFk != null && srSanadFk != null && resolvedSanadRows.size < limit) {
                val matchedRawiIds = fts5Search.searchRawiIdsByArabicPrefix(rawiPrefixes, limit = 10)
                for (rid in matchedRawiIds) {
                    if (resolvedSanadRows.size >= limit) break
                    val links = reader.findRowsByIndexedColumn(srTable, srRawiFk, rid.toString(), maxRows = 8).orEmpty()
                    for (lnk in links) {
                        if (resolvedSanadRows.size >= limit) break
                        val sid = lnk.values[srSanadFk] ?: continue
                        val sRow = if (sIdCol != null) {
                            reader.findRowsByIndexedColumn(sTable, sIdCol, sid, maxRows = 1)?.firstOrNull()
                        } else {
                            sid.toLongOrNull()?.let { reader.getRowByRowId(sTable, it) }
                        }
                        if (sRow != null) resolvedSanadRows.putIfAbsent(sRow.rowId, sRow)
                    }
                }
            }

            // C. Concept / text keyword -> companion FTS5 hadith IDs -> sanads
            if (resolvedSanadRows.size < limit && plan.ftsArabicGroups.isNotEmpty()) {
                val ftsRes = fts5Search.searchHadithIdsForGroups(plan.ftsArabicGroups, limit = 10)
                for (hid in ftsRes.hadithIds) {
                    if (resolvedSanadRows.size >= limit) break
                    reader.findRowsByIndexedColumn(sTable, sHadithFk, hid.toString(), maxRows = 3)
                        .orEmpty()
                        .forEach { sr -> resolvedSanadRows.putIfAbsent(sr.rowId, sr) }
                }
            }

            if (resolvedSanadRows.isNotEmpty()) {
                sanadRows = resolvedSanadRows.values.take(limit)
                note = "Indexed online chain search found ${sanadRows.size} chain(s) for \"$trimmed\"."
            } else {
                val scan = reader.scanTablePage(
                    table = sTable,
                    afterRowId = afterRowId,
                    limit = limit,
                    maxLeafPages = 20
                ) { row ->
                    val sId = sIdCol?.let { row.values[it] } ?: row.rowId.toString()
                    val hId = row.values[sHadithFk].orEmpty()
                    val label = sLabelCol?.let { row.values[it] }.orEmpty()
                    sId == trimmed || hId == trimmed || MultilingualHadithQueryEngine.matchesFields(plan, sId, hId, label)
                }
                sanadRows = scan.rows
                nextCursor = scan.nextAfterRowId
                reachedEnd = scan.reachedEnd
                note = "Searched ${scan.pagesVisited} online chain B-tree pages for \"$trimmed\"."
            }
        } else {
            val scan = reader.scanTablePage(
                table = sTable,
                afterRowId = afterRowId,
                limit = limit,
                maxLeafPages = if (trimmed.isEmpty()) 10 else 20
            ) { row ->
                if (trimmed.isEmpty()) true else {
                    val sId = sIdCol?.let { row.values[it] } ?: row.rowId.toString()
                    val hId = row.values[sHadithFk].orEmpty()
                    val label = sLabelCol?.let { row.values[it] }.orEmpty()
                    sId == trimmed || hId == trimmed || label.contains(trimmed, ignoreCase = true)
                }
            }
            sanadRows = scan.rows
            nextCursor = scan.nextAfterRowId
            reachedEnd = scan.reachedEnd
            note = if (trimmed.isEmpty()) {
                "Showing ${sanadRows.size} live transmission chain(s) directly from Hadith KG."
            } else {
                "Searched ${scan.pagesVisited} B-tree pages for \"$trimmed\"."
            }
        }

        val items = mutableListOf<SanadSummaryItem>()
        for (sRow in sanadRows) {
            val sanadId = sIdCol?.let { sRow.values[it] } ?: sRow.rowId.toString()
            val hadithId = sRow.values[sHadithFk] ?: continue

            val linkRows = if (srSanadFk != null) {
                reader.findRowsByIndexedColumn(srTable, srSanadFk, sanadId, maxRows = 40)
                    .orEmpty()
                    .sortedBy { srPosCol?.let { col -> it.values[col]?.toIntOrNull() } ?: it.rowId.toInt() }
            } else {
                emptyList()
            }

            val previewNames = linkRows.take(4).map { link ->
                srNameCol?.let { link.values[it] }?.takeIf { it.isNotBlank() }
                    ?: run {
                        val rId = srRawiFk?.let { link.values[it] }
                        if (!rId.isNullOrBlank() && rTable != null && rIdCol != null && rNameArCol != null) {
                            reader.findRowsByIndexedColumn(rTable, rIdCol, rId, maxRows = 1)?.firstOrNull()?.values?.get(rNameArCol)
                        } else null
                    }
                    ?: "راوٍ غير مطابق"
            }

            var collName: String? = null
            var hadithNum: String? = null
            if (hTable != null && hIdCol != null) {
                val hRow = reader.findRowsByIndexedColumn(hTable, hIdCol, hadithId, maxRows = 1)?.firstOrNull()
                if (hRow != null) {
                    hadithNum = hNumCol?.let { hRow.values[it] }
                    val cid = hCollIdCol?.let { hRow.values[it] }
                    val ar = hCollNameCol?.let { hRow.values[it] }?.takeIf { it.isNotBlank() }
                        ?: cid?.let { collections[it] }
                    val en = cid?.let { bookMeta[it]?.englishName }
                        ?: MultilingualHadithQueryEngine.englishNameForCollection(ar, cid)
                    collName = listOfNotNull(en, ar?.takeIf { it != en }).joinToString(" | ").takeIf { it.isNotBlank() }
                }
            }

            items.add(
                SanadSummaryItem(
                    databaseId = ONLINE_DATABASE_ID,
                    sanadExternalId = sanadId,
                    hadithExternalId = hadithId,
                    label = sLabelCol?.let { sRow.values[it] },
                    collectionName = collName,
                    hadithNumber = hadithNum,
                    chainLength = linkRows.size,
                    narratorPreviewArabic = previewNames
                )
            )
        }

        OnlinePageResult(
            items = items,
            nextAfterRowId = nextCursor,
            reachedEnd = reachedEnd,
            statusNote = note,
            bytesFetchedTotal = bytesFetched,
            requestCountTotal = requestCount
        )
    }

    private data class BoundedListResult<T>(
        val items: List<T>,
        val note: String?,
        val truncated: Boolean
    )

    private suspend fun loadAssociatedHadithsForRawi(
        rawiExternalId: String
    ): BoundedListResult<AssociatedHadithSanadItem> {
        val srTable = findSanadRawisTable() ?: return BoundedListResult(emptyList(), null, false)
        val sTable = findSanadsTable() ?: return BoundedListResult(emptyList(), null, false)
        val hTable = findHadithsTable() ?: return BoundedListResult(emptyList(), null, false)

        val srRawiFk = findCol(srTable, "rawi_id", "narrator_id", "rawis_id")
            ?: return BoundedListResult(emptyList(), null, false)
        val srSanadFk = findCol(srTable, "sanad_id", "chain_id", "isnad_id")
            ?: return BoundedListResult(emptyList(), null, false)
        val srPosCol = findCol(srTable, "pos", "position", "order_index", "seq", "rank")

        val sIdCol = findCol(sTable, "id", "sanad_id")
        val sHadithFk = findCol(sTable, "hadith_id", "hadith_uid")
            ?: return BoundedListResult(emptyList(), null, false)

        val hCols = resolveHadithColumns(hTable)
            ?: return BoundedListResult(emptyList(), null, false)

        val displayCap = 25
        val rawLinkRows = reader.findRowsByIndexedColumn(srTable, srRawiFk, rawiExternalId, maxRows = displayCap + 1)
            ?: return BoundedListResult(
                items = emptyList(),
                note = "Online lookup of associated hadiths/sanads is unavailable because '${srTable.name}.$srRawiFk' has no SQLite index in the remote file. Download the complete database to traverse all associated chains offline.",
                truncated = false
            )
        val truncated = rawLinkRows.size > displayCap
        val linkRows = if (truncated) rawLinkRows.take(displayCap) else rawLinkRows

        val collections = loadCollectionsIfNeeded()
        val out = mutableListOf<AssociatedHadithSanadItem>()
        val seen = mutableSetOf<String>()
        for (link in linkRows) {
            val sanadId = link.values[srSanadFk] ?: continue
            val pos = srPosCol?.let { link.values[it]?.toIntOrNull() } ?: 0
            val sRow = if (sIdCol != null) {
                reader.findRowsByIndexedColumn(sTable, sIdCol, sanadId, maxRows = 1)?.firstOrNull()
            } else {
                sanadId.toLongOrNull()?.let { reader.getRowByRowId(sTable, it) }
            } ?: continue
            val hadithId = sRow.values[sHadithFk] ?: continue
            val key = "$hadithId:$sanadId"
            if (!seen.add(key)) continue
            val hRow = if (hCols.idCol != null) {
                reader.findRowsByIndexedColumn(hTable, hCols.idCol, hadithId, maxRows = 1)?.firstOrNull()
            } else {
                hadithId.toLongOrNull()?.let { reader.getRowByRowId(hTable, it) }
            } ?: continue
            val collName = hCols.collNameCol?.let { hRow.values[it] }?.takeIf { it.isNotBlank() }
                ?: hCols.collIdCol?.let { cid -> hRow.values[cid]?.let { collections[it] } }
            out.add(
                AssociatedHadithSanadItem(
                    databaseId = ONLINE_DATABASE_ID,
                    hadithExternalId = hadithId,
                    sanadExternalId = sanadId,
                    collectionName = collName,
                    hadithNumber = hCols.numCol?.let { hRow.values[it] },
                    matnPreviewArabic = extractHadithArabicText(hRow.values, hCols),
                    narratorPositionInChain = pos
                )
            )
        }
        val note = if (truncated) {
            "Showing first $displayCap associated chain link(s) online to limit data usage. Download the complete database for full chain traversal."
        } else null
        return BoundedListResult(out, note, truncated)
    }

    private fun rawiRowToSummary(
        row: SqliteRow,
        idCol: String?,
        nameArCol: String,
        nameEnCol: String?,
        altCol: String?,
        kunyahCol: String?,
        lineageCol: String?,
        birthCol: String?,
        deathCol: String?,
        tabaqaCol: String?,
        gradeCol: String?,
        stubCol: String?
    ): NarratorSummaryItem {
        val extId = idCol?.let { row.values[it] } ?: row.rowId.toString()
        val stubRaw = stubCol?.let { row.values[it] }
        return NarratorSummaryItem(
            databaseId = ONLINE_DATABASE_ID,
            externalId = extId,
            fullNameArabic = row.values[nameArCol]?.takeIf { it.isNotBlank() } ?: "Unknown narrator (#$extId)",
            nameEnglish = nameEnCol?.let { row.values[it] }?.takeIf { it.isNotBlank() },
            kunyah = kunyahCol?.let { row.values[it] }?.takeIf { it.isNotBlank() },
            lineage = lineageCol?.let { row.values[it] }?.takeIf { it.isNotBlank() },
            birthDate = NarratorIdentityGuards.sanitizeRecordedYear(birthCol?.let { row.values[it] }),
            deathDate = NarratorIdentityGuards.sanitizeRecordedYear(deathCol?.let { row.values[it] }),
            generationTabaqa = tabaqaCol?.let { row.values[it] }?.takeIf { it.isNotBlank() },
            recordedGrade = gradeCol?.let { row.values[it] }?.takeIf { it.isNotBlank() },
            isStub = stubRaw == "1" || stubRaw.equals("true", ignoreCase = true),
            alternativeNames = altCol?.let { row.values[it] }?.takeIf { it.isNotBlank() }
        )
    }

    private suspend fun loadSanadsForHadith(hadithExternalId: String): List<SanadChainDetail> {
        val sTable = findSanadsTable() ?: return emptyList()
        val srTable = findSanadRawisTable() ?: return emptyList()

        val sIdCol = findCol(sTable, "id", "sanad_id")
        val sHadithFk = findCol(sTable, "hadith_id", "hadith_uid") ?: return emptyList()
        val sMaxRankCol = findCol(sTable, "max_rank", "length", "chain_length")
        val sGradeCol = findCol(sTable, "matn", "grade", "label")
        val sHukumCol = findCol(sTable, "hukum", "assessment", "description")
        val sLabelCol = findCol(sTable, "label", "name", "type", "matn", "hukum")

        val srSanadFk = findCol(srTable, "sanad_id", "chain_id", "isnad_id") ?: return emptyList()
        val srRawiFk = findCol(srTable, "rawi_id", "narrator_id", "rawis_id")
        val srPosCol = findCol(srTable, "pos", "position", "order_index", "seq", "rank")
        val srNameCol = findCol(srTable, "rawi_name", "name", "narrator_name", "display_name")
        val srPhraseCol = findCol(srTable, "phrase", "transmission_phrase", "connective", "formula", "sigha")

        val rTable = findRawisTable()
        val rIdCol = rTable?.let { findCol(it, "id", "rawi_id", "narrator_id") }
        val rNameArCol = rTable?.let { findCol(it, "full_name", "name_ar", "arabic_name", "name") }
        val rNameEnCol = rTable?.let { findCol(it, "name_en", "english_name", "transliteration") }
        val rStubCol = rTable?.let { findCol(it, "is_stub", "stub") }

        val sanadRows = reader.findRowsByIndexedColumn(sTable, sHadithFk, hadithExternalId, maxRows = 12)
            ?: return emptyList()

        val chains = mutableListOf<SanadChainDetail>()
        for (sRow in sanadRows) {
            val sanadId = sIdCol?.let { sRow.values[it] } ?: sRow.rowId.toString()
            val maxRank = sMaxRankCol?.let { sRow.values[it]?.toIntOrNull() }
            val chainGrade = sGradeCol?.let { sRow.values[it] }?.takeIf { it.isNotBlank() }
            val chainHukum = sHukumCol?.let { sRow.values[it] }?.takeIf { it.isNotBlank() }
            val label = sLabelCol?.let { sRow.values[it] }?.takeIf { it.isNotBlank() } ?: chainGrade ?: chainHukum

            val linkRows = reader.findRowsByIndexedColumn(srTable, srSanadFk, sanadId, maxRows = 64)
                .orEmpty()
                .sortedBy { link ->
                    srPosCol?.let { link.values[it]?.toIntOrNull() } ?: link.rowId.toInt()
                }

            val rawLinks = linkRows.mapIndexed { idx, srRow ->
                val pos = srPosCol?.let { srRow.values[it]?.toIntOrNull() } ?: idx
                val rawiExtId = srRawiFk?.let { srRow.values[it] }?.takeIf { NarratorIdentityGuards.isValidSourceIdentifier(it) }
                var nameAr = srNameCol?.let { srRow.values[it] }
                var nameEn: String? = null
                var isStub = false
                var isUnmatched = rawiExtId == null

                if (rawiExtId != null && rTable != null && rIdCol != null) {
                    val rRow = reader.findRowsByIndexedColumn(rTable, rIdCol, rawiExtId, maxRows = 1)?.firstOrNull()
                    if (rRow != null) {
                        if (nameAr.isNullOrBlank()) nameAr = rNameArCol?.let { rRow.values[it] }
                        nameEn = rNameEnCol?.let { rRow.values[it] }
                        val stubVal = rStubCol?.let { rRow.values[it] }
                        isStub = stubVal == "1" || stubVal.equals("true", ignoreCase = true)
                        isUnmatched = false
                    } else {
                        isUnmatched = true
                    }
                }

                SanadNarratorLink(
                    position = pos,
                    sequenceNumber = idx + 1,
                    rawiExternalId = rawiExtId,
                    nameArabic = nameAr?.takeIf { it.isNotBlank() } ?: "راوٍ غير مطابق",
                    nameEnglish = nameEn,
                    transmissionPhraseArabic = srPhraseCol?.let { srRow.values[it] },
                    isStub = isStub,
                    isUnmatched = isUnmatched,
                    aqwalCount = 0 // Loaded live inside Narrator Profile to minimize initial bytes
                )
            }
            val annotatedLinks = SanadStructuralGuards.annotateChainNodes(rawLinks)
            val structuralNote = SanadStructuralGuards.buildStructuralNote(annotatedLinks, chainHukum)

            chains.add(
                SanadChainDetail(
                    databaseId = ONLINE_DATABASE_ID,
                    sanadExternalId = sanadId,
                    label = label,
                    recordedDirectionNote = "Ordered strictly by recorded database position (${srPosCol ?: "rowid"} ascending; in Hadith KG pos = 0 is the compiler/author).",
                    maxRank = maxRank,
                    narrators = annotatedLinks,
                    chainGradeLabel = chainGrade,
                    chainAssessmentArabic = chainHukum,
                    structuralNote = structuralNote
                )
            )
        }
        return chains
    }

    private suspend fun loadAqwalForRawi(rawiExternalId: String): BoundedListResult<AqwalDisplayItem> {
        val aTable = findAqwalTable() ?: return BoundedListResult(emptyList(), null, false)
        val rawiFk = findCol(aTable, "rawi_id", "narrator_id", "rawis_id")
            ?: return BoundedListResult(emptyList(), null, false)
        val idCol = findCol(aTable, "id", "qawl_id", "statement_id")
        val scholarFk = findCol(aTable, "critic_id", "scholar_id", "alam_id", "alem_id", "naqid_id")
        val scholarNameCol = findCol(aTable, "critic_name", "scholar_name", "scholar", "critic", "naqid_name")
        val scholarNameEnCol = findCol(aTable, "critic_name_en", "scholar_name_en")
        val textArCol = findCol(aTable, "statement", "qawl", "text", "statement_text", "text_ar", "content", "arabic_text")
            ?: return BoundedListResult(emptyList(), null, false)
        val textEnCol = findCol(aTable, "statement_en", "translation_en", "english_translation")
        val sourceCol = findCol(aTable, "source", "source_ref", "reference", "book", "ref")
        val gradeCol = findCol(aTable, "grade", "verdict", "grade_verdict", "evaluation", "ruling", "classification", "label")

        val displayCap = 250
        val rawRows = reader.findRowsByIndexedColumn(aTable, rawiFk, rawiExternalId, maxRows = displayCap + 1)
            ?: return BoundedListResult(
                items = emptyList(),
                note = "Online lookup of individual Jarḥ wa Taʿdīl statements is unavailable because '${aTable.name}.$rawiFk' has no SQLite index in the remote file. Download the complete database for offline access.",
                truncated = false
            )
        val truncated = rawRows.size > displayCap
        val rows = if (truncated) rawRows.take(displayCap) else rawRows

        val items = rows.mapNotNull { row ->
            val v = row.values
            // Extra safeguard: confirm returned row actually belongs to the requested rawi_id
            val rowRawiId = v[rawiFk]?.trim()
            if (!rowRawiId.isNullOrEmpty() && rowRawiId != rawiExternalId.trim()) return@mapNotNull null

            val statementAr = v[textArCol]?.trim().orEmpty()
            if (statementAr.isEmpty()) return@mapNotNull null
            val sId = scholarFk?.let { v[it]?.trim()?.takeIf { id -> NarratorIdentityGuards.isValidSourceIdentifier(id) } }
            val lookup = sId?.let { lookupScholarById(it) }
            val resolvedScholarAr = scholarNameCol?.let { v[it] }?.takeIf { it.isNotBlank() }
                ?: lookup?.nameArabic
            val (attributionVerified, scholarAr) = NarratorIdentityGuards.classifyScholarAttribution(
                scholarExternalId = sId,
                resolvedScholarNameArabic = resolvedScholarAr
            )
            val scholarEn = scholarNameEnCol?.let { v[it] }?.takeIf { it.isNotBlank() }
                ?: lookup?.nameEnglish
            val sourceRef = sourceCol?.let { v[it]?.trim()?.takeIf { s -> s.isNotEmpty() } }

            AqwalDisplayItem(
                idKey = idCol?.let { v[it] } ?: row.rowId.toString(),
                scholarNameArabic = scholarAr,
                scholarNameEnglish = scholarEn,
                statementArabic = statementAr,
                statementEnglishVerified = textEnCol?.let { v[it]?.trim()?.takeIf { s -> s.isNotEmpty() } },
                sourceReference = sourceRef,
                recordedEvaluation = gradeCol?.let { v[it]?.trim()?.takeIf { s -> s.isNotEmpty() } },
                scholarAttributionVerified = attributionVerified,
                scholarExternalId = sId,
                scholarDeathYear = lookup?.deathYear,
                statementScopeLabel = "Individual critic statement (qawl)",
                citationLimitationNote = NarratorIdentityGuards.buildAqwalCitationLimitation(sourceRef, statementAr)
            )
        }
        val note = if (truncated) {
            "Showing first $displayCap scholarly statements (aqwāl) online. Download the complete database to inspect all recorded statements."
        } else null
        return BoundedListResult(items, note, truncated)
    }

    private suspend fun loadRelationsForRawi(rawiExternalId: String): Pair<List<NarratorRelationItem>, String?> {
        val relTable = reader.findTable(
            "rawi_relations",
            "narrator_relations",
            "teachers_students",
            "rawi_teachers_students",
            "rawi_edges"
        ) ?: return emptyList<NarratorRelationItem>() to null

        val fromCol = findCol(relTable, "rawi_id", "narrator_id", "source_id", "from_id")
            ?: return emptyList<NarratorRelationItem>() to null
        val toCol = findCol(relTable, "related_id", "target_id", "to_id", "other_id")
        val typeCol = findCol(relTable, "relation_type", "type", "rel_type", "kind")
            ?: return emptyList<NarratorRelationItem>() to null
        val nameCol = findCol(relTable, "related_name", "name", "target_name")

        val rows = reader.findRowsByIndexedColumn(relTable, fromCol, rawiExternalId, maxRows = 60)
            ?: return emptyList<NarratorRelationItem>() to
                "Online lookup of teacher/student relationships is unavailable because '${relTable.name}.$fromCol' is unindexed in the remote SQLite file. Download the complete database for full offline graph traversal."

        val rTable = findRawisTable()
        val rIdCol = rTable?.let { findCol(it, "id", "rawi_id", "narrator_id") }
        val rNameArCol = rTable?.let { findCol(it, "full_name", "name_ar", "arabic_name", "name") }

        val items = mutableListOf<NarratorRelationItem>()
        for (row in rows) {
            val rawType = row.values[typeCol]?.uppercase().orEmpty()
            val mappedType = when {
                rawType.contains("TEACH") || rawType.contains("SHEIKH") || rawType.contains("SHAYKH") -> "TEACHER"
                rawType.contains("STUD") || rawType.contains("PUPIL") || rawType.contains("TILMIDH") -> "STUDENT"
                rawType.contains("FAM") || rawType.contains("RELAT") || rawType.contains("FATHER") || rawType.contains("SON") || rawType.contains("BROTHER") -> "FAMILY"
                else -> continue
            }
            val toId = toCol?.let { row.values[it] }
            val nameAr = nameCol?.let { row.values[it] }?.takeIf { it.isNotBlank() }
                ?: if (toId != null && rTable != null && rIdCol != null && rNameArCol != null) {
                    reader.findRowsByIndexedColumn(rTable, rIdCol, toId, maxRows = 1)?.firstOrNull()?.values?.get(rNameArCol)
                } else {
                    null
                }
                ?: "Not available"
            items.add(
                NarratorRelationItem(
                    relatedExternalId = toId,
                    nameArabic = nameAr,
                    nameEnglish = null,
                    relationType = mappedType
                )
            )
        }
        return items to null
    }

    private suspend fun readMetaEntries(): List<Pair<String, String>> {
        val metaTable = reader.findTable("meta", "metadata", "info") ?: return emptyList()
        val scan = reader.scanTablePage(metaTable, afterRowId = null, limit = 25, maxLeafPages = 3)
        val cols = metaTable.columns.map { it.name }
        return scan.rows.mapNotNull { row ->
            if (cols.size >= 2) {
                val k = row.values[cols[0]]?.trim().orEmpty()
                val v = row.values[cols[1]]?.trim().orEmpty()
                if (k.isNotEmpty() || v.isNotEmpty()) k to v else null
            } else if (cols.size == 1) {
                val v = row.values[cols[0]]?.trim().orEmpty()
                if (v.isNotEmpty()) "meta" to v else null
            } else {
                null
            }
        }
    }

    private suspend fun loadCollectionsIfNeeded(): Map<String, String> {
        cachedCollections?.let { return it }
        val cTable = reader.findTable("collections", "collection", "books", "sources") ?: return emptyMap()
        val idCol = findCol(cTable, "id", "collection_id", "book_id") ?: return emptyMap()
        val nameCol = findCol(cTable, "name_ar", "name", "title_ar", "title", "collection_name") ?: return emptyMap()
        val nameEnCol = findCol(cTable, "name_en", "english_name", "title_en")
        val cityCol = findCol(cTable, "city")
        val darCol = findCol(cTable, "dar")
        val tabaaCol = findCol(cTable, "tabaa")
        val scan = reader.scanTablePage(cTable, afterRowId = null, limit = 1000, maxLeafPages = 32)
        val map = mutableMapOf<String, String>()
        val metaMap = mutableMapOf<String, BookMeta>()
        for (row in scan.rows) {
            val k = row.values[idCol]?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val ar = row.values[nameCol]?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val en = nameEnCol?.let { row.values[it]?.trim()?.takeIf { s -> s.isNotEmpty() } }
                ?: MultilingualHadithQueryEngine.englishNameForCollection(ar, k)
            val edition = listOfNotNull(
                cityCol?.let { row.values[it]?.trim()?.takeIf { s -> s.isNotEmpty() } },
                darCol?.let { row.values[it]?.trim()?.takeIf { s -> s.isNotEmpty() } },
                tabaaCol?.let { row.values[it]?.trim()?.takeIf { s -> s.isNotEmpty() } }
            ).joinToString(" · ").takeIf { it.isNotBlank() }
            map[k] = ar
            metaMap[k] = BookMeta(id = k, arabicName = ar, englishName = en, editionNote = edition)
        }
        cachedCollections = map
        cachedBookMeta = metaMap
        return map
    }

    /**
     * Exact O(log N) critic lookup by `alems.id` with caching so all 1,015 scholars
     * resolve accurately without truncating a table scan.
     */
    private suspend fun lookupScholarById(scholarExternalId: String): ScholarInfo? {
        val trimmed = scholarExternalId.trim()
        if (!NarratorIdentityGuards.isValidSourceIdentifier(trimmed)) return null
        scholarCache[trimmed]?.let { return it }

        val cTable = reader.findTable("alems", "alem", "critics", "critic", "scholars", "scholar", "alam", "nuqqad")
            ?: return null
        val idCol = findCol(cTable, "id", "critic_id", "scholar_id", "alem_id") ?: return null
        val nameArCol = findCol(cTable, "name_ar", "full_name", "name", "title")
        val shuhraCol = findCol(cTable, "shuhra")
        val nameEnCol = findCol(cTable, "name_en", "english_name")
        val deathCol = findCol(cTable, "death_year", "death_date", "died")

        val row = reader.findRowsByIndexedColumn(cTable, idCol, trimmed, maxRows = 1)?.firstOrNull()
            ?: trimmed.toLongOrNull()?.let { reader.getRowByRowId(cTable, it) }
            ?: return null
        val ar = nameArCol?.let { row.values[it]?.trim()?.takeIf { s -> s.isNotEmpty() } }
            ?: shuhraCol?.let { row.values[it]?.trim()?.takeIf { s -> s.isNotEmpty() } }
            ?: return null
        val en = nameEnCol?.let { row.values[it]?.trim()?.takeIf { s -> s.isNotEmpty() } }
        val deathYear = NarratorIdentityGuards.sanitizeRecordedYear(deathCol?.let { row.values[it] })
        val resolved = ScholarInfo(nameArabic = ar, nameEnglish = en, deathYear = deathYear)
        scholarCache[trimmed] = resolved
        return resolved
    }

    private data class HadithColumns(
        val idCol: String?,
        val nassCol: String?,
        val matnStartCol: String?,
        val matnEndCol: String?,
        val tarafNassCol: String?,
        val legacyMatnArCol: String?,
        val matnEnCol: String?,
        val numCol: String?,
        val gradeCol: String?,
        val collIdCol: String?,
        val collNameCol: String?
    )

    private fun resolveHadithColumns(hTable: ParsedTableMeta): HadithColumns? {
        val nassCol = findCol(hTable, "nass")
        val legacyMatnArCol = if (nassCol == null) {
            findCol(hTable, "matn", "text_ar", "arabic_text", "hadith_text", "text", "body", "content")
                ?: return null
        } else {
            null
        }
        return HadithColumns(
            idCol = findCol(hTable, "id", "hadith_id", "uid"),
            nassCol = nassCol,
            matnStartCol = findCol(hTable, "matn_start"),
            matnEndCol = findCol(hTable, "matn_end"),
            tarafNassCol = findCol(hTable, "taraf_nass"),
            legacyMatnArCol = legacyMatnArCol,
            matnEnCol = findCol(hTable, "matn_en", "english_text", "translation_en", "text_en"),
            numCol = findCol(hTable, "no_inbook", "hadith_number", "number", "num", "hadith_no", "ref_no"),
            gradeCol = if (nassCol != null) {
                // In hadith-kg.db, `hadiths.matn` stores the hukm/grading label (e.g. صحيح / ضعيف).
                findCol(hTable, "grade", "grading", "hukm", "ruling", "status", "matn")
            } else {
                findCol(hTable, "grade", "grading", "hukm", "ruling", "status")
            },
            collIdCol = findCol(hTable, "collection_id", "book_id", "source_id"),
            collNameCol = findCol(hTable, "collection_name", "collection", "book_name", "source")
        )
    }

    private fun extractHadithArabicText(
        values: Map<String, String?>,
        cols: HadithColumns
    ): String {
        if (cols.nassCol != null) {
            val nass = values[cols.nassCol].orEmpty()
            val start = cols.matnStartCol?.let { values[it]?.toIntOrNull() }
            val end = cols.matnEndCol?.let { values[it]?.toIntOrNull() }
            if (start != null && end != null && start in 0 until end && end <= nass.length) {
                val slice = nass.substring(start, end).trim()
                if (slice.isNotEmpty()) return slice
            }
            if (nass.isNotBlank()) return nass
            return cols.tarafNassCol?.let { values[it] }.orEmpty()
        }
        return cols.legacyMatnArCol?.let { values[it] }.orEmpty()
    }

    private fun errorPage(status: OnlineSearchStatus, note: String): OnlineHadithPage =
        OnlineHadithPage(
            items = emptyList(),
            nextAfterRowId = null,
            reachedEnd = false,
            statusNote = note,
            bytesFetchedTotal = bytesFetched,
            requestCountTotal = requestCount,
            searchStatus = status
        )

    private fun rowToSummary(
        row: SqliteRow,
        cols: HadithColumns,
        collections: Map<String, String>
    ): KgHadithSummary {
        val extId = cols.idCol?.let { row.values[it] } ?: row.rowId.toString()
        val collId = cols.collIdCol?.let { row.values[it] }
        val collName = cols.collNameCol?.let { row.values[it] }?.takeIf { it.isNotBlank() }
            ?: collId?.let { collections[it] }
        val collEn = collId?.let { cachedBookMeta?.get(it)?.englishName }
            ?: MultilingualHadithQueryEngine.englishNameForCollection(collName, collId)
        return KgHadithSummary(
            databaseId = ONLINE_DATABASE_ID,
            hadithExternalId = extId,
            collectionArabic = collName,
            collectionEnglish = collEn,
            hadithNumber = cols.numCol?.let { row.values[it] },
            matnArabic = extractHadithArabicText(row.values, cols),
            matnEnglish = cols.matnEnCol?.let { row.values[it] },
            hadithGrading = cols.gradeCol?.let { row.values[it] }?.takeIf { it.isNotBlank() },
            sanadCount = -1,
            primaryChainLength = 0
        )
    }

    private fun findHadithsTable() = reader.findTable("hadiths", "hadith", "ahadith")
    private fun findSanadsTable() = reader.findTable("sanads", "sanad", "isnads", "isnad", "chains")
    private fun findSanadRawisTable() = reader.findTable(
        "sanad_rawis", "sanad_rawi", "isnad_rawis", "sanad_narrators", "chain_narrators", "isnad_edges"
    )
    private fun findRawisTable() = reader.findTable("rawis", "rawi", "narrators", "narrator", "ruwat")
    private fun findAqwalTable() = reader.findTable(
        "aqwal", "jarh_taodil", "jarh_tadil", "jarh_wa_tadil", "criticisms",
        "criticism", "critic_statements", "evaluations", "rawi_aqwal", "rawi_evaluations"
    )

    private fun findCol(table: ParsedTableMeta, vararg candidates: String): String? =
        reader.findColumn(table, *candidates)

    /**
     * Authoritative online existence check for a Hadith-KG `rawi_id` using HTTP 206 byte-range
     * B-tree index traversal. Fails closed: returns [RawiLookupResult.Unavailable] if the table/column
     * lacks an index or if any network/parse error occurs.
     */
    suspend fun rawiExists(rawiExternalId: String): com.sadaqahapps.hadithlibrary.data.local.rijal.repository.RawiLookupResult =
        withContext(Dispatchers.IO) {
            val trimmed = rawiExternalId.trim()
            val asLong = trimmed.toLongOrNull()
            if (asLong == null || asLong <= 0L) {
                return@withContext com.sadaqahapps.hadithlibrary.data.local.rijal.repository.RawiLookupResult.InvalidId(asLong ?: -1L)
            }
            try {
                reader.ensureInitialized()
                val rTable = findRawisTable()
                    ?: return@withContext com.sadaqahapps.hadithlibrary.data.local.rijal.repository.RawiLookupResult.Unavailable(
                        "No rawis table discovered in remote Hadith KG database."
                    )
                val idCol = findCol(rTable, "id", "rawi_id", "narrator_id", "uid")
                    ?: return@withContext com.sadaqahapps.hadithlibrary.data.local.rijal.repository.RawiLookupResult.Unavailable(
                        "No rawi_id column discovered in remote table '${rTable.name}'."
                    )
                val rows = reader.findRowsByIndexedColumn(rTable, idCol, trimmed, maxRows = 1)
                    ?: return@withContext com.sadaqahapps.hadithlibrary.data.local.rijal.repository.RawiLookupResult.Unavailable(
                        "Remote '${rTable.name}.$idCol' has no B-tree index for exact rawi_id validation."
                    )
                if (rows.isNotEmpty()) {
                    com.sadaqahapps.hadithlibrary.data.local.rijal.repository.RawiLookupResult.Exists(ONLINE_SOURCE_ATTRIBUTION)
                } else {
                    com.sadaqahapps.hadithlibrary.data.local.rijal.repository.RawiLookupResult.NotFound(
                        "Completed exact online B-tree lookup — rawi_id $trimmed does not exist in remote hadith-kg.db."
                    )
                }
            } catch (e: IOException) {
                com.sadaqahapps.hadithlibrary.data.local.rijal.repository.RawiLookupResult.Unavailable(
                    "Online Hadith KG lookup failed: ${e.localizedMessage ?: "network error"}."
                )
            } catch (e: Exception) {
                com.sadaqahapps.hadithlibrary.data.local.rijal.repository.RawiLookupResult.Unavailable(
                    "Online Hadith KG validation error: ${e.localizedMessage ?: e.javaClass.simpleName}."
                )
            }
        }

    companion object {
        const val ONLINE_DATABASE_ID = -100L
        const val ONLINE_SOURCE_ATTRIBUTION = "EmadJumaah/hadith-kg (hadith-kg.db, CC-BY-4.0)"
    }
}
