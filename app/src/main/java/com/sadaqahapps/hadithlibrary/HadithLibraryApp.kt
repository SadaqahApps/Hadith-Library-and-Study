package com.sadaqahapps.hadithlibrary

import android.app.Application
import android.os.Build
import com.sadaqahapps.hadithlibrary.data.importexport.HadithDatasetImporter
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundleInstaller
import com.sadaqahapps.hadithlibrary.data.kg.HadithKgExternalSqliteReader
import com.sadaqahapps.hadithlibrary.data.kg.HadithKgImporter
import com.sadaqahapps.hadithlibrary.data.kg.HadithKgRawiValidator
import com.sadaqahapps.hadithlibrary.data.kg.remote.HadithKgOnlineClient
import com.sadaqahapps.hadithlibrary.data.local.HadithDatabase
import com.sadaqahapps.hadithlibrary.data.local.rijal.RijalDatabase
import com.sadaqahapps.hadithlibrary.data.local.rijal.repository.RijalSupplementRepository
import com.sadaqahapps.hadithlibrary.data.local.rijal.seed.Stage7ReviewMetadataLoader
import com.sadaqahapps.hadithlibrary.data.local.rijal.seed.WellcomePdmPilotSeeder
import com.sadaqahapps.hadithlibrary.data.repository.AdvancedStudiesRepository
import com.sadaqahapps.hadithlibrary.data.repository.HadithRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class HadithLibraryApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: HadithDatabase by lazy { HadithDatabase.getInstance(this) }
    val repository: HadithRepository by lazy { HadithRepository(database) }
    val datasetImporter: HadithDatasetImporter by lazy { HadithDatasetImporter(this, database) }
    val sunnahBundleInstaller: SunnahBundleInstaller by lazy { SunnahBundleInstaller(this, database) }
    private val kgSqliteReader: HadithKgExternalSqliteReader by lazy { HadithKgExternalSqliteReader() }
    private val kgOnlineClient: HadithKgOnlineClient by lazy { HadithKgOnlineClient() }
    private val rawiValidator: HadithKgRawiValidator by lazy {
        HadithKgRawiValidator(
            database = database,
            sqliteReader = kgSqliteReader,
            onlineClient = kgOnlineClient
        )
    }
    val rijalDatabase: RijalDatabase by lazy { RijalDatabase.getInstance(this) }
    val rijalSupplementRepository: RijalSupplementRepository by lazy {
        RijalSupplementRepository(
            rijalDao = rijalDatabase.rijalDao(),
            rawiLookup = { rawiId -> rawiValidator.verifyRawiExists(rawiId) },
            onBeforeRead = { WellcomePdmPilotSeeder.seedIfNeeded(this, rijalDatabase) },
            stage7MetadataProvider = { Stage7ReviewMetadataLoader.loadFromAssets(this) }
        )
    }
    val advancedStudiesRepository: AdvancedStudiesRepository by lazy {
        AdvancedStudiesRepository(
            database = database,
            rijalSupplementRepository = rijalSupplementRepository,
            sqliteReader = kgSqliteReader,
            onlineClient = kgOnlineClient
        )
    }
    val hadithKgImporter: HadithKgImporter by lazy { HadithKgImporter(this, database) }
    val hadithAppDbDownloadManager: com.sadaqahapps.hadithlibrary.data.kg.HadithAppDbDownloadManager by lazy {
        com.sadaqahapps.hadithlibrary.data.kg.HadithAppDbDownloadManager(this)
    }

    override fun onCreate() {
        super.onCreate()
        // Silently checks for an optional pre-bundled Sunnah.com asset and schedules automatic
        // background recovery patch checks on Android devices/emulators; Robolectric tests invoke
        // SunnahBundleInstaller and SunnahRecoveryUpdateScheduler explicitly.
        if (!Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) {
            com.sadaqahapps.hadithlibrary.data.importexport.SunnahRecoveryUpdateScheduler.schedule(this)
            appScope.launch {
                sunnahBundleInstaller.installBundledAssetIfPresent()
            }
        }
    }
}
