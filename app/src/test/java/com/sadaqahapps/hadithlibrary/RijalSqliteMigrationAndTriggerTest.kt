package com.sadaqahapps.hadithlibrary

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.sadaqahapps.hadithlibrary.data.kg.HadithKgExternalSqliteReader
import com.sadaqahapps.hadithlibrary.data.kg.HadithKgRawiValidator
import com.sadaqahapps.hadithlibrary.data.kg.InstalledKgDatabaseRef
import com.sadaqahapps.hadithlibrary.data.local.rijal.RijalDatabase
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalBiography
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalCritic
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalEvaluation
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalIdentityReview
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalRelationship
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalRights
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalSource
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalSourcePassage
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalTranscriptionReview
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.BiographyVerificationStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.IdentityReviewOutcome
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.PassageVerificationStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.RecordVerificationStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.RelationshipQualifications
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.RelationshipType
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.RightsStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.TranscriptionApprovalStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.repository.RawiLookupResult
import com.sadaqahapps.hadithlibrary.data.local.rijal.repository.RijalSupplementRepository
import com.sadaqahapps.hadithlibrary.data.local.rijal.util.TranscriptionHashUtil
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * Stage 5.1 real SQLite execution test suite running via Robolectric against actual Android
 * SQLite and Room. Executes:
 * - Real schema v1 -> v2 -> v3 migration from exported `schemas/.../1.json` (no mocks)
 * - Real schema v2 -> v3 migration from exported `schemas/.../2.json`
 * - Foreign key, index, trigger, and reopen verification
 * - Direct raw-SQL bypass rejection by SQLite BEFORE INSERT / BEFORE UPDATE triggers
 * - Passage text alteration auto-invalidation via AFTER UPDATE trigger
 * - Rights revocation, conflict, missing, and restoration lifecycle on real SQLite
 * - `HadithKgExternalSqliteReader.rawiExists` and `HadithKgRawiValidator` route audits
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36]) // Keep pinned to 36; Robolectric 4.16.1 does not support API 37
class RijalSqliteMigrationAndTriggerTest {

