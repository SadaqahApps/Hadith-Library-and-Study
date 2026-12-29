package com.sadaqahapps.hadithlibrary.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sadaqahapps.hadithlibrary.ui.theme.LocalSadaqahColors
import com.sadaqahapps.hadithlibrary.ui.theme.LoraFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.NotoNaskhArabicFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.SadaqahColors

@Composable
fun SectionHeadingWithRosette(
    title: String,
    modifier: Modifier = Modifier,
    trailingAction: (@Composable () -> Unit)? = null
) {
    val colors = LocalSadaqahColors.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IslamicRosetteIcon(size = 20.dp, tint = colors.goldAccent)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = title,
                color = colors.textPrimary,
                fontFamily = LoraFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 18.sp
            )
        }
        if (trailingAction != null) {
            trailingAction()
        }
    }
}

@Composable
fun RosetteDivider(
    modifier: Modifier = Modifier,
    lineColor: Color = LocalSadaqahColors.current.cardBorderGold,
    rosetteColor: Color = LocalSadaqahColors.current.goldAccent
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            thickness = 1.dp,
            color = lineColor.copy(alpha = 0.55f)
        )
        IslamicRosetteIcon(
            modifier = Modifier.padding(horizontal = 10.dp),
            size = 16.dp,
            tint = rosetteColor
        )
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            thickness = 1.dp,
            color = lineColor.copy(alpha = 0.55f)
        )
    }
}

@Composable
fun DuaFooterBanner(modifier: Modifier = Modifier) {
    val colors = LocalSadaqahColors.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = if (colors.isDark) colors.cardIvory else Color(0xFFEBE5CF),
        border = BorderStroke(1.dp, colors.cardBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Canvas(
                modifier = Modifier
                    .width(44.dp)
                    .height(34.dp)
            ) {
                val w = size.width
                val h = size.height
                val dome = Path().apply {
                    moveTo(w * 0.50f, h * 0.14f)
                    cubicTo(w * 0.68f, h * 0.28f, w * 0.72f, h * 0.52f, w * 0.72f, h * 0.90f)
                    lineTo(w * 0.28f, h * 0.90f)
                    cubicTo(w * 0.28f, h * 0.52f, w * 0.32f, h * 0.28f, w * 0.50f, h * 0.14f)
                    close()
                }
                drawPath(dome, color = SadaqahColors.ForestGreen.copy(alpha = 0.85f))
                drawRect(
                    color = SadaqahColors.ForestGreen.copy(alpha = 0.75f),
                    topLeft = Offset(w * 0.12f, h * 0.34f),
                    size = androidx.compose.ui.geometry.Size(w * 0.08f, h * 0.56f)
                )
                drawRect(
                    color = SadaqahColors.ForestGreen.copy(alpha = 0.75f),
                    topLeft = Offset(w * 0.80f, h * 0.44f),
                    size = androidx.compose.ui.geometry.Size(w * 0.08f, h * 0.46f)
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Text(
                text = "May Allah make this knowledge a means of guidance and reward for you.",
                modifier = Modifier.weight(1f),
                color = colors.textPrimary,
                fontFamily = LoraFontFamily,
                fontStyle = FontStyle.Italic,
                fontSize = 12.5.sp,
                lineHeight = 17.sp
            )

            Spacer(modifier = Modifier.width(10.dp))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "آمين",
                    color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen,
                    fontFamily = NotoNaskhArabicFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp
                )
                Text(
                    text = "Ameen",
                    color = colors.textSecondary,
                    fontSize = 10.sp
                )
            }
        }
    }
}

@Composable
fun MosqueWatermarkCanvas(modifier: Modifier = Modifier, tint: Color) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val dome = Path().apply {
            moveTo(w * 0.42f, h * 0.25f)
            cubicTo(w * 0.56f, h * 0.38f, w * 0.62f, h * 0.56f, w * 0.62f, h * 0.95f)
            lineTo(w * 0.22f, h * 0.95f)
            cubicTo(w * 0.22f, h * 0.56f, w * 0.28f, h * 0.38f, w * 0.42f, h * 0.25f)
            close()
        }
        drawPath(dome, color = tint)
        drawRect(
            color = tint,
            topLeft = Offset(w * 0.70f, h * 0.16f),
            size = androidx.compose.ui.geometry.Size(w * 0.08f, h * 0.79f)
        )
        drawPath(
            path = Path().apply {
                moveTo(w * 0.74f, h * 0.04f)
                lineTo(w * 0.80f, h * 0.16f)
                lineTo(w * 0.68f, h * 0.16f)
                close()
            },
            color = tint
        )
        drawCircle(
            color = tint,
            radius = w * 0.12f,
            center = Offset(w * 0.14f, h * 0.84f),
            style = Stroke(width = 2f)
        )
    }
}
