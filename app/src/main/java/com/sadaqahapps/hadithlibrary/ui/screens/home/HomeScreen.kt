package com.sadaqahapps.hadithlibrary.ui.screens.home

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahInstallState
import com.sadaqahapps.hadithlibrary.data.local.entity.CollectionEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.UserPreferencesEntity
import com.sadaqahapps.hadithlibrary.data.local.model.HadithWithContext
import com.sadaqahapps.hadithlibrary.data.local.model.LibraryProgressStats
import com.sadaqahapps.hadithlibrary.data.search.ArabicTextNormalizer
import com.sadaqahapps.hadithlibrary.ui.components.BookmarkDuotoneIcon
import com.sadaqahapps.hadithlibrary.ui.components.DuaFooterBanner
import com.sadaqahapps.hadithlibrary.ui.components.FolderDuotoneIcon
import com.sadaqahapps.hadithlibrary.ui.components.LibraryHeroEnvironment
import com.sadaqahapps.hadithlibrary.ui.components.MemoriseMindIcon
import com.sadaqahapps.hadithlibrary.ui.components.MosqueWatermarkCanvas
import com.sadaqahapps.hadithlibrary.ui.components.OpenBookDuotoneIcon
import com.sadaqahapps.hadithlibrary.ui.components.QuizRosetteIcon
import com.sadaqahapps.hadithlibrary.ui.components.RosetteDivider
import com.sadaqahapps.hadithlibrary.ui.components.SectionHeadingWithRosette
import com.sadaqahapps.hadithlibrary.ui.components.StackedBooksIcon
import com.sadaqahapps.hadithlibrary.ui.theme.ArabicFontChoice
import com.sadaqahapps.hadithlibrary.ui.theme.LocalSadaqahColors
import com.sadaqahapps.hadithlibrary.ui.theme.LoraFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.SadaqahColors
import com.sadaqahapps.hadithlibrary.ui.theme.arabicReadingTextStyle

