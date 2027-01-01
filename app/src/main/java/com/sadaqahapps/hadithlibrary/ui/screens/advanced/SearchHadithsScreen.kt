package com.sadaqahapps.hadithlibrary.ui.screens.advanced

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sadaqahapps.hadithlibrary.data.kg.NarratorIdentityGuards
import com.sadaqahapps.hadithlibrary.data.kg.SanadStructuralGuards
import com.sadaqahapps.hadithlibrary.data.local.entity.AdvancedDatabaseEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.UserPreferencesEntity
import com.sadaqahapps.hadithlibrary.data.local.model.KgHadithSummary
import com.sadaqahapps.hadithlibrary.data.local.model.KgHadithWithSanads
import com.sadaqahapps.hadithlibrary.data.local.model.NarratorFullProfile
import com.sadaqahapps.hadithlibrary.data.local.model.OnlineSearchStatus
import com.sadaqahapps.hadithlibrary.data.repository.AdvancedStudiesRepository
import com.sadaqahapps.hadithlibrary.ui.components.RosetteDivider
import com.sadaqahapps.hadithlibrary.ui.components.SanadChainIcon
import com.sadaqahapps.hadithlibrary.ui.components.TopBarHomeButton
import com.sadaqahapps.hadithlibrary.ui.theme.ArabicFontChoice
import com.sadaqahapps.hadithlibrary.ui.theme.LocalSadaqahColors
import com.sadaqahapps.hadithlibrary.ui.theme.LoraFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.NotoNaskhArabicFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.SadaqahColors
import com.sadaqahapps.hadithlibrary.ui.theme.arabicReadingTextStyle
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SearchHadithsScreen(
    databases: List<AdvancedDatabaseEntity>,
    repository: AdvancedStudiesRepository,
    preferences: UserPreferencesEntity,
    initialOnlineMode: Boolean = false,
    onBackClick: () -> Unit,
    onOpenDatabasesClick: () -> Unit,
    onNarratorClick: (databaseId: Long, rawiExternalId: String, fallbackNameArabic: String) -> Unit,
    onHomeClick: (() -> Unit)? = null
) {
    val colors = LocalSadaqahColors.current
    val scope = rememberCoroutineScope()
    val installedDatabases = remember(databases) { databases.filter { it.isInstalled } }

    var isOnlineMode by remember(initialOnlineMode) {
        mutableStateOf(initialOnlineMode || installedDatabases.isEmpty())
    }
    var searchQuery by remember { mutableStateOf("") }
    var selectedDbFilterId by remember { mutableStateOf<Long?>(null) }
    var isLoadingList by remember { mutableStateOf(false) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var listError by remember { mutableStateOf<String?>(null) }
    var onlineStatusNote by remember { mutableStateOf<String?>(null) }
    var onlineSearchStatus by remember { mutableStateOf<OnlineSearchStatus?>(null) }
    var onlineNextCursor by remember { mutableStateOf<Long?>(null) }
    var onlineReachedEnd by remember { mutableStateOf(false) }
    var onlineBytesTotal by remember { mutableStateOf(repository.onlineBytesFetched()) }
    var onlineRequestsTotal by remember { mutableStateOf(repository.onlineRequestCount()) }
    var results by remember { mutableStateOf<List<KgHadithSummary>>(emptyList()) }

    var selectedHadith by remember { mutableStateOf<KgHadithWithSanads?>(null) }
    var isLoadingDetail by remember { mutableStateOf(false) }
    var detailError by remember { mutableStateOf<String?>(null) }
    var selectedChainIdx by remember { mutableIntStateOf(0) }
    var showGlossaryDialog by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    val arabicFont = remember(preferences.arabicFontChoice) {
        runCatching { ArabicFontChoice.valueOf(preferences.arabicFontChoice) }
            .getOrDefault(ArabicFontChoice.CLASSIC_NASKH)
    }

    BackHandler(enabled = selectedHadith != null) {
        selectedHadith = null
        selectedChainIdx = 0
    }

    fun runSearch() {
        listError = null
        if (isOnlineMode) {
            scope.launch {
                isLoadingList = true
                onlineNextCursor = null
                onlineReachedEnd = false
                onlineSearchStatus = null
                runCatching { repository.searchHadithsOnline(searchQuery, limit = 20) }
                    .onSuccess { page ->
                        results = page.items
                        onlineNextCursor = page.nextAfterRowId
                        onlineReachedEnd = page.reachedEnd
                        onlineStatusNote = page.statusNote
                        onlineSearchStatus = page.searchStatus
                        onlineBytesTotal = page.bytesFetchedTotal
                        onlineRequestsTotal = page.requestCountTotal
                    }
                    .onFailure { err ->
                        results = emptyList()
                        onlineStatusNote = null
                        onlineSearchStatus = OnlineSearchStatus.CONNECTION_FAILED
                        listError = err.localizedMessage ?: "Unable to reach online Hadith KG."
                    }
                isLoadingList = false
            }
        } else {
            onlineStatusNote = null
            onlineSearchStatus = null
            onlineNextCursor = null
            if (installedDatabases.isEmpty()) {
                results = emptyList()
                return
            }
            scope.launch {
                isLoadingList = true
                results = repository.searchHadiths(searchQuery, selectedDbFilterId)
                isLoadingList = false
            }
        }
    }

    fun loadMoreOnline() {
        val cursor = onlineNextCursor ?: return
        if (isLoadingMore || !isOnlineMode) return
        scope.launch {
            isLoadingMore = true
            listError = null
            runCatching { repository.browseHadithsOnline(afterRowId = cursor, limit = 20) }
                .onSuccess { page ->
                    val existing = results.map { it.hadithExternalId }.toSet()
                    results = results + page.items.filterNot { it.hadithExternalId in existing }
                    onlineNextCursor = page.nextAfterRowId
                    onlineReachedEnd = page.reachedEnd
                    onlineStatusNote = page.statusNote
                    onlineSearchStatus = page.searchStatus
                    onlineBytesTotal = page.bytesFetchedTotal
                    onlineRequestsTotal = page.requestCountTotal
                }
                .onFailure { err ->
                    listError = err.localizedMessage ?: "Failed to load more hadiths."
                }
            isLoadingMore = false
        }
    }

    fun openHadithIsnad(item: KgHadithSummary) {
        scope.launch {
            isLoadingDetail = true
            detailError = null
            selectedChainIdx = 0
            runCatching { repository.getHadithWithSanads(item.databaseId, item.hadithExternalId) }
                .onSuccess { loaded ->
                    selectedHadith = loaded
                    if (loaded == null) detailError = "Unable to load selected hadith record."
                    onlineBytesTotal = repository.onlineBytesFetched()
                    onlineRequestsTotal = repository.onlineRequestCount()
                }
                .onFailure { err ->
                    detailError = err.localizedMessage ?: "Failed to load hadith & isnad."
                }
            isLoadingDetail = false
        }
    }

    LaunchedEffect(isOnlineMode, installedDatabases.size, selectedDbFilterId) {
        if (selectedHadith == null) runSearch()
    }

    Scaffold(
        containerColor = colors.canvasBackground,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (selectedHadith != null) "Hadith & Full Isnad" else "Search Hadiths",
                            fontFamily = LoraFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 18.sp,
                            color = SadaqahColors.WarmIvory
                        )
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                            Text(
                                text = if (selectedHadith != null) "الحديث والإسناد" else "البحث عن الأحاديث",
                                fontFamily = NotoNaskhArabicFontFamily,
                                fontSize = 12.5.sp,
                                color = SadaqahColors.MutedGold
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (selectedHadith != null) {
                                selectedHadith = null
                                selectedChainIdx = 0
                            } else {
                                onBackClick()
                            }
                        },
                        modifier = Modifier.testTag("search_hadiths_back_button")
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
                        modifier = Modifier.testTag("search_hadiths_glossary_button")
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
        val activeDetail = selectedHadith
        when {
            !isOnlineMode && installedDatabases.isEmpty() -> {
                OfflineEmptyPrompt(
                    title = "No Offline Library Downloaded",
                    description = "Switch to Online (Live) to search real hadiths immediately, or download the full library for offline study.",
                    onSwitchOnline = { isOnlineMode = true },
                    onOpenDatabases = onOpenDatabasesClick,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                )
            }

            isLoadingDetail -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(color = SadaqahColors.ForestGreen)
                        Text(
                            text = if (isOnlineMode) "Loading hadith & full isnad online…" else "Loading hadith & full isnad…",
                            fontSize = 12.5.sp,
                            color = colors.textSecondary
                        )
                    }
                }
            }

            activeDetail != null -> {
                HadithWithInlineIsnadView(
                    detail = activeDetail,
                    selectedChainIdx = selectedChainIdx,
                    onSelectChainIdx = { selectedChainIdx = it },
                    arabicFont = arabicFont,
                    repository = repository,
                    onNarratorClick = onNarratorClick,
                    snackbarHostState = snackbarHostState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                )
            }

            else -> {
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
                        AccessModeToggleBar(
                            isOnlineMode = isOnlineMode,
                            offlineCount = installedDatabases.size,
                            onlineBytesTotal = onlineBytesTotal,
                            onlineRequestsTotal = onlineRequestsTotal,
                            onlineStatusNote = onlineStatusNote,
                            testTagPrefix = "search_hadiths",
                            onSelectOnline = { isOnlineMode = it }
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = {
                                    Text(
                                        if (isOnlineMode) "Arabic, EN/FR (Ramadan), Bukhari 3456, or ID"
                                        else "Arabic, EN/FR, Bukhari 3456, or Hadith #",
                                        fontSize = 13.sp
                                    )
                                },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("search_hadiths_input")
                            )
                            Button(
                                onClick = { runSearch() },
                                colors = ButtonDefaults.buttonColors(containerColor = SadaqahColors.ForestGreen),
                                modifier = Modifier
                                    .height(52.dp)
                                    .testTag("search_hadiths_submit_button")
                            ) {
                                Icon(Icons.Default.Search, contentDescription = "Search", tint = SadaqahColors.WarmIvory)
                            }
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

                        if (!detailError.isNullOrBlank()) {
                            Text(text = detailError!!, fontSize = 12.sp, color = SadaqahColors.SemanticDanger)
                        }
                    }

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
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.testTag("search_hadiths_empty_state")
                                ) {
                                    val (headline, detail, showRetry) = if (isOnlineMode) {
                                        when (onlineSearchStatus) {
                                            OnlineSearchStatus.NO_MATCH_COMPLETE -> Triple(
                                                "No matching hadith found",
                                                onlineStatusNote ?: "The online search completed across the full Hadith KG index with no matching records.",
                                                false
                                            )
                                            OnlineSearchStatus.INCOMPLETE_SEARCH -> Triple(
                                                "Search incomplete",
                                                onlineStatusNote ?: "The search stopped before finishing all matching index pages. Add a more distinctive word or enter an exact Hadith ID.",
                                                true
                                            )
                                            OnlineSearchStatus.PAGES_UNAVAILABLE -> Triple(
                                                "Required database pages unavailable",
                                                onlineStatusNote ?: "The required remote index or record pages could not be read from Hadith KG.",
                                                true
                                            )
                                            OnlineSearchStatus.CONNECTION_FAILED -> Triple(
                                                "Online connection failed",
                                                onlineStatusNote ?: "Unable to retrieve data from online Hadith KG. Check your connection and retry.",
                                                true
                                            )
                                            OnlineSearchStatus.UNSUPPORTED_OPERATION -> Triple(
                                                "Unsupported search query",
                                                onlineStatusNote ?: "This query format is not supported online. Enter plain Arabic or English words, or an exact Hadith ID.",
                                                false
                                            )
                                            OnlineSearchStatus.MATCH_FOUND, null -> Triple(
                                                "Search did not return results",
                                                onlineStatusNote ?: "Try Arabic, English, French, transliteration (e.g. Ramadan), a citation (Bukhari 3456), or Hadith ID.",
                                                true
                                            )
                                        }
                                    } else {
                                        Triple(
                                            "No matching hadiths found.",
                                            "Try Arabic, English, French, transliteration, a collection citation (e.g. Bukhari 3456), or Hadith ID.",
                                            false
                                        )
                                    }

                                    Text(
                                        text = headline,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = when (onlineSearchStatus) {
                                            OnlineSearchStatus.CONNECTION_FAILED,
                                            OnlineSearchStatus.PAGES_UNAVAILABLE -> SadaqahColors.SemanticDanger
                                            else -> colors.textPrimary
                                        },
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = detail,
                                        fontSize = 13.sp,
                                        lineHeight = 19.sp,
                                        color = colors.textSecondary,
                                        textAlign = TextAlign.Center
                                    )
                                    if (isOnlineMode && showRetry) {
                                        Button(
                                            onClick = { runSearch() },
                                            colors = ButtonDefaults.buttonColors(containerColor = SadaqahColors.ForestGreen),
                                            modifier = Modifier.testTag("search_hadiths_retry_button")
                                        ) {
                                            Text("Retry", color = SadaqahColors.WarmIvory)
                                        }
                                    }
                                }
                            }
                        }

                        else -> {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = 840.dp),
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(results, key = { "${it.databaseId}:${it.hadithExternalId}" }) { item ->
                                    HadithSearchResultCard(
                                        item = item,
                                        onViewIsnadClick = { openHadithIsnad(item) }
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
                                                modifier = Modifier.testTag("search_hadiths_load_more")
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
    }

    if (showGlossaryDialog) {
        FullGlossaryDialog(onDismiss = { showGlossaryDialog = false })
    }
}

