package com.sadaqahapps.hadithlibrary

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.sadaqahapps.hadithlibrary.data.jamii.importengine.JamiiAltNameInput
import com.sadaqahapps.hadithlibrary.data.jamii.importengine.JamiiAttributeInput
import com.sadaqahapps.hadithlibrary.data.jamii.importengine.JamiiBiographyInput
import com.sadaqahapps.hadithlibrary.data.jamii.importengine.JamiiCriticInput
import com.sadaqahapps.hadithlibrary.data.jamii.importengine.JamiiErrorStage
import com.sadaqahapps.hadithlibrary.data.jamii.importengine.JamiiImportCoordinator
import com.sadaqahapps.hadithlibrary.data.jamii.importengine.JamiiImportEnvelope
import com.sadaqahapps.hadithlibrary.data.jamii.importengine.JamiiImportFormat
import com.sadaqahapps.hadithlibrary.data.jamii.importengine.JamiiImportOptions
import com.sadaqahapps.hadithlibrary.data.jamii.importengine.JamiiImportParser
import com.sadaqahapps.hadithlibrary.data.jamii.importengine.JamiiImportRepository
import com.sadaqahapps.hadithlibrary.data.jamii.importengine.JamiiJarhTadilInput
import com.sadaqahapps.hadithlibrary.data.jamii.importengine.JamiiNarratorImportRecord
import com.sadaqahapps.hadithlibrary.data.jamii.importengine.JamiiRelationInput
import com.sadaqahapps.hadithlibrary.data.jamii.importengine.JamiiSourceBookInput
import com.sadaqahapps.hadithlibrary.data.jamii.importengine.JamiiTransmissionEvidenceInput
import com.sadaqahapps.hadithlibrary.data.jamii.importengine.JamiiVitalReportInput
import com.sadaqahapps.hadithlibrary.data.local.HadithDatabase
import com.sadaqahapps.hadithlibrary.data.local.entity.AdvancedDatabaseEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.KgRawiEntity
import com.sadaqahapps.hadithlibrary.data.local.model.JamiiAttributeType
import com.sadaqahapps.hadithlibrary.data.local.model.JamiiImportStatus
import com.sadaqahapps.hadithlibrary.data.local.model.JamiiNameFormType
import com.sadaqahapps.hadithlibrary.data.local.model.JamiiRelationType
import com.sadaqahapps.hadithlibrary.data.local.model.JamiiVitalReportType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

