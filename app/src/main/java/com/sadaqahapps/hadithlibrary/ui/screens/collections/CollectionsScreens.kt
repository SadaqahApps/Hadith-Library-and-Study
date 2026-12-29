package com.sadaqahapps.hadithlibrary.ui.screens.collections

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sadaqahapps.hadithlibrary.data.importexport.DatasetImportResult
import com.sadaqahapps.hadithlibrary.data.importexport.HadithDatasetImporter
import com.sadaqahapps.hadithlibrary.data.local.entity.BookEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.ChapterEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.CollectionEntity
import com.sadaqahapps.hadithlibrary.data.local.model.HadithWithContext
import com.sadaqahapps.hadithlibrary.data.repository.HadithRepository
import com.sadaqahapps.hadithlibrary.ui.components.OpenBookDuotoneIcon
import com.sadaqahapps.hadithlibrary.ui.components.StackedBooksIcon
import com.sadaqahapps.hadithlibrary.ui.theme.LocalSadaqahColors
import com.sadaqahapps.hadithlibrary.ui.theme.LoraFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.NotoNaskhArabicFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.SadaqahColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionsScreen(
    collections: List<CollectionEntity>,
    importer: HadithDatasetImporter,
    repository: HadithRepository,
    onCollectionClick: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalSadaqahColors.current
    val scope = rememberCoroutineScope()
    var isImporting by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<CollectionEntity?>(null) }
    var showPasteJsonDialog by remember { mutableStateOf(false) }
    var pastedJson by remember { mutableStateOf("") }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                isImporting = true
                statusMessage = when (val res = importer.importFromUri(uri)) {
                    is DatasetImportResult.Success ->
                        "Imported ${res.collectionName} (${res.hadithCount} hadiths) into offline library."
                    is DatasetImportResult.Failure ->
                        "Import failed: ${res.reason}"
                }
                isImporting = false
            }
        }
    }

    Scaffold(
        modifier = modifier,
        containerColor = colors.canvasBackground,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Hadith Collections",
                        fontFamily = LoraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        color = SadaqahColors.WarmIvory
                    )
                },
                actions = {
                    TextButton(
                        onClick = { showPasteJsonDialog = true },
                        enabled = !isImporting,
                        modifier = Modifier.testTag("collections_paste_json_button")
                    ) {
                        Text("Paste JSON", color = SadaqahColors.WarmIvory, fontSize = 12.5.sp)
                    }
                    IconButton(
                        onClick = { filePicker.launch(arrayOf("application/json", "text/plain")) },
                        enabled = !isImporting,
                        modifier = Modifier.testTag("collections_import_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Import dataset JSON",
                            tint = SadaqahColors.MutedGold
                        )
                    }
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
            if (isImporting) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.cardIvory,
                        border = BorderStroke(1.dp, colors.cardBorderGold),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = SadaqahColors.ForestGreen
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text("Importing & indexing collection offline...", color = colors.textPrimary)
                        }
                    }
                }
            }

            if (statusMessage != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.cardIvory,
                        border = BorderStroke(1.dp, colors.cardBorderGold),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = statusMessage!!,
                            color = colors.textPrimary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            if (collections.isEmpty()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = colors.cardIvory,
                        border = BorderStroke(1.dp, colors.cardBorderGold)
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            StackedBooksIcon(size = 42.dp, tint = SadaqahColors.ForestGreen)
                            Text(
                                text = "Library Database Empty",
                                fontFamily = LoraFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 18.sp,
                                color = colors.textPrimary
                            )
                            Text(
                                text = "Only collections actually installed on your device are shown here. Import a sourced Hadith JSON dataset with provenance and license metadata to browse offline.",
                                fontSize = 13.5.sp,
                                lineHeight = 20.sp,
                                color = colors.textSecondary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = { filePicker.launch(arrayOf("application/json", "text/plain")) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = SadaqahColors.ForestGreen,
                                        contentColor = SadaqahColors.WarmIvory
                                    ),
                                    modifier = Modifier.testTag("collections_select_file_button")
                                ) {
                                    Text("Select JSON File")
                                }
                                OutlinedButton(
                                    onClick = { showPasteJsonDialog = true },
                                    modifier = Modifier.testTag("collections_empty_paste_json_button")
                                ) {
                                    Text("Paste JSON")
                                }
                            }
                        }
                    }
                }
            } else {
                items(collections, key = { it.id }) { collection ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onCollectionClick(collection.id) },
                        shape = RoundedCornerShape(14.dp),
                        color = colors.cardIvory,
                        border = BorderStroke(1.dp, colors.cardBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OpenBookDuotoneIcon(
                                size = 30.dp,
                                primaryColor = SadaqahColors.ForestGreen,
                                accentColor = SadaqahColors.MutedGold
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = collection.nameEnglish,
                                    fontFamily = LoraFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 16.sp,
                                    color = colors.textPrimary
                                )
                                if (!collection.nameArabic.isNullOrBlank()) {
                                    Text(
                                        text = collection.nameArabic,
                                        fontFamily = NotoNaskhArabicFontFamily,
                                        fontSize = 14.sp,
                                        color = colors.goldAccent
                                    )
                                }
                                Text(
                                    text = "${collection.totalHadithCount} hadiths  •  ${collection.sourceAttribution}",
                                    fontSize = 12.sp,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "License: ${collection.licenseInfo}",
                                    fontSize = 11.sp,
                                    color = colors.textMuted
                                )
                            }
                            IconButton(onClick = { pendingDelete = collection }) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "Remove collection",
                                    tint = SadaqahColors.SemanticDanger.copy(alpha = 0.78f)
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = colors.textSecondary
                            )
                        }
                    }
                }
            }
        }
    }

    if (showPasteJsonDialog) {
        AlertDialog(
            onDismissRequest = { showPasteJsonDialog = false },
            title = { Text("Paste Collection Dataset JSON") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Paste a verified Hadith collection JSON payload containing slug, nameEnglish, sourceAttribution, licenseInfo, and books.",
                        fontSize = 12.5.sp,
                        color = colors.textSecondary
                    )
                    OutlinedTextField(
                        value = pastedJson,
                        onValueChange = { pastedJson = it },
                        label = { Text("Collection JSON") },
                        minLines = 5,
                        maxLines = 10,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("collections_paste_json_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (pastedJson.isNotBlank()) {
                            showPasteJsonDialog = false
                            scope.launch {
                                isImporting = true
                                statusMessage = when (val res = importer.importFromJsonString(pastedJson)) {
                                    is DatasetImportResult.Success -> {
                                        pastedJson = ""
                                        "Imported ${res.collectionName} (${res.hadithCount} hadiths) into offline library."
                                    }
                                    is DatasetImportResult.Failure ->
                                        "Import failed: ${res.reason}"
                                }
                                isImporting = false
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SadaqahColors.ForestGreen),
                    modifier = Modifier.testTag("collections_paste_json_confirm_button")
                ) {
                    Text("Import")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPasteJsonDialog = false }) { Text("Cancel") }
            }
        )
    }

    pendingDelete?.let { col ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Remove ${col.nameEnglish}?") },
            text = {
                Text("This removes the installed collection and its ${col.totalHadithCount} indexed hadith records from local storage.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            repository.deleteCollection(col.id)
                            pendingDelete = null
                        }
                    }
                ) {
                    Text("Remove", color = SadaqahColors.SemanticDanger)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionDetailScreen(
    collectionId: Long,
    repository: HadithRepository,
    onBackClick: () -> Unit,
    onBookClick: (Long) -> Unit
) {
    val colors = LocalSadaqahColors.current
    var collection by remember { mutableStateOf<CollectionEntity?>(null) }
    val books by repository.observeBooksForCollection(collectionId).collectAsState(initial = emptyList())

    LaunchedEffect(collectionId) {
        collection = repository.getCollectionById(collectionId)
    }

    Scaffold(
        containerColor = colors.canvasBackground,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = collection?.nameEnglish ?: "Collection",
                        fontFamily = LoraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        color = SadaqahColors.WarmIvory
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
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SadaqahColors.ForestGreen)
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            collection?.let { col ->
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.cardIvory,
                        border = BorderStroke(1.dp, colors.cardBorderGold),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (!col.compiler.isNullOrBlank()) {
                                Text("Compiler: ${col.compiler}", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colors.textPrimary)
                            }
                            if (!col.description.isNullOrBlank()) {
                                Text(col.description, fontSize = 12.5.sp, color = colors.textSecondary)
                            }
                            Text(
                                "Source: ${col.sourceAttribution} (${col.licenseInfo})",
                                fontSize = 11.5.sp,
                                color = colors.textMuted
                            )
                        }
                    }
                }
            }

            items(books, key = { it.id }) { book ->
                BookRowCard(book = book, onClick = { onBookClick(book.id) })
            }
        }
    }
}

