package com.sadaqahapps.hadithlibrary

import com.sadaqahapps.hadithlibrary.data.kg.NarratorIdentityGuards
import com.sadaqahapps.hadithlibrary.data.kg.remote.ByteRangeSource
import com.sadaqahapps.hadithlibrary.data.kg.remote.HadithKgOnlineClient
import com.sadaqahapps.hadithlibrary.data.local.model.NarratorSummaryItem
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NarratorIdentityAndIntegrityTest {

    @Test
    fun sourceIdentifierGuards_rejectSyntheticZeroBlankAndNullIds() {
        assertFalse(NarratorIdentityGuards.isValidSourceIdentifier(null))
        assertFalse(NarratorIdentityGuards.isValidSourceIdentifier(""))
        assertFalse(NarratorIdentityGuards.isValidSourceIdentifier("   "))
        assertFalse(NarratorIdentityGuards.isValidSourceIdentifier("0"))
        assertFalse(NarratorIdentityGuards.isValidSourceIdentifier("null"))
        assertFalse(NarratorIdentityGuards.isValidSourceIdentifier("unmatched_100_2_1"))
        assertFalse(NarratorIdentityGuards.isValidSourceIdentifier("UNMATCHED_abc"))

        assertTrue(NarratorIdentityGuards.isSyntheticUnmatchedId("unmatched_10_0_0"))
        assertTrue(NarratorIdentityGuards.isSyntheticUnmatchedId(""))
        assertTrue(NarratorIdentityGuards.isSyntheticUnmatchedId("null"))
        assertFalse(NarratorIdentityGuards.isSyntheticUnmatchedId("4698"))

        assertTrue(NarratorIdentityGuards.isValidSourceIdentifier("14"))
        assertTrue(NarratorIdentityGuards.isValidSourceIdentifier("4698"))
    }

    @Test
    fun sanitizeRecordedYear_stripsZeroAndPlaceholdersWithoutAlteringRealYears() {
        assertNull(NarratorIdentityGuards.sanitizeRecordedYear(null))
        assertNull(NarratorIdentityGuards.sanitizeRecordedYear(""))
        assertNull(NarratorIdentityGuards.sanitizeRecordedYear("0"))
        assertNull(NarratorIdentityGuards.sanitizeRecordedYear("null"))

        assertEquals("193", NarratorIdentityGuards.sanitizeRecordedYear("193"))
        assertEquals("291", NarratorIdentityGuards.sanitizeRecordedYear(" 291 "))
        assertEquals("نحو 175", NarratorIdentityGuards.sanitizeRecordedYear("نحو 175"))
    }

    @Test
    fun sanadIdentityKey_isolatesDistinctUnmatchedNodesWithSameArabicName() {
        val k1 = NarratorIdentityGuards.buildSanadIdentityKey(
            rawiExternalId = null,
            sanadId = "501",
            position = 2,
            index = 2
        )
        val k2 = NarratorIdentityGuards.buildSanadIdentityKey(
            rawiExternalId = "0",
            sanadId = "501",
            position = 4,
            index = 4
        )
        assertNotEquals("Unmatched narrators must never share a colour/identity key", k1, k2)
        assertTrue(k1.startsWith(NarratorIdentityGuards.UNMATCHED_ID_PREFIX))
        assertTrue(k2.startsWith(NarratorIdentityGuards.UNMATCHED_ID_PREFIX))

        // Matched narrators with the exact same real rawi_id share a key
        val m1 = NarratorIdentityGuards.buildSanadIdentityKey("4698", "501", 1, 1)
        val m2 = NarratorIdentityGuards.buildSanadIdentityKey("4698", "501", 5, 5)
        assertEquals("rawi:4698", m1)
        assertEquals(m1, m2)
    }

    @Test
    fun findAmbiguousNameGroups_detectsDuplicateAndDiacriticVariantNamesWithoutMerging() {
        val abuAsmaSaqal = NarratorSummaryItem(
            databaseId = -100L,
            externalId = "22",
            fullNameArabic = "أَبُو أَسْمَاءَ",
            nameEnglish = null,
            kunyah = null,
            lineage = null,
            birthDate = null,
            deathDate = null,
            generationTabaqa = "4",
            recordedGrade = "مقبول",
            isStub = false,
            alternativeNames = "أبو أسماء الصيقل"
        )
        val abuAsmaMawla = NarratorSummaryItem(
            databaseId = -100L,
            externalId = "23",
            fullNameArabic = "ابو اسماء",
            nameEnglish = null,
            kunyah = null,
            lineage = "الحجازي",
            birthDate = null,
            deathDate = null,
            generationTabaqa = "3",
            recordedGrade = "ثقة",
            isStub = false,
            alternativeNames = "أبو أسماء مولى عبد الله بن جعفر"
        )
        val uniqueRawi = NarratorSummaryItem(
            databaseId = -100L,
            externalId = "4698",
            fullNameArabic = "عبد الله بن الزبير",
            nameEnglish = null,
            kunyah = "أبو بكر",
            lineage = "الحميدي",
            birthDate = null,
            deathDate = "219",
            generationTabaqa = "10",
            recordedGrade = "ثقة حافظ فقيه",
            isStub = false,
            alternativeNames = "الحميدي"
        )

        val ambiguous = NarratorIdentityGuards.findAmbiguousNameGroups(
            listOf(abuAsmaSaqal, abuAsmaMawla, uniqueRawi)
        )
        assertEquals(1, ambiguous.size)
        // Confirm distinct records stay separate with their original Arabic names intact
        assertEquals("22", abuAsmaSaqal.externalId)
        assertEquals("23", abuAsmaMawla.externalId)
        assertEquals("أَبُو أَسْمَاءَ", abuAsmaSaqal.fullNameArabic)
        assertEquals("ابو اسماء", abuAsmaMawla.fullNameArabic)
    }

    @Test
    fun identityMatchBasis_distinguishesExactStubAndUnmatched() {
        val exact = NarratorIdentityGuards.buildIdentityMatchBasis("4698", isUnmatched = false, isStub = false)
        assertTrue(exact.contains("rawi_id #4698"))
        assertTrue(exact.contains("never auto-merged"))

        val stub = NarratorIdentityGuards.buildIdentityMatchBasis("86499", isUnmatched = false, isStub = true)
        assertTrue(stub.contains("is_stub = 1"))

        val unmatched = NarratorIdentityGuards.buildIdentityMatchBasis("unmatched_1_0_0", isUnmatched = true, isStub = true)
        assertTrue(unmatched.contains("Unresolved identity"))
    }

    @Test
    fun scholarAttributionAndCitationLimitations_areExplicitAndHonest() {
        val (verified, critic) = NarratorIdentityGuards.classifyScholarAttribution("1011", "ابن حجر العسقلاني")
        assertTrue(verified)
        assertEquals("ابن حجر العسقلاني", critic)

        val (unverifiedWithId, fallbackWithId) = NarratorIdentityGuards.classifyScholarAttribution("9999", null)
        assertFalse(unverifiedWithId)
        assertTrue(fallbackWithId.contains("9999"))

        val (unverifiedPlaceholder, fallbackPlaceholder) = NarratorIdentityGuards.classifyScholarAttribution(null, "Not available")
        assertFalse(unverifiedPlaceholder)
        assertTrue(fallbackPlaceholder.contains("Unattributed"))

        // Structured reference clears limitation note
        assertNull(NarratorIdentityGuards.buildAqwalCitationLimitation("التهذيب 1/123", "ثقة"))

        // Informal title mention (real Al-Humaydi qawl_id=60871)
        val informalNote = NarratorIdentityGuards.buildAqwalCitationLimitation(
            sourceReference = null,
            statementArabic = "قال في التقريب  ثقة حافظ فقيه  أجل أصحاب ابن عيينة"
        )
        assertNotNull(informalNote)
        assertTrue(informalNote!!.contains("informally"))

        // Inline vol/page pattern
        val volPageNote = NarratorIdentityGuards.buildAqwalCitationLimitation(
            sourceReference = null,
            statementArabic = "ذكره ابن حبان في الثقات (4/12)"
        )
        assertNotNull(volPageNote)
        assertTrue(volPageNote!!.contains("volume/page"))

        // Plain evaluation with no citation
        val absentNote = NarratorIdentityGuards.buildAqwalCitationLimitation(null, "صدوق")
        assertNotNull(absentNote)
        assertTrue(absentNote!!.contains("absent from the source database"))
    }

    @Test
    fun onlineClient_rejectsSyntheticAndZeroIdsWithoutQueryingRemotePages() = runBlocking {
        val countingSource = CountingByteRangeSource(ByteArray(4096))
        val client = HadithKgOnlineClient(byteRangeSource = countingSource)

        val unmatched = client.getNarratorProfile("unmatched_50_2_1", "أبو أسماء")
        assertNotNull(unmatched)
        assertTrue(unmatched!!.isUnmatched)
        assertTrue(unmatched.isStub)
        assertEquals(0, countingSource.requestCount)

        val zeroId = client.getNarratorProfile("0", "راوٍ غير موصوف")
        assertNotNull(zeroId)
        assertTrue(zeroId!!.isUnmatched)
        assertEquals(0, countingSource.requestCount)
    }

    @Test
    fun onlineClient_resolvesDuplicateNamesConflictingAqwalDuplicateCriticsAndNoInferredRelations() = runBlocking {
        val dbBytes = buildSyntheticRijalDatabase()
        val client = HadithKgOnlineClient(byteRangeSource = CountingByteRangeSource(dbBytes))

        // 1. Duplicate rawis named أبو أسماء (#22 vs #23) remain completely separate
        val r22 = client.getNarratorProfile("22")
        val r23 = client.getNarratorProfile("23")
        assertNotNull(r22)
        assertNotNull(r23)
        assertEquals("22", r22!!.externalId)
        assertEquals("23", r23!!.externalId)
        assertEquals("أبو أسماء الصيقل", r22.alternativeNames)
        assertEquals("أبو أسماء مولى عبد الله بن جعفر", r23.alternativeNames)
        assertEquals("مقبول", r22.recordedGrade)
        assertEquals("ثقة", r23.recordedGrade)
        assertNull("Sentinel year 0 must become null", r22.birthDate)
        assertEquals("الحجاز · Died: المدينة", r23.locationPlaces)
        assertTrue(r22.identityMatchBasis!!.contains("rawi_id #22"))
        assertTrue(r23.sourceAttribution!!.contains("CC-BY-4.0"))

        // 2. Conflicting aqwal & duplicate critics (#875 vs #893) stay separate and verbatim
        val aban = client.getNarratorProfile("14")
        assertNotNull(aban)
        assertEquals(5, aban!!.aqwal.size)
        val statementsByCriticId = aban.aqwal.groupBy { it.scholarExternalId }
        assertEquals("صدوق", statementsByCriticId["101"]?.single()?.statementArabic)
        assertEquals("ثقة أنكر في آخر أيامه", statementsByCriticId["102"]?.single()?.statementArabic)
        assertEquals("ثقة  ومرة  ليس به بأس إلا أنه كان اختلط", statementsByCriticId["103"]?.single()?.statementArabic)
        // Duplicate-name critic records (875 vs 893) are NOT collapsed
        assertEquals("ثقة ثبت", statementsByCriticId["875"]?.single()?.statementArabic)
        assertEquals("ليس به بأس", statementsByCriticId["893"]?.single()?.statementArabic)
        assertEquals("193", statementsByCriticId["875"]?.single()?.scholarDeathYear)
        assertNull("alems.death_year=0 must sanitize to null", statementsByCriticId["101"]?.single()?.scholarDeathYear)
        assertTrue(aban.aqwal.all { it.scholarAttributionVerified })
        assertTrue(aban.aqwal.all { it.citationLimitationNote != null })

        // 3. No teachers/students are ever inferred from sanad co-occurrence
        assertTrue(aban.teachers.isEmpty())
        assertTrue(aban.students.isEmpty())
        assertTrue(aban.familyMembers.isEmpty())
    }

    private class CountingByteRangeSource(private val data: ByteArray) : ByteRangeSource {
        override val totalSizeBytes: Long = data.size.toLong()
        override var bytesFetched: Long = 0L
            private set
        override var requestCount: Int = 0
            private set

        override suspend fun ensureInitialized(): Long = totalSizeBytes

        override suspend fun readRange(startInclusive: Long, endInclusive: Long): ByteArray {
            requestCount++
            val start = startInclusive.toInt().coerceIn(0, data.size)
            val endExclusive = (endInclusive.toInt() + 1).coerceIn(start, data.size)
            val slice = data.copyOfRange(start, endExclusive)
            bytesFetched += slice.size
            return slice
        }

        override fun resetStats() {
            bytesFetched = 0L
            requestCount = 0
        }
    }

    /**
     * Constructs a minimal valid 4096-byte-page SQLite 3 database containing:
     * - page 1: sqlite_master (rawis, alems, aqwal)
     * - page 2: rawis (IDs 14, 22, 23 with duplicate name أبو أسماء and sentinel birth_year="0")
     * - page 3: alems (IDs 101 [death=0], 102, 103, and duplicate-name 875/893 [death=193])
     * - page 4: aqwal (5 distinct rows for rawi_id=14 including conflicting evaluations)
     * - page 5: index idx_aqwal_rawi on aqwal(rawi_id)
     */
    private fun buildSyntheticRijalDatabase(): ByteArray {
        val pageSize = 4096
        val db = ByteArray(pageSize * 5)

        // SQLite header on page 1
        "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII).copyInto(db, 0)
        putShort(db, 16, pageSize)
        db[18] = 1; db[19] = 1; db[21] = 64; db[22] = 32; db[23] = 32
        putInt(db, 28, 5) // page count = 5
        putInt(db, 56, 1) // UTF-8

        val masterCells = listOf(
            encodeTableCell(
                1L,
                listOf(
                    "table",
                    "rawis",
                    "rawis",
                    2L,
                    "CREATE TABLE rawis (id INTEGER PRIMARY KEY, name TEXT, nickname TEXT, nasab TEXT, rank TEXT, tabaka TEXT, iqama TEXT, death_place TEXT, birth_year TEXT, death_year TEXT, is_stub INTEGER)"
                )
            ),
            encodeTableCell(
                2L,
                listOf(
                    "table",
                    "alems",
                    "alems",
                    3L,
                    "CREATE TABLE alems (id INTEGER PRIMARY KEY, name TEXT, shuhra TEXT, death_year INTEGER)"
                )
            ),
            encodeTableCell(
                3L,
                listOf(
                    "table",
                    "aqwal",
                    "aqwal",
                    4L,
                    "CREATE TABLE aqwal (id INTEGER PRIMARY KEY, alem_id INTEGER, rawi_id INTEGER, qawl TEXT)"
                )
            ),
            encodeTableCell(
                4L,
                listOf(
                    "index",
                    "idx_aqwal_rawi",
                    "aqwal",
                    5L,
                    "CREATE INDEX idx_aqwal_rawi ON aqwal(rawi_id)"
                )
            )
        )
        writeLeafPage(db, pageNo = 1, pageSize = pageSize, headerOffset = 100, pageType = 0x0D, cells = masterCells)

        val rawiCells = listOf(
            encodeTableCell(14L, listOf(null, "أبان بن صمعة", "أبان بن صمعة الأنصاري", "الأنصاري", "صدوق تغير بآخرة", "6", "البصرة", "البصرة", 0L, 153L, 0L)),
            encodeTableCell(22L, listOf(null, "أبو أسماء", "أبو أسماء الصيقل", null, "مقبول", "4", null, null, 0L, 0L, 0L)),
            encodeTableCell(23L, listOf(null, "أبو أسماء", "أبو أسماء مولى عبد الله بن جعفر", "الحجازي", "ثقة", "3", "الحجاز", "المدينة", 0L, 0L, 0L))
        )
        writeLeafPage(db, pageNo = 2, pageSize = pageSize, headerOffset = 0, pageType = 0x0D, cells = rawiCells)

        val alemCells = listOf(
            encodeTableCell(101L, listOf(null, "أبو حاتم الرازي", "أبو حاتم", 0L)),
            encodeTableCell(102L, listOf(null, "أبو داود السجستاني", "أبو داود", 275L)),
            encodeTableCell(103L, listOf(null, "أحمد بن شعيب النسائي", "النسائي", 303L)),
            encodeTableCell(875L, listOf(null, "إسماعيل بن إبراهيم بن مقسم", "إسماعيل ابن علية", 193L)),
            encodeTableCell(893L, listOf(null, "إسماعيل بن إبراهيم بن مقسم", "إسماعيل بن علية", 193L))
        )
        writeLeafPage(db, pageNo = 3, pageSize = pageSize, headerOffset = 0, pageType = 0x0D, cells = alemCells)

        val aqwalCells = listOf(
            encodeTableCell(1L, listOf(null, 101L, 14L, "صدوق")),
            encodeTableCell(2L, listOf(null, 102L, 14L, "ثقة أنكر في آخر أيامه")),
            encodeTableCell(3L, listOf(null, 103L, 14L, "ثقة  ومرة  ليس به بأس إلا أنه كان اختلط")),
            encodeTableCell(4L, listOf(null, 875L, 14L, "ثقة ثبت")),
            encodeTableCell(5L, listOf(null, 893L, 14L, "ليس به بأس"))
        )
        writeLeafPage(db, pageNo = 4, pageSize = pageSize, headerOffset = 0, pageType = 0x0D, cells = aqwalCells)

        val indexCells = listOf(
            encodeIndexCell(listOf(14L, 1L)),
            encodeIndexCell(listOf(14L, 2L)),
            encodeIndexCell(listOf(14L, 3L)),
            encodeIndexCell(listOf(14L, 4L)),
            encodeIndexCell(listOf(14L, 5L))
        )
        writeLeafPage(db, pageNo = 5, pageSize = pageSize, headerOffset = 0, pageType = 0x0A, cells = indexCells)

        return db
    }

    private fun writeLeafPage(
        db: ByteArray,
        pageNo: Int,
        pageSize: Int,
        headerOffset: Int,
        pageType: Int,
        cells: List<ByteArray>
    ) {
        val pageStart = (pageNo - 1) * pageSize
        val h = pageStart + headerOffset
        var contentEnd = pageStart + pageSize
        val ptrs = IntArray(cells.size)
        for (i in cells.indices.reversed()) {
            val cell = cells[i]
            contentEnd -= cell.size
            cell.copyInto(db, contentEnd)
            ptrs[i] = contentEnd - pageStart
        }
        db[h] = pageType.toByte()
        putShort(db, h + 1, 0)
        putShort(db, h + 3, cells.size)
        putShort(db, h + 5, contentEnd - pageStart)
        db[h + 7] = 0
        for (i in ptrs.indices) {
            putShort(db, h + 8 + i * 2, ptrs[i])
        }
    }

    private fun encodeTableCell(rowId: Long, values: List<Any?>): ByteArray {
        val record = encodeRecord(values)
        val out = ByteArrayOutputStream()
        writeVarint(out, record.size.toLong())
        writeVarint(out, rowId)
        out.write(record)
        return out.toByteArray()
    }

    private fun encodeIndexCell(values: List<Any?>): ByteArray {
        val record = encodeRecord(values)
        val out = ByteArrayOutputStream()
        writeVarint(out, record.size.toLong())
        out.write(record)
        return out.toByteArray()
    }

    private fun encodeRecord(values: List<Any?>): ByteArray {
        val serialTypes = ByteArrayOutputStream()
        val body = ByteArrayOutputStream()
        for (v in values) {
            when (v) {
                null -> writeVarint(serialTypes, 0L)
                is Long -> {
                    val buf = ByteBuffer.allocate(8).putLong(v).array()
                    writeVarint(serialTypes, 6L)
                    body.write(buf)
                }
                is String -> {
                    val bytes = v.toByteArray(Charsets.UTF_8)
                    writeVarint(serialTypes, (bytes.size * 2 + 13).toLong())
                    body.write(bytes)
                }
                else -> throw IllegalArgumentException("Unsupported test value: $v")
            }
        }
        val stBytes = serialTypes.toByteArray()
        val hdrSize = varintSize((stBytes.size + 1).toLong()) + stBytes.size
        val rec = ByteArrayOutputStream()
        writeVarint(rec, hdrSize.toLong())
        rec.write(stBytes)
        rec.write(body.toByteArray())
        return rec.toByteArray()
    }

    private fun writeVarint(out: ByteArrayOutputStream, value: Long) {
        if (value < 0x80L) {
            out.write(value.toInt())
            return
        }
        val tmp = LongArray(9)
        var v = value
        var n = 0
        while (v > 0L) {
            tmp[n++] = v and 0x7FL
            v = v ushr 7
        }
        for (i in n - 1 downTo 1) {
            out.write((tmp[i] or 0x80L).toInt())
        }
        out.write(tmp[0].toInt())
    }

    private fun varintSize(v: Long): Int = if (v < 0x80L) 1 else 2

    private fun putShort(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = ((value ushr 8) and 0xFF).toByte()
        buf[offset + 1] = (value and 0xFF).toByte()
    }

    private fun putInt(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = ((value ushr 24) and 0xFF).toByte()
        buf[offset + 1] = ((value ushr 16) and 0xFF).toByte()
        buf[offset + 2] = ((value ushr 8) and 0xFF).toByte()
        buf[offset + 3] = (value and 0xFF).toByte()
    }
}
