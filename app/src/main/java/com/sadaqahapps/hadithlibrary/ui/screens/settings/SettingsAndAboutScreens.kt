package com.sadaqahapps.hadithlibrary.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sadaqahapps.hadithlibrary.data.local.entity.CollectionEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.UserPreferencesEntity
import com.sadaqahapps.hadithlibrary.data.repository.HadithRepository
import com.sadaqahapps.hadithlibrary.ui.components.SadaqahCrestLogo
import com.sadaqahapps.hadithlibrary.ui.components.TopBarHomeButton
import com.sadaqahapps.hadithlibrary.ui.theme.ArabicFontChoice
import com.sadaqahapps.hadithlibrary.ui.theme.LocalSadaqahColors
import com.sadaqahapps.hadithlibrary.ui.theme.LoraFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.SadaqahColors
import com.sadaqahapps.hadithlibrary.ui.theme.ThemePreference
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    preferences: UserPreferencesEntity,
    repository: HadithRepository,
    onBackClick: () -> Unit,
    onManageDatasetsClick: () -> Unit,
    onAboutClick: () -> Unit,
    onHomeClick: (() -> Unit)? = null
) {
    val colors = LocalSadaqahColors.current
    val scope = rememberCoroutineScope()

    fun updatePrefs(transform: (UserPreferencesEntity) -> UserPreferencesEntity) {
        scope.launch { repository.savePreferences(transform(preferences)) }
    }

    Scaffold(
        containerColor = colors.canvasBackground,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Reading & App Settings",
                        fontFamily = LoraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        color = SadaqahColors.WarmIvory,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = SadaqahColors.WarmIvory
                        )
                    }
                },
                actions = {
                    if (onHomeClick != null) {
                        TopBarHomeButton(onClick = onHomeClick)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SadaqahColors.ForestGreen)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.cardIvory,
                border = BorderStroke(1.dp, colors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Reading Preferences",
                        fontFamily = LoraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                        color = colors.textPrimary
                    )

                    Column {
                        Text(
                            text = "Arabic Font Size: ${preferences.arabicFontSizeSp.toInt()} sp",
                            fontSize = 13.5.sp,
                            color = colors.textPrimary
                        )
                        Slider(
                            value = preferences.arabicFontSizeSp,
                            onValueChange = { size -> updatePrefs { it.copy(arabicFontSizeSp = size) } },
                            valueRange = 16f..34f
                        )
                    }

                    Column {
                        Text(
                            text = "Translation Font Size: ${preferences.englishFontSizeSp.toInt()} sp",
                            fontSize = 13.5.sp,
                            color = colors.textPrimary
                        )
                        Slider(
                            value = preferences.englishFontSizeSp,
                            onValueChange = { size -> updatePrefs { it.copy(englishFontSizeSp = size) } },
                            valueRange = 12f..24f
                        )
                    }

                    Text("Arabic Font Style", fontSize = 13.5.sp, color = colors.textPrimary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ArabicFontChoice.entries.forEach { choice ->
                            FilterChip(
                                selected = preferences.arabicFontChoice == choice.name,
                                onClick = { updatePrefs { it.copy(arabicFontChoice = choice.name) } },
                                label = { Text(choice.displayName, fontSize = 12.sp) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Show Arabic Diacritics (Tashkeel)", fontSize = 14.sp, color = colors.textPrimary)
                            Text("When available in the source text", fontSize = 11.5.sp, color = colors.textSecondary)
                        }
                        Switch(
                            checked = preferences.showArabicDiacritics,
                            onCheckedChange = { show -> updatePrefs { it.copy(showArabicDiacritics = show) } },
                            modifier = Modifier.testTag("settings_diacritics_switch")
                        )
                    }

                    Text("Reading Layout", fontSize = 13.5.sp, color = colors.textPrimary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("STACKED" to "Scholarly Stacked", "COMPACT" to "Compact Study").forEach { (key, label) ->
                            FilterChip(
                                selected = preferences.readingLayout == key,
                                onClick = { updatePrefs { it.copy(readingLayout = key) } },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.cardIvory,
                border = BorderStroke(1.dp, colors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Appearance Theme",
                        fontFamily = LoraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                        color = colors.textPrimary
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemePreference.entries.forEach { pref ->
                            FilterChip(
                                selected = preferences.themePreference == pref.name,
                                onClick = { updatePrefs { it.copy(themePreference = pref.name) } },
                                label = {
                                    Text(
                                        when (pref) {
                                            ThemePreference.LIGHT -> "Warm Ivory (Light)"
                                            ThemePreference.DARK -> "Night Study (Dark)"
                                            ThemePreference.SYSTEM -> "Follow System"
                                        }
                                    )
                                }
                            )
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.cardIvory,
                border = BorderStroke(1.dp, colors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_datasets_row")
                            .clickable(onClick = onManageDatasetsClick)
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Offline Datasets & Imports", fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                            Text("Install or inspect verified collection datasets", fontSize = 12.sp, color = colors.textSecondary)
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = colors.textSecondary)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_about_row")
                            .clickable(onClick = onAboutClick)
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("About SadaqahApps", fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                            Text("Authenticity policy, offline design & provenance", fontSize = 12.sp, color = colors.textSecondary)
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = colors.textSecondary)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutSadaqahAppsScreen(
    collections: List<CollectionEntity>,
    onBackClick: () -> Unit,
    onHomeClick: (() -> Unit)? = null
) {
    val colors = LocalSadaqahColors.current
    Scaffold(
        containerColor = colors.canvasBackground,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "About SadaqahApps",
                        fontFamily = LoraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        color = SadaqahColors.WarmIvory,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = SadaqahColors.WarmIvory
                        )
                    }
                },
                actions = {
                    if (onHomeClick != null) {
                        TopBarHomeButton(onClick = onHomeClick)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SadaqahColors.ForestGreen)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SadaqahCrestLogo(size = 54.dp)
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "SadaqahApps – Hadith Library",
                        fontFamily = LoraFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "Offline Hadith Research & Memorisation",
                        fontSize = 12.sp,
                        color = colors.textSecondary
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.cardIvory,
                border = BorderStroke(1.dp, colors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Scholarly Integrity & Offline Design", fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                    Text(
                        text = "• Works completely offline once collection datasets are installed locally in Room storage.\n" +
                            "• Requires no user account or network login to study, search, bookmark, organise folders, or memorise.\n" +
                            "• Never fabricates Arabic wording, translations, narrators, references, or scholar gradings.\n" +
                            "• Preserves collection-specific numbering and dataset provenance.",
                        fontSize = 13.5.sp,
                        lineHeight = 21.sp,
                        color = colors.textSecondary
                    )
                }
            }

            ScholarlyDisclaimerCard()

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.cardIvory,
                border = BorderStroke(1.dp, colors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Installed Dataset Provenance", fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                    if (collections.isEmpty()) {
                        Text("No external collection datasets currently installed.", fontSize = 13.sp, color = colors.textMuted)
                    } else {
                        collections.forEach { col ->
                            Text(
                                text = "${col.nameEnglish}: ${col.sourceAttribution} (${col.licenseInfo})",
                                fontSize = 12.5.sp,
                                color = colors.textSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}
