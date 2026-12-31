package com.sadaqahapps.hadithlibrary.ui.screens.advanced

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sadaqahapps.hadithlibrary.data.local.model.KgHadithWithSanads
import com.sadaqahapps.hadithlibrary.data.local.model.NarratorFullProfile
import com.sadaqahapps.hadithlibrary.data.local.model.SanadChainDetail
import com.sadaqahapps.hadithlibrary.ui.theme.LocalSadaqahColors
import com.sadaqahapps.hadithlibrary.ui.theme.LoraFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.SadaqahColors

enum class RecordReportTargetType(val storageKey: String, val label: String) {
    HADITH("HADITH", "Hadith Record"),
    NARRATOR("NARRATOR", "Narrator Record"),
    SANAD("SANAD", "Sanad Chain")
}

enum class RecordReportCategory(val label: String) {
    INCORRECT_REFERENCE("Incorrect reference"),
    TEXT_ISSUE("Text issue"),
    NARRATOR_IDENTIFICATION("Narrator identification"),
    SANAD_RELATIONSHIP("Sanad relationship"),
    OTHER("Other")
}

data class ActiveReportTarget(
    val targetType: RecordReportTargetType,
    val databaseId: Long,
    val targetExternalId: String,
    val recordTitle: String
)

object RecordExportFormatter {

    fun formatHadithText(detail: KgHadithWithSanads): String = buildString {
        val ref = detail.referenceInfo
        val primary = ref?.primaryReferenceLabel
            ?: listOfNotNull(detail.collectionEnglish ?: detail.collectionArabic, detail.hadithNumber).joinToString(" ")
                .ifBlank { "Hadith #${detail.hadithExternalId}" }

        appendLine(primary)
        appendLine("Hadith-KG ID: #${detail.hadithExternalId}")
        appendLine()
        appendLine(detail.matnArabic)
        if (!detail.matnEnglish.isNullOrBlank()) {
            appendLine()
            appendLine(detail.matnEnglish)
        }
        appendLine()
        appendLine("Hadith References | مراجع الحديث")
        appendLine("Reference: $primary")
        if (!ref?.verifiedSunnahUrl.isNullOrBlank()) {
            appendLine("Verified URL: ${ref?.verifiedSunnahUrl}")
        }
        if (!ref?.inBookReference.isNullOrBlank()) {
            appendLine("In-book reference: ${ref?.inBookReference}")
        }
        if (!ref?.uscMsaReference.isNullOrBlank()) {
            appendLine("USC-MSA web reference: ${ref?.uscMsaReference}")
        }
        appendLine("Original database reference: Hadith-KG #${detail.hadithExternalId}")
        val extraParts = listOfNotNull(
            ref?.originalBookId?.takeIf { it.isNotBlank() }?.let { "Book ID: $it" },
            ref?.originalPageNumber?.takeIf { it.isNotBlank() }?.let { "Page: $it" },
            ref?.originalEditionNote?.takeIf { it.isNotBlank() }?.let { "Edition: $it" },
            detail.sourceReference?.takeIf { it.isNotBlank() }?.let { "Source Ref: $it" }
        )
        if (extraParts.isNotEmpty()) {
            appendLine(extraParts.joinToString(" | "))
        }
        if (!ref?.additionalCollectionReferences.isNullOrEmpty()) {
            appendLine("Additional collection references:")
            ref?.additionalCollectionReferences?.forEach { addRef ->
                val colName = addRef.collectionEnglish ?: addRef.collectionArabic ?: "Collection"
                append(" - $colName")
                if (!addRef.hadithNumber.isNullOrBlank()) append(" ${addRef.hadithNumber}")
                if (!addRef.hadithExternalId.isNullOrBlank()) append(" (ID #${addRef.hadithExternalId})")
                if (!addRef.inBookReference.isNullOrBlank()) append(" | In-book: ${addRef.inBookReference}")
                if (!addRef.uscMsaReference.isNullOrBlank()) append(" | USC-MSA: ${addRef.uscMsaReference}")
                if (!addRef.verifiedSunnahUrl.isNullOrBlank()) append(" | ${addRef.verifiedSunnahUrl}")
                appendLine()
            }
        }
        if (!detail.hadithGrading.isNullOrBlank()) {
            appendLine("Hadith Grading: ${detail.hadithGrading}")
        }
    }.trimEnd()

