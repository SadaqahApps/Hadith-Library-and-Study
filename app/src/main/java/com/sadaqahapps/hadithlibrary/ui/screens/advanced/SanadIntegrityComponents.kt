package com.sadaqahapps.hadithlibrary.ui.screens.advanced

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.sadaqahapps.hadithlibrary.data.kg.SanadStructuralGuards
import com.sadaqahapps.hadithlibrary.data.local.model.SanadChainDetail
import com.sadaqahapps.hadithlibrary.data.local.model.SanadNarratorLink
import com.sadaqahapps.hadithlibrary.ui.theme.LocalSadaqahColors
import com.sadaqahapps.hadithlibrary.ui.theme.NotoNaskhArabicFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.SadaqahColors

/**
 * Non-numbered structural annotation card for upstream synthetic markers such as
 * موضع تعليق (30001), موضع انقطاع (30000), موضع إرسال (30002), اسم مبهم (1131), and غير معرف (9481).
 * Preserves the exact Arabic marker and source ID without linking to a narrator biography.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SanadStructuralMarkerCard(
    narrator: SanadNarratorLink,
    modifier: Modifier = Modifier
) {
    val colors = LocalSadaqahColors.current
    val kind = narrator.nodeKind
    val accent = SadaqahColors.SemanticWarning

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = if (colors.isDark) 0.14f else 0.08f),
        border = BorderStroke(1.1.dp, accent.copy(alpha = 0.65f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("sanad_structural_marker_${narrator.rawiExternalId ?: narrator.position}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = accent.copy(alpha = 0.18f),
                border = BorderStroke(0.8.dp, accent.copy(alpha = 0.65f)),
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "∥",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = accent
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = kind.badgeEnglish,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = accent
                    )
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        Text(
                            text = "علامة بنيوية",
                            fontFamily = NotoNaskhArabicFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = accent
                        )
                    }
                }

                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Text(
                        text = narrator.nameArabic,
                        fontFamily = NotoNaskhArabicFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        lineHeight = 24.sp,
                        color = colors.arabicText,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Text(
                    text = kind.explanationEnglish,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = colors.textSecondary
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = colors.cardIvory,
                        border = BorderStroke(0.6.dp, accent.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = "Not a narrator · Excluded from numbering",
                            fontSize = 10.sp,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    if (!narrator.rawiExternalId.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = colors.cardIvory,
                            border = BorderStroke(0.6.dp, colors.cardBorder)
                        ) {
                            Text(
                                text = "Source marker ID: ${narrator.rawiExternalId}",
                                fontSize = 10.sp,
                                color = colors.textMuted,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Separates the three distinct scholarly grading dimensions so route-specific assessments
 * (e.g., a suspended secondary route vs. a connected main route) are never confused.
 */
@Composable
fun ChainGradingSeparationCard(
    hadithGrading: String?,
    hadithGradingScholar: String?,
    hadithGradingSource: String?,
    activeChain: SanadChainDetail,
    routeIndex: Int,
    totalRoutes: Int,
    modifier: Modifier = Modifier
) {
    val colors = LocalSadaqahColors.current
    val (structureLabel, hasWarningMarker) = SanadStructuralGuards.structuralClassificationBadge(activeChain)
    val chainGrade = activeChain.chainGradeLabel?.takeIf { it.isNotBlank() }
    val chainHukum = activeChain.chainAssessmentArabic?.takeIf { it.isNotBlank() }
    val hasDistinctRouteLabel = !chainHukum.isNullOrBlank() || !chainGrade.isNullOrBlank()

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.cardIvory,
        border = BorderStroke(1.dp, colors.cardBorder),
        modifier = modifier
            .fillMaxWidth()
            .testTag("chain_grading_separation_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (totalRoutes > 1) {
                        "Route ${routeIndex + 1} of $totalRoutes · Grading Breakdown"
                    } else {
                        "Grading & Structure Breakdown"
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (hasWarningMarker) {
                        SadaqahColors.SemanticWarning.copy(alpha = 0.16f)
                    } else {
                        SadaqahColors.SemanticSuccess.copy(alpha = 0.14f)
                    }
                ) {
                    Text(
                        text = structureLabel,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (hasWarningMarker) SadaqahColors.SemanticWarning else SadaqahColors.SemanticSuccess,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }

            HorizontalDivider(color = colors.cardBorder)

            // 1. Hadith Grading (حكم الحديث)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "1. Hadith Grading | حكم الحديث (Applies to the hadith record)",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textMuted
                )
                Text(
                    text = hadithGrading?.takeIf { it.isNotBlank() } ?: "Not recorded in source dataset",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (!hadithGrading.isNullOrBlank()) colors.textPrimary else colors.textMuted
                )
                if (!hadithGradingScholar.isNullOrBlank() || !hadithGradingSource.isNullOrBlank()) {
                    Text(
                        text = listOfNotNull(hadithGradingScholar, hadithGradingSource).joinToString(" · "),
                        fontSize = 10.5.sp,
                        color = colors.textSecondary
                    )
                }
            }

            // 2. Isnād Grading (حكم الإسناد) — strictly per selected route
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "2. Selected Chain Assessment | حكم الإسناد (Route #${activeChain.sanadExternalId})",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textMuted
                )
                if (hasDistinctRouteLabel) {
                    if (!chainGrade.isNullOrBlank()) {
                        Text(
                            text = chainGrade,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (chainGrade.contains("ضعيف")) SadaqahColors.SemanticWarning else SadaqahColors.SemanticSuccess
                        )
                    }
                    if (!chainHukum.isNullOrBlank() && chainHukum != chainGrade) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                            Text(
                                text = chainHukum,
                                fontFamily = NotoNaskhArabicFontFamily,
                                fontSize = 13.5.sp,
                                lineHeight = 22.sp,
                                color = colors.arabicText,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                } else {
                    Text(
                        text = "No separate chain-level assessment recorded.",
                        fontSize = 12.sp,
                        color = colors.textMuted
                    )
                }
            }

            // 3. Structural Classification (بنية الإسناد)
            if (!activeChain.structuralNote.isNullOrBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "3. Chain Structure | بنية الإسناد",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textMuted
                    )
                    Text(
                        text = activeChain.structuralNote,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = colors.textSecondary
                    )
                }
            }

            if (totalRoutes > 1) {
                Text(
                    text = "Note: Separate routes of the same hadith carry independent chain assessments and are never merged or discarded.",
                    fontSize = 10.5.sp,
                    lineHeight = 15.sp,
                    color = colors.textMuted
                )
            }
        }
    }
}
