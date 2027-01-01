package com.sadaqahapps.hadithlibrary.ui.screens.advanced

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sadaqahapps.hadithlibrary.data.local.entity.AdvancedDatabaseEntity
import com.sadaqahapps.hadithlibrary.ui.components.AcademicStudiesIcon
import com.sadaqahapps.hadithlibrary.ui.components.DatabaseStackIcon
import com.sadaqahapps.hadithlibrary.ui.components.OpenBookDuotoneIcon
import com.sadaqahapps.hadithlibrary.ui.components.RosetteDivider
import com.sadaqahapps.hadithlibrary.ui.components.SanadChainIcon
import com.sadaqahapps.hadithlibrary.ui.components.TopBarHomeButton
import com.sadaqahapps.hadithlibrary.ui.theme.LocalSadaqahColors
import com.sadaqahapps.hadithlibrary.ui.theme.LoraFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.NotoNaskhArabicFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.SadaqahColors

import com.sadaqahapps.hadithlibrary.data.kg.HadithAppDbDownloadManager

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdvancedStudiesHomeScreen(
    databases: List<AdvancedDatabaseEntity>,
    researchDbManager: HadithAppDbDownloadManager? = null,
    onBackClick: () -> Unit,
    onSearchHadithsClick: () -> Unit,
    onSearchNarratorsClick: () -> Unit,
    onExploreSanadsClick: () -> Unit,
    onHadithDatabasesClick: () -> Unit,
    onHomeClick: (() -> Unit)? = null
) {
    val colors = LocalSadaqahColors.current
    val installedCount = databases.count { it.isInstalled }
    val totalHadiths = databases.filter { it.isInstalled }.sumOf { it.hadithCount }
    val totalSanads = databases.filter { it.isInstalled }.sumOf { it.sanadCount }
    val totalRawis = databases.filter { it.isInstalled }.sumOf { it.rawiCount }
    val totalAqwal = databases.filter { it.isInstalled }.sumOf { it.aqwalCount }
    var showGlossaryDialog by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = colors.canvasBackground,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Advanced Studies",
                            fontFamily = LoraFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 18.sp,
                            color = SadaqahColors.WarmIvory
                        )
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                            Text(
                                text = "الدراسات المتقدمة",
                                fontFamily = NotoNaskhArabicFontFamily,
                                fontSize = 12.5.sp,
                                color = SadaqahColors.MutedGold
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBackClick,
                        modifier = Modifier.testTag("advanced_home_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = SadaqahColors.WarmIvory
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showGlossaryDialog = true },
                        modifier = Modifier.testTag("advanced_home_glossary_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = "Hadith terms glossary",
                            tint = SadaqahColors.WarmIvory
                        )
                    }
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
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 840.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Warm Scholarly Header Banner
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = SadaqahColors.ForestGreen,
                    border = BorderStroke(1.dp, SadaqahColors.MutedGold.copy(alpha = 0.7f)),
                    shadowElevation = 3.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = SadaqahColors.WarmIvory.copy(alpha = 0.14f),
                                modifier = Modifier.size(48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    AcademicStudiesIcon(
                                        size = 30.dp,
                                        tint = SadaqahColors.WarmIvory,
                                        accent = SadaqahColors.MutedGold
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Hadith Research Library",
                                    fontFamily = LoraFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp,
                                    color = SadaqahColors.WarmIvory
                                )
                                Text(
                                    text = "Simple on the surface, detailed underneath — explore hadiths, narrators, and chains from one shared library.",
                                    fontSize = 12.5.sp,
                                    lineHeight = 18.sp,
                                    color = SadaqahColors.WarmIvory.copy(alpha = 0.88f)
                                )
                            }
                        }

                        if (installedCount > 0) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        SadaqahColors.ForestGreenDeep.copy(alpha = 0.55f),
                                        RoundedCornerShape(10.dp)
                                    )
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                MiniResearchStat("Hadiths", totalHadiths.toString())
                                MiniResearchStat("Sanads", totalSanads.toString())
                                MiniResearchStat("Narrators", totalRawis.toString())
                                MiniResearchStat("Evaluations", totalAqwal.toString())
                            }
                        } else {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = SadaqahColors.ForestGreenDeep.copy(alpha = 0.55f),
                                border = BorderStroke(0.8.dp, SadaqahColors.MutedGold.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Online reading is ready right away — all three sections share the same verified Hadith KG records (EmadJumaah/hadith-kg · CC-BY-4.0). You can also download the library for offline study anytime.",
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    color = SadaqahColors.WarmIvory.copy(alpha = 0.90f),
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                }

                // 3 Interconnected Primary Research Sections
                ResearchSectionCard(
                    titleEnglish = "Search Hadiths",
                    titleArabic = "البحث عن الأحاديث",
                    description = "Find hadiths, read the Arabic text and verified translation, check grading separately, and open the full isnad with inline narrator details.",
                    badgeText = "Start Here · Primary Entry",
                    highlighted = true,
                    testTag = "advanced_card_search_hadiths",
                    onClick = onSearchHadithsClick
                ) {
                    OpenBookDuotoneIcon(
                        size = 26.dp,
                        primaryColor = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen,
                        accentColor = SadaqahColors.WarmIvory
                    )
                }

                ResearchSectionCard(
                    titleEnglish = "Search Narrators",
                    titleArabic = "البحث عن الرواة",
                    description = "Look up any narrator (rawi) by Arabic name, English name, kunyah, or lineage. Inspect biographies, teachers, students, and critic statements.",
                    badgeText = if (totalRawis > 0) "Online + $totalRawis Offline" else "Biographies & Aqwāl",
                    highlighted = false,
                    testTag = "advanced_card_search_narrators",
                    onClick = onSearchNarratorsClick
                ) {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = null,
                        tint = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen,
                        modifier = Modifier.size(26.dp)
                    )
                }

                ResearchSectionCard(
                    titleEnglish = "Explore Sanads",
                    titleArabic = "استكشاف الأسانيد",
                    description = "Browse and trace chains of narration in exact recorded order, inspect each link without losing context, and jump straight to the associated hadith.",
                    badgeText = if (totalSanads > 0) "Online + $totalSanads Chains" else "Interactive Chain View",
                    highlighted = false,
                    testTag = "advanced_card_sanad_explorer",
                    onClick = onExploreSanadsClick
                ) {
                    SanadChainIcon(
                        size = 26.dp,
                        tint = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen,
                        accent = SadaqahColors.AntiqueGold
                    )
                }

                // Beginner-friendly Glossary (expandable)
                GlossaryExpandableCard()

                RosetteDivider(modifier = Modifier.padding(horizontal = 24.dp))

                // Hadith-KG Research Database (hadith-app.db) Download Option
                if (researchDbManager != null) {
                    HadithAppDbResearchSectionCard(downloadManager = researchDbManager)
                    RosetteDivider(modifier = Modifier.padding(horizontal = 24.dp))
                }

                // Discreet Offline & Library Access Row (not dominating the hub)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.cardIvory,
                    border = BorderStroke(1.dp, colors.cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("advanced_card_databases")
                        .clickable(onClick = onHadithDatabasesClick)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DatabaseStackIcon(
                            size = 24.dp,
                            tint = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen,
                            accent = SadaqahColors.AntiqueGold
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Library & Offline Access",
                                fontFamily = LoraFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.5.sp,
                                color = colors.textPrimary
                            )
                            Text(
                                text = if (installedCount > 0) {
                                    "Online mode active · $installedCount offline library ready"
                                } else {
                                    "Download the full Hadith KG library for offline study"
                                },
                                fontSize = 12.sp,
                                color = colors.textSecondary
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "Open Library and Offline Access",
                            tint = colors.textSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Source: EmadJumaah/hadith-kg (CC-BY-4.0) · Original Arabic preserved verbatim; missing fields shown honestly without fabrication.",
                    fontSize = 11.5.sp,
                    lineHeight = 16.5.sp,
                    color = colors.textMuted,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
    }

    if (showGlossaryDialog) {
        FullGlossaryDialog(onDismiss = { showGlossaryDialog = false })
    }
}

