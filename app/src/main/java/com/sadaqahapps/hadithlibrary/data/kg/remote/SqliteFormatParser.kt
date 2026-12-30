package com.sadaqahapps.hadithlibrary.data.kg.remote

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset

data class SqliteHeader(
    val pageSize: Int,
    val reservedSpace: Int,
    val usableSize: Int,
    val textEncoding: Int,
    val writeVersion: Int,
    val readVersion: Int
) {
    val charset: Charset
        get() = when (textEncoding) {
            2 -> Charsets.UTF_16LE
            3 -> Charsets.UTF_16BE
            else -> Charsets.UTF_8
        }
}

data class SqliteSchemaEntry(
    val type: String, // "table", "index", "view", "trigger"
    val name: String,
    val tableName: String,
    val rootPage: Int,
    val sql: String
)

data class ParsedColumnDef(
    val name: String,
    val isIntegerPrimaryKey: Boolean
)

data class ParsedTableMeta(
    val name: String,
    val rootPage: Int,
    val columns: List<ParsedColumnDef>,
    val integerPrimaryKeyIndex: Int, // -1 if none
    val isWithoutRowId: Boolean,
    val sql: String,
    val primaryKeyColumns: List<String> = emptyList()
)

data class ParsedIndexMeta(
    val name: String,
    val tableName: String,
    val rootPage: Int,
    val columns: List<String>,
    val isUnique: Boolean,
    val isNoCase: Boolean,
    val sql: String
)

/**
 * Pure-Kotlin helpers for SQLite3 binary headers, Huffman varints, record payloads,
 * value comparison, and DDL parsing of `sqlite_master` entries.
 */
object SqliteFormatParser {

    private const val SQLITE_MAGIC = "SQLite format 3\u0000"

    fun parseHeader(bytes: ByteArray): SqliteHeader {
        require(bytes.size >= 100) { "SQLite header must be at least 100 bytes (got ${bytes.size})." }
        val magic = String(bytes, 0, 16, Charsets.US_ASCII)
        require(magic == SQLITE_MAGIC) { "Remote file is not a valid SQLite3 database." }

        val rawPageSize = readUInt16BE(bytes, 16)
        val pageSize = if (rawPageSize == 1) 65536 else rawPageSize
        require(pageSize in 512..65536 && (pageSize and (pageSize - 1)) == 0) {
            "Invalid SQLite page size: $pageSize"
        }
        val writeVersion = bytes[18].toInt() and 0xFF
        val readVersion = bytes[19].toInt() and 0xFF
        val reserved = bytes[20].toInt() and 0xFF
        val usableSize = pageSize - reserved
        val encoding = readUInt32BE(bytes, 56).toInt().let { if (it in 1..3) it else 1 }

        return SqliteHeader(
            pageSize = pageSize,
            reservedSpace = reserved,
            usableSize = usableSize,
            textEncoding = encoding,
            writeVersion = writeVersion,
            readVersion = readVersion
        )
    }

    fun readUInt16BE(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 8) or
            (bytes[offset + 1].toInt() and 0xFF)

    fun readUInt32BE(bytes: ByteArray, offset: Int): Long =
        ((bytes[offset].toLong() and 0xFFL) shl 24) or
            ((bytes[offset + 1].toLong() and 0xFFL) shl 16) or
            ((bytes[offset + 2].toLong() and 0xFFL) shl 8) or
            (bytes[offset + 3].toLong() and 0xFFL)

    /**
     * Reads a SQLite Huffman big-endian varint (1..9 bytes). The 9th byte uses all 8 bits.
     * Returns Pair(value, nextOffset).
     */
    fun readVarint(bytes: ByteArray, startOffset: Int): Pair<Long, Int> {
        var result = 0L
        var offset = startOffset
        for (i in 0 until 8) {
            val b = bytes[offset++].toInt() and 0xFF
            result = (result shl 7) or (b and 0x7F).toLong()
            if ((b and 0x80) == 0) return result to offset
        }
        val last = bytes[offset++].toLong() and 0xFFL
        result = (result shl 8) or last
        return result to offset
    }

