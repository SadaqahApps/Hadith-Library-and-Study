package com.sadaqahapps.hadithlibrary.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sadaqahapps.hadithlibrary.R
import com.sadaqahapps.hadithlibrary.ui.theme.LoraFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.SadaqahColors
import com.sadaqahapps.hadithlibrary.ui.theme.TaglineTextStyle

@Composable
fun LibraryHeroEnvironment(
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onSearchSubmit: () -> Unit,
    onAdvancedFilterClick: () -> Unit,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
    hadithOfTheDayContent: @Composable () -> Unit
) {
    Box(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(332.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.library_backdrop),
                contentDescription = "Traditional Islamic library with Andalusian mosque window",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                SadaqahColors.ForestGreenDeep.copy(alpha = 0.88f),
                                SadaqahColors.ForestGreen.copy(alpha = 0.54f),
                                Color.Transparent
                            )
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                SadaqahColors.ForestGreenDeep.copy(alpha = 0.42f),
                                Color.Transparent,
                                SadaqahColors.DarkWood.copy(alpha = 0.40f)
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
                        Column {
                            Text(
                                text = "SadaqahApps",
                                color = SadaqahColors.MutedGold,
                                fontFamily = LoraFontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.sp
                            )
                            Text(
                                text = "Hadith Library",
                                color = SadaqahColors.WarmIvory,
                                fontFamily = LoraFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 23.sp,
                                lineHeight = 26.sp
                            )
                            Text(
                                text = "Learn • Reflect • Live by the Sunnah",
                                style = TaglineTextStyle,
                                color = SadaqahColors.WarmIvory.copy(alpha = 0.86f)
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
                            border = BorderStroke(1.dp, SadaqahColors.WarmIvory.copy(alpha = 0.65f)),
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

                Spacer(modifier = Modifier.height(14.dp))

                LibrarySearchField(
                    query = searchQuery,
                    onQueryChange = onSearchQueryChange,
                    onSubmit = onSearchSubmit,
                    onFilterClick = onAdvancedFilterClick
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 192.dp, start = 16.dp, end = 16.dp, bottom = 10.dp)
        ) {
            hadithOfTheDayContent()
        }
    }
}

@Composable
private fun LibrarySearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onFilterClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
        shape = RoundedCornerShape(24.dp),
        color = SadaqahColors.WarmIvory,
        border = BorderStroke(1.dp, SadaqahColors.CardBorderGold),
        shadowElevation = 4.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onSubmit,
                modifier = Modifier.testTag("home_search_submit_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Search",
                    tint = SadaqahColors.ForestGreen,
                    modifier = Modifier.size(20.dp)
                )
            }
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = "Search hadith, phrase, narrator or reference...",
                        color = SadaqahColors.InkMuted,
                        fontSize = 13.5.sp,
                        maxLines = 1
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        color = SadaqahColors.InkPrimary,
                        fontSize = 14.sp
                    ),
                    cursorBrush = SolidColor(SadaqahColors.ForestGreen),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_search_input")
                )
            }
            IconButton(
                onClick = onFilterClick,
                modifier = Modifier.testTag("home_filter_button")
            ) {
                Canvas(
                    modifier = Modifier
                        .size(20.dp)
                        .padding(2.dp)
                ) {
                    val w = size.width
                    val h = size.height
                    val funnel = Path().apply {
                        moveTo(w * 0.1f, h * 0.15f)
                        lineTo(w * 0.9f, h * 0.15f)
                        lineTo(w * 0.58f, h * 0.54f)
                        lineTo(w * 0.58f, h * 0.90f)
                        lineTo(w * 0.42f, h * 0.80f)
                        lineTo(w * 0.42f, h * 0.54f)
                        close()
                    }
                    drawPath(funnel, color = SadaqahColors.ForestGreen)
                }
            }
        }
    }
}

@Composable
private fun TraditionalLibraryArchitecturalCanvas(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF473322),
                    Color(0xFF6B533B),
                    Color(0xFF392518)
                )
            )
        )

        val archCenterX = w * 0.72f
        val archTopY = h * 0.08f
        val archWidth = w * 0.39f
        val archBottomY = h * 0.80f

        drawRect(
            color = Color(0xFF9F886A).copy(alpha = 0.25f),
            topLeft = Offset(archCenterX - archWidth * 0.60f, archTopY - 10f),
            size = Size(archWidth * 1.20f, archBottomY - archTopY + 12f)
        )

        val archPath = Path().apply {
            moveTo(archCenterX, archTopY)
            cubicTo(
                archCenterX + archWidth * 0.46f, archTopY + h * 0.08f,
                archCenterX + archWidth * 0.56f, archTopY + h * 0.26f,
                archCenterX + archWidth * 0.45f, archTopY + h * 0.42f
            )
            lineTo(archCenterX + archWidth * 0.41f, archBottomY)
            lineTo(archCenterX - archWidth * 0.41f, archBottomY)
            lineTo(archCenterX - archWidth * 0.45f, archTopY + h * 0.42f)
            cubicTo(
                archCenterX - archWidth * 0.56f, archTopY + h * 0.26f,
                archCenterX - archWidth * 0.46f, archTopY + h * 0.08f,
                archCenterX, archTopY
            )
            close()
        }

        drawPath(
            path = archPath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFFD5DFDE),
                    Color(0xFFF6E3C3),
                    Color(0xFFE7C491)
                ),
                startY = archTopY,
                endY = archBottomY
            )
        )

        drawPath(path = archPath, color = Color(0xFFC5AF8C), style = Stroke(width = 14f))
        drawPath(path = archPath, color = Color(0xFF5D4630), style = Stroke(width = 3f))
    }
}
