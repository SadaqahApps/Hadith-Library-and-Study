package com.sadaqahapps.hadithlibrary.ui.screens.advanced

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.sadaqahapps.hadithlibrary.data.kg.HadithAppDbDownloadManager
import com.sadaqahapps.hadithlibrary.data.kg.HadithAppDbDownloadState
import com.sadaqahapps.hadithlibrary.ui.components.DatabaseStackIcon
import com.sadaqahapps.hadithlibrary.ui.theme.LocalSadaqahColors
import com.sadaqahapps.hadithlibrary.ui.theme.LoraFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.NotoNaskhArabicFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.SadaqahColors

/**
 * Dedicated UI section for downloading, pausing, resuming, verifying, and managing
 * the optional extended `hadith-app.db` research database inside Advanced Studies.
 *
 * Adheres strictly to database separation rules:
 * - Does not replace or mutate the current Hadith Library database.
 * - Does not automatically import into Room.
 * - Reports status indicating the database is available for future integration once verified.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HadithAppDbResearchSectionCard(
    downloadManager: HadithAppDbDownloadManager,
    modifier: Modifier = Modifier
) {
    val colors = LocalSadaqahColors.current
    val context = LocalContext.current
    val state by downloadManager.downloadState.collectAsState()

    var showDownloadDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showCancelDialog by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.cardIvory,
        border = BorderStroke(1.2.dp, colors.cardBorderGold),
        shadowElevation = 2.5.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("hadith_app_db_research_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header with Icon, Bilingual Title, and Status Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (colors.isDark) colors.collectionPrimary.copy(alpha = 0.35f) else SadaqahColors.SageSurface,
                    border = BorderStroke(1.dp, colors.cardBorderGold),
                    modifier = Modifier.size(46.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        DatabaseStackIcon(
                            size = 26.dp,
                            tint = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen,
                            accent = SadaqahColors.AntiqueGold
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Hadith-KG Research Database",
                        fontFamily = LoraFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.5.sp,
                        color = colors.textPrimary
                    )
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        Text(
                            text = "قاعدة بيانات الحديث التوسعية",
                            fontFamily = NotoNaskhArabicFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                            color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
                        )
                    }
                }

                // Dynamic Status Badge
                val (badgeText, badgeBg, badgeTextColor) = when (state) {
                    is HadithAppDbDownloadState.Completed ->
                        Triple("Available for Future Research", SadaqahColors.SemanticSuccess, SadaqahColors.WarmIvory)
                    is HadithAppDbDownloadState.Downloading ->
                        Triple("Downloading ${(state as HadithAppDbDownloadState.Downloading).progressPercentage}%", SadaqahColors.ForestGreen, SadaqahColors.WarmIvory)
                    is HadithAppDbDownloadState.Paused ->
                        Triple("Paused ${(state as HadithAppDbDownloadState.Paused).progressPercentage}%", SadaqahColors.MutedGold, SadaqahColors.DarkWood)
                    is HadithAppDbDownloadState.Verifying ->
                        Triple("Verifying…", SadaqahColors.ForestGreen, SadaqahColors.WarmIvory)
                    is HadithAppDbDownloadState.Failed ->
                        Triple("Interrupted", SadaqahColors.SemanticDanger, SadaqahColors.WarmIvory)
                    is HadithAppDbDownloadState.NotDownloaded ->
                        Triple("Optional · ~2.9 GB", colors.canvasBackground, colors.textSecondary)
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = badgeBg,
                    border = if (state is HadithAppDbDownloadState.NotDownloaded) BorderStroke(1.dp, colors.cardBorder) else null
                ) {
                    Text(
                        text = badgeText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = badgeTextColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            // Official Description (exact text requested by user)
            Text(
                text = "Download the extended Hadith-KG research database for additional hadith collections, narrator information, scholarly assessments, and advanced research.",
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = colors.textSecondary
            )

            // Database Separation Notice
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (colors.isDark) colors.collectionPrimary.copy(alpha = 0.20f) else SadaqahColors.ParchmentWarm.copy(alpha = 0.6f),
                border = BorderStroke(0.8.dp, colors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Database Separation Notice",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.5.sp,
                        color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
                    )
                    Text(
                        text = "This optional supplementary research database is stored separately (hadith-app.db) and does not replace, overwrite, or modify the active Hadith Library database.",
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = colors.textSecondary
                    )
                }
            }

            // Storage Warning and Size Information
            val availableStorage = downloadManager.getAvailableStorageBytes()
            val formattedAvailable = downloadManager.formatBytes(availableStorage)
            val isLowStorage = availableStorage in 1L..(HadithAppDbDownloadManager.ESTIMATED_SIZE_BYTES + 300_000_000L)

            if (isLowStorage && state !is HadithAppDbDownloadState.Completed) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = SadaqahColors.SemanticDanger.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, SadaqahColors.SemanticDanger.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = "Storage warning",
                            tint = SadaqahColors.SemanticDanger,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Storage Warning: Download requires ~2.9 GB free space. Your device currently has approximately $formattedAvailable available.",
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = SadaqahColors.SemanticDanger
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Estimated Download Size: ~2.9 GB",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.textMuted
                    )
                    if (availableStorage > 0L) {
                        Text(
                            text = "Storage available: $formattedAvailable",
                            fontSize = 11.5.sp,
                            color = colors.textMuted
                        )
                    }
                }
            }

            // Source Attribution with Link
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Source: Hadith-KG (Emad Jumaah · CC BY 4.0)",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.textMuted
                )
                TextButton(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(HadithAppDbDownloadManager.DATASET_REPO_URL))
                            )
                        }
                    },
                    modifier = Modifier.testTag("hadith_app_db_source_link")
                ) {
                    Text(
                        text = "View Repository",
                        fontSize = 11.5.sp,
                        color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
                    )
                }
            }

            // State-Specific Action & Progress Area
            when (val current = state) {
                is HadithAppDbDownloadState.Downloading -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LinearProgressIndicator(
                            progress = { current.progressFraction },
                            color = SadaqahColors.ForestGreen,
                            trackColor = colors.canvasBackground,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${current.progressPercentage}% · ${downloadManager.formatBytes(current.downloadedBytes)} / ${downloadManager.formatBytes(current.totalBytes)}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary
                            )
                            if (current.transferRateBps > 0L) {
                                Text(
                                    text = "${downloadManager.formatBytes(current.transferRateBps)}/s",
                                    fontSize = 12.sp,
                                    color = colors.textSecondary
                                )
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { downloadManager.pauseDownload() },
                                border = BorderStroke(1.dp, SadaqahColors.ForestGreen),
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier.testTag("hadith_app_db_pause_button")
                            ) {
                                Text("Pause", color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen, fontSize = 12.5.sp)
                            }
                            TextButton(
                                onClick = { showCancelDialog = true },
                                modifier = Modifier.testTag("hadith_app_db_cancel_button")
                            ) {
                                Text("Cancel Download", color = SadaqahColors.SemanticDanger, fontSize = 12.5.sp)
                            }
                        }
                    }
                }

                is HadithAppDbDownloadState.Paused -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LinearProgressIndicator(
                            progress = { current.progressFraction },
                            color = SadaqahColors.MutedGold,
                            trackColor = colors.canvasBackground,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "Download paused at ${current.progressPercentage}% (${downloadManager.formatBytes(current.downloadedBytes)} / ${downloadManager.formatBytes(current.totalBytes)}). Resumable via HTTP Range.",
                            fontSize = 12.sp,
                            color = colors.textSecondary
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { downloadManager.startOrResumeDownload() },
                                colors = ButtonDefaults.buttonColors(containerColor = SadaqahColors.ForestGreen),
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier.testTag("hadith_app_db_resume_button")
                            ) {
                                Text("Resume Download", color = SadaqahColors.WarmIvory, fontSize = 12.5.sp)
                            }
                            TextButton(
                                onClick = { showCancelDialog = true },
                                modifier = Modifier.testTag("hadith_app_db_cancel_button")
                            ) {
                                Text("Cancel & Discard", color = SadaqahColors.SemanticDanger, fontSize = 12.5.sp)
                            }
                        }
                    }
                }

                is HadithAppDbDownloadState.Verifying -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LinearProgressIndicator(
                            color = SadaqahColors.ForestGreen,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "Verifying file completeness and inspecting format integrity (${downloadManager.formatBytes(current.downloadedBytes)})…",
                            fontSize = 12.sp,
                            color = colors.textSecondary
                        )
                    }
                }

                is HadithAppDbDownloadState.Completed -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = SadaqahColors.SageSurface,
                            border = BorderStroke(1.dp, SadaqahColors.SemanticSuccess),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "✓ Download complete. Database verified (${downloadManager.formatBytes(current.fileSizeBytes)}).",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = SadaqahColors.ForestGreenDeep
                                )
                                Text(
                                    text = "Status: Database is available for future integration with Advanced Studies.\nFormat inspection: ${current.formatDescription}",
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    color = SadaqahColors.ForestGreenDeep
                                )
                                Text(
                                    text = "App-managed location: ${current.filePath}",
                                    fontSize = 11.sp,
                                    color = SadaqahColors.ForestGreenDeep.copy(alpha = 0.8f)
                                )
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { showDeleteDialog = true },
                                border = BorderStroke(1.dp, SadaqahColors.SemanticDanger.copy(alpha = 0.6f)),
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier.testTag("hadith_app_db_delete_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = null,
                                    tint = SadaqahColors.SemanticDanger,
                                    modifier = Modifier.size(16.dp).padding(end = 4.dp)
                                )
                                Text("Delete Database", color = SadaqahColors.SemanticDanger, fontSize = 12.5.sp)
                            }
                        }
                    }
                }

                is HadithAppDbDownloadState.Failed -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = SadaqahColors.SemanticDanger.copy(alpha = 0.1f),
                            border = BorderStroke(1.dp, SadaqahColors.SemanticDanger),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Download failed: ${current.errorMessage}",
                                fontSize = 12.sp,
                                color = SadaqahColors.SemanticDanger,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { downloadManager.startOrResumeDownload() },
                                colors = ButtonDefaults.buttonColors(containerColor = SadaqahColors.ForestGreen),
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier.testTag("hadith_app_db_retry_button")
                            ) {
                                Text(
                                    text = if (current.canResume) "Resume Download" else "Retry Download",
                                    color = SadaqahColors.WarmIvory,
                                    fontSize = 12.5.sp
                                )
                            }
                            TextButton(
                                onClick = { downloadManager.cancelDownload(deletePartial = true) },
                                modifier = Modifier.testTag("hadith_app_db_clear_error_button")
                            ) {
                                Text("Discard & Reset", color = colors.textSecondary, fontSize = 12.5.sp)
                            }
                        }
                    }
                }

                is HadithAppDbDownloadState.NotDownloaded -> {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { showDownloadDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = SadaqahColors.ForestGreen),
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.testTag("hadith_app_db_download_button")
                        ) {
                            Text("Download Research Database (~2.9 GB)", color = SadaqahColors.WarmIvory, fontSize = 12.5.sp)
                        }
                    }
                }
            }
        }
    }

    // Confirmation Dialog before starting large download
    if (showDownloadDialog) {
        AlertDialog(
            onDismissRequest = { showDownloadDialog = false },
            title = {
                Text(
                    text = "Download Hadith-KG Research Database?",
                    fontFamily = LoraFontFamily,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "This will download the official hadith-app.db database (approx. 2.9 GB) from Hugging Face into app-managed storage.",
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp
                    )
                    Text(
                        text = "• Approximate size: ~2.9 GB\n" +
                            "• Source: Hugging Face (emadjumaah/hadith-kg · CC BY 4.0)\n" +
                            "• Recommended connection: Unmetered Wi-Fi\n" +
                            "• Database separation: Saved independently; does not alter your existing library.",
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = colors.textSecondary
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDownloadDialog = false
                        downloadManager.startOrResumeDownload()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SadaqahColors.ForestGreen),
                    modifier = Modifier.testTag("hadith_app_db_confirm_download")
                ) {
                    Text("Start Download", color = SadaqahColors.WarmIvory)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDownloadDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Confirmation Dialog before deleting
    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = {
                Text(
                    text = "Delete Research Database?",
                    fontFamily = LoraFontFamily,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Text(
                    text = "Delete the downloaded hadith-app.db file from your device? This will free ~2.9 GB of storage space. Your active Hadith Library, bookmarks, and study notes will remain completely untouched.",
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteDialog = false
                        downloadManager.deleteDownloadedDatabase()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SadaqahColors.SemanticDanger),
                    modifier = Modifier.testTag("hadith_app_db_confirm_delete")
                ) {
                    Text("Delete Database", color = SadaqahColors.WarmIvory)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("Keep Database") }
            }
        )
    }

    // Cancel confirmation dialog
    if (showCancelDialog) {
        AlertDialog(
            onDismissRequest = { showCancelDialog = false },
            title = {
                Text(
                    text = "Cancel Download?",
                    fontFamily = LoraFontFamily,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Text(
                    text = "Do you want to discard the partial download or keep it to resume later?",
                    fontSize = 13.5.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCancelDialog = false
                        downloadManager.cancelDownload(deletePartial = true)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SadaqahColors.SemanticDanger)
                ) {
                    Text("Discard & Stop", color = SadaqahColors.WarmIvory)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showCancelDialog = false
                        downloadManager.pauseDownload()
                    }
                ) {
                    Text("Pause for Later")
                }
            }
        )
    }
}
