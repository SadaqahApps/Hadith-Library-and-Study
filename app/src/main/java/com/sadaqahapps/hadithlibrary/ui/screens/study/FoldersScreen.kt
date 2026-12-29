package com.sadaqahapps.hadithlibrary.ui.screens.study

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sadaqahapps.hadithlibrary.data.local.entity.StudyFolderEntity
import com.sadaqahapps.hadithlibrary.data.local.model.FolderWithCounts
import com.sadaqahapps.hadithlibrary.data.local.model.HadithWithContext
import com.sadaqahapps.hadithlibrary.data.repository.HadithRepository
import com.sadaqahapps.hadithlibrary.ui.components.FolderDuotoneIcon
import com.sadaqahapps.hadithlibrary.ui.theme.LocalSadaqahColors
import com.sadaqahapps.hadithlibrary.ui.theme.LoraFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.SadaqahColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoldersScreen(
    repository: HadithRepository,
    onHadithClick: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalSadaqahColors.current
    val scope = rememberCoroutineScope()

    val breadcrumbStack = remember { mutableStateListOf<StudyFolderEntity>() }
    val currentFolderId = breadcrumbStack.lastOrNull()?.id
    var searchInFolder by remember { mutableStateOf("") }

    BackHandler(enabled = breadcrumbStack.isNotEmpty()) {
        breadcrumbStack.removeAt(breadcrumbStack.lastIndex)
    }

    val allFolders by repository.observeAllFolders().collectAsState(initial = emptyList())
    val childFolders by repository.observeChildFolders(currentFolderId).collectAsState(initial = emptyList())
    val folderHadiths by if (currentFolderId != null) {
        repository.observeHadithsInFolder(currentFolderId, searchInFolder).collectAsState(initial = emptyList())
    } else {
        remember { mutableStateOf(emptyList()) }
    }

    var showCreateDialog by remember { mutableStateOf(false) }
    var editingFolder by remember { mutableStateOf<FolderWithCounts?>(null) }
    var deletingFolder by remember { mutableStateOf<FolderWithCounts?>(null) }
    var movingFolder by remember { mutableStateOf<FolderWithCounts?>(null) }
    var movingHadith by remember { mutableStateOf<HadithWithContext?>(null) }
    var dialogName by remember { mutableStateOf("") }
    var dialogDesc by remember { mutableStateOf("") }

    LaunchedEffect(currentFolderId) {
        searchInFolder = ""
    }

    Scaffold(
        modifier = modifier,
        containerColor = colors.canvasBackground,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = breadcrumbStack.lastOrNull()?.name ?: "Study Folders",
                        fontFamily = LoraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        color = SadaqahColors.WarmIvory
                    )
                },
                navigationIcon = {
                    if (breadcrumbStack.isNotEmpty()) {
                        IconButton(onClick = { breadcrumbStack.removeAt(breadcrumbStack.lastIndex) }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Up one folder",
                                tint = SadaqahColors.WarmIvory
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SadaqahColors.ForestGreen)
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    dialogName = ""
                    dialogDesc = ""
                    showCreateDialog = true
                },
                containerColor = SadaqahColors.ForestGreen,
                contentColor = SadaqahColors.WarmIvory,
                modifier = Modifier.testTag("folders_create_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = "Create folder or subfolder")
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (breadcrumbStack.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item {
                        FilterChip(
                            selected = false,
                            onClick = { breadcrumbStack.clear() },
                            label = { Text("Root") }
                        )
                    }
                    items(breadcrumbStack.indices.toList()) { idx ->
                        val f = breadcrumbStack[idx]
                        FilterChip(
                            selected = idx == breadcrumbStack.lastIndex,
                            onClick = {
                                while (breadcrumbStack.size > idx + 1) {
                                    breadcrumbStack.removeAt(breadcrumbStack.lastIndex)
                                }
                            },
                            label = { Text(f.name) }
                        )
                    }
                }
            }

            if (currentFolderId != null) {
                OutlinedTextField(
                    value = searchInFolder,
                    onValueChange = { searchInFolder = it },
                    label = { Text("Search within this folder") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("folders_search_input")
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (childFolders.isEmpty() && folderHadiths.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = colors.cardIvory,
                            border = BorderStroke(1.dp, colors.cardBorderGold),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (currentFolderId == null) "Organise Your Hadith Studies" else "Empty Study Folder",
                                    fontFamily = LoraFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 16.sp,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = "Create folders and nested subfolders (such as Aqeedah → Lesson 1 → Tawheed, or Fiqh → Purification → Salah), and add or move hadiths across folders.",
                                    fontSize = 13.sp,
                                    color = colors.textSecondary
                                )
                            }
                        }
                    }
                }

                items(childFolders, key = { "folder_${it.id}" }) { folder ->
                    var showMenu by remember { mutableStateOf(false) }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                scope.launch {
                                    repository.getFolderById(folder.id)?.let { entity ->
                                        breadcrumbStack.add(entity)
                                    }
                                }
                            },
                        shape = RoundedCornerShape(12.dp),
                        color = colors.cardIvory,
                        border = BorderStroke(1.dp, colors.cardBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FolderDuotoneIcon(size = 28.dp, tint = SadaqahColors.ForestGreen)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = folder.name,
                                    fontFamily = LoraFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.5.sp,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = "${folder.subfolderCount} subfolders  •  ${folder.hadithCount} hadiths",
                                    fontSize = 12.sp,
                                    color = colors.textSecondary
                                )
                            }
                            IconButton(onClick = { showMenu = true }) {
                                Icon(Icons.Default.MoreVert, contentDescription = "Folder options", tint = colors.textSecondary)
                                DropdownMenu(
                                    expanded = showMenu,
                                    onDismissRequest = { showMenu = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Rename") },
                                        leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                        onClick = {
                                            showMenu = false
                                            dialogName = folder.name
                                            dialogDesc = folder.description
                                            editingFolder = folder
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Move Folder") },
                                        onClick = {
                                            showMenu = false
                                            movingFolder = folder
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Delete Folder", color = SadaqahColors.SemanticDanger) },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = null,
                                                tint = SadaqahColors.SemanticDanger
                                            )
                                        },
                                        onClick = {
                                            showMenu = false
                                            deletingFolder = folder
                                        }
                                    )
                                }
                            }
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = colors.textSecondary)
                        }
                    }
                }

                if (folderHadiths.isNotEmpty()) {
                    item {
                        Spacer(modifier = Modifier.padding(top = 6.dp))
                        Text(
                            text = "Saved Hadiths (${folderHadiths.size})",
                            fontFamily = LoraFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = colors.textPrimary
                        )
                    }

                    items(folderHadiths, key = { "hadith_${it.id}" }) { hadith ->
                        var showHadithMenu by remember { mutableStateOf(false) }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onHadithClick(hadith.id) },
                            shape = RoundedCornerShape(12.dp),
                            color = colors.cardIvory,
                            border = BorderStroke(1.dp, colors.cardBorder)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "${hadith.collectionNameEnglish} #${hadith.hadithNumber}",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
                                    )
                                    if (!hadith.englishText.isNullOrBlank()) {
                                        Text(
                                            text = hadith.englishText,
                                            fontFamily = LoraFontFamily,
                                            fontSize = 13.sp,
                                            color = colors.textPrimary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (currentFolderId != null) {
                                    IconButton(onClick = { showHadithMenu = true }) {
                                        Icon(Icons.Default.MoreVert, contentDescription = "Hadith folder actions", tint = colors.textMuted)
                                        DropdownMenu(
                                            expanded = showHadithMenu,
                                            onDismissRequest = { showHadithMenu = false }
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text("Move to Another Folder") },
                                                onClick = {
                                                    showHadithMenu = false
                                                    movingHadith = hadith
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Remove from Folder") },
                                                onClick = {
                                                    showHadithMenu = false
                                                    scope.launch {
                                                        repository.removeHadithFromFolder(currentFolderId, hadith.id)
                                                    }
                                                }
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

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text(if (currentFolderId == null) "New Study Folder" else "New Subfolder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = dialogName,
                        onValueChange = { dialogName = it },
                        label = { Text("Folder Name (e.g. Aqeedah, Lesson 1)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = dialogDesc,
                        onValueChange = { dialogDesc = it },
                        label = { Text("Description (optional)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (dialogName.isNotBlank()) {
                            scope.launch {
                                repository.createFolder(dialogName, dialogDesc, currentFolderId)
                                showCreateDialog = false
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SadaqahColors.ForestGreen)
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            }
        )
    }

    editingFolder?.let { target ->
        AlertDialog(
            onDismissRequest = { editingFolder = null },
            title = { Text("Rename Folder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = dialogName,
                        onValueChange = { dialogName = it },
                        label = { Text("Folder Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = dialogDesc,
                        onValueChange = { dialogDesc = it },
                        label = { Text("Description") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (dialogName.isNotBlank()) {
                            scope.launch {
                                repository.getFolderById(target.id)?.let { entity ->
                                    repository.renameFolder(entity, dialogName, dialogDesc)
                                }
                                editingFolder = null
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SadaqahColors.ForestGreen)
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingFolder = null }) { Text("Cancel") }
            }
        )
    }

    movingFolder?.let { target ->
        val validDestinations = allFolders.filter { it.id != target.id }
        AlertDialog(
            onDismissRequest = { movingFolder = null },
            title = { Text("Move \"${target.name}\"") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Select a destination folder (circular moves are ignored):", fontSize = 12.5.sp, color = colors.textSecondary)
                    TextButton(
                        onClick = {
                            scope.launch {
                                repository.getFolderById(target.id)?.let { entity ->
                                    repository.moveFolder(entity, null)
                                }
                                movingFolder = null
                            }
                        }
                    ) {
                        Text("Root (Top Level)")
                    }
                    validDestinations.forEach { dest ->
                        TextButton(
                            onClick = {
                                scope.launch {
                                    repository.getFolderById(target.id)?.let { entity ->
                                        repository.moveFolder(entity, dest.id)
                                    }
                                    movingFolder = null
                                }
                            }
                        ) {
                            Text(dest.name)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { movingFolder = null }) { Text("Cancel") }
            }
        )
    }

    movingHadith?.let { targetHadith ->
        val sourceFolderId = currentFolderId
        val otherFolders = allFolders.filter { it.id != sourceFolderId }
        AlertDialog(
            onDismissRequest = { movingHadith = null },
            title = { Text("Move Hadith #${targetHadith.hadithNumber}") },
            text = {
                if (otherFolders.isEmpty()) {
                    Text("Create another folder first to move this hadith into it.")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        otherFolders.forEach { dest ->
                            TextButton(
                                onClick = {
                                    if (sourceFolderId != null) {
                                        scope.launch {
                                            repository.moveHadithBetweenFolders(targetHadith.id, sourceFolderId, dest.id)
                                            movingHadith = null
                                        }
                                    }
                                }
                            ) {
                                Text(dest.name)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { movingHadith = null }) { Text("Cancel") }
            }
        )
    }

    deletingFolder?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingFolder = null },
            title = { Text("Delete \"${target.name}\"?") },
            text = {
                Text(
                    "Deleting this folder permanently removes ${target.subfolderCount} direct subfolder(s) and unlinks ${target.hadithCount} hadith reference(s) from this folder. " +
                        "The underlying hadiths, bookmarks, and your personal study notes are NOT deleted."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            repository.deleteFolder(target.id)
                            deletingFolder = null
                        }
                    }
                ) {
                    Text("Delete Folder", color = SadaqahColors.SemanticDanger)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingFolder = null }) { Text("Cancel") }
            }
        )
    }
}
