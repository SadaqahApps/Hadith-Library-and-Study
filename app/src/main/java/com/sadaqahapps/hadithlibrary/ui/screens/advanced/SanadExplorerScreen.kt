package com.sadaqahapps.hadithlibrary.ui.screens.advanced

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import com.sadaqahapps.hadithlibrary.data.local.model.KgHadithWithSanads
import com.sadaqahapps.hadithlibrary.data.local.model.NarratorFullProfile
import com.sadaqahapps.hadithlibrary.data.local.model.SanadSummaryItem
import com.sadaqahapps.hadithlibrary.data.repository.AdvancedStudiesRepository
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
fun SanadExplorerScreen(
    databases: List<AdvancedDatabaseEntity>,
    repository: AdvancedStudiesRepository,
    preferences: UserPreferencesEntity,
    initialOnlineMode: Boolean = false,
    initialDatabaseId: Long = -1L,
    initialHadithId: String = "",
    initialSanadId: String = "",
    onBackClick: () -> Unit,
    onOpenDatabasesClick: () -> Unit,
    onNarratorClick: (databaseId: Long, rawiExternalId: String, fallbackNameArabic: String) -> Unit,
    onHomeClick: (() -> Unit)? = null
) {
    val colors = LocalSadaqahColors.current
    val scope = rememberCoroutineScope()
    val installedDatabases = remember(databases) { databases.filter { it.isInstalled } }

    var isOnlineMode by remember(initialOnlineMode, initialDatabaseId) {
        mutableStateOf(
            when {
                initialDatabaseId > 0L -> repository.isOnlineDatabaseId(initialDatabaseId)
                initialOnlineMode -> true
                else -> installedDatabases.isEmpty()
            }
        )
    }
    var searchQuery by remember { mutableStateOf("") }
    var selectedDbFilterId by remember { mutableStateOf<Long?>(null) }
    var isLoadingList by remember { mutableStateOf(false) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var listError by remember { mutableStateOf<String?>(null) }
    var onlineStatusNote by remember { mutableStateOf<String?>(null) }
    var onlineNextCursor by remember { mutableStateOf<Long?>(null) }
    var onlineReachedEnd by remember { mutableStateOf(false) }
    var onlineBytesTotal by remember { mutableStateOf(repository.onlineBytesFetched()) }
    var onlineRequestsTotal by remember { mutableStateOf(repository.onlineRequestCount()) }
    var sanadResults by remember { mutableStateOf<List<SanadSummaryItem>>(emptyList()) }

    var selectedHadithDetail by remember { mutableStateOf<KgHadithWithSanads?>(null) }
    var isLoadingDetail by remember { mutableStateOf(false) }
    var detailError by remember { mutableStateOf<String?>(null) }
    var selectedChainIdx by remember { mutableIntStateOf(0) }
    var deepLinkHandled by remember(initialDatabaseId, initialHadithId, initialSanadId) { mutableStateOf(false) }
    var showGlossaryDialog by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    val arabicFont = remember(preferences.arabicFontChoice) {
        runCatching { ArabicFontChoice.valueOf(preferences.arabicFontChoice) }
            .getOrDefault(ArabicFontChoice.CLASSIC_NASKH)
    }

    BackHandler(enabled = selectedHadithDetail != null) {
        selectedHadithDetail = null
        selectedChainIdx = 0
    }

    fun runSearch() {
        listError = null
        if (isOnlineMode) {
            scope.launch {
                isLoadingList = true
                onlineNextCursor = null
                onlineReachedEnd = false
                runCatching { repository.searchSanadsOnline(searchQuery, afterRowId = null, limit = 15) }
                    .onSuccess { page ->
                        sanadResults = page.items
                        onlineNextCursor = page.nextAfterRowId
                        onlineReachedEnd = page.reachedEnd
                        onlineStatusNote = page.statusNote
                        onlineBytesTotal = page.bytesFetchedTotal
                        onlineRequestsTotal = page.requestCountTotal
                    }
                    .onFailure { err ->
                        sanadResults = emptyList()
                        onlineStatusNote = null
                        listError = err.localizedMessage ?: "Unable to fetch sanads online."
                    }
                isLoadingList = false
            }
        } else {
            onlineStatusNote = null
            onlineNextCursor = null
            if (installedDatabases.isEmpty()) {
                sanadResults = emptyList()
                return
            }
            scope.launch {
                isLoadingList = true
                sanadResults = repository.searchSanads(searchQuery, selectedDbFilterId)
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
            runCatching { repository.searchSanadsOnline(searchQuery, afterRowId = cursor, limit = 15) }
                .onSuccess { page ->
                    val existing = sanadResults.map { it.sanadExternalId }.toSet()
                    sanadResults = sanadResults + page.items.filterNot { it.sanadExternalId in existing }
                    onlineNextCursor = page.nextAfterRowId
                    onlineReachedEnd = page.reachedEnd
                    onlineStatusNote = page.statusNote
                    onlineBytesTotal = page.bytesFetchedTotal
                    onlineRequestsTotal = page.requestCountTotal
                }
                .onFailure { err ->
                    listError = err.localizedMessage ?: "Failed to load more sanads."
                }
            isLoadingMore = false
        }
    }

    fun openChain(dbId: Long, hadithExternalId: String, targetSanadExternalId: String) {
        scope.launch {
            isLoadingDetail = true
            detailError = null
            runCatching { repository.getHadithWithSanads(dbId, hadithExternalId) }
                .onSuccess { loaded ->
                    selectedHadithDetail = loaded
                    if (loaded == null) {
                        detailError = "Unable to load selected sanad chain."
                    } else {
                        val matchIdx = loaded.chains.indexOfFirst { it.sanadExternalId == targetSanadExternalId }
                        selectedChainIdx = if (matchIdx >= 0) matchIdx else 0
                    }
                    onlineBytesTotal = repository.onlineBytesFetched()
                    onlineRequestsTotal = repository.onlineRequestCount()
                }
                .onFailure { err ->
                    detailError = err.localizedMessage ?: "Failed to load sanad chain."
                }
            isLoadingDetail = false
        }
    }

    // Deep-link opening from NarratorProfileScreen -> Associated Hadiths & Sanads
    LaunchedEffect(initialDatabaseId, initialHadithId, initialSanadId) {
        if (!deepLinkHandled && initialHadithId.isNotBlank() && initialDatabaseId != -1L) {
            deepLinkHandled = true
            openChain(initialDatabaseId, initialHadithId, initialSanadId)
        }
    }

    LaunchedEffect(isOnlineMode, installedDatabases.size, selectedDbFilterId) {
        if (selectedHadithDetail == null && !(initialHadithId.isNotBlank() && !deepLinkHandled)) {
            runSearch()
        }
    }

    Scaffold(
        containerColor = colors.canvasBackground,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (selectedHadithDetail != null) "Sanad Chain" else "Explore Sanads",
                            fontFamily = LoraFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 18.sp,
                            color = SadaqahColors.WarmIvory
                        )
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                            Text(
                                text = if (selectedHadithDetail != null) "السند" else "استكشاف الأسانيد",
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
                            if (selectedHadithDetail != null) {
                                selectedHadithDetail = null
                                selectedChainIdx = 0
                            } else {
                                onBackClick()
                            }
                        },
                        modifier = Modifier.testTag("sanad_explorer_back_button")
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
                        modifier = Modifier.testTag("sanad_explorer_glossary_button")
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
        val activeDetail = selectedHadithDetail
        when {
            !isOnlineMode && installedDatabases.isEmpty() -> {
                OfflineEmptyPrompt(
                    title = "No Offline Library Downloaded",
                    description = "Switch to Online (Live) to explore real narration chains directly, or download the full library for offline access.",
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
                            text = "Loading exact chain sequence…",
                            fontSize = 12.5.sp,
                            color = colors.textSecondary
                        )
                    }
                }
            }

            activeDetail != null -> {
                ExploreSanadChainDetailView(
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
                            testTagPrefix = "sanad",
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
                                        if (isOnlineMode) "Arabic, EN/FR, Bukhari 3456, narrator, or ID"
                                        else "Arabic, EN/FR, Bukhari 3456, narrator, or ID",
                                        fontSize = 13.sp
                                    )
                                },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("sanad_search_input")
                            )
                            Button(
                                onClick = { runSearch() },
                                colors = ButtonDefaults.buttonColors(containerColor = SadaqahColors.ForestGreen),
                                modifier = Modifier
                                    .height(52.dp)
                                    .testTag("sanad_search_button")
                            ) {
                                Icon(Icons.Default.Search, contentDescription = "Search sanads", tint = SadaqahColors.WarmIvory)
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            TermHelpChip(label = "What is a Sanad?", termKey = "sanad")
                            TermHelpChip(label = "Isnad", termKey = "isnad")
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

                        listError != null && sanadResults.isEmpty() -> {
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

                        sanadResults.isEmpty() -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (isOnlineMode) {
                                        "No matching sanad chains in the scanned online pages. Try Arabic, EN/FR narrator names, Bukhari/Muslim citations, or a Sanad/Hadith ID."
                                    } else {
                                        "No matching sanad chains found. Try Arabic, EN/FR, transliteration, collection citation, or ID."
                                    },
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
                                    .widthIn(max = 840.dp),
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(sanadResults, key = { "${it.databaseId}:${it.sanadExternalId}" }) { item ->
                                    SanadSummaryCard(
                                        item = item,
                                        onClick = {
                                            openChain(item.databaseId, item.hadithExternalId, item.sanadExternalId)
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
                                                modifier = Modifier.testTag("sanad_load_more_online_button")
                                            ) {
                                                Text(
                                                    if (isLoadingMore) "Fetching more…" else "Load More Online",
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
private fun SanadSummaryCard(
    item: SanadSummaryItem,
    onClick: () -> Unit
) {
    val colors = LocalSadaqahColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.cardIvory,
        border = BorderStroke(1.dp, colors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("sanad_chain_card_${item.sanadExternalId}")
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val sourceLabel = listOfNotNull(
                        item.collectionName,
                        item.hadithNumber?.let { "Hadith #$it" },
                        item.label
                    ).joinToString(" · ").ifBlank { "Sanad #${item.sanadExternalId}" }

                    Text(
                        text = sourceLabel,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    if (item.chainLength > 0) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (colors.isDark) colors.collectionPrimary.copy(alpha = 0.5f) else SadaqahColors.SageSurface
                        ) {
                            Text(
                                text = "${item.chainLength} narrators",
                                fontSize = 10.5.sp,
                                color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                if (item.narratorPreviewArabic.isNotEmpty()) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        Text(
                            text = item.narratorPreviewArabic.joinToString(" ← ") +
                                if (item.chainLength > item.narratorPreviewArabic.size) " …" else "",
                            fontFamily = NotoNaskhArabicFontFamily,
                            fontSize = 14.5.sp,
                            lineHeight = 23.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            color = colors.arabicText,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else {
                    Text(
                        text = "Chain #${item.sanadExternalId} · Hadith #${item.hadithExternalId}",
                        fontSize = 12.sp,
                        color = colors.textMuted
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Open sanad chain",
                tint = colors.textSecondary
            )
        }
    }
}

@Suppress("DEPRECATION")
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExploreSanadChainDetailView(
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
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val activeChain = detail.chains.getOrNull(selectedChainIdx.coerceIn(0, (detail.chains.size - 1).coerceAtLeast(0)))

    var showAssociatedHadith by remember { mutableStateOf(false) }
    var activeReportTarget by remember(detail.hadithExternalId) { mutableStateOf<ActiveReportTarget?>(null) }
    var isSubmittingReport by remember(detail.hadithExternalId) { mutableStateOf(false) }
    val identityColourMap = remember(activeChain?.sanadExternalId) { mutableMapOf<String, Int>() }
    val expandedKeys = remember(activeChain?.sanadExternalId) { mutableStateMapOf<String, Boolean>() }
    val loadedProfiles = remember(activeChain?.sanadExternalId) { mutableStateMapOf<String, NarratorFullProfile>() }
    val loadingKeys = remember(activeChain?.sanadExternalId) { mutableStateMapOf<String, Boolean>() }
    val errorKeys = remember(activeChain?.sanadExternalId) { mutableStateMapOf<String, String>() }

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
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 840.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            // Associated Hadith Expandable Card (so chain-first researchers can read matn on demand)
            item {
                ExpandableResearchSection(
                    title = "View Associated Hadith | عرض الحديث المرتبط",
                    subtitle = listOfNotNull(
                        detail.collectionEnglish ?: detail.collectionArabic,
                        detail.hadithNumber?.let { "Hadith #$it" },
                        detail.hadithGrading?.takeIf { it.isNotBlank() }
                    ).joinToString(" · ").ifBlank { "Record #${detail.hadithExternalId}" },
                    expanded = showAssociatedHadith,
                    onToggle = { showAssociatedHadith = !showAssociatedHadith },
                    testTag = "explore_sanad_associated_hadith"
                ) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        Text(
                            text = detail.matnArabic,
                            style = arabicReadingTextStyle(fontSizeSp = 18f, fontChoice = arabicFont),
                            color = colors.arabicText,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (!detail.matnEnglish.isNullOrBlank()) {
                        Text(
                            text = detail.matnEnglish,
                            fontFamily = LoraFontFamily,
                            fontSize = 13.5.sp,
                            lineHeight = 20.sp,
                            color = colors.textPrimary
                        )
                    }
                    Text(
                        text = "Hadith Grading (separate from narrators): ${detail.hadithGrading ?: "Not recorded"}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (!detail.hadithGrading.isNullOrBlank()) SadaqahColors.SemanticSuccess else colors.textMuted
                    )
                    RecordActionsBar(
                        testTagPrefix = "sanad_hadith",
                        onReportClick = {
                            val title = detail.referenceInfo?.primaryReferenceLabel
                                ?: "Hadith #${detail.hadithExternalId}"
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
                            clipboardManager.setText(
                                AnnotatedString(RecordExportFormatter.formatHadithText(detail))
                            )
                            scope.launch {
                                snackbarHostState.showSnackbar("Hadith & references copied to clipboard.")
                            }
                        }
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
            }

            // Visible Hadith References Section
            item {
                HadithReferencesSectionCard(detail = detail)
                Spacer(modifier = Modifier.height(14.dp))
            }

            // Chain Selector + Order Preservation Note
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Recorded Chain Sequence | السند",
                            fontFamily = LoraFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.5.sp,
                            color = colors.textPrimary
                        )
                        if (activeChain != null && activeChain.narrators.size > 6) {
                            TextButton(
                                onClick = {
                                    scope.launch { listState.animateScrollToItem(listState.layoutInfo.totalItemsCount - 1) }
                                }
                            ) {
                                Text("Jump to End", fontSize = 12.sp, color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen)
                            }
                        }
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
                                    modifier = Modifier.testTag("explorer_chain_chip_${idx + 1}")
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
                            testTagPrefix = "sanad",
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

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (colors.isDark) colors.cardIvory else SadaqahColors.SageSurface,
                        border = BorderStroke(0.8.dp, colors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Displayed strictly in recorded transmission order, keeping repeated narrators with matching colours. Tap any narrator to expand details inline or open their full profile.",
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(10.dp)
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
                            text = "No ordered narrator links are recorded for this sanad.",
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

            item { Spacer(modifier = Modifier.height(24.dp)) }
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
