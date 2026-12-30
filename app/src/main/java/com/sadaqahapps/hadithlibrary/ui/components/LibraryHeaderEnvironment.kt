package com.sadaqahapps.hadithlibrary.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sadaqahapps.hadithlibrary.R
import com.sadaqahapps.hadithlibrary.ui.theme.LocalSadaqahColors
import com.sadaqahapps.hadithlibrary.ui.theme.LoraFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.SadaqahColors
import com.sadaqahapps.hadithlibrary.ui.theme.TaglineTextStyle

@Composable
fun LibraryHeroEnvironment(
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
    hadithOfTheDayContent: @Composable () -> Unit
) {
    val colors = LocalSadaqahColors.current

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val photoShowcaseSpacer = when {
            maxWidth < 380.dp -> 190.dp
            maxWidth < 600.dp -> (maxWidth * 0.52f).coerceIn(200.dp, 240.dp)
            else -> (maxWidth * 0.31f).coerceIn(235.dp, 270.dp)
        }

        Layout(
            modifier = Modifier.fillMaxWidth(),
            content = {
                // Child 0: Full-bleed natural hero library photograph with brand header & gold trim edge
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Image(
                            painter = painterResource(id = R.drawable.library_backdrop),
                            contentDescription = "Traditional Islamic library with Andalusian arch and mosque courtyard view",
                            contentScale = ContentScale.Crop,
                            alignment = BiasAlignment(horizontalBias = 0.34f, verticalBias = -0.08f),
                            modifier = Modifier.matchParentSize()
                        )

                        // Subtle top-only vignette solely for brand header legibility while keeping natural photo colours intact
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .background(
                                    Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0.0f to Color.Black.copy(alpha = 0.42f),
                                            0.24f to Color.Black.copy(alpha = 0.16f),
                                            0.38f to Color.Transparent,
                                            1.0f to Color.Transparent
                                        )
                                    )
                                )
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    SadaqahCrestLogo(size = 46.dp)
                                    Spacer(modifier = Modifier.width(12.dp))
                                    val headerShadow = Shadow(
                                        color = Color.Black.copy(alpha = 0.55f),
                                        offset = Offset(0f, 1.5f),
                                        blurRadius = 6f
                                    )
                                    Column {
                                        Text(
                                            text = "SadaqahApps",
                                            color = SadaqahColors.MutedGold,
                                            fontFamily = LoraFontFamily,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 14.sp,
                                            style = TextStyle(shadow = headerShadow)
                                        )
                                        Text(
                                            text = "Hadith Library",
                                            color = SadaqahColors.WarmIvory,
                                            fontFamily = LoraFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 23.sp,
                                            lineHeight = 26.sp,
                                            style = TextStyle(shadow = headerShadow)
                                        )
                                        Text(
                                            text = "Learn • Reflect • Live by the Sunnah",
                                            style = TaglineTextStyle.copy(shadow = headerShadow),
                                            color = SadaqahColors.WarmIvory.copy(alpha = 0.92f)
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = onSettingsClick,
                                    modifier = Modifier.testTag("home_settings_button")
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = SadaqahColors.ForestGreenDeep.copy(alpha = 0.85f),
                                        border = BorderStroke(1.dp, SadaqahColors.WarmIvory.copy(alpha = 0.72f)),
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.Settings,
                                                contentDescription = "Settings",
                                                tint = SadaqahColors.WarmIvory,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(photoShowcaseSpacer))
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.5.dp)
                            .background(colors.cardBorderGold)
                    )
                }

                // Child 1: Hadith of the Day section whose top pill straddles the bottom edge of the photograph
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 840.dp)
                        .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
                ) {
                    hadithOfTheDayContent()
                }
            }
        ) { measurables, constraints ->
            val heroPlaceable = measurables[0].measure(constraints)
            val cardConstraints = constraints.copy(minWidth = 0, minHeight = 0)
            val cardPlaceable = measurables[1].measure(cardConstraints)

            // 42.dp places the entire green "Hadith of the Day" pill cleanly on top of the photograph
            // while tucking the top rounded edge of the card onto the lower border of the picture.
            val pillOverlapPx = 42.dp.roundToPx().coerceAtMost(heroPlaceable.height / 3)
            val totalHeight = (heroPlaceable.height + cardPlaceable.height - pillOverlapPx)
                .coerceAtLeast(heroPlaceable.height)

            layout(constraints.maxWidth, totalHeight) {
                heroPlaceable.placeRelative(0, 0)
                val cardX = (constraints.maxWidth - cardPlaceable.width) / 2
                cardPlaceable.placeRelative(cardX, heroPlaceable.height - pillOverlapPx)
            }
        }
    }
}
