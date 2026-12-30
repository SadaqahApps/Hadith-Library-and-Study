package com.sadaqahapps.hadithlibrary.ui.screens.advanced

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sadaqahapps.hadithlibrary.ui.theme.LocalSadaqahColors
import com.sadaqahapps.hadithlibrary.ui.theme.LoraFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.NotoNaskhArabicFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.SadaqahColors

data class GlossaryEntry(
    val key: String,
    val termEnglish: String,
    val termArabic: String,
    val shortDefinition: String
)

object HadithGlossary {
    val entries: List<GlossaryEntry> = listOf(
        GlossaryEntry(
            key = "hadith",
            termEnglish = "Hadith",
            termArabic = "حديث",
            shortDefinition = "A reported saying, action, or approval attributed to the Prophet ﷺ, composed of a chain of narration (isnad) and a text (matn)."
        ),
        GlossaryEntry(
            key = "isnad",
            termEnglish = "Isnad",
            termArabic = "إسناد",
            shortDefinition = "The act and sequence of attributing a report back through each narrator who passed it on, connecting the compiler to the Prophet ﷺ."
        ),
        GlossaryEntry(
            key = "sanad",
            termEnglish = "Sanad",
            termArabic = "سند",
            shortDefinition = "The actual chain of named narrators recorded for a specific narration. One hadith can have several different sanads."
        ),
        GlossaryEntry(
            key = "rawi",
            termEnglish = "Rawi (pl. Ruwāt)",
            termArabic = "راوي / رواة",
            shortDefinition = "An individual narrator who transmitted a hadith within a sanad chain. Scholars study each narrator's memory, honesty, and teachers."
        ),
        GlossaryEntry(
            key = "kunyah",
            termEnglish = "Kunyah",
            termArabic = "كنية",
            shortDefinition = "An honorific or patronymic name beginning with Abū (father of) or Umm (mother of), used to distinguish narrators who share a first name."
        ),
        GlossaryEntry(
            key = "jarh_wa_tadil",
            termEnglish = "Jarḥ wa Taʿdīl",
            termArabic = "الجرح والتعديل",
            shortDefinition = "The classical science of narrator criticism and endorsement — examining scholarly evidence for a narrator's reliability and precision."
        ),
        GlossaryEntry(
            key = "aqwal",
            termEnglish = "Aqwāl",
            termArabic = "أقوال العلماء",
            shortDefinition = "Individual statements made by hadith critics evaluating a specific narrator. Keeping each critic's exact wording separate preserves accuracy."
        ),
        GlossaryEntry(
            key = "tabaqah",
            termEnglish = "Ṭabaqah",
            termArabic = "طبقة",
            shortDefinition = "A narrator's historical generation or peer group (for example, Companions, senior Followers, or junior Followers)."
        )
    )

    fun findByKey(key: String): GlossaryEntry? = entries.firstOrNull { it.key == key }
}

@Composable
fun TermHelpChip(
    label: String,
    termKey: String,
    modifier: Modifier = Modifier
) {
    val colors = LocalSadaqahColors.current
    var showDialog by remember { mutableStateOf(false) }
    val entry = remember(termKey) { HadithGlossary.findByKey(termKey) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (colors.isDark) colors.collectionPrimary.copy(alpha = 0.25f) else SadaqahColors.SageSurface,
        border = BorderStroke(0.8.dp, colors.cardBorder),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .testTag("glossary_chip_$termKey")
            .clickable(enabled = entry != null) { showDialog = true }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = "Explain $label",
                tint = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
            )
        }
    }

    if (showDialog && entry != null) {
        GlossaryTermDialog(entry = entry, onDismiss = { showDialog = false })
    }
}

@Composable
fun GlossaryTermDialog(
    entry: GlossaryEntry,
    onDismiss: () -> Unit
) {
    val colors = LocalSadaqahColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = entry.termEnglish,
                    fontFamily = LoraFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = colors.textPrimary
                )
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Text(
                        text = entry.termArabic,
                        fontFamily = NotoNaskhArabicFontFamily,
                        fontSize = 14.5.sp,
                        color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
                    )
                }
            }
        },
        text = {
            Text(
                text = entry.shortDefinition,
                fontSize = 13.5.sp,
                lineHeight = 20.sp,
                color = colors.textSecondary
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Got it", color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen)
            }
        }
    )
}

@Composable
fun FullGlossaryDialog(onDismiss: () -> Unit) {
    val colors = LocalSadaqahColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Key Hadith Terms",
                    fontFamily = LoraFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
                Text(
                    text = "Quick plain-English guide for beginners",
                    fontSize = 12.sp,
                    color = colors.textSecondary
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HadithGlossary.entries.forEachIndexed { idx, entry ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = entry.termEnglish,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.5.sp,
                                color = colors.textPrimary
                            )
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                                Text(
                                    text = entry.termArabic,
                                    fontFamily = NotoNaskhArabicFontFamily,
                                    fontSize = 13.sp,
                                    color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
                                )
                            }
                        }
                        Text(
                            text = entry.shortDefinition,
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                            color = colors.textSecondary
                        )
                    }
                    if (idx < HadithGlossary.entries.lastIndex) {
                        HorizontalDivider(color = colors.cardBorder.copy(alpha = 0.6f))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen)
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GlossaryExpandableCard(modifier: Modifier = Modifier) {
    val colors = LocalSadaqahColors.current
    var expanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.cardIvory,
        border = BorderStroke(1.dp, colors.cardBorder),
        modifier = modifier
            .fillMaxWidth()
            .testTag("advanced_glossary_card")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = "Hadith terms glossary",
                    tint = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "New to Hadith Studies? Key Terms",
                        fontFamily = LoraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "Plain-English guide to isnad, sanad, rawi, aqwal & more",
                        fontSize = 12.sp,
                        color = colors.textSecondary
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = if (expanded) "Collapse glossary" else "Expand glossary",
                    tint = colors.textSecondary
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider(color = colors.cardBorder.copy(alpha = 0.65f))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        HadithGlossary.entries.forEach { entry ->
                            TermHelpChip(label = entry.termEnglish, termKey = entry.key)
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    HadithGlossary.entries.forEach { entry ->
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = entry.termEnglish,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    color = colors.textPrimary
                                )
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                                    Text(
                                        text = entry.termArabic,
                                        fontFamily = NotoNaskhArabicFontFamily,
                                        fontSize = 12.5.sp,
                                        color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
                                    )
                                }
                            }
                            Text(
                                text = entry.shortDefinition,
                                fontSize = 12.sp,
                                lineHeight = 17.5.sp,
                                color = colors.textSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}
