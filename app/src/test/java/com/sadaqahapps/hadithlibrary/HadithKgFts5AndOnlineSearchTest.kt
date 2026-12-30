package com.sadaqahapps.hadithlibrary

import com.sadaqahapps.hadithlibrary.data.kg.remote.ByteRangeSource
import com.sadaqahapps.hadithlibrary.data.kg.remote.FileByteRangeSource
import com.sadaqahapps.hadithlibrary.data.kg.remote.HadithKgFts5OnlineSearch
import com.sadaqahapps.hadithlibrary.data.kg.remote.HadithKgOnlineClient
import com.sadaqahapps.hadithlibrary.data.kg.remote.RemoteSqliteBTreeReader
import com.sadaqahapps.hadithlibrary.data.kg.remote.SqliteFormatParser
import com.sadaqahapps.hadithlibrary.data.kg.remote.SqliteSchemaEntry
import com.sadaqahapps.hadithlibrary.data.local.model.OnlineSearchStatus
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HadithKgFts5AndOnlineSearchTest {

    @Test
    fun normalizeArabicForFts5_matchesHadithAppTokenizationRules() {
        val tokens = HadithKgFts5OnlineSearch.normalizeArabicForFts5(
            "إِنَّمَا الْأَعْمَالُ بِالنِّيَّاتِ، وَإِنَّمَا لِكُلِّ امْرِئٍ مَا نَوَى — الصَّلَاةُ وَالرُّؤْيَا"
        )
        assertEquals(
            listOf("انما", "الاعمال", "بالنيات", "وانما", "لكل", "امرئ", "ما", "نوي", "الصلاه", "والرؤيا"),
            tokens
        )
        // Keeps hamza forms ؤ, ئ, ء while normalizing أ إ آ ٱ, ى, ة
        val preservedHamza = HadithKgFts5OnlineSearch.normalizeArabicForFts5("امرئ بدئ الرؤيا آية إسلام ٱسم")
        assertEquals(listOf("امرئ", "بدئ", "الرؤيا", "ايه", "اسلام", "اسم"), preservedHamza)

        // Lowercases Latin and strips tatweel
        val mixed = HadithKgFts5OnlineSearch.normalizeArabicForFts5("Bukhari ـ صَـــلَاة!")
        assertEquals(listOf("bukhari", "صلاه"), mixed)
    }

    @Test
    fun parseStructureRecord_decodesLiveHadithAppHexAccurately() {
        val hex = "00000000050781e03e000104013d00020c0182150801815800020201877f0301877c00010d019f4f00010101fa4e"
        val bytes = hexToBytes(hex)
        val segments = HadithKgFts5OnlineSearch.parseStructureRecord(bytes)
        assertEquals(7, segments.size)
        assertEquals(
            listOf(
                HadithKgFts5OnlineSearch.Fts5Segment(4, 1, 61),
                HadithKgFts5OnlineSearch.Fts5Segment(12, 1, 277),
                HadithKgFts5OnlineSearch.Fts5Segment(8, 1, 216),
                HadithKgFts5OnlineSearch.Fts5Segment(2, 1, 1023),
                HadithKgFts5OnlineSearch.Fts5Segment(3, 1, 1020),
                HadithKgFts5OnlineSearch.Fts5Segment(13, 1, 4047),
                HadithKgFts5OnlineSearch.Fts5Segment(1, 1, 15694)
            ),
            segments
        )
    }

    @Test
    fun parseFts5LeafAndDoclist_decodesPrefixCompressedTermsAndDeltaRowIds() {
        val body = ByteArrayOutputStream()
        // Header: iRowidOff=0, szLeaf placeholder
        body.write(0); body.write(0); body.write(0); body.write(0)

        // Term 0 at offset 4: "0اب" with docids [1, 11, 25]
        val off0 = body.size()
        val t0 = byteArrayOf('0'.code.toByte()) + "اب".toByteArray(Charsets.UTF_8)
        writeVarint(body, t0.size.toLong())
        body.write(t0)
        // doc 1, szPoslist=2 (1 byte poslist)
        writeVarint(body, 1L); writeVarint(body, 2L); body.write(0x02)
        // delta +10 -> 11, szPoslist=0
        writeVarint(body, 10L); writeVarint(body, 0L)
        // delta +14 -> 25, szPoslist=4 (2 bytes poslist)
        writeVarint(body, 14L); writeVarint(body, 4L); body.write(0x03); body.write(0x04)

        // Term 1 (prefix-compressed keeping "0ا", appending "ت" -> "0ات") with docids [5, 100]
        val off1 = body.size()
        val t0PrefixLen = (byteArrayOf('0'.code.toByte()) + "ا".toByteArray(Charsets.UTF_8)).size
        val appendBytes = "ت".toByteArray(Charsets.UTF_8)
        writeVarint(body, t0PrefixLen.toLong())
        writeVarint(body, appendBytes.size.toLong())
        body.write(appendBytes)
        writeVarint(body, 5L); writeVarint(body, 0L)
        writeVarint(body, 95L); writeVarint(body, 0L)

        val szLeaf = body.size()
        // Append pgidx tail
        writeVarint(body, off0.toLong())
        writeVarint(body, (off1 - off0).toLong())

        val leafBytes = body.toByteArray()
        leafBytes[2] = ((szLeaf ushr 8) and 0xFF).toByte()
        leafBytes[3] = (szLeaf and 0xFF).toByte()

        val leaf = HadithKgFts5OnlineSearch.parseFts5Leaf(leafBytes)
        assertNotNull(leaf)
        assertEquals(listOf(off0, off1), leaf!!.termOffsets)

        val terms = HadithKgFts5OnlineSearch.decodeLeafTerms(leaf)
        assertEquals(2, terms.size)
        assertEquals("0اب", String(terms[0].termBytes, Charsets.UTF_8))
        assertEquals("0ات", String(terms[1].termBytes, Charsets.UTF_8))

        val r0 = linkedSetOf<Long>()
        HadithKgFts5OnlineSearch.decodeDoclistSegment(leaf.data, terms[0].doclistStartOffset, terms[1].termStartOffset, r0)
        assertEquals(listOf(1L, 11L, 25L), r0.toList())

        val r1 = linkedSetOf<Long>()
        HadithKgFts5OnlineSearch.decodeDoclistSegment(leaf.data, terms[1].doclistStartOffset, leaf.szLeaf, r1)
        assertEquals(listOf(5L, 100L), r1.toList())
    }

    @Test
    fun parseCreateTable_capturesWithoutRowIdPrimaryKeyColumns() {
        val entry = SqliteSchemaEntry(
            type = "table",
            name = "sanad_rawis",
            tableName = "sanad_rawis",
            rootPage = 16,
            sql = "CREATE TABLE sanad_rawis (sanad_id INTEGER, pos INTEGER, rawi_id INTEGER, PRIMARY KEY (sanad_id, pos)) WITHOUT ROWID"
        )
        val meta = SqliteFormatParser.parseCreateTable(entry)
        assertTrue(meta.isWithoutRowId)
        assertEquals(listOf("sanad_id", "pos"), meta.primaryKeyColumns)
    }

    @Test
    fun remoteBTreeReader_queriesWithoutRowIdTableAndFloorLookup() = runBlocking {
        val pageSize = 4096
        val dbBytes = ByteArray(pageSize * 3)
        System.arraycopy("SQLite format 3\u0000".toByteArray(Charsets.US_ASCII), 0, dbBytes, 0, 16)
        writeU16BE(dbBytes, 16, pageSize)
        dbBytes[59] = 1

        val sanadSql = "CREATE TABLE sanad_rawis (sanad_id INTEGER, pos INTEGER, rawi_id INTEGER, PRIMARY KEY (sanad_id, pos)) WITHOUT ROWID"
        val idxSql = "CREATE TABLE hadiths_fts_idx (segid, term, pgno, PRIMARY KEY (segid, term)) WITHOUT ROWID"

        val m1 = encodeRecord(listOf(textField("table"), textField("sanad_rawis"), textField("sanad_rawis"), int8Field(2), textField(sanadSql)))
        val m2 = encodeRecord(listOf(textField("table"), textField("hadiths_fts_idx"), textField("hadiths_fts_idx"), int8Field(3), textField(idxSql)))
        writeLeafTablePage(dbBytes, 0, 100, pageSize, listOf(1L to m1, 2L to m2))

        // Page 2: WITHOUT ROWID leaf for sanad_rawis
        val srRows = listOf(
            encodeRecord(listOf(int8Field(1), int8Field(0), int16Field(6817))),
            encodeRecord(listOf(int8Field(1), int8Field(1), int16Field(4698))),
            encodeRecord(listOf(int8Field(2), int8Field(0), int16Field(3443)))
        )
        writeLeafIndexPage(dbBytes, pageSize, pageSize, srRows)

        // Page 3: WITHOUT ROWID leaf for hadiths_fts_idx (segid, term BLOB, pgno)
        val idxRows = listOf(
            encodeRecord(listOf(int8Field(1), blobField(byteArrayOf('0'.code.toByte(), 0x61)), int16Field(20))),
            encodeRecord(listOf(int8Field(1), blobField(byteArrayOf('0'.code.toByte(), 0x64)), int16Field(44))),
            encodeRecord(listOf(int8Field(4), blobField(byteArrayOf('0'.code.toByte(), 0x62)), int16Field(12)))
        )
        writeLeafIndexPage(dbBytes, pageSize * 2, pageSize, idxRows)

        val temp = File.createTempFile("test_without_rowid_", ".db")
        try {
            temp.writeBytes(dbBytes)
            val reader = RemoteSqliteBTreeReader(FileByteRangeSource(temp))
            reader.ensureInitialized()

            val srTable = reader.findTable("sanad_rawis")!!
            assertTrue(reader.isLeadingPrimaryKey(srTable, "sanad_id"))
            val chain1 = reader.findRowsByIndexedColumn(srTable, "sanad_id", "1")
            assertNotNull(chain1)
            assertEquals(2, chain1!!.size)
            assertEquals(listOf("6817", "4698"), chain1.map { it.values["rawi_id"] })

            val ftsIdx = reader.findTable("hadiths_fts_idx")!!
            val floor = reader.findFloorInWithoutRowIdTable(
                ftsIdx,
                listOf(1L, byteArrayOf('0'.code.toByte(), 0x63))
            )
            assertNotNull(floor)
            assertEquals(1L, floor!![0])
            assertEquals(20L, floor[2]) // 0x61 is the greatest key <= 0x63

            val exact = reader.findFloorInWithoutRowIdTable(
                ftsIdx,
                listOf(1L, byteArrayOf('0'.code.toByte(), 0x64))
            )
            assertEquals(44L, exact!![2])
        } finally {
            temp.delete()
        }
    }

    @Test
    fun remoteBTreeReader_queriesSecondaryIndexOnWithoutRowIdTable() = runBlocking {
        val pageSize = 4096
        val dbBytes = ByteArray(pageSize * 3)
        System.arraycopy("SQLite format 3\u0000".toByteArray(Charsets.US_ASCII), 0, dbBytes, 0, 16)
        writeU16BE(dbBytes, 16, pageSize)
        dbBytes[59] = 1

        val tableSql = "CREATE TABLE sanad_rawis (sanad_id INTEGER, pos INTEGER, rawi_id INTEGER, PRIMARY KEY (sanad_id, pos)) WITHOUT ROWID"
        val indexSql = "CREATE INDEX idx_sanad_rawis_rawi ON sanad_rawis (rawi_id)"

        val m1 = encodeRecord(listOf(textField("table"), textField("sanad_rawis"), textField("sanad_rawis"), int8Field(2), textField(tableSql)))
        val m2 = encodeRecord(listOf(textField("index"), textField("idx_sanad_rawis_rawi"), textField("sanad_rawis"), int8Field(3), textField(indexSql)))
        writeLeafTablePage(dbBytes, 0, 100, pageSize, listOf(1L to m1, 2L to m2))

        // Page 2: WITHOUT ROWID table leaf (empty; covering secondary index answers lookup directly)
        writeLeafIndexPage(dbBytes, pageSize, pageSize, emptyList())

        // Page 3: Secondary index leaf storing (rawi_id, sanad_id, pos) per SQLite File Format §2.4
        val secIdxRows = listOf(
            encodeRecord(listOf(int16Field(3443), int16Field(12), int8Field(2))),
            encodeRecord(listOf(int16Field(4698), int16Field(1), int8Field(1))),
            encodeRecord(listOf(int16Field(4698), int16Field(99), int8Field(1))),
            encodeRecord(listOf(int16Field(4698), int16Field(321), int8Field(1))),
            encodeRecord(listOf(int16Field(6817), int16Field(1), int8Field(0)))
        )
        writeLeafIndexPage(dbBytes, pageSize * 2, pageSize, secIdxRows)

        val temp = File.createTempFile("test_without_rowid_sec_idx_", ".db")
        try {
            temp.writeBytes(dbBytes)
            val reader = RemoteSqliteBTreeReader(FileByteRangeSource(temp))
            reader.ensureInitialized()

            val srTable = reader.findTable("sanad_rawis")!!
            assertNotNull(reader.findIndexForLeadingColumn(srTable, "rawi_id"))

            val hits = reader.findRowsByIndexedColumn(srTable, "rawi_id", "4698", maxRows = 10)
            assertNotNull(hits)
            assertEquals(3, hits!!.size)
            assertEquals(listOf("1", "99", "321"), hits.map { it.values["sanad_id"] })
            assertEquals(listOf("1", "1", "1"), hits.map { it.values["pos"] })
            assertEquals(listOf("4698", "4698", "4698"), hits.map { it.values["rawi_id"] })

            val missing = reader.findRowsByIndexedColumn(srTable, "rawi_id", "9999", maxRows = 10)
            assertNotNull(missing)
            assertTrue(missing!!.isEmpty())
        } finally {
            temp.delete()
        }
    }

    @Test
    fun searchStatus_distinguishesUnsupportedAndConnectionFailedAndPagesUnavailable() = runBlocking {
        assertEquals(1L, HadithKgFts5OnlineSearch.parseHadithIdFromC0("h1"))
        assertEquals(500000L, HadithKgFts5OnlineSearch.parseHadithIdFromC0("h500000"))
        assertTrue(HadithKgFts5OnlineSearch.hasUnsupportedFtsSyntax("ني*"))
        assertFalse(HadithKgFts5OnlineSearch.hasUnsupportedFtsSyntax("بالنيات"))

        // 1. Unsupported syntax -> UNSUPPORTED_OPERATION (never NO_MATCH_COMPLETE)
        val dummyFts = HadithKgFts5OnlineSearch(byteRangeSource = FailingByteRangeSource())
        val unsupported = dummyFts.searchHadithIds("***")
        assertEquals(OnlineSearchStatus.UNSUPPORTED_OPERATION, unsupported.status)

        val emptyTokens = dummyFts.searchHadithIds("!!!")
        assertEquals(OnlineSearchStatus.UNSUPPORTED_OPERATION, emptyTokens.status)

        // 2. Network IOException -> CONNECTION_FAILED
        val failingClient = HadithKgOnlineClient(
            byteRangeSource = FailingByteRangeSource(),
            fts5Search = dummyFts
        )
        val failedPage = failingClient.searchHadithsOnline("بالنيات")
        assertEquals(OnlineSearchStatus.CONNECTION_FAILED, failedPage.searchStatus)
        assertTrue(failedPage.items.isEmpty())

        // 3. Valid SQLite file missing FTS tables -> PAGES_UNAVAILABLE
        val temp = File.createTempFile("test_no_fts_", ".db")
        try {
            val pageSize = 4096
            val bytes = ByteArray(pageSize)
            System.arraycopy("SQLite format 3\u0000".toByteArray(Charsets.US_ASCII), 0, bytes, 0, 16)
            writeU16BE(bytes, 16, pageSize)
            bytes[59] = 1
            writeLeafTablePage(bytes, 0, 100, pageSize, emptyList())
            temp.writeBytes(bytes)
            val missingFts = HadithKgFts5OnlineSearch(byteRangeSource = FileByteRangeSource(temp))
            val res = missingFts.searchHadithIds("بالنيات")
            assertEquals(OnlineSearchStatus.PAGES_UNAVAILABLE, res.status)
        } finally {
            temp.delete()
        }
    }

    private class FailingByteRangeSource : ByteRangeSource {
        override val totalSizeBytes: Long = -1L
        override val bytesFetched: Long = 0L
        override val requestCount: Int = 1
        override suspend fun ensureInitialized(): Long {
            throw IOException("Simulated offline network")
        }
        override suspend fun readRange(startInclusive: Long, endInclusive: Long): ByteArray {
            throw IOException("Simulated offline network")
        }
        override fun resetStats() {}
    }

    private fun hexToBytes(hex: String): ByteArray =
        ByteArray(hex.length / 2) { i -> hex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }

    private fun textField(value: String): Pair<Long, ByteArray> {
        val bytes = value.toByteArray(Charsets.UTF_8)
        return (bytes.size * 2 + 13).toLong() to bytes
    }

    private fun blobField(bytes: ByteArray): Pair<Long, ByteArray> =
        (bytes.size * 2 + 12).toLong() to bytes

    private fun int8Field(value: Int): Pair<Long, ByteArray> =
        1L to byteArrayOf(value.toByte())

    private fun int16Field(value: Int): Pair<Long, ByteArray> =
        2L to byteArrayOf(((value ushr 8) and 0xFF).toByte(), (value and 0xFF).toByte())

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
        dbBytes[absHeader] = 0x0D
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
        dbBytes[pageOffset] = 0x0A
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
