package com.sadaqahapps.hadithlibrary.ui.screens.study

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sadaqahapps.hadithlibrary.data.local.entity.MemorisationProgressEntity
import com.sadaqahapps.hadithlibrary.data.repository.HadithRepository
import com.sadaqahapps.hadithlibrary.ui.components.TopBarHomeButton
import com.sadaqahapps.hadithlibrary.ui.theme.LocalSadaqahColors
import com.sadaqahapps.hadithlibrary.ui.theme.LoraFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.NotoNaskhArabicFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.SadaqahColors
import kotlinx.coroutines.launch

enum class MemoriseLanguageMode(val label: String) {
    ARABIC("Arabic Only"),
    ENGLISH("Translation Only"),
    BOTH("Arabic & Translation")
}

enum class MemoriseMaskMode(val label: String) {
    HIDE_WORDS("Hide Words"),
    FIRST_LETTER("First-Letter Cue"),
    HIDE_SECTIONS("Hide Selected Sections"),
    HIDE_ALL("Hide Entire Text")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MemorisationScreen(
    initialHadithId: Long?,
    repository: HadithRepository,
    onBackClick: () -> Unit,
    onPickFromBookmarksClick: () -> Unit,
    onHomeClick: (() -> Unit)? = null
) {
    val colors = LocalSadaqahColors.current
    val scope = rememberCoroutineScope()

    var activeHadithId by remember { mutableStateOf(initialHadithId) }
    var showSwitchDialog by remember { mutableStateOf(false) }
    val bookmarks by repository.observeBookmarkedHadiths().collectAsState(initial = emptyList())

    LaunchedEffect(initialHadithId, bookmarks) {
        if (activeHadithId == null) {
            activeHadithId = bookmarks.firstOrNull()?.id ?: repository.getHadithOfTheDayId()
        }
    }

    val hadithFlow = remember(activeHadithId) {
        activeHadithId?.let { repository.observeHadith(it) }
    }
    val hadith = hadithFlow?.collectAsState(initial = null)?.value
    val progressFlow = remember(activeHadithId) {
        activeHadithId?.let { repository.observeMemorisationProgress(it) }
    }
    val savedProgress = progressFlow?.collectAsState(initial = null)?.value

    var languageMode by remember { mutableStateOf(MemoriseLanguageMode.BOTH) }
    var maskMode by remember { mutableStateOf(MemoriseMaskMode.HIDE_WORDS) }
    var difficulty by remember { mutableFloatStateOf(0.4f) }
    var sessionReps by remember { mutableIntStateOf(0) }
    val revealedIndices = remember { mutableStateMapOf<String, Boolean>() }
    val hiddenSections = remember { mutableStateMapOf<String, Boolean>() }

    LaunchedEffect(activeHadithId, maskMode, difficulty) {
        revealedIndices.clear()
        hiddenSections.clear()
    }

    Scaffold(
        containerColor = colors.canvasBackground,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Memorisation Studio",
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
                    if (bookmarks.isNotEmpty()) {
                        TextButton(
                            onClick = { showSwitchDialog = true },
                            modifier = Modifier.testTag("memorise_switch_button")
                        ) {
                            Text("Switch", color = SadaqahColors.MutedGold)
                        }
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (hadith == null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.cardIvory,
                    border = BorderStroke(1.dp, colors.cardBorderGold),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Select a Hadith to Memorise",
                            fontFamily = LoraFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 17.sp,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "Open any hadith from a collection or bookmark and tap Memorise, or import a dataset first.",
                            fontSize = 13.sp,
                            color = colors.textSecondary
                        )
                        OutlinedButton(onClick = onPickFromBookmarksClick) {
                            Text("View Bookmarks")
                        }
                    }
                }
                return@Scaffold
            }

