package com.sadaqahapps.hadithlibrary.ui.screens.advanced

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sadaqahapps.hadithlibrary.data.kg.NarratorIdentityGuards
import com.sadaqahapps.hadithlibrary.data.kg.remote.HadithKgOnlineClient
import com.sadaqahapps.hadithlibrary.data.local.entity.AdvancedDatabaseEntity
import com.sadaqahapps.hadithlibrary.data.local.model.ClassicalPassageSearchResult
import com.sadaqahapps.hadithlibrary.data.local.model.ClassicalReviewTier
import com.sadaqahapps.hadithlibrary.data.local.model.ClassicalReviewTierFilter
import com.sadaqahapps.hadithlibrary.data.local.model.ClassicalUserFacingText
import com.sadaqahapps.hadithlibrary.data.local.model.EvidenceClassification
import com.sadaqahapps.hadithlibrary.data.local.model.NarratorSummaryItem
import com.sadaqahapps.hadithlibrary.data.repository.AdvancedStudiesRepository
import com.sadaqahapps.hadithlibrary.data.search.ArabicTextNormalizer
import com.sadaqahapps.hadithlibrary.ui.components.TopBarHomeButton
import com.sadaqahapps.hadithlibrary.ui.theme.LocalSadaqahColors
import com.sadaqahapps.hadithlibrary.ui.theme.LoraFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.NotoNaskhArabicFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.SadaqahColors
import kotlinx.coroutines.launch

