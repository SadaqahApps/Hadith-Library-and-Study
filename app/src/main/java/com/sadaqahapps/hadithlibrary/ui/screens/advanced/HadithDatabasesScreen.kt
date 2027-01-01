package com.sadaqahapps.hadithlibrary.ui.screens.advanced

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sadaqahapps.hadithlibrary.data.kg.HadithKgImporter
import com.sadaqahapps.hadithlibrary.data.local.HadithDatabase
import com.sadaqahapps.hadithlibrary.data.local.entity.AdvancedDatabaseEntity
import com.sadaqahapps.hadithlibrary.data.local.model.KgImportProgress
import com.sadaqahapps.hadithlibrary.data.local.model.OnlineConnectionInfo
import com.sadaqahapps.hadithlibrary.data.repository.AdvancedStudiesRepository
import com.sadaqahapps.hadithlibrary.ui.components.DatabaseStackIcon
import com.sadaqahapps.hadithlibrary.ui.components.RosetteDivider
import com.sadaqahapps.hadithlibrary.ui.components.TopBarHomeButton
import com.sadaqahapps.hadithlibrary.ui.theme.LocalSadaqahColors
import com.sadaqahapps.hadithlibrary.ui.theme.LoraFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.NotoNaskhArabicFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.SadaqahColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HadithDatabasesScreen(
    databases: List<AdvancedDatabaseEntity>,
    repository: AdvancedStudiesRepository,
    importer: HadithKgImporter,
    researchDbManager: com.sadaqahapps.hadithlibrary.data.kg.HadithAppDbDownloadManager? = null,
    onBackClick: () -> Unit,
    onOpenSanadExplorer: () -> Unit,
    onBrowseOnlineClick: () -> Unit,
    onHomeClick: (() -> Unit)? = null
) {
    val colors = LocalSadaqahColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val progress by importer.progress.collectAsState()

    var activeJob by remember { mutableStateOf<Job?>(null) }
    var schemaDialogDb by remember { mutableStateOf<AdvancedDatabaseEntity?>(null) }
    var showDownloadConfirm by remember { mutableStateOf(false) }
    var showPasteJsonDialog by remember { mutableStateOf(false) }
    var pastedJson by remember { mutableStateOf("") }
    var deleteCandidate by remember { mutableStateOf<AdvancedDatabaseEntity?>(null) }

    var isProbingOnline by remember { mutableStateOf(false) }
    var onlineInfo by remember { mutableStateOf<OnlineConnectionInfo?>(null) }
    var onlineProbeError by remember { mutableStateOf<String?>(null) }
    var showOnlineSchemaDialog by remember { mutableStateOf(false) }
    var showAdvancedOptions by remember { mutableStateOf(false) }

    val sqlitePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            activeJob = scope.launch { importer.attachSqliteFromUri(uri) }
        }
    }

    val jsonPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            activeJob = scope.launch { importer.importJsonFromUri(uri) }
        }
    }

    Scaffold(
        containerColor = colors.canvasBackground,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Hadith Databases",
                            fontFamily = LoraFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 18.sp,
                            color = SadaqahColors.WarmIvory
                        )
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                            Text(
                                text = "قواعد بيانات الحديث",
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
                        modifier = Modifier.testTag("kg_databases_back_button")
                    ) {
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
                .padding(padding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 840.dp)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item { Spacer(modifier = Modifier.height(2.dp)) }

                // Live import / download status card
                when (val state = progress) {
                    is KgImportProgress.Working -> {
                        item {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = colors.cardIvory,
                                border = BorderStroke(1.2.dp, colors.cardBorderGold),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = state.phase,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.5.sp,
                                        color = colors.textPrimary
                                    )
                                    if (state.totalBytes > 0) {
                                        LinearProgressIndicator(
                                            progress = {
                                                (state.bytesDone.toFloat() / state.totalBytes.toFloat()).coerceIn(0f, 1f)
                                            },
                                            color = SadaqahColors.ForestGreen,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Text(
                                            text = "${formatBytes(state.bytesDone)} / ${formatBytes(state.totalBytes)}",
                                            fontSize = 12.sp,
                                            color = colors.textSecondary
                                        )
                                    } else {
                                        LinearProgressIndicator(
                                            color = SadaqahColors.ForestGreen,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        if (state.bytesDone > 0) {
                                            Text(
                                                text = "Processed ${formatBytes(state.bytesDone)}",
                                                fontSize = 12.sp,
                                                color = colors.textSecondary
                                            )
                                        }
                                    }
                                    TextButton(
                                        onClick = {
                                            importer.requestCancel()
                                            activeJob?.cancel()
                                        },
                                        modifier = Modifier.testTag("kg_cancel_import_button")
                                    ) {
                                        Text("Cancel", color = SadaqahColors.SemanticDanger)
                                    }
                                }
                            }
                        }
                    }

                    is KgImportProgress.Completed -> {
                        item {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = SadaqahColors.SageSurface,
                                border = BorderStroke(1.dp, SadaqahColors.SemanticSuccess),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = state.message,
                                        fontSize = 12.5.sp,
                                        color = SadaqahColors.ForestGreenDeep,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = { importer.clearStatus() }) {
                                        Text("Dismiss", color = SadaqahColors.ForestGreen)
                                    }
                                }
                            }
                        }
                    }

                    is KgImportProgress.Failed -> {
                        item {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colors.cardIvory,
                                border = BorderStroke(1.dp, SadaqahColors.SemanticDanger),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = state.reason,
                                        fontSize = 12.5.sp,
                                        color = SadaqahColors.SemanticDanger,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = { importer.clearStatus() }) {
                                        Text("Dismiss", color = SadaqahColors.SemanticDanger)
                                    }
                                }
                            }
                        }
                    }

                    KgImportProgress.Idle -> Unit
                }

                // Optional Extended Hadith-KG Research Database (hadith-app.db)
                if (researchDbManager != null) {
                    item {
                        HadithAppDbResearchSectionCard(downloadManager = researchDbManager)
                    }
                }

                // Registered databases list (primary choices: Fetch Online vs Download Offline)
                items(databases, key = { it.id }) { db ->
                    DatabaseRegistryCard(
                        db = db,
                        isBusy = progress is KgImportProgress.Working,
                        isProbingOnline = isProbingOnline,
                        onlineInfo = onlineInfo,
                        onlineProbeError = onlineProbeError,
                        onBrowseOnlineClick = onBrowseOnlineClick,
                        onInspectOnlineSchemaClick = {
                            scope.launch {
                                isProbingOnline = true
                                onlineProbeError = null
                                runCatching { repository.connectAndInspectOnline() }
                                    .onSuccess { info ->
                                        onlineInfo = info
                                        showOnlineSchemaDialog = true
                                    }
                                    .onFailure { err ->
                                        onlineProbeError = err.localizedMessage
                                            ?: "Failed to reach Hugging Face via HTTPS Range."
                                    }
                                isProbingOnline = false
                            }
                        },
                        onDownloadOfficialClick = { showDownloadConfirm = true },
                        onOpenRepositoryClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(db.repositoryUrl)))
                            }
                        },
                        onInspectSchemaClick = { schemaDialogDb = db },
                        onOpenExplorerClick = onOpenSanadExplorer,
                        onRemoveClick = { deleteCandidate = db }
                    )
                }

                // Technical import/attach tools tucked inside expandable Advanced Database Options
                item {
                    ExpandableResearchSection(
                        title = "Advanced Database Options",
                        subtitle = "Attach local SQLite file or import JSON packages",
                        expanded = showAdvancedOptions,
                        onToggle = { showAdvancedOptions = !showAdvancedOptions },
                        testTag = "kg_advanced_options_section"
                    ) {
                        Text(
                            text = "For advanced users: attach an existing hadith-kg.db file for zero-copy offline querying, or import a structured JSON subset.",
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                            color = colors.textSecondary
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { sqlitePicker.launch(arrayOf("*/*")) },
                                enabled = progress !is KgImportProgress.Working,
                                border = BorderStroke(1.dp, SadaqahColors.ForestGreen),
                                modifier = Modifier.testTag("kg_import_sqlite_button")
                            ) {
                                Text(
                                    "Attach SQLite (.db)",
                                    color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen,
                                    fontSize = 12.5.sp
                                )
                            }
                            OutlinedButton(
                                onClick = { jsonPicker.launch(arrayOf("application/json", "text/plain", "*/*")) },
                                enabled = progress !is KgImportProgress.Working,
                                border = BorderStroke(1.dp, colors.cardBorderGold),
                                modifier = Modifier.testTag("kg_import_json_button")
                            ) {
                                Text("Import JSON", color = colors.textPrimary, fontSize = 12.5.sp)
                            }
                            TextButton(
                                onClick = { showPasteJsonDialog = true },
                                enabled = progress !is KgImportProgress.Working,
                                modifier = Modifier.testTag("kg_paste_json_button")
                            ) {
                                Text(
                                    "Paste JSON",
                                    color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen,
                                    fontSize = 12.5.sp
                                )
                            }
                        }
                    }
                }

                item { Spacer(modifier = Modifier.height(16.dp)) }
            }
        }
    }

    if (showDownloadConfirm) {
        AlertDialog(
            onDismissRequest = { showDownloadConfirm = false },
            title = {
                Text("Download Hadith KG?", fontFamily = LoraFontFamily, fontWeight = FontWeight.SemiBold)
            },
            text = {
                Text(
                    "This downloads the official hadith-kg.db SQLite database (~1.6 GB) from EmadJumaah/hadith-kg on Hugging Face (CC-BY-4.0) into app-private offline storage.\n\nEnsure you have sufficient storage space and an unmetered Wi-Fi connection before proceeding.",
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDownloadConfirm = false
                        activeJob = scope.launch { importer.downloadOfficialHadithKg() }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SadaqahColors.ForestGreen),
                    modifier = Modifier.testTag("kg_confirm_download_button")
                ) {
                    Text("Download Offline", color = SadaqahColors.WarmIvory)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDownloadConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showPasteJsonDialog) {
        AlertDialog(
            onDismissRequest = { showPasteJsonDialog = false },
            title = { Text("Paste Hadith KG JSON", fontFamily = LoraFontFamily, fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Must include slug, nameEnglish, authorAttribution, licenseInfo, and structured rawis/hadiths/sanads/aqwal arrays.",
                        fontSize = 12.sp,
                        color = colors.textSecondary
                    )
                    OutlinedTextField(
                        value = pastedJson,
                        onValueChange = { pastedJson = it },
                        placeholder = { Text("{ \"slug\": \"...\", ... }") },
                        minLines = 6,
                        maxLines = 12,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("kg_paste_json_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val content = pastedJson
                        showPasteJsonDialog = false
                        pastedJson = ""
                        activeJob = scope.launch { importer.importJsonString(content) }
                    },
                    enabled = pastedJson.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = SadaqahColors.ForestGreen)
                ) {
                    Text("Import", color = SadaqahColors.WarmIvory)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPasteJsonDialog = false }) { Text("Cancel") }
            }
        )
    }

    schemaDialogDb?.let { db ->
        val (tables, metaEntries) = remember(db.schemaSummaryJson) {
            repository.parseSchemaSummary(db)
        }
        AlertDialog(
            onDismissRequest = { schemaDialogDb = null },
            title = {
                Text(
                    "Schema Inspector — ${db.nameEnglish}",
                    fontFamily = LoraFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Storage Mode: ${db.storageMode} · Size: ${formatBytes(db.fileSizeBytes)}",
                        fontSize = 12.sp,
                        color = colors.textSecondary
                    )
                    if (metaEntries.isNotEmpty()) {
                        Text("Database Metadata (meta)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        metaEntries.forEach { (k, v) ->
                            Text("• $k: $v", fontSize = 11.5.sp, color = colors.textSecondary)
                        }
                        HorizontalDivider(color = colors.cardBorder)
                    }
                    if (tables.isEmpty()) {
                        Text(
                            text = if (db.storageMode == "ROOM") {
                                "Stored directly in Room tables: kg_hadiths, kg_sanads, kg_sanad_rawis, kg_rawis, kg_scholars, kg_aqwal, kg_rawi_relations."
                            } else {
                                "No SQLite schema snapshot recorded yet. Attach or download hadith-kg.db to inspect its actual tables and columns."
                            },
                            fontSize = 12.5.sp,
                            color = colors.textSecondary
                        )
                    } else {
                        Text("Discovered SQLite Tables (${tables.size})", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        tables.forEach { table ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "${table.tableName} (${table.rowCount} rows)",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.5.sp,
                                    color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
                                )
                                Text(
                                    text = table.columns.joinToString(", "),
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    color = colors.textSecondary
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { schemaDialogDb = null }) { Text("Close") }
            }
        )
    }

    deleteCandidate?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text("Remove Offline Database?", fontFamily = LoraFontFamily, fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    "Remove local offline data for \"${target.nameEnglish}\"? This frees storage space and does not affect your bookmarks or study notes.",
                    fontSize = 13.5.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        deleteCandidate = null
                        scope.launch { importer.removeDatabase(target) }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SadaqahColors.SemanticDanger)
                ) {
                    Text("Remove", color = SadaqahColors.WarmIvory)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) { Text("Cancel") }
            }
        )
    }

    if (showOnlineSchemaDialog) {
        onlineInfo?.let { info ->
            AlertDialog(
                onDismissRequest = { showOnlineSchemaDialog = false },
                title = {
                    Text(
                        "Live Remote Schema — Hadith KG",
                        fontFamily = LoraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp
                    )
                },
                text = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Remote file: ${formatBytes(info.remoteFileSizeBytes)} · Page size: ${info.pageSize} B\n" +
                                "Fetched to inspect: ${formatBytes(info.bytesFetched)} (${info.requestCount} HTTP 206 requests)",
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = colors.textSecondary
                        )
                        if (info.indexedCapabilities.isNotEmpty()) {
                            Text("Indexed Online Capabilities", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            info.indexedCapabilities.forEach { cap ->
                                Text("• $cap", fontSize = 11.5.sp, color = SadaqahColors.SemanticSuccess)
                            }
                            HorizontalDivider(color = colors.cardBorder)
                        }
                        if (info.metaEntries.isNotEmpty()) {
                            Text("Remote Metadata (meta)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            info.metaEntries.forEach { (k, v) ->
                                Text("• $k: $v", fontSize = 11.5.sp, color = colors.textSecondary)
                            }
                            HorizontalDivider(color = colors.cardBorder)
                        }
                        Text(
                            "Discovered Tables (${info.discoveredTables.size})",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                        info.discoveredTables.forEach { table ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = table.tableName,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.5.sp,
                                    color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
                                )
                                Text(
                                    text = table.columns.joinToString(", "),
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    color = colors.textSecondary
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showOnlineSchemaDialog = false
                            onBrowseOnlineClick()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = SadaqahColors.ForestGreen)
                    ) {
                        Text("Browse Online", color = SadaqahColors.WarmIvory)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showOnlineSchemaDialog = false }) { Text("Close") }
                }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DatabaseRegistryCard(
    db: AdvancedDatabaseEntity,
    isBusy: Boolean,
    isProbingOnline: Boolean,
    onlineInfo: OnlineConnectionInfo?,
    onlineProbeError: String?,
    onBrowseOnlineClick: () -> Unit,
    onInspectOnlineSchemaClick: () -> Unit,
    onDownloadOfficialClick: () -> Unit,
    onOpenRepositoryClick: () -> Unit,
    onInspectSchemaClick: () -> Unit,
    onOpenExplorerClick: () -> Unit,
    onRemoveClick: () -> Unit
) {
    val colors = LocalSadaqahColors.current
    val isOfficialKg = db.slug == HadithDatabase.HADITH_KG_SLUG

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.cardIvory,
        border = BorderStroke(1.2.dp, colors.cardBorderGold),
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DatabaseStackIcon(
                    size = 28.dp,
                    tint = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = db.nameEnglish,
                        fontFamily = LoraFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.5.sp,
                        color = colors.textPrimary
                    )
                    if (!db.nameArabic.isNullOrBlank()) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                            Text(
                                text = db.nameArabic,
                                fontFamily = NotoNaskhArabicFontFamily,
                                fontSize = 14.sp,
                                color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
                            )
                        }
                    }
                }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (db.isInstalled) SadaqahColors.SemanticSuccess else colors.canvasBackground,
                    border = if (db.isInstalled) null else BorderStroke(1.dp, colors.cardBorder)
                ) {
                    Text(
                        text = if (db.isInstalled) "Offline Installed" else if (isOfficialKg) "Online Ready" else "Not Installed",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (db.isInstalled) SadaqahColors.WarmIvory else colors.textSecondary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Text(
                text = db.description,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                color = colors.textSecondary
            )

            Text(
                text = "Attribution: ${db.authorAttribution} · License: ${db.licenseInfo}",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = colors.textMuted
            )

            // INDEPENDENT ACCESS METHOD 1: FETCH ONLINE (Official Hadith KG only)
            if (isOfficialKg) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (colors.isDark) colors.collectionPrimary.copy(alpha = 0.25f) else SadaqahColors.SageSurface,
                    border = BorderStroke(1.dp, SadaqahColors.ForestGreen.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "1. Fetch Online | الجلب المباشر عبر الإنترنت",
                            fontFamily = LoraFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
                        )
                        Text(
                            text = "Retrieve individual hadiths, sanads, narrator biographies, and scholarly evaluations directly from Hugging Face without downloading the ~1.6 GB file. " +
                                "Because Hugging Face Datasets Server does not support SQLite (.db) files, online mode reads only required B-tree pages via HTTPS 206 Range requests.",
                            fontSize = 11.5.sp,
                            lineHeight = 16.5.sp,
                            color = colors.textSecondary
                        )
                        if (onlineInfo != null) {
                            Text(
                                text = "Last probe: ${onlineInfo.discoveredTables.size} tables discovered · " +
                                    "${formatBytes(onlineInfo.bytesFetched)} fetched of ${formatBytes(onlineInfo.remoteFileSizeBytes)}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = SadaqahColors.SemanticSuccess
                            )
                        }
                        if (!onlineProbeError.isNullOrBlank()) {
                            Text(
                                text = onlineProbeError,
                                fontSize = 11.5.sp,
                                color = SadaqahColors.SemanticDanger
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onBrowseOnlineClick,
                                colors = ButtonDefaults.buttonColors(containerColor = SadaqahColors.ForestGreen),
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier.testTag("kg_browse_online_button")
                            ) {
                                Text("Fetch Online", color = SadaqahColors.WarmIvory, fontSize = 12.5.sp)
                            }
                            OutlinedButton(
                                onClick = onInspectOnlineSchemaClick,
                                enabled = !isProbingOnline,
                                border = BorderStroke(1.dp, SadaqahColors.ForestGreen),
                                modifier = Modifier.testTag("kg_probe_online_schema_button")
                            ) {
                                Text(
                                    text = if (isProbingOnline) "Probing…" else "Inspect Remote Schema",
                                    color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }

            // INDEPENDENT ACCESS METHOD 2: DOWNLOAD COMPLETE DATABASE (OFFLINE)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = colors.canvasBackground,
                border = BorderStroke(1.dp, colors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (isOfficialKg) {
                            "2. Download Complete Database | تحميل قاعدة البيانات كاملة"
                        } else {
                            "Offline Database"
                        },
                        fontFamily = LoraFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        color = colors.textPrimary
                    )
                    if (db.isInstalled) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            DbCountCell("Hadiths", db.hadithCount)
                            DbCountCell("Sanads", db.sanadCount)
                            DbCountCell("Ruwāt", db.rawiCount)
                            DbCountCell("Aʿlām", db.scholarCount)
                            DbCountCell("Aqwāl", db.aqwalCount)
                        }
                        if (db.fileSizeBytes > 0) {
                            Text(
                                text = "Local size: ${formatBytes(db.fileSizeBytes)} · Mode: ${db.storageMode}",
                                fontSize = 11.5.sp,
                                color = colors.textMuted
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onOpenExplorerClick,
                                colors = ButtonDefaults.buttonColors(containerColor = SadaqahColors.ForestGreen),
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier.testTag("kg_open_explorer_${db.slug}")
                            ) {
                                Text("Explore Offline", color = SadaqahColors.WarmIvory, fontSize = 12.5.sp)
                            }
                            OutlinedButton(
                                onClick = onInspectSchemaClick,
                                border = BorderStroke(1.dp, colors.cardBorderGold),
                                modifier = Modifier.testTag("kg_inspect_schema_${db.slug}")
                            ) {
                                Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.padding(end = 4.dp))
                                Text("Schema", fontSize = 12.5.sp, color = colors.textPrimary)
                            }
                            IconButton(
                                onClick = onRemoveClick,
                                modifier = Modifier.testTag("kg_remove_db_${db.slug}")
                            ) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "Remove offline database",
                                    tint = SadaqahColors.SemanticDanger
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "Download hadith-kg.db (~1.6 GB) once for full offline access, instant full-text search across all 715,790 hadiths, and complete Jarḥ wa Taʿdīl graph traversal.",
                            fontSize = 11.5.sp,
                            lineHeight = 16.5.sp,
                            color = colors.textSecondary
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isOfficialKg) {
                                OutlinedButton(
                                    onClick = onDownloadOfficialClick,
                                    enabled = !isBusy,
                                    border = BorderStroke(1.2.dp, colors.cardBorderGold),
                                    shape = RoundedCornerShape(20.dp),
                                    modifier = Modifier.testTag("kg_download_official_button")
                                ) {
                                    Text("Download Complete Database", color = colors.textPrimary, fontSize = 12.5.sp)
                                }
                            }
                            TextButton(
                                onClick = onOpenRepositoryClick,
                                modifier = Modifier.testTag("kg_open_repo_${db.slug}")
                            ) {
                                Text(
                                    "Hugging Face Repo",
                                    color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DbCountCell(label: String, value: Int) {
    val colors = LocalSadaqahColors.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value.toString(),
            fontFamily = LoraFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 14.5.sp,
            color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
        )
        Text(
            text = label,
            fontSize = 10.5.sp,
            color = colors.textSecondary
        )
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
        mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
        else -> "$bytes B"
    }
}