@Composable
private fun ResearchSectionCard(
    titleEnglish: String,
    titleArabic: String,
    description: String,
    badgeText: String,
    highlighted: Boolean,
    testTag: String,
    onClick: () -> Unit,
    icon: @Composable () -> Unit
) {
    val colors = LocalSadaqahColors.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.cardIvory,
        border = BorderStroke(
            width = if (highlighted) 1.5.dp else 1.dp,
            color = if (highlighted) colors.cardBorderGold else colors.cardBorder
        ),
        shadowElevation = if (highlighted) 3.dp else 1.5.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (highlighted) {
                        if (colors.isDark) colors.collectionPrimary.copy(alpha = 0.45f) else SadaqahColors.SageSurface
                    } else {
                        colors.canvasBackground
                    },
                    border = BorderStroke(1.dp, if (highlighted) colors.cardBorderGold else colors.cardBorder),
                    modifier = Modifier.size(50.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) { icon() }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = titleEnglish,
                        fontFamily = LoraFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = colors.textPrimary
                    )
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        Text(
                            text = titleArabic,
                            fontFamily = NotoNaskhArabicFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
                        )
                    }
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Open $titleEnglish",
                    tint = colors.textSecondary
                )
            }

            Text(
                text = description,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = colors.textSecondary
            )

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (highlighted) {
                    SadaqahColors.ForestGreen
                } else if (colors.isDark) {
                    colors.collectionPrimary.copy(alpha = 0.45f)
                } else {
                    SadaqahColors.SageSurface
                },
                border = if (highlighted) null else BorderStroke(0.8.dp, colors.cardBorder)
            ) {
                Text(
                    text = badgeText,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (highlighted) {
                        SadaqahColors.WarmIvory
                    } else if (colors.isDark) {
                        colors.goldAccent
                    } else {
                        SadaqahColors.ForestGreen
                    },
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun MiniResearchStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            fontFamily = LoraFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            color = SadaqahColors.MutedGold
        )
        Text(
            text = label,
            fontSize = 10.5.sp,
            color = SadaqahColors.WarmIvory.copy(alpha = 0.85f)
        )
    }
}
