package com.sadaqahapps.hadithlibrary

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.sadaqahapps.hadithlibrary.data.local.HadithDatabase
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiBiographyEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiCriticEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiImportBatchEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiJarhTadilEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiNarratorAltNameEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiNarratorAttributeEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiNarratorEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiRelationEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiSourceBookEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiTransmissionEvidenceEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiVitalReportEntity
import com.sadaqahapps.hadithlibrary.data.local.model.JamiiAttributeType
import com.sadaqahapps.hadithlibrary.data.local.model.JamiiContentHasher
import com.sadaqahapps.hadithlibrary.data.local.model.JamiiImportStatus
import com.sadaqahapps.hadithlibrary.data.local.model.JamiiNameFormType
import com.sadaqahapps.hadithlibrary.data.local.model.JamiiRelationType
import com.sadaqahapps.hadithlibrary.data.local.model.JamiiVitalReportType
import com.sadaqahapps.hadithlibrary.data.search.ArabicTextNormalizer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class JamiiNarratorFoundationTest {

    private lateinit var context: Context
    private val tempDbFiles = mutableListOf<File>()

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

    @Test
    fun migration5To6_preservesAllLegacyJamiiAndKgRows() = runBlocking {
        val dbName = "jamii_mig_5_6_${UUID.randomUUID()}.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()
        tempDbFiles.add(dbFile)

        val schemaFile = listOf(
            File("schemas/com.sadaqahapps.hadithlibrary.data.local.HadithDatabase/5.json"),
            File("app/schemas/com.sadaqahapps.hadithlibrary.data.local.HadithDatabase/5.json")
        ).first { it.exists() }

        // Create an authentic v5 database directly from Room's exported 5.json schema
        val supportDb = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbFile.absolutePath)
                .callback(object : SupportSQLiteOpenHelper.Callback(5) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        val root = kotlinx.serialization.json.Json.parseToJsonElement(schemaFile.readText())
                        val entities = (root as kotlinx.serialization.json.JsonObject)["database"]!!
                            .let { it as kotlinx.serialization.json.JsonObject }["entities"]!!
                            .let { it as kotlinx.serialization.json.JsonArray }
                        for (entry in entities) {
                            val obj = entry as kotlinx.serialization.json.JsonObject
                            val tableName = obj["tableName"]!!.let { (it as kotlinx.serialization.json.JsonPrimitive).content }
                            val createSql = obj["createSql"]!!.let { (it as kotlinx.serialization.json.JsonPrimitive).content }
                                .replace("\${TABLE_NAME}", tableName)
                            db.execSQL(createSql)
                            val indices = obj["indices"] as? kotlinx.serialization.json.JsonArray
                            indices?.forEach { idx ->
                                val idxSql = (idx as kotlinx.serialization.json.JsonObject)["createSql"]!!
                                    .let { (it as kotlinx.serialization.json.JsonPrimitive).content }
                                    .replace("\${TABLE_NAME}", tableName)
                                db.execSQL(idxSql)
                            }
                        }
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                })
                .build()
        ).writableDatabase

        // Seed v5 legacy rows in both Hadith-KG and Al-Jamii tables
        supportDb.execSQL("INSERT INTO `kg_databases` (`id`, `slug`, `nameEnglish`, `description`, `repositoryUrl`, `authorAttribution`, `licenseInfo`, `storageMode`, `fileSizeBytes`, `isInstalled`, `hadithCount`, `sanadCount`, `rawiCount`, `scholarCount`, `aqwalCount`) VALUES (1, 'kg-test', 'KG', 'desc', 'url', 'auth', 'lic', 'ROOM', 0, 1, 0, 0, 1, 0, 0)")
        supportDb.execSQL("INSERT INTO `kg_rawis` (`id`, `databaseId`, `externalId`, `fullNameArabic`, `arabicNameNormalized`, `isStub`) VALUES (1, 1, '4667', 'عبد الله بن إدريس', 'عبد الله بن ادريس', 0)")
        supportDb.execSQL("INSERT INTO `jamii_narrators` (`id`, `jamiiRawiId`, `fullNameArabic`, `arabicNameNormalized`, `isStub`) VALUES (10, 'AJ-1001', 'مَالِكُ بْنُ أَنَسٍ', 'مالك بن انس', 0)")
        supportDb.execSQL("INSERT INTO `jamii_biographies` (`id`, `narratorInternalId`, `jamiiRawiId`, `sourceBookName`, `authorName`, `biographyArabic`, `sourceContentId`) VALUES (1, 10, 'AJ-1001', 'تهذيب التهذيب', 'ابن حجر', 'نصّ التَّرجمةِ الأوّلُ', 'BIO-1')")
        supportDb.execSQL("INSERT INTO `jamii_vital_reports` (`id`, `narratorInternalId`, `jamiiRawiId`, `reportType`, `reportedYearValue`, `attributionScholarName`, `sourceBookName`, `statementArabic`, `isContradictoryReport`) VALUES (1, 10, 'AJ-1001', 'DEATH', '179', 'البخاري', 'التاريخ الكبير', 'توفي سنة تسع وسبعين ومائة', 0)")
        supportDb.execSQL("INSERT INTO `jamii_jarh_tadil` (`id`, `narratorInternalId`, `jamiiRawiId`, `criticNameArabic`, `statementArabic`, `sourceBookName`) VALUES (1, 10, 'AJ-1001', 'ابن معين', 'ثِقَةٌ ثَبْتٌ', 'الجرح والتعديل')")
        supportDb.execSQL("INSERT INTO `jamii_teacher_student_relations` (`id`, `narratorInternalId`, `jamiiRawiId`, `relatedNameArabic`, `relationType`) VALUES (1, 10, 'AJ-1001', 'نَافِعٌ', 'TEACHER')")
        supportDb.execSQL("INSERT INTO `jamii_transmission_evidence` (`id`, `narratorInternalId`, `jamiiRawiId`, `sourceBookTitle`, `authorName`, `originalContentSnippetArabic`) VALUES (1, 10, 'AJ-1001', 'الموطأ', 'مالك', 'عن نافع عن ابن عمر')")
        supportDb.close()

        // Reopen with Room v6 (executes MIGRATION_5_6 + Room schema identity/table validation!)
        val db = openFreshDb(dbName)
        try {
            val dao = db.jamiiNarratorDao()
            val narrator = dao.getNarratorByRawiId("AJ-1001")
            assertNotNull(narrator)
            assertEquals("مَالِكُ بْنُ أَنَسٍ", narrator!!.fullNameArabic)
            assertEquals(1, dao.getBiographiesForNarrator(10).size)
            assertEquals("نصّ التَّرجمةِ الأوّلُ", dao.getBiographiesForNarrator(10).first().biographyArabic)
            assertEquals(1, dao.getVitalReportsForNarrator(10).size)
            assertEquals(1, dao.getJarhTadilForNarrator(10).size)
            assertEquals(1, dao.getRelationsForNarrator(10).size)
            assertEquals(1, dao.getTransmissionEvidenceForNarrator(10).size)

            // Verify Hadith-KG data is completely untouched
            val kgRawi = db.hadithKgDao().getRawiByExternalId(1L, "4667")
            assertNotNull(kgRawi)
            assertEquals("عبد الله بن إدريس", kgRawi!!.fullNameArabic)
        } finally {
            db.close()
        }
    }

    @Test
    fun incrementalImport_preservesChildrenContradictoryReportsAndDetectsDuplicates() = runBlocking {
        val db = openFreshDb("jamii_foundation_${UUID.randomUUID()}.db")
        try {
            val dao = db.jamiiNarratorDao()

            // 1. Track import batch
            val batchId = dao.insertImportBatch(
                JamiiImportBatchEntity(
                    datasetIdentifier = "al-jamii-test-batch",
                    datasetVersion = "stage1-test",
                    status = JamiiImportStatus.IN_PROGRESS,
                    startedAtEpochMs = 1000L
                )
            )

            // 2. Register source book & critic (deduplicated via deterministic SHA-256 keys)
            val source1 = JamiiSourceBookEntity(
                jamiiSourceId = "SRC-1",
                titleArabic = "تَهْذِيبُ التَّهْذِيبِ",
                titleArabicNormalized = ArabicTextNormalizer.normalizeForSearch("تَهْذِيبُ التَّهْذِيبِ"),
                authorArabic = "ابْنُ حَجَرٍ",
                authorArabicNormalized = ArabicTextNormalizer.normalizeForSearch("ابْنُ حَجَرٍ"),
                sourceKeyHash = JamiiContentHasher.sourceKey("SRC-1", "تَهْذِيبُ التَّهْذِيبِ", "ابْنُ حَجَرٍ", null)
            )
            val source1Id = dao.getOrInsertSourceBook(source1)
            val source1DuplicateId = dao.getOrInsertSourceBook(source1)
            assertEquals(source1Id, source1DuplicateId)

            val critic = JamiiCriticEntity(
                jamiiCriticId = "CR-1",
                nameArabic = "يَحْيَى بْنُ مَعِينٍ",
                nameArabicNormalized = ArabicTextNormalizer.normalizeForSearch("يَحْيَى بْنُ مَعِينٍ"),
                deathYearHijri = 233,
                deathYearRaw = "233",
                criticKeyHash = JamiiContentHasher.criticKey("CR-1", "يَحْيَى بْنُ مَعِينٍ", "233")
            )
            val criticId = dao.getOrInsertCritic(critic)
            assertEquals(criticId, dao.getOrInsertCritic(critic))

            // 3. Insert narrator and child records
            val narratorId = dao.insertNarrator(
                JamiiNarratorEntity(
                    jamiiRawiId = "AJ-42",
                    fullNameArabic = "سُفْيَانُ الثَّوْرِيُّ",
                    arabicNameNormalized = ArabicTextNormalizer.normalizeForSearch("سُفْيَانُ الثَّوْرِيُّ"),
                    sourceDatasetId = "al-jamii-test-batch",
                    importBatchId = batchId
                )
            )

            // Verbatim biography + duplicate attempt
            val bio1Hash = JamiiContentHasher.sha256Hex("BIO", "AJ-42", "SRC-1", "B1", "تَرْجَمَةٌ أُولَى")
            val bio2Hash = JamiiContentHasher.sha256Hex("BIO", "AJ-42", "SRC-2", "B2", "تَرْجَمَةٌ ثَانِيَةٌ")
            val bioResults = dao.insertBiographies(
                listOf(
                    JamiiBiographyEntity(
                        narratorInternalId = narratorId,
                        jamiiRawiId = "AJ-42",
                        sourceBookName = "تَهْذِيبُ التَّهْذِيبِ",
                        authorName = "ابْنُ حَجَرٍ",
                        volumeNumber = "4",
                        pageNumber = "111",
                        biographyArabic = "تَرْجَمَةٌ أُولَى",
                        sourceContentId = "B1",
                        sourceBookId = source1Id,
                        contentHash = bio1Hash,
                        importBatchId = batchId
                    ),
                    JamiiBiographyEntity(
                        narratorInternalId = narratorId,
                        jamiiRawiId = "AJ-42",
                        sourceBookName = "تَهْذِيبُ التَّهْذِيبِ",
                        authorName = "ابْنُ حَجَرٍ",
                        volumeNumber = "4",
                        pageNumber = "111",
                        biographyArabic = "تَرْجَمَةٌ أُولَى",
                        sourceContentId = "B1",
                        sourceBookId = source1Id,
                        contentHash = bio1Hash,
                        importBatchId = batchId
                    ),
                    JamiiBiographyEntity(
                        narratorInternalId = narratorId,
                        jamiiRawiId = "AJ-42",
                        sourceBookName = "الطَّبَقَاتُ",
                        authorName = "ابْنُ سَعْدٍ",
                        biographyArabic = "تَرْجَمَةٌ ثَانِيَةٌ",
                        sourceContentId = "B2",
                        contentHash = bio2Hash,
                        importBatchId = batchId
                    )
                )
            )
            assertEquals(2, bioResults.count { it != -1L })
            assertEquals(1, bioResults.count { it == -1L })

            // Contradictory birth/death reports preserved side-by-side
            dao.insertVitalReports(
                listOf(
                    JamiiVitalReportEntity(
                        narratorInternalId = narratorId,
                        jamiiRawiId = "AJ-42",
                        reportType = JamiiVitalReportType.BIRTH,
                        reportedYearValue = "97",
                        reportedYearHijriNumeric = 97,
                        attributionScholarName = "Scholar A",
                        sourceBookName = "Source A",
                        statementArabic = "وُلِدَ سَنَةَ ٩٧",
                        isContradictoryReport = true,
                        sourceBookId = source1Id,
                        criticId = criticId,
                        contentHash = JamiiContentHasher.sha256Hex("VITAL", "BIRTH", "97", "A"),
                        importBatchId = batchId
                    ),
                    JamiiVitalReportEntity(
                        narratorInternalId = narratorId,
                        jamiiRawiId = "AJ-42",
                        reportType = JamiiVitalReportType.BIRTH,
                        reportedYearValue = "95",
                        reportedYearHijriNumeric = 95,
                        attributionScholarName = "Scholar B",
                        sourceBookName = "Source B",
                        statementArabic = "وُلِدَ سَنَةَ ٩٥",
                        isContradictoryReport = true,
                        contentHash = JamiiContentHasher.sha256Hex("VITAL", "BIRTH", "95", "B"),
                        importBatchId = batchId
                    )
                )
            )

            // Alternative name, attribute, evaluation, relation, evidence
            dao.insertAlternativeNames(
                listOf(
                    JamiiNarratorAltNameEntity(
                        narratorInternalId = narratorId,
                        jamiiRawiId = "AJ-42",
                        nameArabic = "أَبُو عَبْدِ اللَّهِ الثَّوْرِيُّ",
                        nameArabicNormalized = ArabicTextNormalizer.normalizeForSearch("أَبُو عَبْدِ اللَّهِ الثَّوْرِيُّ"),
                        nameEnglish = "Abu Abdillah al-Thawri",
                        nameFormType = JamiiNameFormType.KUNYAH,
                        sourceBookId = source1Id,
                        contentHash = JamiiContentHasher.sha256Hex("ALT", "AJ-42", "أَبُو عَبْدِ اللَّهِ الثَّوْرِيُّ"),
                        importBatchId = batchId
                    )
                )
            )
            dao.insertAttributes(
                listOf(
                    JamiiNarratorAttributeEntity(
                        narratorInternalId = narratorId,
                        jamiiRawiId = "AJ-42",
                        attributeType = JamiiAttributeType.LOCATION,
                        valueArabic = "الْكُوفَةُ",
                        valueArabicNormalized = ArabicTextNormalizer.normalizeForSearch("الْكُوفَةُ"),
                        sourceBookId = source1Id,
                        contentHash = JamiiContentHasher.sha256Hex("ATTR", "LOC", "الْكُوفَةُ"),
                        importBatchId = batchId
                    ),
                    JamiiNarratorAttributeEntity(
                        narratorInternalId = narratorId,
                        jamiiRawiId = "AJ-42",
                        attributeType = JamiiAttributeType.GENERATION,
                        valueArabic = "الثَّابِتَةُ السَّابِعَةُ",
                        valueArabicNormalized = ArabicTextNormalizer.normalizeForSearch("الثَّابِتَةُ السَّابِعَةُ"),
                        sourceBookId = source1Id,
                        contentHash = JamiiContentHasher.sha256Hex("ATTR", "GEN", "7"),
                        importBatchId = batchId
                    )
                )
            )
            dao.insertJarhTadil(
                listOf(
                    JamiiJarhTadilEntity(
                        narratorInternalId = narratorId,
                        jamiiRawiId = "AJ-42",
                        criticNameArabic = "يَحْيَى بْنُ مَعِينٍ",
                        evaluationCategory = "ثقة",
                        statementArabic = "ثِقَةٌ إِمَامٌ",
                        sourceBookName = "تَهْذِيبُ التَّهْذِيبِ",
                        criticId = criticId,
                        sourceBookId = source1Id,
                        contentHash = JamiiContentHasher.sha256Hex("JT", "AJ-42", "CR-1", "ثِقَةٌ إِمَامٌ"),
                        importBatchId = batchId
                    )
                )
            )
            dao.insertRelations(
                listOf(
                    JamiiRelationEntity(
                        narratorInternalId = narratorId,
                        jamiiRawiId = "AJ-42",
                        relatedNameArabic = "الْأَعْمَشُ",
                        relationType = JamiiRelationType.TEACHER,
                        sourceBookId = source1Id,
                        contentHash = JamiiContentHasher.sha256Hex("REL", "AJ-42", "TEACHER", "الْأَعْمَشُ"),
                        importBatchId = batchId
                    )
                )
            )
            dao.insertTransmissionEvidence(
                listOf(
                    JamiiTransmissionEvidenceEntity(
                        narratorInternalId = narratorId,
                        jamiiRawiId = "AJ-42",
                        sourceBookTitle = "تَهْذِيبُ التَّهْذِيبِ",
                        authorName = "ابْنُ حَجَرٍ",
                        sourceBookId = source1Id,
                        originalContentSnippetArabic = "حَدَّثَنَا سُفْيَانُ",
                        contentHash = JamiiContentHasher.sha256Hex("EV", "AJ-42", "حَدَّثَنَا سُفْيَانُ"),
                        importBatchId = batchId
                    )
                )
            )

            // 4. Incremental upsert MUST NOT cascade-delete any child rows!
            val updatedId = dao.upsertNarratorPreservingChildren(
                JamiiNarratorEntity(
                    jamiiRawiId = "AJ-42",
                    fullNameArabic = "سُفْيَانُ الثَّوْرِيُّ",
                    arabicNameNormalized = ArabicTextNormalizer.normalizeForSearch("سُفْيَانُ الثَّوْرِيُّ"),
                    nameEnglish = "Sufyan al-Thawri",
                    updatedAtEpochMs = 2000L
                )
            )
            assertEquals(narratorId, updatedId)

            val fullRecord = dao.getFullNarratorRecord("AJ-42")
            assertNotNull(fullRecord)
            assertEquals("Sufyan al-Thawri", fullRecord!!.narrator.nameEnglish)
            assertEquals(2, fullRecord.biographies.size)
            assertEquals(2, fullRecord.vitalReports.size)
            assertEquals(1, fullRecord.alternativeNames.size)
            assertEquals(2, fullRecord.attributes.size)
            assertEquals(1, fullRecord.jarhTadilStatements.size)
            assertEquals(1, fullRecord.relations.size)
            assertEquals(1, fullRecord.transmissionEvidence.size)

            // 5. Search finds narrator via alternative name & pagination/Flow work
            val searchByAlt = dao.searchNarrators("al-Thawri")
            assertEquals(1, searchByAlt.size)
            assertEquals("AJ-42", searchByAlt.first().jamiiRawiId)
            assertEquals(1, dao.observeNarratorCount().first())
            assertEquals(1, dao.getNarratorsPage(limit = 50, offset = 0).size)
            assertTrue(dao.getJarhTadilByCritic(criticId).size == 1)
        } finally {
            db.close()
        }
    }
}