    fun formatNarratorText(profile: NarratorFullProfile): String = buildString {
        appendLine(profile.fullNameArabic)
        if (!profile.nameEnglish.isNullOrBlank()) appendLine(profile.nameEnglish)
        appendLine("Narrator Rawi ID: #${profile.externalId}")
        if (!profile.kunyah.isNullOrBlank()) appendLine("Kunyah: ${profile.kunyah}")
        if (!profile.lineage.isNullOrBlank()) appendLine("Lineage: ${profile.lineage}")
        if (!profile.generationTabaqa.isNullOrBlank()) appendLine("Generation (Tabaqah): ${profile.generationTabaqa}")
        if (!profile.birthDate.isNullOrBlank()) appendLine("Birth: ${profile.birthDate}")
        if (!profile.deathDate.isNullOrBlank()) appendLine("Death: ${profile.deathDate}")
        if (!profile.recordedGrade.isNullOrBlank()) appendLine("Recorded Grade: ${profile.recordedGrade}")
        if (!profile.tadlisFlag.isNullOrBlank()) appendLine("Tadlis Note: ${profile.tadlisFlag}")
        if (!profile.locationPlaces.isNullOrBlank()) appendLine("Places: ${profile.locationPlaces}")
        if (!profile.biographyArabic.isNullOrBlank()) {
            appendLine()
            appendLine("Biography (Arabic):")
            appendLine(profile.biographyArabic)
        }
        if (profile.aqwal.isNotEmpty()) {
            appendLine()
            appendLine("Recorded Critic Statements (${profile.aqwal.size}):")
            profile.aqwal.forEach { qawl ->
                append(" - ")
                if (qawl.scholarNameArabic.isNotBlank()) append("${qawl.scholarNameArabic}: ")
                appendLine(qawl.statementArabic)
            }
        }
        profile.sourceBackedResearch?.let { res ->
            if (res.sourcesOverview.clearedSources.isNotEmpty()) {
                appendLine()
                appendLine("Classical Sources:")
                res.sourcesOverview.clearedSources.forEach { cit ->
                    appendLine(" - ${cit.workTitleArabic}: ${cit.edition ?: "Edition"} (${cit.redistributionStatus})")
                }
            }
        }
    }.trimEnd()

    fun formatSanadText(detail: KgHadithWithSanads, chain: SanadChainDetail): String = buildString {
        val header = listOfNotNull(
            detail.collectionEnglish ?: detail.collectionArabic,
            detail.hadithNumber?.let { "Hadith #$it" }
        ).joinToString(" ").ifBlank { "Hadith #${detail.hadithExternalId}" }

        appendLine("Sanad Chain #${chain.sanadExternalId}")
        appendLine("Linked Hadith: $header (Hadith-KG ID #${detail.hadithExternalId})")
        if (!chain.label.isNullOrBlank()) appendLine("Chain Label: ${chain.label}")
        if (!chain.chainGradeLabel.isNullOrBlank()) appendLine("Chain Note/Grading: ${chain.chainGradeLabel}")
        appendLine()
        appendLine("Ordered Transmission Chain (${chain.narrators.size} positions):")
        chain.narrators.forEach { link ->
            val rawiPart = link.rawiExternalId?.takeIf { it.isNotBlank() }?.let { " [rawi_id #$it]" } ?: ""
            val phrasePart = link.transmissionPhraseArabic?.takeIf { it.isNotBlank() }?.let { " — $it" } ?: ""
            appendLine("${link.position}. ${link.nameArabic}$rawiPart$phrasePart")
        }
    }.trimEnd()
}

fun shareRecordText(context: Context, subject: String, body: String) {
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, body)
    }
    val chooser = Intent.createChooser(sendIntent, "Share via").apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(chooser) }
}