            Text(
                text = "${hadith.collectionNameEnglish} #${hadith.hadithNumber}  •  ${hadith.bookTitleEnglish}",
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.5.sp,
                color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
            )

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.cardIvory,
                border = BorderStroke(1.dp, colors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Practice Mode", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, color = colors.textPrimary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MemoriseLanguageMode.entries.forEach { mode ->
                            FilterChip(
                                selected = languageMode == mode,
                                onClick = { languageMode = mode },
                                label = { Text(mode.label, fontSize = 11.5.sp) }
                            )
                        }
                    }

                    Text("Concealment Method", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, color = colors.textPrimary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MemoriseMaskMode.entries.forEach { m ->
                            FilterChip(
                                selected = maskMode == m,
                                onClick = { maskMode = m },
                                label = { Text(m.label, fontSize = 11.5.sp) }
                            )
                        }
                    }

                    if (maskMode == MemoriseMaskMode.HIDE_WORDS) {
                        Column {
                            Text(
                                text = "Difficulty (Hidden Words): ${(difficulty * 100).toInt()}%",
                                fontSize = 12.5.sp,
                                color = colors.textSecondary
                            )
                            Slider(
                                value = difficulty,
                                onValueChange = { difficulty = it },
                                valueRange = 0.15f..0.90f
                            )
                        }
                    }
                }
            }

            if (languageMode == MemoriseLanguageMode.ARABIC || languageMode == MemoriseLanguageMode.BOTH) {
                hadith.arabicText?.let { arabic ->
                    if (maskMode == MemoriseMaskMode.HIDE_SECTIONS) {
                        SectionToggleCard(
                            heading = "Arabic Sections (Tap any section to hide or reveal)",
                            sourceText = arabic,
                            isRtl = true,
                            keyPrefix = "sec_ar",
                            hiddenSections = hiddenSections
                        )
                    } else {
                        MemorisableTextCard(
                            heading = "Arabic Text (Tap hidden tokens to reveal)",
                            sourceText = arabic,
                            isRtl = true,
                            maskMode = maskMode,
                            difficulty = difficulty,
                            keyPrefix = "ar",
                            revealedMap = revealedIndices
                        )
                    }
                }
            }

            if (languageMode == MemoriseLanguageMode.ENGLISH || languageMode == MemoriseLanguageMode.BOTH) {
                hadith.englishText?.let { english ->
                    if (maskMode == MemoriseMaskMode.HIDE_SECTIONS) {
                        SectionToggleCard(
                            heading = "Translation Sections (Tap any section to hide or reveal)",
                            sourceText = english,
                            isRtl = false,
                            keyPrefix = "sec_en",
                            hiddenSections = hiddenSections
                        )
                    } else {
                        MemorisableTextCard(
                            heading = "English Translation (Tap hidden tokens to reveal)",
                            sourceText = english,
                            isRtl = false,
                            maskMode = maskMode,
                            difficulty = difficulty,
                            keyPrefix = "en",
                            revealedMap = revealedIndices
                        )
                    }
                }
            }

            val totalReps = (savedProgress?.repetitionsCompleted ?: 0) + sessionReps
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        revealedIndices.clear()
                        hiddenSections.clear()
                        sessionReps += 1
                        scope.launch {
                            repository.updateMemorisationEntity(
                                MemorisationProgressEntity(
                                    id = savedProgress?.id ?: 0,
                                    hadithId = hadith.id,
                                    studyLanguageMode = languageMode.name,
                                    difficultyPercent = (difficulty * 100).toInt(),
                                    repetitionsCompleted = (savedProgress?.repetitionsCompleted ?: 0) + 1,
                                    isMastered = savedProgress?.isMastered ?: false
                                )
                            )
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("memorise_repeat_button")
                ) {
                    Text("Repeat Review ($totalReps)")
                }

                Button(
                    onClick = {
                        val nextMastered = !(savedProgress?.isMastered ?: false)
                        scope.launch {
                            repository.updateMemorisationEntity(
                                MemorisationProgressEntity(
                                    id = savedProgress?.id ?: 0,
                                    hadithId = hadith.id,
                                    studyLanguageMode = languageMode.name,
                                    difficultyPercent = (difficulty * 100).toInt(),
                                    repetitionsCompleted = (savedProgress?.repetitionsCompleted ?: 0).coerceAtLeast(1),
                                    isMastered = nextMastered
                                )
                            )
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SadaqahColors.ForestGreen),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("memorise_mastered_button")
                ) {
                    Text(if (savedProgress?.isMastered == true) "Mastered ✓" else "Mark Mastered")
                }
            }
        }
    }

    if (showSwitchDialog) {
        AlertDialog(
            onDismissRequest = { showSwitchDialog = false },
            title = { Text("Switch Memorisation Hadith") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    bookmarks.forEach { bm ->
                        TextButton(
                            onClick = {
                                activeHadithId = bm.id
                                sessionReps = 0
                                showSwitchDialog = false
                            }
                        ) {
                            Text("${bm.collectionNameEnglish} #${bm.hadithNumber}")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSwitchDialog = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun SectionToggleCard(
    heading: String,
    sourceText: String,
    isRtl: Boolean,
    keyPrefix: String,
    hiddenSections: MutableMap<String, Boolean>
) {
    val colors = LocalSadaqahColors.current
    val clauses = remember(sourceText) {
        val split = sourceText.split(Regex("(?<=[.!؟،,;:])\\s+")).filter { it.isNotBlank() }
        if (split.size >= 2) {
            split
        } else {
            val words = sourceText.split(Regex("\\s+")).filter { it.isNotBlank() }
            words.chunked((words.size / 3).coerceAtLeast(4)).map { it.joinToString(" ") }
        }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.cardIvory,
        border = BorderStroke(1.dp, colors.cardBorderGold),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(heading, fontSize = 12.sp, color = colors.textSecondary)
            CompositionLocalProvider(
                LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    clauses.forEachIndexed { idx, clause ->
                        val key = "${keyPrefix}_$idx"
                        val isHidden = hiddenSections[key] == true
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isHidden) SadaqahColors.SageSurface else colors.canvasBackground,
                            border = BorderStroke(1.dp, if (isHidden) SadaqahColors.ForestGreen else colors.cardBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { hiddenSections[key] = !isHidden }
                        ) {
                            Text(
                                text = if (isHidden) "Section ${idx + 1} hidden — tap to reveal" else clause,
                                fontFamily = if (isRtl && !isHidden) NotoNaskhArabicFontFamily else LoraFontFamily,
                                fontSize = if (isRtl && !isHidden) 19.sp else 14.5.sp,
                                color = if (isHidden) SadaqahColors.ForestGreen else colors.textPrimary,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MemorisableTextCard(
    heading: String,
    sourceText: String,
    isRtl: Boolean,
    maskMode: MemoriseMaskMode,
    difficulty: Float,
    keyPrefix: String,
    revealedMap: MutableMap<String, Boolean>
) {
    val colors = LocalSadaqahColors.current
    val words = remember(sourceText) { sourceText.split(Regex("\\s+")).filter { it.isNotEmpty() } }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.cardIvory,
        border = BorderStroke(1.dp, colors.cardBorderGold),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(heading, fontSize = 12.sp, color = colors.textSecondary, modifier = Modifier.weight(1f))
                TextButton(
                    onClick = {
                        words.indices.forEach { idx -> revealedMap["${keyPrefix}_$idx"] = true }
                    },
                    modifier = Modifier.testTag("memorise_reveal_all_${keyPrefix}_button")
                ) {
                    Text(
                        text = "Reveal All",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
                    )
                }
            }

            CompositionLocalProvider(
                LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    words.forEachIndexed { index, word ->
                        val tokenKey = "${keyPrefix}_$index"
                        val isManuallyRevealed = revealedMap[tokenKey] == true
                        val shouldMask = when (maskMode) {
                            MemoriseMaskMode.HIDE_ALL -> true
                            MemoriseMaskMode.HIDE_SECTIONS -> false
                            MemoriseMaskMode.FIRST_LETTER -> true
                            MemoriseMaskMode.HIDE_WORDS -> {
                                val step = ((index * 37 + 13) % 100) / 100f
                                step < difficulty
                            }
                        } && !isManuallyRevealed

                        val rendered = if (!shouldMask) {
                            word
                        } else if (maskMode == MemoriseMaskMode.FIRST_LETTER && word.isNotEmpty()) {
                            "${word.first()}•••"
                        } else {
                            "•••••"
                        }

                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (shouldMask) SadaqahColors.SageSurface else colors.cardIvory,
                            border = if (shouldMask) BorderStroke(0.8.dp, SadaqahColors.ForestGreen.copy(alpha = 0.4f)) else null,
                            modifier = if (shouldMask) {
                                Modifier
                                    .minimumInteractiveComponentSize()
                                    .clickable { revealedMap[tokenKey] = true }
                            } else {
                                Modifier
                            }
                        ) {
                            Text(
                                text = rendered,
                                fontFamily = if (isRtl) NotoNaskhArabicFontFamily else LoraFontFamily,
                                fontSize = if (isRtl) 20.sp else 15.5.sp,
                                color = if (shouldMask) SadaqahColors.ForestGreen else colors.textPrimary,
                                modifier = Modifier.padding(horizontal = if (shouldMask) 8.dp else 2.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
