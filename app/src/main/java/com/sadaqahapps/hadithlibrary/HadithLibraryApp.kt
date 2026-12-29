package com.sadaqahapps.hadithlibrary

import android.app.Application
import com.sadaqahapps.hadithlibrary.data.importexport.HadithDatasetImporter
import com.sadaqahapps.hadithlibrary.data.local.HadithDatabase
import com.sadaqahapps.hadithlibrary.data.repository.HadithRepository

class HadithLibraryApp : Application() {
    val database: HadithDatabase by lazy { HadithDatabase.getInstance(this) }
    val repository: HadithRepository by lazy { HadithRepository(database) }
    val datasetImporter: HadithDatasetImporter by lazy { HadithDatasetImporter(this, database) }
}