@Composable
fun HomeScreen(
    onSettingsClick: () -> Unit,
    hadithOfTheDay: HadithWithContext?,
    collections: List<CollectionEntity>,
    progressStats: LibraryProgressStats,
    preferences: UserPreferencesEntity,
    onReadHadithClick: (Long) -> Unit,
    onSeeAllCollectionsClick: () -> Unit,
    onCollectionClick: (Long) -> Unit,
    onImportDatasetClick: () -> Unit,
    onBookmarksClick: () -> Unit,
    onFoldersClick: () -> Unit,
    onMemoriseClick: () -> Unit,
    onQuizClick: () -> Unit,
    onProgressDetailClick: () -> Unit,
    onOpenLibraryClick: () -> Unit = onSeeAllCollectionsClick,
    onSearchClick: () -> Unit = {},
    installerState: SunnahInstallState = SunnahInstallState.Idle,
    modifier: Modifier = Modifier
) {
    val colors = LocalSadaqahColors.current
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvasBackground)
            .verticalScroll(scrollState)
    ) {
        LibraryHeroEnvironment(
            onSettingsClick = onSettingsClick
        ) {
            HadithOfTheDayCard(
                hadith = hadithOfTheDay,
                preferences = preferences,
                installerState = installerState,
                onReadClick = { hadithOfTheDay?.let { onReadHadithClick(it.id) } },
                onImportDatasetClick = onImportDatasetClick
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 840.dp)
                .align(Alignment.CenterHorizontally)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            HadithLibraryHomeEntry(
                collectionsCount = collections.size,
                totalHadiths = progressStats.totalHadithsInstalled,
                onOpenLibraryClick = onOpenLibraryClick,
                onSearchClick = onSearchClick
            )

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeadingWithRosette(
                    title = "Explore Collections",
                    trailingAction = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("home_see_all_collections_button")
                                .clickable(onClick = onSeeAllCollectionsClick)
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "See All",
                                color = colors.textPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "See all collections",
                                tint = colors.textPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                )

                if (collections.isEmpty()) {
                    EmptyCollectionsHomeCard(onImportDatasetClick = onImportDatasetClick)
                } else {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(vertical = 2.dp)
                    ) {
                        itemsIndexed(collections, key = { _, col -> col.id }) { index, collection ->
                            ExploreCollectionCard(
                                collection = collection,
                                styleIndex = index,
                                onClick = { onCollectionClick(collection.id) }
                            )
                        }
                        item {
                            OtherCollectionsCard(onClick = onSeeAllCollectionsClick)
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeadingWithRosette(title = "Your Study Tools")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StudyToolTile(
                        title = "Bookmarks &\nNotes",
                        backgroundColor = colors.studyToolBookmarks,
                        onClick = onBookmarksClick,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("study_tool_bookmarks")
                    ) {
                        BookmarkDuotoneIcon(size = 24.dp, tint = SadaqahColors.ForestGreen)
                    }
                    StudyToolTile(
                        title = "Study\nFolders",
                        backgroundColor = colors.studyToolFolders,
                        onClick = onFoldersClick,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("study_tool_folders")
                    ) {
                        FolderDuotoneIcon(size = 24.dp, tint = SadaqahColors.ForestGreen)
                    }
                    StudyToolTile(
                        title = "Memorise\n(Hide Words)",
                        backgroundColor = colors.studyToolMemorise,
                        onClick = onMemoriseClick,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("study_tool_memorise")
                    ) {
                        MemoriseMindIcon(size = 24.dp, tint = SadaqahColors.ForestGreen)
                    }
                    StudyToolTile(
                        title = "Knowledge\nQuiz",
                        backgroundColor = colors.studyToolQuiz,
                        onClick = onQuizClick,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("study_tool_quiz")
                    ) {
                        QuizRosetteIcon(size = 24.dp, tint = SadaqahColors.ForestGreen)
                    }
                }
            }

            LearningProgressHomeCard(
                stats = progressStats,
                onClick = onProgressDetailClick
            )

            DuaFooterBanner()

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun HadithLibraryHomeEntry(
    collectionsCount: Int,
    totalHadiths: Int,
    onOpenLibraryClick: () -> Unit,
    onSearchClick: () -> Unit
) {
    val colors = LocalSadaqahColors.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("home_hadith_library_card")
                .clickable(onClick = onOpenLibraryClick),
            shape = RoundedCornerShape(16.dp),
            color = SadaqahColors.ForestGreen,
            border = BorderStroke(1.2.dp, SadaqahColors.MutedGold),
            shadowElevation = 4.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OpenBookDuotoneIcon(
                    size = 32.dp,
                    primaryColor = SadaqahColors.MutedGold,
                    accentColor = SadaqahColors.WarmIvory
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Hadith Library",
                        color = SadaqahColors.WarmIvory,
                        fontFamily = LoraFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                    Text(
                        text = if (totalHadiths > 0) {
                            "$collectionsCount collections • $totalHadiths hadiths offline"
                        } else {
                            "Browse collections, books, chapters & authentic gradings"
                        },
                        color = SadaqahColors.WarmIvory.copy(alpha = 0.88f),
                        fontSize = 12.5.sp
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Open Hadith Library",
                    tint = SadaqahColors.MutedGold
                )
            }
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("home_search_library_button")
                .clickable(onClick = onSearchClick),
            shape = RoundedCornerShape(14.dp),
            color = colors.cardIvory,
            border = BorderStroke(1.dp, colors.cardBorderGold)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Search Hadith Library",
                    tint = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Search Arabic, English, hadith #, or reference…",
                    color = colors.textSecondary,
                    fontSize = 13.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun HadithOfTheDayCard(
    hadith: HadithWithContext?,
    preferences: UserPreferencesEntity,
    installerState: SunnahInstallState = SunnahInstallState.Idle,
    onReadClick: () -> Unit,
    onImportDatasetClick: () -> Unit
) {
    val colors = LocalSadaqahColors.current
    val context = LocalContext.current

    Box(modifier = Modifier.fillMaxWidth()) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 14.dp),
            shape = RoundedCornerShape(18.dp),
            color = colors.cardIvory,
            border = BorderStroke(1.2.dp, colors.cardBorderGold),
            shadowElevation = 5.dp
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                MosqueWatermarkCanvas(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .size(86.dp)
                        .padding(start = 6.dp, bottom = 6.dp),
                    tint = colors.goldAccent.copy(alpha = 0.14f)
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 24.dp, bottom = 16.dp, start = 18.dp, end = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (hadith == null) {
                        val isAutoIndexing = installerState is SunnahInstallState.VerifyingChecksum ||
                            installerState is SunnahInstallState.Importing
                        if (isAutoIndexing) {
                            androidx.compose.material3.CircularProgressIndicator(
                                modifier = Modifier.size(28.dp),
                                color = SadaqahColors.ForestGreen
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Indexing Offline Hadith Library…",
                                fontFamily = LoraFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 17.sp,
                                color = colors.textPrimary,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            val progressSubtitle = when (installerState) {
                                is SunnahInstallState.VerifyingChecksum -> "Verifying offline bundle checksum…"
                                is SunnahInstallState.Importing -> {
                                    val countPart = if (installerState.totalCollections != null) {
                                        "${installerState.processedCollections}/${installerState.totalCollections} collections"
                                    } else {
                                        "${installerState.processedCollections} collections"
                                    }
                                    val colPart = installerState.currentCollectionName?.let { " • $it" }.orEmpty()
                                    "Preparing Sunnah.com v${installerState.sourceVersion} ($countPart$colPart)"
                                }
                                else -> ""
                            }
                            Text(
                                text = progressSubtitle,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = colors.textSecondary,
                                textAlign = TextAlign.Center
                            )
                        } else {
                            Text(
                                text = "No Hadith Dataset Installed Yet",
                                fontFamily = LoraFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 17.sp,
                                color = colors.textPrimary,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "To preserve authenticity, SadaqahApps does not ship fabricated or placeholder hadiths. Import a verified offline collection dataset to begin studying.",
                                fontSize = 13.5.sp,
                                lineHeight = 20.sp,
                                color = colors.textSecondary,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Button(
                                onClick = onImportDatasetClick,
                                shape = RoundedCornerShape(24.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SadaqahColors.ForestGreen,
                                    contentColor = SadaqahColors.WarmIvory
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("home_import_dataset_button")
                            ) {
                                OpenBookDuotoneIcon(size = 18.dp, primaryColor = SadaqahColors.MutedGold)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Import Verified Dataset", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    } else {
                        val arabicFont = runCatching {
                            ArabicFontChoice.valueOf(preferences.arabicFontChoice)
                        }.getOrDefault(ArabicFontChoice.CLASSIC_NASKH)

                        val rawArabic = hadith.arabicText
                        if (!rawArabic.isNullOrBlank()) {
                            val displayArabic = if (preferences.showArabicDiacritics) {
                                rawArabic
                            } else {
                                ArabicTextNormalizer.stripDiacritics(rawArabic)
                            }
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                                Text(
                                    text = displayArabic,
                                    style = arabicReadingTextStyle(
                                        fontSizeSp = (preferences.arabicFontSizeSp).coerceIn(18f, 26f),
                                        fontChoice = arabicFont
                                    ),
                                    color = colors.arabicText,
                                    textAlign = TextAlign.Center,
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                        }

                        if (!hadith.englishText.isNullOrBlank()) {
                            Text(
                                text = hadith.englishText,
                                fontFamily = LoraFontFamily,
                                fontSize = 14.5.sp,
                                lineHeight = 21.sp,
                                color = colors.textPrimary,
                                textAlign = TextAlign.Center,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                        }

                        RosetteDivider(modifier = Modifier.padding(horizontal = 24.dp))
                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            text = "${hadith.collectionNameEnglish}  •  ${hadith.bookTitleEnglish}",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.textSecondary,
                            textAlign = TextAlign.Center
                        )

                        if (!hadith.grading.isNullOrBlank()) {
                            val gradingText = if (!hadith.gradingScholar.isNullOrBlank()) {
                                "${hadith.grading} (${hadith.gradingScholar})"
                            } else {
                                hadith.grading
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = gradingText,
                                fontSize = 11.5.sp,
                                color = SadaqahColors.SemanticSuccess,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onReadClick,
                                shape = RoundedCornerShape(24.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SadaqahColors.ForestGreen,
                                    contentColor = SadaqahColors.WarmIvory
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("home_read_hadith_button")
                            ) {
                                OpenBookDuotoneIcon(
                                    size = 18.dp,
                                    primaryColor = SadaqahColors.WarmIvory,
                                    accentColor = SadaqahColors.ForestGreen
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Read Hadith",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.5.sp
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            IconButton(
                                onClick = {
                                    val shareBody = buildString {
                                        if (!hadith.arabicText.isNullOrBlank()) appendLine(hadith.arabicText)
                                        if (!hadith.englishText.isNullOrBlank()) {
                                            appendLine()
                                            appendLine(hadith.englishText)
                                        }
                                        appendLine()
                                        if (hadith.hadithNumber.isNotBlank()) {
                                            append("${hadith.collectionNameEnglish} #${hadith.hadithNumber}")
                                        } else {
                                            append(hadith.collectionNameEnglish)
                                        }
                                    }
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, shareBody)
                                    }
                                    context.startActivity(Intent.createChooser(intent, "Share Hadith"))
                                },
                                modifier = Modifier.testTag("home_share_hadith_button")
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(22.dp),
                                    color = colors.cardIvory,
                                    border = BorderStroke(1.dp, colors.cardBorderGold),
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.Share,
                                            contentDescription = "Share Hadith",
                                            tint = SadaqahColors.ForestGreen,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Surface(
            modifier = Modifier.align(Alignment.TopCenter),
            shape = RoundedCornerShape(18.dp),
            color = SadaqahColors.ForestGreen,
            border = BorderStroke(1.2.dp, SadaqahColors.MutedGold),
            shadowElevation = 6.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = null,
                    tint = SadaqahColors.MutedGold,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Hadith of the Day",
                    color = SadaqahColors.WarmIvory,
                    fontFamily = LoraFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
            }
        }
    }
}

@Composable
private fun EmptyCollectionsHomeCard(onImportDatasetClick: () -> Unit) {
    val colors = LocalSadaqahColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.cardIvory,
        border = BorderStroke(1.dp, colors.cardBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StackedBooksIcon(size = 32.dp, tint = SadaqahColors.ForestGreen)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "No collections imported",
                    color = colors.textPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
                Text(
                    text = "Import Bukhari, Muslim, or other verified JSON datasets for offline reading.",
                    color = colors.textSecondary,
                    fontSize = 12.sp
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            OutlinedButton(
                onClick = onImportDatasetClick,
                border = BorderStroke(1.dp, SadaqahColors.ForestGreen),
                modifier = Modifier.testTag("home_empty_import_button")
            ) {
                Text("Import", color = SadaqahColors.ForestGreen, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun ExploreCollectionCard(
    collection: CollectionEntity,
    styleIndex: Int,
    onClick: () -> Unit
) {
    val isPrimary = styleIndex % 2 == 0
    val bgBrush = if (isPrimary) {
        Brush.linearGradient(listOf(SadaqahColors.ForestGreen, SadaqahColors.DarkEmerald))
    } else {
        Brush.linearGradient(listOf(SadaqahColors.OliveEmerald, Color(0xFF4A6F3B)))
    }

    Surface(
        modifier = Modifier
            .width(136.dp)
            .height(92.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        shadowElevation = 3.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(bgBrush)
                .padding(11.dp)
        ) {
            MosqueWatermarkCanvas(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .size(56.dp),
                tint = Color.Black.copy(alpha = 0.14f)
            )
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                OpenBookDuotoneIcon(
                    size = 24.dp,
                    primaryColor = SadaqahColors.MutedGold,
                    accentColor = SadaqahColors.ForestGreen
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = collection.nameEnglish,
                        color = SadaqahColors.WarmIvory,
                        fontFamily = LoraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        lineHeight = 16.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = SadaqahColors.WarmIvory.copy(alpha = 0.85f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun OtherCollectionsCard(onClick: () -> Unit) {
    val colors = LocalSadaqahColors.current
    Surface(
        modifier = Modifier
            .width(136.dp)
            .height(92.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = colors.collectionTertiary,
        border = BorderStroke(1.dp, colors.cardBorder),
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(11.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            StackedBooksIcon(size = 28.dp, tint = SadaqahColors.ForestGreen)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Other Collections",
                    color = colors.textPrimary,
                    fontFamily = LoraFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp,
                    maxLines = 2,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = colors.textPrimary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun StudyToolTile(
    title: String,
    backgroundColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit
) {
    val colors = LocalSadaqahColors.current
    Surface(
        modifier = modifier
            .height(96.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = backgroundColor,
        border = BorderStroke(1.dp, colors.cardBorder),
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            icon()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = title,
                    color = colors.textPrimary,
                    fontSize = 11.sp,
                    lineHeight = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    maxLines = 2
                )
            }
        }
    }
}

@Composable
private fun LearningProgressHomeCard(
    stats: LibraryProgressStats,
    onClick: () -> Unit
) {
    val colors = LocalSadaqahColors.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home_learning_progress_card")
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = colors.cardIvory,
        border = BorderStroke(1.dp, colors.cardBorder)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SectionHeadingWithRosette(
                title = "Learning Progress",
                trailingAction = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Open progress",
                        tint = colors.textSecondary
                    )
                }
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatCell(
                    label = "Hadith Installed",
                    value = stats.totalHadithsInstalled.toString(),
                    modifier = Modifier.weight(1f)
                )
                StatCell(
                    label = "Bookmarks",
                    value = stats.bookmarksCount.toString(),
                    modifier = Modifier.weight(1f)
                )
                StatCell(
                    label = "Study Folders",
                    value = stats.foldersCount.toString(),
                    modifier = Modifier.weight(1f)
                )
                StatCell(
                    label = "Memorised",
                    value = stats.memorisedHadithsCount.toString(),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun StatCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val colors = LocalSadaqahColors.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = colors.canvasBackground,
        border = BorderStroke(0.8.dp, colors.cardBorder)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen,
                fontFamily = LoraFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                color = colors.textSecondary,
                fontSize = 10.5.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
