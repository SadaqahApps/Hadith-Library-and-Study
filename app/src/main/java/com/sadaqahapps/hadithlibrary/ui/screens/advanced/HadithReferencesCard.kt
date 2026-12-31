package com.sadaqahapps.hadithlibrary.ui.screens.advanced

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sadaqahapps.hadithlibrary.data.local.model.AdditionalCollectionReference
import com.sadaqahapps.hadithlibrary.data.local.model.HadithReferenceInfo
import com.sadaqahapps.hadithlibrary.data.local.model.KgHadithWithSanads
import com.sadaqahapps.hadithlibrary.data.search.MultilingualHadithQueryEngine
import com.sadaqahapps.hadithlibrary.ui.theme.LocalSadaqahColors
import com.sadaqahapps.hadithlibrary.ui.theme.LoraFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.NotoNaskhArabicFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.SadaqahColors

/**
 * Displays every available bibliographic reference associated with a hadith record under the
 * mandatory heading "Hadith References | مراجع الحديث".
 *
 * Strict honesty & separation rules:
 * - Never fabricates Sunnah.com URLs, USC-MSA numbers, or Bukhari/Muslim citations.
 * - Clickable external link appears ONLY when a verified Sunnah.com URL exists in source data.
 * - Keeps each collection and numbering convention strictly separate.
 */
@Composable
fun HadithReferencesSectionCard(
    detail: KgHadithWithSanads,
    modifier: Modifier = Modifier
) {
    val colors = LocalSadaqahColors.current
    val context = LocalContext.current
    val resolvedInfo = remember(detail) {
        detail.referenceInfo ?: buildFallbackReferenceInfo(detail)
    }

    fun openExternalUrl(rawUrl: String) {
        val parsed = runCatching { Uri.parse(rawUrl) }.getOrNull() ?: return
        val scheme = parsed.scheme?.lowercase()
        if (scheme != "https" && scheme != "http") return
        val intent = Intent(Intent.ACTION_VIEW, parsed).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.cardIvory,
        border = BorderStroke(1.1.dp, colors.cardBorderGold),
        modifier = modifier
            .fillMaxWidth()
            .testTag("hadith_references_section")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Hadith References | مراجع الحديث",
                        fontFamily = LoraFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.5.sp,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "Bibliographic identifiers & source numbering conventions kept distinct",
                        fontSize = 11.5.sp,
                        color = colors.textMuted
                    )
                }
            }

            HorizontalDivider(color = colors.cardBorder.copy(alpha = 0.5f))

            // 1. Primary Reference
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.testTag("hadith_primary_reference")
            ) {
                ReferenceFieldLabel("Reference")
                val primaryLabel = resolvedInfo.primaryReferenceLabel
                    ?.takeIf { it.isNotBlank() }
                    ?: listOfNotNull(
                        detail.collectionEnglish ?: detail.collectionArabic,
                        detail.hadithNumber?.takeIf { it.isNotBlank() }
                    ).joinToString(" ").ifBlank { "Hadith-KG Record #${detail.hadithExternalId}" }

                val verifiedUrl = resolvedInfo.verifiedSunnahUrl?.takeIf { it.isNotBlank() }
                if (verifiedUrl != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (colors.isDark) colors.collectionPrimary.copy(alpha = 0.35f) else SadaqahColors.SageSurface,
                        border = BorderStroke(0.9.dp, SadaqahColors.ForestGreen.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("hadith_primary_reference_link")
                            .clickable { openExternalUrl(verifiedUrl) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = primaryLabel,
                                    fontFamily = LoraFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.5.sp,
                                    textDecoration = TextDecoration.Underline,
                                    color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
                                )
                                Text(
                                    text = verifiedUrl,
                                    fontSize = 11.sp,
                                    color = colors.textSecondary
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "Open verified Sunnah.com reference",
                                tint = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                } else {
                    Text(
                        text = primaryLabel,
                        fontFamily = LoraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "No verified Sunnah.com URL recorded in source.",
                        fontSize = 11.sp,
                        color = colors.textMuted
                    )
                }
            }

            // 2. In-book reference
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.testTag("hadith_in_book_reference")
            ) {
                ReferenceFieldLabel("In-book reference")
                Text(
                    text = resolvedInfo.inBookReference?.takeIf { it.isNotBlank() }
                        ?: "Not recorded separately in Hadith-KG source",
                    fontSize = 13.sp,
                    color = if (!resolvedInfo.inBookReference.isNullOrBlank()) colors.textPrimary else colors.textMuted
                )
            }

            // 3. USC-MSA web (English) reference
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.testTag("hadith_usc_msa_reference")
            ) {
                ReferenceFieldLabel("USC-MSA web (English) reference")
                Text(
                    text = resolvedInfo.uscMsaReference?.takeIf { it.isNotBlank() }
                        ?: "Not recorded in Hadith-KG source",
                    fontSize = 13.sp,
                    color = if (!resolvedInfo.uscMsaReference.isNullOrBlank()) colors.textPrimary else colors.textMuted
                )
            }

            // 4. Original database reference
            Column(
                verticalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.testTag("hadith_original_db_reference")
            ) {
                ReferenceFieldLabel("Original database reference")
                Text(
                    text = "Hadith-KG ID: #${resolvedInfo.originalHadithId}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.textPrimary
                )
                val metaLines = listOfNotNull(
                    resolvedInfo.originalBookId?.takeIf { it.isNotBlank() }?.let { "Book ID: $it" },
                    resolvedInfo.originalPageNumber?.takeIf { it.isNotBlank() }?.let { "Page: $it" },
                    resolvedInfo.originalEditionNote?.takeIf { it.isNotBlank() }?.let { "Edition: $it" },
                    resolvedInfo.takhrijId?.takeIf { it.isNotBlank() }?.let { "Takhrij Cluster: $it" },
                    resolvedInfo.meaningGroupId?.takeIf { it.isNotBlank() }?.let { "Meaning Group ID: $it" },
                    resolvedInfo.hadithTypeLabel?.takeIf { it.isNotBlank() }?.let { "Type: $it" }
                )
                if (metaLines.isNotEmpty()) {
                    Text(
                        text = metaLines.joinToString(" · "),
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = colors.textSecondary
                    )
                }
            }

            // 5. Additional collection references
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.testTag("hadith_additional_collection_refs")
            ) {
                ReferenceFieldLabel("Additional collection references")
                if (resolvedInfo.additionalCollectionReferences.isEmpty()) {
                    Text(
                        text = "No additional parallel collection references recorded in source.",
                        fontSize = 12.5.sp,
                        color = colors.textMuted
                    )
                } else {
                    resolvedInfo.additionalCollectionReferences.forEach { addRef ->
                        AdditionalReferenceRow(
                            ref = addRef,
                            onOpenUrl = { url -> openExternalUrl(url) }
                        )
                    }
                }
            }

            if (!detail.collectionArabic.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = detail.collectionArabic,
                    fontFamily = NotoNaskhArabicFontFamily,
                    fontSize = 12.sp,
                    color = colors.textMuted
                )
            }
        }
    }
}

