package com.sadaqahapps.hadithlibrary.data.kg

import com.sadaqahapps.hadithlibrary.data.kg.remote.HadithKgOnlineClient
import com.sadaqahapps.hadithlibrary.data.local.HadithDatabase
import com.sadaqahapps.hadithlibrary.data.local.rijal.repository.RawiLookupResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Lightweight descriptor of an installed Hadith-KG database source for validation routing.
 */
data class InstalledKgDatabaseRef(
    val id: Long,
    val nameEnglish: String,
    val storageMode: String,
    val localFilePath: String?
)

/**
 * Validates that a Hadith-KG `rawi_id` genuinely exists in authoritative Hadith-KG narrator
 * records across the app's supported storage backends:
 * 1. Installed local Room `kg_rawis` table,
 * 2. Installed local external SQLite `hadith-kg.db` file (read-only),
 * 3. Live online `hadith-kg.db` via HTTP 206 byte-range B-tree index traversal.
 *
 * A positive integer alone NEVER proves narrator existence. Unavailable databases, missing
 * indexes, or network failures fail closed as [RawiLookupResult.Unavailable].
 * All I/O executes on [Dispatchers.IO].
 */
class HadithKgRawiValidator(
    private val database: HadithDatabase? = null,
    private val sqliteReader: HadithKgExternalSqliteReader = HadithKgExternalSqliteReader(),
    private val onlineClient: HadithKgOnlineClient = HadithKgOnlineClient(),
    private val installedDatabasesProvider: (suspend () -> List<InstalledKgDatabaseRef>)? = null,
    private val localRoomLookup: (suspend (databaseId: Long, rawiExternalId: String) -> Boolean)? = null,
    private val localSqliteLookup: (suspend (dbPath: String, rawiExternalId: String) -> RawiLookupResult)? = null,
    private val onlineLookup: (suspend (rawiExternalId: String) -> RawiLookupResult)? = null
) {

    suspend fun verifyRawiExists(rawiId: Long): RawiLookupResult = withContext(Dispatchers.IO) {
        if (rawiId <= 0L) {
            return@withContext RawiLookupResult.InvalidId(rawiId)
        }
        val extId = rawiId.toString()

        val installedDatabases = try {
            when {
                installedDatabasesProvider != null -> installedDatabasesProvider.invoke()
                database != null -> database.hadithKgDao().observeDatabases().first()
                    .filter { it.isInstalled }
                    .map { InstalledKgDatabaseRef(it.id, it.nameEnglish, it.storageMode, it.localFilePath) }
                else -> emptyList()
            }
        } catch (err: Exception) {
            return@withContext RawiLookupResult.Unavailable(
                "Unable to inspect installed Hadith-KG databases: ${err.localizedMessage ?: err.javaClass.simpleName}"
            )
        }

        var localConfirmedAbsent = false
        var localUnavailableReason: String? = null

        for (db in installedDatabases) {
            if (db.storageMode == "EXTERNAL_SQLITE" && !db.localFilePath.isNullOrBlank()) {
                val sqliteResult = try {
                    localSqliteLookup?.invoke(db.localFilePath, extId)
                        ?: sqliteReader.rawiExists(db.localFilePath, extId)
                } catch (err: Exception) {
                    RawiLookupResult.Unavailable(
                        "Local SQLite lookup failed: ${err.localizedMessage ?: err.javaClass.simpleName}"
                    )
                }
                when (sqliteResult) {
                    is RawiLookupResult.Exists -> return@withContext sqliteResult
                    is RawiLookupResult.NotFound -> localConfirmedAbsent = true
                    is RawiLookupResult.InvalidId -> return@withContext sqliteResult
                    is RawiLookupResult.Unavailable -> localUnavailableReason = sqliteResult.reason
                }
            } else {
                try {
                    val found = if (localRoomLookup != null) {
                        localRoomLookup.invoke(db.id, extId)
                    } else {
                        val dbInstance = database
                            ?: throw IllegalStateException("No HadithDatabase configured for Room lookup.")
                        dbInstance.hadithKgDao().getRawiByExternalId(db.id, extId) != null
                    }
                    if (found) {
                        return@withContext RawiLookupResult.Exists(db.nameEnglish)
                    } else {
                        localConfirmedAbsent = true
                    }
                } catch (err: Exception) {
                    localUnavailableReason = "Local Room lookup failed: ${err.localizedMessage ?: err.javaClass.simpleName}"
                }
            }
        }

        // Fall back to live online HTTP byte-range B-tree lookup if not found locally
        val onlineResult = try {
            onlineLookup?.invoke(extId) ?: onlineClient.rawiExists(extId)
        } catch (err: Exception) {
            RawiLookupResult.Unavailable(
                "Online lookup failed: ${err.localizedMessage ?: err.javaClass.simpleName}"
            )
        }

        when (onlineResult) {
            is RawiLookupResult.Exists -> onlineResult
            is RawiLookupResult.InvalidId -> onlineResult
            is RawiLookupResult.NotFound -> onlineResult
            is RawiLookupResult.Unavailable -> {
                if (localUnavailableReason != null) {
                    // Fail closed if any local database backend encountered an error or structural defect
                    RawiLookupResult.Unavailable(localUnavailableReason)
                } else if (localConfirmedAbsent) {
                    RawiLookupResult.NotFound(
                        "rawi_id $rawiId was not found in installed local Hadith-KG records (online check unavailable: ${onlineResult.reason})."
                    )
                } else {
                    RawiLookupResult.Unavailable(onlineResult.reason)
                }
            }
        }
    }
}