private enum class NarratorSearchScope(val label: String) {
    KG_NARRATORS("Hadith-KG Narrators"),
    CLASSICAL_PASSAGES("Classical Rijāl Passages")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SearchNarratorsScreen(
    databases: List<AdvancedDatabaseEntity>,
    repository: AdvancedStudiesRepository,
    initialOnlineMode: Boolean = false,
    onBackClick: () -> Unit,
    onOpenDatabasesClick: () -> Unit,
    onNarratorClick: (databaseId: Long, rawiExternalId: String, fallbackNameArabic: String) -> Unit,
    onHomeClick: (() -> Unit)? = null
) {
    val colors = LocalSadaqahColors.current
    val scope = rememberCoroutineScope()
    val installedDatabases = remember(databases) { databases.filter { it.isInstalled } }

    var searchScope by remember { mutableStateOf(NarratorSearchScope.KG_NARRATORS) }
    var isOnlineMode by remember(initialOnlineMode) {
        mutableStateOf(initialOnlineMode || installedDatabases.isEmpty())
    }
    var searchQuery by remember { mutableStateOf("") }
    var selectedDbFilterId by remember { mutableStateOf<Long?>(null) }
    var selectedTierFilter by remember { mutableStateOf(ClassicalReviewTierFilter.ALL) }
    var isLoadingList by remember { mutableStateOf(false) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var listError by remember { mutableStateOf<String?>(null) }
    var onlineStatusNote by remember { mutableStateOf<String?>(null) }
    var onlineNextCursor by remember { mutableStateOf<Long?>(null) }
    var onlineReachedEnd by remember { mutableStateOf(false) }
    var onlineBytesTotal by remember { mutableStateOf(repository.onlineBytesFetched()) }
    var onlineRequestsTotal by remember { mutableStateOf(repository.onlineRequestCount()) }
    var results by remember { mutableStateOf<List<NarratorSummaryItem>>(emptyList()) }
    var classicalResults by remember { mutableStateOf<List<ClassicalPassageSearchResult>>(emptyList()) }
    var selectedPassageForDialog by remember { mutableStateOf<ClassicalPassageSearchResult?>(null) }
    var showGlossaryDialog by remember { mutableStateOf(false) }

    val preferredProfileDbId = remember(selectedDbFilterId, installedDatabases, isOnlineMode) {
        selectedDbFilterId
            ?: installedDatabases.firstOrNull()?.id
            ?: HadithKgOnlineClient.ONLINE_DATABASE_ID
    }

    fun runSearch() {
        listError = null
        if (searchScope == NarratorSearchScope.CLASSICAL_PASSAGES) {
            scope.launch {
                isLoadingList = true
                runCatching {
                    repository.searchClassicalPassages(
                        query = searchQuery,
                        tierFilter = selectedTierFilter
                    )
                }.onSuccess { list ->
                    classicalResults = list
                }.onFailure { err ->
                    classicalResults = emptyList()
                    listError = err.localizedMessage ?: "Unable to search classical passages."
                }
                isLoadingList = false
            }
            return
        }

        if (isOnlineMode) {
            scope.launch {
                isLoadingList = true
                onlineNextCursor = null
                onlineReachedEnd = false
                runCatching { repository.searchNarratorsOnline(searchQuery, afterRowId = null, limit = 20) }
                    .onSuccess { page ->
                        results = page.items
                        onlineNextCursor = page.nextAfterRowId
                        onlineReachedEnd = page.reachedEnd
                        onlineStatusNote = page.statusNote
                        onlineBytesTotal = page.bytesFetchedTotal
                        onlineRequestsTotal = page.requestCountTotal
                    }
                    .onFailure { err ->
                        results = emptyList()
                        onlineStatusNote = null
                        listError = err.localizedMessage ?: "Unable to fetch narrators online."
                    }
                isLoadingList = false
            }
        } else {
            onlineStatusNote = null
            onlineNextCursor = null
            if (installedDatabases.isEmpty()) {
                results = emptyList()
                return
            }
            scope.launch {
                isLoadingList = true
                results = repository.searchNarrators(searchQuery, selectedDbFilterId)
                isLoadingList = false
            }
        }
    }

    fun loadMoreOnline() {
        val cursor = onlineNextCursor ?: return
        if (isLoadingMore || !isOnlineMode || searchScope != NarratorSearchScope.KG_NARRATORS) return
        scope.launch {
            isLoadingMore = true
            listError = null
            runCatching { repository.searchNarratorsOnline(searchQuery, afterRowId = cursor, limit = 20) }
                .onSuccess { page ->
                    val existing = results.map { it.externalId }.toSet()
                    results = results + page.items.filterNot { it.externalId in existing }
                    onlineNextCursor = page.nextAfterRowId
                    onlineReachedEnd = page.reachedEnd
                    onlineStatusNote = page.statusNote
                    onlineBytesTotal = page.bytesFetchedTotal
                    onlineRequestsTotal = page.requestCountTotal
                }
                .onFailure { err ->
                    listError = err.localizedMessage ?: "Failed to load more narrators."
                }
            isLoadingMore = false
        }
    }

    LaunchedEffect(searchScope, isOnlineMode, installedDatabases.size, selectedDbFilterId, selectedTierFilter) {
        runSearch()
    }

    Scaffold(
        containerColor = colors.canvasBackground,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Search Narrators",
                            fontFamily = LoraFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 18.sp,
                            color = SadaqahColors.WarmIvory
                        )
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                            Text(
                                text = "البحث عن الرواة والمصادر التراثية",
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
                        modifier = Modifier.testTag("search_narrators_back_button")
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
                        modifier = Modifier.testTag("search_narrators_glossary_button")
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
                .padding(padding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 840.dp)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = searchScope == NarratorSearchScope.KG_NARRATORS,
                        onClick = { searchScope = NarratorSearchScope.KG_NARRATORS },
                        label = { Text("Hadith-KG Narrators", fontSize = 12.sp) },
                        modifier = Modifier.testTag("search_scope_kg_narrators")
                    )
                    FilterChip(
                        selected = searchScope == NarratorSearchScope.CLASSICAL_PASSAGES,
                        onClick = { searchScope = NarratorSearchScope.CLASSICAL_PASSAGES },
                        label = { Text("Classical Passages (29)", fontSize = 12.sp) },
                        modifier = Modifier.testTag("search_scope_classical_passages")
                    )
                }

                if (searchScope == NarratorSearchScope.KG_NARRATORS) {
                    AccessModeToggleBar(
                        isOnlineMode = isOnlineMode,
                        offlineCount = installedDatabases.size,
                        onlineBytesTotal = onlineBytesTotal,
                        onlineRequestsTotal = onlineRequestsTotal,
                        onlineStatusNote = onlineStatusNote,
                        testTagPrefix = "search_narrators",
                        onSelectOnline = { isOnlineMode = it }
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (colors.isDark) colors.collectionPrimary.copy(alpha = 0.25f) else SadaqahColors.SageSurface,
                        border = BorderStroke(0.8.dp, SadaqahColors.ForestGreen.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("classical_passages_notice_banner")
                    ) {
                        Text(
                            text = "Ibn Saʿd Vol. 5 (Wellcome Collection PDM 1.0) · Searchable offline with volume, page, and digital scan citations.",
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }

                if (searchScope == NarratorSearchScope.CLASSICAL_PASSAGES || isOnlineMode || installedDatabases.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = {
                                searchQuery = it
                                if (searchScope == NarratorSearchScope.CLASSICAL_PASSAGES) {
                                    runSearch()
                                }
                            },
                            placeholder = {
                                Text(
                                    text = if (searchScope == NarratorSearchScope.CLASSICAL_PASSAGES) {
                                        "Arabic/EN/FR name, kunyah, page (134), or rawi_id"
                                    } else {
                                        "Arabic, EN/FR (Aïcha, Abu Hurairah), kunyah, or ID"
                                    },
                                    fontSize = 13.sp
                                )
                            },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("search_narrators_input")
                        )
                        Button(
                            onClick = { runSearch() },
                            colors = ButtonDefaults.buttonColors(containerColor = SadaqahColors.ForestGreen),
                            modifier = Modifier
                                .height(52.dp)
                                .testTag("search_narrators_submit_button")
                        ) {
                            Icon(Icons.Default.Search, contentDescription = "Search", tint = SadaqahColors.WarmIvory)
                        }
                    }
                }

                if (searchScope == NarratorSearchScope.CLASSICAL_PASSAGES) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ClassicalReviewTierFilter.entries.forEach { filter ->
                            FilterChip(
                                selected = selectedTierFilter == filter,
                                onClick = { selectedTierFilter = filter },
                                label = { Text(filter.displayLabel, fontSize = 11.5.sp) },
                                modifier = Modifier.testTag("classical_tier_filter_${filter.name.lowercase()}")
                            )
                        }
                    }
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TermHelpChip(label = "What is a Rawi?", termKey = "rawi")
                        TermHelpChip(label = "Kunyah", termKey = "kunyah")
                        TermHelpChip(label = "Ṭabaqah", termKey = "tabaqah")
                    }