    /**
     * Decodes a complete SQLite record payload into typed Kotlin values:
     * `null`, `Long`, `Double`, `String`, or `ByteArray`.
     */
    fun decodeRecord(payload: ByteArray, charset: Charset): List<Any?> {
        if (payload.isEmpty()) return emptyList()
        val (headerSizeLong, serialStart) = readVarint(payload, 0)
        val headerSize = headerSizeLong.toInt().coerceAtMost(payload.size)
        val serialTypes = mutableListOf<Long>()
        var offset = serialStart
        while (offset < headerSize) {
            val (serial, next) = readVarint(payload, offset)
            serialTypes.add(serial)
            offset = next
        }

        val values = ArrayList<Any?>(serialTypes.size)
        var bodyOffset = headerSize
        for (serial in serialTypes) {
            if (bodyOffset > payload.size) {
                values.add(null)
                continue
            }
            val value: Any? = when {
                serial == 0L -> null
                serial == 1L -> {
                    val v = payload[bodyOffset].toLong() // sign-extended byte
                    bodyOffset += 1
                    v
                }
                serial == 2L -> {
                    val v = readSignedIntBE(payload, bodyOffset, 2)
                    bodyOffset += 2
                    v
                }
                serial == 3L -> {
                    val v = readSignedIntBE(payload, bodyOffset, 3)
                    bodyOffset += 3
                    v
                }
                serial == 4L -> {
                    val v = readSignedIntBE(payload, bodyOffset, 4)
                    bodyOffset += 4
                    v
                }
                serial == 5L -> {
                    val v = readSignedIntBE(payload, bodyOffset, 6)
                    bodyOffset += 6
                    v
                }
                serial == 6L -> {
                    val v = readSignedIntBE(payload, bodyOffset, 8)
                    bodyOffset += 8
                    v
                }
                serial == 7L -> {
                    val v = ByteBuffer.wrap(payload, bodyOffset, 8).order(ByteOrder.BIG_ENDIAN).double
                    bodyOffset += 8
                    v
                }
                serial == 8L -> 0L
                serial == 9L -> 1L
                serial >= 12L && serial % 2L == 0L -> {
                    val len = ((serial - 12L) / 2L).toInt()
                    val end = (bodyOffset + len).coerceAtMost(payload.size)
                    val blob = payload.copyOfRange(bodyOffset, end)
                    bodyOffset = end
                    blob
                }
                serial >= 13L && serial % 2L == 1L -> {
                    val len = ((serial - 13L) / 2L).toInt()
                    val end = (bodyOffset + len).coerceAtMost(payload.size)
                    val str = String(payload, bodyOffset, end - bodyOffset, charset)
                    bodyOffset = end
                    str
                }
                else -> null
            }
            values.add(value)
        }
        return values
    }

    private fun readSignedIntBE(bytes: ByteArray, offset: Int, length: Int): Long {
        if (offset + length > bytes.size) return 0L
        var result = bytes[offset].toLong() // keeps sign bit from MSB
        for (i in 1 until length) {
            result = (result shl 8) or (bytes[offset + i].toLong() and 0xFFL)
        }
        return result
    }

    /**
     * Compares two SQLite record values using SQLite's storage-class sort order:
     * NULL < NUMERIC (Long/Double) < TEXT < BLOB.
     */
    fun compareSqliteValues(a: Any?, b: Any?, noCaseText: Boolean = false): Int {
        val rankA = sqliteTypeRank(a)
        val rankB = sqliteTypeRank(b)
        if (rankA != rankB) return rankA.compareTo(rankB)

        return when (rankA) {
            0 -> 0 // both null
            1 -> {
                val da = if (a is Long) a.toDouble() else (a as Double)
                val db = if (b is Long) b.toDouble() else (b as Double)
                if (a is Long && b is Long) a.compareTo(b) else da.compareTo(db)
            }
            2 -> {
                val sa = a as String
                val sb = b as String
                if (noCaseText) compareAsciiNoCase(sa, sb) else compareUtf8Bytes(sa, sb)
            }
            3 -> compareBytes(a as ByteArray, b as ByteArray)
            else -> 0
        }
    }

