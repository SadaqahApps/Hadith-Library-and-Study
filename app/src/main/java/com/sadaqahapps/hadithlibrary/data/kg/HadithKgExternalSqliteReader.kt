package com.sadaqahapps.hadithlibrary.data.kg

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.sadaqahapps.hadithlibrary.data.local.model.AdditionalCollectionReference
import com.sadaqahapps.hadithlibrary.data.local.model.AqwalDisplayItem
import com.sadaqahapps.hadithlibrary.data.local.model.AssociatedHadithSanadItem
import com.sadaqahapps.hadithlibrary.data.local.model.HadithReferenceInfo
import com.sadaqahapps.hadithlibrary.data.local.model.KgHadithSummary
import com.sadaqahapps.hadithlibrary.data.local.model.KgHadithWithSanads
import com.sadaqahapps.hadithlibrary.data.local.model.NarratorFullProfile
import com.sadaqahapps.hadithlibrary.data.local.model.NarratorRelationItem
import com.sadaqahapps.hadithlibrary.data.local.model.NarratorSummaryItem
import com.sadaqahapps.hadithlibrary.data.local.model.SanadChainDetail
import com.sadaqahapps.hadithlibrary.data.local.model.SanadNarratorLink
import com.sadaqahapps.hadithlibrary.data.local.model.SanadSummaryItem
import com.sadaqahapps.hadithlibrary.data.local.model.SchemaTableInfo
import com.sadaqahapps.hadithlibrary.data.search.ArabicTextNormalizer
import com.sadaqahapps.hadithlibrary.data.search.MultilingualHadithQueryEngine
import com.sadaqahapps.hadithlibrary.data.search.MultilingualQueryPlan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class DiscoveredSchemaSummary(
    val tables: List<DiscoveredTable> = emptyList(),
    val metaEntries: List<Pair<String, String>> = emptyList()
)

@Serializable
data class DiscoveredTable(
    val name: String,
    val rowCount: Long,
    val columns: List<String>
)

data class IndexAuditResult(
    val tableName: String,
    val columnName: String,
    val alreadyExisted: Boolean,
    val created: Boolean,
    val indexName: String?,
    val note: String
)

data class KgDatabaseCounts(
    val hadithCount: Int,
    val sanadCount: Int,
    val rawiCount: Int,
    val scholarCount: Int,
    val aqwalCount: Int,
    val schemaSummaryJson: String,
    val sanadRawisRawiIndexName: String? = null
)

private data class ResolvedSchema(
    val allTables: Map<String, Set<String>>,
    val hadithsTable: String?,
    val collectionsTable: String?,
    val sanadsTable: String?,
    val sanadRawisTable: String?,
    val rawisTable: String?,
    val scholarsTable: String?,
    val aqwalTable: String?,
    val relationsTable: String?
)

/**
 * Schema-adaptive read-only SQLite reader for actual `hadith-kg.db` files
 * (from https://huggingface.co/datasets/EmadJumaah/hadith-kg) without duplicating
 * gigabyte-scale datasets into Room. Preserves original Arabic records, exact `pos`
 * ordering, stub flags, and any extra columns found in the file.
 */
