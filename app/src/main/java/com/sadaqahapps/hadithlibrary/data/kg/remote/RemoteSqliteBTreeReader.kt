package com.sadaqahapps.hadithlibrary.data.kg.remote

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.ByteArrayOutputStream

data class SqliteRow(
    val rowId: Long,
    val values: Map<String, String?>
)

data class ScanPageResult(
    val rows: List<SqliteRow>,
    val nextAfterRowId: Long?,
    val pagesVisited: Int,
    val reachedEnd: Boolean
)

/**
 * Pure-Kotlin read-only SQLite3 B-tree reader operating over any [ByteRangeSource]
 * (e.g. HTTPS `206 Partial Content` on Hugging Face LFS/Xet).
 *
 * Fetches only the exact B-tree pages and overflow pages needed for each query,
 * with an in-memory LRU page cache.
 */
class RemoteSqliteBTreeReader(
    private val source: ByteRangeSource,
    private val maxCachedPages: Int = 512
) {
    private val initMutex = Mutex()
    private val cacheLock = Any()

    private val pageCache = object : LinkedHashMap<Int, ByteArray>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, ByteArray>?): Boolean =
            size > maxCachedPages
    }

    @Volatile
    var header: SqliteHeader? = null
        private set

    @Volatile
    var tables: Map<String, ParsedTableMeta> = emptyMap()
        private set

    @Volatile
    var indexesByTable: Map<String, List<ParsedIndexMeta>> = emptyMap()
        private set

    val isInitialized: Boolean
        get() = header != null && tables.isNotEmpty()

    val totalRemoteBytes: Long
        get() = source.totalSizeBytes

    val bytesFetched: Long
        get() = source.bytesFetched

    val requestCount: Int
        get() = source.requestCount

    fun resetTrafficStats() {
        source.resetStats()
    }

    suspend fun ensureInitialized() {
        if (isInitialized) return
        initMutex.withLock {
            if (isInitialized) return
            source.ensureInitialized()
            val hdrBytes = source.readRange(0L, 99L)
            val parsedHdr = SqliteFormatParser.parseHeader(hdrBytes)
            header = parsedHdr

            // Read Page 1 completely and parse sqlite_master (sqlite_schema)
            val schemaRows = mutableListOf<List<Any?>>()
            traverseTableBTree(
                rootPage = 1,
                hdr = parsedHdr,
                afterRowId = null,
                maxRows = 10_000,
                maxLeafPages = 64
            ) { _, rawValues ->
                schemaRows.add(rawValues)
                true
            }

            val parsedTables = linkedMapOf<String, ParsedTableMeta>()
            val parsedIndexes = mutableMapOf<String, MutableList<ParsedIndexMeta>>()

            for (row in schemaRows) {
                val type = row.getOrNull(0) as? String ?: continue
                val name = row.getOrNull(1) as? String ?: continue
                val tblName = row.getOrNull(2) as? String ?: continue
                val rootPage = (row.getOrNull(3) as? Long)?.toInt() ?: 0
                val sql = row.getOrNull(4) as? String ?: ""
                if (rootPage <= 0 || name.startsWith("sqlite_")) continue

                val entry = SqliteSchemaEntry(type, name, tblName, rootPage, sql)
                when (type.lowercase()) {
                    "table" -> {
                        val meta = SqliteFormatParser.parseCreateTable(entry)
                        if (meta.columns.isNotEmpty()) {
                            parsedTables[name] = meta
                        }
                    }
                    "index" -> {
                        val idxMeta = SqliteFormatParser.parseCreateIndex(entry)
                        if (idxMeta != null) {
                            parsedIndexes.getOrPut(tblName.lowercase()) { mutableListOf() }.add(idxMeta)
                        }
                    }
                }
            }

            tables = parsedTables
            indexesByTable = parsedIndexes
        }
    }

    fun findTable(vararg candidates: String): ParsedTableMeta? {
        val lower = tables.entries.associateBy { it.key.lowercase() }
        for (c in candidates) {
            lower[c.lowercase()]?.value?.let { return it }
        }
        return null
    }

    fun hasColumn(table: ParsedTableMeta, name: String): String? =
        table.columns.firstOrNull { it.name.equals(name, ignoreCase = true) }?.name

    fun findColumn(table: ParsedTableMeta, vararg candidates: String): String? {
        for (c in candidates) {
            val hit = table.columns.firstOrNull { it.name.equals(c, ignoreCase = true) }
            if (hit != null) return hit.name
        }
        return null
    }

    fun findIndexForLeadingColumn(table: ParsedTableMeta, columnName: String): ParsedIndexMeta? {
        val list = indexesByTable[table.name.lowercase()] ?: return null
        return list.firstOrNull { idx ->
            idx.columns.firstOrNull()?.equals(columnName, ignoreCase = true) == true
        }
    }

    fun findIndexForColumnsPrefix(table: ParsedTableMeta, columnNames: List<String>): ParsedIndexMeta? {
        if (columnNames.isEmpty()) return null
        val list = indexesByTable[table.name.lowercase()] ?: return null
        return list.firstOrNull { idx ->
            idx.columns.size >= columnNames.size &&
                columnNames.indices.all { i -> idx.columns[i].equals(columnNames[i], ignoreCase = true) }
        }
    }

    fun isIntegerPrimaryKey(table: ParsedTableMeta, columnName: String): Boolean {
        val idx = table.integerPrimaryKeyIndex
        return idx >= 0 && table.columns.getOrNull(idx)?.name.equals(columnName, ignoreCase = true)
    }

    fun isLeadingPrimaryKey(table: ParsedTableMeta, columnName: String): Boolean =
        table.isWithoutRowId &&
            table.primaryKeyColumns.firstOrNull()?.equals(columnName, ignoreCase = true) == true

    /**
     * Scans rows from a table B-tree starting strictly after [afterRowId] (if provided),
     * collecting up to [limit] rows while visiting at most [maxLeafPages] leaf pages.
     */
    suspend fun scanTablePage(
        table: ParsedTableMeta,
        afterRowId: Long? = null,
        limit: Int = 25,
        maxLeafPages: Int = 24,
        filter: ((SqliteRow) -> Boolean)? = null
    ): ScanPageResult {
        ensureInitialized()
        if (table.isWithoutRowId) {
            return ScanPageResult(emptyList(), null, 0, reachedEnd = true)
        }
        val hdr = header!!
        val matched = mutableListOf<SqliteRow>()
        var lastVisitedRowId: Long? = null
        var hitLimit = false
        var leafPagesVisited = 0

        val result = traverseTableBTree(
            rootPage = table.rootPage,
            hdr = hdr,
            afterRowId = afterRowId,
            maxRows = Int.MAX_VALUE,
            maxLeafPages = maxLeafPages
        ) { rowId, rawValues ->
            lastVisitedRowId = rowId
            val mapped = mapRowValues(table, rowId, rawValues)
            if (filter == null || filter(mapped)) {
                matched.add(mapped)
                if (matched.size >= limit) {
                    hitLimit = true
                    return@traverseTableBTree false
                }
            }
            true
        }
        leafPagesVisited = result.leafPagesVisited

        val reachedEnd = !hitLimit && !result.stoppedByPageBudget
        return ScanPageResult(
            rows = matched,
            nextAfterRowId = if (reachedEnd) null else lastVisitedRowId,
            pagesVisited = leafPagesVisited,
            reachedEnd = reachedEnd
        )
    }

    /**
     * O(log N) exact lookup by SQLite rowid (or INTEGER PRIMARY KEY alias).
     */
    suspend fun getRowByRowId(table: ParsedTableMeta, targetRowId: Long): SqliteRow? {
        ensureInitialized()
        if (table.isWithoutRowId) return null
        val hdr = header!!
        val raw = findRowInTableBTree(table.rootPage, hdr, targetRowId) ?: return null
        return mapRowValues(table, targetRowId, raw)
    }

    /**
     * O(log N) exact lookup returning raw typed SQLite column values (including BLOB [ByteArray]).
     */
    suspend fun getRawRowByRowId(table: ParsedTableMeta, targetRowId: Long): List<Any?>? {
        ensureInitialized()
        if (table.isWithoutRowId) return null
        val hdr = header!!
        return findRowInTableBTree(table.rootPage, hdr, targetRowId)
    }

    /**
     * Looks up rows where [columnName] equals [targetValue] using:
     * 1) Direct table B-tree lookup if [columnName] is the INTEGER PRIMARY KEY (O(log N)),
     * 2) Direct WITHOUT ROWID B-tree lookup if [columnName] is the leading PK column (O(log N)),
     * 3) Secondary index B-tree lookup if an index leads with [columnName] (O(log N)), including
     *    secondary indexes on WITHOUT ROWID tables (whose leaf records store indexed cols + PK cols).
     *
     * Returns `null` if no fast lookup path exists (caller decides whether to fall back or explain).
     */
    suspend fun findRowsByIndexedColumn(
        table: ParsedTableMeta,
        columnName: String,
        targetValue: String,
        maxRows: Int = 100
    ): List<SqliteRow>? {
        ensureInitialized()
        val hdr = header!!
        if (table.isWithoutRowId) {
            if (isLeadingPrimaryKey(table, columnName)) {
                return findRowsByLeadingKeyInWithoutRowIdTable(table, columnName, targetValue, maxRows)
            }
            val secondaryIndex = findIndexForLeadingColumn(table, columnName) ?: return null
            return findRowsInWithoutRowIdSecondaryIndex(table, secondaryIndex, columnName, targetValue, hdr, maxRows)
        }

        // Path 1: INTEGER PRIMARY KEY alias -> O(log N) directly on table B-tree
        if (isIntegerPrimaryKey(table, columnName)) {
            val asLong = targetValue.trim().toLongOrNull() ?: return emptyList()
            val row = getRowByRowId(table, asLong)
            return listOfNotNull(row)
        }

        // Path 2: Leading-column index B-tree -> O(log N) index lookup + O(log N) row fetch
        val index = findIndexForLeadingColumn(table, columnName) ?: return null
        val candidateKeys = buildList<Any> {
            targetValue.trim().toLongOrNull()?.let { add(it) }
            add(targetValue.trim())
        }

        val rowIds = linkedSetOf<Long>()
        for (key in candidateKeys) {
            if (rowIds.size >= maxRows) break
            findRowIdsInIndex(index, hdr, key, maxRows - rowIds.size, rowIds)
            if (rowIds.isNotEmpty()) break
        }

        val rows = ArrayList<SqliteRow>(rowIds.size)
        for (rid in rowIds) {
            val row = getRowByRowId(table, rid)
            if (row != null) {
                // Double-check exact string match against table column (guards numeric/text ambiguity)
                val actual = row.values[columnName]?.trim()
                if (actual != null && actual.equals(targetValue.trim(), ignoreCase = index.isNoCase)) {
                    rows.add(row)
                } else if (actual != null && actual.toLongOrNull() != null &&
                    actual.toLongOrNull() == targetValue.trim().toLongOrNull()
                ) {
                    rows.add(row)
                }
            }
        }
        return rows
    }

    /**
     * O(log N) lookup of all rows in a WITHOUT ROWID table whose leading primary key column
     * equals [targetValue]. Handles duplicate leading keys across interior and leaf subtrees.
     */
    suspend fun findRowsByLeadingKeyInWithoutRowIdTable(
        table: ParsedTableMeta,
        columnName: String,
        targetValue: String,
        maxRows: Int = 100
    ): List<SqliteRow> {
        ensureInitialized()
        if (!table.isWithoutRowId || maxRows <= 0) return emptyList()
        if (!isLeadingPrimaryKey(table, columnName)) return emptyList()
        val hdr = header!!
        val storageColumns = withoutRowIdStorageColumns(table)
        val trimmed = targetValue.trim()
        val candidateKeys = buildList<Any> {
            trimmed.toLongOrNull()?.let { add(it) }
            add(trimmed)
        }

        val results = ArrayList<SqliteRow>()
        for (targetKey in candidateKeys) {
            if (results.size >= maxRows) break
            findMatchingWithoutRowIdRecords(
                rootPage = table.rootPage,
                hdr = hdr,
                targetKey = targetKey,
                maxRows = maxRows - results.size
            ) { record ->
                results.add(mapWithoutRowIdRecord(storageColumns, results.size.toLong() + 1L, record))
            }
            if (results.isNotEmpty()) break
        }
        return results
    }

    /**
     * O(log N) lookup by composite secondary index prefix (e.g., `(book_id, no_inbook)`).
     * Returns `null` if no covering leading-column index exists.
     */
    suspend fun findRowsByCompositeIndex(
        table: ParsedTableMeta,
        columnNames: List<String>,
        targetValues: List<String>,
        maxRows: Int = 25
    ): List<SqliteRow>? {
        if (columnNames.isEmpty() || columnNames.size != targetValues.size || maxRows <= 0) return null
        ensureInitialized()
        if (table.isWithoutRowId) return null
        val hdr = header!!
        val index = findIndexForColumnsPrefix(table, columnNames) ?: return null

        val keyCombinations = buildTupleCombinations(targetValues)
        val rowIds = linkedSetOf<Long>()
        for (tuple in keyCombinations) {
            if (rowIds.size >= maxRows) break
            findRowIdsByTuplePrefixInIndex(index, hdr, tuple, maxRows - rowIds.size, rowIds)
        }

        val rows = ArrayList<SqliteRow>(rowIds.size)
        for (rid in rowIds) {
            val row = getRowByRowId(table, rid) ?: continue
            val allMatch = columnNames.indices.all { i ->
                val actual = row.values[columnNames[i]]?.trim()
                val target = targetValues[i].trim()
                actual != null && (
                    actual.equals(target, ignoreCase = index.isNoCase) ||
                        (actual.toLongOrNull() != null && actual.toLongOrNull() == target.toLongOrNull())
                    )
            }
            if (allMatch) rows.add(row)
        }
        return rows
    }

    /**
     * O(log N) text prefix lookup on an indexed column (such as `rawis.name` in `hadith-app.db`).
     * Returns `null` if no index leads with [columnName].
     */
    suspend fun findRowsByIndexedPrefix(
        table: ParsedTableMeta,
        columnName: String,
        prefix: String,
        maxRows: Int = 25
    ): List<SqliteRow>? {
        val cleanPrefix = prefix.trim()
        if (cleanPrefix.isEmpty() || maxRows <= 0) return emptyList()
        ensureInitialized()
        if (table.isWithoutRowId) return null
        val hdr = header!!
        val index = findIndexForLeadingColumn(table, columnName) ?: return null

        val rowIds = linkedSetOf<Long>()
        findRowIdsByTextPrefixInIndex(index, hdr, cleanPrefix, maxRows, rowIds)

        val rows = ArrayList<SqliteRow>(rowIds.size)
        for (rid in rowIds) {
            val row = getRowByRowId(table, rid) ?: continue
            val actual = row.values[columnName]?.trim().orEmpty()
            if (actual.startsWith(cleanPrefix, ignoreCase = index.isNoCase)) {
                rows.add(row)
            }
        }
        return rows
    }

    private fun buildTupleCombinations(values: List<String>): List<List<Any>> {
        val variantsPerPos = values.map { raw ->
            val trimmed = raw.trim()
            buildList<Any> {
                trimmed.toLongOrNull()?.let { add(it) }
                add(trimmed)
            }.distinct()
        }
        var acc: List<List<Any>> = listOf(emptyList())
        for (variants in variantsPerPos) {
            acc = acc.flatMap { prefix -> variants.map { v -> prefix + v } }
        }
        return acc
    }

    /**
     * O(log N) floor lookup in a WITHOUT ROWID table: returns the raw record whose leading
     * primary key tuple is the greatest tuple `<= keyValues` (or `null` if all entries are `>`).
     */
    suspend fun findFloorInWithoutRowIdTable(
        table: ParsedTableMeta,
        keyValues: List<Any>,
        noCaseText: Boolean = false
    ): List<Any?>? {
        ensureInitialized()
        if (!table.isWithoutRowId || keyValues.isEmpty()) return null
        val hdr = header!!
        return searchFloorWithoutRowId(table.rootPage, hdr, keyValues, noCaseText)
    }

    private suspend fun readPage(pageNumber: Int, hdr: SqliteHeader): ByteArray {
        synchronized(cacheLock) {
            pageCache[pageNumber]?.let { return it }
        }
        val start = (pageNumber - 1).toLong() * hdr.pageSize.toLong()
        val end = start + hdr.pageSize.toLong() - 1L
        val data = source.readRange(start, end)
        synchronized(cacheLock) {
            pageCache[pageNumber] = data
        }
        return data
    }

    private suspend fun findRowInTableBTree(
        pageNumber: Int,
        hdr: SqliteHeader,
        targetRowId: Long
    ): List<Any?>? {
        val page = readPage(pageNumber, hdr)
        val headerOffset = if (pageNumber == 1) 100 else 0
        if (headerOffset + 8 > page.size) return null

        val pageType = page[headerOffset].toInt() and 0xFF
        val cellCount = SqliteFormatParser.readUInt16BE(page, headerOffset + 3)

        return when (pageType) {
            0x05 -> { // Interior table B-tree page
                if (headerOffset + 12 > page.size) return null
                val rightMost = SqliteFormatParser.readUInt32BE(page, headerOffset + 8).toInt()
                val ptrStart = headerOffset + 12

                var low = 0
                var high = cellCount - 1
                var childPage = rightMost

                while (low <= high) {
                    val mid = (low + high) ushr 1
                    val cellOffset = SqliteFormatParser.readUInt16BE(page, ptrStart + mid * 2)
                    val leftChild = SqliteFormatParser.readUInt32BE(page, cellOffset).toInt()
                    val (key, _) = SqliteFormatParser.readVarint(page, cellOffset + 4)
                    if (targetRowId <= key) {
                        childPage = leftChild
                        high = mid - 1
                    } else {
                        low = mid + 1
                    }
                }
                if (childPage <= 0) null else findRowInTableBTree(childPage, hdr, targetRowId)
            }
            0x0D -> { // Leaf table B-tree page
                val ptrStart = headerOffset + 8
                var low = 0
                var high = cellCount - 1
                while (low <= high) {
                    val mid = (low + high) ushr 1
                    val cellOffset = SqliteFormatParser.readUInt16BE(page, ptrStart + mid * 2)
                    val (payloadSize, rowIdStart) = SqliteFormatParser.readVarint(page, cellOffset)
                    val (rowId, payloadStart) = SqliteFormatParser.readVarint(page, rowIdStart)
                    when {
                        targetRowId < rowId -> high = mid - 1
                        targetRowId > rowId -> low = mid + 1
                        else -> {
                            val fullPayload = readPayloadWithOverflow(
                                page = page,
                                payloadStart = payloadStart,
                                payloadSize = payloadSize.toInt(),
                                hdr = hdr,
                                isTableLeaf = true
                            )
                            return SqliteFormatParser.decodeRecord(fullPayload, hdr.charset)
                        }
                    }
                }
                null
            }
            else -> null
        }
    }

    private data class TraversalOutcome(
        val stoppedByCallback: Boolean,
        val stoppedByPageBudget: Boolean,
        val leafPagesVisited: Int
    )

    private suspend fun traverseTableBTree(
        rootPage: Int,
        hdr: SqliteHeader,
        afterRowId: Long?,
        maxRows: Int,
        maxLeafPages: Int,
        onRow: (rowId: Long, rawValues: List<Any?>) -> Boolean
    ): TraversalOutcome {
        var rowsSeen = 0
        var leafPages = 0
        var stoppedByCallback = false
        var stoppedByBudget = false

        suspend fun visit(pageNumber: Int) {
            if (stoppedByCallback || stoppedByBudget || pageNumber <= 0) return
            val page = readPage(pageNumber, hdr)
            val headerOffset = if (pageNumber == 1) 100 else 0
            if (headerOffset + 8 > page.size) return

            val pageType = page[headerOffset].toInt() and 0xFF
            val cellCount = SqliteFormatParser.readUInt16BE(page, headerOffset + 3)

            when (pageType) {
                0x05 -> { // Interior table page
                    if (headerOffset + 12 > page.size) return
                    val rightMost = SqliteFormatParser.readUInt32BE(page, headerOffset + 8).toInt()
                    val ptrStart = headerOffset + 12
                    for (i in 0 until cellCount) {
                        val cellOffset = SqliteFormatParser.readUInt16BE(page, ptrStart + i * 2)
                        val leftChild = SqliteFormatParser.readUInt32BE(page, cellOffset).toInt()
                        val (key, _) = SqliteFormatParser.readVarint(page, cellOffset + 4)
                        if (afterRowId != null && key <= afterRowId) continue
                        visit(leftChild)
                        if (stoppedByCallback || stoppedByBudget) return
                    }
                    visit(rightMost)
                }
                0x0D -> { // Leaf table page
                    leafPages++
                    val ptrStart = headerOffset + 8
                    for (i in 0 until cellCount) {
                        val cellOffset = SqliteFormatParser.readUInt16BE(page, ptrStart + i * 2)
                        val (payloadSize, rowIdStart) = SqliteFormatParser.readVarint(page, cellOffset)
                        val (rowId, payloadStart) = SqliteFormatParser.readVarint(page, rowIdStart)
                        if (afterRowId != null && rowId <= afterRowId) continue

                        val fullPayload = readPayloadWithOverflow(
                            page = page,
                            payloadStart = payloadStart,
                            payloadSize = payloadSize.toInt(),
                            hdr = hdr,
                            isTableLeaf = true
                        )
                        val rawValues = SqliteFormatParser.decodeRecord(fullPayload, hdr.charset)
                        rowsSeen++
                        val keepGoing = onRow(rowId, rawValues)
                        if (!keepGoing || rowsSeen >= maxRows) {
                            stoppedByCallback = true
                            return
                        }
                    }
                    if (leafPages >= maxLeafPages) {
                        stoppedByBudget = true
                    }
                }
            }
        }

        visit(rootPage)
        return TraversalOutcome(stoppedByCallback, stoppedByBudget, leafPages)
    }

    private suspend fun findRowIdsInIndex(
        index: ParsedIndexMeta,
        hdr: SqliteHeader,
        targetKey: Any,
        remainingLimit: Int,
        outRowIds: MutableSet<Long>
    ) {
        if (remainingLimit <= 0) return
        val maxTotal = outRowIds.size + remainingLimit

        suspend fun search(pageNumber: Int) {
            if (pageNumber <= 0 || outRowIds.size >= maxTotal) return
            val page = readPage(pageNumber, hdr)
            val headerOffset = if (pageNumber == 1) 100 else 0
            if (headerOffset + 8 > page.size) return

            val pageType = page[headerOffset].toInt() and 0xFF
            val cellCount = SqliteFormatParser.readUInt16BE(page, headerOffset + 3)

            when (pageType) {
                0x02 -> { // Interior index B-tree page
                    if (headerOffset + 12 > page.size) return
                    val rightMost = SqliteFormatParser.readUInt32BE(page, headerOffset + 8).toInt()
                    val ptrStart = headerOffset + 12

                    // Find first cell whose leading key >= targetKey
                    var startIdx = cellCount
                    var lo = 0
                    var hi = cellCount - 1
                    while (lo <= hi) {
                        val mid = (lo + hi) ushr 1
                        val cellOffset = SqliteFormatParser.readUInt16BE(page, ptrStart + mid * 2)
                        val (payloadSize, payloadStart) = SqliteFormatParser.readVarint(page, cellOffset + 4)
                        val payload = readPayloadWithOverflow(page, payloadStart, payloadSize.toInt(), hdr, isTableLeaf = false)
                        val keyRecord = SqliteFormatParser.decodeRecord(payload, hdr.charset)
                        val cmp = SqliteFormatParser.compareSqliteValues(keyRecord.firstOrNull(), targetKey, index.isNoCase)
                        if (cmp >= 0) {
                            startIdx = mid
                            hi = mid - 1
                        } else {
                            lo = mid + 1
                        }
                    }

                    // Walk from startIdx while key <= targetKey (handles duplicate keys across subtrees!)
                    for (i in startIdx until cellCount) {
                        if (outRowIds.size >= maxTotal) return
                        val cellOffset = SqliteFormatParser.readUInt16BE(page, ptrStart + i * 2)
                        val leftChild = SqliteFormatParser.readUInt32BE(page, cellOffset).toInt()
                        val (payloadSize, payloadStart) = SqliteFormatParser.readVarint(page, cellOffset + 4)
                        val payload = readPayloadWithOverflow(page, payloadStart, payloadSize.toInt(), hdr, isTableLeaf = false)
                        val keyRecord = SqliteFormatParser.decodeRecord(payload, hdr.charset)
                        val cmp = SqliteFormatParser.compareSqliteValues(keyRecord.firstOrNull(), targetKey, index.isNoCase)

                        search(leftChild)
                        if (cmp == 0) {
                            val rowId = keyRecord.lastOrNull() as? Long
                            if (rowId != null && outRowIds.size < maxTotal) outRowIds.add(rowId)
                        } else if (cmp > 0) {
                            return // No further matching keys in right siblings
                        }
                    }
                    if (outRowIds.size < maxTotal) {
                        search(rightMost)
                    }
                }
                0x0A -> { // Leaf index B-tree page
                    val ptrStart = headerOffset + 8
                    // Binary search for lower bound
                    var startIdx = cellCount
                    var lo = 0
                    var hi = cellCount - 1
                    while (lo <= hi) {
                        val mid = (lo + hi) ushr 1
                        val cellOffset = SqliteFormatParser.readUInt16BE(page, ptrStart + mid * 2)
                        val (payloadSize, payloadStart) = SqliteFormatParser.readVarint(page, cellOffset)
                        val payload = readPayloadWithOverflow(page, payloadStart, payloadSize.toInt(), hdr, isTableLeaf = false)
                        val keyRecord = SqliteFormatParser.decodeRecord(payload, hdr.charset)
                        val cmp = SqliteFormatParser.compareSqliteValues(keyRecord.firstOrNull(), targetKey, index.isNoCase)
                        if (cmp >= 0) {
                            startIdx = mid
                            hi = mid - 1
                        } else {
                            lo = mid + 1
                        }
                    }

                    for (i in startIdx until cellCount) {
                        if (outRowIds.size >= maxTotal) return
                        val cellOffset = SqliteFormatParser.readUInt16BE(page, ptrStart + i * 2)
                        val (payloadSize, payloadStart) = SqliteFormatParser.readVarint(page, cellOffset)
                        val payload = readPayloadWithOverflow(page, payloadStart, payloadSize.toInt(), hdr, isTableLeaf = false)
                        val keyRecord = SqliteFormatParser.decodeRecord(payload, hdr.charset)
                        val cmp = SqliteFormatParser.compareSqliteValues(keyRecord.firstOrNull(), targetKey, index.isNoCase)
                        if (cmp != 0) break
                        val rowId = keyRecord.lastOrNull() as? Long
                        if (rowId != null) outRowIds.add(rowId)
                    }
                }
            }
        }

        search(index.rootPage)
    }

    private suspend fun findRowIdsByTuplePrefixInIndex(
        index: ParsedIndexMeta,
        hdr: SqliteHeader,
        targetTuple: List<Any>,
        remainingLimit: Int,
        outRowIds: MutableSet<Long>
    ) {
        if (remainingLimit <= 0 || targetTuple.isEmpty()) return
        val maxTotal = outRowIds.size + remainingLimit

        suspend fun search(pageNumber: Int) {
            if (pageNumber <= 0 || outRowIds.size >= maxTotal) return
            val page = readPage(pageNumber, hdr)
            val headerOffset = if (pageNumber == 1) 100 else 0
            if (headerOffset + 8 > page.size) return

            val pageType = page[headerOffset].toInt() and 0xFF
            val cellCount = SqliteFormatParser.readUInt16BE(page, headerOffset + 3)

            when (pageType) {
                0x02 -> {
                    if (headerOffset + 12 > page.size) return
                    val rightMost = SqliteFormatParser.readUInt32BE(page, headerOffset + 8).toInt()
                    val ptrStart = headerOffset + 12

                    var startIdx = cellCount
                    var lo = 0
                    var hi = cellCount - 1
                    while (lo <= hi) {
                        val mid = (lo + hi) ushr 1
                        val cellOffset = SqliteFormatParser.readUInt16BE(page, ptrStart + mid * 2)
                        val (payloadSize, payloadStart) = SqliteFormatParser.readVarint(page, cellOffset + 4)
                        val payload = readPayloadWithOverflow(page, payloadStart, payloadSize.toInt(), hdr, isTableLeaf = false)
                        val keyRecord = SqliteFormatParser.decodeRecord(payload, hdr.charset)
                        val cmp = compareTuple(keyRecord, targetTuple, index.isNoCase)
                        if (cmp >= 0) {
                            startIdx = mid
                            hi = mid - 1
                        } else {
                            lo = mid + 1
                        }
                    }

                    for (i in startIdx until cellCount) {
                        if (outRowIds.size >= maxTotal) return
                        val cellOffset = SqliteFormatParser.readUInt16BE(page, ptrStart + i * 2)
                        val leftChild = SqliteFormatParser.readUInt32BE(page, cellOffset).toInt()
                        val (payloadSize, payloadStart) = SqliteFormatParser.readVarint(page, cellOffset + 4)
                        val payload = readPayloadWithOverflow(page, payloadStart, payloadSize.toInt(), hdr, isTableLeaf = false)
                        val keyRecord = SqliteFormatParser.decodeRecord(payload, hdr.charset)
                        val cmp = compareTuple(keyRecord, targetTuple, index.isNoCase)

                        search(leftChild)
                        if (cmp == 0) {
                            val rowId = keyRecord.lastOrNull() as? Long
                            if (rowId != null && outRowIds.size < maxTotal) outRowIds.add(rowId)
                        } else if (cmp > 0) {
                            return
                        }
                    }
                    if (outRowIds.size < maxTotal) search(rightMost)
                }
                0x0A -> {
                    val ptrStart = headerOffset + 8
                    var startIdx = cellCount
                    var lo = 0
                    var hi = cellCount - 1
                    while (lo <= hi) {
                        val mid = (lo + hi) ushr 1
                        val cellOffset = SqliteFormatParser.readUInt16BE(page, ptrStart + mid * 2)
                        val (payloadSize, payloadStart) = SqliteFormatParser.readVarint(page, cellOffset)
                        val payload = readPayloadWithOverflow(page, payloadStart, payloadSize.toInt(), hdr, isTableLeaf = false)
                        val keyRecord = SqliteFormatParser.decodeRecord(payload, hdr.charset)
                        val cmp = compareTuple(keyRecord, targetTuple, index.isNoCase)
                        if (cmp >= 0) {
                            startIdx = mid
                            hi = mid - 1
                        } else {
                            lo = mid + 1
                        }
                    }

                    for (i in startIdx until cellCount) {
                        if (outRowIds.size >= maxTotal) return
                        val cellOffset = SqliteFormatParser.readUInt16BE(page, ptrStart + i * 2)
                        val (payloadSize, payloadStart) = SqliteFormatParser.readVarint(page, cellOffset)
                        val payload = readPayloadWithOverflow(page, payloadStart, payloadSize.toInt(), hdr, isTableLeaf = false)
                        val keyRecord = SqliteFormatParser.decodeRecord(payload, hdr.charset)
                        val cmp = compareTuple(keyRecord, targetTuple, index.isNoCase)
                        if (cmp != 0) break
                        val rowId = keyRecord.lastOrNull() as? Long
                        if (rowId != null) outRowIds.add(rowId)
                    }
                }
            }
        }

        search(index.rootPage)
    }

    private suspend fun findRowIdsByTextPrefixInIndex(
        index: ParsedIndexMeta,
        hdr: SqliteHeader,
        prefix: String,
        remainingLimit: Int,
        outRowIds: MutableSet<Long>
    ) {
        if (remainingLimit <= 0 || prefix.isEmpty()) return
        val maxTotal = outRowIds.size + remainingLimit

        fun matchesPrefix(keyVal: Any?): Boolean {
            val s = keyVal as? String ?: return false
            return s.startsWith(prefix, ignoreCase = index.isNoCase)
        }

        suspend fun search(pageNumber: Int) {
            if (pageNumber <= 0 || outRowIds.size >= maxTotal) return
            val page = readPage(pageNumber, hdr)
            val headerOffset = if (pageNumber == 1) 100 else 0
            if (headerOffset + 8 > page.size) return

            val pageType = page[headerOffset].toInt() and 0xFF
            val cellCount = SqliteFormatParser.readUInt16BE(page, headerOffset + 3)

            when (pageType) {
                0x02 -> {
                    if (headerOffset + 12 > page.size) return
                    val rightMost = SqliteFormatParser.readUInt32BE(page, headerOffset + 8).toInt()
                    val ptrStart = headerOffset + 12

                    var startIdx = cellCount
                    var lo = 0
                    var hi = cellCount - 1
                    while (lo <= hi) {
                        val mid = (lo + hi) ushr 1
                        val cellOffset = SqliteFormatParser.readUInt16BE(page, ptrStart + mid * 2)
                        val (payloadSize, payloadStart) = SqliteFormatParser.readVarint(page, cellOffset + 4)
                        val payload = readPayloadWithOverflow(page, payloadStart, payloadSize.toInt(), hdr, isTableLeaf = false)
                        val keyRecord = SqliteFormatParser.decodeRecord(payload, hdr.charset)
                        val cmp = SqliteFormatParser.compareSqliteValues(keyRecord.firstOrNull(), prefix, index.isNoCase)
                        if (cmp >= 0) {
                            startIdx = mid
                            hi = mid - 1
                        } else {
                            lo = mid + 1
                        }
                    }

                    for (i in startIdx until cellCount) {
                        if (outRowIds.size >= maxTotal) return
                        val cellOffset = SqliteFormatParser.readUInt16BE(page, ptrStart + i * 2)
                        val leftChild = SqliteFormatParser.readUInt32BE(page, cellOffset).toInt()
                        val (payloadSize, payloadStart) = SqliteFormatParser.readVarint(page, cellOffset + 4)
                        val payload = readPayloadWithOverflow(page, payloadStart, payloadSize.toInt(), hdr, isTableLeaf = false)
                        val keyRecord = SqliteFormatParser.decodeRecord(payload, hdr.charset)
                        val keyVal = keyRecord.firstOrNull()
                        val isPref = matchesPrefix(keyVal)
                        val cmp = SqliteFormatParser.compareSqliteValues(keyVal, prefix, index.isNoCase)

                        search(leftChild)
                        if (isPref) {
                            val rowId = keyRecord.lastOrNull() as? Long
                            if (rowId != null && outRowIds.size < maxTotal) outRowIds.add(rowId)
                        } else if (cmp > 0) {
                            return
                        }
                    }
                    if (outRowIds.size < maxTotal) search(rightMost)
                }
                0x0A -> {
                    val ptrStart = headerOffset + 8
                    var startIdx = cellCount
                    var lo = 0
                    var hi = cellCount - 1
                    while (lo <= hi) {
                        val mid = (lo + hi) ushr 1
                        val cellOffset = SqliteFormatParser.readUInt16BE(page, ptrStart + mid * 2)
                        val (payloadSize, payloadStart) = SqliteFormatParser.readVarint(page, cellOffset)
                        val payload = readPayloadWithOverflow(page, payloadStart, payloadSize.toInt(), hdr, isTableLeaf = false)
                        val keyRecord = SqliteFormatParser.decodeRecord(payload, hdr.charset)
                        val cmp = SqliteFormatParser.compareSqliteValues(keyRecord.firstOrNull(), prefix, index.isNoCase)
                        if (cmp >= 0) {
                            startIdx = mid
                            hi = mid - 1
                        } else {
                            lo = mid + 1
                        }
                    }

                    for (i in startIdx until cellCount) {
                        if (outRowIds.size >= maxTotal) return
                        val cellOffset = SqliteFormatParser.readUInt16BE(page, ptrStart + i * 2)
                        val (payloadSize, payloadStart) = SqliteFormatParser.readVarint(page, cellOffset)
                        val payload = readPayloadWithOverflow(page, payloadStart, payloadSize.toInt(), hdr, isTableLeaf = false)
                        val keyRecord = SqliteFormatParser.decodeRecord(payload, hdr.charset)
                        val keyVal = keyRecord.firstOrNull()
                        if (!matchesPrefix(keyVal)) break
                        val rowId = keyRecord.lastOrNull() as? Long
                        if (rowId != null) outRowIds.add(rowId)
                    }
                }
            }
        }

        search(index.rootPage)
    }

    private suspend fun readPayloadWithOverflow(
        page: ByteArray,
        payloadStart: Int,
        payloadSize: Int,
        hdr: SqliteHeader,
        isTableLeaf: Boolean
    ): ByteArray {
        val u = hdr.usableSize
        val x = if (isTableLeaf) u - 35 else ((u - 12) * 64 / 255) - 23
        val m = ((u - 12) * 32 / 255) - 23

        val localLen = if (payloadSize <= x) {
            payloadSize
        } else {
            val k = m + ((payloadSize - m) % (u - 4))
            if (k <= x) k else m
        }

        val safeLocalLen = localLen.coerceIn(0, (page.size - payloadStart).coerceAtLeast(0))
        if (payloadSize <= x) {
            return page.copyOfRange(payloadStart, payloadStart + safeLocalLen)
        }

        val out = ByteArrayOutputStream(payloadSize)
        out.write(page, payloadStart, safeLocalLen)
        var remaining = payloadSize - safeLocalLen

        var overflowPagePtrOffset = payloadStart + safeLocalLen
        var nextOverflowPage = if (overflowPagePtrOffset + 4 <= page.size) {
            SqliteFormatParser.readUInt32BE(page, overflowPagePtrOffset).toInt()
        } else {
            0
        }

        val maxHops = (payloadSize / (u - 4).coerceAtLeast(1)) + 8
        var hops = 0
        while (remaining > 0 && nextOverflowPage > 0 && hops < maxHops) {
            val ovPage = readPage(nextOverflowPage, hdr)
            if (ovPage.size < 4) break
            val next = SqliteFormatParser.readUInt32BE(ovPage, 0).toInt()
            val take = remaining.coerceAtMost((u - 4).coerceAtMost(ovPage.size - 4))
            out.write(ovPage, 4, take)
            remaining -= take
            nextOverflowPage = next
            hops++
        }
        return out.toByteArray()
    }

    private fun mapRowValues(
        table: ParsedTableMeta,
        rowId: Long,
        rawValues: List<Any?>
    ): SqliteRow {
        val map = LinkedHashMap<String, String?>(table.columns.size)
        table.columns.forEachIndexed { idx, col ->
            val value = if (col.isIntegerPrimaryKey) {
                rowId.toString()
            } else {
                when (val raw = rawValues.getOrNull(idx)) {
                    null -> null
                    is String -> raw
                    is Long -> raw.toString()
                    is Double -> raw.toString()
                    is ByteArray -> null // skip binary embeddings/blobs in UI text maps
                    else -> raw.toString()
                }
            }
            map[col.name] = value
        }
        return SqliteRow(rowId = rowId, values = map)
    }

    private suspend fun findMatchingWithoutRowIdRecords(
        rootPage: Int,
        hdr: SqliteHeader,
        targetKey: Any,
        maxRows: Int,
        onMatch: (List<Any?>) -> Unit
    ) {
        var emitted = 0

        suspend fun search(pageNumber: Int) {
            if (pageNumber <= 0 || emitted >= maxRows) return
            val page = readPage(pageNumber, hdr)
            val headerOffset = if (pageNumber == 1) 100 else 0
            if (headerOffset + 8 > page.size) return

            val pageType = page[headerOffset].toInt() and 0xFF
            val cellCount = SqliteFormatParser.readUInt16BE(page, headerOffset + 3)

            when (pageType) {
                0x02 -> { // Interior index / WITHOUT ROWID page
                    if (headerOffset + 12 > page.size) return
                    val rightMost = SqliteFormatParser.readUInt32BE(page, headerOffset + 8).toInt()
                    val ptrStart = headerOffset + 12

                    var startIdx = cellCount
                    var lo = 0
                    var hi = cellCount - 1
                    while (lo <= hi) {
                        val mid = (lo + hi) ushr 1
                        val cellOffset = SqliteFormatParser.readUInt16BE(page, ptrStart + mid * 2)
                        val (payloadSize, payloadStart) = SqliteFormatParser.readVarint(page, cellOffset + 4)
                        val payload = readPayloadWithOverflow(page, payloadStart, payloadSize.toInt(), hdr, isTableLeaf = false)
                        val record = SqliteFormatParser.decodeRecord(payload, hdr.charset)
                        val cmp = SqliteFormatParser.compareSqliteValues(record.firstOrNull(), targetKey, false)
                        if (cmp >= 0) {
                            startIdx = mid
                            hi = mid - 1
                        } else {
                            lo = mid + 1
                        }
                    }

                    for (i in startIdx until cellCount) {
                        if (emitted >= maxRows) return
                        val cellOffset = SqliteFormatParser.readUInt16BE(page, ptrStart + i * 2)
                        val leftChild = SqliteFormatParser.readUInt32BE(page, cellOffset).toInt()
                        val (payloadSize, payloadStart) = SqliteFormatParser.readVarint(page, cellOffset + 4)
                        val payload = readPayloadWithOverflow(page, payloadStart, payloadSize.toInt(), hdr, isTableLeaf = false)
                        val record = SqliteFormatParser.decodeRecord(payload, hdr.charset)
                        val cmp = SqliteFormatParser.compareSqliteValues(record.firstOrNull(), targetKey, false)

                        search(leftChild)
                        if (emitted >= maxRows) return
                        if (cmp == 0) {
                            onMatch(record)
                            emitted++
                        } else if (cmp > 0) {
                            return
                        }
                    }
                    if (emitted < maxRows) {
                        search(rightMost)
                    }
                }
                0x0A -> { // Leaf index / WITHOUT ROWID page
                    val ptrStart = headerOffset + 8
                    var startIdx = cellCount
                    var lo = 0
                    var hi = cellCount - 1
                    while (lo <= hi) {
                        val mid = (lo + hi) ushr 1
                        val cellOffset = SqliteFormatParser.readUInt16BE(page, ptrStart + mid * 2)
                        val (payloadSize, payloadStart) = SqliteFormatParser.readVarint(page, cellOffset)
                        val payload = readPayloadWithOverflow(page, payloadStart, payloadSize.toInt(), hdr, isTableLeaf = false)
                        val record = SqliteFormatParser.decodeRecord(payload, hdr.charset)
                        val cmp = SqliteFormatParser.compareSqliteValues(record.firstOrNull(), targetKey, false)
                        if (cmp >= 0) {
                            startIdx = mid
                            hi = mid - 1
                        } else {
                            lo = mid + 1
                        }
                    }

                    for (i in startIdx until cellCount) {
                        if (emitted >= maxRows) return
                        val cellOffset = SqliteFormatParser.readUInt16BE(page, ptrStart + i * 2)
                        val (payloadSize, payloadStart) = SqliteFormatParser.readVarint(page, cellOffset)
                        val payload = readPayloadWithOverflow(page, payloadStart, payloadSize.toInt(), hdr, isTableLeaf = false)
                        val record = SqliteFormatParser.decodeRecord(payload, hdr.charset)
                        val cmp = SqliteFormatParser.compareSqliteValues(record.firstOrNull(), targetKey, false)
                        if (cmp != 0) break
                        onMatch(record)
                        emitted++
                    }
                }
            }
        }

        search(rootPage)
    }

    private suspend fun searchFloorWithoutRowId(
        pageNumber: Int,
        hdr: SqliteHeader,
        keyValues: List<Any>,
        noCaseText: Boolean
    ): List<Any?>? {
        if (pageNumber <= 0) return null
        val page = readPage(pageNumber, hdr)
        val headerOffset = if (pageNumber == 1) 100 else 0
        if (headerOffset + 8 > page.size) return null

        val pageType = page[headerOffset].toInt() and 0xFF
        val cellCount = SqliteFormatParser.readUInt16BE(page, headerOffset + 3)

        return when (pageType) {
            0x02 -> {
                if (headerOffset + 12 > page.size) return null
                val rightMost = SqliteFormatParser.readUInt32BE(page, headerOffset + 8).toInt()
                val ptrStart = headerOffset + 12

                var firstGreater = cellCount
                var floorRecord: List<Any?>? = null
                var lo = 0
                var hi = cellCount - 1
                while (lo <= hi) {
                    val mid = (lo + hi) ushr 1
                    val cellOffset = SqliteFormatParser.readUInt16BE(page, ptrStart + mid * 2)
                    val (payloadSize, payloadStart) = SqliteFormatParser.readVarint(page, cellOffset + 4)
                    val payload = readPayloadWithOverflow(page, payloadStart, payloadSize.toInt(), hdr, isTableLeaf = false)
                    val record = SqliteFormatParser.decodeRecord(payload, hdr.charset)
                    val cmp = compareTuple(record, keyValues, noCaseText)
                    when {
                        cmp == 0 -> return record
                        cmp < 0 -> {
                            floorRecord = record
                            lo = mid + 1
                        }
                        else -> {
                            firstGreater = mid
                            hi = mid - 1
                        }
                    }
                }

                val childPage = if (firstGreater < cellCount) {
                    val cellOffset = SqliteFormatParser.readUInt16BE(page, ptrStart + firstGreater * 2)
                    SqliteFormatParser.readUInt32BE(page, cellOffset).toInt()
                } else {
                    rightMost
                }
                searchFloorWithoutRowId(childPage, hdr, keyValues, noCaseText) ?: floorRecord
            }
            0x0A -> {
                val ptrStart = headerOffset + 8
                var floorRecord: List<Any?>? = null
                var lo = 0
                var hi = cellCount - 1
                while (lo <= hi) {
                    val mid = (lo + hi) ushr 1
                    val cellOffset = SqliteFormatParser.readUInt16BE(page, ptrStart + mid * 2)
                    val (payloadSize, payloadStart) = SqliteFormatParser.readVarint(page, cellOffset)
                    val payload = readPayloadWithOverflow(page, payloadStart, payloadSize.toInt(), hdr, isTableLeaf = false)
                    val record = SqliteFormatParser.decodeRecord(payload, hdr.charset)
                    val cmp = compareTuple(record, keyValues, noCaseText)
                    when {
                        cmp == 0 -> return record
                        cmp < 0 -> {
                            floorRecord = record
                            lo = mid + 1
                        }
                        else -> hi = mid - 1
                    }
                }
                floorRecord
            }
            else -> null
        }
    }

    private fun compareTuple(record: List<Any?>, target: List<Any>, noCaseText: Boolean): Int {
        for (i in target.indices) {
            val cmp = SqliteFormatParser.compareSqliteValues(record.getOrNull(i), target[i], noCaseText)
            if (cmp != 0) return cmp
        }
        return 0
    }

    private fun withoutRowIdStorageColumns(table: ParsedTableMeta): List<ParsedColumnDef> {
        if (table.primaryKeyColumns.isEmpty()) return table.columns
        val byLower = table.columns.associateBy { it.name.lowercase() }
        val ordered = mutableListOf<ParsedColumnDef>()
        val used = mutableSetOf<String>()
        for (pk in table.primaryKeyColumns) {
            val col = byLower[pk.lowercase()] ?: continue
            if (used.add(col.name.lowercase())) ordered.add(col)
        }
        for (col in table.columns) {
            if (used.add(col.name.lowercase())) ordered.add(col)
        }
        return ordered
    }

    private fun mapWithoutRowIdRecord(
        storageColumns: List<ParsedColumnDef>,
        syntheticRowId: Long,
        rawValues: List<Any?>
    ): SqliteRow {
        val map = LinkedHashMap<String, String?>(storageColumns.size)
        storageColumns.forEachIndexed { idx, col ->
            val value = when (val raw = rawValues.getOrNull(idx)) {
                null -> null
                is String -> raw
                is Long -> raw.toString()
                is Double -> raw.toString()
                is ByteArray -> null
                else -> raw.toString()
            }
            map[col.name] = value
        }
        return SqliteRow(rowId = syntheticRowId, values = map)
    }

    /**
     * Walks a secondary index on a WITHOUT ROWID table. Per SQLite File Format §2.4,
     * each index record stores `(indexed_columns..., primary_key_columns_not_already_in_index...)`.
     */
    private suspend fun findRowsInWithoutRowIdSecondaryIndex(
        table: ParsedTableMeta,
        index: ParsedIndexMeta,
        targetColumnName: String,
        targetValue: String,
        hdr: SqliteHeader,
        maxRows: Int
    ): List<SqliteRow> {
        if (maxRows <= 0) return emptyList()
        val trimmed = targetValue.trim()
        val candidateKeys = buildList<Any> {
            trimmed.toLongOrNull()?.let { add(it) }
            add(trimmed)
        }

        // Exact column layout stored inside a secondary index on a WITHOUT ROWID table
        val idxColLower = index.columns.map { it.lowercase() }.toSet()
        val storedColNames = buildList {
            addAll(index.columns)
            for (pkCol in table.primaryKeyColumns) {
                if (pkCol.lowercase() !in idxColLower) add(pkCol)
            }
        }

        val matchingRecords = ArrayList<List<Any?>>()
        for (key in candidateKeys) {
            if (matchingRecords.size >= maxRows) break
            findMatchingWithoutRowIdRecords(
                rootPage = index.rootPage,
                hdr = hdr,
                targetKey = key,
                maxRows = maxRows - matchingRecords.size
            ) { record ->
                matchingRecords.add(record)
            }
            if (matchingRecords.isNotEmpty()) break
        }

        val rows = ArrayList<SqliteRow>(matchingRecords.size)
        matchingRecords.forEachIndexed { idx, record ->
            val map = LinkedHashMap<String, String?>(storedColNames.size)
            storedColNames.forEachIndexed { colIdx, colName ->
                val value = when (val raw = record.getOrNull(colIdx)) {
                    null -> null
                    is String -> raw
                    is Long -> raw.toString()
                    is Double -> raw.toString()
                    is ByteArray -> null
                    else -> raw.toString()
                }
                map[colName] = value
            }
            val actual = map[targetColumnName]?.trim()
            val matches = actual != null && (
                actual.equals(trimmed, ignoreCase = index.isNoCase) ||
                    (actual.toLongOrNull() != null && actual.toLongOrNull() == trimmed.toLongOrNull())
                )
            if (matches) {
                rows.add(SqliteRow(rowId = (idx + 1).toLong(), values = map))
            }
        }
        return rows
    }
}