@Composable
private fun ReferenceFieldLabel(text: String) {
    val colors = LocalSadaqahColors.current
    Text(
        text = text,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.SemiBold,
        color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
    )
}

@Composable
private fun AdditionalReferenceRow(
    ref: AdditionalCollectionReference,
    onOpenUrl: (String) -> Unit
) {
    val colors = LocalSadaqahColors.current
    val verifiedUrl = ref.verifiedSunnahUrl?.takeIf { it.isNotBlank() }
    val collectionName = ref.collectionEnglish ?: ref.collectionArabic ?: "Collection"
    val headline = buildString {
        append(collectionName)
        if (!ref.hadithNumber.isNullOrBlank()) {
            append(" ")
            append(ref.hadithNumber)
        }
        if (!ref.hadithExternalId.isNullOrBlank()) {
            append(" (ID #${ref.hadithExternalId})")
        }
    }
    val secondary = listOfNotNull(
        ref.inBookReference?.takeIf { it.isNotBlank() }?.let { "In-book: $it" },
        ref.uscMsaReference?.takeIf { it.isNotBlank() }?.let { "USC-MSA: $it" }
    ).joinToString(" · ")

    val rowModifier = if (verifiedUrl != null) {
        Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .testTag("hadith_additional_ref_link_${ref.hadithExternalId ?: "item"}")
            .clickable { onOpenUrl(verifiedUrl) }
    } else {
        Modifier.fillMaxWidth()
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (colors.isDark) colors.canvasBackground else SadaqahColors.ParchmentWarm,
        border = BorderStroke(0.8.dp, colors.cardBorder),
        modifier = rowModifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = headline,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    textDecoration = if (verifiedUrl != null) TextDecoration.Underline else TextDecoration.None,
                    color = if (verifiedUrl != null) {
                        if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
                    } else {
                        colors.textPrimary
                    }
                )
                if (secondary.isNotBlank()) {
                    Text(
                        text = secondary,
                        fontSize = 11.5.sp,
                        color = colors.textSecondary
                    )
                }
                if (verifiedUrl != null) {
                    Text(
                        text = verifiedUrl,
                        fontSize = 10.5.sp,
                        color = colors.textMuted
                    )
                }
            }
            if (verifiedUrl != null) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Open $collectionName verified URL",
                    tint = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

private fun buildFallbackReferenceInfo(detail: KgHadithWithSanads): HadithReferenceInfo {
    val collectionEn = detail.collectionEnglish
        ?: MultilingualHadithQueryEngine.englishNameForCollection(detail.collectionArabic)
    val primaryLabel = MultilingualHadithQueryEngine.buildPrimaryReferenceLabel(
        collectionEnglish = collectionEn,
        collectionArabic = detail.collectionArabic,
        hadithNumber = detail.hadithNumber
    )
    return HadithReferenceInfo(
        primaryReferenceLabel = primaryLabel,
        verifiedSunnahUrl = MultilingualHadithQueryEngine.extractVerifiedUrl(detail.sourceReference),
        originalHadithId = detail.hadithExternalId
    )
}
