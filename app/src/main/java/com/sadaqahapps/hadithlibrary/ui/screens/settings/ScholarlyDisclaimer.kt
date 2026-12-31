package com.sadaqahapps.hadithlibrary.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.sadaqahapps.hadithlibrary.ui.theme.LocalSadaqahColors
import com.sadaqahapps.hadithlibrary.ui.theme.LoraFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.NotoNaskhArabicFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.SadaqahColors

object ScholarlyDisclaimerContent {
    const val TITLE_EN = "Scholarly & Research Disclaimer"
    const val TITLE_AR = "تنبيه علمي ومنهجي"
    val BULLETS = listOf(
        "Primary & Reference Sources Only: Hadith texts, isnād chains, and classical Rijāl passages are reproduced from cited editions without inventing Arabic text, narrator IDs, or scholarly verdicts.",
        "Source-Attributed Classical Biographies: Classical Rijāl entries from Ibn Saʿd’s Kitāb al-Ṭabaqāt al-Kabīr Vol. 5 (Wellcome Collection Public Domain Mark 1.0) are presented with exact volume, printed page, and digital scan citations. Unresolved narrator identities, conflicting historical dates, or incomplete passages are noted on affected records.",
        "Rights Clearance ≠ Historical Accuracy: Open-access redistribution clearance (PDM 1.0) covers legal distribution only and never guarantees historical soundness or resolved narrator identity.",
        "Preserved Disagreements & Ambiguity: Individual scholar/critic statements (Aqwāl / Jarḥ wa-Taʿdīl) are displayed under each critic’s attribution without averaging grades. Ambiguous homonyms and unmatched entries remain unlinked.",
        "Research Aid Only: Always verify chains, attributions, and legal/theological rulings with authoritative printed editions and qualified scholars."
    )
}

@Composable
fun FirstLaunchScholarlyDisclaimerDialog(
    onAcknowledge: () -> Unit
) {
    val colors = LocalSadaqahColors.current
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colors.cardIvory,
            border = BorderStroke(1.4.dp, SadaqahColors.MutedGold),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .widthIn(max = 580.dp)
                .heightIn(max = 660.dp)
                .testTag("scholarly_disclaimer_dialog")
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = ScholarlyDisclaimerContent.TITLE_EN,
                        fontFamily = LoraFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 19.sp,
                        color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
                    )
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        Text(
                            text = ScholarlyDisclaimerContent.TITLE_AR,
                            fontFamily = NotoNaskhArabicFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = colors.arabicText,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                HorizontalDivider(color = colors.cardBorder.copy(alpha = 0.7f))

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ScholarlyDisclaimerContent.BULLETS.forEach { bullet ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = "•",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = SadaqahColors.MutedGold
                            )
                            Text(
                                text = bullet,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = colors.textPrimary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                Button(
                    onClick = onAcknowledge,
                    colors = ButtonDefaults.buttonColors(containerColor = SadaqahColors.ForestGreen),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("acknowledge_scholarly_disclaimer_button")
                ) {
                    Text(
                        text = "I Acknowledge & Continue",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = SadaqahColors.WarmIvory
                    )
                }
            }
        }
    }
}

@Composable
fun ScholarlyDisclaimerCard(
    modifier: Modifier = Modifier
) {
    val colors = LocalSadaqahColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.cardIvory,
        border = BorderStroke(1.dp, colors.cardBorderGold),
        modifier = modifier
            .fillMaxWidth()
            .testTag("about_scholarly_disclaimer_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = ScholarlyDisclaimerContent.TITLE_EN,
                fontFamily = LoraFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
            )
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Text(
                    text = ScholarlyDisclaimerContent.TITLE_AR,
                    fontFamily = NotoNaskhArabicFontFamily,
                    fontSize = 13.5.sp,
                    color = colors.arabicText,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            ScholarlyDisclaimerContent.BULLETS.forEach { bullet ->
                Text(
                    text = "• $bullet",
                    fontSize = 12.5.sp,
                    lineHeight = 18.5.sp,
                    color = colors.textSecondary
                )
            }
        }
    }
}