                    if (!isOnlineMode && installedDatabases.size > 1) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = selectedDbFilterId == null,
                                onClick = { selectedDbFilterId = null },
                                label = { Text("All Libraries") }
                            )
                            installedDatabases.forEach { db ->
                                FilterChip(
                                    selected = selectedDbFilterId == db.id,
                                    onClick = { selectedDbFilterId = db.id },
                                    label = { Text(db.nameEnglish) }
                                )
                            }
                        }
                    }
                }
            }

            if (searchScope == NarratorSearchScope.CLASSICAL_PASSAGES) {
                when {
                    isLoadingList -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = SadaqahColors.ForestGreen)
                        }
                    }

                    listError != null && classicalResults.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = listError!!,
                                fontSize = 13.sp,
                                color = SadaqahColors.SemanticDanger,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    classicalResults.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No classical Rijāl passages matched your filter or query.",
                                fontSize = 13.5.sp,
                                color = colors.textSecondary,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 840.dp)
                                .testTag("classical_passages_list"),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(classicalResults, key = { "classical_${it.passageId}" }) { item ->
                                ClassicalPassageCard(
                                    item = item,
                                    onClick = {
                                        if (item.rawiId != null &&
                                            item.reviewTier != ClassicalReviewTier.TIER_3A_AMBIGUOUS &&
                                            item.reviewTier != ClassicalReviewTier.TIER_3B_UNMATCHED
                                        ) {
                                            onNarratorClick(
                                                preferredProfileDbId,
                                                item.rawiId.toString(),
                                                item.entryHeadingArabic
                                            )
                                        } else {
                                            selectedPassageForDialog = item
                                        }
                                    },
                                    onInspectSource = { selectedPassageForDialog = item }
                                )
                            }
                        }
                    }
                }
            } else if (!isOnlineMode && installedDatabases.isEmpty()) {
                OfflineEmptyPrompt(
                    title = "No Offline Library Downloaded",
                    description = "Switch to Online (Live) or Classical Passages above, or download the full library for offline search across all biographies.",
                    onSwitchOnline = { isOnlineMode = true },
                    onOpenDatabases = onOpenDatabasesClick,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                when {
                    isLoadingList -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = SadaqahColors.ForestGreen)
                        }
                    }

                    listError != null && results.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = listError!!,
                                    fontSize = 13.sp,
                                    color = SadaqahColors.SemanticDanger,
                                    textAlign = TextAlign.Center
                                )
                                Button(
                                    onClick = { runSearch() },
                                    colors = ButtonDefaults.buttonColors(containerColor = SadaqahColors.ForestGreen)
                                ) {
                                    Text("Retry", color = SadaqahColors.WarmIvory)
                                }
                            }
                        }
                    }

                    results.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isOnlineMode) {
                                    "No matching narrators found in the scanned online pages. Try an exact narrator ID or switch to Classical Passages."
                                } else {
                                    "No matching narrators found."
                                },
                                fontSize = 13.5.sp,
                                color = colors.textSecondary,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    else -> {
                        val ambiguousNameKeys = remember(results) {
                            NarratorIdentityGuards.findAmbiguousNameGroups(results)
                        }
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 840.dp),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (ambiguousNameKeys.isNotEmpty()) {
                                item(key = "ambiguous_name_notice") {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = SadaqahColors.SemanticWarning.copy(alpha = 0.12f),
                                        border = BorderStroke(0.8.dp, SadaqahColors.SemanticWarning.copy(alpha = 0.55f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("narrator_ambiguous_name_banner")
                                    ) {
                                        Text(
                                            text = "Multiple distinct narrator records share the same Arabic name. They are kept separate by source ID — check nickname/laqab, kunyah, lineage, dates, and ṭabaqah before identifying.",
                                            fontSize = 11.5.sp,
                                            lineHeight = 16.5.sp,
                                            color = colors.textPrimary,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                }
                            }

                            items(results, key = { "${it.databaseId}:${it.externalId}" }) { item ->
                                val isAmbiguous = remember(item.fullNameArabic, ambiguousNameKeys) {
                                    ArabicTextNormalizer.normalizeForSearch(item.fullNameArabic).trim() in ambiguousNameKeys
                                }
                                NarratorDisambiguationCard(
                                    item = item,
                                    isAmbiguousName = isAmbiguous,
                                    onClick = {
                                        onNarratorClick(item.databaseId, item.externalId, item.fullNameArabic)
                                    }
                                )
                            }

                            if (isOnlineMode && !onlineReachedEnd && onlineNextCursor != null) {
                                item {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Button(
                                            onClick = { loadMoreOnline() },
                                            enabled = !isLoadingMore,
                                            colors = ButtonDefaults.buttonColors(containerColor = SadaqahColors.ForestGreen),
                                            modifier = Modifier.testTag("search_narrators_load_more")
                                        ) {
                                            Text(
                                                if (isLoadingMore) "Loading more…" else "Load More Online",
                                                color = SadaqahColors.WarmIvory
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    selectedPassageForDialog?.let { passage ->
        ClassicalPassageDetailDialog(
            passage = passage,
            targetDbId = preferredProfileDbId,
            onOpenNarratorProfile = onNarratorClick,
            onDismiss = { selectedPassageForDialog = null }
        )
    }

    if (showGlossaryDialog) {
        FullGlossaryDialog(onDismiss = { showGlossaryDialog = false })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClassicalPassageCard(
    item: ClassicalPassageSearchResult,
    onClick: () -> Unit,
    onInspectSource: () -> Unit
) {
    val colors = LocalSadaqahColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.cardIvory,
        border = BorderStroke(
            width = if (item.evidenceClassification == EvidenceClassification.UNRESOLVED) 1.1.dp else 1.dp,
            color = if (item.evidenceClassification == EvidenceClassification.UNRESOLVED) {
                SadaqahColors.SemanticWarning.copy(alpha = 0.65f)
            } else {
                colors.cardBorder
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("classical_passage_card_${item.entryKey}")
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                EvidenceClassificationBadge(item.evidenceClassification)
                if (item.reviewTier == ClassicalReviewTier.TIER_3A_AMBIGUOUS) {
                    RecordIssueBadge("Identity Unresolved")
                } else if (item.rawiId == null || item.reviewTier == ClassicalReviewTier.TIER_3B_UNMATCHED) {
                    RecordIssueBadge("No Hadith-KG ID")
                }
                if (item.urwaAddendum != null && !item.urwaAddendum.biographyComplete) {
                    RecordIssueBadge("Incomplete Passage")
                }
                if (hasTranscriptionIssue(item.transcriptionApprovalStatus)) {
                    RecordIssueBadge("Transcription Issue")
                }
            }

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Text(
                    text = item.entryHeadingArabic,
                    fontFamily = NotoNaskhArabicFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    lineHeight = 26.sp,
                    color = colors.arabicText,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Text(
                text = "${item.sourceTitleArabic} · Vol. ${item.volume ?: "—"} p. ${item.printedPage ?: "—"} (${item.digitalPageOrLeaf ?: "—"})",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
            )

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                val excerpt = if (item.transcribedTextArabic.length > 220) {
                    item.transcribedTextArabic.take(220) + "…"
                } else {
                    item.transcribedTextArabic
                }
                Text(
                    text = excerpt,
                    fontFamily = NotoNaskhArabicFontFamily,
                    fontSize = 14.sp,
                    lineHeight = 23.sp,
                    color = colors.textPrimary,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            val formattedConflict = ClassicalUserFacingText.formatIssueNote(item.conflictingEvidence)
            if (formattedConflict.isNotEmpty()) {
                Text(
                    text = "Source / Chronology Note: $formattedConflict",
                    fontSize = 11.sp,
                    lineHeight = 15.5.sp,
                    color = SadaqahColors.SemanticWarning
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (item.rawiId != null) {
                        "KG #${item.rawiId} · ${item.evaluationsCount} evals · ${item.teachersCount} teachers · ${item.studentsCount} students"
                    } else {
                        "Reference Only (No Hadith-KG ID)"
                    },
                    fontSize = 10.5.sp,
                    color = colors.textMuted,
                    modifier = Modifier.weight(1f)
                )
                androidx.compose.material3.TextButton(
                    onClick = onInspectSource,
                    modifier = Modifier.testTag("classical_passage_inspect_${item.entryKey}")
                ) {
                    Text("Source & Scan", fontSize = 11.5.sp)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NarratorDisambiguationCard(
    item: NarratorSummaryItem,
    isAmbiguousName: Boolean = false,
    onClick: () -> Unit
) {
    val colors = LocalSadaqahColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.cardIvory,
        border = BorderStroke(
            width = if (isAmbiguousName) 1.2.dp else 1.dp,
            color = if (isAmbiguousName) SadaqahColors.SemanticWarning.copy(alpha = 0.65f) else colors.cardBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("narrator_result_card_${item.externalId}")
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Text(
                        text = item.fullNameArabic,
                        fontFamily = NotoNaskhArabicFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        lineHeight = 26.sp,
                        color = colors.arabicText,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (!item.alternativeNames.isNullOrBlank() && item.alternativeNames != item.fullNameArabic) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        Text(
                            text = item.alternativeNames,
                            fontFamily = NotoNaskhArabicFontFamily,
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (!item.nameEnglish.isNullOrBlank()) {
                    Text(
                        text = item.nameEnglish,
                        fontFamily = LoraFontFamily,
                        fontSize = 13.sp,
                        color = colors.textPrimary
                    )
                }

                // Disambiguating details to clearly distinguish narrators with identical/similar names
                val disambigItems = buildList {
                    item.kunyah?.takeIf { it.isNotBlank() }?.let { add("Kunyah: $it") }
                    item.lineage?.takeIf { it.isNotBlank() }?.let { add("Lineage: $it") }
                    val lifespan = listOfNotNull(
                        item.birthDate?.takeIf { it.isNotBlank() }?.let { "b. $it" },
                        item.deathDate?.takeIf { it.isNotBlank() }?.let { "d. $it" }
                    ).joinToString(" · ")
                    if (lifespan.isNotBlank()) add(lifespan)
                    item.generationTabaqa?.takeIf { it.isNotBlank() }?.let { add("Ṭabaqah: $it") }
                }

                if (disambigItems.isNotEmpty()) {
                    Text(
                        text = disambigItems.joinToString(" · "),
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = colors.textSecondary
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (!item.recordedGrade.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (colors.isDark) colors.collectionPrimary.copy(alpha = 0.45f) else SadaqahColors.SageSurface,
                            border = BorderStroke(0.6.dp, colors.cardBorder)
                        ) {
                            Text(
                                text = item.recordedGrade,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (item.isStub) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = SadaqahColors.SemanticWarning.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = "Stub Bio",
                                fontSize = 10.5.sp,
                                color = SadaqahColors.SemanticWarning,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = "ID #${item.externalId}",
                        fontSize = 10.5.sp,
                        color = colors.textMuted,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Open narrator profile",
                tint = colors.textSecondary
            )
        }
    }
}