/**
 * Robolectric test suite for the Stage 2 Al-Jāmiʿ Bulk Narrator Import Engine.
 *
 * IMPORTANT: ALL narrator records, source books, critics, URLs, and Arabic text fixtures in this
 * file are **SYNTHETIC TEST DATA ONLY** created strictly to verify parser, migration, deduplication,
 * resumability, and error-isolation behavior. They are NOT authentic Al-Jāmiʿ records and are never
 * bundled in production code or assets.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class JamiiBulkImportEngineTest {

    private lateinit var context: Context
    private val tempDbFiles = mutableListOf<File>()
    private val tempImportFiles = mutableListOf<File>()
    private val json = Json { prettyPrint = false; ignoreUnknownKeys = true }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        for (f in tempDbFiles) {
            f.delete()
            File("${f.path}-wal").delete()
            File("${f.path}-shm").delete()
        }
        tempDbFiles.clear()
        for (f in tempImportFiles) {
            f.delete()
        }
        tempImportFiles.clear()
    }

    private fun openFreshDb(name: String): HadithDatabase {
        val dbFile = context.getDatabasePath(name)
        dbFile.parentFile?.mkdirs()
        tempDbFiles.add(dbFile)
        return Room.databaseBuilder(context, HadithDatabase::class.java, name)
            .addMigrations(
                HadithDatabase.MIGRATION_1_2,
                HadithDatabase.MIGRATION_2_3,
                HadithDatabase.MIGRATION_3_4,
                HadithDatabase.MIGRATION_4_5,
                HadithDatabase.MIGRATION_5_6,
                HadithDatabase.MIGRATION_6_7,
                HadithDatabase.MIGRATION_7_8
            )
            .build()
    }

    private fun createTempImportFile(fileName: String, content: String): File {
        val file = File(context.cacheDir, fileName)
        file.parentFile?.mkdirs()
        file.writeText(content, Charsets.UTF_8)
        tempImportFiles.add(file)
        return file
    }

    // =========================================================================
    // SYNTHETIC TEST FIXTURE BUILDERS (NEVER INCLUDED IN PRODUCTION)
    // =========================================================================

    private fun syntheticSource(idSuffix: String = "1"): JamiiSourceBookInput = JamiiSourceBookInput(
        jamiiSourceId = "SYN-SRC-$idSuffix",
        titleArabic = "كِتَابٌ تَجْرِيبِيٌّ $idSuffix",
        titleEnglish = "Synthetic Source Book $idSuffix",
        authorArabic = "مُؤَلِّفٌ تَجْرِيبِيٌّ $idSuffix",
        authorEnglish = "Synthetic Author $idSuffix",
        editionNote = "Synthetic Test Edition $idSuffix",
        sourceUrl = "https://example.invalid/synthetic/source/$idSuffix"
    )

    private fun syntheticCritic(idSuffix: String = "1"): JamiiCriticInput = JamiiCriticInput(
        jamiiCriticId = "SYN-CR-$idSuffix",
        nameArabic = "نَاقِدٌ تَجْرِيبِيٌّ $idSuffix",
        nameEnglish = "Synthetic Critic $idSuffix",
        deathYearHijri = 200 + idSuffix.toIntOrNull().let { it ?: 0 },
        deathYearRaw = "${200 + (idSuffix.toIntOrNull() ?: 0)}"
    )

    private fun syntheticNarratorA(): JamiiNarratorImportRecord = JamiiNarratorImportRecord(
        jamiiRawiId = "SYN-AJ-101",
        fullNameArabic = "رَاوٍ تَجْرِيبِيٌّ أَوَّلُ بِالتَّشْكِيلِ", // Intentional harakat & hamza
        nameEnglish = "Synthetic Narrator One",
        alternativeNamesRaw = listOf("أَبُو التَّجْرِبَةِ", "رَاوٍ أَوَّلُ"),
        kunyah = "أَبُو التَّجْرِبَةِ",
        lineage = "الِاخْتِبَارِيُّ",
        generationTabaqa = "SYN-GEN-1",
        primaryLocation = "SYN-LOC-1",
        classificationStatus = "SYN-STATUS-A",
        alternativeNames = listOf(
            JamiiAltNameInput(
                nameArabic = "أَبُو التَّجْرِبَةِ الْأَوَّلُ",
                nameEnglish = "Abu al-Tajriba al-Awwal",
                nameFormType = JamiiNameFormType.KUNYAH,
                source = syntheticSource("1"),
                sourceContentId = "SYN-ALT-1",
                sourceUrl = "https://example.invalid/synthetic/alt/1"
            )
        ),
        attributes = listOf(
            JamiiAttributeInput(
                attributeType = JamiiAttributeType.CLASSIFICATION,
                valueArabic = "تَصْنِيفٌ تَجْرِيبِيٌّ",
                valueEnglish = "Synthetic Classification",
                attributionScholarName = "Synthetic Scholar A",
                source = syntheticSource("1"),
                volumeNumber = "1",
                pageNumber = "12",
                sourceContentId = "SYN-ATTR-1",
                sourceUrl = "https://example.invalid/synthetic/attr/1"
            ),
            JamiiAttributeInput(
                attributeType = JamiiAttributeType.GENERATION,
                valueArabic = "طَبَقَةٌ تَجْرِيبِيَّةٌ",
                valueEnglish = "Synthetic Generation",
                source = syntheticSource("1")
            ),
            JamiiAttributeInput(
                attributeType = JamiiAttributeType.LOCATION,
                valueArabic = "مَدِينَةٌ تَجْرِيبِيَّةٌ",
                valueEnglish = "Synthetic Location",
                source = syntheticSource("2")
            )
        ),
        biographies = listOf(
            JamiiBiographyInput(
                sourceBookName = "كِتَابٌ تَجْرِيبِيٌّ 1",
                authorName = "مُؤَلِّفٌ تَجْرِيبِيٌّ 1",
                volumeNumber = "3",
                pageNumber = "45",
                biographyArabic = "تَرْجَمَةٌ تَجْرِيبِيَّةٌ أُولَى — نَصٌّ بِحَرَكَاتِهِ وَهَمَزَاتِهِ كَمَا هُوَ.",
                sourceContentId = "SYN-BIO-101-A",
                editionNote = "Synthetic Ed 1",
                sourceUrl = "https://example.invalid/synthetic/bio/101-a",
                source = syntheticSource("1")
            ),
            JamiiBiographyInput(
                sourceBookName = "كِتَابٌ تَجْرِيبِيٌّ 2",
                authorName = "مُؤَلِّفٌ تَجْرِيبِيٌّ 2",
                volumeNumber = "7",
                pageNumber = "88",
                biographyArabic = "تَرْجَمَةٌ تَجْرِيبِيَّةٌ ثَانِيَةٌ مِن مَصْدَرٍ مُخْتَلِفٍ.",
                sourceContentId = "SYN-BIO-101-B",
                sourceUrl = "https://example.invalid/synthetic/bio/101-b",
                source = syntheticSource("2")
            )
        ),
        vitalReports = listOf(
            JamiiVitalReportInput(
                reportType = JamiiVitalReportType.BIRTH,
                reportedYearValue = "101",
                reportedYearHijriNumeric = 101,
                reportedPlaceArabic = "بَلَدٌ أَوَّلُ",
                attributionScholarName = "نَاقِدٌ تَجْرِيبِيٌّ 1",
                sourceBookName = "كِتَابٌ تَجْرِيبِيٌّ 1",
                statementArabic = "قَوْلٌ تَجْرِيبِيٌّ أَوَّلُ فِي الْمَوْلِدِ",
                isContradictoryReport = true,
                volumeNumber = "1",
                pageNumber = "20",
                sourceContentId = "SYN-VITAL-1",
                sourceUrl = "https://example.invalid/synthetic/vital/1",
                source = syntheticSource("1"),
                critic = syntheticCritic("1")
            ),
            JamiiVitalReportInput(
                reportType = JamiiVitalReportType.BIRTH,
                reportedYearValue = "103",
                reportedYearHijriNumeric = 103,
                attributionScholarName = "نَاقِدٌ تَجْرِيبِيٌّ 2",
                sourceBookName = "كِتَابٌ تَجْرِيبِيٌّ 2",
                statementArabic = "قَوْلٌ تَجْرِيبِيٌّ مُخَالِفٌ فِي الْمَوْلِدِ",
                isContradictoryReport = true,
                volumeNumber = "2",
                pageNumber = "30",
                sourceContentId = "SYN-VITAL-2",
                sourceUrl = "https://example.invalid/synthetic/vital/2",
                source = syntheticSource("2"),
                critic = syntheticCritic("2")
            )
        ),
        jarhTadilStatements = listOf(
            JamiiJarhTadilInput(
                criticNameArabic = "نَاقِدٌ تَجْرِيبِيٌّ 1",
                criticNameEnglish = "Synthetic Critic 1",
                evaluationCategory = "SYN_EVAL_1",
                statementArabic = "عِبَارَةُ جَرْحٍ وَتَعْدِيلٍ تَجْرِيبِيَّةٌ 1",
                sourceBookName = "كِتَابٌ تَجْرِيبِيٌّ 1",
                volumeNumber = "4",
                pageNumber = "55",
                sourceContentId = "SYN-JT-1",
                sourceUrl = "https://example.invalid/synthetic/jt/1",
                source = syntheticSource("1"),
                critic = syntheticCritic("1")
            ),
            JamiiJarhTadilInput(
                criticNameArabic = "نَاقِدٌ تَجْرِيبِيٌّ 2",
                criticNameEnglish = "Synthetic Critic 2",
                evaluationCategory = "SYN_EVAL_2",
                statementArabic = "عِبَارَةُ جَرْحٍ وَتَعْدِيلٍ تَجْرِيبِيَّةٌ 2",
                sourceBookName = "كِتَابٌ تَجْرِيبِيٌّ 2",
                volumeNumber = "5",
                pageNumber = "66",
                sourceContentId = "SYN-JT-2",
                sourceUrl = "https://example.invalid/synthetic/jt/2",
                source = syntheticSource("2"),
                critic = syntheticCritic("2")
            )
        ),
        relations = listOf(
            // Forward reference to SYN-AJ-102 (imported AFTER SYN-AJ-101)
            JamiiRelationInput(
                relatedJamiiRawiId = "SYN-AJ-102",
                relatedNameArabic = "رَاوٍ تَجْرِيبِيٌّ ثَانٍ",
                relatedNameEnglish = "Synthetic Narrator Two",
                relationType = JamiiRelationType.TEACHER,
                transmissionNoteArabic = "مُلَاحَظَةُ رِوَايَةٍ تَجْرِيبِيَّةٍ",
                sourceReference = "SYN-REF-REL-1",
                volumeNumber = "3",
                pageNumber = "46",
                sourceContentId = "SYN-REL-1",
                sourceUrl = "https://example.invalid/synthetic/rel/1",
                source = syntheticSource("1")
            )
        ),
        transmissionEvidence = listOf(
            JamiiTransmissionEvidenceInput(
                sourceBookTitle = "كِتَابُ رِوَايَةٍ تَجْرِيبِيٌّ",
                authorName = "مُؤَلِّفٌ تَجْرِيبِيٌّ 1",
                volumeNumber = "2",
                pageNumber = "99",
                hadithOrReferenceNumber = "SYN-H-1",
                originalContentSnippetArabic = "مَقْطَعُ رِوَايَةٍ تَجْرِيبِيٌّ بِالتَّشْكِيلِ",
                sourceContentId = "SYN-EV-1",
                relatedJamiiRawiId = "SYN-AJ-102",
                transmissionType = "SYN_SAMAA",
                sourceUrl = "https://example.invalid/synthetic/ev/1",
                source = syntheticSource("1")
            )
        )
    )

    private fun syntheticNarratorSimple(id: String, english: String, relationTo: String? = null): JamiiNarratorImportRecord =
        JamiiNarratorImportRecord(
            jamiiRawiId = id,
            fullNameArabic = "رَاوٍ تَجْرِيبِيٌّ $id",
            nameEnglish = english,
            relations = if (relationTo != null) {
                listOf(
                    JamiiRelationInput(
                        relatedJamiiRawiId = relationTo,
                        relatedNameArabic = "رَاوٍ تَجْرِيبِيٌّ $relationTo",
                        relationType = JamiiRelationType.STUDENT,
                        sourceUrl = "https://example.invalid/synthetic/rel/$id"
                    )
                )
            } else emptyList()
        )

    // =========================================================================
    // TESTS
    // =========================================================================

    @Test
    fun migration6To7_preservesExistingV6RowsAndAddsNullableSourceUrl() = runBlocking {
        val dbName = "jamii_mig_6_7_${UUID.randomUUID()}.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()
        tempDbFiles.add(dbFile)

        val schemaFile = listOf(
            File("schemas/com.sadaqahapps.hadithlibrary.data.local.HadithDatabase/6.json"),
            File("app/schemas/com.sadaqahapps.hadithlibrary.data.local.HadithDatabase/6.json")
        ).first { it.exists() }

        val supportDb = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbFile.absolutePath)
                .callback(object : SupportSQLiteOpenHelper.Callback(6) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        val root = Json.parseToJsonElement(schemaFile.readText())
                        val entities = (root as JsonObject)["database"]!!
                            .let { it as JsonObject }["entities"]!!
                            .let { it as JsonArray }
                        for (entry in entities) {
                            val obj = entry as JsonObject
                            val tableName = (obj["tableName"] as JsonPrimitive).content
                            val createSql = (obj["createSql"] as JsonPrimitive).content
                                .replace("\${TABLE_NAME}", tableName)
                            db.execSQL(createSql)
                            val indices = obj["indices"] as? JsonArray
                            indices?.forEach { idx ->
                                val idxSql = ((idx as JsonObject)["createSql"] as JsonPrimitive).content
                                    .replace("\${TABLE_NAME}", tableName)
                                db.execSQL(idxSql)
                            }
                        }
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                })
                .build()
        ).writableDatabase

        // Seed synthetic v6 narrator + biography
        supportDb.execSQL(
            "INSERT INTO `jamii_narrators` (`id`, `jamiiRawiId`, `fullNameArabic`, `arabicNameNormalized`, `isStub`) " +
                "VALUES (1, 'SYN-V6-1', 'اِسْمٌ تَجْرِيبِيٌّ', 'اسم تجريبي', 0)"
        )
        supportDb.execSQL(
            "INSERT INTO `jamii_biographies` (`id`, `narratorInternalId`, `jamiiRawiId`, `sourceBookName`, `authorName`, `biographyArabic`, `sourceContentId`) " +
                "VALUES (1, 1, 'SYN-V6-1', 'SYN-BOOK', 'SYN-AUTHOR', 'نَصٌّ قَدِيمٌ', 'SYN-BIO-V6')"
        )
        supportDb.close()

        val db = openFreshDb(dbName)
        try {
            val full = db.jamiiNarratorDao().getFullNarratorRecord("SYN-V6-1")
            assertNotNull(full)
            assertEquals("اِسْمٌ تَجْرِيبِيٌّ", full!!.narrator.fullNameArabic)
            assertEquals(1, full.biographies.size)
            assertEquals("نَصٌّ قَدِيمٌ", full.biographies.first().biographyArabic)
            assertNull(full.biographies.first().sourceUrl)
        } finally {
            db.close()
        }
    }

    @Test
    fun importJsonArray_importsAllChildTypesPreservesVerbatimArabicAndSourceUrl() = runBlocking {
        val db = openFreshDb("jamii_stage2_array_${UUID.randomUUID()}.db")
        try {
            val repo = JamiiImportRepository(db)
            val coordinator = JamiiImportCoordinator(repo, JamiiImportParser(), Dispatchers.Unconfined)

            val records = listOf(
                syntheticNarratorA(),
                syntheticNarratorSimple("SYN-AJ-102", "Synthetic Narrator Two", relationTo = "SYN-AJ-101")
            )
            val payload = json.encodeToString(records)

            val report = coordinator.importString(
                content = payload,
                options = JamiiImportOptions(
                    datasetIdentifier = "synthetic-json-array",
                    datasetVersion = "test-1",
                    batchSize = 10,
                    format = JamiiImportFormat.AUTO
                )
            )

            assertEquals(JamiiImportStatus.COMPLETED, report.status)
            assertEquals(2L, report.processedRecords)
            assertEquals(2, report.narratorsInserted)
            assertEquals(0, report.failedRecords)
            assertEquals(0, report.duplicatesSkipped)
            assertNull(report.resumeCursor)
            assertFalse(coordinator.progress.value.isRunning)

            val fullA = repo.getFullNarratorRecord("SYN-AJ-101")
            assertNotNull(fullA)
            assertEquals("رَاوٍ تَجْرِيبِيٌّ أَوَّلُ بِالتَّشْكِيلِ", fullA!!.narrator.fullNameArabic)
            assertEquals(1, fullA.alternativeNames.size)
            assertEquals("https://example.invalid/synthetic/alt/1", fullA.alternativeNames.first().sourceUrl)
            assertEquals(3, fullA.attributes.size)
            assertEquals(2, fullA.biographies.size)
            assertEquals(
                "تَرْجَمَةٌ تَجْرِيبِيَّةٌ أُولَى — نَصٌّ بِحَرَكَاتِهِ وَهَمَزَاتِهِ كَمَا هُوَ.",
                fullA.biographies.first().biographyArabic
            )
            assertEquals("https://example.invalid/synthetic/bio/101-a", fullA.biographies.first().sourceUrl)
            assertEquals("3", fullA.biographies.first().volumeNumber)
            assertEquals("45", fullA.biographies.first().pageNumber)
            assertEquals("SYN-BIO-101-A", fullA.biographies.first().sourceContentId)
            assertEquals(2, fullA.vitalReports.size)
            assertTrue(fullA.vitalReports.all { it.isContradictoryReport })
            assertEquals("https://example.invalid/synthetic/vital/1", fullA.vitalReports.first().sourceUrl)
            assertEquals(2, fullA.jarhTadilStatements.size)
            assertEquals("عِبَارَةُ جَرْحٍ وَتَعْدِيلٍ تَجْرِيبِيَّةٌ 1", fullA.jarhTadilStatements.first().statementArabic)
            assertNotNull(fullA.jarhTadilStatements.first().criticId)
            assertEquals("https://example.invalid/synthetic/jt/1", fullA.jarhTadilStatements.first().sourceUrl)
            assertEquals(1, fullA.transmissionEvidence.size)
            assertEquals("https://example.invalid/synthetic/ev/1", fullA.transmissionEvidence.first().sourceUrl)

            // Verify forward relation link was resolved cleanly within jamii_narrators
            val fullB = repo.getFullNarratorRecord("SYN-AJ-102")
            assertNotNull(fullB)
            assertEquals(fullB!!.narrator.id, fullA.relations.first().relatedNarratorInternalId)
            assertEquals(fullA.narrator.id, fullB.relations.first().relatedNarratorInternalId)

            // Verify source books & critics persisted with sourceUrl
            val sources = db.jamiiNarratorDao().observeAllSourceBooks().first()
            assertEquals(2, sources.size)
            assertTrue(sources.all { it.sourceUrl?.startsWith("https://example.invalid/synthetic/source/") == true })
            val critics = db.jamiiNarratorDao().observeAllCritics().first()
            assertEquals(2, critics.size)
        } finally {
            db.close()
        }
    }

    @Test
    fun importJsonEnvelope_streamsRecordsWithLongHeaderUsingAutoFormat() = runBlocking {
        val db = openFreshDb("jamii_stage2_env_${UUID.randomUUID()}.db")
        try {
            val repo = JamiiImportRepository(db)
            val coordinator = JamiiImportCoordinator(repo, JamiiImportParser(), Dispatchers.Unconfined)

            val envelope = JamiiImportEnvelope(
                datasetIdentifier = "synthetic-envelope-" + "x".repeat(120),
                datasetVersion = "2027.01-synthetic",
                records = listOf(
                    syntheticNarratorSimple("SYN-ENV-1", "Synthetic Env One"),
                    syntheticNarratorSimple("SYN-ENV-2", "Synthetic Env Two")
                )
            )
            val payload = json.encodeToString(envelope)

            val report = coordinator.importString(
                content = payload,
                options = JamiiImportOptions(
                    datasetIdentifier = "synthetic-envelope",
                    batchSize = 1,
                    format = JamiiImportFormat.AUTO
                )
            )

            assertEquals(JamiiImportStatus.COMPLETED, report.status)
            assertEquals(2, report.narratorsInserted)
            assertEquals(2, repo.getNarratorCount())
        } finally {
            db.close()
        }
    }

    @Test
    fun importJsonl_isolatesMalformedLinesAndInvalidItemsWithoutLosingValidRecords() = runBlocking {
        val db = openFreshDb("jamii_stage2_errors_${UUID.randomUUID()}.db")
        try {
            val repo = JamiiImportRepository(db)
            val coordinator = JamiiImportCoordinator(repo, JamiiImportParser(), Dispatchers.Unconfined)

            val validLine1 = json.encodeToString(syntheticNarratorSimple("SYN-ERR-1", "Valid One"))
            val malformedJsonLine = "{not valid json"
            val blankIdRecordLine = json.encodeToString(
                JamiiNarratorImportRecord(jamiiRawiId = "   ", fullNameArabic = "بِلَا مُعَرِّفٍ")
            )
            val badChildItemLine = json.encodeToString(
                syntheticNarratorSimple("SYN-ERR-2", "Valid Two With Bad Relation").copy(
                    relations = listOf(
                        JamiiRelationInput(
                            relatedNameArabic = "مَجْهُولٌ",
                            relationType = "INVALID_TYPE"
                        )
                    )
                )
            )

            val jsonl = listOf(validLine1, "", malformedJsonLine, blankIdRecordLine, badChildItemLine)
                .joinToString("\n")

            val report = coordinator.importString(
                content = jsonl,
                options = JamiiImportOptions(
                    datasetIdentifier = "synthetic-jsonl-errors",
                    batchSize = 10,
                    format = JamiiImportFormat.JSONL
                )
            )

            assertEquals(JamiiImportStatus.PARTIAL, report.status)
            assertEquals(2, report.narratorsInserted)
            assertEquals(3, report.failedRecords)
            assertTrue(report.errors.any { it.stage == JamiiErrorStage.PARSE && it.lineNumber == 3L })
            assertTrue(report.errors.any { it.stage == JamiiErrorStage.VALIDATION && it.reason.contains("jamiiRawiId") })
            assertTrue(report.errors.any { it.stage == JamiiErrorStage.VALIDATION && it.reason.contains("relationType") })
            assertNotNull(repo.getFullNarratorRecord("SYN-ERR-1"))
            assertNotNull(repo.getFullNarratorRecord("SYN-ERR-2"))
            assertEquals(0, repo.getFullNarratorRecord("SYN-ERR-2")!!.relations.size)
        } finally {
            db.close()
        }
    }

    @Test
    fun incrementalReimport_detectsDuplicatesAndPreservesChildren() = runBlocking {
        val db = openFreshDb("jamii_stage2_dedupe_${UUID.randomUUID()}.db")
        try {
            val repo = JamiiImportRepository(db)
            val coordinator = JamiiImportCoordinator(repo, JamiiImportParser(), Dispatchers.Unconfined)

            val payload = json.encodeToString(listOf(syntheticNarratorA()))
            val first = coordinator.importString(
                content = payload,
                options = JamiiImportOptions(datasetIdentifier = "synthetic-dedupe")
            )
            assertEquals(JamiiImportStatus.COMPLETED, first.status)
            val insertedChildrenFirst = first.childRecordsInserted
            assertTrue(insertedChildrenFirst > 0)

            // Re-import exact same payload: zero new children, zero cascade deletes, duplicates counted
            val second = coordinator.importString(
                content = payload,
                options = JamiiImportOptions(datasetIdentifier = "synthetic-dedupe")
            )
            assertEquals(JamiiImportStatus.COMPLETED, second.status)
            assertEquals(0, second.narratorsInserted)
            assertEquals(0, second.narratorsUpdated)
            assertEquals(1, second.narratorsSkipped)
            assertEquals(0, second.childRecordsInserted)
            assertEquals(insertedChildrenFirst, second.duplicatesSkipped)

            // Update narrator field: narratorsUpdated == 1, children preserved untouched
            val updatedPayload = json.encodeToString(
                listOf(syntheticNarratorA().copy(nameEnglish = "Synthetic Narrator One Updated"))
            )
            val third = coordinator.importString(
                content = updatedPayload,
                options = JamiiImportOptions(datasetIdentifier = "synthetic-dedupe")
            )
            assertEquals(1, third.narratorsUpdated)
            val full = repo.getFullNarratorRecord("SYN-AJ-101")!!
            assertEquals("Synthetic Narrator One Updated", full.narrator.nameEnglish)
            assertEquals(2, full.biographies.size)
            assertEquals(2, full.vitalReports.size)
            assertEquals(2, full.jarhTadilStatements.size)
        } finally {
            db.close()
        }
    }

    @Test
    fun resumableBatchImport_pausesAndResumesFromStoredCursor() = runBlocking {
        val db = openFreshDb("jamii_stage2_resume_${UUID.randomUUID()}.db")
        try {
            val repo = JamiiImportRepository(db)
            val coordinator = JamiiImportCoordinator(repo, JamiiImportParser(), Dispatchers.Unconfined)

            val records = (1..5).map { idx ->
                val relTarget = if (idx == 1) "SYN-RES-5" else null
                syntheticNarratorSimple("SYN-RES-$idx", "Synthetic Resume $idx", relationTo = relTarget)
            }
            val file = createTempImportFile(
                "synthetic_resume_${UUID.randomUUID()}.jsonl",
                records.joinToString("\n") { json.encodeToString(it) }
            )

            // First pass stops after 3 records (batchSize = 2)
            val partial = coordinator.importFile(
                file = file,
                options = JamiiImportOptions(
                    datasetIdentifier = "synthetic-resumable",
                    datasetVersion = "v1-synth",
                    batchSize = 2,
                    stopAfterRecords = 3L
                )
            )
            assertEquals(JamiiImportStatus.PARTIAL, partial.status)
            assertEquals(3, partial.narratorsInserted)
            assertEquals("record:3", partial.resumeCursor)

            // Resume automatically from stored cursor in jamii_import_batches
            val resumed = coordinator.resumeFile(
                file = file,
                datasetIdentifier = "synthetic-resumable",
                batchSize = 2
            )
            assertEquals(JamiiImportStatus.COMPLETED, resumed.status)
            assertEquals(2L, resumed.processedRecords)
            assertEquals(2, resumed.narratorsInserted)
            assertNull(resumed.resumeCursor)
            assertEquals(5, repo.getNarratorCount())

            // Forward relation from batch 1 (SYN-RES-1) -> resumed batch (SYN-RES-5) must now be linked!
            val r1 = repo.getFullNarratorRecord("SYN-RES-1")!!
            val r5 = repo.getFullNarratorRecord("SYN-RES-5")!!
            assertEquals(r5.narrator.id, r1.relations.first().relatedNarratorInternalId)

            val history = coordinator.observeImportHistory().first()
            assertEquals(2, history.size)
        } finally {
            db.close()
        }
    }

    @Test
    fun strictIsolation_neverTouchesHadithKgIdsOrTables() = runBlocking {
        val db = openFreshDb("jamii_stage2_isolation_${UUID.randomUUID()}.db")
        try {
            // Seed Hadith-KG records sharing overlapping ID strings
            val kgDbId = db.hadithKgDao().upsertDatabase(
                AdvancedDatabaseEntity(
                    slug = "synthetic-kg-test",
                    nameEnglish = "Synthetic KG",
                    description = "Synthetic test KG entry",
                    repositoryUrl = "https://example.invalid/kg",
                    authorAttribution = "Synthetic",
                    licenseInfo = "Test",
                    storageMode = "ROOM",
                    fileSizeBytes = 0,
                    isInstalled = true
                )
            )
            db.hadithKgDao().insertRawis(
                listOf(
                    KgRawiEntity(
                        databaseId = kgDbId,
                        externalId = "SYN-AJ-101",
                        fullNameArabic = "اسم حديث كي جي الأصلي",
                        arabicNameNormalized = "اسم حديث كي جي الاصلي"
                    ),
                    KgRawiEntity(
                        databaseId = kgDbId,
                        externalId = "KG-ONLY-999",
                        fullNameArabic = "راوي خاص بحديث كي جي",
                        arabicNameNormalized = "راوي خاص بحديث كي جي"
                    )
                )
            )

            val repo = JamiiImportRepository(db)
            val coordinator = JamiiImportCoordinator(repo, JamiiImportParser(), Dispatchers.Unconfined)
            val recordWithKgRef = syntheticNarratorSimple("SYN-AJ-101", "Al-Jamii Isolated", relationTo = "KG-ONLY-999")
            val report = coordinator.importString(
                content = json.encodeToString(listOf(recordWithKgRef)),
                options = JamiiImportOptions(datasetIdentifier = "synthetic-isolation")
            )
            assertEquals(JamiiImportStatus.COMPLETED, report.status)

            // Hadith-KG row with same string ID is completely untouched
            val kgRow = db.hadithKgDao().getRawiByExternalId(kgDbId, "SYN-AJ-101")
            assertNotNull(kgRow)
            assertEquals("اسم حديث كي جي الأصلي", kgRow!!.fullNameArabic)

            // Relation targeting a KG-only ID MUST remain unresolved inside jamii_narrators
            val jamiiRow = repo.getFullNarratorRecord("SYN-AJ-101")!!
            assertNull(jamiiRow.relations.first().relatedNarratorInternalId)
            assertEquals("KG-ONLY-999", jamiiRow.relations.first().relatedJamiiRawiId)
        } finally {
            db.close()
        }
    }
}