    private lateinit var context: Context
    private val createdFiles = mutableListOf<File>()
    private val openDatabases = mutableListOf<RijalDatabase>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        openDatabases.forEach { runCatching { it.close() } }
        openDatabases.clear()
        createdFiles.forEach { file ->
            runCatching { file.delete() }
            runCatching { File("${file.path}-wal").delete() }
            runCatching { File("${file.path}-shm").delete() }
        }
        createdFiles.clear()
    }

    private fun newDbFile(prefix: String): File {
        val file = File(context.cacheDir, "${prefix}_${UUID.randomUUID()}.db")
        createdFiles.add(file)
        return file
    }

    private fun resolveSchemaFile(version: Int): File {
        val candidates = listOf(
            File("schemas/com.sadaqahapps.hadithlibrary.data.local.rijal.RijalDatabase/$version.json"),
            File("app/schemas/com.sadaqahapps.hadithlibrary.data.local.rijal.RijalDatabase/$version.json")
        )
        return candidates.firstOrNull { it.exists() }
            ?: throw IllegalStateException("Exported schema $version.json not found in: ${candidates.map { it.absolutePath }}")
    }

    private fun createLegacyDatabaseFromSchemaJson(dbFile: File, version: Int) {
        val schemaJson = Json.parseToJsonElement(resolveSchemaFile(version).readText()).jsonObject
        val dbObj = schemaJson["database"]!!.jsonObject
        val entities = dbObj["entities"]!!.jsonArray
        val setupQueries = dbObj["setupQueries"]!!.jsonArray

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbFile.absolutePath)
                .callback(object : SupportSQLiteOpenHelper.Callback(version) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        for (entityElem in entities) {
                            val entity = entityElem.jsonObject
                            val tableName = entity["tableName"]!!.jsonPrimitive.content
                            val createSql = entity["createSql"]!!.jsonPrimitive.content
                                .replace("\${TABLE_NAME}", tableName)
                            db.execSQL(createSql)

                            entity["indices"]?.jsonArray?.forEach { idxElem ->
                                val idxSql = idxElem.jsonObject["createSql"]!!.jsonPrimitive.content
                                    .replace("\${TABLE_NAME}", tableName)
                                db.execSQL(idxSql)
                            }
                        }
                        for (q in setupQueries) {
                            db.execSQL(q.jsonPrimitive.content)
                        }
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        helper.writableDatabase.close()
        helper.close()
    }

    private fun openRijalDb(dbFile: File): RijalDatabase {
        return Room.databaseBuilder(context, RijalDatabase::class.java, dbFile.absolutePath)
            .addMigrations(RijalDatabase.MIGRATION_1_2, RijalDatabase.MIGRATION_2_3)
            .addCallback(object : androidx.room.RoomDatabase.Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    super.onCreate(db)
                    RijalDatabase.ensureInitialSourcesSeeded(db)
                    com.sadaqahapps.hadithlibrary.data.local.rijal.RijalDatabaseTriggers.installTriggers(db)
                }

                override fun onOpen(db: SupportSQLiteDatabase) {
                    super.onOpen(db)
                    RijalDatabase.ensureInitialSourcesSeeded(db)
                    com.sadaqahapps.hadithlibrary.data.local.rijal.RijalDatabaseTriggers.installTriggers(db)
                }
            })
            .build()
            .also { openDatabases.add(it) }
    }

    private fun makeRepo(db: RijalDatabase, validRawiIds: Set<Long> = setOf(4698L, 14L)): RijalSupplementRepository =
        RijalSupplementRepository(
            rijalDao = db.rijalDao(),
            rawiLookup = { id ->
                when {
                    id <= 0L -> RawiLookupResult.InvalidId(id)
                    id in validRawiIds -> RawiLookupResult.Exists("test-kg")
                    else -> RawiLookupResult.NotFound("absent")
                }
            }
        )

    private fun listTriggers(db: SupportSQLiteDatabase): Set<String> {
        val out = mutableSetOf<String>()
        db.query("SELECT name FROM sqlite_master WHERE type='trigger' ORDER BY name").use { c ->
            while (c.moveToNext()) out.add(c.getString(0))
        }
        return out
    }

    private fun listIndices(db: SupportSQLiteDatabase, table: String): Set<String> {
        val out = mutableSetOf<String>()
        db.query("PRAGMA index_list(`$table`)").use { c ->
            val nameIdx = c.getColumnIndex("name")
            while (c.moveToNext()) out.add(c.getString(nameIdx))
        }
        return out
    }

    private fun querySingleString(db: SupportSQLiteDatabase, sql: String): String? =
        db.query(sql).use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null }

    private fun querySingleInt(db: SupportSQLiteDatabase, sql: String): Int =
        db.query(sql).use { c -> if (c.moveToFirst()) c.getInt(0) else -1 }

    // -------------------------------------------------------------------------
    // 1. Fresh v3 Database Creation & Canonical Seed Integrity
    // -------------------------------------------------------------------------

    @Test
    fun freshV3Database_seedsCanonicalSourcesAsNotCleared_andInstallsAllTriggers() = runBlocking {
        val dbFile = newDbFile("fresh_v3")
        val db = openRijalDb(dbFile)
        val dao = db.rijalDao()
        val sqlite = db.openHelper.writableDatabase

        // 8 canonical sources seeded, all 8 rights rows NOT_CLEARED, 0 scholarly records
        assertEquals(8, dao.getSourceCount())
        assertEquals(8, querySingleInt(sqlite, "SELECT COUNT(*) FROM rijal_rights"))
        val nonNotClearedRights = querySingleInt(sqlite, "SELECT COUNT(*) FROM rijal_rights WHERE apkRedistributionPermission != 'NOT_CLEARED'")
        assertEquals(0, nonNotClearedRights)
        assertEquals(0, querySingleInt(sqlite, "SELECT COUNT(*) FROM rijal_biographies"))
        assertEquals(0, querySingleInt(sqlite, "SELECT COUNT(*) FROM rijal_evaluations"))
        assertEquals(0, querySingleInt(sqlite, "SELECT COUNT(*) FROM rijal_relationships"))
        assertEquals(0, querySingleInt(sqlite, "SELECT COUNT(*) FROM rijal_source_passages"))
        assertEquals(0, querySingleInt(sqlite, "SELECT COUNT(*) FROM rijal_critics"))

        val triggers = listTriggers(sqlite)
        val expectedTriggers = setOf(
            "trg_bio_verify_insert",
            "trg_bio_verify_update",
            "trg_eval_verify_insert",
            "trg_eval_verify_update",
            "trg_rel_verify_insert",
            "trg_rel_verify_update",
            "trg_passage_text_change_invalidates_review"
        )
        assertTrue("Missing triggers: ${expectedTriggers - triggers}", triggers.containsAll(expectedTriggers))
    }

    // -------------------------------------------------------------------------
    // 2. Real SQLite Migration v1 -> v2 -> v3 + Preservation + Reopen
    // -------------------------------------------------------------------------

    @Test
    fun migration1To2To3_preservesAllLegacyRows_demotesUnverified_noFabricatedRefs_andReopensCleanly() = runBlocking {
        val dbFile = newDbFile("mig_v1_to_v3")
        createLegacyDatabaseFromSchemaJson(dbFile, version = 1)

        // Seed realistic legacy v1 rows into ALL 9 tables directly via SQLite
        SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READWRITE).use { raw ->
            raw.execSQL(
                "INSERT INTO rijal_sources (id, workTitleArabic, workTitleTransliteration, authorArabic, copyrightStatus, redistributionPermissionStatus) " +
                    "VALUES (10, 'مصدر تراثي قديم', 'Legacy Source', 'مؤلف قديم', 'PUBLIC_DOMAIN', 'NOT_CLEARED')"
            )
            raw.execSQL(
                "INSERT INTO rijal_rights (id, sourceId, originalWorkCopyright, editionCopyright, digitalScanReuse, transcriptionReuse, databaseStoragePermission, apkRedistributionPermission, commercialDistributionPermission) " +
                    "VALUES (11, 10, 'PUBLIC_DOMAIN', 'UNKNOWN', 'UNKNOWN', 'UNKNOWN', 'PENDING', 'NOT_CLEARED', 'NOT_CLEARED')"
            )
            raw.execSQL(
                "INSERT INTO rijal_source_passages (id, sourceId, rawiId, volume, printedPage, transcribedTextArabic, transcriptionStatus, humanVerificationStatus) " +
                    "VALUES (20, 10, 4698, '10', '5', 'نص قديم محفوظ', 'DRAFT', 'UNVERIFIED')"
            )
            raw.execSQL(
                "INSERT INTO rijal_critics (id, nameArabic, deathYear, identityVerificationStatus) " +
                    "VALUES (30, 'ناقد قديم', 233, 'VERIFIED')"
            )
            raw.execSQL(
                "INSERT INTO rijal_identity_reviews (id, rawiId, candidateSourceEntry, nameComparison, reviewOutcome, reviewer, reviewDateEpochMs) " +
                    "VALUES (40, 4698, 'legacy entry', 'legacy comparison', 'PROBABLE', 'legacy reviewer', 1000)"
            )
            raw.execSQL(
                "INSERT INTO rijal_transcription_reviews (id, sourcePassageId, transcribedText, verificationMethod, reviewer, reviewDateEpochMs, approvalStatus) " +
                    "VALUES (50, 20, 'نص قديم محفوظ', 'AUTO_OCR', 'system', 1000, 'PENDING')"
            )
            // Legacy VERIFIED biography with NULL sourcePassageId
            raw.execSQL(
                "INSERT INTO rijal_biographies (id, rawiId, sourcePassageId, biographyArabic, verificationStatus, createdAtEpochMs) " +
                    "VALUES (60, 4698, NULL, 'سيرة قديمة بلا مصدر', 'VERIFIED', 1000)"
            )
            // Legacy VERIFIED biography WITH passage
            raw.execSQL(
                "INSERT INTO rijal_biographies (id, rawiId, sourcePassageId, biographyArabic, verificationStatus, createdAtEpochMs) " +
                    "VALUES (61, 4698, 20, 'سيرة قديمة بمصدر', 'VERIFIED', 1001)"
            )
            // Legacy PENDING biography (must remain PENDING, never upgraded)
            raw.execSQL(
                "INSERT INTO rijal_biographies (id, rawiId, sourcePassageId, biographyArabic, verificationStatus, createdAtEpochMs) " +
                    "VALUES (62, 4698, NULL, 'سيرة قيد المراجعة', 'PENDING', 1002)"
            )
            // Legacy VERIFIED evaluation
            raw.execSQL(
                "INSERT INTO rijal_evaluations (id, rawiId, evaluationArabic, criticId, sourcePassageId, verificationStatus) " +
                    "VALUES (70, 4698, 'ثقة قديم', 30, 20, 'VERIFIED')"
            )
            // Legacy DISPUTED evaluation (must stay DISPUTED)
            raw.execSQL(
                "INSERT INTO rijal_evaluations (id, rawiId, evaluationArabic, criticId, sourcePassageId, verificationStatus) " +
                    "VALUES (71, 4698, 'قول مختلف فيه', 30, 20, 'DISPUTED')"
            )
            // Legacy VERIFIED relationship
            raw.execSQL(
                "INSERT INTO rijal_relationships (id, firstRawiId, secondRawiId, relationshipType, exactArabicWording, sourcePassageId, verificationStatus) " +
                    "VALUES (80, 4698, 14, 'TEACHER', 'روى عن', 20, 'VERIFIED')"
            )
            // Legacy DISPUTED relationship (must stay DISPUTED)
            raw.execSQL(
                "INSERT INTO rijal_relationships (id, firstRawiId, secondRawiId, relationshipType, exactArabicWording, sourcePassageId, verificationStatus) " +
                    "VALUES (81, 4698, 14, 'TEACHER', 'لم يسمع منه', 20, 'DISPUTED')"
            )
        }

        // Open with Room -> triggers REAL MIGRATION_1_2 and MIGRATION_2_3 + Room schema validation!
        val db = openRijalDb(dbFile)
        val sqlite = db.openHelper.writableDatabase
        val repo = makeRepo(db)

        // All legacy IDs and counts preserved (8 canonical sources + 1 legacy source = 9)
        assertEquals(9, querySingleInt(sqlite, "SELECT COUNT(*) FROM rijal_sources"))
        assertEquals(9, querySingleInt(sqlite, "SELECT COUNT(*) FROM rijal_rights"))
        assertEquals(1, querySingleInt(sqlite, "SELECT COUNT(*) FROM rijal_source_passages WHERE id = 20"))
        assertEquals(1, querySingleInt(sqlite, "SELECT COUNT(*) FROM rijal_critics WHERE id = 30"))
        assertEquals(1, querySingleInt(sqlite, "SELECT COUNT(*) FROM rijal_identity_reviews WHERE id = 40"))
        assertEquals(1, querySingleInt(sqlite, "SELECT COUNT(*) FROM rijal_transcription_reviews WHERE id = 50"))
        assertEquals(3, querySingleInt(sqlite, "SELECT COUNT(*) FROM rijal_biographies"))
        assertEquals(2, querySingleInt(sqlite, "SELECT COUNT(*) FROM rijal_evaluations"))
        assertEquals(2, querySingleInt(sqlite, "SELECT COUNT(*) FROM rijal_relationships"))

        // No fabricated references or hashes
        assertNull(querySingleString(sqlite, "SELECT sourcePassageId FROM rijal_biographies WHERE id = 60"))
        assertNull(querySingleString(sqlite, "SELECT identityReviewId FROM rijal_biographies WHERE id = 60"))
        assertNull(querySingleString(sqlite, "SELECT transcriptionReviewId FROM rijal_biographies WHERE id = 61"))
        assertNull(querySingleString(sqlite, "SELECT reviewedTextSha256 FROM rijal_transcription_reviews WHERE id = 50"))

        // Legacy VERIFIED rows demoted to UNDER_REVIEW; PENDING/DISPUTED never upgraded
        assertEquals("UNDER_REVIEW", querySingleString(sqlite, "SELECT verificationStatus FROM rijal_biographies WHERE id = 60"))
        assertEquals("UNDER_REVIEW", querySingleString(sqlite, "SELECT verificationStatus FROM rijal_biographies WHERE id = 61"))
        assertEquals("PENDING", querySingleString(sqlite, "SELECT verificationStatus FROM rijal_biographies WHERE id = 62"))
        assertEquals("UNDER_REVIEW", querySingleString(sqlite, "SELECT verificationStatus FROM rijal_evaluations WHERE id = 70"))
        assertEquals("DISPUTED", querySingleString(sqlite, "SELECT verificationStatus FROM rijal_evaluations WHERE id = 71"))
        assertEquals("UNDER_REVIEW", querySingleString(sqlite, "SELECT verificationStatus FROM rijal_relationships WHERE id = 80"))
        assertEquals("DISPUTED", querySingleString(sqlite, "SELECT verificationStatus FROM rijal_relationships WHERE id = 81"))

        // Foreign keys and new indices exist
        assertTrue(listIndices(sqlite, "rijal_biographies").contains("index_rijal_biographies_identityReviewId"))
        assertTrue(listIndices(sqlite, "rijal_biographies").contains("index_rijal_biographies_transcriptionReviewId"))
        assertTrue(listIndices(sqlite, "rijal_evaluations").contains("index_rijal_evaluations_identityReviewId"))
        assertTrue(listIndices(sqlite, "rijal_relationships").contains("index_rijal_relationships_firstIdentityReviewId"))
        assertTrue(listIndices(sqlite, "rijal_relationships").contains("index_rijal_relationships_secondIdentityReviewId"))

        // Authoritative reads exclude every legacy record
        assertNull(repo.getSupplementaryNarratorData(4698L) { null })

        // Close and REOPEN migrated database cleanly
        db.close()
        openDatabases.remove(db)
        val reopened = openRijalDb(dbFile)
        assertEquals(3, querySingleInt(reopened.openHelper.writableDatabase, "SELECT COUNT(*) FROM rijal_biographies"))
        assertEquals(7, listTriggers(reopened.openHelper.writableDatabase).size)
        assertNull(makeRepo(reopened).getSupplementaryNarratorData(4698L) { null })
    }

    @Test
    fun migration2To3_demotesVerifiedRowsWithoutTranscriptionHash() = runBlocking {
        val dbFile = newDbFile("mig_v2_to_v3")
        createLegacyDatabaseFromSchemaJson(dbFile, version = 2)

        SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READWRITE).use { raw ->
            raw.execSQL("INSERT INTO rijal_sources (id, workTitleArabic, workTitleTransliteration, authorArabic, copyrightStatus, redistributionPermissionStatus) VALUES (1, 'مصدر', 'Source', 'مؤلف', 'PUBLIC_DOMAIN', 'CLEARED')")
            raw.execSQL("INSERT INTO rijal_rights (id, sourceId, originalWorkCopyright, editionCopyright, digitalScanReuse, transcriptionReuse, databaseStoragePermission, apkRedistributionPermission, commercialDistributionPermission) VALUES (1, 1, 'PUBLIC_DOMAIN', 'PUBLIC_DOMAIN', 'CLEARED', 'CLEARED', 'CLEARED', 'CLEARED', 'CLEARED')")
            raw.execSQL("INSERT INTO rijal_source_passages (id, sourceId, rawiId, transcribedTextArabic, transcriptionStatus, humanVerificationStatus) VALUES (1, 1, 4698, 'نص', 'VERIFIED', 'VERIFIED')")
            raw.execSQL("INSERT INTO rijal_critics (id, nameArabic, identityVerificationStatus) VALUES (1, 'ناقد', 'VERIFIED')")
            raw.execSQL("INSERT INTO rijal_identity_reviews (id, rawiId, candidateSourceEntry, nameComparison, reviewOutcome, reviewer, reviewDateEpochMs) VALUES (1, 4698, 'e1', 'c1', 'VERIFIED', 'r1', 1000)")
            raw.execSQL("INSERT INTO rijal_identity_reviews (id, rawiId, candidateSourceEntry, nameComparison, reviewOutcome, reviewer, reviewDateEpochMs) VALUES (2, 14, 'e2', 'c2', 'VERIFIED', 'r1', 1000)")
            raw.execSQL("INSERT INTO rijal_transcription_reviews (id, sourcePassageId, transcribedText, verificationMethod, reviewer, reviewDateEpochMs, approvalStatus) VALUES (1, 1, 'نص', 'Manual visual check', 'r1', 1000, 'APPROVED')")
            raw.execSQL("INSERT INTO rijal_biographies (id, rawiId, sourcePassageId, identityReviewId, transcriptionReviewId, biographyArabic, verificationStatus, createdAtEpochMs) VALUES (1, 4698, 1, 1, 1, 'سيرة', 'VERIFIED', 1000)")
            raw.execSQL("INSERT INTO rijal_evaluations (id, rawiId, evaluationArabic, criticId, sourcePassageId, identityReviewId, transcriptionReviewId, verificationStatus) VALUES (1, 4698, 'ثقة', 1, 1, 1, 1, 'VERIFIED')")
            raw.execSQL("INSERT INTO rijal_relationships (id, firstRawiId, secondRawiId, relationshipType, exactArabicWording, sourcePassageId, firstIdentityReviewId, secondIdentityReviewId, transcriptionReviewId, verificationStatus) VALUES (1, 4698, 14, 'TEACHER', 'روى عن', 1, 1, 2, 1, 'VERIFIED')")
        }

        val db = openRijalDb(dbFile)
        val sqlite = db.openHelper.writableDatabase
        assertEquals("UNDER_REVIEW", querySingleString(sqlite, "SELECT verificationStatus FROM rijal_biographies WHERE id = 1"))
        assertEquals("UNDER_REVIEW", querySingleString(sqlite, "SELECT verificationStatus FROM rijal_evaluations WHERE id = 1"))
        assertEquals("UNDER_REVIEW", querySingleString(sqlite, "SELECT verificationStatus FROM rijal_relationships WHERE id = 1"))
        assertNull(makeRepo(db).getSupplementaryNarratorData(4698L) { null })
        assertEquals(7, listTriggers(sqlite).size)
    }

    // -------------------------------------------------------------------------
    // 3. Direct Raw-SQL Bypass Prevention via SQLite Triggers
    // -------------------------------------------------------------------------

    @Test
    fun directRawSqlTriggers_blockInvalidVerifiedInsertsAndUpdates() = runBlocking {
        val dbFile = newDbFile("triggers_bypass")
        val db = openRijalDb(dbFile)
        val sqlite = db.openHelper.writableDatabase
        val dao = db.rijalDao()

        val text = "مالك بن أنس إمام دار الهجرة"
        val validHash = TranscriptionHashUtil.computeSha256Hex(text)

        val srcCleared = dao.insertSource(RijalSource(workTitleArabic = "مصدر مرخص", workTitleTransliteration = "Cleared", authorArabic = "مؤلف"))
        dao.insertRights(RijalRights(sourceId = srcCleared, apkRedistributionPermission = RightsStatus.CLEARED.name))

        val srcUncleared = dao.insertSource(RijalSource(workTitleArabic = "مصدر غير مرخص", workTitleTransliteration = "Uncleared", authorArabic = "مؤلف"))
        dao.insertRights(RijalRights(sourceId = srcUncleared, apkRedistributionPermission = RightsStatus.NOT_CLEARED.name))

        val validPassage = dao.insertPassage(
            RijalSourcePassage(sourceId = srcCleared, rawiId = 4698L, transcribedTextArabic = text, humanVerificationStatus = PassageVerificationStatus.VERIFIED.name)
        )
        val unverifiedPassage = dao.insertPassage(
            RijalSourcePassage(sourceId = srcCleared, rawiId = 4698L, transcribedTextArabic = text, humanVerificationStatus = PassageVerificationStatus.UNVERIFIED.name)
        )
        val unclearedPassage = dao.insertPassage(
            RijalSourcePassage(sourceId = srcUncleared, rawiId = 4698L, transcribedTextArabic = text, humanVerificationStatus = PassageVerificationStatus.VERIFIED.name)
        )

        val ir4698 = dao.insertIdentityReview(RijalIdentityReview(rawiId = 4698L, candidateSourceEntry = "e", nameComparison = "c", reviewOutcome = IdentityReviewOutcome.VERIFIED.name, reviewer = "Human"))
        val ir14 = dao.insertIdentityReview(RijalIdentityReview(rawiId = 14L, candidateSourceEntry = "e2", nameComparison = "c2", reviewOutcome = IdentityReviewOutcome.VERIFIED.name, reviewer = "Human"))
        val irBad = dao.insertIdentityReview(RijalIdentityReview(rawiId = 4698L, candidateSourceEntry = "e3", nameComparison = "c3", reviewOutcome = IdentityReviewOutcome.PROBABLE.name, reviewer = "Human"))

        val validTr = dao.insertTranscriptionReview(
            RijalTranscriptionReview(sourcePassageId = validPassage, transcribedText = text, verificationMethod = "Manual visual check", reviewer = "Human", approvalStatus = TranscriptionApprovalStatus.APPROVED.name, reviewedTextSha256 = validHash)
        )
        val noHashTr = dao.insertTranscriptionReview(
            RijalTranscriptionReview(sourcePassageId = validPassage, transcribedText = text, verificationMethod = "Manual visual check", reviewer = "Human", approvalStatus = TranscriptionApprovalStatus.APPROVED.name, reviewedTextSha256 = null)
        )
        val badHexTr = dao.insertTranscriptionReview(
            RijalTranscriptionReview(sourcePassageId = validPassage, transcribedText = text, verificationMethod = "Manual visual check", reviewer = "Human", approvalStatus = TranscriptionApprovalStatus.APPROVED.name, reviewedTextSha256 = "z".repeat(64))
        )
        val unverifiedCritic = dao.insertCritic(RijalCritic(nameArabic = "ناقد غير محقق", identityVerificationStatus = RecordVerificationStatus.PENDING.name))
        val verifiedCritic = dao.insertCritic(RijalCritic(nameArabic = "يحيى بن معين", identityVerificationStatus = RecordVerificationStatus.VERIFIED.name))

        fun assertSqlRejected(label: String, sql: String) {
            try {
                sqlite.execSQL(sql)
                fail("Expected SQLite trigger to reject: $label")
            } catch (_: SQLiteException) {
                // Expected abort
            }
        }

        // Biography bypasses
        assertSqlRejected("bio missing passage", "INSERT INTO rijal_biographies (rawiId, sourcePassageId, identityReviewId, transcriptionReviewId, biographyArabic, verificationStatus, createdAtEpochMs) VALUES (4698, NULL, $ir4698, $validTr, 'text', 'VERIFIED', 1)")
        assertSqlRejected("bio unverified passage", "INSERT INTO rijal_biographies (rawiId, sourcePassageId, identityReviewId, transcriptionReviewId, biographyArabic, verificationStatus, createdAtEpochMs) VALUES (4698, $unverifiedPassage, $ir4698, $validTr, 'text', 'VERIFIED', 1)")
        assertSqlRejected("bio uncleared rights", "INSERT INTO rijal_biographies (rawiId, sourcePassageId, identityReviewId, transcriptionReviewId, biographyArabic, verificationStatus, createdAtEpochMs) VALUES (4698, $unclearedPassage, $ir4698, $validTr, 'text', 'VERIFIED', 1)")
        assertSqlRejected("bio PROBABLE identity", "INSERT INTO rijal_biographies (rawiId, sourcePassageId, identityReviewId, transcriptionReviewId, biographyArabic, verificationStatus, createdAtEpochMs) VALUES (4698, $validPassage, $irBad, $validTr, 'text', 'VERIFIED', 1)")
        assertSqlRejected("bio mismatched identity rawiId", "INSERT INTO rijal_biographies (rawiId, sourcePassageId, identityReviewId, transcriptionReviewId, biographyArabic, verificationStatus, createdAtEpochMs) VALUES (4698, $validPassage, $ir14, $validTr, 'text', 'VERIFIED', 1)")
        assertSqlRejected("bio missing SHA-256 hash", "INSERT INTO rijal_biographies (rawiId, sourcePassageId, identityReviewId, transcriptionReviewId, biographyArabic, verificationStatus, createdAtEpochMs) VALUES (4698, $validPassage, $ir4698, $noHashTr, 'text', 'VERIFIED', 1)")
        assertSqlRejected("bio non-hex SHA-256 hash", "INSERT INTO rijal_biographies (rawiId, sourcePassageId, identityReviewId, transcriptionReviewId, biographyArabic, verificationStatus, createdAtEpochMs) VALUES (4698, $validPassage, $ir4698, $badHexTr, 'text', 'VERIFIED', 1)")
        assertSqlRejected("bio blank Arabic text", "INSERT INTO rijal_biographies (rawiId, sourcePassageId, identityReviewId, transcriptionReviewId, biographyArabic, verificationStatus, createdAtEpochMs) VALUES (4698, $validPassage, $ir4698, $validTr, '   ', 'VERIFIED', 1)")

        // Evaluation bypasses
        assertSqlRejected("eval null critic", "INSERT INTO rijal_evaluations (rawiId, evaluationArabic, criticId, sourcePassageId, identityReviewId, transcriptionReviewId, verificationStatus) VALUES (4698, 'ثقة', NULL, $validPassage, $ir4698, $validTr, 'VERIFIED')")
        assertSqlRejected("eval unverified critic", "INSERT INTO rijal_evaluations (rawiId, evaluationArabic, criticId, sourcePassageId, identityReviewId, transcriptionReviewId, verificationStatus) VALUES (4698, 'ثقة', $unverifiedCritic, $validPassage, $ir4698, $validTr, 'VERIFIED')")
        assertSqlRejected("eval uncleared rights", "INSERT INTO rijal_evaluations (rawiId, evaluationArabic, criticId, sourcePassageId, identityReviewId, transcriptionReviewId, verificationStatus) VALUES (4698, 'ثقة', $verifiedCritic, $unclearedPassage, $ir4698, $validTr, 'VERIFIED')")

        // Relationship bypasses
        assertSqlRejected("rel self link", "INSERT INTO rijal_relationships (firstRawiId, secondRawiId, relationshipType, exactArabicWording, sourcePassageId, firstIdentityReviewId, secondIdentityReviewId, transcriptionReviewId, verificationStatus) VALUES (4698, 4698, 'TEACHER', 'روى عن', $validPassage, $ir4698, $ir4698, $validTr, 'VERIFIED')")
        assertSqlRejected("rel blank wording", "INSERT INTO rijal_relationships (firstRawiId, secondRawiId, relationshipType, exactArabicWording, sourcePassageId, firstIdentityReviewId, secondIdentityReviewId, transcriptionReviewId, verificationStatus) VALUES (4698, 14, 'TEACHER', '  ', $validPassage, $ir4698, $ir14, $validTr, 'VERIFIED')")
        assertSqlRejected("rel unverified second", "INSERT INTO rijal_relationships (firstRawiId, secondRawiId, relationshipType, exactArabicWording, sourcePassageId, firstIdentityReviewId, secondIdentityReviewId, transcriptionReviewId, verificationStatus) VALUES (4698, 14, 'TEACHER', 'روى عن', $validPassage, $ir4698, $irBad, $validTr, 'VERIFIED')")

        // UPDATE bypass: insert valid PENDING bio, then attempt raw UPDATE to VERIFIED with missing review
        val pendingBioId = dao.insertBiography(
            RijalBiography(rawiId = 4698L, sourcePassageId = validPassage, biographyArabic = "قيد المراجعة", verificationStatus = "PENDING")
        )
        assertSqlRejected("bio raw UPDATE to VERIFIED", "UPDATE rijal_biographies SET verificationStatus = 'VERIFIED' WHERE id = $pendingBioId")
    }

    // -------------------------------------------------------------------------
    // 4. Passage Text Alteration Auto-Invalidation + Rights Lifecycle on SQLite
    // -------------------------------------------------------------------------

    @Test
    fun realSqlite_passageTextAlteration_autoDemotesDependentRecordsAndHidesFromUi() = runBlocking {
        val dbFile = newDbFile("text_invalidation")
        val db = openRijalDb(dbFile)
        val sqlite = db.openHelper.writableDatabase
        val dao = db.rijalDao()
        val repo = makeRepo(db)

        val text = "مالك بن أنس بن مالك الأصبحي"
        val src = dao.insertSource(RijalSource(workTitleArabic = "تهذيب التهذيب", workTitleTransliteration = "Tahdhib", authorArabic = "ابن حجر"))
        dao.insertRights(RijalRights(sourceId = src, apkRedistributionPermission = RightsStatus.CLEARED.name))
        val passageId = dao.insertPassage(
            RijalSourcePassage(sourceId = src, rawiId = 4698L, volume = "10", printedPage = "5", digitalPageOrLeaf = "12", transcribedTextArabic = text, humanVerificationStatus = PassageVerificationStatus.VERIFIED.name)
        )
        val trId = dao.insertTranscriptionReview(
            RijalTranscriptionReview(sourcePassageId = passageId, transcribedText = text, verificationMethod = "Manual visual verification against scan", reviewer = "Human", approvalStatus = TranscriptionApprovalStatus.APPROVED.name, reviewedTextSha256 = TranscriptionHashUtil.computeSha256Hex(text), reviewDateEpochMs = 1000L)
        )
        val ir1 = dao.insertIdentityReview(RijalIdentityReview(rawiId = 4698L, candidateSourceEntry = "مالك", nameComparison = "exact", reviewOutcome = IdentityReviewOutcome.VERIFIED.name, reviewer = "Human"))
        val ir2 = dao.insertIdentityReview(RijalIdentityReview(rawiId = 14L, candidateSourceEntry = "نافع", nameComparison = "exact", reviewOutcome = IdentityReviewOutcome.VERIFIED.name, reviewer = "Human"))
        val critic = dao.insertCritic(RijalCritic(nameArabic = "يحيى بن معين", identityVerificationStatus = RecordVerificationStatus.VERIFIED.name))

        val bioId = repo.attachVerifiedBiography(
            RijalBiography(rawiId = 4698L, sourcePassageId = passageId, identityReviewId = ir1, transcriptionReviewId = trId, biographyArabic = text, verificationStatus = BiographyVerificationStatus.VERIFIED.name)
        ).getOrThrow()
        val evalId = repo.recordEvaluation(
            RijalEvaluation(rawiId = 4698L, criticId = critic, sourcePassageId = passageId, identityReviewId = ir1, transcriptionReviewId = trId, evaluationArabic = "ثقة ثبت", verificationStatus = RecordVerificationStatus.VERIFIED.name)
        ).getOrThrow()
        val relId = repo.recordRelationship(
            RijalRelationship(firstRawiId = 4698L, secondRawiId = 14L, relationshipType = RelationshipType.TEACHER.name, exactArabicWording = RelationshipQualifications.SAMIA_MINHU, sourcePassageId = passageId, firstIdentityReviewId = ir1, secondIdentityReviewId = ir2, transcriptionReviewId = trId, verificationStatus = RecordVerificationStatus.VERIFIED.name)
        ).getOrThrow()

        // Positive end-to-end verification on real SQLite
        val initialSupp = repo.getSupplementaryNarratorData(4698L) { if (it == 14L) "نافع" else null }
        assertNotNull(initialSupp)
        assertEquals(1, initialSupp!!.verifiedBiographies.size)
        assertEquals(1, initialSupp.verifiedEvaluations.size)
        assertEquals(1, initialSupp.verifiedTeachers.size)

        // Alter passage text by a single diacritic via direct SQL!
        val alteredText = "مَالِك بن أنس بن مالك الأصبحي"
        sqlite.execSQL("UPDATE rijal_source_passages SET transcribedTextArabic = ? WHERE id = ?", arrayOf<Any>(alteredText, passageId))

        // Verify trigger auto-demoted passage, review, and all 3 dependent records
        assertEquals("UNVERIFIED", querySingleString(sqlite, "SELECT humanVerificationStatus FROM rijal_source_passages WHERE id = $passageId"))
        assertEquals("REVISION_REQUIRED", querySingleString(sqlite, "SELECT approvalStatus FROM rijal_transcription_reviews WHERE id = $trId"))
        assertEquals("UNDER_REVIEW", querySingleString(sqlite, "SELECT verificationStatus FROM rijal_biographies WHERE id = $bioId"))
        assertEquals("UNDER_REVIEW", querySingleString(sqlite, "SELECT verificationStatus FROM rijal_evaluations WHERE id = $evalId"))
        assertEquals("UNDER_REVIEW", querySingleString(sqlite, "SELECT verificationStatus FROM rijal_relationships WHERE id = $relId"))

        // Immediately hidden from authoritative retrieval
        assertNull(repo.getSupplementaryNarratorData(4698L) { null })
    }

    @Test
    fun realSqlite_rightsRevocationConflictMissingAndRestorationLifecycle() = runBlocking {
        val dbFile = newDbFile("rights_lifecycle")
        val db = openRijalDb(dbFile)
        val sqlite = db.openHelper.writableDatabase
        val dao = db.rijalDao()
        val repo = makeRepo(db)

        val text = "مالك بن أنس"
        val src = dao.insertSource(RijalSource(workTitleArabic = "مصدر", workTitleTransliteration = "Src", authorArabic = "مؤلف"))
        val rightsId = dao.insertRights(RijalRights(sourceId = src, apkRedistributionPermission = RightsStatus.CLEARED.name))
        val p = dao.insertPassage(RijalSourcePassage(sourceId = src, rawiId = 4698L, transcribedTextArabic = text, humanVerificationStatus = PassageVerificationStatus.VERIFIED.name))
        val tr = dao.insertTranscriptionReview(RijalTranscriptionReview(sourcePassageId = p, transcribedText = text, verificationMethod = "Manual visual check", reviewer = "Human", approvalStatus = TranscriptionApprovalStatus.APPROVED.name, reviewedTextSha256 = TranscriptionHashUtil.computeSha256Hex(text)))
        val ir = dao.insertIdentityReview(RijalIdentityReview(rawiId = 4698L, candidateSourceEntry = "مالك", nameComparison = "exact", reviewOutcome = IdentityReviewOutcome.VERIFIED.name, reviewer = "Human"))

        assertTrue(
            repo.attachVerifiedBiography(
                RijalBiography(rawiId = 4698L, sourcePassageId = p, identityReviewId = ir, transcriptionReviewId = tr, biographyArabic = text, verificationStatus = BiographyVerificationStatus.VERIFIED.name)
            ).isSuccess
        )

        // 1. CLEARED => visible
        assertNotNull(repo.getSupplementaryNarratorData(4698L) { null })

        // 2. Revoked to NOT_CLEARED => excluded
        sqlite.execSQL("UPDATE rijal_rights SET apkRedistributionPermission = 'NOT_CLEARED' WHERE id = $rightsId")
        assertNull(repo.getSupplementaryNarratorData(4698L) { null })

        // 3. Restored to CLEARED + insert conflicting second row => excluded
        sqlite.execSQL("UPDATE rijal_rights SET apkRedistributionPermission = 'CLEARED' WHERE id = $rightsId")
        assertNotNull(repo.getSupplementaryNarratorData(4698L) { null })
        val conflictRightsId = dao.insertRights(RijalRights(sourceId = src, apkRedistributionPermission = RightsStatus.RESTRICTED.name))
        assertNull(repo.getSupplementaryNarratorData(4698L) { null })

        // 4. Delete ALL rights rows (missing rights) => excluded
        sqlite.execSQL("DELETE FROM rijal_rights WHERE sourceId = $src")
        assertNull(repo.getSupplementaryNarratorData(4698L) { null })
        assertFalse(repo.isDistributable(src))

        // 5. Re-insert single unambiguous CLEARED row => eligible again because all other checks pass
        assertTrue(conflictRightsId > 0)
        dao.insertRights(RijalRights(sourceId = src, apkRedistributionPermission = RightsStatus.CLEARED.name))
        assertTrue(repo.isDistributable(src))
        assertNotNull(repo.getSupplementaryNarratorData(4698L) { null })
    }

    // -------------------------------------------------------------------------
    // 5. HadithKgExternalSqliteReader & HadithKgRawiValidator Route Audit
    // -------------------------------------------------------------------------

    @Test
    fun sqliteReaderRawiExists_handlesValidAbsentInvalidMissingTableMissingColAndCorruptFile() = runBlocking {
        val reader = HadithKgExternalSqliteReader()

        // Valid SQLite DB with rawis table
        val validDb = newDbFile("kg_valid")
        SQLiteDatabase.openDatabase(validDb.absolutePath, null, SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.CREATE_IF_NECESSARY).use { db ->
            db.execSQL("CREATE TABLE rawis (id INTEGER PRIMARY KEY, full_name TEXT)")
            db.execSQL("INSERT INTO rawis (id, full_name) VALUES (4698, 'مالك بن أنس')")
        }
        assertTrue(reader.rawiExists(validDb.absolutePath, "4698") is RawiLookupResult.Exists)
        assertTrue(reader.rawiExists(validDb.absolutePath, "999999") is RawiLookupResult.NotFound)
        assertTrue(reader.rawiExists(validDb.absolutePath, "0") is RawiLookupResult.InvalidId)
        assertTrue(reader.rawiExists(validDb.absolutePath, "-5") is RawiLookupResult.InvalidId)
        assertTrue(reader.rawiExists(validDb.absolutePath, "abc") is RawiLookupResult.InvalidId)

        // Missing rawis table
        val noRawisDb = newDbFile("kg_no_rawis")
        SQLiteDatabase.openDatabase(noRawisDb.absolutePath, null, SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.CREATE_IF_NECESSARY).use { db ->
            db.execSQL("CREATE TABLE other_table (id INTEGER PRIMARY KEY)")
        }
        assertTrue(reader.rawiExists(noRawisDb.absolutePath, "4698") is RawiLookupResult.Unavailable)

        // Missing id column
        val noIdColDb = newDbFile("kg_no_id")
        SQLiteDatabase.openDatabase(noIdColDb.absolutePath, null, SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.CREATE_IF_NECESSARY).use { db ->
            db.execSQL("CREATE TABLE rawis (full_name TEXT)")
        }
        assertTrue(reader.rawiExists(noIdColDb.absolutePath, "4698") is RawiLookupResult.Unavailable)

        // Corrupt non-SQLite file
        val corruptFile = newDbFile("kg_corrupt")
        corruptFile.writeText("not a sqlite database file")
        assertTrue(reader.rawiExists(corruptFile.absolutePath, "4698") is RawiLookupResult.Unavailable)

        // Missing file path
        assertTrue(reader.rawiExists("${corruptFile.absolutePath}.missing", "4698") is RawiLookupResult.Unavailable)
    }

    @Test
    fun rawiValidator_routesAcrossRoomSqliteAndOnline_andFailsClosedOnErrors() = runBlocking {
        // 1. Local Room exists
        val roomValidator = HadithKgRawiValidator(
            installedDatabasesProvider = { listOf(InstalledKgDatabaseRef(1L, "Room KG", "ROOM", null)) },
            localRoomLookup = { _, extId -> extId == "4698" },
            onlineLookup = { throw AssertionError("Online lookup must not be called when Room finds narrator") }
        )
        assertTrue(roomValidator.verifyRawiExists(4698L) is RawiLookupResult.Exists)

        // 2. Local SQLite exists
        val sqliteValidator = HadithKgRawiValidator(
            installedDatabasesProvider = { listOf(InstalledKgDatabaseRef(2L, "Ext KG", "EXTERNAL_SQLITE", "/fake.db")) },
            localSqliteLookup = { _, extId ->
                if (extId == "14") RawiLookupResult.Exists("Ext KG") else RawiLookupResult.NotFound("absent")
            },
            onlineLookup = { throw AssertionError("Online lookup must not be called when SQLite finds narrator") }
        )
        assertTrue(sqliteValidator.verifyRawiExists(14L) is RawiLookupResult.Exists)

        // 3. Fallback to online when absent locally
        val onlineFallbackValidator = HadithKgRawiValidator(
            installedDatabasesProvider = { listOf(InstalledKgDatabaseRef(1L, "Room KG", "ROOM", null)) },
            localRoomLookup = { _, _ -> false },
            onlineLookup = { extId ->
                if (extId == "77") RawiLookupResult.Exists("online") else RawiLookupResult.NotFound("online absent")
            }
        )
        assertTrue(onlineFallbackValidator.verifyRawiExists(77L) is RawiLookupResult.Exists)
        assertTrue(onlineFallbackValidator.verifyRawiExists(88L) is RawiLookupResult.NotFound)

        // 4. Online network error with no local DB => Unavailable
        val offlineNoLocalValidator = HadithKgRawiValidator(
            installedDatabasesProvider = { emptyList() },
            onlineLookup = { throw IOException("No internet") }
        )
        assertTrue(offlineNoLocalValidator.verifyRawiExists(4698L) is RawiLookupResult.Unavailable)

        // 5. Missing remote B-tree index => Unavailable
        val unindexedValidator = HadithKgRawiValidator(
            installedDatabasesProvider = { emptyList() },
            onlineLookup = { RawiLookupResult.Unavailable("Remote rawis.id has no B-tree index") }
        )
        assertTrue(unindexedValidator.verifyRawiExists(4698L) is RawiLookupResult.Unavailable)

        // 6. Mixed: one local DB says NotFound, another local DB errors Unavailable, online Unavailable => Unavailable (fail closed!)
        val mixedFailValidator = HadithKgRawiValidator(
            installedDatabasesProvider = {
                listOf(
                    InstalledKgDatabaseRef(1L, "Room KG", "ROOM", null),
                    InstalledKgDatabaseRef(2L, "Broken SQLite", "EXTERNAL_SQLITE", "/broken.db")
                )
            },
            localRoomLookup = { _, _ -> false },
            localSqliteLookup = { _, _ -> RawiLookupResult.Unavailable("corrupt file") },
            onlineLookup = { RawiLookupResult.Unavailable("offline") }
        )
        assertTrue(mixedFailValidator.verifyRawiExists(4698L) is RawiLookupResult.Unavailable)

        // 7. Single healthy local DB confirms absent + online Unavailable => NotFound
        val localAbsentOfflineValidator = HadithKgRawiValidator(
            installedDatabasesProvider = { listOf(InstalledKgDatabaseRef(1L, "Room KG", "ROOM", null)) },
            localRoomLookup = { _, _ -> false },
            onlineLookup = { RawiLookupResult.Unavailable("offline") }
        )
        assertTrue(localAbsentOfflineValidator.verifyRawiExists(999999L) is RawiLookupResult.NotFound)

        // 8. Invalid IDs rejected immediately
        assertTrue(offlineNoLocalValidator.verifyRawiExists(0L) is RawiLookupResult.InvalidId)
        assertTrue(offlineNoLocalValidator.verifyRawiExists(-10L) is RawiLookupResult.InvalidId)
    }
}
