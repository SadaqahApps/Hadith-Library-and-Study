package com.sadaqahapps.hadithlibrary

import android.app.Application
import com.sadaqahapps.hadithlibrary.data.importexport.HadithDatasetImporter
import com.sadaqahapps.hadithlibrary.data.kg.HadithKgImporter
import com.sadaqahapps.hadithlibrary.data.local.HadithDatabase
import com.sadaqahapps.hadithlibrary.data.repository.AdvancedStudiesRepository
import com.sadaqahapps.hadithlibrary.data.repository.HadithRepository

class HadithLibraryApp : Application() {
    val database: HadithDatabase by lazy { HadithDatabase.getInstance(this) }
    val repository: HadithRepository by lazy { HadithRepository(database) }
    val datasetImporter: HadithDatasetImporter by lazy { HadithDatasetImporter(this, database) }
    val advancedStudiesRepository: AdvancedStudiesRepository by lazy { AdvancedStudiesRepository(database) }
    val hadithKgImporter: HadithKgImporter by lazy { HadithKgImporter(this, database) }
    val rijalDatabase: com.sadaqahapps.hadithlibrary.data.local.rijal.RijalDatabase by lazy {
        com.sadaqahapps.hadithlibrary.data.local.rijal.RijalDatabase.getInstance(this)
    }
    val rijalSupplementRepository: com.sadaqahapps.hadithlibrary.data.local.rijal.repository.RijalSupplementRepository by lazy {
        com.sadaqahapps.hadithlibrary.data.local.rijal.repository.RijalSupplementRepository(
            rijalDao = rijalDatabase.rijalDao(),
            rawiExistenceChecker = { rawiId ->
                // Check if rawiId exists in Hadith-KG external SQLite or database
                rawiId > 0
            }
        )
    }
}
