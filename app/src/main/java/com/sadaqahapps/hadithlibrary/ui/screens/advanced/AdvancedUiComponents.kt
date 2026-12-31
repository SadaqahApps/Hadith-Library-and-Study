package com.sadaqahapps.hadithlibrary.ui.screens.advanced

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sadaqahapps.hadithlibrary.data.kg.ArabicOrdinals
import com.sadaqahapps.hadithlibrary.data.kg.SanadNodeKind
import com.sadaqahapps.hadithlibrary.data.kg.SanadStructuralGuards
import com.sadaqahapps.hadithlibrary.data.local.model.AqwalDisplayItem
import com.sadaqahapps.hadithlibrary.data.local.model.NarratorFullProfile
import com.sadaqahapps.hadithlibrary.data.local.model.SanadChainDetail
import com.sadaqahapps.hadithlibrary.data.local.model.SanadNarratorLink
import com.sadaqahapps.hadithlibrary.ui.theme.LocalSadaqahColors
import com.sadaqahapps.hadithlibrary.ui.theme.LoraFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.NotoNaskhArabicFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.SadaqahColors
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccessModeToggleBar(
    isOnlineMode: Boolean,
    offlineCount: Int,
    onlineBytesTotal: Long,
    onlineRequestsTotal: Int,
    onlineStatusNote: String?,
    testTagPrefix: String,
    onSelectOnline: (Boolean) -> Unit
) {
    val colors = LocalSadaqahColors.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = isOnlineMode,
                onClick = { onSelectOnline(true) },
                label = { Text("Online (Live)", fontSize = 12.sp) },
                modifier = Modifier.testTag("${testTagPrefix}_mode_online")
            )
            FilterChip(
                selected = !isOnlineMode,
                onClick = { onSelectOnline(false) },
                label = {
                    Text(
                        if (offlineCount > 0) "Offline ($offlineCount DB)" else "Offline (Not downloaded)",
                        fontSize = 12.sp
                    )
                },
                modifier = Modifier.testTag("${testTagPrefix}_mode_offline")
            )
        }

        if (isOnlineMode) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (colors.isDark) colors.collectionPrimary.copy(alpha = 0.25f) else SadaqahColors.SageSurface,
                border = BorderStroke(0.8.dp, SadaqahColors.ForestGreen.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = buildString {
                        append("Live Hadith KG · Only requested records fetched")
                        if (onlineBytesTotal > 0L) {
                            append(" (${formatResearchBytes(onlineBytesTotal)}, $onlineRequestsTotal reqs)")
                        }
                        if (!onlineStatusNote.isNullOrBlank()) {
                            append("\n$onlineStatusNote")
                        }
                    },
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                )
            }
        }
    }
}

@Composable
fun ExpandableResearchSection(
    title: String,
    subtitle: String? = null,
    badgeText: String? = null,
    expanded: Boolean,
    onToggle: () -> Unit,
    testTag: String,
    content: @Composable () -> Unit
) {
    val colors = LocalSadaqahColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.cardIvory,
        border = BorderStroke(1.dp, if (expanded) colors.cardBorderGold else colors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontFamily = LoraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = colors.textPrimary
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            fontSize = 11.5.sp,
                            color = colors.textSecondary
                        )
                    }
                }
                if (!badgeText.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (colors.isDark) colors.collectionPrimary.copy(alpha = 0.4f) else SadaqahColors.SageSurface
                    ) {
                        Text(
                            text = badgeText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                    tint = colors.textSecondary
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider(color = colors.cardBorder.copy(alpha = 0.6f))
                    content()
                }
            }
        }
    }
}

