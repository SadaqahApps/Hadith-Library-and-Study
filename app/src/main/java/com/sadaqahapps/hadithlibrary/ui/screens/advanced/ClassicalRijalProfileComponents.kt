package com.sadaqahapps.hadithlibrary.ui.screens.advanced

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.sadaqahapps.hadithlibrary.data.local.model.ClassicalPassageSearchResult
import com.sadaqahapps.hadithlibrary.data.local.model.ClassicalReviewTier
import com.sadaqahapps.hadithlibrary.data.local.model.ClassicalSourcesOverview
import com.sadaqahapps.hadithlibrary.data.local.model.ClassicalUserFacingText
import com.sadaqahapps.hadithlibrary.data.local.model.EvidenceClassification
import com.sadaqahapps.hadithlibrary.data.local.model.SourceBackedBiographyItem
import com.sadaqahapps.hadithlibrary.data.local.model.SourceBackedEvaluationItem
import com.sadaqahapps.hadithlibrary.data.local.model.SourceBackedRelationshipItem
import com.sadaqahapps.hadithlibrary.data.local.model.UrwaContinuationAddendumDto
import com.sadaqahapps.hadithlibrary.ui.theme.LocalSadaqahColors
import com.sadaqahapps.hadithlibrary.ui.theme.LoraFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.NotoNaskhArabicFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.SadaqahColors

