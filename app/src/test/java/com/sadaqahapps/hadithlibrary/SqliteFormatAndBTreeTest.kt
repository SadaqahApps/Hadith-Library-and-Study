package com.sadaqahapps.hadithlibrary

import com.sadaqahapps.hadithlibrary.data.kg.remote.FileByteRangeSource
import com.sadaqahapps.hadithlibrary.data.kg.remote.RemoteSqliteBTreeReader
import com.sadaqahapps.hadithlibrary.data.kg.remote.SqliteFormatParser
import com.sadaqahapps.hadithlibrary.data.kg.remote.SqliteSchemaEntry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class SqliteFormatAndBTreeTest {

    @Test
    fun parseHeader_validatesMagicAndPageSize() {
        val header = ByteArray(100)
        val magic = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)
        System.arraycopy(magic, 0, header, 0, magic.size)
        // Page size 4096 (0x1000) big-endian at offset 16
        header[16] = 0x10
        header[17] = 0x00
        // Reserved space = 0 at offset 20
        header[20] = 0x00
        // UTF-8 encoding = 1 at offset 56..59
        header[59] = 0x01

        val parsed = SqliteFormatParser.parseHeader(header)
        assertEquals(4096, parsed.pageSize)
        assertEquals(4096, parsed.usableSize)
        assertEquals(1, parsed.textEncoding)
        assertEquals(Charsets.UTF_8, parsed.charset)
    }

    @Test
    fun parseHeader_interpretsOneAs65536() {
        val header = ByteArray(100)
        System.arraycopy("SQLite format 3\u0000".toByteArray(Charsets.US_ASCII), 0, header, 0, 16)
        header[16] = 0x00
        header[17] = 0x01
        val parsed = SqliteFormatParser.parseHeader(header)
        assertEquals(65536, parsed.pageSize)
    }

    @Test
    fun readVarint_decodesSingleMultiAndNineByteVarints() {
        // Single byte: 42
        val (v1, n1) = SqliteFormatParser.readVarint(byteArrayOf(42), 0)
        assertEquals(42L, v1)
        assertEquals(1, n1)

        // Two bytes: 0x81 0x00 -> (1 << 7) | 0 = 128
        val (v2, n2) = SqliteFormatParser.readVarint(byteArrayOf(0x81.toByte(), 0x00), 0)
        assertEquals(128L, v2)
        assertEquals(2, n2)

        // 9-byte varint: all 8 bits of 9th byte used -> -1L (all 1s)
        val allOnes = ByteArray(9) { 0xFF.toByte() }
        val (v3, n3) = SqliteFormatParser.readVarint(allOnes, 0)
        assertEquals(-1L, v3)
        assertEquals(9, n3)
    }

    @Test
    fun decodeRecord_readsArabicNullIntAndConstants() {
        val arabic = "إنما الأعمال بالنيات".toByteArray(Charsets.UTF_8)
        val serialText = (arabic.size * 2 + 13).toLong()
        val payload = encodeRecord(
            listOf(
                0L to ByteArray(0), // NULL
                8L to ByteArray(0), // const 0
                9L to ByteArray(0), // const 1
                1L to byteArrayOf(7), // int8 = 7
                serialText to arabic // UTF-8 Arabic text
            )
        )
        val decoded = SqliteFormatParser.decodeRecord(payload, Charsets.UTF_8)
        assertEquals(5, decoded.size)
        assertNull(decoded[0])
        assertEquals(0L, decoded[1])
        assertEquals(1L, decoded[2])
        assertEquals(7L, decoded[3])
        assertEquals("إنما الأعمال بالنيات", decoded[4])
    }

    @Test
    fun parseCreateTable_handlesConstraintsAndIntegerPrimaryKey() {
        val entry = SqliteSchemaEntry(
            type = "table",
            name = "rawis",
            tableName = "rawis",
            rootPage = 2,
            sql = """
                CREATE TABLE "rawis" (
                    -- primary key alias
                    "id" INTEGER PRIMARY KEY AUTOINCREMENT,
                    "full_name" TEXT NOT NULL,
                    "tabaqa" INT,
                    CHECK (tabaqa >= 0),
                    UNIQUE ("full_name")
                )
            """.trimIndent()
        )
        val meta = SqliteFormatParser.parseCreateTable(entry)
        assertEquals(0, meta.integerPrimaryKeyIndex)
        assertEquals(listOf("id", "full_name", "tabaqa"), meta.columns.map { it.name })
        assertTrue(meta.columns[0].isIntegerPrimaryKey)
    }

    @Test
    fun parseCreateIndex_handlesQuotedAndNoCaseColumns() {
        val entry = SqliteSchemaEntry(
            type = "index",
            name = "idx_aqwal_rawi",
            tableName = "aqwal",
            rootPage = 5,
            sql = """CREATE INDEX "idx_aqwal_rawi" ON "aqwal" ("rawi_id", "critic_id")"""
        )
        val idx = SqliteFormatParser.parseCreateIndex(entry)
        assertNotNull(idx)
        assertEquals(listOf("rawi_id", "critic_id"), idx!!.columns)
        assertEquals("aqwal", idx.tableName)
        assertEquals(5, idx.rootPage)
    }

    @Test
    fun remoteBTreeReader_readsTableAndIndexStrictlyViaByteRanges() = runBlocking {
        // Construct a real 3-page (4096-byte page size) SQLite3 database in a temp file:
        // Page 1: sqlite_master containing table `items(id INTEGER PRIMARY KEY, name TEXT)` (root 2)
        //         and index `idx_items_name ON items(name)` (root 3)
        // Page 2: leaf table B-tree with 2 Arabic rows (rowid 1, 2)
        // Page 3: leaf index B-tree indexing rowid 1 and 2 by `name`
        val pageSize = 4096
        val dbBytes = ByteArray(pageSize * 3)

        // DB header
        System.arraycopy("SQLite format 3\u0000".toByteArray(Charsets.US_ASCII), 0, dbBytes, 0, 16)
        writeU16BE(dbBytes, 16, pageSize)
        dbBytes[20] = 0 // reserved
        dbBytes[59] = 1 // UTF-8

        val tableSql = "CREATE TABLE items (id INTEGER PRIMARY KEY, name TEXT)"
        val indexSql = "CREATE INDEX idx_items_name ON items (name)"

        // Page 1 leaf table cells for sqlite_master
        val masterRow1 = encodeRecord(
            listOf(
                textField("table"),
                textField("items"),
                textField("items"),
                int8Field(2),
                textField(tableSql)
            )
        )
        val masterRow2 = encodeRecord(
            listOf(
                textField("index"),
                textField("idx_items_name"),
                textField("items"),
                int8Field(3),
                textField(indexSql)
            )
        )
        writeLeafTablePage(dbBytes, pageOffset = 0, headerOffset = 100, pageSize = pageSize, rows = listOf(1L to masterRow1, 2L to masterRow2))

        // Page 2 leaf table cells for `items` (INTEGER PRIMARY KEY column stored as NULL in payload)
        val itemRow1 = encodeRecord(listOf(0L to ByteArray(0), textField("أبو هريرة")))
        val itemRow2 = encodeRecord(listOf(0L to ByteArray(0), textField("مالك بن أنس")))
        writeLeafTablePage(dbBytes, pageOffset = pageSize, headerOffset = 0, pageSize = pageSize, rows = listOf(1L to itemRow1, 2L to itemRow2))

        // Page 3 leaf index cells for `idx_items_name` (sorted UTF-8 order: "أبو هريرة" < "مالك بن أنس")
        val idxRec1 = encodeRecord(listOf(textField("أبو هريرة"), int8Field(1)))
        val idxRec2 = encodeRecord(listOf(textField("مالك بن أنس"), int8Field(2)))
        writeLeafIndexPage(dbBytes, pageOffset = pageSize * 2, pageSize = pageSize, records = listOf(idxRec1, idxRec2))

        val temp = File.createTempFile("test_btree_", ".db")
        try {
            temp.writeBytes(dbBytes)
            val rangeSource = FileByteRangeSource(temp)
            val reader = RemoteSqliteBTreeReader(rangeSource)

            val table = reader.also { it.ensureInitialized() }.findTable("items")
            assertNotNull(table)

            // 1. Scan page
            val scanned = reader.scanTablePage(table!!, limit = 10)
            assertEquals(2, scanned.rows.size)
            assertEquals("1", scanned.rows[0].values["id"])
            assertEquals("أبو هريرة", scanned.rows[0].values["name"])
            assertEquals("2", scanned.rows[1].values["id"])
            assertEquals("مالك بن أنس", scanned.rows[1].values["name"])

            // 2. Indexed lookup by Arabic name (uses leaf index B-tree on Page 3!)
            val indexedHit = reader.findRowsByIndexedColumn(table, "name", "مالك بن أنس")
            assertNotNull(indexedHit)
            assertEquals(1, indexedHit!!.size)
            assertEquals("2", indexedHit[0].values["id"])

            // 3. INTEGER PRIMARY KEY direct lookup
            val pkHit = reader.findRowsByIndexedColumn(table, "id", "1")
            assertEquals(1, pkHit!!.size)
            assertEquals("أبو هريرة", pkHit[0].values["name"])

            assertTrue("Should have read bytes via ByteRangeSource", rangeSource.bytesFetched > 0L)
        } finally {
            temp.delete()
        }
    }

    private fun textField(value: String): Pair<Long, ByteArray> {
        val bytes = value.toByteArray(Charsets.UTF_8)
        return (bytes.size * 2 + 13).toLong() to bytes
    }

    private fun int8Field(value: Int): Pair<Long, ByteArray> =
        1L to byteArrayOf(value.toByte())

    private fun encodeRecord(fields: List<Pair<Long, ByteArray>>): ByteArray {
        val serialsOut = ByteArrayOutputStream()
        val bodyOut = ByteArrayOutputStream()
        for ((serial, body) in fields) {
            writeVarint(serialsOut, serial)
            bodyOut.write(body)
        }
        val serialBytes = serialsOut.toByteArray()
        val totalHeaderSize = varintSize((serialBytes.size + 1).toLong()) + serialBytes.size
        val headerOut = ByteArrayOutputStream()
        writeVarint(headerOut, totalHeaderSize.toLong())
        headerOut.write(serialBytes)
        headerOut.write(bodyOut.toByteArray())
        return headerOut.toByteArray()
    }

    private fun writeLeafTablePage(
        dbBytes: ByteArray,
        pageOffset: Int,
        headerOffset: Int,
        pageSize: Int,
        rows: List<Pair<Long, ByteArray>>
    ) {
        val absHeader = pageOffset + headerOffset
        dbBytes[absHeader] = 0x0D // leaf table page
        writeU16BE(dbBytes, absHeader + 3, rows.size)
        var contentEnd = pageSize
        rows.forEachIndexed { idx, (rowId, payload) ->
            val cellOut = ByteArrayOutputStream()
            writeVarint(cellOut, payload.size.toLong())
            writeVarint(cellOut, rowId)
            cellOut.write(payload)
            val cellBytes = cellOut.toByteArray()
            contentEnd -= cellBytes.size
            System.arraycopy(cellBytes, 0, dbBytes, pageOffset + contentEnd, cellBytes.size)
            writeU16BE(dbBytes, absHeader + 8 + idx * 2, contentEnd)
        }
        writeU16BE(dbBytes, absHeader + 5, contentEnd)
    }

    private fun writeLeafIndexPage(
        dbBytes: ByteArray,
        pageOffset: Int,
        pageSize: Int,
        records: List<ByteArray>
    ) {
        dbBytes[pageOffset] = 0x0A // leaf index page
        writeU16BE(dbBytes, pageOffset + 3, records.size)
        var contentEnd = pageSize
        records.forEachIndexed { idx, payload ->
            val cellOut = ByteArrayOutputStream()
            writeVarint(cellOut, payload.size.toLong())
            cellOut.write(payload)
            val cellBytes = cellOut.toByteArray()
            contentEnd -= cellBytes.size
            System.arraycopy(cellBytes, 0, dbBytes, pageOffset + contentEnd, cellBytes.size)
            writeU16BE(dbBytes, pageOffset + 8 + idx * 2, contentEnd)
        }
        writeU16BE(dbBytes, pageOffset + 5, contentEnd)
    }

    private fun writeVarint(out: ByteArrayOutputStream, value: Long) {
        require(value >= 0) { "Test helper encodes non-negative varints only." }
        val buf = ByteArray(9)
        var v = value
        var len = 0
        do {
            buf[len++] = (v and 0x7F).toInt().toByte()
            v = v ushr 7
        } while (v != 0L)
        for (i in len - 1 downTo 0) {
            val b = buf[i].toInt() and 0x7F
            out.write(if (i == 0) b else (b or 0x80))
        }
    }

    private fun varintSize(value: Long): Int {
        var v = value
        var count = 1
        while (v >= 128L) {
            v = v ushr 7
            count++
        }
        return count
    }

    private fun writeU16BE(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = ((value ushr 8) and 0xFF).toByte()
        bytes[offset + 1] = (value and 0xFF).toByte()
    }
}
