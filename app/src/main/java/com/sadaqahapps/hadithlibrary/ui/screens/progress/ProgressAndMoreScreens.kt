package com.sadaqahapps.hadithlibrary.ui.screens.progress

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sadaqahapps.hadithlibrary.data.local.model.LibraryProgressStats
import com.sadaqahapps.hadithlibrary.data.repository.HadithRepository
import com.sadaqahapps.hadithlibrary.ui.components.AcademicStudiesIcon
import com.sadaqahapps.hadithlibrary.ui.components.BookmarkDuotoneIcon
import com.sadaqahapps.hadithlibrary.ui.components.MemoriseMindIcon
import com.sadaqahapps.hadithlibrary.ui.components.QuizRosetteIcon
import com.sadaqahapps.hadithlibrary.ui.components.SectionHeadingWithRosette
import com.sadaqahapps.hadithlibrary.ui.components.StackedBooksIcon
import com.sadaqahapps.hadithlibrary.ui.theme.LocalSadaqahColors
import com.sadaqahapps.hadithlibrary.ui.theme.LoraFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.SadaqahColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProgressScreen(
    stats: LibraryProgressStats,
    repository: HadithRepository,
    modifier: Modifier = Modifier
) {
    val colors = LocalSadaqahColors.current
    val recentQuizzes by repository.observeRecentQuizAttempts().collectAsState(initial = emptyList())

    Scaffold(
        modifier = modifier,
        containerColor = colors.canvasBackground,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Learning Progress",
                        fontFamily = LoraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        color = SadaqahColors.WarmIvory
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SadaqahColors.ForestGreen)
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.cardIvory,
                    border = BorderStroke(1.dp, colors.cardBorderGold),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionHeadingWithRosette(title = "Library & Study Summary")
                        MetricRow("Collections Installed", stats.totalCollectionsInstalled.toString())
                        MetricRow("Total Hadiths Available", stats.totalHadithsInstalled.toString())
                        MetricRow("Saved Bookmarks", stats.bookmarksCount.toString())
                        MetricRow("Personal Notes", stats.notesCount.toString())
                        MetricRow("Study Folders", stats.foldersCount.toString())
                        MetricRow("Hadiths Practised in Memorisation", stats.memorisedHadithsCount.toString())
                        MetricRow("Hadiths Marked Mastered", stats.masteredHadithsCount.toString())
                        MetricRow("Knowledge Quizzes Completed", stats.quizzesTakenCount.toString())
                        MetricRow(
                            "Average Quiz Accuracy",
                            if (stats.quizzesTakenCount == 0) "No quizzes yet" else "${stats.averageQuizAccuracyPercent}%"
                        )
                    }
                }
            }

            item {
                SectionHeadingWithRosette(title = "Recent Quiz History")
            }

            if (recentQuizzes.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.cardIvory,
                        border = BorderStroke(1.dp, colors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "You have not completed any Knowledge Quizzes yet. Start a quiz from Study Tools to track your retention.",
                            fontSize = 13.sp,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            } else {
                items(recentQuizzes, key = { it.id }) { attempt ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.cardIvory,
                        border = BorderStroke(1.dp, colors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(attempt.scopeTitle, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                                Text(
                                    text = "${attempt.correctAnswers} of ${attempt.totalQuestions} correct",
                                    fontSize = 12.5.sp,
                                    color = colors.textSecondary
                                )
                            }
                            val pct = if (attempt.totalQuestions > 0) (attempt.correctAnswers * 100) / attempt.totalQuestions else 0
                            Text(
                                text = "$pct%",
                                fontFamily = LoraFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = SadaqahColors.ForestGreen
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricRow(label: String, value: String) {
    val colors = LocalSadaqahColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 13.5.sp, color = colors.textSecondary)
        Text(value, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = colors.textPrimary)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreScreen(
    onAdvancedStudiesClick: () -> Unit,
    onBookmarksClick: () -> Unit,
    onMemoriseClick: () -> Unit,
    onQuizClick: () -> Unit,
    onAdvancedSearchClick: () -> Unit,
    onCollectionsClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onAboutClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalSadaqahColors.current
    Scaffold(
        modifier = modifier,
        containerColor = colors.canvasBackground,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "More & Study Tools",
                        fontFamily = LoraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        color = SadaqahColors.WarmIvory
                    )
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.cardIvory,
                border = BorderStroke(1.2.dp, colors.cardBorderGold),
                modifier = Modifier.fillMaxWidth()
            ) {
                MoreMenuRow(
                    title = "Advanced Studies | الدراسات المتقدمة",
                    subtitle = "Hadith KG databases, Sanad Explorer & Jarḥ wa Taʿdīl",
                    testTag = "more_advanced_studies_row",
                    onClick = onAdvancedStudiesClick
                ) {
                    AcademicStudiesIcon(size = 24.dp, tint = SadaqahColors.ForestGreen)
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.cardIvory,
                border = BorderStroke(1.dp, colors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    MoreMenuRow(
                        title = "Bookmarks & Notes",
                        subtitle = "Access saved hadith and reflections offline",
                        testTag = "more_bookmarks_row",
                        onClick = onBookmarksClick
                    ) {
                        BookmarkDuotoneIcon(size = 22.dp, tint = SadaqahColors.ForestGreen)
                    }
                    HorizontalDivider(color = colors.cardBorder)
                    MoreMenuRow(
                        title = "Memorisation Studio",
                        subtitle = "Hide words, first-letter cues & repeat practice",
                        testTag = "more_memorise_row",
                        onClick = onMemoriseClick
                    ) {
                        MemoriseMindIcon(size = 22.dp, tint = SadaqahColors.ForestGreen)
                    }
                    HorizontalDivider(color = colors.cardBorder)
                    MoreMenuRow(
                        title = "Knowledge Quiz",
                        subtitle = "Test recall strictly against installed records",
                        testTag = "more_quiz_row",
                        onClick = onQuizClick
                    ) {
                        QuizRosetteIcon(size = 22.dp, tint = SadaqahColors.ForestGreen)
                    }
                    HorizontalDivider(color = colors.cardBorder)
                    MoreMenuRow(
                        title = "Advanced Search",
                        subtitle = "Filter by Arabic, English, narrator, book & topic",
                        testTag = "more_search_row",
                        onClick = onAdvancedSearchClick
                    ) {
                        Icon(Icons.Default.Search, contentDescription = null, tint = SadaqahColors.ForestGreen)
                    }
                    HorizontalDivider(color = colors.cardBorder)
                    MoreMenuRow(
                        title = "Offline Collections & Datasets",
                        subtitle = "Manage installed datasets and provenance",
                        testTag = "more_collections_row",
                        onClick = onCollectionsClick
                    ) {
                        StackedBooksIcon(size = 22.dp, tint = SadaqahColors.ForestGreen)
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
                    MoreMenuRow(
                        title = "Reading & App Settings",
                        subtitle = "Fonts, diacritics, theme & layout preferences",
                        testTag = "more_settings_row",
                        onClick = onSettingsClick
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = null, tint = SadaqahColors.ForestGreen)
                    }
                    HorizontalDivider(color = colors.cardBorder)
                    MoreMenuRow(
                        title = "About SadaqahApps",
                        subtitle = "Authenticity policy & dataset licenses",
                        testTag = "more_about_row",
                        onClick = onAboutClick
                    ) {
                        Icon(Icons.Default.Info, contentDescription = null, tint = SadaqahColors.ForestGreen)
                    }
                }
            }
        }
    }
}

@Composable
private fun MoreMenuRow(
    title: String,
    subtitle: String,
    testTag: String,
    onClick: () -> Unit,
    icon: @Composable () -> Unit
) {
    val colors = LocalSadaqahColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        icon()
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp, color = colors.textPrimary)
            Text(subtitle, fontSize = 12.sp, color = colors.textSecondary)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = colors.textSecondary)
    }
}
