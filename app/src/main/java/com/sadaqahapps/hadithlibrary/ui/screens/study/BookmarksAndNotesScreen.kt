package com.sadaqahapps.hadithlibrary.ui.screens.study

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import com.sadaqahapps.hadithlibrary.data.local.model.NoteWithHadithSummary
import com.sadaqahapps.hadithlibrary.data.repository.HadithRepository
import com.sadaqahapps.hadithlibrary.ui.components.TopBarHomeButton
import com.sadaqahapps.hadithlibrary.ui.theme.LocalSadaqahColors
import com.sadaqahapps.hadithlibrary.ui.theme.LoraFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.NotoNaskhArabicFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.SadaqahColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookmarksAndNotesScreen(
    repository: HadithRepository,
    onBackClick: () -> Unit,
    onHadithClick: (Long) -> Unit,
    onHomeClick: (() -> Unit)? = null
) {
    val colors = LocalSadaqahColors.current
    val scope = rememberCoroutineScope()
    var selectedTab by remember { mutableIntStateOf(0) }
    var searchFilter by remember { mutableStateOf("") }

    var editingNote by remember { mutableStateOf<NoteWithHadithSummary?>(null) }
    var editTitle by remember { mutableStateOf("") }
    var editContent by remember { mutableStateOf("") }

    val bookmarks by repository.observeBookmarkedHadiths(searchFilter).collectAsState(initial = emptyList())
    val notes by repository.observeAllNotes(searchFilter).collectAsState(initial = emptyList())

    Scaffold(
        containerColor = colors.canvasBackground,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Bookmarks & Study Notes",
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
        ) {
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = colors.cardIvory,
                contentColor = SadaqahColors.ForestGreen
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Bookmarks (${bookmarks.size})") },
                    modifier = Modifier.testTag("bookmarks_tab")
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Notes (${notes.size})") },
                    modifier = Modifier.testTag("notes_tab")
                )
            }

            OutlinedTextField(
                value = searchFilter,
                onValueChange = { searchFilter = it },
                label = { Text("Search saved bookmarks & notes") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .testTag("bookmarks_notes_search_input")
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (selectedTab == 0) {
                    if (bookmarks.isEmpty()) {
                        item {
                            EmptyStudyCard(
                                title = "No Bookmarked Hadiths",
                                body = "Bookmark any hadith while reading to access it offline here."
                            )
                        }
                    } else {
                        items(bookmarks, key = { it.id }) { item ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onHadithClick(item.id) },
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
                                        Text(
                                            text = "${item.collectionNameEnglish} #${item.hadithNumber}",
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen,
                                            fontSize = 13.sp
                                        )
                                        IconButton(
                                            onClick = { scope.launch { repository.setBookmarked(item.id, false) } }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Delete,
                                                contentDescription = "Remove bookmark",
                                                tint = SadaqahColors.SemanticDanger.copy(alpha = 0.78f)
                                            )
                                        }
                                    }
                                    if (!item.arabicText.isNullOrBlank()) {
                                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                                            Text(
                                                text = item.arabicText,
                                                fontFamily = NotoNaskhArabicFontFamily,
                                                fontSize = 16.sp,
                                                color = colors.arabicText,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                    if (!item.englishText.isNullOrBlank()) {
                                        Text(
                                            text = item.englishText,
                                            fontFamily = LoraFontFamily,
                                            fontSize = 13.sp,
                                            color = colors.textPrimary,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    if (notes.isEmpty()) {
                        item {
                            EmptyStudyCard(
                                title = "No Personal Study Notes",
                                body = "Add personal reflections and benefits inside any Hadith Reader screen."
                            )
                        }
                    } else {
                        items(notes, key = { it.noteId }) { note ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onHadithClick(note.hadithId) },
                                shape = RoundedCornerShape(12.dp),
                                color = colors.cardIvory,
                                border = BorderStroke(1.dp, colors.cardBorder)
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = note.title,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.5.sp,
                                            color = colors.textPrimary
                                        )
                                        Text(
                                            text = "${note.collectionName} #${note.hadithNumber}",
                                            fontSize = 11.5.sp,
                                            color = colors.goldAccent
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = note.content,
                                            fontSize = 13.sp,
                                            color = colors.textSecondary,
                                            maxLines = 4,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            editTitle = note.title
                                            editContent = note.content
                                            editingNote = note
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Edit,
                                            contentDescription = "Edit note",
                                            tint = colors.textSecondary
                                        )
                                    }
                                    IconButton(
                                        onClick = { scope.launch { repository.deleteNote(note.noteId) } }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = "Delete note",
                                            tint = SadaqahColors.SemanticDanger.copy(alpha = 0.78f)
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

    editingNote?.let { target ->
        AlertDialog(
            onDismissRequest = { editingNote = null },
            title = { Text("Edit Study Note") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = editTitle,
                        onValueChange = { editTitle = it },
                        label = { Text("Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editContent,
                        onValueChange = { editContent = it },
                        label = { Text("Note Content") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (editContent.isNotBlank()) {
                            scope.launch {
                                repository.saveNote(
                                    hadithId = target.hadithId,
                                    title = editTitle,
                                    content = editContent,
                                    noteId = target.noteId
                                )
                                editingNote = null
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SadaqahColors.ForestGreen)
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingNote = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun EmptyStudyCard(title: String, body: String) {
    val colors = LocalSadaqahColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.cardIvory,
        border = BorderStroke(1.dp, colors.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, fontFamily = LoraFontFamily, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
            Text(body, fontSize = 13.sp, color = colors.textSecondary)
        }
    }
}
