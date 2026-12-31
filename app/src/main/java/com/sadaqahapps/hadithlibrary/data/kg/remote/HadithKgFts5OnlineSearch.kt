package com.sadaqahapps.hadithlibrary.data.kg.remote

import com.sadaqahapps.hadithlibrary.data.local.model.OnlineSearchStatus
import java.io.IOException

/**
 * Pure-Kotlin HTTP `206 Partial Content` reader for the SQLite FTS5 full-text index
 * hosted in `EmadJumaah/hadith-kg/resolve/main/hadith-app.db`.
 *
 * `hadith-kg.db` has no text index on `hadiths.nass`, so querying the companion FTS5 index
 * in `hadith-app.db` lets us perform genuine O(log N) full-text Arabic/English search across
 * all ~715,790 hadiths using only a handful of 4 KB range requests, then resolve the real
 * `hadith_id`s from `hadiths_fts_content` (`c0 = "h<id>"`).
 */
class HadithKgFts5OnlineSearch(
    private val sourceUrl: String = HADITH_APP_DIRECT_DB_URL,
    private val byteRangeSource: ByteRangeSource = HttpByteRangeSource(sourceUrl),
    private val maxContinuationPagesPerTerm: Int = DEFAULT_MAX_CONTINUATION_PAGES
) {
    private val reader = RemoteSqliteBTreeReader(byteRangeSource)

    @Volatile
    private var cachedSegments: List<Fts5Segment>? = null

    val bytesFetched: Long
        get() = reader.bytesFetched

    val requestCount: Int
        get() = reader.requestCount

    data class Fts5Segment(
        val segid: Int,
        val pgnoFirst: Int,
        val pgnoLast: Int
    )

    data class Fts5SearchResult(
        val status: OnlineSearchStatus,
        val hadithIds: List<Long>,
        val normalizedTerms: List<String>,
        val totalMatchedFtsRows: Int,
        val incomplete: Boolean,
        val diagnosticNote: String,
        val bytesFetchedTotal: Long,
        val requestCountTotal: Int
    )

    data class Fts5Leaf(
        val iRowidOff: Int,
        val szLeaf: Int,
        val termOffsets: List<Int>,
        val data: ByteArray
    )

    data class TermPostingOutcome(
        val ftsRowIds: Set<Long>,
        val complete: Boolean
    )

    suspend fun searchHadithIds(query: String, limit: Int = 20): Fts5SearchResult {
        val trimmed = query.trim()
        if (hasUnsupportedFtsSyntax(trimmed)) {
            return Fts5SearchResult(
                status = OnlineSearchStatus.UNSUPPORTED_OPERATION,
                hadithIds = emptyList(),
                normalizedTerms = emptyList(),
                totalMatchedFtsRows = 0,
                incomplete = false,
                diagnosticNote = "Wildcard and advanced FTS query operators are not supported in online search. Enter plain Arabic or English words, or an exact Hadith ID.",
                bytesFetchedTotal = reader.bytesFetched,
                requestCountTotal = reader.requestCount
            )
        }

        val terms = normalizeArabicForFts5(trimmed)
        if (terms.isEmpty()) {
            return Fts5SearchResult(
                status = OnlineSearchStatus.UNSUPPORTED_OPERATION,
                hadithIds = emptyList(),
                normalizedTerms = emptyList(),
                totalMatchedFtsRows = 0,
                incomplete = false,
                diagnosticNote = "Search query contains no searchable Arabic or Latin terms.",
                bytesFetchedTotal = reader.bytesFetched,
                requestCountTotal = reader.requestCount
            )
        }

        val distinctTerms = terms.distinct()
        try {
            reader.ensureInitialized()
        } catch (e: IOException) {
            return connectionFailed(distinctTerms, e)
        } catch (e: IllegalArgumentException) {
            return pagesUnavailable(distinctTerms, e.message ?: "Remote search index header is invalid.")
        } catch (e: Exception) {
            return connectionFailed(distinctTerms, e)
        }

        val ftsDataTable = reader.findTable("hadiths_fts_data")
        val ftsIdxTable = reader.findTable("hadiths_fts_idx")
        val ftsContentTable = reader.findTable("hadiths_fts_content")
        if (ftsDataTable == null || ftsIdxTable == null || ftsContentTable == null) {
            return pagesUnavailable(
                distinctTerms,
                "Required full-text search index tables are unavailable in the remote Hadith KG search file."
            )
        }

        val segments = try {
            loadSegmentsIfNeeded(ftsDataTable)
        } catch (e: IOException) {
            return connectionFailed(distinctTerms, e)
        } catch (e: Exception) {
            return pagesUnavailable(distinctTerms, e.message ?: "Unable to read FTS5 index structure.")
        }

        if (segments.isEmpty()) {
            return pagesUnavailable(
                distinctTerms,
                "FTS5 index structure record is empty or unreadable."
            )
        }

        var intersection: Set<Long>? = null
        var anyIncomplete = false

        for (term in distinctTerms) {
            val posting = try {
                lookupTermAcrossSegments(ftsDataTable, ftsIdxTable, segments, term)
            } catch (e: IOException) {
                return connectionFailed(distinctTerms, e)
            } catch (e: Exception) {
                return pagesUnavailable(distinctTerms, "Required FTS5 index pages could not be read: ${e.message ?: "unexpected error"}")
            }

            if (!posting.complete) {
                anyIncomplete = true
            }

            // If this term finished completely across all segments with zero hits,
            // the AND intersection across the entire corpus is guaranteed empty.
            if (posting.complete && posting.ftsRowIds.isEmpty()) {
                return Fts5SearchResult(
                    status = OnlineSearchStatus.NO_MATCH_COMPLETE,
                    hadithIds = emptyList(),
                    normalizedTerms = distinctTerms,
                    totalMatchedFtsRows = 0,
                    incomplete = false,
                    diagnosticNote = "Completed full-index search across all ${segments.size} FTS5 segments — no matching hadith for \"$trimmed\".",
                    bytesFetchedTotal = reader.bytesFetched,
                    requestCountTotal = reader.requestCount
                )
            }

            intersection = when {
                intersection == null -> posting.ftsRowIds
                posting.complete -> intersection.intersect(posting.ftsRowIds)
                else -> {
                    // Partial posting set: cannot prove absence of non-included IDs.
                    intersection.intersect(posting.ftsRowIds)
                }
            }

            if (intersection.isEmpty() && !anyIncomplete) {
                return Fts5SearchResult(
                    status = OnlineSearchStatus.NO_MATCH_COMPLETE,
                    hadithIds = emptyList(),
                    normalizedTerms = distinctTerms,
                    totalMatchedFtsRows = 0,
                    incomplete = false,
                    diagnosticNote = "Completed full-index search across all ${segments.size} FTS5 segments — no hadith contained all terms in \"$trimmed\".",
                    bytesFetchedTotal = reader.bytesFetched,
                    requestCountTotal = reader.requestCount
                )
            }
        }

        val matchedFtsIds = intersection.orEmpty().sorted()
        if (matchedFtsIds.isEmpty()) {
            return Fts5SearchResult(
                status = if (anyIncomplete) OnlineSearchStatus.INCOMPLETE_SEARCH else OnlineSearchStatus.NO_MATCH_COMPLETE,
                hadithIds = emptyList(),
                normalizedTerms = distinctTerms,
                totalMatchedFtsRows = 0,
                incomplete = anyIncomplete,
                diagnosticNote = if (anyIncomplete) {
                    "Search did not finish reading all continuation pages for one or more very common words. Add a more distinctive word or enter an exact Hadith ID."
                } else {
                    "Completed full-index search across all ${segments.size} FTS5 segments — no matching hadith for \"$trimmed\"."
                },
                bytesFetchedTotal = reader.bytesFetched,
                requestCountTotal = reader.requestCount
            )
        }

        val resolvedHadithIds = mutableListOf<Long>()
        val targetCount = limit.coerceAtLeast(1)
        try {
            for (ftsRowId in matchedFtsIds) {
                if (resolvedHadithIds.size >= targetCount) break
                val contentRow = reader.getRowByRowId(ftsContentTable, ftsRowId) ?: continue
                val c0 = contentRow.values["c0"]?.trim() ?: continue
                val parsedId = parseHadithIdFromC0(c0) ?: continue
                if (parsedId !in resolvedHadithIds) {
                    resolvedHadithIds.add(parsedId)
                }
            }
        } catch (e: IOException) {
            return connectionFailed(distinctTerms, e)
        } catch (e: Exception) {
            return pagesUnavailable(distinctTerms, "Matched index entries could not be resolved: ${e.message ?: "unexpected error"}")
        }

        if (resolvedHadithIds.isEmpty()) {
            return Fts5SearchResult(
                status = OnlineSearchStatus.PAGES_UNAVAILABLE,
                hadithIds = emptyList(),
                normalizedTerms = distinctTerms,
                totalMatchedFtsRows = matchedFtsIds.size,
                incomplete = anyIncomplete,
                diagnosticNote = "Index matched ${matchedFtsIds.size} entry/entries, but the content mapping pages could not be resolved.",
                bytesFetchedTotal = reader.bytesFetched,
                requestCountTotal = reader.requestCount
            )
        }

        val note = if (anyIncomplete) {
            "Found ${resolvedHadithIds.size} verified match(es) from the online FTS5 index (very common term truncated after $maxContinuationPagesPerTerm continuation pages per segment)."
        } else {
            "Full-index FTS5 search across all ${segments.size} segments matched ${matchedFtsIds.size} hadith(s) (showing ${resolvedHadithIds.size})."
        }

        return Fts5SearchResult(
            status = OnlineSearchStatus.MATCH_FOUND,
            hadithIds = resolvedHadithIds,
            normalizedTerms = distinctTerms,
            totalMatchedFtsRows = matchedFtsIds.size,
            incomplete = anyIncomplete,
            diagnosticNote = note,
            bytesFetchedTotal = reader.bytesFetched,
            requestCountTotal = reader.requestCount
        )
    }

    /**
     * Evaluates a disjunction of conjunctive term groups (e.g. `[["رمضان"], ["صيام"]]` or
     * `[["أبو", "هريرة"], ["أبي", "هريرة"]]`) against the FTS5 index, uniting matches across
     * groups up to [limit] distinct hadith IDs.
     */
    suspend fun searchHadithIdsForGroups(
        termGroups: List<List<String>>,
        limit: Int = 20
    ): Fts5SearchResult {
        val cleanGroups = termGroups
            .map { group -> group.flatMap { normalizeArabicForFts5(it) }.distinct() }
            .filter { it.isNotEmpty() }
            .distinct()
        if (cleanGroups.isEmpty()) {
            return Fts5SearchResult(
                status = OnlineSearchStatus.UNSUPPORTED_OPERATION,
                hadithIds = emptyList(),
                normalizedTerms = emptyList(),
                totalMatchedFtsRows = 0,
                incomplete = false,
                diagnosticNote = "Search query contains no searchable Arabic or Latin terms.",
                bytesFetchedTotal = reader.bytesFetched,
                requestCountTotal = reader.requestCount
            )
        }
        if (cleanGroups.size == 1) {
            return searchHadithIds(cleanGroups.first().joinToString(" "), limit = limit)
        }

        try {
            reader.ensureInitialized()
        } catch (e: IOException) {
            return connectionFailed(cleanGroups.flatten().distinct(), e)
        } catch (e: Exception) {
            return pagesUnavailable(cleanGroups.flatten().distinct(), e.message ?: "Unable to read FTS5 index.")
        }

        val ftsDataTable = reader.findTable("hadiths_fts_data")
        val ftsIdxTable = reader.findTable("hadiths_fts_idx")
        val ftsContentTable = reader.findTable("hadiths_fts_content")
        if (ftsDataTable == null || ftsIdxTable == null || ftsContentTable == null) {
            return pagesUnavailable(
                cleanGroups.flatten().distinct(),
                "Required full-text search index tables are unavailable in the remote Hadith KG search file."
            )
        }

        val segments = try {
            loadSegmentsIfNeeded(ftsDataTable)
        } catch (e: IOException) {
            return connectionFailed(cleanGroups.flatten().distinct(), e)
        } catch (e: Exception) {
            return pagesUnavailable(cleanGroups.flatten().distinct(), e.message ?: "Unable to read FTS5 structure.")
        }
        if (segments.isEmpty()) {
            return pagesUnavailable(cleanGroups.flatten().distinct(), "FTS5 index structure record is empty.")
        }

        val combinedFtsIds = linkedSetOf<Long>()
        var anyIncomplete = false
        for (group in cleanGroups) {
            if (combinedFtsIds.size >= limit * 2) break
            var groupIntersection: Set<Long>? = null
            var groupEmpty = false
            for (term in group) {
                val posting = try {
                    lookupTermAcrossSegments(ftsDataTable, ftsIdxTable, segments, term)
                } catch (e: IOException) {
                    return connectionFailed(cleanGroups.flatten().distinct(), e)
                } catch (e: Exception) {
                    return pagesUnavailable(cleanGroups.flatten().distinct(), "Required FTS5 index pages could not be read.")
                }
                if (!posting.complete) anyIncomplete = true
                if (posting.complete && posting.ftsRowIds.isEmpty()) {
                    groupEmpty = true
                    break
                }
                groupIntersection = if (groupIntersection == null) posting.ftsRowIds else groupIntersection.intersect(posting.ftsRowIds)
                if (groupIntersection.isEmpty() && posting.complete) {
                    groupEmpty = true
                    break
                }
            }
            if (!groupEmpty && !groupIntersection.isNullOrEmpty()) {
                combinedFtsIds.addAll(groupIntersection.sorted())
            }
        }

        val allNormalized = cleanGroups.flatten().distinct()
        if (combinedFtsIds.isEmpty()) {
            return Fts5SearchResult(
                status = if (anyIncomplete) OnlineSearchStatus.INCOMPLETE_SEARCH else OnlineSearchStatus.NO_MATCH_COMPLETE,
                hadithIds = emptyList(),
                normalizedTerms = allNormalized,
                totalMatchedFtsRows = 0,
                incomplete = anyIncomplete,
                diagnosticNote = "Completed multilingual online search across FTS5 segments — no matching hadiths found.",
                bytesFetchedTotal = reader.bytesFetched,
                requestCountTotal = reader.requestCount
            )
        }

        val resolvedIds = mutableListOf<Long>()
        val targetCount = limit.coerceAtLeast(1)
        for (ftsRowId in combinedFtsIds) {
            if (resolvedIds.size >= targetCount) break
            val contentRow = reader.getRowByRowId(ftsContentTable, ftsRowId) ?: continue
            val c0 = contentRow.values["c0"]?.trim() ?: continue
            val parsedId = parseHadithIdFromC0(c0) ?: continue
            if (parsedId !in resolvedIds) resolvedIds.add(parsedId)
        }

        return if (resolvedIds.isEmpty()) {
            pagesUnavailable(allNormalized, "Matched FTS5 entries could not be resolved from content table.")
        } else {
            Fts5SearchResult(
                status = OnlineSearchStatus.MATCH_FOUND,
                hadithIds = resolvedIds,
                normalizedTerms = allNormalized,
                totalMatchedFtsRows = combinedFtsIds.size,
                incomplete = anyIncomplete,
                diagnosticNote = "Matched ${resolvedIds.size} hadith(s) across ${cleanGroups.size} multilingual query term group(s).",
                bytesFetchedTotal = reader.bytesFetched,
                requestCountTotal = reader.requestCount
            )
        }
    }

    /**
     * Queries the companion `hadith-app.db` `rawis` table using `idx_rawis_name` / `idx_rawis_nickname`
     * for O(log N) Arabic prefix resolution (e.g. `عائشة`, `أبو هريرة`, `عمر بن الخطاب`).
     */
    suspend fun searchRawiIdsByArabicPrefix(
        arabicPrefixes: List<String>,
        limit: Int = 25
    ): List<Long> {
        val clean = arabicPrefixes.map { it.trim() }.filter { it.length >= 2 }.distinct()
        if (clean.isEmpty()) return emptyList()
        return runCatching {
            reader.ensureInitialized()
            val rawisTable = reader.findTable("rawis") ?: return@runCatching emptyList()
            val idCol = reader.findColumn(rawisTable, "id", "rawi_id")
            val nameCol = reader.findColumn(rawisTable, "name", "full_name") ?: return@runCatching emptyList()
            val nickCol = reader.findColumn(rawisTable, "nickname", "nick_name")
            val out = linkedSetOf<Long>()
            for (prefix in clean) {
                if (out.size >= limit) break
                reader.findRowsByIndexedPrefix(rawisTable, nameCol, prefix, maxRows = limit - out.size)
                    .orEmpty()
                    .forEach { row ->
                        val rid = idCol?.let { row.values[it]?.toLongOrNull() } ?: row.rowId
                        if (rid > 0L) out.add(rid)
                    }
                if (nickCol != null && out.size < limit) {
                    reader.findRowsByIndexedPrefix(rawisTable, nickCol, prefix, maxRows = limit - out.size)
                        .orEmpty()
                        .forEach { row ->
                            val rid = idCol?.let { row.values[it]?.toLongOrNull() } ?: row.rowId
                            if (rid > 0L) out.add(rid)
                        }
                }
            }
            out.toList()
        }.getOrDefault(emptyList())
    }

    private suspend fun loadSegmentsIfNeeded(ftsDataTable: ParsedTableMeta): List<Fts5Segment> {
        cachedSegments?.let { return it }
        val raw = reader.getRawRowByRowId(ftsDataTable, FTS5_STRUCTURE_ROWID)
            ?: throw IllegalStateException("Missing FTS5 structure record (id=10).")
        val blob = raw.getOrNull(1) as? ByteArray
            ?: throw IllegalStateException("FTS5 structure record block is not a BLOB.")
        val parsed = parseStructureRecord(blob)
        cachedSegments = parsed
        return parsed
    }

    private suspend fun lookupTermAcrossSegments(
        ftsDataTable: ParsedTableMeta,
        ftsIdxTable: ParsedTableMeta,
        segments: List<Fts5Segment>,
        term: String
    ): TermPostingOutcome {
        val targetKey = byteArrayOf('0'.code.toByte()) + term.toByteArray(Charsets.UTF_8)
        val outRowIds = linkedSetOf<Long>()
        var allComplete = true

        for (seg in segments) {
            val floor = reader.findFloorInWithoutRowIdTable(
                table = ftsIdxTable,
                keyValues = listOf(seg.segid.toLong(), targetKey)
            )

            val floorSegId = (floor?.getOrNull(0) as? Long)?.toInt()
            var startPg = if (floorSegId == seg.segid) {
                val rawPg = floor.getOrNull(2) as? Long ?: 0L
                (rawPg ushr 1).toInt().coerceIn(seg.pgnoFirst, seg.pgnoLast)
            } else {
                seg.pgnoFirst
            }

            // If floor pointed at a continuation page whose index prefix equals targetKey,
            // walk back briefly to capture the beginning of the term's doclist.
            val floorKey = floor?.getOrNull(1) as? ByteArray
            if (floorSegId == seg.segid &&
                floorKey != null &&
                floorKey.contentEquals(targetKey) &&
                startPg > seg.pgnoFirst
            ) {
                var backSteps = 0
                while (startPg > seg.pgnoFirst && backSteps < 4) {
                    val leaf = readFtsLeaf(ftsDataTable, seg.segid, startPg) ?: break
                    val firstOff = leaf.termOffsets.firstOrNull()
                    if (firstOff == 4) break // starts with a brand new term
                    // Check if previous page actually ends with targetKey
                    val prevLeaf = readFtsLeaf(ftsDataTable, seg.segid, startPg - 1) ?: break
                    val prevTerms = decodeLeafTerms(prevLeaf)
                    if (prevTerms.lastOrNull()?.termBytes?.contentEquals(targetKey) == true) {
                        startPg--
                        backSteps++
                    } else {
                        break
                    }
                }
            }

            val segResult = scanTermInSegmentStartingAt(ftsDataTable, seg, startPg, targetKey)
            outRowIds.addAll(segResult.ftsRowIds)
            if (!segResult.complete) allComplete = false
        }

        return TermPostingOutcome(outRowIds, complete = allComplete)
    }

    private suspend fun scanTermInSegmentStartingAt(
        ftsDataTable: ParsedTableMeta,
        seg: Fts5Segment,
        startPg: Int,
        targetKey: ByteArray
    ): TermPostingOutcome {
        val leaf = readFtsLeaf(ftsDataTable, seg.segid, startPg)
            ?: return TermPostingOutcome(emptySet(), complete = false)

        val decodedTerms = decodeLeafTerms(leaf)
        val matchIdx = decodedTerms.indexOfFirst { it.termBytes.contentEquals(targetKey) }
        if (matchIdx < 0) {
            // Double-check if targetKey is strictly smaller than all terms? No, floor ensures
            // we are at the right leaf. Wait: if page is pure continuation (no terms), it
            // can only happen when we landed in the middle of a huge term; treat as incomplete.
            return if (decodedTerms.isEmpty()) {
                TermPostingOutcome(emptySet(), complete = false)
            } else {
                TermPostingOutcome(emptySet(), complete = true)
            }
        }

        val entry = decodedTerms[matchIdx]
        val docEnd = if (matchIdx + 1 < decodedTerms.size) {
            decodedTerms[matchIdx + 1].termStartOffset
        } else {
            leaf.szLeaf
        }

        val rowIds = linkedSetOf<Long>()
        decodeDoclistSegment(leaf.data, entry.doclistStartOffset, docEnd, rowIds)

        // If this term was the last term on the leaf, its doclist may continue onto pg+1, pg+2, ...
        if (matchIdx == decodedTerms.lastIndex) {
            var nextPg = startPg + 1
            var contPages = 0
            while (nextPg <= seg.pgnoLast) {
                if (contPages >= maxContinuationPagesPerTerm) {
                    return TermPostingOutcome(rowIds, complete = false)
                }
                val contLeaf = readFtsLeaf(ftsDataTable, seg.segid, nextPg)
                    ?: return TermPostingOutcome(rowIds, complete = false)

                val firstOff = contLeaf.termOffsets.firstOrNull()
                // A brand new term directory starting at offset 4 means previous term ended cleanly.
                if (firstOff == 4) {
                    break
                }

                val contEnd = firstOff ?: contLeaf.szLeaf
                if (contLeaf.iRowidOff in 4 until contEnd) {
                    decodeDoclistSegment(contLeaf.data, contLeaf.iRowidOff, contEnd, rowIds)
                }
                contPages++

                // If a new term begins on this continuation page, the previous term finished here.
                if (firstOff != null) {
                    break
                }
                nextPg++
            }
        }

        return TermPostingOutcome(rowIds, complete = true)
    }

    private suspend fun readFtsLeaf(
        ftsDataTable: ParsedTableMeta,
        segid: Int,
        pgno: Int
    ): Fts5Leaf? {
        val rowid = (segid.toLong() shl FTS5_SEGID_SHIFT) or pgno.toLong()
        val raw = reader.getRawRowByRowId(ftsDataTable, rowid) ?: return null
        val blob = raw.getOrNull(1) as? ByteArray ?: return null
        return parseFts5Leaf(blob)
    }

    private fun connectionFailed(terms: List<String>, e: Throwable): Fts5SearchResult =
        Fts5SearchResult(
            status = OnlineSearchStatus.CONNECTION_FAILED,
            hadithIds = emptyList(),
            normalizedTerms = terms,
            totalMatchedFtsRows = 0,
            incomplete = false,
            diagnosticNote = "Online search request failed: ${e.localizedMessage ?: "network error"}. Check your internet connection and retry.",
            bytesFetchedTotal = reader.bytesFetched,
            requestCountTotal = reader.requestCount
        )

    private fun pagesUnavailable(terms: List<String>, reason: String): Fts5SearchResult =
        Fts5SearchResult(
            status = OnlineSearchStatus.PAGES_UNAVAILABLE,
            hadithIds = emptyList(),
            normalizedTerms = terms,
            totalMatchedFtsRows = 0,
            incomplete = false,
            diagnosticNote = reason,
            bytesFetchedTotal = reader.bytesFetched,
            requestCountTotal = reader.requestCount
        )

    data class DecodedLeafTerm(
        val termStartOffset: Int,
        val termBytes: ByteArray,
        val doclistStartOffset: Int
    )

    companion object {
        const val HADITH_APP_DIRECT_DB_URL =
            "https://huggingface.co/datasets/EmadJumaah/hadith-kg/resolve/main/hadith-app.db"
        const val FTS5_STRUCTURE_ROWID = 10L
        const val FTS5_SEGID_SHIFT = 37
        const val DEFAULT_MAX_CONTINUATION_PAGES = 40

        /**
         * Normalizes Arabic and Latin text to match `hadiths_fts_content` in `hadith-app.db`:
         * - Strips tashkeel (`U+064B..U+065F`, `U+0670`, `U+06D6..U+06ED`) and tatweel (`U+0640`)
         * - Normalizes `أ إ آ ٱ -> ا`, `ى -> ي`, `ة -> ه`
         * - Preserves `ؤ`, `ئ`, `ء` verbatim (verified against live `hadiths_fts_content`)
         * - Lowercases ASCII/Latin letters
         * - Splits on whitespace and punctuation into non-empty tokens
         */
        fun normalizeArabicForFts5(text: String): List<String> {
            val sb = StringBuilder(text.length)
            for (ch in text) {
                val code = ch.code
                val mapped: Char? = when {
                    code in 0x064B..0x065F || code == 0x0670 || code in 0x06D6..0x06ED -> null
                    code == 0x0640 -> null // tatweel
                    ch == 'أ' || ch == 'إ' || ch == 'آ' || ch == 'ٱ' -> 'ا'
                    ch == 'ى' -> 'ي'
                    ch == 'ة' -> 'ه'
                    ch in 'A'..'Z' -> ch + 32
                    else -> ch
                }
                if (mapped != null) sb.append(mapped)
            }

            val tokens = mutableListOf<String>()
            val current = StringBuilder()
            for (ch in sb) {
                if (ch.isLetterOrDigit()) {
                    current.append(ch)
                } else if (current.isNotEmpty()) {
                    tokens.add(current.toString())
                    current.setLength(0)
                }
            }
            if (current.isNotEmpty()) {
                tokens.add(current.toString())
            }
            return tokens
        }

        fun hasUnsupportedFtsSyntax(query: String): Boolean {
            if (query.isEmpty()) return false
            if (query.contains('*') || query.contains('?')) return true
            if (query.contains('^')) return true
            if (Regex("""\bNEAR\s*\(""", RegexOption.IGNORE_CASE).containsMatchIn(query)) return true
            if (Regex("""\b[a-zA-Z0-9_]+\s*:""").containsMatchIn(query)) return true
            return false
        }

        fun parseHadithIdFromC0(c0: String): Long? {
            val t = c0.trim()
            if (t.isEmpty()) return null
            val stripped = if (t[0] == 'h' || t[0] == 'H') t.substring(1) else t
            return stripped.toLongOrNull()
        }

        /**
         * Decodes the FTS5 structure BLOB (`hadiths_fts_data` row `id = 10`).
         * Format: 4-byte cookie (BE), nLevel, nSegTotal, nPagesTotal, then for each level:
         * flags, nSeg, and nSeg triples of (segid, pgnoFirst, pgnoLast).
         */
        fun parseStructureRecord(blob: ByteArray): List<Fts5Segment> {
            if (blob.size < 7) return emptyList()
            var offset = 4 // skip u32 cookie
            val (nLevel, o1) = SqliteFormatParser.readVarint(blob, offset)
            val (_, o2) = SqliteFormatParser.readVarint(blob, o1) // nSegTotal
            val (_, o3) = SqliteFormatParser.readVarint(blob, o2) // nPagesTotal
            offset = o3

            val segments = mutableListOf<Fts5Segment>()
            for (level in 0 until nLevel.toInt()) {
                if (offset >= blob.size) break
                val (_, oFlags) = SqliteFormatParser.readVarint(blob, offset)
                if (oFlags >= blob.size) break
                val (nSeg, oNSeg) = SqliteFormatParser.readVarint(blob, oFlags)
                offset = oNSeg
                for (s in 0 until nSeg.toInt()) {
                    if (offset >= blob.size) break
                    val (segid, oS) = SqliteFormatParser.readVarint(blob, offset)
                    val (pgFirst, oF) = SqliteFormatParser.readVarint(blob, oS)
                    val (pgLast, oL) = SqliteFormatParser.readVarint(blob, oF)
                    offset = oL
                    if (segid > 0 && pgFirst > 0 && pgLast >= pgFirst) {
                        segments.add(
                            Fts5Segment(
                                segid = segid.toInt(),
                                pgnoFirst = pgFirst.toInt(),
                                pgnoLast = pgLast.toInt()
                            )
                        )
                    }
                }
            }
            return segments
        }

        fun parseFts5Leaf(blob: ByteArray): Fts5Leaf? {
            if (blob.size < 4) return null
            val iRowidOff = SqliteFormatParser.readUInt16BE(blob, 0)
            val szLeaf = SqliteFormatParser.readUInt16BE(blob, 2)
            if (szLeaf < 4 || szLeaf > blob.size) return null

            val offs = mutableListOf<Int>()
            var pos = szLeaf
            var prev = 0
            while (pos < blob.size) {
                val (delta, next) = SqliteFormatParser.readVarint(blob, pos)
                val abs = if (offs.isEmpty()) delta.toInt() else prev + delta.toInt()
                if (abs < 4 || abs >= szLeaf) break
                offs.add(abs)
                prev = abs
                pos = next
            }
            return Fts5Leaf(
                iRowidOff = iRowidOff,
                szLeaf = szLeaf,
                termOffsets = offs,
                data = blob
            )
        }

        fun decodeLeafTerms(leaf: Fts5Leaf): List<DecodedLeafTerm> {
            val data = leaf.data
            val out = ArrayList<DecodedLeafTerm>(leaf.termOffsets.size)
            var prevBytes = ByteArray(0)
            leaf.termOffsets.forEachIndexed { idx, off ->
                if (off < 4 || off >= leaf.szLeaf) return@forEachIndexed
                val nKeep: Int
                val afterKeep: Int
                if (idx == 0) {
                    nKeep = 0
                    afterKeep = off
                } else {
                    val (nk, next) = SqliteFormatParser.readVarint(data, off)
                    nKeep = nk.toInt().coerceIn(0, prevBytes.size)
                    afterKeep = next
                }
                if (afterKeep >= leaf.szLeaf) return@forEachIndexed
                val (nAppLong, bodyStart) = SqliteFormatParser.readVarint(data, afterKeep)
                val nApp = nAppLong.toInt().coerceAtLeast(0)
                val bodyEnd = (bodyStart + nApp).coerceAtMost(leaf.szLeaf)
                val term = ByteArray(nKeep + (bodyEnd - bodyStart))
                if (nKeep > 0) System.arraycopy(prevBytes, 0, term, 0, nKeep)
                if (bodyEnd > bodyStart) System.arraycopy(data, bodyStart, term, nKeep, bodyEnd - bodyStart)
                prevBytes = term
                out.add(DecodedLeafTerm(termStartOffset = off, termBytes = term, doclistStartOffset = bodyEnd))
            }
            return out
        }

        /**
         * Decodes FTS5 delta-encoded `(rowid, szPoslistRaw, poslistBytes...)` entries
         * starting at [startOffset] up to [endOffset] (exclusive).
         * Note: in FTS5, the very first rowid on a leaf page (or first entry in a new term)
         * is stored directly as an absolute value, and subsequent entries are deltas.
         */
        fun decodeDoclistSegment(
            data: ByteArray,
            startOffset: Int,
            endOffset: Int,
            outRowIds: MutableSet<Long>
        ) {
            var pos = startOffset
            var curRowId = 0L
            var first = true
            while (pos < endOffset && pos < data.size) {
                val (valLong, nextPos) = SqliteFormatParser.readVarint(data, pos)
                curRowId = if (first) valLong else curRowId + valLong
                first = false
                if (curRowId > 0L) {
                    outRowIds.add(curRowId)
                }
                pos = nextPos
                if (pos >= endOffset || pos >= data.size) break
                val (szPoslistRaw, afterSz) = SqliteFormatParser.readVarint(data, pos)
                val skipBytes = (szPoslistRaw ushr 1).toInt().coerceAtLeast(0)
                pos = afterSz + skipBytes
            }
        }
    }
}