@Composable
private fun BookRowCard(book: BookEntity, onClick: () -> Unit) {
    val colors = LocalSadaqahColors.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = colors.cardIvory,
        border = BorderStroke(1.dp, colors.cardBorder)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = SadaqahColors.ForestGreen
            ) {
                Text(
                    text = book.bookNumber,
                    color = SadaqahColors.MutedGold,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = book.titleEnglish,
                    fontFamily = LoraFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = colors.textPrimary
                )
                if (!book.titleArabic.isNullOrBlank()) {
                    Text(
                        text = book.titleArabic,
                        fontFamily = NotoNaskhArabicFontFamily,
                        fontSize = 14.sp,
                        color = colors.textSecondary
                    )
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = colors.textSecondary
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookChaptersAndHadithsScreen(
    bookId: Long,
    repository: HadithRepository,
    onBackClick: () -> Unit,
    onHadithClick: (Long) -> Unit
) {
    val colors = LocalSadaqahColors.current
    val scope = rememberCoroutineScope()
    val chapters by repository.observeChaptersForBook(bookId).collectAsState(initial = emptyList())
    var selectedChapterId by remember { mutableStateOf<Long?>(null) }
    var hadiths by remember { mutableStateOf<List<HadithWithContext>>(emptyList()) }
    var currentOffset by remember { mutableIntStateOf(0) }
    var hasMore by remember { mutableStateOf(true) }
    val pageSize = 30

    fun loadFirstPage() {
        scope.launch {
            val firstBatch = repository.getHadithsForBookPaged(
                bookId = bookId,
                chapterId = selectedChapterId,
                limit = pageSize,
                offset = 0
            )
            hadiths = firstBatch
            currentOffset = firstBatch.size
            hasMore = firstBatch.size == pageSize
        }
    }

    fun loadMore() {
        if (!hasMore) return
        scope.launch {
            val nextBatch = repository.getHadithsForBookPaged(
                bookId = bookId,
                chapterId = selectedChapterId,
                limit = pageSize,
                offset = currentOffset
            )
            hadiths = hadiths + nextBatch
            currentOffset += nextBatch.size
            hasMore = nextBatch.size == pageSize
        }
    }

    LaunchedEffect(bookId, selectedChapterId) {
        loadFirstPage()
    }

    Scaffold(
        containerColor = colors.canvasBackground,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = hadiths.firstOrNull()?.bookTitleEnglish ?: "Book & Chapters",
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
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SadaqahColors.ForestGreen)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (chapters.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        FilterChip(
                            selected = selectedChapterId == null,
                            onClick = { selectedChapterId = null },
                            label = { Text("All Chapters") }
                        )
                    }
                    items(chapters, key = { it.id }) { chapter: ChapterEntity ->
                        FilterChip(
                            selected = selectedChapterId == chapter.id,
                            onClick = { selectedChapterId = chapter.id },
                            label = {
                                val prefix = chapter.chapterNumber?.let { "$it. " } ?: ""
                                Text("$prefix${chapter.titleEnglish}", maxLines = 1)
                            }
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(hadiths, key = { it.id }) { item ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onHadithClick(item.id) },
                        shape = RoundedCornerShape(12.dp),
                        color = colors.cardIvory,
                        border = BorderStroke(1.dp, colors.cardBorder)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Hadith ${item.hadithNumber}",
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen,
                                    fontSize = 13.sp
                                )
                                if (!item.grading.isNullOrBlank()) {
                                    Text(
                                        text = item.grading,
                                        color = SadaqahColors.SemanticSuccess,
                                        fontSize = 11.5.sp
                                    )
                                }
                            }
                            if (!item.arabicText.isNullOrBlank()) {
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                                    Text(
                                        text = item.arabicText,
                                        fontFamily = NotoNaskhArabicFontFamily,
                                        fontSize = 17.sp,
                                        lineHeight = 29.sp,
                                        color = colors.arabicText,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                            if (!item.englishText.isNullOrBlank()) {
                                Text(
                                    text = item.englishText,
                                    fontFamily = LoraFontFamily,
                                    fontSize = 13.5.sp,
                                    lineHeight = 19.sp,
                                    color = colors.textPrimary,
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                if (hasMore) {
                    item {
                        OutlinedButton(
                            onClick = { loadMore() },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Load More Hadiths")
                        }
                    }
                }
            }
        }
    }
}
