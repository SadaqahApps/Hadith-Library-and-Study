package com.sadaqahapps.hadithlibrary

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.sadaqahapps.hadithlibrary.data.local.entity.UserPreferencesEntity
import com.sadaqahapps.hadithlibrary.ui.navigation.HadithLibraryNavHost
import com.sadaqahapps.hadithlibrary.ui.theme.SadaqahHadithTheme
import com.sadaqahapps.hadithlibrary.ui.theme.ThemePreference

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as HadithLibraryApp
        setContent {
            val preferences by app.repository.observePreferences()
                .collectAsState(initial = UserPreferencesEntity())
            val themePref = runCatching {
                ThemePreference.valueOf(preferences.themePreference)
            }.getOrDefault(ThemePreference.LIGHT)

            SadaqahHadithTheme(themePreference = themePref) {
                HadithLibraryNavHost(
                    repository = app.repository,
                    importer = app.datasetImporter,
                    advancedRepository = app.advancedStudiesRepository,
                    hadithKgImporter = app.hadithKgImporter,
                    preferences = preferences
                )
            }
        }
    }
}
