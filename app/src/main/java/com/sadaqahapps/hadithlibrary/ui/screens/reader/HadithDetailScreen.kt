package com.sadaqahapps.hadithlibrary.ui.screens.reader

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sadaqahapps.hadithlibrary.data.local.entity.BookEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.HadithGradeEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.UserPreferencesEntity
import com.sadaqahapps.hadithlibrary.data.local.model.HadithWithContext
import com.sadaqahapps.hadithlibrary.data.repository.HadithRepository
import com.sadaqahapps.hadithlibrary.data.search.ArabicTextNormalizer
import com.sadaqahapps.hadithlibrary.ui.components.BookmarkDuotoneIcon
import com.sadaqahapps.hadithlibrary.ui.components.FolderDuotoneIcon
import com.sadaqahapps.hadithlibrary.ui.components.MemoriseMindIcon
import com.sadaqahapps.hadithlibrary.ui.components.RosetteDivider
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
fun HadithDetailScreen(
    hadithId: Long,
    repository: HadithRepository,
    preferences: UserPreferencesEntity,
    onBackClick: () -> Unit,
    onMemoriseClick: (Long) -> Unit,
    onHomeClick: (() -> Unit)? = null
) {
    val colors = LocalSadaqahColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val hadith by repository.observeHadith(hadithId).collectAsState(initial = null)
    val hadithEntity by repository.observeHadithEntity(hadithId).collectAsState(initial = null)
    val hadithGrades by repository.observeGradesForHadith(hadithId).collectAsState(initial = emptyList())
    val bookEntity by produceState<BookEntity?>(initialValue = null, key1 = hadith?.bookId) {
        value = hadith?.bookId?.let { repository.getBookById(it) }
    }
    val chapterEntity by repository.observeChapterById(hadith?.chapterId ?: -1L).collectAsState(initial = null)
    val notes by repository.observeNotesForHadith(hadithId).collectAsState(initial = emptyList())
    val allFolders by repository.observeAllFolders().collectAsState(initial = emptyList())
    val assignedFolderIds by repository.observeFolderIdsForHadith(hadithId).collectAsState(initial = emptyList())

    var showFolderDialog by remember { mutableStateOf(false) }
    var showNoteDialog by remember { mutableStateOf(false) }
    var editingNoteId by remember { mutableLongStateOf(0L) }
    var noteTitle by remember { mutableStateOf("") }
    var noteContent by remember { mutableStateOf("") }

    val isCompact = preferences.readingLayout == "COMPACT"
    val sectionSpacing = if (isCompact) 10.dp else 14.dp
    val cardPadding = if (isCompact) 13.dp else 18.dp

    Scaffold(
        containerColor = colors.canvasBackground,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = hadith?.let { h ->
                            if (h.hadithNumber.isNotBlank()) "${h.collectionNameEnglish} #${h.hadithNumber}"
                            else h.collectionNameEnglish
                        } ?: "Hadith Reader",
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
                    hadith?.let { h ->
                        IconButton(
                            onClick = {
                                scope.launch {
                                    repository.setBookmarked(h.id, !h.isBookmarked)
                                    snackbarHostState.showSnackbar(
                                        if (h.isBookmarked) "Bookmark removed (notes preserved)" else "Hadith bookmarked"
                                    )
                                }
                            },
                            modifier = Modifier.testTag("hadith_bookmark_button")
                        ) {
                            BookmarkDuotoneIcon(
                                size = 22.dp,
                                tint = if (h.isBookmarked) SadaqahColors.MutedGold else SadaqahColors.WarmIvory
                            )
                        }
                        IconButton(
                            onClick = {
                                val text = buildShareText(h, hadithGrades)
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, text)
                                }
                                context.startActivity(Intent.createChooser(intent, "Share Hadith"))
                            },
                            modifier = Modifier.testTag("hadith_share_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = "Share",
                                tint = SadaqahColors.WarmIvory
                            )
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
        val current = hadith
        if (current == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Hadith record unavailable.", color = colors.textSecondary)
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(sectionSpacing)
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.cardIvory,
                border = BorderStroke(1.dp, colors.cardBorderGold),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = current.collectionNameEnglish,
                        fontFamily = LoraFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
                    )
                    if (!current.collectionNameArabic.isNullOrBlank()) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                            Text(
                                text = current.collectionNameArabic,
                                fontFamily = NotoNaskhArabicFontFamily,
                                fontSize = 15.sp,
                                color = colors.arabicText,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    Text(
                        text = "Book ${current.bookNumber}: ${current.bookTitleEnglish}",
                        fontSize = 13.sp,
                        color = colors.textPrimary
                    )
                    val bookAr = bookEntity?.titleArabic
                    if (!bookAr.isNullOrBlank()) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                            Text(
                                text = bookAr,
                                fontFamily = NotoNaskhArabicFontFamily,
                                fontSize = 13.5.sp,
                                color = colors.textSecondary,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    val ch = chapterEntity
                    if (ch != null) {
                        val enNum = ch.chapterNumberEnglish ?: ch.chapterNumber
                        val enPrefix = enNum?.takeIf { it.isNotBlank() }?.let { "Chapter $it" } ?: "Chapter"
                        val enLabel = if (ch.titleEnglish.isNotBlank()) "$enPrefix: ${ch.titleEnglish}" else enPrefix
                        val arNum = ch.chapterNumberArabic
                        Text(
                            text = enLabel,
                            fontSize = 12.5.sp,
                            color = colors.textSecondary
                        )
                        if (!ch.titleArabic.isNullOrBlank()) {
                            val arPrefix = arNum?.takeIf { it.isNotBlank() }?.let { "باب $it: " } ?: ""
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                                Text(
                                    text = "$arPrefix${ch.titleArabic}",
                                    fontFamily = NotoNaskhArabicFontFamily,
                                    fontSize = 13.5.sp,
                                    color = colors.textSecondary,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    } else if (!current.chapterTitleEnglish.isNullOrBlank()) {
                        Text(
                            text = "Chapter ${current.chapterNumber ?: ""}: ${current.chapterTitleEnglish}",
                            fontSize = 12.5.sp,
                            color = colors.textSecondary
                        )
                    }
                    Text(
                        text = if (current.hadithNumber.isNotBlank()) {
                            "Hadith Number: ${current.hadithNumber}"
                        } else {
                            "Hadith Number: Not assigned in source"
                        },
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.textSecondary
                    )
                    if (!current.topics.isNullOrBlank()) {
                        Text(
                            text = "Topics: ${current.topics}",
                            fontSize = 12.sp,
                            color = colors.textMuted
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.cardIvory,
                border = BorderStroke(1.dp, colors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(cardPadding),
                    verticalArrangement = Arrangement.spacedBy(sectionSpacing)
                ) {
                    if (!current.arabicText.isNullOrBlank()) {
                        val arabicFont = runCatching {
                            ArabicFontChoice.valueOf(preferences.arabicFontChoice)
                        }.getOrDefault(ArabicFontChoice.CLASSIC_NASKH)
                        val displayArabic = if (preferences.showArabicDiacritics) {
                            current.arabicText
                        } else {
                            ArabicTextNormalizer.stripDiacritics(current.arabicText)
                        }

                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                            Text(
                                text = displayArabic,
                                style = arabicReadingTextStyle(preferences.arabicFontSizeSp, arabicFont),
                                color = colors.arabicText,
                                textAlign = TextAlign.Start,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    if (!current.arabicText.isNullOrBlank() && !current.englishText.isNullOrBlank()) {
                        RosetteDivider()
                    }

                    if (!current.narrator.isNullOrBlank()) {
                        Text(
                            text = "Narrator: ${current.narrator}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
                        )
                    }

                    if (!current.englishText.isNullOrBlank()) {
                        Text(
                            text = current.englishText,
                            fontFamily = LoraFontFamily,
                            fontSize = preferences.englishFontSizeSp.sp,
                            lineHeight = (preferences.englishFontSizeSp * (if (isCompact) 1.42f else 1.58f)).sp,
                            color = colors.textPrimary
                        )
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
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Reference & Authenticity",
                        fontFamily = LoraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp,
                        color = colors.textPrimary
                    )
                    val fallbackRef = if (current.hadithNumber.isNotBlank()) {
                        "${current.collectionNameEnglish}, Book ${current.bookNumber}, Hadith ${current.hadithNumber}"
                    } else {
                        "${current.collectionNameEnglish}, Book ${current.bookNumber}"
                    }
                    Text(
                        text = "Full Reference: ${current.collectionReference ?: fallbackRef}",
                        fontSize = 12.5.sp,
                        color = colors.textSecondary
                    )
                    if (hadithGrades.isNotEmpty()) {
                        Text(
                            text = "Scholarly Gradings (${hadithGrades.size})",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary
                        )
                        hadithGrades.forEach { g ->
                            val scholar = g.gradedBy.ifBlank { "Source unspecified" }
                            val langTag = g.lang.uppercase()
                            if (g.lang.equals("ar", ignoreCase = true)) {
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                                    Text(
                                        text = "• ${g.grade} — $scholar ($langTag)",
                                        fontFamily = NotoNaskhArabicFontFamily,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = SadaqahColors.SemanticSuccess,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            } else {
                                Text(
                                    text = "• ${g.grade} — $scholar ($langTag)",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = SadaqahColors.SemanticSuccess
                                )
                            }
                        }
                    } else if (!current.grading.isNullOrBlank()) {
                        val scholarNote = current.gradingScholar?.let { " — Graded by $it" }
                            ?: " — Grading source unrecorded in dataset"
                        Text(
                            text = "Authenticity: ${current.grading}$scholarNote",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = SadaqahColors.SemanticSuccess
                        )
                    } else {
                        Text(
                            text = "Authenticity Grading: Not recorded in installed source dataset.",
                            fontSize = 12.sp,
                            color = colors.textMuted
                        )
                    }
                    val entity = hadithEntity
                    if (entity != null) {
                        val idParts = buildList {
                            entity.sourceChapterId?.let { add("Chapter ID: $it") }
                            entity.englishUrn?.let { add("EN URN: $it") }
                            entity.arabicUrn?.let { add("AR URN: $it") }
                        }
                        if (idParts.isNotEmpty()) {
                            Text(
                                text = idParts.joinToString("  •  "),
                                fontSize = 11.5.sp,
                                color = colors.textMuted
                            )
                        }
                        if (!entity.sourceUrl.isNullOrBlank()) {
                            Text(
                                text = "Source URL: ${entity.sourceUrl}",
                                fontSize = 11.5.sp,
                                color = colors.textMuted
                            )
                        }
                    }
                    if (!current.sourceProvenance.isNullOrBlank()) {
                        Text(
                            text = "Dataset Provenance: ${current.sourceProvenance}",
                            fontSize = 11.5.sp,
                            color = colors.textMuted
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AssistChip(
                    onClick = {
                        scope.launch { repository.setBookmarked(current.id, !current.isBookmarked) }
                    },
                    label = { Text(if (current.isBookmarked) "Bookmarked" else "Bookmark") },
                    leadingIcon = {
                        BookmarkDuotoneIcon(
                            size = 16.dp,
                            tint = if (current.isBookmarked) SadaqahColors.AntiqueGold else SadaqahColors.ForestGreen
                        )
                    }
                )
                AssistChip(
                    onClick = { showFolderDialog = true },
                    label = { Text("Folders (${assignedFolderIds.size})") },
                    leadingIcon = { FolderDuotoneIcon(size = 16.dp, tint = SadaqahColors.ForestGreen) },
                    modifier = Modifier.testTag("hadith_folders_chip")
                )
                AssistChip(
                    onClick = {
                        editingNoteId = 0L
                        noteTitle = ""
                        noteContent = ""
                        showNoteDialog = true
                    },
                    label = { Text("Add Note") },
                    leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                    modifier = Modifier.testTag("hadith_add_note_button")
                )
                AssistChip(
                    onClick = { onMemoriseClick(current.id) },
                    label = { Text("Memorise") },
                    leadingIcon = { MemoriseMindIcon(size = 16.dp, tint = SadaqahColors.ForestGreen) },
                    modifier = Modifier.testTag("hadith_memorise_button")
                )
                AssistChip(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Hadith", buildShareText(current, hadithGrades)))
                        scope.launch { snackbarHostState.showSnackbar("Hadith copied to clipboard") }
                    },
                    label = { Text("Copy Text") },
                    modifier = Modifier.testTag("hadith_copy_button")
                )
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.cardIvory,
                border = BorderStroke(1.dp, colors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Personal Study Notes (${notes.size})",
                            fontFamily = LoraFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = colors.textPrimary
                        )
                        TextButton(
                            onClick = {
                                editingNoteId = 0L
                                noteTitle = ""
                                noteContent = ""
                                showNoteDialog = true
                            }
                        ) {
                            Text("New Note")
                        }
                    }

                    if (notes.isEmpty()) {
                        Text(
                            text = "No study notes added for this hadith yet.",
                            fontSize = 12.5.sp,
                            color = colors.textMuted
                        )
                    } else {
                        notes.forEach { note ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = colors.canvasBackground,
                                border = BorderStroke(0.8.dp, colors.cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = note.title,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.5.sp,
                                            color = colors.textPrimary
                                        )
                                        Spacer(modifier = Modifier.height(3.dp))
                                        Text(
                                            text = note.content,
                                            fontSize = 13.sp,
                                            color = colors.textSecondary
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            editingNoteId = note.id
                                            noteTitle = note.title
                                            noteContent = note.content
                                            showNoteDialog = true
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Edit,
                                            contentDescription = "Edit note",
                                            tint = colors.textSecondary
                                        )
                                    }
                                    IconButton(
                                        onClick = { scope.launch { repository.deleteNote(note.id) } }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = "Delete note",
                                            tint = SadaqahColors.SemanticDanger.copy(alpha = 0.75f)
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

    if (showFolderDialog) {
        AlertDialog(
            onDismissRequest = { showFolderDialog = false },
            title = { Text("Add to Study Folders") },
            text = {
                if (allFolders.isEmpty()) {
                    Text("No study folders exist yet. Create a folder in the Folders tab first.")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        allFolders.forEach { folder ->
                            val isChecked = assignedFolderIds.contains(folder.id)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable {
                                        scope.launch {
                                            if (isChecked) {
                                                repository.removeHadithFromFolder(folder.id, hadithId)
                                            } else {
                                                repository.addHadithToFolder(folder.id, hadithId)
                                            }
                                        }
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { checked ->
                                        scope.launch {
                                            if (checked) {
                                                repository.addHadithToFolder(folder.id, hadithId)
                                            } else {
                                                repository.removeHadithFromFolder(folder.id, hadithId)
                                            }
                                        }
                                    }
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(folder.name, fontSize = 14.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showFolderDialog = false }) { Text("Done") }
            }
        )
    }

    if (showNoteDialog) {
        AlertDialog(
            onDismissRequest = { showNoteDialog = false },
            title = { Text(if (editingNoteId == 0L) "Add Study Note" else "Edit Study Note") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = noteTitle,
                        onValueChange = { noteTitle = it },
                        label = { Text("Note Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = noteContent,
                        onValueChange = { noteContent = it },
                        label = { Text("Reflection / Scholarly Benefit") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (noteContent.isNotBlank()) {
                            scope.launch {
                                repository.saveNote(hadithId, noteTitle, noteContent, noteId = editingNoteId)
                                showNoteDialog = false
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SadaqahColors.ForestGreen)
                ) {
                    Text("Save Note")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNoteDialog = false }) { Text("Cancel") }
            }
        )
    }
}

private fun buildShareText(h: HadithWithContext, grades: List<HadithGradeEntity>): String {
    return buildString {
        if (!h.arabicText.isNullOrBlank()) appendLine(h.arabicText)
        if (!h.englishText.isNullOrBlank()) {
            appendLine()
            appendLine(h.englishText)
        }
        appendLine()
        val refLabel = if (h.hadithNumber.isNotBlank()) {
            "${h.collectionNameEnglish} #${h.hadithNumber} (${h.bookTitleEnglish})"
        } else {
            "${h.collectionNameEnglish} (${h.bookTitleEnglish})"
        }
        append(refLabel)
        if (grades.isNotEmpty()) {
            val summary = grades.joinToString("; ") { g ->
                if (g.gradedBy.isNotBlank()) "${g.grade} — ${g.gradedBy}" else g.grade
            }
            append(" — $summary")
        } else if (!h.grading.isNullOrBlank()) {
            append(" — ${h.grading}")
            if (!h.gradingScholar.isNullOrBlank()) append(" (${h.gradingScholar})")
        }
    }
}