class HadithKgExternalSqliteReader {

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Verifies `sanad_rawis.rawi_id` exists on the working SQLite copy and inspects existing
     * indexes before creating `idx_sanad_rawis_rawi`. Never modifies any untouched original copy.
     */
    suspend fun ensureSanadRawisRawiIndex(dbPath: String): IndexAuditResult = withContext(Dispatchers.IO) {
        val file = File(dbPath)
        if (!file.exists() || !file.canWrite()) {
            return@withContext IndexAuditResult(
                tableName = "sanad_rawis",
                columnName = "rawi_id",
                alreadyExisted = false,
                created = false,
                indexName = null,
                note = "Working SQLite copy is missing or not writable."
            )
        }
        runCatching {
            SQLiteDatabase.openDatabase(dbPath, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
                val schema = resolveSchema(db)
                val srTable = schema.sanadRawisTable ?: return@use IndexAuditResult(
                    tableName = "sanad_rawis",
                    columnName = "rawi_id",
                    alreadyExisted = false,
                    created = false,
                    indexName = null,
                    note = "Table sanad_rawis not found in database schema."
                )
                val srCols = schema.allTables[srTable].orEmpty()
                val rawiCol = pickCol(srCols, "rawi_id", "narrator_id", "rawis_id")
                    ?: return@use IndexAuditResult(
                        tableName = srTable,
                        columnName = "rawi_id",
                        alreadyExisted = false,
                        created = false,
                        indexName = null,
                        note = "Column rawi_id not found on $srTable."
                    )

                val existingIndex = findLeadingColumnIndexName(db, srTable, rawiCol)
                if (existingIndex != null) {
                    return@use IndexAuditResult(
                        tableName = srTable,
                        columnName = rawiCol,
                        alreadyExisted = true,
                        created = false,
                        indexName = existingIndex,
                        note = "Existing index $existingIndex already covers $srTable($rawiCol)."
                    )
                }

                val targetIndexName = "idx_${srTable}_${rawiCol}"
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS ${quoteIdent(targetIndexName)} ON ${quoteIdent(srTable)} (${quoteIdent(rawiCol)})"
                )
                IndexAuditResult(
                    tableName = srTable,
                    columnName = rawiCol,
                    alreadyExisted = false,
                    created = true,
                    indexName = targetIndexName,
                    note = "Created index $targetIndexName on working copy for $srTable($rawiCol)."
                )
            }
        }.getOrElse { err ->
            IndexAuditResult(
                tableName = "sanad_rawis",
                columnName = "rawi_id",
                alreadyExisted = false,
                created = false,
                indexName = null,
                note = "Index audit/creation failed: ${err.localizedMessage ?: err.javaClass.simpleName}"
            )
        }
    }

    suspend fun inspectAndCount(
        dbPath: String,
        indexAudit: IndexAuditResult? = null
    ): KgDatabaseCounts = withContext(Dispatchers.IO) {
        val file = File(dbPath)
        require(file.exists() && file.canRead()) { "SQLite file is missing or unreadable." }

        SQLiteDatabase.openDatabase(dbPath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            val schema = resolveSchema(db)
            val discoveredTables = mutableListOf<DiscoveredTable>()
            schema.allTables.keys.sorted().forEach { tableName ->
                val count = queryCount(db, tableName)
                val cols = schema.allTables[tableName]?.toList().orEmpty()
                discoveredTables.add(DiscoveredTable(tableName, count, cols))
            }

            val metaEntries = readMetaEntries(db, schema.allTables).toMutableList()
            val srAudit = indexAudit ?: schema.sanadRawisTable?.let { srTable ->
                val srCols = schema.allTables[srTable].orEmpty()
                val rawiCol = pickCol(srCols, "rawi_id", "narrator_id", "rawis_id")
                val existing = rawiCol?.let { findLeadingColumnIndexName(db, srTable, it) }
                if (existing != null) {
                    IndexAuditResult(srTable, rawiCol, alreadyExisted = true, created = false, indexName = existing, note = "Verified existing index $existing.")
                } else {
                    IndexAuditResult(srTable, rawiCol ?: "rawi_id", alreadyExisted = false, created = false, indexName = null, note = "No leading index on $srTable.rawi_id.")
                }
            }
            if (srAudit != null) {
                metaEntries.add("${srAudit.tableName}.${srAudit.columnName}_index" to srAudit.note)
            }
            val rawiCols = schema.rawisTable?.let { schema.allTables[it] }.orEmpty()
            val tarjamaCol = pickCol(rawiCols, "biography", "bio", "bio_ar", "tarjama", "description", "notes")
            val aqwalCols = schema.aqwalTable?.let { schema.allTables[it] }.orEmpty()
            val aqwalSourceCol = pickCol(aqwalCols, "source", "source_ref", "reference", "book", "ref")
            metaEntries.add("narrator_tarjama_column" to (tarjamaCol ?: "absent in source"))
            metaEntries.add("narrator_relations_table" to (schema.relationsTable ?: "absent in source"))
            metaEntries.add("aqwal_source_ref_column" to (aqwalSourceCol ?: "absent in source"))
            metaEntries.add("alem_rawi_fk" to "none — alems.id and rawis.id are independent namespaces")
            metaEntries.add("aqwal_citation_columns" to (aqwalSourceCol ?: "absent in source"))

            val summaryJson = json.encodeToString(
                DiscoveredSchemaSummary(
                    tables = discoveredTables,
                    metaEntries = metaEntries
                )
            )

            KgDatabaseCounts(
                hadithCount = schema.hadithsTable?.let { queryCount(db, it).coerceAtMost(Int.MAX_VALUE.toLong()).toInt() } ?: 0,
                sanadCount = schema.sanadsTable?.let { queryCount(db, it).coerceAtMost(Int.MAX_VALUE.toLong()).toInt() } ?: 0,
                rawiCount = schema.rawisTable?.let { queryCount(db, it).coerceAtMost(Int.MAX_VALUE.toLong()).toInt() } ?: 0,
                scholarCount = schema.scholarsTable?.let { queryCount(db, it).coerceAtMost(Int.MAX_VALUE.toLong()).toInt() } ?: 0,
                aqwalCount = schema.aqwalTable?.let { queryCount(db, it).coerceAtMost(Int.MAX_VALUE.toLong()).toInt() } ?: 0,
                schemaSummaryJson = summaryJson,
                sanadRawisRawiIndexName = srAudit?.indexName
            )
        }
    }

    suspend fun searchHadiths(
        dbPath: String,
        databaseId: Long,
        query: String,
        limit: Int = 40,
        offset: Int = 0
    ): List<KgHadithSummary> = withContext(Dispatchers.IO) {
        if (!File(dbPath).exists()) return@withContext emptyList()
        SQLiteDatabase.openDatabase(dbPath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            val schema = resolveSchema(db)
            val hTable = schema.hadithsTable ?: return@use emptyList()
            val hCols = schema.allTables[hTable].orEmpty()

            val idCol = pickCol(hCols, "id", "hadith_id", "uid") ?: "rowid"
            val nassCol = pickCol(hCols, "nass")
            val matnStartCol = pickCol(hCols, "matn_start")
            val matnEndCol = pickCol(hCols, "matn_end")
            val tarafCol = pickCol(hCols, "taraf_nass")
            val legacyTextCol = if (nassCol == null) {
                pickCol(hCols, "matn", "text_ar", "arabic_text", "hadith_text", "text", "body", "content")
            } else null
            val searchTextCol = nassCol ?: legacyTextCol ?: tarafCol ?: return@use emptyList()

            val matnEnCol = pickCol(hCols, "matn_en", "english_text", "translation_en", "text_en")
            val numCol = pickCol(hCols, "hadith_number", "number", "num", "hadith_no", "ref_no", "no_inbook")
            val gradeCol = if (nassCol != null) {
                pickCol(hCols, "grade", "grading", "hukm", "hukum", "matn", "ruling", "status")
            } else {
                pickCol(hCols, "grade", "grading", "hukm", "hukum", "ruling", "status")
            }
            val collIdCol = pickCol(hCols, "collection_id", "book_id", "source_id")
            val collNameCol = pickCol(hCols, "collection_name", "collection", "book_name", "source")

            val trimmed = query.trim()
            val whereClause: String
            val args: Array<String>
            if (trimmed.isEmpty()) {
                whereClause = ""
                args = arrayOf(limit.toString(), offset.toString())
            } else {
                val pattern = "%$trimmed%"
                val conditions = mutableListOf<String>()
                val condArgs = mutableListOf<String>()
                conditions.add("CAST(${quoteIdent(idCol)} AS TEXT) LIKE ?")
                condArgs.add(pattern)
                conditions.add("${quoteIdent(searchTextCol)} LIKE ?")
                condArgs.add(pattern)
                if (tarafCol != null && tarafCol != searchTextCol) {
                    conditions.add("COALESCE(${quoteIdent(tarafCol)}, '') LIKE ?")
                    condArgs.add(pattern)
                }
                if (matnEnCol != null) {
                    conditions.add("COALESCE(${quoteIdent(matnEnCol)}, '') LIKE ?")
                    condArgs.add(pattern)
                }
                if (numCol != null) {
                    conditions.add("COALESCE(CAST(${quoteIdent(numCol)} AS TEXT), '') LIKE ?")
                    condArgs.add(pattern)
                }
                whereClause = "WHERE " + conditions.joinToString(" OR ")
                condArgs.add(limit.toString())
                condArgs.add(offset.toString())
                args = condArgs.toTypedArray()
            }

            val collectionMap = loadCollectionNames(db, schema)
            val sql = "SELECT * FROM ${quoteIdent(hTable)} $whereClause LIMIT ? OFFSET ?"
            val results = mutableListOf<KgHadithSummary>()

            db.rawQuery(sql, args).use { cursor ->
                while (cursor.moveToNext()) {
                    val row = cursorToMap(cursor)
                    val extId = row[idCol]?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                    val collId = collIdCol?.let { row[it]?.trim()?.takeIf { s -> s.isNotEmpty() } }
                    val collName = collNameCol?.let { row[it]?.trim()?.takeIf { s -> s.isNotEmpty() } }
                        ?: collId?.let { collectionMap[it] }
                    val matnText = extractHadithMatnText(
                        row = row,
                        nassCol = nassCol,
                        matnStartCol = matnStartCol,
                        matnEndCol = matnEndCol,
                        tarafCol = tarafCol,
                        legacyTextCol = legacyTextCol
                    )
                    val chainStats = countSanadsForHadith(db, schema, extId)
                    results.add(
                        KgHadithSummary(
                            databaseId = databaseId,
                            hadithExternalId = extId,
                            collectionArabic = collName,
                            collectionEnglish = null,
                            hadithNumber = numCol?.let { row[it]?.trim()?.takeIf { s -> s.isNotEmpty() } },
                            matnArabic = matnText,
                            matnEnglish = matnEnCol?.let { row[it]?.trim()?.takeIf { s -> s.isNotEmpty() } },
                            hadithGrading = gradeCol?.let { row[it]?.trim()?.takeIf { s -> s.isNotEmpty() } },
                            sanadCount = chainStats.first,
                            primaryChainLength = chainStats.second
                        )
                    )
                }
            }
            results
        }
    }

    suspend fun getHadithWithSanads(
        dbPath: String,
        databaseId: Long,
        hadithExternalId: String
    ): KgHadithWithSanads? = withContext(Dispatchers.IO) {
        if (!File(dbPath).exists()) return@withContext null
        SQLiteDatabase.openDatabase(dbPath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            val schema = resolveSchema(db)
            val hTable = schema.hadithsTable ?: return@use null
            val hCols = schema.allTables[hTable].orEmpty()

            val idCol = pickCol(hCols, "id", "hadith_id", "uid") ?: "rowid"
            val nassCol = pickCol(hCols, "nass")
            val matnStartCol = pickCol(hCols, "matn_start")
            val matnEndCol = pickCol(hCols, "matn_end")
            val tarafCol = pickCol(hCols, "taraf_nass")
            val legacyTextCol = if (nassCol == null) {
                pickCol(hCols, "matn", "text_ar", "arabic_text", "hadith_text", "text", "body", "content")
            } else null
            if (nassCol == null && legacyTextCol == null && tarafCol == null) return@use null

            val matnEnCol = pickCol(hCols, "matn_en", "english_text", "translation_en", "text_en")
            val numCol = pickCol(hCols, "hadith_number", "number", "num", "hadith_no", "ref_no", "no_inbook")
            val gradeCol = if (nassCol != null) {
                pickCol(hCols, "grade", "grading", "hukm", "hukum", "matn", "ruling", "status")
            } else {
                pickCol(hCols, "grade", "grading", "hukm", "hukum", "ruling", "status")
            }
            val gradeScholarCol = pickCol(hCols, "grade_scholar", "grading_scholar", "muhaddith", "ruling_by")
            val gradeSourceCol = pickCol(hCols, "grade_source", "grading_source", "ruling_source")
            val bookCol = pickCol(hCols, "book_title", "chapter", "bab", "kitab")
            val collIdCol = pickCol(hCols, "collection_id", "book_id", "source_id")
            val collNameCol = pickCol(hCols, "collection_name", "collection", "book_name", "source")

            val sql = "SELECT * FROM ${quoteIdent(hTable)} WHERE CAST(${quoteIdent(idCol)} AS TEXT) = ? LIMIT 1"
            val hadithRow = db.rawQuery(sql, arrayOf(hadithExternalId)).use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                cursorToMap(cursor)
            } ?: return@use null

            val collectionMap = loadCollectionNames(db, schema)
            val collName = collNameCol?.let { hadithRow[it]?.trim()?.takeIf { s -> s.isNotEmpty() } }
                ?: collIdCol?.let { id -> hadithRow[id]?.let { collectionMap[it] } }

            val chains = loadSanadsForHadith(db, schema, databaseId, hadithExternalId)
            val matnArabic = extractHadithMatnText(
                row = hadithRow,
                nassCol = nassCol,
                matnStartCol = matnStartCol,
                matnEndCol = matnEndCol,
                tarafCol = tarafCol,
                legacyTextCol = legacyTextCol
            )

            KgHadithWithSanads(
                databaseId = databaseId,
                hadithExternalId = hadithExternalId,
                collectionArabic = collName,
                collectionEnglish = null,
                hadithNumber = numCol?.let { hadithRow[it]?.trim()?.takeIf { s -> s.isNotEmpty() } },
                bookTitle = bookCol?.let { hadithRow[it]?.trim()?.takeIf { s -> s.isNotEmpty() } },
                chapterTitle = pickCol(hCols, "chapter_title", "chapter", "bab")?.let { hadithRow[it]?.trim()?.takeIf { s -> s.isNotEmpty() } },
                matnArabic = matnArabic,
                matnEnglish = matnEnCol?.let { hadithRow[it]?.trim()?.takeIf { s -> s.isNotEmpty() } },
                hadithGrading = gradeCol?.let { hadithRow[it]?.trim()?.takeIf { s -> s.isNotEmpty() } },
                hadithGradingScholar = gradeScholarCol?.let { hadithRow[it]?.trim()?.takeIf { s -> s.isNotEmpty() } },
                hadithGradingSource = gradeSourceCol?.let { hadithRow[it]?.trim()?.takeIf { s -> s.isNotEmpty() } },
                sourceReference = pickCol(hCols, "source_ref", "reference", "ref", "takhrij", "url")?.let { hadithRow[it]?.trim()?.takeIf { s -> s.isNotEmpty() } },
                chains = chains
            )
        }
    }

    suspend fun getNarratorProfile(
        dbPath: String,
        databaseId: Long,
        rawiExternalId: String,
        fallbackNameArabic: String = ""
    ): NarratorFullProfile? = withContext(Dispatchers.IO) {
        if (!NarratorIdentityGuards.isValidSourceIdentifier(rawiExternalId)) {
            return@withContext NarratorFullProfile(
                databaseId = databaseId,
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
                    sourceLabel = "local hadith-kg.db"
                ),
                sourceAttribution = OFFLINE_SOURCE_ATTRIBUTION
            )
        }
        if (!File(dbPath).exists()) return@withContext null
        SQLiteDatabase.openDatabase(dbPath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            val schema = resolveSchema(db)
            val rTable = schema.rawisTable ?: return@use null
            val rCols = schema.allTables[rTable].orEmpty()

            val idCol = pickCol(rCols, "id", "rawi_id", "narrator_id", "uid") ?: "rowid"
            val row = db.rawQuery(
                "SELECT * FROM ${quoteIdent(rTable)} WHERE CAST(${quoteIdent(idCol)} AS TEXT) = ? LIMIT 1",
                arrayOf(rawiExternalId)
            ).use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                cursorToMap(cursor)
            } ?: return@use null

            val mappedKeys = mutableSetOf(idCol)
            fun take(vararg candidates: String): String? {
                for (candidate in candidates) {
                    val col = pickCol(rCols, candidate) ?: continue
                    val value = row[col]?.trim()?.takeIf { it.isNotEmpty() }
                    if (value != null) {
                        mappedKeys.add(col)
                        return value
                    }
                }
                return null
            }

            val fullNameAr = take("full_name", "name_ar", "arabic_name", "name", "display_name", "title")
                ?: "Unknown narrator (#$rawiExternalId)"
            val nameEn = take("name_en", "english_name", "transliteration")
            val altNames = take("alt_names", "alternative_names", "aliases", "nickname", "nick_name", "laqab", "shuhra", "fame_name")
            val kunyah = take("kunyah", "kunya", "kunya_ar")
            val lineage = take("nasab", "lineage", "nisba", "nisbah", "full_lineage")
            val birthDate = NarratorIdentityGuards.sanitizeRecordedYear(
                take("birth_date", "birth_year_raw", "birth_year", "born", "birth")
            )
            val deathDate = NarratorIdentityGuards.sanitizeRecordedYear(
                take("death_date", "death_year_raw", "death_year", "died", "death")
            )
            val tabaqa = take("tabaka", "tabaqa", "tabaqah", "generation", "tier")
            val places = listOfNotNull(
                take("places", "location", "iqama", "city", "region", "country", "countries", "cities"),
                take("death_place")?.let { "Died: $it" }
            ).distinct().joinToString(" · ").takeIf { it.isNotBlank() }
            val bioAr = take("biography", "bio", "bio_ar", "tarjama", "description", "notes")
            val bioEn = take("biography_en", "bio_en", "description_en")
            val familyInfo = take("family", "family_info", "relatives", "relations")
            val grade = take("grade", "grading", "rank", "rank_label", "reliability", "status", "jarh_tadil")
            val tadlis = take("has_tadlis", "tadlis", "is_mudallis", "tadlis_flag", "tadlis_level")
            val ikhtilat = take("has_ikhtilat", "ikhtilat", "ikhtilat_flag")
            val isStubRaw = take("is_stub", "stub")
            val isStub = isStubRaw == "1" || isStubRaw.equals("true", ignoreCase = true)
            val sourceRef = take("source", "source_ref", "reference", "source_url")

            val extraFields = row.entries
                .filter { it.key !in mappedKeys && it.value != null && it.value!!.isNotBlank() }
                .map { it.key to it.value!! }

            val aqwal = loadAqwalForRawi(db, schema, rawiExternalId)
            val relations = loadRelationsForRawi(db, schema, rawiExternalId)
            val (associated, associatedTruncated) = loadAssociatedHadithsForRawi(db, schema, databaseId, rawiExternalId)
            val note = if (associatedTruncated) {
                "Showing first $ASSOCIATED_HADITH_CAP associated chain link(s) from the local copy."
            } else null

            NarratorFullProfile(
                databaseId = databaseId,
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
                teachers = relations.filter { it.relationType == "TEACHER" },
                students = relations.filter { it.relationType == "STUDENT" },
                familyMembers = relations.filter { it.relationType == "FAMILY" },
                aqwal = aqwal,
                associatedHadiths = associated,
                availabilityNote = note,
                identityMatchBasis = NarratorIdentityGuards.buildIdentityMatchBasis(
                    externalId = rawiExternalId,
                    isUnmatched = false,
                    isStub = isStub,
                    sourceLabel = "local hadith-kg.db"
                ),
                sourceAttribution = OFFLINE_SOURCE_ATTRIBUTION,
                aqwalTruncated = false,
                associatedHadithsTruncated = associatedTruncated
            )
        }
    }

    suspend fun searchNarrators(
        dbPath: String,
        databaseId: Long,
        query: String,
        limit: Int = 40,
        offset: Int = 0
    ): List<NarratorSummaryItem> = withContext(Dispatchers.IO) {
        if (!File(dbPath).exists()) return@withContext emptyList()
        SQLiteDatabase.openDatabase(dbPath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            val schema = resolveSchema(db)
            val rTable = schema.rawisTable ?: return@use emptyList()
            val rCols = schema.allTables[rTable].orEmpty()

            val idCol = pickCol(rCols, "id", "rawi_id", "narrator_id", "uid") ?: "rowid"
            val nameArCol = pickCol(rCols, "full_name", "name_ar", "arabic_name", "name", "display_name", "title")
                ?: return@use emptyList()
            val nameEnCol = pickCol(rCols, "name_en", "english_name", "transliteration")
            val altCol = pickCol(rCols, "alt_names", "alternative_names", "aliases", "nickname", "nick_name", "laqab", "shuhra", "fame_name")
            val kunyahCol = pickCol(rCols, "kunyah", "kunya", "kunya_ar")
            val lineageCol = pickCol(rCols, "nasab", "lineage", "nisba", "nisbah", "full_lineage")
            val birthCol = pickCol(rCols, "birth_date", "birth_year_raw", "birth_year", "born", "birth")
            val deathCol = pickCol(rCols, "death_date", "death_year_raw", "death_year", "died", "death")
            val tabaqaCol = pickCol(rCols, "tabaka", "tabaqa", "tabaqah", "generation", "tier")
            val gradeCol = pickCol(rCols, "grade", "grading", "rank", "rank_label", "reliability", "status", "jarh_tadil")
            val stubCol = pickCol(rCols, "is_stub", "stub")

            val trimmed = query.trim()
            if (trimmed.isEmpty()) {
                val sql = "SELECT * FROM ${quoteIdent(rTable)} LIMIT ? OFFSET ?"
                return@use db.rawQuery(sql, arrayOf(limit.toString(), offset.toString())).use { cursor ->
                    readNarratorSummaries(cursor, databaseId, idCol, nameArCol, nameEnCol, altCol, kunyahCol, lineageCol, birthCol, deathCol, tabaqaCol, gradeCol, stubCol)
                }
            }

            val plan = MultilingualHadithQueryEngine.analyzeQuery(trimmed)
            val terms = (listOf(trimmed) + plan.arabicNarratorNames + plan.arabicKeywords + plan.latinVariants)
                .map { it.trim() }
                .filter { it.length >= 2 }
                .distinct()
                .take(12)

            val conds = mutableListOf<String>()
            val condArgs = mutableListOf<String>()
            conds.add("CAST(${quoteIdent(idCol)} AS TEXT) = ?")
            condArgs.add(trimmed)
            for (term in terms) {
                val pat = "%$term%"
                conds.add("${quoteIdent(nameArCol)} LIKE ?")
                condArgs.add(pat)
                listOfNotNull(nameEnCol, altCol, kunyahCol, lineageCol).forEach { col ->
                    conds.add("COALESCE(${quoteIdent(col)}, '') LIKE ?")
                    condArgs.add(pat)
                }
            }

            val whereClause = "WHERE " + conds.joinToString(" OR ")
            val sql = "SELECT * FROM ${quoteIdent(rTable)} $whereClause LIMIT ? OFFSET ?"
            condArgs.add(limit.toString())
            condArgs.add(offset.toString())

            val direct = db.rawQuery(sql, condArgs.toTypedArray()).use { cursor ->
                readNarratorSummaries(cursor, databaseId, idCol, nameArCol, nameEnCol, altCol, kunyahCol, lineageCol, birthCol, deathCol, tabaqaCol, gradeCol, stubCol)
            }
            if (direct.isNotEmpty()) return@use direct

            // Fallback normalized scan for Arabic diacritic / French-English spelling variants
            val fallback = mutableListOf<NarratorSummaryItem>()
            db.rawQuery("SELECT * FROM ${quoteIdent(rTable)} LIMIT 1500", null).use { cursor ->
                while (cursor.moveToNext() && fallback.size < limit) {
                    val row = cursorToMap(cursor)
                    val extId = row[idCol] ?: continue
                    val fullAr = row[nameArCol]
                    val en = nameEnCol?.let { row[it] }
                    val alt = altCol?.let { row[it] }
                    val kunyah = kunyahCol?.let { row[it] }
                    val lineage = lineageCol?.let { row[it] }
                    if (extId == trimmed || MultilingualHadithQueryEngine.matchesFields(plan, extId, fullAr, en, alt, kunyah, lineage)) {
                        val stubRaw = stubCol?.let { row[it] }
                        fallback.add(
                            NarratorSummaryItem(
                                databaseId = databaseId,
                                externalId = extId,
                                fullNameArabic = fullAr?.takeIf { it.isNotBlank() } ?: "Unknown narrator (#$extId)",
                                nameEnglish = en?.takeIf { it.isNotBlank() },
                                kunyah = kunyah?.takeIf { it.isNotBlank() },
                                lineage = lineage?.takeIf { it.isNotBlank() },
                                birthDate = NarratorIdentityGuards.sanitizeRecordedYear(birthCol?.let { row[it] }),
                                deathDate = NarratorIdentityGuards.sanitizeRecordedYear(deathCol?.let { row[it] }),
                                generationTabaqa = tabaqaCol?.let { row[it] }?.takeIf { it.isNotBlank() },
                                recordedGrade = gradeCol?.let { row[it] }?.takeIf { it.isNotBlank() },
                                isStub = stubRaw == "1" || stubRaw.equals("true", ignoreCase = true),
                                alternativeNames = alt?.takeIf { it.isNotBlank() }
                            )
                        )
                    }
                }
            }
            fallback
        }
    }

    private fun readNarratorSummaries(
        cursor: Cursor,
        databaseId: Long,
        idCol: String,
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
    ): List<NarratorSummaryItem> {
        val items = mutableListOf<NarratorSummaryItem>()
        while (cursor.moveToNext()) {
            val row = cursorToMap(cursor)
            val extId = row[idCol] ?: continue
            val stubRaw = stubCol?.let { row[it] }
            items.add(
                NarratorSummaryItem(
                    databaseId = databaseId,
                    externalId = extId,
                    fullNameArabic = row[nameArCol]?.takeIf { it.isNotBlank() } ?: "Unknown narrator (#$extId)",
                    nameEnglish = nameEnCol?.let { row[it] }?.takeIf { it.isNotBlank() },
                    kunyah = kunyahCol?.let { row[it] }?.takeIf { it.isNotBlank() },
                    lineage = lineageCol?.let { row[it] }?.takeIf { it.isNotBlank() },
                    birthDate = NarratorIdentityGuards.sanitizeRecordedYear(birthCol?.let { row[it] }),
                    deathDate = NarratorIdentityGuards.sanitizeRecordedYear(deathCol?.let { row[it] }),
                    generationTabaqa = tabaqaCol?.let { row[it] }?.takeIf { it.isNotBlank() },
                    recordedGrade = gradeCol?.let { row[it] }?.takeIf { it.isNotBlank() },
                    isStub = stubRaw == "1" || stubRaw.equals("true", ignoreCase = true),
                    alternativeNames = altCol?.let { row[it] }?.takeIf { it.isNotBlank() }
                )
            )
        }
        return items
    }

    suspend fun searchSanads(
        dbPath: String,
        databaseId: Long,
        query: String,
        limit: Int = 30,
        offset: Int = 0
    ): List<SanadSummaryItem> = withContext(Dispatchers.IO) {
        if (!File(dbPath).exists()) return@withContext emptyList()
        SQLiteDatabase.openDatabase(dbPath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            val schema = resolveSchema(db)
            val sTable = schema.sanadsTable ?: return@use emptyList()
            val srTable = schema.sanadRawisTable ?: return@use emptyList()
            val sCols = schema.allTables[sTable].orEmpty()
            val srCols = schema.allTables[srTable].orEmpty()

            val sIdCol = pickCol(sCols, "id", "sanad_id") ?: "rowid"
            val sHadithFk = pickCol(sCols, "hadith_id", "hadith_uid") ?: return@use emptyList()
            val sLabelCol = pickCol(sCols, "label", "name", "type", "hukum", "matn")
            val srSanadFk = pickCol(srCols, "sanad_id", "chain_id", "isnad_id") ?: return@use emptyList()
            val srPosCol = pickCol(srCols, "pos", "position", "order_index", "seq", "rank") ?: "rowid"
            val srRawiFk = pickCol(srCols, "rawi_id", "narrator_id", "rawis_id")
            val srNameCol = pickCol(srCols, "rawi_name", "name", "narrator_name", "display_name")

            val hTable = schema.hadithsTable
            val hCols = hTable?.let { schema.allTables[it] }.orEmpty()
            val hIdCol = if (hTable != null) pickCol(hCols, "id", "hadith_id", "uid") else null
            val hNumCol = if (hTable != null) pickCol(hCols, "hadith_number", "number", "num", "hadith_no", "no_inbook") else null
            val hCollIdCol = if (hTable != null) pickCol(hCols, "collection_id", "book_id", "source_id") else null
            val hCollNameCol = if (hTable != null) pickCol(hCols, "collection_name", "collection", "book_name", "source") else null
            val hMatnCol = if (hTable != null) pickCol(hCols, "nass", "matn", "text_ar", "taraf_nass") else null
            val hMatnEnCol = if (hTable != null) pickCol(hCols, "matn_en", "english_text", "translation_en", "text_en") else null
            val collectionsMeta = loadCollectionMetadata(db, schema)
            val collections = collectionsMeta.mapValues { it.value.arabicName }

            val trimmed = query.trim()
            val plan = if (trimmed.isNotEmpty()) MultilingualHadithQueryEngine.analyzeQuery(trimmed) else null

            val matchingSanadIds: List<String>? = if (trimmed.isEmpty()) {
                null
            } else {
                val ids = linkedSetOf<String>()
                // 1. Exact sanad ID / hadith_id / label match
                runCatching {
                    db.rawQuery(
                        "SELECT CAST(${quoteIdent(sIdCol)} AS TEXT) FROM ${quoteIdent(sTable)} WHERE CAST(${quoteIdent(sIdCol)} AS TEXT) = ? OR CAST(${quoteIdent(sHadithFk)} AS TEXT) = ? OR COALESCE(${quoteIdent(sLabelCol ?: sIdCol)}, '') LIKE ? LIMIT ?",
                        arrayOf(trimmed, trimmed, "%$trimmed%", limit.toString())
                    ).use { c -> while (c.moveToNext()) c.getString(0)?.let { ids.add(it) } }
                }

                val searchTerms = (listOf(trimmed) + (plan?.arabicKeywords ?: emptyList()) + (plan?.latinVariants ?: emptyList()))
                    .map { it.trim() }.filter { it.length >= 2 }.distinct().take(10)

                // 2. Match narrator names in sanad_rawis
                if (srNameCol != null && ids.size < limit) {
                    for (term in searchTerms) {
                        if (ids.size >= limit) break
                        runCatching {
                            db.rawQuery(
                                "SELECT DISTINCT CAST(${quoteIdent(srSanadFk)} AS TEXT) FROM ${quoteIdent(srTable)} WHERE COALESCE(${quoteIdent(srNameCol)}, '') LIKE ? LIMIT ?",
                                arrayOf("%$term%", (limit - ids.size).toString())
                            ).use { c -> while (c.moveToNext()) c.getString(0)?.let { ids.add(it) } }
                        }
                    }
                }

                // 3. Match narrator names in rawis table linked via sanad_rawis.rawi_id
                val rTable = schema.rawisTable
                if (rTable != null && srRawiFk != null && ids.size < limit) {
                    val rCols = schema.allTables[rTable].orEmpty()
                    val rIdCol = pickCol(rCols, "id", "rawi_id", "narrator_id")
                    val rNameArCol = pickCol(rCols, "full_name", "name_ar", "arabic_name", "name")
                    val rNameEnCol = pickCol(rCols, "name_en", "english_name", "transliteration")
                    if (rIdCol != null && rNameArCol != null) {
                        val rConds = mutableListOf<String>()
                        val rArgs = mutableListOf<String>()
                        for (term in searchTerms) {
                            rConds.add("r.${quoteIdent(rNameArCol)} LIKE ?")
                            rArgs.add("%$term%")
                            if (rNameEnCol != null) {
                                rConds.add("COALESCE(r.${quoteIdent(rNameEnCol)}, '') LIKE ?")
                                rArgs.add("%$term%")
                            }
                        }
                        if (rConds.isNotEmpty()) {
                            rArgs.add((limit - ids.size).toString())
                            runCatching {
                                db.rawQuery(
                                    "SELECT DISTINCT CAST(sr.${quoteIdent(srSanadFk)} AS TEXT) FROM ${quoteIdent(srTable)} sr INNER JOIN ${quoteIdent(rTable)} r ON CAST(r.${quoteIdent(rIdCol)} AS TEXT) = CAST(sr.${quoteIdent(srRawiFk)} AS TEXT) WHERE ${rConds.joinToString(" OR ")} LIMIT ?",
                                    rArgs.toTypedArray()
                                ).use { c -> while (c.moveToNext()) c.getString(0)?.let { ids.add(it) } }
                            }
                        }
                    }
                }

                // 4. Match linked hadiths (collection + number, or matn / matn_en keywords)
                if (hTable != null && hIdCol != null && ids.size < limit) {
                    val matchedHadithIds = linkedSetOf<String>()
                    val citation = plan?.parsedCitation
                    if (citation?.matchedCollection != null && hCollIdCol != null && hNumCol != null && citation.hadithNumber != null) {
                        val targetEntry = citation.matchedCollection
                        val matchingBookIds = collectionsMeta.values
                            .filter { it.id == targetEntry.bookId || ArabicTextNormalizer.normalizeForSearch(it.arabicName).contains(ArabicTextNormalizer.normalizeForSearch(targetEntry.arabicName)) }
                            .map { it.id }
                            .ifEmpty { listOf(targetEntry.bookId) }
                        for (bid in matchingBookIds) {
                            runCatching {
                                db.rawQuery(
                                    "SELECT CAST(${quoteIdent(hIdCol)} AS TEXT) FROM ${quoteIdent(hTable)} WHERE CAST(${quoteIdent(hCollIdCol)} AS TEXT) = ? AND CAST(${quoteIdent(hNumCol)} AS TEXT) = ? LIMIT ?",
                                    arrayOf(bid, citation.hadithNumber, limit.toString())
                                ).use { c -> while (c.moveToNext()) c.getString(0)?.let { matchedHadithIds.add(it) } }
                            }
                        }
                    }
                    if (matchedHadithIds.size < limit) {
                        val hConds = mutableListOf<String>()
                        val hArgs = mutableListOf<String>()
                        for (term in searchTerms) {
                            if (hMatnCol != null) {
                                hConds.add("COALESCE(${quoteIdent(hMatnCol)}, '') LIKE ?")
                                hArgs.add("%$term%")
                            }
                            if (hMatnEnCol != null) {
                                hConds.add("COALESCE(${quoteIdent(hMatnEnCol)}, '') LIKE ?")
                                hArgs.add("%$term%")
                            }
                        }
                        if (hNumCol != null && plan?.numericIds?.isNotEmpty() == true) {
                            plan.numericIds.forEach { n ->
                                hConds.add("CAST(${quoteIdent(hNumCol)} AS TEXT) = ?")
                                hArgs.add(n)
                            }
                        }
                        if (hConds.isNotEmpty()) {
                            hArgs.add(limit.toString())
                            runCatching {
                                db.rawQuery(
                                    "SELECT CAST(${quoteIdent(hIdCol)} AS TEXT) FROM ${quoteIdent(hTable)} WHERE ${hConds.joinToString(" OR ")} LIMIT ?",
                                    hArgs.toTypedArray()
                                ).use { c -> while (c.moveToNext()) c.getString(0)?.let { matchedHadithIds.add(it) } }
                            }
                        }
                    }
                    if (matchedHadithIds.isNotEmpty()) {
                        val ph = matchedHadithIds.joinToString(",") { "?" }
                        runCatching {
                            db.rawQuery(
                                "SELECT CAST(${quoteIdent(sIdCol)} AS TEXT) FROM ${quoteIdent(sTable)} WHERE CAST(${quoteIdent(sHadithFk)} AS TEXT) IN ($ph) LIMIT ?",
                                (matchedHadithIds.toList() + (limit - ids.size).coerceAtLeast(1).toString()).toTypedArray()
                            ).use { c -> while (c.moveToNext()) c.getString(0)?.let { ids.add(it) } }
                        }
                    }
                }
                ids.toList()
            }

            val sanadRows = mutableListOf<Map<String, String?>>()
            if (matchingSanadIds == null) {
                db.rawQuery(
                    "SELECT * FROM ${quoteIdent(sTable)} ORDER BY ${quoteIdent(sIdCol)} ASC LIMIT ? OFFSET ?",
                    arrayOf(limit.toString(), offset.toString())
                ).use { c -> while (c.moveToNext()) sanadRows.add(cursorToMap(c)) }
            } else if (matchingSanadIds.isNotEmpty()) {
                val placeholders = matchingSanadIds.joinToString(",") { "?" }
                db.rawQuery(
                    "SELECT * FROM ${quoteIdent(sTable)} WHERE CAST(${quoteIdent(sIdCol)} AS TEXT) IN ($placeholders)",
                    matchingSanadIds.toTypedArray()
                ).use { c -> while (c.moveToNext()) sanadRows.add(cursorToMap(c)) }
            }

            val results = mutableListOf<SanadSummaryItem>()
            for (sRow in sanadRows) {
                val sanadId = sRow[sIdCol] ?: continue
                val hadithId = sRow[sHadithFk] ?: continue

                val previewNames = mutableListOf<String>()
                var chainLen = 0
                db.rawQuery(
                    "SELECT * FROM ${quoteIdent(srTable)} WHERE CAST(${quoteIdent(srSanadFk)} AS TEXT) = ? ORDER BY ${quoteIdent(srPosCol)} ASC",
                    arrayOf(sanadId)
                ).use { c ->
                    while (c.moveToNext()) {
                        chainLen++
                        if (previewNames.size < 4) {
                            val link = cursorToMap(c)
                            val nm = srNameCol?.let { link[it] }?.takeIf { it.isNotBlank() }
                                ?: srRawiFk?.let { link[it] }?.let { lookupRawiName(db, schema, it) }
                                ?: "راوٍ غير مطابق"
                            previewNames.add(nm)
                        }
                    }
                }

                var collName: String? = null
                var hadithNum: String? = null
                if (hTable != null && hIdCol != null) {
                    runCatching {
                        db.rawQuery(
                            "SELECT * FROM ${quoteIdent(hTable)} WHERE CAST(${quoteIdent(hIdCol)} AS TEXT) = ? LIMIT 1",
                            arrayOf(hadithId)
                        ).use { hc ->
                            if (hc.moveToFirst()) {
                                val hRow = cursorToMap(hc)
                                hadithNum = hNumCol?.let { hRow[it] }
                                val cid = hCollIdCol?.let { hRow[it] }
                                val ar = hCollNameCol?.let { hRow[it] }?.takeIf { it.isNotBlank() }
                                    ?: cid?.let { collections[it] }
                                val en = cid?.let { collectionsMeta[it]?.englishName }
                                    ?: MultilingualHadithQueryEngine.englishNameForCollection(ar, cid)
                                collName = listOfNotNull(en, ar?.takeIf { it != en }).joinToString(" | ").takeIf { it.isNotBlank() }
                            }
                        }
                    }
                }

                results.add(
                    SanadSummaryItem(
                        databaseId = databaseId,
                        sanadExternalId = sanadId,
                        hadithExternalId = hadithId,
                        label = sLabelCol?.let { sRow[it] },
                        collectionName = collName,
                        hadithNumber = hadithNum,
                        chainLength = chainLen,
                        narratorPreviewArabic = previewNames
                    )
                )
            }
            results
        }
    }

    private fun loadAssociatedHadithsForRawi(
        db: SQLiteDatabase,
        schema: ResolvedSchema,
        databaseId: Long,
        rawiExtId: String
    ): Pair<List<AssociatedHadithSanadItem>, Boolean> {
        val srTable = schema.sanadRawisTable ?: return emptyList<AssociatedHadithSanadItem>() to false
        val sTable = schema.sanadsTable ?: return emptyList<AssociatedHadithSanadItem>() to false
        val hTable = schema.hadithsTable ?: return emptyList<AssociatedHadithSanadItem>() to false

        val srCols = schema.allTables[srTable].orEmpty()
        val sCols = schema.allTables[sTable].orEmpty()
        val hCols = schema.allTables[hTable].orEmpty()

        val srRawiFk = pickCol(srCols, "rawi_id", "narrator_id", "rawis_id") ?: return emptyList<AssociatedHadithSanadItem>() to false
        val srSanadFk = pickCol(srCols, "sanad_id", "chain_id", "isnad_id") ?: return emptyList<AssociatedHadithSanadItem>() to false
        val srPosCol = pickCol(srCols, "pos", "position", "order_index", "seq", "rank") ?: "rowid"

        val sIdCol = pickCol(sCols, "id", "sanad_id") ?: "rowid"
        val sHadithFk = pickCol(sCols, "hadith_id", "hadith_uid") ?: return emptyList<AssociatedHadithSanadItem>() to false

        val hIdCol = pickCol(hCols, "id", "hadith_id", "uid") ?: "rowid"
        val hNassCol = pickCol(hCols, "nass")
        val hMatnStartCol = pickCol(hCols, "matn_start")
        val hMatnEndCol = pickCol(hCols, "matn_end")
        val hTarafCol = pickCol(hCols, "taraf_nass")
        val hLegacyTextCol = if (hNassCol == null) {
            pickCol(hCols, "matn", "text_ar", "arabic_text", "hadith_text", "text", "body", "content")
        } else null
        if (hNassCol == null && hLegacyTextCol == null && hTarafCol == null) return emptyList<AssociatedHadithSanadItem>() to false
        val hNumCol = pickCol(hCols, "hadith_number", "number", "num", "hadith_no", "no_inbook")
        val hCollIdCol = pickCol(hCols, "collection_id", "book_id", "source_id")
        val hCollNameCol = pickCol(hCols, "collection_name", "collection", "book_name", "source")

        val collections = loadCollectionNames(db, schema)
        val out = mutableListOf<AssociatedHadithSanadItem>()
        val seenPairs = mutableSetOf<String>()
        var truncated = false

        runCatching {
            db.rawQuery(
                "SELECT CAST(${quoteIdent(srSanadFk)} AS TEXT), CAST(${quoteIdent(srPosCol)} AS TEXT) FROM ${quoteIdent(srTable)} WHERE CAST(${quoteIdent(srRawiFk)} AS TEXT) = ? LIMIT ${ASSOCIATED_HADITH_CAP + 1}",
                arrayOf(rawiExtId)
            ).use { cursor ->
                var rowCount = 0
                while (cursor.moveToNext()) {
                    rowCount++
                    if (rowCount > ASSOCIATED_HADITH_CAP) {
                        truncated = true
                        break
                    }
                    val sanadId = cursor.getString(0) ?: continue
                    val pos = cursor.getString(1)?.toIntOrNull() ?: 0
                    val hadithId = db.rawQuery(
                        "SELECT CAST(${quoteIdent(sHadithFk)} AS TEXT) FROM ${quoteIdent(sTable)} WHERE CAST(${quoteIdent(sIdCol)} AS TEXT) = ? LIMIT 1",
                        arrayOf(sanadId)
                    ).use { sc -> if (sc.moveToFirst()) sc.getString(0) else null } ?: continue

                    val key = "$hadithId:$sanadId"
                    if (!seenPairs.add(key)) continue

                    db.rawQuery(
                        "SELECT * FROM ${quoteIdent(hTable)} WHERE CAST(${quoteIdent(hIdCol)} AS TEXT) = ? LIMIT 1",
                        arrayOf(hadithId)
                    ).use { hc ->
                        if (hc.moveToFirst()) {
                            val hRow = cursorToMap(hc)
                            val collName = hCollNameCol?.let { hRow[it] }
                                ?: hCollIdCol?.let { cid -> hRow[cid]?.let { collections[it] } }
                            val previewText = extractHadithMatnText(
                                row = hRow,
                                nassCol = hNassCol,
                                matnStartCol = hMatnStartCol,
                                matnEndCol = hMatnEndCol,
                                tarafCol = hTarafCol,
                                legacyTextCol = hLegacyTextCol
                            )
                            out.add(
                                AssociatedHadithSanadItem(
                                    databaseId = databaseId,
                                    hadithExternalId = hadithId,
                                    sanadExternalId = sanadId,
                                    collectionName = collName,
                                    hadithNumber = hNumCol?.let { hRow[it] },
                                    matnPreviewArabic = previewText,
                                    narratorPositionInChain = pos
                                )
                            )
                        }
                    }
                }
            }
        }
        return out to truncated
    }

    fun parseSchemaSummary(schemaSummaryJson: String?): Pair<List<SchemaTableInfo>, List<Pair<String, String>>> {
        if (schemaSummaryJson.isNullOrBlank()) return emptyList<SchemaTableInfo>() to emptyList()
        return runCatching {
            val parsed = json.decodeFromString<DiscoveredSchemaSummary>(schemaSummaryJson)
            val tables = parsed.tables.map { SchemaTableInfo(it.name, it.rowCount, it.columns) }
            tables to parsed.metaEntries
        }.getOrDefault(emptyList<SchemaTableInfo>() to emptyList())
    }

    private fun resolveSchema(db: SQLiteDatabase): ResolvedSchema {
        val tables = linkedMapOf<String, Set<String>>()
        db.rawQuery(
            "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' ORDER BY name",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(0) ?: continue
                val cols = linkedSetOf<String>()
                db.rawQuery("PRAGMA table_info(${quoteIdent(name)})", null).use { colCursor ->
                    val nameIdx = colCursor.getColumnIndex("name")
                    while (colCursor.moveToNext()) {
                        if (nameIdx >= 0) cols.add(colCursor.getString(nameIdx))
                    }
                }
                tables[name] = cols
            }
        }

        val keys = tables.keys
        return ResolvedSchema(
            allTables = tables,
            hadithsTable = pickTable(keys, "hadiths", "hadith", "ahadith"),
            collectionsTable = pickTable(keys, "collections", "collection", "books", "sources"),
            sanadsTable = pickTable(keys, "sanads", "sanad", "isnads", "isnad", "chains"),
            sanadRawisTable = pickTable(
                keys,
                "sanad_rawis",
                "sanad_rawi",
                "isnad_rawis",
                "sanad_narrators",
                "chain_narrators",
                "isnad_edges"
            ),
            rawisTable = pickTable(keys, "rawis", "rawi", "narrators", "narrator", "ruwat"),
            scholarsTable = pickTable(keys, "alems", "alem", "critics", "critic", "scholars", "scholar", "alam", "nuqqad"),
            aqwalTable = pickTable(
                keys,
                "aqwal",
                "jarh_taodil",
                "jarh_tadil",
                "jarh_wa_tadil",
                "criticisms",
                "criticism",
                "critic_statements",
                "evaluations",
                "rawi_aqwal",
                "rawi_evaluations"
            ),
            relationsTable = pickTable(
                keys,
                "rawi_relations",
                "narrator_relations",
                "teachers_students",
                "rawi_teachers_students",
                "rawi_edges"
            )
        )
    }

    private fun readMetaEntries(
        db: SQLiteDatabase,
        tables: Map<String, Set<String>>
    ): List<Pair<String, String>> {
        val metaTable = pickTable(tables.keys, "meta", "metadata", "info") ?: return emptyList()
        val entries = mutableListOf<Pair<String, String>>()
        runCatching {
            db.rawQuery("SELECT * FROM ${quoteIdent(metaTable)} LIMIT 25", null).use { cursor ->
                val colCount = cursor.columnCount
                while (cursor.moveToNext()) {
                    if (colCount >= 2) {
                        val k = cursor.getString(0)?.trim().orEmpty()
                        val v = cursor.getString(1)?.trim().orEmpty()
                        if (k.isNotEmpty() || v.isNotEmpty()) entries.add(k to v)
                    } else if (colCount == 1) {
                        val v = cursor.getString(0)?.trim().orEmpty()
                        if (v.isNotEmpty()) entries.add("meta" to v)
                    }
                }
            }
        }
        return entries
    }

    private data class CollectionMetadata(
        val id: String,
        val arabicName: String,
        val englishName: String?,
        val editionNote: String?
    )

    private fun loadCollectionMetadata(db: SQLiteDatabase, schema: ResolvedSchema): Map<String, CollectionMetadata> {
        val cTable = schema.collectionsTable ?: return emptyMap()
        val cols = schema.allTables[cTable].orEmpty()
        val idCol = pickCol(cols, "id", "collection_id", "book_id") ?: return emptyMap()
        val nameCol = pickCol(cols, "name_ar", "name", "title_ar", "title", "collection_name") ?: return emptyMap()
        val nameEnCol = pickCol(cols, "name_en", "english_name", "title_en")
        val cityCol = pickCol(cols, "city")
        val darCol = pickCol(cols, "dar")
        val tabaaCol = pickCol(cols, "tabaa")
        val map = mutableMapOf<String, CollectionMetadata>()
        runCatching {
            db.rawQuery("SELECT * FROM ${quoteIdent(cTable)} LIMIT 2000", null).use { cursor ->
                while (cursor.moveToNext()) {
                    val row = cursorToMap(cursor)
                    val k = row[idCol]?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                    val ar = row[nameCol]?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                    val en = nameEnCol?.let { row[it]?.trim()?.takeIf { s -> s.isNotEmpty() } }
                        ?: MultilingualHadithQueryEngine.englishNameForCollection(ar, k)
                    val edition = listOfNotNull(
                        cityCol?.let { row[it]?.trim()?.takeIf { s -> s.isNotEmpty() } },
                        darCol?.let { row[it]?.trim()?.takeIf { s -> s.isNotEmpty() } },
                        tabaaCol?.let { row[it]?.trim()?.takeIf { s -> s.isNotEmpty() } }
                    ).joinToString(" · ").takeIf { it.isNotBlank() }
                    map[k] = CollectionMetadata(id = k, arabicName = ar, englishName = en, editionNote = edition)
                }
            }
        }
        return map
    }

    private fun loadCollectionNames(db: SQLiteDatabase, schema: ResolvedSchema): Map<String, String> =
        loadCollectionMetadata(db, schema).mapValues { it.value.arabicName }

    private fun loadAdditionalCollectionReferences(
        db: SQLiteDatabase,
        hTable: String,
        idCol: String,
        collIdCol: String?,
        collNameCol: String?,
        numCol: String?,
        inBookCol: String?,
        uscCol: String?,
        urlCol: String?,
        takhrijCol: String?,
        groupCol: String?,
        excludeHadithId: String,
        groupId: String?,
        takhrijId: String?,
        collectionMeta: Map<String, CollectionMetadata>
    ): List<AdditionalCollectionReference> {
        val conds = mutableListOf<String>()
        val args = mutableListOf<String>()
        if (groupCol != null && !groupId.isNullOrBlank()) {
            conds.add("CAST(${quoteIdent(groupCol)} AS TEXT) = ?")
            args.add(groupId)
        }
        if (takhrijCol != null && !takhrijId.isNullOrBlank()) {
            conds.add("CAST(${quoteIdent(takhrijCol)} AS TEXT) = ?")
            args.add(takhrijId)
        }
        if (conds.isEmpty()) return emptyList()
        args.add(excludeHadithId)
        val out = mutableListOf<AdditionalCollectionReference>()
        val seenKeys = mutableSetOf<String>()
        runCatching {
            db.rawQuery(
                "SELECT * FROM ${quoteIdent(hTable)} WHERE (${conds.joinToString(" OR ")}) AND CAST(${quoteIdent(idCol)} AS TEXT) != ? LIMIT 25",
                args.toTypedArray()
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val row = cursorToMap(cursor)
                    val extId = row[idCol]?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                    val cid = collIdCol?.let { row[it]?.trim()?.takeIf { s -> s.isNotEmpty() } }
                    val meta = cid?.let { collectionMeta[it] }
                    val ar = collNameCol?.let { row[it]?.trim()?.takeIf { s -> s.isNotEmpty() } } ?: meta?.arabicName
                    val en = meta?.englishName ?: MultilingualHadithQueryEngine.englishNameForCollection(ar, cid)
                    val num = numCol?.let { row[it]?.trim()?.takeIf { s -> s.isNotEmpty() } }
                    val key = "${cid.orEmpty()}|${ar.orEmpty()}|${num.orEmpty()}|$extId"
                    if (seenKeys.add(key)) {
                        out.add(
                            AdditionalCollectionReference(
                                collectionArabic = ar,
                                collectionEnglish = en,
                                hadithNumber = num,
                                hadithExternalId = extId,
                                bookId = cid,
                                inBookReference = inBookCol?.let { row[it]?.trim()?.takeIf { s -> s.isNotEmpty() } },
                                uscMsaReference = uscCol?.let { row[it]?.trim()?.takeIf { s -> s.isNotEmpty() } },
                                verifiedSunnahUrl = MultilingualHadithQueryEngine.extractVerifiedUrl(urlCol?.let { row[it] }),
                                takhrijId = takhrijCol?.let { row[it]?.trim()?.takeIf { s -> s.isNotEmpty() } }
                            )
                        )
                    }
                }
            }
        }
        return out
    }

    private fun loadChainNarratorNamesForHadith(
        db: SQLiteDatabase,
        schema: ResolvedSchema,
        hadithExtId: String
    ): String {
        val sTable = schema.sanadsTable ?: return ""
        val srTable = schema.sanadRawisTable ?: return ""
        val sCols = schema.allTables[sTable].orEmpty()
        val srCols = schema.allTables[srTable].orEmpty()
        val sIdCol = pickCol(sCols, "id", "sanad_id") ?: "rowid"
        val sHadithFk = pickCol(sCols, "hadith_id", "hadith_uid") ?: return ""
        val srSanadFk = pickCol(srCols, "sanad_id", "chain_id", "isnad_id") ?: return ""
        val srNameCol = pickCol(srCols, "rawi_name", "name", "narrator_name", "display_name") ?: return ""
        val names = mutableListOf<String>()
        runCatching {
            db.rawQuery(
                "SELECT sr.${quoteIdent(srNameCol)} FROM ${quoteIdent(srTable)} sr INNER JOIN ${quoteIdent(sTable)} s ON CAST(sr.${quoteIdent(srSanadFk)} AS TEXT) = CAST(s.${quoteIdent(sIdCol)} AS TEXT) WHERE CAST(s.${quoteIdent(sHadithFk)} AS TEXT) = ? LIMIT 40",
                arrayOf(hadithExtId)
            ).use { c ->
                while (c.moveToNext()) c.getString(0)?.takeIf { it.isNotBlank() }?.let { names.add(it) }
            }
        }
        return names.joinToString(" ")
    }

    private fun countSanadsForHadith(db: SQLiteDatabase, schema: ResolvedSchema, hadithExtId: String): Pair<Int, Int> {
        val sTable = schema.sanadsTable ?: return 0 to 0
        val sCols = schema.allTables[sTable].orEmpty()
        val hFkCol = pickCol(sCols, "hadith_id", "hadith_uid") ?: return 0 to 0
        val lenCol = pickCol(sCols, "length", "max_rank", "chain_length", "rawi_count")

        val sql = if (lenCol != null) {
            "SELECT COUNT(*), COALESCE(MAX(${quoteIdent(lenCol)}), 0) FROM ${quoteIdent(sTable)} WHERE CAST(${quoteIdent(hFkCol)} AS TEXT) = ?"
        } else {
            "SELECT COUNT(*), 0 FROM ${quoteIdent(sTable)} WHERE CAST(${quoteIdent(hFkCol)} AS TEXT) = ?"
        }
        return runCatching {
            db.rawQuery(sql, arrayOf(hadithExtId)).use { c ->
                if (c.moveToFirst()) c.getInt(0) to c.getInt(1) else 0 to 0
            }
        }.getOrDefault(0 to 0)
    }

    private fun loadSanadsForHadith(
        db: SQLiteDatabase,
        schema: ResolvedSchema,
        databaseId: Long,
        hadithExternalId: String
    ): List<SanadChainDetail> {
        val sTable = schema.sanadsTable ?: return emptyList()
        val srTable = schema.sanadRawisTable ?: return emptyList()
        val sCols = schema.allTables[sTable].orEmpty()
        val srCols = schema.allTables[srTable].orEmpty()

        val sIdCol = pickCol(sCols, "id", "sanad_id") ?: "rowid"
        val sHadithFk = pickCol(sCols, "hadith_id", "hadith_uid") ?: return emptyList()
        val sMaxRankCol = pickCol(sCols, "max_rank", "length", "chain_length")
        val sGradeCol = pickCol(sCols, "matn", "grade", "label")
        val sHukumCol = pickCol(sCols, "hukum", "assessment", "description")
        val sLabelCol = pickCol(sCols, "label", "name", "type", "matn", "hukum")

        val srSanadFk = pickCol(srCols, "sanad_id", "chain_id", "isnad_id") ?: return emptyList()
        val srRawiFk = pickCol(srCols, "rawi_id", "narrator_id", "rawis_id")
        val srPosCol = pickCol(srCols, "pos", "position", "order_index", "seq", "rank") ?: "rowid"
        val srNameCol = pickCol(srCols, "rawi_name", "name", "narrator_name", "display_name")
        val srPhraseCol = pickCol(srCols, "phrase", "transmission_phrase", "connective", "formula", "sigha")

        val rTable = schema.rawisTable
        val rCols = rTable?.let { schema.allTables[it] }.orEmpty()
        val rIdCol = if (rTable != null) pickCol(rCols, "id", "rawi_id", "narrator_id") else null
        val rNameArCol = if (rTable != null) pickCol(rCols, "full_name", "name_ar", "arabic_name", "name") else null
        val rNameEnCol = if (rTable != null) pickCol(rCols, "name_en", "english_name", "transliteration") else null
        val rStubCol = if (rTable != null) pickCol(rCols, "is_stub", "stub") else null

        val chains = mutableListOf<SanadChainDetail>()
        db.rawQuery(
            "SELECT * FROM ${quoteIdent(sTable)} WHERE CAST(${quoteIdent(sHadithFk)} AS TEXT) = ? ORDER BY ${quoteIdent(sIdCol)} ASC",
            arrayOf(hadithExternalId)
        ).use { sCursor ->
            while (sCursor.moveToNext()) {
                val sRow = cursorToMap(sCursor)
                val sanadId = sRow[sIdCol] ?: continue
                val maxRank = sMaxRankCol?.let { sRow[it]?.toIntOrNull() }
                val chainGrade = sGradeCol?.let { sRow[it] }?.takeIf { it.isNotBlank() }
                val chainHukum = sHukumCol?.let { sRow[it] }?.takeIf { it.isNotBlank() }
                val label = sLabelCol?.let { sRow[it] }?.takeIf { it.isNotBlank() } ?: chainGrade ?: chainHukum

                val links = mutableListOf<SanadNarratorLink>()
                db.rawQuery(
                    "SELECT * FROM ${quoteIdent(srTable)} WHERE CAST(${quoteIdent(srSanadFk)} AS TEXT) = ? ORDER BY ${quoteIdent(srPosCol)} ASC",
                    arrayOf(sanadId)
                ).use { srCursor ->
                    var seq = 1
                    while (srCursor.moveToNext()) {
                        val srRow = cursorToMap(srCursor)
                        val pos = srRow[srPosCol]?.toIntOrNull() ?: (seq - 1)
                        val rawiExtId = srRawiFk?.let { srRow[it] }?.takeIf { NarratorIdentityGuards.isValidSourceIdentifier(it) }
                        var nameAr = srNameCol?.let { srRow[it] }
                        var nameEn: String? = null
                        var isStub = false
                        var isUnmatched = rawiExtId == null
                        var aqwalCount = 0

                        if (rawiExtId != null && rTable != null && rIdCol != null) {
                            db.rawQuery(
                                "SELECT * FROM ${quoteIdent(rTable)} WHERE CAST(${quoteIdent(rIdCol)} AS TEXT) = ? LIMIT 1",
                                arrayOf(rawiExtId)
                            ).use { rCursor ->
                                if (rCursor.moveToFirst()) {
                                    val rRow = cursorToMap(rCursor)
                                    if (nameAr.isNullOrBlank()) {
                                        nameAr = rNameArCol?.let { rRow[it] }
                                    }
                                    nameEn = rNameEnCol?.let { rRow[it] }
                                    val stubVal = rStubCol?.let { rRow[it] }
                                    isStub = stubVal == "1" || stubVal.equals("true", ignoreCase = true)
                                    isUnmatched = false
                                } else {
                                    isUnmatched = true
                                }
                            }
                            aqwalCount = countAqwalForRawi(db, schema, rawiExtId)
                        }

                        links.add(
                            SanadNarratorLink(
                                position = pos,
                                sequenceNumber = seq++,
                                rawiExternalId = rawiExtId,
                                nameArabic = nameAr?.takeIf { it.isNotBlank() } ?: "راوٍ غير مطابق",
                                nameEnglish = nameEn,
                                transmissionPhraseArabic = srPhraseCol?.let { srRow[it] },
                                isStub = isStub,
                                isUnmatched = isUnmatched,
                                aqwalCount = aqwalCount
                            )
                        )
                    }
                }
                val annotatedLinks = SanadStructuralGuards.annotateChainNodes(links)
                val structuralNote = SanadStructuralGuards.buildStructuralNote(annotatedLinks, chainHukum)

                chains.add(
                    SanadChainDetail(
                        databaseId = databaseId,
                        sanadExternalId = sanadId,
                        label = label,
                        recordedDirectionNote = "Ordered strictly by recorded database position (${srPosCol} ascending; in Hadith KG pos = 0 is the compiler/author).",
                        maxRank = maxRank,
                        narrators = annotatedLinks,
                        chainGradeLabel = chainGrade,
                        chainAssessmentArabic = chainHukum,
                        structuralNote = structuralNote
                    )
                )
            }
        }
        return chains
    }

    private fun countAqwalForRawi(db: SQLiteDatabase, schema: ResolvedSchema, rawiExtId: String): Int {
        val aTable = schema.aqwalTable ?: return 0
        val aCols = schema.allTables[aTable].orEmpty()
        val rawiFk = pickCol(aCols, "rawi_id", "narrator_id", "rawis_id") ?: return 0
        return runCatching {
            db.rawQuery(
                "SELECT COUNT(*) FROM ${quoteIdent(aTable)} WHERE CAST(${quoteIdent(rawiFk)} AS TEXT) = ?",
                arrayOf(rawiExtId)
            ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
        }.getOrDefault(0)
    }

    private data class ScholarEntry(
        val nameArabic: String,
        val nameEnglish: String?,
        val deathYear: String?
    )

    private fun loadAqwalForRawi(
        db: SQLiteDatabase,
        schema: ResolvedSchema,
        rawiExtId: String
    ): List<AqwalDisplayItem> {
        val aTable = schema.aqwalTable ?: return emptyList()
        val aCols = schema.allTables[aTable].orEmpty()
        val rawiFk = pickCol(aCols, "rawi_id", "narrator_id", "rawis_id") ?: return emptyList()
        val idCol = pickCol(aCols, "id", "qawl_id", "statement_id") ?: "rowid"
        val scholarFk = pickCol(aCols, "critic_id", "scholar_id", "alam_id", "alem_id", "naqid_id")
        val scholarNameCol = pickCol(aCols, "critic_name", "scholar_name", "scholar", "critic", "naqid_name")
        val scholarNameEnCol = pickCol(aCols, "critic_name_en", "scholar_name_en")
        val textArCol = pickCol(aCols, "statement", "qawl", "text", "statement_text", "text_ar", "content", "arabic_text") ?: return emptyList()
        val textEnCol = pickCol(aCols, "statement_en", "translation_en", "english_translation")
        val sourceCol = pickCol(aCols, "source", "source_ref", "reference", "book", "ref")
        val gradeCol = pickCol(aCols, "grade", "verdict", "grade_verdict", "evaluation", "ruling", "classification", "label")

        val scholarMap = loadScholarNames(db, schema)
        val items = mutableListOf<AqwalDisplayItem>()

        runCatching {
            db.rawQuery(
                "SELECT * FROM ${quoteIdent(aTable)} WHERE CAST(${quoteIdent(rawiFk)} AS TEXT) = ? ORDER BY ${quoteIdent(idCol)} ASC",
                arrayOf(rawiExtId)
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val row = cursorToMap(cursor)
                    val rowRawiId = row[rawiFk]?.trim()
                    if (!rowRawiId.isNullOrEmpty() && rowRawiId != rawiExtId.trim()) continue

                    val sId = scholarFk?.let { row[it]?.trim()?.takeIf { id -> NarratorIdentityGuards.isValidSourceIdentifier(id) } }
                    val scholarLookup = sId?.let { scholarMap[it] }
                    val resolvedScholarAr = scholarNameCol?.let { row[it] }?.takeIf { it.isNotBlank() }
                        ?: scholarLookup?.nameArabic
                    val (attributionVerified, scholarAr) = NarratorIdentityGuards.classifyScholarAttribution(
                        scholarExternalId = sId,
                        resolvedScholarNameArabic = resolvedScholarAr
                    )
                    val scholarEn = scholarNameEnCol?.let { row[it] }?.takeIf { it.isNotBlank() }
                        ?: scholarLookup?.nameEnglish
                    val statementAr = row[textArCol]?.trim().orEmpty()
                    if (statementAr.isEmpty()) continue
                    val sourceRef = sourceCol?.let { row[it]?.trim()?.takeIf { s -> s.isNotEmpty() } }
                    items.add(
                        AqwalDisplayItem(
                            idKey = row[idCol] ?: items.size.toString(),
                            scholarNameArabic = scholarAr,
                            scholarNameEnglish = scholarEn,
                            statementArabic = statementAr,
                            statementEnglishVerified = textEnCol?.let { row[it]?.trim()?.takeIf { s -> s.isNotEmpty() } },
                            sourceReference = sourceRef,
                            recordedEvaluation = gradeCol?.let { row[it]?.trim()?.takeIf { s -> s.isNotEmpty() } },
                            scholarAttributionVerified = attributionVerified,
                            scholarExternalId = sId,
                            scholarDeathYear = scholarLookup?.deathYear,
                            statementScopeLabel = "Individual critic statement (qawl)",
                            citationLimitationNote = NarratorIdentityGuards.buildAqwalCitationLimitation(sourceRef, statementAr)
                        )
                    )
                }
            }
        }
        return items
    }

    private fun loadScholarNames(db: SQLiteDatabase, schema: ResolvedSchema): Map<String, ScholarEntry> {
        val cTable = schema.scholarsTable ?: return emptyMap()
        val cols = schema.allTables[cTable].orEmpty()
        val idCol = pickCol(cols, "id", "alem_id", "critic_id", "scholar_id") ?: return emptyMap()
        val nameArCol = pickCol(cols, "name_ar", "full_name", "name", "title")
        val shuhraCol = pickCol(cols, "shuhra", "laqab", "nickname")
        if (nameArCol == null && shuhraCol == null) return emptyMap()
        val nameEnCol = pickCol(cols, "name_en", "english_name")
        val deathCol = pickCol(cols, "death_year", "death_date", "died")
        val map = mutableMapOf<String, ScholarEntry>()
        runCatching {
            val sql = "SELECT * FROM ${quoteIdent(cTable)} LIMIT 10000"
            db.rawQuery(sql, null).use { cursor ->
                while (cursor.moveToNext()) {
                    val row = cursorToMap(cursor)
                    val id = row[idCol]?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                    val primaryAr = nameArCol?.let { row[it]?.trim()?.takeIf { s -> s.isNotEmpty() } }
                    val fallbackAr = shuhraCol?.let { row[it]?.trim()?.takeIf { s -> s.isNotEmpty() } }
                    val ar = primaryAr ?: fallbackAr ?: continue
                    val en = nameEnCol?.let { row[it]?.trim()?.takeIf { s -> s.isNotEmpty() } }
                    val death = NarratorIdentityGuards.sanitizeRecordedYear(deathCol?.let { row[it] })
                    map[id] = ScholarEntry(nameArabic = ar, nameEnglish = en, deathYear = death)
                }
            }
        }
        return map
    }

    private fun extractHadithMatnText(
        row: Map<String, String?>,
        nassCol: String?,
        matnStartCol: String?,
        matnEndCol: String?,
        tarafCol: String?,
        legacyTextCol: String?
    ): String {
        val nass = nassCol?.let { row[it]?.trim() }?.takeIf { it.isNotEmpty() }
        if (nass != null) {
            val start = matnStartCol?.let { row[it]?.toIntOrNull() }
            val end = matnEndCol?.let { row[it]?.toIntOrNull() }
            if (start != null && end != null && start >= 0 && end > start && end <= nass.length) {
                val sliced = nass.substring(start, end).trim()
                if (sliced.isNotEmpty()) return sliced
            }
            return nass
        }
        val legacy = legacyTextCol?.let { row[it]?.trim() }?.takeIf { it.isNotEmpty() }
        if (legacy != null) return legacy
        return tarafCol?.let { row[it]?.trim() }.orEmpty()
    }

    private fun findLeadingColumnIndexName(
        db: SQLiteDatabase,
        tableName: String,
        targetColumn: String
    ): String? {
        return runCatching {
            val indexNames = mutableListOf<String>()
            db.rawQuery("PRAGMA index_list(${quoteIdent(tableName)})", null).use { cursor ->
                val nameIdx = cursor.getColumnIndex("name")
                while (cursor.moveToNext()) {
                    if (nameIdx >= 0) {
                        cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { indexNames.add(it) }
                    }
                }
            }
            for (idxName in indexNames) {
                db.rawQuery("PRAGMA index_info(${quoteIdent(idxName)})", null).use { infoCursor ->
                    val seqIdx = infoCursor.getColumnIndex("seqno")
                    val nameIdx = infoCursor.getColumnIndex("name")
                    while (infoCursor.moveToNext()) {
                        val seqno = if (seqIdx >= 0) infoCursor.getInt(seqIdx) else -1
                        val colName = if (nameIdx >= 0) infoCursor.getString(nameIdx) else null
                        if (seqno == 0 && colName != null && colName.equals(targetColumn, ignoreCase = true)) {
                            return@runCatching idxName
                        }
                    }
                }
            }
            null
        }.getOrNull()
    }

    private fun loadRelationsForRawi(
        db: SQLiteDatabase,
        schema: ResolvedSchema,
        rawiExtId: String
    ): List<NarratorRelationItem> {
        val items = mutableListOf<NarratorRelationItem>()
        val relTable = schema.relationsTable
        if (relTable != null) {
            val cols = schema.allTables[relTable].orEmpty()
            val fromCol = pickCol(cols, "rawi_id", "narrator_id", "source_id", "from_id")
            val toCol = pickCol(cols, "related_id", "target_id", "to_id", "other_id")
            val typeCol = pickCol(cols, "relation_type", "type", "rel_type", "kind")
            val nameCol = pickCol(cols, "related_name", "name", "target_name")
            if (fromCol != null && typeCol != null) {
                runCatching {
                    db.rawQuery(
                        "SELECT * FROM ${quoteIdent(relTable)} WHERE CAST(${quoteIdent(fromCol)} AS TEXT) = ? LIMIT 120",
                        arrayOf(rawiExtId)
                    ).use { cursor ->
                        while (cursor.moveToNext()) {
                            val row = cursorToMap(cursor)
                            val rawType = row[typeCol]?.uppercase().orEmpty()
                            val mappedType = when {
                                rawType.contains("TEACH") || rawType.contains("SHEIKH") || rawType.contains("SHAYKH") -> "TEACHER"
                                rawType.contains("STUD") || rawType.contains("PUPIL") || rawType.contains("TILMIDH") -> "STUDENT"
                                rawType.contains("FAM") || rawType.contains("RELAT") || rawType.contains("FATHER") || rawType.contains("SON") || rawType.contains("BROTHER") -> "FAMILY"
                                else -> continue
                            }
                            val toId = toCol?.let { row[it] }
                            val nameAr = nameCol?.let { row[it] } ?: toId?.let { lookupRawiName(db, schema, it) } ?: "Not available"
                            items.add(
                                NarratorRelationItem(
                                    relatedExternalId = toId,
                                    nameArabic = nameAr,
                                    nameEnglish = null,
                                    relationType = mappedType
                                )
                            )
                        }
                    }
                }
            }
        }
        return items
    }

    private fun lookupRawiName(db: SQLiteDatabase, schema: ResolvedSchema, rawiExtId: String): String? {
        val rTable = schema.rawisTable ?: return null
        val rCols = schema.allTables[rTable].orEmpty()
        val idCol = pickCol(rCols, "id", "rawi_id", "narrator_id") ?: return null
        val nameCol = pickCol(rCols, "full_name", "name_ar", "arabic_name", "name") ?: return null
        return runCatching {
            db.rawQuery(
                "SELECT CAST(${quoteIdent(nameCol)} AS TEXT) FROM ${quoteIdent(rTable)} WHERE CAST(${quoteIdent(idCol)} AS TEXT) = ? LIMIT 1",
                arrayOf(rawiExtId)
            ).use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()
    }

    private fun queryCount(db: SQLiteDatabase, tableName: String): Long =
        runCatching {
            db.rawQuery("SELECT COUNT(*) FROM ${quoteIdent(tableName)}", null).use {
                if (it.moveToFirst()) it.getLong(0) else 0L
            }
        }.getOrDefault(0L)

    private fun pickTable(tables: Set<String>, vararg candidates: String): String? {
        val lowerMap = tables.associateBy { it.lowercase() }
        for (c in candidates) {
            lowerMap[c.lowercase()]?.let { return it }
        }
        return null
    }

    private fun pickCol(cols: Set<String>, vararg candidates: String): String? {
        val lowerMap = cols.associateBy { it.lowercase() }
        for (c in candidates) {
            lowerMap[c.lowercase()]?.let { return it }
        }
        return null
    }

    private fun quoteIdent(identifier: String): String =
        "\"" + identifier.replace("\"", "\"\"") + "\""

    private fun Cursor.getStringOrNull(columnName: String): String? {
        val idx = getColumnIndex(columnName)
        if (idx < 0 || isNull(idx)) return null
        return getString(idx)?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun cursorToMap(cursor: Cursor): Map<String, String?> {
        val map = linkedMapOf<String, String?>()
        for (i in 0 until cursor.columnCount) {
            val colName = cursor.getColumnName(i)
            val value = if (cursor.isNull(i)) null else runCatching { cursor.getString(i) }.getOrNull()
            map[colName] = value
        }
        return map
    }

    /**
     * Authoritative read-only existence check for a Hadith-KG `rawi_id` inside a local
     * external SQLite file. Fails closed on missing file, missing table, or query error.
     */
    suspend fun rawiExists(
        dbPath: String,
        rawiExternalId: String
    ): com.sadaqahapps.hadithlibrary.data.local.rijal.repository.RawiLookupResult = withContext(Dispatchers.IO) {
        val trimmed = rawiExternalId.trim()
        val asLong = trimmed.toLongOrNull()
        if (asLong == null || asLong <= 0L) {
            return@withContext com.sadaqahapps.hadithlibrary.data.local.rijal.repository.RawiLookupResult.InvalidId(asLong ?: -1L)
        }
        val file = File(dbPath)
        if (!file.exists() || !file.canRead()) {
            return@withContext com.sadaqahapps.hadithlibrary.data.local.rijal.repository.RawiLookupResult.Unavailable(
                "Local Hadith KG SQLite file is missing or unreadable."
            )
        }
        try {
            SQLiteDatabase.openDatabase(dbPath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                val schema = resolveSchema(db)
                val rTable = schema.rawisTable
                    ?: return@use com.sadaqahapps.hadithlibrary.data.local.rijal.repository.RawiLookupResult.Unavailable(
                        "No rawis table discovered in local SQLite file."
                    )
                val rCols = schema.allTables[rTable].orEmpty()
                val idCol = pickCol(rCols, "id", "rawi_id", "narrator_id", "uid")
                    ?: return@use com.sadaqahapps.hadithlibrary.data.local.rijal.repository.RawiLookupResult.Unavailable(
                        "No rawi_id column discovered in local table '$rTable'."
                    )
                val found = db.rawQuery(
                    "SELECT 1 FROM ${quoteIdent(rTable)} WHERE CAST(${quoteIdent(idCol)} AS TEXT) = ? LIMIT 1",
                    arrayOf(trimmed)
                ).use { cursor -> cursor.moveToFirst() }
                if (found) {
                    com.sadaqahapps.hadithlibrary.data.local.rijal.repository.RawiLookupResult.Exists(OFFLINE_SOURCE_ATTRIBUTION)
                } else {
                    com.sadaqahapps.hadithlibrary.data.local.rijal.repository.RawiLookupResult.NotFound(
                        "rawi_id $trimmed does not exist in local hadith-kg.db."
                    )
                }
            }
        } catch (err: Exception) {
            com.sadaqahapps.hadithlibrary.data.local.rijal.repository.RawiLookupResult.Unavailable(
                "Local SQLite rawi_id validation failed: ${err.localizedMessage ?: err.javaClass.simpleName}."
            )
        }
    }

    companion object {
        private const val ASSOCIATED_HADITH_CAP = 40
        private const val OFFLINE_SOURCE_ATTRIBUTION = "EmadJumaah/hadith-kg (local hadith-kg.db, CC-BY-4.0)"
    }
}