@Composable
fun AqwalStatementCard(statement: AqwalDisplayItem) {
    val colors = LocalSadaqahColors.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.cardIvory,
        border = BorderStroke(
            1.dp,
            if (statement.scholarAttributionVerified) colors.cardBorderGold else SadaqahColors.SemanticWarning.copy(alpha = 0.65f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("aqwal_card_${statement.idKey}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val headerMeta = buildList {
                        add(if (statement.scholarAttributionVerified) statement.statementScopeLabel else "Unattributed Statement")
                        if (statement.scholarAttributionVerified) {
                            statement.scholarExternalId?.takeIf { it.isNotBlank() }?.let { add("alem #$it") }
                            statement.scholarDeathYear?.takeIf { it.isNotBlank() }?.let { add("d. $it AH") }
                        }
                    }.joinToString(" · ")
                    Text(
                        text = headerMeta,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (statement.scholarAttributionVerified) colors.textMuted else SadaqahColors.SemanticWarning
                    )
                    if (statement.scholarAttributionVerified) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                            Text(
                                text = statement.scholarNameArabic,
                                fontFamily = NotoNaskhArabicFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (!statement.scholarNameEnglish.isNullOrBlank()) {
                            Text(
                                text = statement.scholarNameEnglish,
                                fontSize = 12.sp,
                                color = colors.textSecondary
                            )
                        }
                    } else {
                        Text(
                            text = statement.scholarNameArabic,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = SadaqahColors.SemanticWarning
                        )
                    }
                }

                if (!statement.recordedEvaluation.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (colors.isDark) colors.collectionPrimary.copy(alpha = 0.55f) else SadaqahColors.SageSurface,
                        border = BorderStroke(0.8.dp, colors.cardBorder)
                    ) {
                        Text(
                            text = statement.recordedEvaluation,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            HorizontalDivider(color = colors.cardBorder.copy(alpha = 0.6f))

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Text(
                    text = statement.statementArabic,
                    fontFamily = NotoNaskhArabicFontFamily,
                    fontSize = 15.5.sp,
                    lineHeight = 26.sp,
                    color = colors.arabicText,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (!statement.statementEnglishVerified.isNullOrBlank()) {
                Text(
                    text = statement.statementEnglishVerified,
                    fontFamily = LoraFontFamily,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = colors.textPrimary
                )
            } else {
                Text(
                    text = "English translation not provided in source — original Arabic preserved verbatim.",
                    fontSize = 11.5.sp,
                    color = colors.textMuted
                )
            }

            if (!statement.sourceReference.isNullOrBlank()) {
                Text(
                    text = "Source: ${statement.sourceReference}",
                    fontSize = 11.5.sp,
                    color = colors.textSecondary
                )
            } else {
                Text(
                    text = statement.citationLimitationNote
                        ?: "Book, volume, and page references are absent from the source database.",
                    fontSize = 11.sp,
                    lineHeight = 15.5.sp,
                    color = colors.textMuted
                )
            }
        }
    }
}

/**
 * Interactive colour-coded narrator node inside a vertical Sanad chain.
 * Expands inline to reveal biographical & scholarly details without losing place in the chain.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExpandableNarratorChainCard(
    narrator: SanadNarratorLink,
    palette: NarratorNodePalette,
    isExpanded: Boolean,
    isLoadingProfile: Boolean,
    profile: NarratorFullProfile?,
    loadError: String?,
    onToggleExpand: () -> Unit,
    onRetryLoad: () -> Unit,
    onOpenFullProfile: () -> Unit
) {
    val colors = LocalSadaqahColors.current
    val isCompiler = narrator.isCompilerAuthor || narrator.nodeKind == SanadNodeKind.COMPILER_AUTHOR
    val displayNumber = narrator.transmitterNumber ?: narrator.sequenceNumber
    val posLabelEn = if (isCompiler) {
        "Collection Author / Compiler"
    } else {
        ArabicOrdinals.englishLabel(displayNumber)
    }
    val posLabelAr = if (isCompiler) {
        "المصنف / صاحب الكتاب"
    } else {
        ArabicOrdinals.arabicLabel(displayNumber)
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isCompiler) {
            if (colors.isDark) colors.cardIvory else SadaqahColors.SageSurface
        } else {
            palette.containerFor(colors.isDark)
        },
        border = BorderStroke(
            if (isExpanded) 1.8.dp else 1.2.dp,
            if (isCompiler) {
                SadaqahColors.MutedGold.copy(alpha = if (isExpanded) 0.95f else 0.72f)
            } else {
                palette.accent.copy(alpha = if (isExpanded) 0.9f else 0.6f)
            }
        ),
        shadowElevation = if (isExpanded) 3.dp else 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(if (isCompiler) "sanad_compiler_author_node" else "sanad_narrator_node_$displayNumber")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Summary header — always visible, tap to expand/collapse inline
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clickable(onClick = onToggleExpand)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = if (isCompiler) RoundedCornerShape(10.dp) else CircleShape,
                    color = if (isCompiler) SadaqahColors.ForestGreen else palette.badgeBg,
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = if (isCompiler) "م" else displayNumber.toString(),
                            color = if (isCompiler) SadaqahColors.WarmIvory else palette.badgeText,
                            fontFamily = if (isCompiler) NotoNaskhArabicFontFamily else LoraFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.5.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = posLabelEn,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isCompiler) {
                                if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
                            } else {
                                palette.accent
                            }
                        )
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                            Text(
                                text = posLabelAr,
                                fontFamily = NotoNaskhArabicFontFamily,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isCompiler) {
                                    if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
                                } else {
                                    palette.accent
                                }
                            )
                        }
                    }

                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        Text(
                            text = narrator.nameArabic,
                            fontFamily = NotoNaskhArabicFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.5.sp,
                            lineHeight = 27.sp,
                            color = colors.arabicText,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (!narrator.nameEnglish.isNullOrBlank()) {
                        Text(
                            text = narrator.nameEnglish,
                            fontSize = 12.5.sp,
                            color = colors.textPrimary
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (isCompiler) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = SadaqahColors.MutedGold.copy(alpha = 0.22f),
                                border = BorderStroke(0.6.dp, SadaqahColors.MutedGold.copy(alpha = 0.7f))
                            ) {
                                Text(
                                    text = "Not numbered as transmitter (pos 0)",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreenDeep,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (narrator.isUnmatched || narrator.isStub) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = SadaqahColors.SemanticWarning.copy(alpha = 0.16f),
                                border = BorderStroke(0.6.dp, SadaqahColors.SemanticWarning.copy(alpha = 0.55f))
                            ) {
                                Text(
                                    text = if (narrator.isUnmatched) "Unmatched Record" else "Stub Bio",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = SadaqahColors.SemanticWarning,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (narrator.aqwalCount > 0) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = palette.accent.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = "${narrator.aqwalCount} evaluations",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.accent,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = if (isExpanded) "Hide details" else "Tap for details",
                            fontSize = 10.5.sp,
                            color = colors.textMuted
                        )
                    }
                }

                Icon(
                    imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = if (isExpanded) "Collapse narrator details" else "Expand narrator details",
                    tint = palette.accent,
                    modifier = Modifier.padding(start = 6.dp)
                )
            }

            // Inline progressive disclosure panel
            AnimatedVisibility(visible = isExpanded) {
                Surface(
                    shape = RoundedCornerShape(bottomStart = 13.dp, bottomEnd = 13.dp),
                    color = colors.cardIvory,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HorizontalDivider(color = palette.accent.copy(alpha = 0.28f))

                        when {
                            isLoadingProfile -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(
                                        color = palette.accent,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Loading narrator biography & scholarly evaluations…",
                                        fontSize = 12.sp,
                                        color = colors.textSecondary
                                    )
                                }
                            }

                            loadError != null -> {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = loadError,
                                        fontSize = 12.sp,
                                        color = SadaqahColors.SemanticDanger
                                    )
                                    TextButton(onClick = onRetryLoad) {
                                        Text("Retry", color = palette.accent)
                                    }
                                }
                            }

                            profile != null -> {
                                InlineNarratorDetailsBody(profile = profile, accent = palette.accent)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            OutlinedButton(
                                onClick = onOpenFullProfile,
                                border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.7f)),
                                modifier = Modifier.testTag("open_full_profile_${narrator.sequenceNumber}")
                            ) {
                                Text(
                                    text = "Open Full Profile | ترجمة كاملة",
                                    fontSize = 12.sp,
                                    color = palette.accent
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = palette.accent,
                                    modifier = Modifier.size(16.dp)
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
private fun InlineNarratorDetailsBody(
    profile: NarratorFullProfile,
    accent: Color
) {
    val colors = LocalSadaqahColors.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val quickFacts = buildList {
            profile.kunyah?.takeIf { it.isNotBlank() }?.let { add("Kunyah" to it) }
            profile.lineage?.takeIf { it.isNotBlank() }?.let { add("Lineage" to it) }
            profile.generationTabaqa?.takeIf { it.isNotBlank() }?.let { add("Ṭabaqah" to it) }
            val lifespan = listOfNotNull(
                profile.birthDate?.takeIf { it.isNotBlank() }?.let { "b. $it" },
                profile.deathDate?.takeIf { it.isNotBlank() }?.let { "d. $it" }
            ).joinToString(" · ")
            if (lifespan.isNotBlank()) add("Dates" to lifespan)
            profile.recordedGrade?.takeIf { it.isNotBlank() }?.let { add("Recorded Grade" to it) }
            profile.sourceReference?.takeIf { it.isNotBlank() }?.let { add("Source" to it) }
        }

        if (quickFacts.isNotEmpty()) {
            quickFacts.forEach { (label, value) ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "$label:",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textSecondary
                    )
                    Text(
                        text = value,
                        fontSize = 12.sp,
                        color = colors.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        if (!profile.biographyArabic.isNullOrBlank()) {
            Text(
                text = "Biography | الترجمة",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = accent
            )
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Text(
                    text = profile.biographyArabic,
                    fontFamily = NotoNaskhArabicFontFamily,
                    fontSize = 14.sp,
                    lineHeight = 23.sp,
                    color = colors.arabicText,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else if (!profile.biographyEnglish.isNullOrBlank()) {
            Text(
                text = profile.biographyEnglish,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                color = colors.textPrimary,
                maxLines = 4
            )
        }

        if (profile.teachers.isNotEmpty() || profile.students.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (profile.teachers.isNotEmpty()) {
                    Text(
                        text = "Teachers: ${profile.teachers.size} linked",
                        fontSize = 11.5.sp,
                        color = colors.textSecondary
                    )
                }
                if (profile.students.isNotEmpty()) {
                    Text(
                        text = "Students: ${profile.students.size} linked",
                        fontSize = 11.5.sp,
                        color = colors.textSecondary
                    )
                }
            }
        }

        if (profile.aqwal.isNotEmpty()) {
            Text(
                text = "Scholarly Evaluations (${profile.aqwal.size}) | أقوال العلماء",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = accent
            )
            profile.aqwal.take(2).forEach { AqwalStatementCard(it) }
            if (profile.aqwal.size > 2) {
                Text(
                    text = "+${profile.aqwal.size - 2} more evaluation(s) in full profile.",
                    fontSize = 11.sp,
                    color = colors.textMuted
                )
            }
        } else if (!profile.availabilityNote.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = SadaqahColors.SemanticWarning.copy(alpha = 0.1f),
                border = BorderStroke(0.6.dp, SadaqahColors.SemanticWarning.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = profile.availabilityNote,
                    fontSize = 11.sp,
                    lineHeight = 15.5.sp,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(8.dp)
                )
            }
        }
    }
}

@Composable
fun SanadTransmissionConnector(
    phraseArabic: String?,
    lineColor: Color
) {
    val colors = LocalSadaqahColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Canvas(
            modifier = Modifier
                .width(24.dp)
                .height(30.dp)
        ) {
            val cx = size.width / 2f
            drawLine(
                color = lineColor,
                start = Offset(cx, 0f),
                end = Offset(cx, size.height - 6f),
                strokeWidth = 3.5f,
                cap = StrokeCap.Round
            )
            val arrowPath = Path().apply {
                moveTo(cx - 8f, size.height - 13f)
                lineTo(cx, size.height - 2f)
                lineTo(cx + 8f, size.height - 13f)
            }
            drawPath(arrowPath, color = lineColor)
        }

        if (!phraseArabic.isNullOrBlank()) {
            Spacer(modifier = Modifier.width(6.dp))
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Text(
                    text = phraseArabic,
                    fontFamily = NotoNaskhArabicFontFamily,
                    fontSize = 12.sp,
                    color = colors.textSecondary,
                    modifier = Modifier
                        .background(colors.cardIvory, RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
    }
}

fun formatResearchBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    return when {
        mb >= 1.0 -> String.format(Locale.US, "%.2f MB", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.1f KB", kb)
        else -> "$bytes B"
    }
}
