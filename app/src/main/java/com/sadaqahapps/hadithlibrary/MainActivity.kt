package com.sadaqahapps.hadithlibrary

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import com.sadaqahapps.hadithlibrary.data.local.entity.UserPreferencesEntity
import com.sadaqahapps.hadithlibrary.ui.navigation.HadithLibraryNavHost
import com.sadaqahapps.hadithlibrary.ui.screens.settings.FirstLaunchScholarlyDisclaimerDialog
import com.sadaqahapps.hadithlibrary.ui.theme.SadaqahHadithTheme
import com.sadaqahapps.hadithlibrary.ui.theme.ThemePreference
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as HadithLibraryApp
        setContent {
            val storedPreferences by app.repository.observeStoredPreferences()
                .collectAsState(initial = null)
            val preferences = storedPreferences ?: UserPreferencesEntity()
            val scope = rememberCoroutineScope()
            val themePref = runCatching {
                ThemePreference.valueOf(preferences.themePreference)
            }.getOrDefault(ThemePreference.LIGHT)

            SadaqahHadithTheme(themePreference = themePref) {
                HadithLibraryNavHost(
                    repository = app.repository,
                    importer = app.datasetImporter,
                    advancedRepository = app.advancedStudiesRepository,
                    hadithKgImporter = app.hadithKgImporter,
                    researchDbManager = app.hadithAppDbDownloadManager,
                    sunnahBundleInstaller = app.sunnahBundleInstaller,
                    preferences = preferences
                )

                val loadedPrefs = storedPreferences
                if (loadedPrefs != null && !loadedPrefs.hasAcknowledgedScholarlyDisclaimer) {
                    FirstLaunchScholarlyDisclaimerDialog(
                        onAcknowledge = {
                            scope.launch {
                                app.repository.acknowledgeScholarlyDisclaimer()
                            }
                        }
                    )
                }
            }
        }
    }
}