@Composable
fun EvidenceClassificationBadge(
    classification: EvidenceClassification,
    modifier: Modifier = Modifier
) {
    val colors = LocalSadaqahColors.current
    val (bg, fg, border) = when (classification) {
        EvidenceClassification.SOURCE_ATTESTED -> Triple(
            if (colors.isDark) SadaqahColors.ForestGreen.copy(alpha = 0.28f) else SadaqahColors.SageSurface,
            if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen,
            SadaqahColors.ForestGreen.copy(alpha = 0.45f)
        )
        EvidenceClassification.CROSS_SOURCE_CORROBORATED -> Triple(
            SadaqahColors.MutedGold.copy(alpha = 0.16f),
            if (colors.isDark) SadaqahColors.MutedGold else SadaqahColors.AntiqueGold,
            SadaqahColors.MutedGold.copy(alpha = 0.55f)
        )
        EvidenceClassification.UNRESOLVED -> Triple(
            SadaqahColors.SemanticWarning.copy(alpha = 0.14f),
            SadaqahColors.SemanticWarning,
            SadaqahColors.SemanticWarning.copy(alpha = 0.55f)
        )
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = bg,
        border = BorderStroke(0.8.dp, border),
        modifier = modifier
    ) {
        Text(
            text = "${classification.displayLabel} · ${classification.arabicLabel}",
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun RecordIssueBadge(
    label: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = SadaqahColors.SemanticWarning.copy(alpha = 0.14f),
        border = BorderStroke(0.7.dp, SadaqahColors.SemanticWarning.copy(alpha = 0.5f)),
        modifier = modifier
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = SadaqahColors.SemanticWarning,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun SourceMetaBadge(
    label: String,
    modifier: Modifier = Modifier
) {
    val colors = LocalSadaqahColors.current
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = colors.canvasBackground,
        border = BorderStroke(0.7.dp, colors.cardBorder),
        modifier = modifier
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = colors.textSecondary,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

internal fun hasTranscriptionIssue(status: String?): Boolean {
    val upper = status?.uppercase().orEmpty()
    return upper == "REJECTED" || upper == "CORRECTION_NEEDED" || upper == "FAILED"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClassicalPassageDetailDialog(
    passage: ClassicalPassageSearchResult,
    targetDbId: Long?,
    onOpenNarratorProfile: ((databaseId: Long, rawiId: String, heading: String) -> Unit)?,
    onDismiss: () -> Unit
) {
    val colors = LocalSadaqahColors.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colors.cardIvory,
            border = BorderStroke(1.2.dp, colors.cardBorderGold),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .widthIn(max = 600.dp)
                .heightIn(max = 640.dp)
                .testTag("classical_passage_detail_dialog")
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Text(
                        text = passage.entryHeadingArabic,
                        fontFamily = NotoNaskhArabicFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 19.sp,
                        lineHeight = 28.sp,
                        color = colors.arabicText,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    EvidenceClassificationBadge(passage.evidenceClassification)
                    if (passage.reviewTier == ClassicalReviewTier.TIER_3A_AMBIGUOUS) {
                        RecordIssueBadge("Identity Unresolved")
                    } else if (passage.rawiId == null || passage.reviewTier == ClassicalReviewTier.TIER_3B_UNMATCHED) {
                        RecordIssueBadge("No Hadith-KG ID")
                    }
                    if (passage.urwaAddendum != null && !passage.urwaAddendum.biographyComplete) {
                        RecordIssueBadge("Incomplete Passage")
                    }
                    if (hasTranscriptionIssue(passage.transcriptionApprovalStatus)) {
                        RecordIssueBadge("Transcription Issue")
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colors.canvasBackground,
                    border = BorderStroke(0.8.dp, colors.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "${passage.sourceTitleArabic} (${passage.authorArabic})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "Vol. ${passage.volume ?: "—"} · Printed p. ${passage.printedPage ?: "—"} · Scan ${passage.digitalPageOrLeaf ?: "—"}",
                            fontSize = 11.5.sp,
                            color = colors.textSecondary
                        )
                        if (!passage.edition.isNullOrBlank()) {
                            Text(
                                text = "Edition: ${passage.edition}",
                                fontSize = 11.sp,
                                color = colors.textMuted
                            )
                        }
                        Text(
                            text = "License: CC Public Domain Mark 1.0 (Wellcome Collection) — Open-access edition.",
                            fontSize = 10.5.sp,
                            lineHeight = 14.5.sp,
                            color = colors.textMuted
                        )
                        if (!passage.wellcomeIiifUrl.isNullOrBlank()) {
                            SelectionContainer {
                                Text(
                                    text = "IIIF Scan: ${passage.wellcomeIiifUrl}",
                                    fontSize = 10.sp,
                                    color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
                                )
                            }
                        }
                        if (!passage.sha256Utf8.isNullOrBlank()) {
                            Text(
                                text = "UTF-8 SHA-256: ${passage.sha256Utf8.take(24)}…",
                                fontSize = 10.sp,
                                color = colors.textMuted
                            )
                        }
                    }
                }

                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = colors.canvasBackground,
                        border = BorderStroke(0.7.dp, colors.cardBorderGold.copy(alpha = 0.7f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = passage.transcribedTextArabic,
                            fontFamily = NotoNaskhArabicFontFamily,
                            fontSize = 15.5.sp,
                            lineHeight = 27.sp,
                            color = colors.arabicText,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                if (!passage.independentIdentifyingEvidence.isNullOrBlank()) {
                    Text(
                        text = "Identifying Evidence: ${passage.independentIdentifyingEvidence}",
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = colors.textSecondary
                    )
                }

                val formattedConflict = ClassicalUserFacingText.formatIssueNote(passage.conflictingEvidence)
                if (formattedConflict.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = SadaqahColors.SemanticWarning.copy(alpha = 0.12f),
                        border = BorderStroke(0.8.dp, SadaqahColors.SemanticWarning.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Source / Chronology Note: $formattedConflict",
                            fontSize = 11.5.sp,
                            lineHeight = 16.5.sp,
                            color = colors.textPrimary,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                if (passage.urwaAddendum != null) {
                    UrwaContinuationAddendumCard(addendum = passage.urwaAddendum)
                }

                when {
                    passage.rawiId == null || passage.reviewTier == ClassicalReviewTier.TIER_3B_UNMATCHED -> {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = SadaqahColors.SemanticWarning.copy(alpha = 0.10f),
                            border = BorderStroke(0.7.dp, SadaqahColors.SemanticWarning.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "No Hadith-KG ID: This narrator appears in the classical source but has no matching record in Hadith KG.",
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                color = colors.textSecondary,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    passage.reviewTier == ClassicalReviewTier.TIER_3A_AMBIGUOUS -> {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = SadaqahColors.SemanticWarning.copy(alpha = 0.10f),
                            border = BorderStroke(0.7.dp, SadaqahColors.SemanticWarning.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Identity Unresolved (#${passage.rawiId}): Multiple historical figures share this name or have conflicting dates, so this passage is shown for reference rather than linked as a confirmed biography.",
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                color = colors.textSecondary,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (passage.rawiId != null && targetDbId != null && onOpenNarratorProfile != null) {
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onOpenNarratorProfile(
                                    targetDbId,
                                    passage.rawiId.toString(),
                                    passage.entryHeadingArabic
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("passage_dialog_open_profile_button")
                        ) {
                            Text(
                                text = "Open Profile #${passage.rawiId}",
                                fontSize = 12.sp
                            )
                        }
                    }
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = SadaqahColors.ForestGreen),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("passage_dialog_close_button")
                    ) {
                        Text("Close", color = SadaqahColors.WarmIvory)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SourceBackedBiographyCard(item: SourceBackedBiographyItem) {
    val colors = LocalSadaqahColors.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.canvasBackground,
        border = BorderStroke(
            width = 1.dp,
            color = if (item.evidenceClassification == EvidenceClassification.UNRESOLVED) {
                SadaqahColors.SemanticWarning.copy(alpha = 0.6f)
            } else {
                colors.cardBorderGold.copy(alpha = 0.7f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("source_backed_bio_card_${item.passageId}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                EvidenceClassificationBadge(item.evidenceClassification)
                if (item.biographyId == null) {
                    RecordIssueBadge("Identity Unresolved")
                }
                if (hasTranscriptionIssue(item.transcriptionApprovalStatus)) {
                    RecordIssueBadge("Transcription Issue")
                }
            }

            if (item.biographyId == null) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = SadaqahColors.SemanticWarning.copy(alpha = 0.14f),
                    border = BorderStroke(0.7.dp, SadaqahColors.SemanticWarning.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Identity Unresolved: This classical entry shares a name with multiple narrators or has conflicting historical dates, so it is shown for reference rather than linked to this profile.",
                        fontSize = 11.sp,
                        lineHeight = 15.5.sp,
                        color = colors.textPrimary,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }

            Text(
                text = "${item.sourceTitleArabic} — ${item.authorArabic}${item.authorDeathYear?.let { " (d. $it AH)" }.orEmpty()}",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
            )
            Text(
                text = "Vol. ${item.volume ?: "—"} · Printed p. ${item.printedPage ?: "—"} · Scan ${item.digitalPageOrLeaf ?: "—"} · ${item.copyrightStatus}",
                fontSize = 11.sp,
                color = colors.textSecondary
            )

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Text(
                    text = item.biographyArabic,
                    fontFamily = NotoNaskhArabicFontFamily,
                    fontSize = 15.sp,
                    lineHeight = 25.5.sp,
                    color = colors.arabicText,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            val bioAttrs = listOfNotNull(
                item.kunya?.takeIf { it.isNotBlank() }?.let { "Kunyah: $it" },
                item.nasab?.takeIf { it.isNotBlank() }?.let { "Nasab: $it" },
                item.deathInfo?.takeIf { it.isNotBlank() }?.let { "Death report: $it" }
            )
            if (bioAttrs.isNotEmpty()) {
                Text(
                    text = bioAttrs.joinToString(" · "),
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = colors.textSecondary
                )
            }

            val formattedConflict = ClassicalUserFacingText.formatIssueNote(item.conflictingEvidence)
            if (formattedConflict.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = SadaqahColors.SemanticWarning.copy(alpha = 0.11f),
                    border = BorderStroke(0.7.dp, SadaqahColors.SemanticWarning.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Source / Chronology Note: $formattedConflict",
                        fontSize = 11.sp,
                        lineHeight = 15.5.sp,
                        color = colors.textPrimary,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }

            if (!item.corroborationCaveat.isNullOrBlank()) {
                Text(
                    text = item.corroborationCaveat,
                    fontSize = 10.5.sp,
                    color = colors.textMuted
                )
            }

            if (!item.wellcomeIiifUrl.isNullOrBlank()) {
                SelectionContainer {
                    Text(
                        text = "Scan IIIF: ${item.wellcomeIiifUrl}",
                        fontSize = 10.sp,
                        color = colors.textMuted
                    )
                }
            }
        }
    }
}

@Composable
fun UrwaContinuationAddendumCard(addendum: UrwaContinuationAddendumDto) {
    val colors = LocalSadaqahColors.current
    val accentColor = if (addendum.biographyComplete) {
        if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
    } else {
        SadaqahColors.SemanticWarning
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (addendum.biographyComplete) {
            colors.canvasBackground
        } else {
            SadaqahColors.SemanticWarning.copy(alpha = 0.10f)
        },
        border = BorderStroke(0.9.dp, accentColor.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("urwa_continuation_addendum_card")
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = "Vol. 5 pp. ${addendum.pagesInspected} Continuation (Scan ${addendum.scanIndices.joinToString(", ")})",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = accentColor
            )
            Text(
                text = if (addendum.biographyComplete) {
                    "Continuation on p. 135 before '${addendum.nextBiographyOnPage135}' preserves the full death report."
                } else {
                    "Incomplete source passage: continuation extends beyond the captured pages before '${addendum.nextBiographyOnPage135}'."
                },
                fontSize = 11.sp,
                lineHeight = 15.5.sp,
                color = colors.textPrimary
            )
            if (addendum.deathReportArabicExcerpt.isNotBlank()) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Text(
                        text = addendum.deathReportArabicExcerpt,
                        fontFamily = NotoNaskhArabicFontFamily,
                        fontSize = 14.sp,
                        lineHeight = 23.sp,
                        color = colors.arabicText,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            val cleanedNote = ClassicalUserFacingText.formatIssueNote(addendum.deathReportNote)
            if (cleanedNote.isNotEmpty()) {
                Text(
                    text = cleanedNote,
                    fontSize = 11.sp,
                    lineHeight = 15.5.sp,
                    color = colors.textSecondary
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SourceBackedEvaluationCard(item: SourceBackedEvaluationItem) {
    val colors = LocalSadaqahColors.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.canvasBackground,
        border = BorderStroke(
            0.9.dp,
            if (item.uncertainAttributionNote != null) {
                SadaqahColors.SemanticWarning.copy(alpha = 0.6f)
            } else {
                colors.cardBorderGold.copy(alpha = 0.65f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("source_backed_eval_card_${item.evaluationId}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                EvidenceClassificationBadge(item.evidenceClassification)
                if (hasTranscriptionIssue(item.transcriptionApprovalStatus)) {
                    RecordIssueBadge("Transcription Issue")
                }
            }

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Text(
                    text = buildString {
                        append(item.criticNameArabic)
                        if (!item.criticKunyaAndNisba.isNullOrBlank()) {
                            append(" (${item.criticKunyaAndNisba})")
                        }
                        if (item.criticDeathYear != null) {
                            append(" — ت ${item.criticDeathYear} هـ")
                        }
                    },
                    fontFamily = NotoNaskhArabicFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.5.sp,
                    color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Text(
                    text = item.evaluationArabic,
                    fontFamily = NotoNaskhArabicFontFamily,
                    fontSize = 15.sp,
                    lineHeight = 25.sp,
                    color = colors.arabicText,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Text(
                text = "Source: ${item.sourceTitleArabic}, Vol. ${item.volume ?: "—"}, p. ${item.printedPage ?: "—"} (${item.digitalPageOrLeaf ?: "—"})",
                fontSize = 11.sp,
                color = colors.textSecondary
            )

            if (!item.uncertainAttributionNote.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = SadaqahColors.SemanticWarning.copy(alpha = 0.12f),
                    border = BorderStroke(0.7.dp, SadaqahColors.SemanticWarning.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = item.uncertainAttributionNote,
                        fontSize = 11.sp,
                        lineHeight = 15.5.sp,
                        color = colors.textPrimary,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SourceBackedRelationshipRow(
    item: SourceBackedRelationshipItem,
    onClick: () -> Unit
) {
    val colors = LocalSadaqahColors.current
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = colors.canvasBackground,
        border = BorderStroke(0.7.dp, colors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .testTag("source_backed_rel_${item.relationshipId}")
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Text(
                        text = item.relatedRawiNameArabic,
                        fontFamily = NotoNaskhArabicFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = colors.arabicText,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Text(
                        text = item.exactArabicWording,
                        fontFamily = NotoNaskhArabicFontFamily,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Text(
                    text = "${item.sourceTitleArabic}, Vol. ${item.volume ?: "—"}, p. ${item.printedPage ?: "—"} · #${item.relatedRawiId}",
                    fontSize = 10.5.sp,
                    color = colors.textSecondary
                )
                val peerUnresolved = item.secondNarratorIdentityStatus == "AMBIGUOUS" ||
                    item.secondNarratorIdentityStatus == "UNMATCHED" ||
                    item.secondNarratorIdentityStatus == "REJECTED" ||
                    item.technicalStatus == "DISPUTED"
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    EvidenceClassificationBadge(item.evidenceClassification)
                    if (peerUnresolved) {
                        RecordIssueBadge("Peer Identity Unresolved")
                    }
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Open related narrator",
                tint = colors.textSecondary
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClassicalSourcesSectionCard(
    overview: ClassicalSourcesOverview,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    val colors = LocalSadaqahColors.current
    ExpandableResearchSection(
        title = "Classical Sources | المصادر",
        subtitle = "Open-access editions and unincluded canonical works",
        badgeText = "${overview.clearedSources.size} available · ${overview.blockedCanonicalSources.size} unincluded",
        expanded = expanded,
        onToggle = onToggle,
        testTag = "section_classical_sources"
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = SadaqahColors.SemanticWarning.copy(alpha = 0.10f),
            border = BorderStroke(0.7.dp, SadaqahColors.SemanticWarning.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = overview.clearanceCaveat,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                color = colors.textPrimary,
                modifier = Modifier.padding(10.dp)
            )
        }

        Text(
            text = "Open-Access Editions Included (${overview.clearedSources.size})",
            fontFamily = LoraFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
        )

        overview.clearedSources.forEach { src ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = colors.canvasBackground,
                border = BorderStroke(0.7.dp, SadaqahColors.ForestGreen.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("classical_source_cleared_${src.sourceId}")
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "${src.workTitleArabic} — ${src.authorArabic}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary
                    )
                    Text(
                        text = listOfNotNull(
                            src.edition,
                            src.publicationLocation,
                            src.publicationYear,
                            src.sourceInstitution
                        ).joinToString(" · "),
                        fontSize = 11.sp,
                        color = colors.textSecondary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        SourceMetaBadge("Open Access")
                        SourceMetaBadge("${src.passageCountInDb} passages")
                        SourceMetaBadge(src.copyrightStatus)
                    }
                    if (!src.digitalEditionUrl.isNullOrBlank()) {
                        SelectionContainer {
                            Text(
                                text = src.digitalEditionUrl,
                                fontSize = 10.sp,
                                color = colors.textMuted
                            )
                        }
                    }
                }
            }
        }

        if (overview.blockedCanonicalSources.isNotEmpty()) {
            HorizontalDivider(color = colors.cardBorder.copy(alpha = 0.6f))
            Text(
                text = "Canonical Works Not Included (${overview.blockedCanonicalSources.size})",
                fontFamily = LoraFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = colors.textPrimary
            )
            Text(
                text = "No passages from these editions are included in this release due to redistribution rights restrictions.",
                fontSize = 11.sp,
                color = colors.textSecondary
            )
            overview.blockedCanonicalSources.forEach { src ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = colors.canvasBackground,
                    border = BorderStroke(0.6.dp, colors.cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("classical_source_blocked_${src.sourceId}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = src.workTitleArabic,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.textPrimary
                            )
                            Text(
                                text = src.authorArabic,
                                fontSize = 11.sp,
                                color = colors.textSecondary
                            )
                        }
                        SourceMetaBadge("Rights Restricted")
                    }
                }
            }
        }
    }
}