@Composable
fun RecordActionsBar(
    testTagPrefix: String,
    onReportClick: () -> Unit,
    onShareClick: () -> Unit,
    onCopyClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalSadaqahColors.current
    val accent = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
    Row(
        modifier = modifier
            .fillMaxWidth()
            .testTag("${testTagPrefix}_actions_bar"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OutlinedButton(
            onClick = onReportClick,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, colors.cardBorder),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            modifier = Modifier
                .weight(1f)
                .minimumInteractiveComponentSize()
                .testTag("${testTagPrefix}_report_button")
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = "Report issue",
                tint = SadaqahColors.SemanticWarning,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text("Report", fontSize = 12.sp, color = colors.textPrimary)
        }

        OutlinedButton(
            onClick = onShareClick,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, colors.cardBorder),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            modifier = Modifier
                .weight(1f)
                .minimumInteractiveComponentSize()
                .testTag("${testTagPrefix}_share_button")
        ) {
            Icon(
                imageVector = Icons.Default.Share,
                contentDescription = "Share record",
                tint = accent,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text("Share", fontSize = 12.sp, color = colors.textPrimary)
        }

        OutlinedButton(
            onClick = onCopyClick,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, colors.cardBorder),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            modifier = Modifier
                .weight(1f)
                .minimumInteractiveComponentSize()
                .testTag("${testTagPrefix}_copy_button")
        ) {
            CopyPagesGlyph(tint = accent, modifier = Modifier.size(15.dp))
            Spacer(modifier = Modifier.width(5.dp))
            Text("Copy", fontSize = 12.sp, color = colors.textPrimary)
        }
    }
}

@Composable
private fun CopyPagesGlyph(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val stroke = Stroke(width = size.minDimension * 0.13f)
        val w = size.width * 0.62f
        val h = size.height * 0.68f
        // Back sheet
        drawRoundRect(
            color = tint,
            topLeft = Offset(size.width * 0.08f, size.height * 0.08f),
            size = Size(w, h),
            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
            style = stroke
        )
        // Front sheet
        drawRoundRect(
            color = tint,
            topLeft = Offset(size.width * 0.30f, size.height * 0.24f),
            size = Size(w, h),
            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
            style = stroke
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReportIssueDialog(
    target: ActiveReportTarget,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (category: RecordReportCategory, notes: String) -> Unit
) {
    val colors = LocalSadaqahColors.current
    var selectedCategory by remember(target) {
        mutableStateOf(
            when (target.targetType) {
                RecordReportTargetType.HADITH -> RecordReportCategory.INCORRECT_REFERENCE
                RecordReportTargetType.NARRATOR -> RecordReportCategory.NARRATOR_IDENTIFICATION
                RecordReportTargetType.SANAD -> RecordReportCategory.SANAD_RELATIONSHIP
            }
        )
    }
    var notes by remember(target) { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        containerColor = colors.cardIvory,
        title = {
            Text(
                text = "Report Record Issue | الإبلاغ عن خطأ",
                fontFamily = LoraFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = colors.textPrimary
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.testTag("report_issue_dialog")
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (colors.isDark) colors.canvasBackground else SadaqahColors.ParchmentWarm,
                    border = BorderStroke(0.8.dp, colors.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "${target.targetType.label} · ID #${target.targetExternalId}",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
                        )
                        Text(
                            text = target.recordTitle,
                            fontSize = 12.5.sp,
                            color = colors.textSecondary
                        )
                    }
                }

                Text(
                    text = "Issue Category",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    RecordReportCategory.entries.forEach { category ->
                        FilterChip(
                            selected = selectedCategory == category,
                            onClick = { selectedCategory = category },
                            label = { Text(category.label, fontSize = 11.5.sp) },
                            modifier = Modifier.testTag("report_category_${category.name.lowercase()}")
                        )
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Details or suggested correction (optional)") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("report_notes_input")
                )

                Text(
                    text = "Reports are saved locally in the feedback log without altering verified Hadith-KG or Rijal records.",
                    fontSize = 11.sp,
                    color = colors.textMuted
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(selectedCategory, notes.trim()) },
                enabled = !isSubmitting,
                colors = ButtonDefaults.buttonColors(containerColor = SadaqahColors.ForestGreen),
                modifier = Modifier.testTag("report_submit_button")
            ) {
                Text(
                    text = if (isSubmitting) "Saving…" else "Submit Report",
                    color = SadaqahColors.WarmIvory
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
                modifier = Modifier.testTag("report_cancel_button")
            ) {
                Text("Cancel", color = colors.textSecondary)
            }
        }
    )
}
