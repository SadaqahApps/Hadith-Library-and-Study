package com.sadaqahapps.hadithlibrary.ui.screens.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sadaqahapps.hadithlibrary.data.local.entity.BookEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.ChapterEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.CollectionEntity
import com.sadaqahapps.hadithlibrary.data.local.model.HadithSearchResult
import com.sadaqahapps.hadithlibrary.data.local.model.SearchFilter
import com.sadaqahapps.hadithlibrary.data.local.model.SearchMatchType
import com.sadaqahapps.hadithlibrary.data.repository.HadithRepository
import com.sadaqahapps.hadithlibrary.ui.components.TopBarHomeButton
import com.sadaqahapps.hadithlibrary.ui.theme.LocalSadaqahColors
import com.sadaqahapps.hadithlibrary.ui.theme.LoraFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.NotoNaskhArabicFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.SadaqahColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    initialQuery: String,
    openAdvancedInitially: Boolean,
    collections: List<CollectionEntity>,
    repository: HadithRepository,
    onBackClick: () -> Unit,
    onHadithClick: (Long) -> Unit,
    onHomeClick: (() -> Unit)? = null
) {
    val colors = LocalSadaqahColors.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    var query by remember { mutableStateOf(initialQuery) }
    var narratorFilter by remember { mutableStateOf("") }
    var topicFilter by remember { mutableStateOf("") }
    var selectedCollectionId by remember { mutableStateOf<Long?>(null) }
    var selectedBookId by remember { mutableStateOf<Long?>(null) }
    var selectedChapterId by remember { mutableStateOf<Long?>(null) }
    var exactPhraseOnly by remember { mutableStateOf(false) }
    var showAdvancedPanel by remember { mutableStateOf(openAdvancedInitially) }

    var availableBooks by remember { mutableStateOf<List<BookEntity>>(emptyList()) }
    var availableChapters by remember { mutableStateOf<List<ChapterEntity>>(emptyList()) }
    val distinctTopics by repository.observeDistinctTopics().collectAsState(initial = emptyList())
    var results by remember { mutableStateOf<List<HadithSearchResult>>(emptyList()) }
    var hasSearched by remember { mutableStateOf(false) }
    var isSearching by remember { mutableStateOf(false) }
    var searchGeneration by remember { mutableIntStateOf(0) }
    var currentOffset by remember { mutableIntStateOf(0) }
    var hasMoreResults by remember { mutableStateOf(false) }
    val pageSize = 40

    fun currentFilter() = SearchFilter(
        query = query,
        collectionId = selectedCollectionId,
        bookId = selectedBookId,
        chapterId = selectedChapterId,
        narratorQuery = narratorFilter,
        topicQuery = topicFilter,
        exactPhraseOnly = exactPhraseOnly
    )

    fun executeSearch() {
        val gen = ++searchGeneration
        isSearching = true
        scope.launch {
            val batch = repository.searchHadiths(currentFilter(), limit = pageSize, offset = 0)
            if (gen == searchGeneration) {
                results = batch
                currentOffset = batch.size
                hasMoreResults = batch.size >= pageSize
                hasSearched = true
                isSearching = false
            }
        }
    }

    fun loadMoreResults() {
        if (isSearching) return
        val gen = searchGeneration
        isSearching = true
        scope.launch {
            val nextBatch = repository.searchHadiths(currentFilter(), limit = pageSize, offset = currentOffset)
            if (gen == searchGeneration) {
                val existingIds = results.map { it.hadith.id }.toHashSet()
                val deduped = nextBatch.filter { existingIds.add(it.hadith.id) }
                results = results + deduped
                currentOffset += nextBatch.size
                hasMoreResults = nextBatch.size >= pageSize
                isSearching = false
            }
        }
    }

    LaunchedEffect(selectedCollectionId) {
        selectedBookId = null
        selectedChapterId = null
        availableChapters = emptyList()
        val cid = selectedCollectionId
        if (cid != null) {
            repository.observeBooksForCollection(cid).collect { books ->
                availableBooks = books
            }
        } else {
            availableBooks = emptyList()
        }
    }

    LaunchedEffect(selectedBookId) {
        selectedChapterId = null
        val bid = selectedBookId
        if (bid != null) {
            repository.observeChaptersForBook(bid).collect { chapters ->
                availableChapters = chapters
            }
        } else {
            availableChapters = emptyList()
        }
    }

    LaunchedEffect(Unit) {
        if (initialQuery.isNotBlank()) {
            executeSearch()
        }
    }

    Scaffold(
        containerColor = colors.canvasBackground,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (showAdvancedPanel) "Advanced Search" else "Search Hadith Library",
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
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Arabic, English, Bukhari 1, Hadith #, or Narrator") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear")
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    focusManager.clearFocus()
                    executeSearch()
                }),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("search_query_input")
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = showAdvancedPanel,
                    onClick = { showAdvancedPanel = !showAdvancedPanel },
                    label = { Text(if (showAdvancedPanel) "Hide Filters" else "Advanced Filters") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = SadaqahColors.ForestGreen,
                        selectedLabelColor = SadaqahColors.WarmIvory
                    ),
                    modifier = Modifier.testTag("search_toggle_filters_chip")
                )

                Button(
                    onClick = {
                        focusManager.clearFocus()
                        executeSearch()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SadaqahColors.ForestGreen,
                        contentColor = SadaqahColors.WarmIvory
                    ),
                    modifier = Modifier.testTag("search_execute_button")
                ) {
                    Text(if (isSearching) "Searching..." else "Search")
                }
            }

            if (showAdvancedPanel) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = colors.cardIvory,
                    border = BorderStroke(1.dp, colors.cardBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 300.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = narratorFilter,
                            onValueChange = { narratorFilter = it },
                            label = { Text("Narrator (e.g. Abu Hurairah)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = {
                                focusManager.clearFocus()
                                executeSearch()
                            }),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = topicFilter,
                            onValueChange = { topicFilter = it },
                            label = { Text("Topic / Subject") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = {
                                focusManager.clearFocus()
                                executeSearch()
                            }),
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (distinctTopics.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(distinctTopics, key = { it }) { topic ->
                                    FilterChip(
                                        selected = topicFilter.equals(topic, ignoreCase = true),
                                        onClick = { topicFilter = if (topicFilter == topic) "" else topic },
                                        label = { Text(topic, fontSize = 11.5.sp) }
                                    )
                                }
                            }
                        }

                        if (collections.isNotEmpty()) {
                            Text("Collection (${collections.size})", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = colors.textPrimary)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item(key = "all_collections") {
                                    FilterChip(
                                        selected = selectedCollectionId == null,
                                        onClick = { selectedCollectionId = null },
                                        label = { Text("All") }
                                    )
                                }
                                items(collections, key = { it.id }) { col ->
                                    FilterChip(
                                        selected = selectedCollectionId == col.id,
                                        onClick = { selectedCollectionId = col.id },
                                        label = { Text(col.nameEnglish) }
                                    )
                                }
                            }
                        }

                        if (availableBooks.isNotEmpty()) {
                            Text("Book (${availableBooks.size})", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = colors.textPrimary)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item(key = "all_books") {
                                    FilterChip(
                                        selected = selectedBookId == null,
                                        onClick = { selectedBookId = null },
                                        label = { Text("All Books") }
                                    )
                                }
                                items(availableBooks, key = { it.id }) { bk ->
                                    FilterChip(
                                        selected = selectedBookId == bk.id,
                                        onClick = { selectedBookId = bk.id },
                                        label = { Text("${bk.bookNumber}. ${bk.titleEnglish}", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                    )
                                }
                            }
                        }

                        if (availableChapters.isNotEmpty()) {
                            Text("Chapter (${availableChapters.size})", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = colors.textPrimary)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item(key = "all_chapters") {
                                    FilterChip(
                                        selected = selectedChapterId == null,
                                        onClick = { selectedChapterId = null },
                                        label = { Text("All Chapters") },
                                        modifier = Modifier.testTag("search_chapter_all_chip")
                                    )
                                }
                                items(availableChapters, key = { it.id }) { ch ->
                                    val labelNum = ch.chapterNumberEnglish ?: ch.chapterNumber
                                    FilterChip(
                                        selected = selectedChapterId == ch.id,
                                        onClick = { selectedChapterId = ch.id },
                                        label = {
                                            Text(
                                                "${labelNum?.let { "$it. " } ?: ""}${ch.titleEnglish}",
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Exact phrase / number only", fontSize = 13.5.sp, color = colors.textPrimary)
                                Text("Excludes broader keyword matches", fontSize = 11.5.sp, color = colors.textSecondary)
                            }
                            Switch(
                                checked = exactPhraseOnly,
                                onCheckedChange = { exactPhraseOnly = it }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            if (hasSearched && results.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = colors.cardIvory,
                    border = BorderStroke(1.dp, colors.cardBorder)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "No matching hadiths found",
                            fontFamily = LoraFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 16.sp,
                            color = colors.textPrimary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Verify that the desired collection dataset is installed or broaden your search terms.",
                            fontSize = 13.sp,
                            color = colors.textSecondary
                        )
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(results, key = { it.hadith.id }) { item ->
                        SearchResultCard(
                            result = item,
                            onClick = { onHadithClick(item.hadith.id) }
                        )
                    }
                    if (hasMoreResults) {
                        item {
                            OutlinedButton(
                                onClick = { loadMoreResults() },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Load More Results")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultCard(
    result: HadithSearchResult,
    onClick: () -> Unit
) {
    val colors = LocalSadaqahColors.current
    val hadith = result.hadith
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = colors.cardIvory,
        border = BorderStroke(1.dp, colors.cardBorder)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val headerTitle = if (hadith.hadithNumber.isNotBlank()) {
                    "${hadith.collectionNameEnglish} #${hadith.hadithNumber}"
                } else {
                    hadith.collectionNameEnglish
                }
                Text(
                    text = headerTitle,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (result.matchType == SearchMatchType.EXACT) {
                        SadaqahColors.ForestGreen
                    } else {
                        SadaqahColors.SageSurface
                    }
                ) {
                    Text(
                        text = if (result.matchType == SearchMatchType.EXACT) "Exact Match" else "Broader Match",
                        color = if (result.matchType == SearchMatchType.EXACT) SadaqahColors.WarmIvory else SadaqahColors.ForestGreen,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Text(
                text = "${hadith.bookTitleEnglish}${hadith.chapterTitleEnglish?.let { " • $it" } ?: ""}",
                fontSize = 11.5.sp,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (!hadith.arabicText.isNullOrBlank()) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Text(
                        text = hadith.arabicText,
                        fontFamily = NotoNaskhArabicFontFamily,
                        fontSize = 17.sp,
                        lineHeight = 29.sp,
                        color = colors.arabicText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            if (!hadith.englishText.isNullOrBlank()) {
                Text(
                    text = hadith.englishText,
                    fontFamily = LoraFontFamily,
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
                    color = colors.textPrimary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!hadith.narrator.isNullOrBlank()) {
                Text(
                    text = "Narrator: ${hadith.narrator}",
                    fontSize = 11.5.sp,
                    color = colors.textMuted
                )
            }
        }
    }
}