    private fun sqliteTypeRank(v: Any?): Int = when (v) {
        null -> 0
        is Long, is Double -> 1
        is String -> 2
        is ByteArray -> 3
        else -> 2
    }

    private fun compareAsciiNoCase(a: String, b: String): Int {
        val minLen = minOf(a.length, b.length)
        for (i in 0 until minLen) {
            val ca = a[i].let { if (it in 'A'..'Z') it + 32 else it }
            val cb = b[i].let { if (it in 'A'..'Z') it + 32 else it }
            if (ca != cb) return ca.compareTo(cb)
        }
        return a.length.compareTo(b.length)
    }

    private fun compareUtf8Bytes(a: String, b: String): Int =
        compareBytes(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))

    private fun compareBytes(a: ByteArray, b: ByteArray): Int {
        val minLen = minOf(a.size, b.size)
        for (i in 0 until minLen) {
            val ua = a[i].toInt() and 0xFF
            val ub = b[i].toInt() and 0xFF
            if (ua != ub) return ua.compareTo(ub)
        }
        return a.size.compareTo(b.size)
    }

    fun parseCreateTable(entry: SqliteSchemaEntry): ParsedTableMeta {
        val cleanSql = stripSqlComments(entry.sql)
        val isWithoutRowId = Regex("""\bWITHOUT\s+ROWID\b""", RegexOption.IGNORE_CASE).containsMatchIn(cleanSql)
        val body = extractTopLevelParens(cleanSql) ?: return ParsedTableMeta(
            name = entry.name,
            rootPage = entry.rootPage,
            columns = emptyList(),
            integerPrimaryKeyIndex = -1,
            isWithoutRowId = isWithoutRowId,
            sql = entry.sql
        )

        val parts = splitTopLevelComma(body)
        val columns = mutableListOf<ParsedColumnDef>()
        var intPkIdx = -1
        var tableLevelPkColName: String? = null
        val tableLevelPkCols = mutableListOf<String>()
        var inlinePkColName: String? = null

        for (rawPart in parts) {
            val part = rawPart.trim()
            if (part.isEmpty()) continue
            val upper = part.uppercase()

            if (upper.startsWith("CONSTRAINT ") ||
                upper.startsWith("PRIMARY KEY") ||
                upper.startsWith("UNIQUE ") ||
                upper.startsWith("UNIQUE(") ||
                upper.startsWith("CHECK ") ||
                upper.startsWith("CHECK(") ||
                upper.startsWith("FOREIGN KEY")
            ) {
                // Capture table-level PRIMARY KEY(col1, col2, ...)
                if (upper.startsWith("PRIMARY KEY")) {
                    val pkBody = extractTopLevelParens(part)
                    if (pkBody != null) {
                        val pkCols = splitTopLevelComma(pkBody)
                        for (pkSeg in pkCols) {
                            val name = unquoteIdent(pkSeg.trim().split(Regex("""\s+""")).first())
                            if (name.isNotBlank()) tableLevelPkCols.add(name)
                        }
                        if (pkCols.size == 1 && !pkCols[0].contains("DESC", ignoreCase = true)) {
                            tableLevelPkColName = tableLevelPkCols.firstOrNull()
                        }
                    }
                }
                continue
            }

            val (colName, rest) = readFirstIdentAndRest(part)
            if (colName.isBlank()) continue
            val restUpper = rest.uppercase()
            if (Regex("""\bPRIMARY\s+KEY\b""").containsMatchIn(restUpper)) {
                inlinePkColName = colName
            }
            val isExactIntegerType = Regex("""^\s*INTEGER\b""").containsMatchIn(restUpper)
            val isInlineIntPk = !isWithoutRowId &&
                isExactIntegerType &&
                Regex("""\bPRIMARY\s+KEY\b""").containsMatchIn(restUpper) &&
                !Regex("""\bPRIMARY\s+KEY\s+DESC\b""").containsMatchIn(restUpper)

            if (isInlineIntPk) intPkIdx = columns.size
            columns.add(ParsedColumnDef(name = colName, isIntegerPrimaryKey = isInlineIntPk))
        }

        // Check table-level PRIMARY KEY(id) where id was declared exact INTEGER
        if (intPkIdx < 0 && !isWithoutRowId && tableLevelPkColName != null) {
            val idx = columns.indexOfFirst { it.name.equals(tableLevelPkColName, ignoreCase = true) }
            if (idx >= 0) {
                val origPart = parts.firstOrNull {
                    val (n, _) = readFirstIdentAndRest(it.trim())
                    n.equals(tableLevelPkColName, ignoreCase = true)
                }.orEmpty()
                val (_, r) = readFirstIdentAndRest(origPart.trim())
                if (Regex("""^\s*INTEGER\b""", RegexOption.IGNORE_CASE).containsMatchIn(r)) {
                    intPkIdx = idx
                    columns[idx] = columns[idx].copy(isIntegerPrimaryKey = true)
                }
            }
        }

        val resolvedPkCols = when {
            tableLevelPkCols.isNotEmpty() -> tableLevelPkCols
            inlinePkColName != null -> listOf(inlinePkColName)
            else -> emptyList()
        }

        return ParsedTableMeta(
            name = entry.name,
            rootPage = entry.rootPage,
            columns = columns,
            integerPrimaryKeyIndex = intPkIdx,
            isWithoutRowId = isWithoutRowId,
            sql = entry.sql,
            primaryKeyColumns = resolvedPkCols
        )
    }

    fun parseCreateIndex(entry: SqliteSchemaEntry): ParsedIndexMeta? {
        if (entry.sql.isBlank()) return null
        val cleanSql = stripSqlComments(entry.sql)
        val isUnique = Regex("""\bUNIQUE\s+INDEX\b""", RegexOption.IGNORE_CASE).containsMatchIn(cleanSql)
        val isNoCase = Regex("""\bCOLLATE\s+NOCASE\b""", RegexOption.IGNORE_CASE).containsMatchIn(cleanSql)
        val body = extractTopLevelParens(cleanSql) ?: return null
        val cols = splitTopLevelComma(body).mapNotNull { seg ->
            val trimmed = seg.trim()
            if (trimmed.isEmpty()) return@mapNotNull null
            // Skip expression indexes like lower(name)
            if (trimmed.contains('(')) return@mapNotNull null
            val (name, _) = readFirstIdentAndRest(trimmed)
            name.takeIf { it.isNotBlank() }
        }
        if (cols.isEmpty()) return null
        return ParsedIndexMeta(
            name = entry.name,
            tableName = entry.tableName,
            rootPage = entry.rootPage,
            columns = cols,
            isUnique = isUnique,
            isNoCase = isNoCase,
            sql = entry.sql
        )
    }

    private fun stripSqlComments(sql: String): String {
        val out = StringBuilder(sql.length)
        var i = 0
        var inSingle = false
        var inDouble = false
        while (i < sql.length) {
            val c = sql[i]
            val next = if (i + 1 < sql.length) sql[i + 1] else '\u0000'
            when {
                inSingle -> {
                    out.append(c)
                    if (c == '\'') inSingle = false
                }
                inDouble -> {
                    out.append(c)
                    if (c == '"') inDouble = false
                }
                c == '-' && next == '-' -> {
                    while (i < sql.length && sql[i] != '\n') i++
                    out.append(' ')
                    continue
                }
                c == '/' && next == '*' -> {
                    i += 2
                    while (i + 1 < sql.length && !(sql[i] == '*' && sql[i + 1] == '/')) i++
                    i += 2
                    out.append(' ')
                    continue
                }
                c == '\'' -> { inSingle = true; out.append(c) }
                c == '"' -> { inDouble = true; out.append(c) }
                else -> out.append(c)
            }
            i++
        }
        return out.toString()
    }

    private fun extractTopLevelParens(sql: String): String? {
        val start = sql.indexOf('(')
        if (start < 0) return null
        var depth = 0
        var inSingle = false
        var inDouble = false
        for (i in start until sql.length) {
            val c = sql[i]
            when {
                inSingle -> if (c == '\'') inSingle = false
                inDouble -> if (c == '"') inDouble = false
                c == '\'' -> inSingle = true
                c == '"' -> inDouble = true
                c == '(' -> depth++
                c == ')' -> {
                    depth--
                    if (depth == 0) return sql.substring(start + 1, i)
                }
            }
        }
        return null
    }

    private fun splitTopLevelComma(body: String): List<String> {
        val result = mutableListOf<String>()
        var depth = 0
        var inSingle = false
        var inDouble = false
        var inBacktick = false
        var inBracket = false
        var start = 0
        for (i in body.indices) {
            val c = body[i]
            when {
                inSingle -> if (c == '\'') inSingle = false
                inDouble -> if (c == '"') inDouble = false
                inBacktick -> if (c == '`') inBacktick = false
                inBracket -> if (c == ']') inBracket = false
                c == '\'' -> inSingle = true
                c == '"' -> inDouble = true
                c == '`' -> inBacktick = true
                c == '[' -> inBracket = true
                c == '(' -> depth++
                c == ')' -> if (depth > 0) depth--
                c == ',' && depth == 0 -> {
                    result.add(body.substring(start, i))
                    start = i + 1
                }
            }
        }
        if (start <= body.length) result.add(body.substring(start))
        return result
    }

    private fun readFirstIdentAndRest(part: String): Pair<String, String> {
        if (part.isEmpty()) return "" to ""
        return when (part[0]) {
            '"' -> {
                var end = 1
                while (end < part.length) {
                    if (part[end] == '"') {
                        if (end + 1 < part.length && part[end + 1] == '"') {
                            end += 2
                        } else {
                            break
                        }
                    } else {
                        end++
                    }
                }
                val ident = part.substring(1, end.coerceAtMost(part.length)).replace("\"\"", "\"")
                val rest = if (end + 1 < part.length) part.substring(end + 1) else ""
                ident to rest
            }
            '`' -> {
                val end = part.indexOf('`', 1).takeIf { it > 0 } ?: part.length
                val ident = part.substring(1, end)
                val rest = if (end + 1 < part.length) part.substring(end + 1) else ""
                ident to rest
            }
            '[' -> {
                val end = part.indexOf(']', 1).takeIf { it > 0 } ?: part.length
                val ident = part.substring(1, end)
                val rest = if (end + 1 < part.length) part.substring(end + 1) else ""
                ident to rest
            }
            else -> {
                var end = 0
                while (end < part.length && !part[end].isWhitespace() && part[end] != '(') end++
                part.substring(0, end) to part.substring(end)
            }
        }
    }

    private fun unquoteIdent(raw: String): String {
        val t = raw.trim()
        return when {
            t.length >= 2 && t.startsWith('"') && t.endsWith('"') -> t.substring(1, t.length - 1).replace("\"\"", "\"")
            t.length >= 2 && t.startsWith('`') && t.endsWith('`') -> t.substring(1, t.length - 1)
            t.length >= 2 && t.startsWith('[') && t.endsWith(']') -> t.substring(1, t.length - 1)
            else -> t
        }
    }
}