@Composable
private fun HadithSearchResultCard(
    item: KgHadithSummary,
    onViewIsnadClick: () -> Unit
) {
    val colors = LocalSadaqahColors.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.cardIvory,
        border = BorderStroke(1.dp, colors.cardBorder),
        shadowElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("hadith_result_card_${item.hadithExternalId}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val sourceLabel = listOfNotNull(
                    item.collectionEnglish ?: item.collectionArabic,
                    item.hadithNumber?.let { "Hadith #$it" }
                ).joinToString(" · ").ifBlank { "Record #${item.hadithExternalId}" }

                Text(
                    text = sourceLabel,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                if (!item.hadithGrading.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = SadaqahColors.SemanticSuccess.copy(alpha = 0.14f),
                        border = BorderStroke(0.6.dp, SadaqahColors.SemanticSuccess.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = item.hadithGrading,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = SadaqahColors.SemanticSuccess,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Text(
                    text = item.matnArabic,
                    fontFamily = NotoNaskhArabicFontFamily,
                    fontSize = 16.sp,
                    lineHeight = 27.sp,
                    color = colors.arabicText,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (!item.matnEnglish.isNullOrBlank()) {
                Text(
                    text = item.matnEnglish,
                    fontFamily = LoraFontFamily,
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp,
                    color = colors.textSecondary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when {
                        item.sanadCount > 1 -> "${item.sanadCount} chains recorded"
                        item.sanadCount == 1 -> "1 chain recorded"
                        item.sanadCount < 0 -> "Chain available"
                        else -> "No chain linked"
                    },
                    fontSize = 11.5.sp,
                    color = colors.textMuted
                )

                Button(
                    onClick = onViewIsnadClick,
                    colors = ButtonDefaults.buttonColors(containerColor = SadaqahColors.ForestGreen),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.testTag("view_full_isnad_${item.hadithExternalId}")
                ) {
                    Text(
                        text = "View Full Isnad | عرض السند",
                        color = SadaqahColors.WarmIvory,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

@Suppress("DEPRECATION")
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HadithWithInlineIsnadView(
    detail: KgHadithWithSanads,
    selectedChainIdx: Int,
    onSelectChainIdx: (Int) -> Unit,
    arabicFont: ArabicFontChoice,
    repository: AdvancedStudiesRepository,
    onNarratorClick: (databaseId: Long, rawiExternalId: String, fallbackNameArabic: String) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() }
) {
    val colors = LocalSadaqahColors.current
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val activeChain = detail.chains.getOrNull(selectedChainIdx.coerceIn(0, (detail.chains.size - 1).coerceAtLeast(0)))
    val identityColourMap = remember(activeChain?.sanadExternalId) { mutableMapOf<String, Int>() }
    val expandedKeys = remember(activeChain?.sanadExternalId) { mutableStateMapOf<String, Boolean>() }
    val loadedProfiles = remember(activeChain?.sanadExternalId) { mutableStateMapOf<String, NarratorFullProfile>() }
    val loadingKeys = remember(activeChain?.sanadExternalId) { mutableStateMapOf<String, Boolean>() }
    val errorKeys = remember(activeChain?.sanadExternalId) { mutableStateMapOf<String, String>() }
    var activeReportTarget by remember(detail.hadithExternalId) { mutableStateOf<ActiveReportTarget?>(null) }
    var isSubmittingReport by remember(detail.hadithExternalId) { mutableStateOf(false) }

    fun fetchInlineProfile(cacheKey: String, rawiId: String, fallbackName: String) {
        if (loadedProfiles.containsKey(cacheKey) || loadingKeys[cacheKey] == true) return
        scope.launch {
            loadingKeys[cacheKey] = true
            errorKeys.remove(cacheKey)
            runCatching { repository.getNarratorProfile(detail.databaseId, rawiId, fallbackName) }
                .onSuccess { profile ->
                    if (profile != null) loadedProfiles[cacheKey] = profile
                    else errorKeys[cacheKey] = "No detailed record found for this narrator."
                }
                .onFailure { err ->
                    errorKeys[cacheKey] = err.localizedMessage ?: "Failed to load narrator details."
                }
            loadingKeys[cacheKey] = false
        }
    }

    Box(modifier = modifier, contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 840.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            // Hadith Matn & Separate Grading
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colors.cardIvory,
                    border = BorderStroke(1.2.dp, colors.cardBorderGold),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val headerParts = listOfNotNull(
                            detail.collectionEnglish ?: detail.collectionArabic,
                            detail.hadithNumber?.let { "Hadith #$it" },
                            detail.bookTitle
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = headerParts.joinToString(" · ").ifBlank { "Record #${detail.hadithExternalId}" },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = if (repository.isOnlineDatabaseId(detail.databaseId)) "Live Online" else "Offline",
                                fontSize = 10.5.sp,
                                color = colors.textMuted
                            )
                        }

                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                            Text(
                                text = detail.matnArabic,
                                style = arabicReadingTextStyle(fontSizeSp = 19f, fontChoice = arabicFont),
                                color = colors.arabicText,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (!detail.matnEnglish.isNullOrBlank()) {
                            Text(
                                text = detail.matnEnglish,
                                fontFamily = LoraFontFamily,
                                fontSize = 14.sp,
                                lineHeight = 21.sp,
                                color = colors.textPrimary
                            )
                        } else {
                            Text(
                                text = "Verified English translation not available in source — original Arabic preserved.",
                                fontSize = 12.sp,
                                color = colors.textMuted
                            )
                        }

                        RosetteDivider(modifier = Modifier.padding(horizontal = 16.dp))

                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Hadith Grading (Separate from Narrators) | حكم الحديث",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textSecondary
                            )
                            Text(
                                text = detail.hadithGrading?.takeIf { it.isNotBlank() } ?: "Not recorded in source",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (!detail.hadithGrading.isNullOrBlank()) SadaqahColors.SemanticSuccess else colors.textMuted
                            )
                            if (!detail.hadithGradingScholar.isNullOrBlank() || !detail.hadithGradingSource.isNullOrBlank()) {
                                Text(
                                    text = listOfNotNull(detail.hadithGradingScholar, detail.hadithGradingSource).joinToString(" · "),
                                    fontSize = 11.5.sp,
                                    color = colors.textSecondary
                                )
                            }
                            if (!detail.sourceReference.isNullOrBlank()) {
                                Text(
                                    text = "Reference: ${detail.sourceReference}",
                                    fontSize = 11.5.sp,
                                    color = colors.textMuted
                                )
                            }
                        }

                        RosetteDivider(modifier = Modifier.padding(horizontal = 16.dp))

                        RecordActionsBar(
                            testTagPrefix = "hadith",
                            onReportClick = {
                                val title = detail.referenceInfo?.primaryReferenceLabel
                                    ?: listOfNotNull(detail.collectionEnglish ?: detail.collectionArabic, detail.hadithNumber)
                                        .joinToString(" ")
                                        .ifBlank { "Hadith #${detail.hadithExternalId}" }
                                activeReportTarget = ActiveReportTarget(
                                    targetType = RecordReportTargetType.HADITH,
                                    databaseId = detail.databaseId,
                                    targetExternalId = detail.hadithExternalId,
                                    recordTitle = title
                                )
                            },
                            onShareClick = {
                                val title = detail.referenceInfo?.primaryReferenceLabel
                                    ?: "Hadith #${detail.hadithExternalId}"
                                shareRecordText(
                                    context = context,
                                    subject = title,
                                    body = RecordExportFormatter.formatHadithText(detail)
                                )
                            },
                            onCopyClick = {
                                clipboardManager.setText(AnnotatedString(RecordExportFormatter.formatHadithText(detail)))
                                scope.launch {
                                    snackbarHostState.showSnackbar("Hadith & references copied to clipboard.")
                                }
                            }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }

            // Visible Hadith References Section
            item {
                HadithReferencesSectionCard(detail = detail)
                Spacer(modifier = Modifier.height(16.dp))
            }

            // Isnad Header + Beginner Help Chips
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Full Isnad (Chain of Narration) | السند",
                        fontFamily = LoraFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "Tap any narrator below to expand their biography, teachers, students, and critic statements right here without losing your place.",
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        color = colors.textSecondary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TermHelpChip(label = "What is an Isnad?", termKey = "isnad")
                        TermHelpChip(label = "What is a Rawi?", termKey = "rawi")
                        TermHelpChip(label = "What is Jarḥ wa Taʿdīl?", termKey = "jarh_wa_tadil")
                    }

                    if (detail.chains.size > 1) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            detail.chains.forEachIndexed { idx, chain ->
                                FilterChip(
                                    selected = idx == selectedChainIdx,
                                    onClick = { onSelectChainIdx(idx) },
                                    label = {
                                        Text(SanadStructuralGuards.formatChainChipLabel(idx, chain))
                                    },
                                    modifier = Modifier.testTag("hadith_chain_chip_${idx + 1}")
                                )
                            }
                        }
                    }

                    if (activeChain != null) {
                        ChainGradingSeparationCard(
                            hadithGrading = detail.hadithGrading,
                            hadithGradingScholar = detail.hadithGradingScholar,
                            hadithGradingSource = detail.hadithGradingSource,
                            activeChain = activeChain,
                            routeIndex = selectedChainIdx,
                            totalRoutes = detail.chains.size
                        )
                        RecordActionsBar(
                            testTagPrefix = "hadith_sanad",
                            onReportClick = {
                                activeReportTarget = ActiveReportTarget(
                                    targetType = RecordReportTargetType.SANAD,
                                    databaseId = detail.databaseId,
                                    targetExternalId = activeChain.sanadExternalId,
                                    recordTitle = "Sanad #${activeChain.sanadExternalId} (Hadith #${detail.hadithExternalId})"
                                )
                            },
                            onShareClick = {
                                shareRecordText(
                                    context = context,
                                    subject = "Sanad #${activeChain.sanadExternalId}",
                                    body = RecordExportFormatter.formatSanadText(detail, activeChain)
                                )
                            },
                            onCopyClick = {
                                clipboardManager.setText(
                                    AnnotatedString(RecordExportFormatter.formatSanadText(detail, activeChain))
                                )
                                scope.launch {
                                    snackbarHostState.showSnackbar("Sanad chain & IDs copied to clipboard.")
                                }
                            }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            if (activeChain == null || activeChain.narrators.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = colors.cardIvory,
                        border = BorderStroke(1.dp, colors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No ordered isnad chain is linked to this hadith in the source dataset.",
                            fontSize = 13.sp,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                itemsIndexed(
                    items = activeChain.narrators,
                    key = { idx, n -> "${activeChain.sanadExternalId}_${n.position}_$idx" }
                ) { idx, narrator ->
                    val identityKey = NarratorIdentityGuards.buildSanadIdentityKey(
                        rawiExternalId = narrator.rawiExternalId,
                        sanadId = activeChain.sanadExternalId,
                        position = narrator.position,
                        index = idx
                    )
                    val nodeKey = "${activeChain.sanadExternalId}_${narrator.position}_$idx"
                    val rawiLookupId = narrator.rawiExternalId
                        ?.takeIf { NarratorIdentityGuards.isValidSourceIdentifier(it) }
                        ?: NarratorIdentityGuards.buildUnmatchedLookupId(
                            sanadId = activeChain.sanadExternalId,
                            position = narrator.position,
                            index = idx
                        )
                    val palette = if (narrator.isUnmatched && !NarratorIdentityGuards.isValidSourceIdentifier(narrator.rawiExternalId)) {
                        SanadPalette.unmatchedPalette
                    } else {
                        SanadPalette.paletteForIdentity(identityKey, idx, identityColourMap)
                    }
                    val isExpanded = expandedKeys[nodeKey] == true

                    if (narrator.nodeKind.isStructuralPlaceholder) {
                        SanadStructuralMarkerCard(narrator = narrator)
                    } else {
                        ExpandableNarratorChainCard(
                            narrator = narrator,
                            palette = palette,
                            isExpanded = isExpanded,
                            isLoadingProfile = loadingKeys[nodeKey] == true,
                            profile = loadedProfiles[nodeKey],
                            loadError = errorKeys[nodeKey],
                            onToggleExpand = {
                                val next = !isExpanded
                                expandedKeys[nodeKey] = next
                                if (next) fetchInlineProfile(nodeKey, rawiLookupId, narrator.nameArabic)
                            },
                            onRetryLoad = { fetchInlineProfile(nodeKey, rawiLookupId, narrator.nameArabic) },
                            onOpenFullProfile = {
                                onNarratorClick(detail.databaseId, rawiLookupId, narrator.nameArabic)
                            }
                        )
                    }

                    if (idx < activeChain.narrators.lastIndex) {
                        SanadTransmissionConnector(
                            phraseArabic = narrator.transmissionPhraseArabic,
                            lineColor = if (narrator.nodeKind.isStructuralPlaceholder) {
                                SadaqahColors.SemanticWarning.copy(alpha = 0.72f)
                            } else {
                                palette.accent.copy(alpha = 0.72f)
                            }
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(28.dp)) }
        }
    }

    activeReportTarget?.let { target ->
        ReportIssueDialog(
            target = target,
            isSubmitting = isSubmittingReport,
            onDismiss = { activeReportTarget = null },
            onSubmit = { category, notes ->
                scope.launch {
                    isSubmittingReport = true
                    runCatching {
                        repository.submitIssueReport(
                            targetType = target.targetType.storageKey,
                            databaseId = target.databaseId,
                            targetExternalId = target.targetExternalId,
                            recordTitle = target.recordTitle,
                            category = category.label,
                            notes = notes
                        )
                    }.onSuccess {
                        activeReportTarget = null
                        snackbarHostState.showSnackbar("Issue report saved locally. Thank you.")
                    }.onFailure { err ->
                        snackbarHostState.showSnackbar(err.localizedMessage ?: "Failed to save report.")
                    }
                    isSubmittingReport = false
                }
            }
        )
    }
}

@Composable
fun OfflineEmptyPrompt(
    title: String,
    description: String,
    onSwitchOnline: () -> Unit,
    onOpenDatabases: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalSadaqahColors.current
    Box(
        modifier = modifier.padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colors.cardIvory,
            border = BorderStroke(1.2.dp, colors.cardBorderGold),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SanadChainIcon(
                    size = 38.dp,
                    tint = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
                )
                Text(
                    text = title,
                    fontFamily = LoraFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = colors.textPrimary,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = description,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center
                )
                Button(
                    onClick = onSwitchOnline,
                    colors = ButtonDefaults.buttonColors(containerColor = SadaqahColors.ForestGreen),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.testTag("empty_switch_online_button")
                ) {
                    Text("Switch to Online (Live)", color = SadaqahColors.WarmIvory)
                }
                TextButton(
                    onClick = onOpenDatabases,
                    modifier = Modifier.testTag("empty_open_databases_button")
                ) {
                    Text(
                        "Library & Offline Access",
                        color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
                    )
                }
            }
        }
    }
}
