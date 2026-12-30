package com.sadaqahapps.hadithlibrary.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sadaqahapps.hadithlibrary.ui.theme.SadaqahColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun SadaqahCrestLogo(
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    goldColor: Color = SadaqahColors.MutedGold,
    bookFillColor: Color = SadaqahColors.WarmIvory
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height

        val archPath = Path().apply {
            moveTo(w * 0.50f, h * 0.06f)
            cubicTo(w * 0.72f, h * 0.17f, w * 0.88f, h * 0.30f, w * 0.88f, h * 0.48f)
            lineTo(w * 0.88f, h * 0.86f)
            quadraticTo(w * 0.88f, h * 0.94f, w * 0.78f, h * 0.94f)
            lineTo(w * 0.22f, h * 0.94f)
            quadraticTo(w * 0.12f, h * 0.94f, w * 0.12f, h * 0.86f)
            lineTo(w * 0.12f, h * 0.48f)
            cubicTo(w * 0.12f, h * 0.30f, w * 0.28f, h * 0.17f, w * 0.50f, h * 0.06f)
            close()
        }
        drawPath(archPath, color = SadaqahColors.ForestGreenDeep.copy(alpha = 0.85f))
        drawPath(archPath, color = goldColor, style = Stroke(width = w * 0.055f, join = StrokeJoin.Round))

        val domePath = Path().apply {
            moveTo(w * 0.50f, h * 0.24f)
            cubicTo(w * 0.58f, h * 0.30f, w * 0.63f, h * 0.38f, w * 0.63f, h * 0.48f)
            lineTo(w * 0.63f, h * 0.60f)
            lineTo(w * 0.37f, h * 0.60f)
            lineTo(w * 0.37f, h * 0.48f)
            cubicTo(w * 0.37f, h * 0.38f, w * 0.42f, h * 0.30f, w * 0.50f, h * 0.24f)
            close()
        }
        drawPath(domePath, color = goldColor)

        drawRect(
            color = goldColor,
            topLeft = Offset(w * 0.68f, h * 0.36f),
            size = Size(w * 0.06f, h * 0.24f)
        )
        val spirePath = Path().apply {
            moveTo(w * 0.71f, h * 0.27f)
            lineTo(w * 0.75f, h * 0.36f)
            lineTo(w * 0.67f, h * 0.36f)
            close()
        }
        drawPath(spirePath, color = goldColor)

        val leftPage = Path().apply {
            moveTo(w * 0.20f, h * 0.65f)
            quadraticTo(w * 0.35f, h * 0.60f, w * 0.50f, h * 0.67f)
            lineTo(w * 0.50f, h * 0.85f)
            quadraticTo(w * 0.35f, h * 0.79f, w * 0.20f, h * 0.83f)
            close()
        }
        val rightPage = Path().apply {
            moveTo(w * 0.80f, h * 0.65f)
            quadraticTo(w * 0.65f, h * 0.60f, w * 0.50f, h * 0.67f)
            lineTo(w * 0.50f, h * 0.85f)
            quadraticTo(w * 0.65f, h * 0.79f, w * 0.80f, h * 0.83f)
            close()
        }
        drawPath(leftPage, color = bookFillColor)
        drawPath(rightPage, color = bookFillColor.copy(alpha = 0.90f))
        drawLine(
            color = goldColor,
            start = Offset(w * 0.50f, h * 0.67f),
            end = Offset(w * 0.50f, h * 0.86f),
            strokeWidth = w * 0.03f
        )
    }
}

@Composable
fun IslamicRosetteIcon(
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    tint: Color = SadaqahColors.AntiqueGold
) {
    Canvas(modifier = modifier.size(size)) {
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val r = this.size.minDimension * 0.44f
        val innerR = r * 0.45f

        val starPath = Path()
        val points = 8
        for (i in 0 until points * 2) {
            val angle = (i * PI / points) - PI / 2.0
            val rad = if (i % 2 == 0) r else innerR
            val x = cx + (cos(angle) * rad).toFloat()
            val y = cy + (sin(angle) * rad).toFloat()
            if (i == 0) starPath.moveTo(x, y) else starPath.lineTo(x, y)
        }
        starPath.close()
        drawPath(starPath, color = tint)
        drawCircle(color = SadaqahColors.WarmIvory, radius = r * 0.22f, center = Offset(cx, cy))
        drawCircle(color = tint, radius = r * 0.12f, center = Offset(cx, cy))
    }
}

@Composable
fun OpenBookDuotoneIcon(
    modifier: Modifier = Modifier,
    size: Dp = 26.dp,
    primaryColor: Color = SadaqahColors.MutedGold,
    accentColor: Color = SadaqahColors.WarmIvory
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val left = Path().apply {
            moveTo(w * 0.10f, h * 0.24f)
            quadraticTo(w * 0.30f, h * 0.16f, w * 0.48f, h * 0.26f)
            lineTo(w * 0.48f, h * 0.80f)
            quadraticTo(w * 0.30f, h * 0.72f, w * 0.10f, h * 0.78f)
            close()
        }
        val right = Path().apply {
            moveTo(w * 0.90f, h * 0.24f)
            quadraticTo(w * 0.70f, h * 0.16f, w * 0.52f, h * 0.26f)
            lineTo(w * 0.52f, h * 0.80f)
            quadraticTo(w * 0.70f, h * 0.72f, w * 0.90f, h * 0.78f)
            close()
        }
        drawPath(left, color = primaryColor)
        drawPath(right, color = primaryColor.copy(alpha = 0.82f))
        drawLine(accentColor, Offset(w * 0.18f, h * 0.40f), Offset(w * 0.40f, h * 0.43f), strokeWidth = w * 0.045f, cap = StrokeCap.Round)
        drawLine(accentColor, Offset(w * 0.18f, h * 0.54f), Offset(w * 0.40f, h * 0.57f), strokeWidth = w * 0.045f, cap = StrokeCap.Round)
        drawLine(accentColor, Offset(w * 0.60f, h * 0.43f), Offset(w * 0.82f, h * 0.40f), strokeWidth = w * 0.045f, cap = StrokeCap.Round)
        drawLine(accentColor, Offset(w * 0.60f, h * 0.57f), Offset(w * 0.82f, h * 0.54f), strokeWidth = w * 0.045f, cap = StrokeCap.Round)
    }
}

@Composable
fun StackedBooksIcon(
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    tint: Color = SadaqahColors.ForestGreen
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        for (i in 0..2) {
            val top = h * (0.18f + i * 0.22f)
            val left = w * (0.14f + i * 0.04f)
            val width = w * 0.68f
            val height = h * 0.18f
            drawRoundRect(
                color = tint.copy(alpha = 1f - i * 0.15f),
                topLeft = Offset(left, top),
                size = Size(width, height),
                cornerRadius = CornerRadius(w * 0.06f, w * 0.06f)
            )
            drawLine(
                color = SadaqahColors.WarmIvory,
                start = Offset(left + w * 0.08f, top + height * 0.5f),
                end = Offset(left + width - w * 0.08f, top + height * 0.5f),
                strokeWidth = h * 0.03f,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
fun BookmarkDuotoneIcon(
    modifier: Modifier = Modifier,
    size: Dp = 26.dp,
    tint: Color = SadaqahColors.ForestGreen
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.26f, h * 0.14f)
            lineTo(w * 0.74f, h * 0.14f)
            quadraticTo(w * 0.78f, h * 0.14f, w * 0.78f, h * 0.20f)
            lineTo(w * 0.78f, h * 0.88f)
            lineTo(w * 0.50f, h * 0.70f)
            lineTo(w * 0.22f, h * 0.88f)
            lineTo(w * 0.22f, h * 0.20f)
            quadraticTo(w * 0.22f, h * 0.14f, w * 0.26f, h * 0.14f)
            close()
        }
        drawPath(path, color = tint)
        drawLine(
            color = SadaqahColors.MutedGold,
            start = Offset(w * 0.34f, h * 0.30f),
            end = Offset(w * 0.66f, h * 0.30f),
            strokeWidth = h * 0.055f,
            cap = StrokeCap.Round
        )
    }
}

@Composable
fun FolderDuotoneIcon(
    modifier: Modifier = Modifier,
    size: Dp = 26.dp,
    tint: Color = SadaqahColors.ForestGreen
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val tab = Path().apply {
            moveTo(w * 0.12f, h * 0.24f)
            quadraticTo(w * 0.12f, h * 0.18f, w * 0.18f, h * 0.18f)
            lineTo(w * 0.42f, h * 0.18f)
            lineTo(w * 0.50f, h * 0.28f)
            lineTo(w * 0.86f, h * 0.28f)
            quadraticTo(w * 0.90f, h * 0.28f, w * 0.90f, h * 0.34f)
            lineTo(w * 0.90f, h * 0.78f)
            quadraticTo(w * 0.90f, h * 0.84f, w * 0.84f, h * 0.84f)
            lineTo(w * 0.18f, h * 0.84f)
            quadraticTo(w * 0.12f, h * 0.84f, w * 0.12f, h * 0.78f)
            close()
        }
        drawPath(tab, color = tint)
        drawRoundRect(
            color = SadaqahColors.MutedGold.copy(alpha = 0.85f),
            topLeft = Offset(w * 0.18f, h * 0.38f),
            size = Size(w * 0.64f, h * 0.06f),
            cornerRadius = CornerRadius(w * 0.03f, w * 0.03f)
        )
    }
}

@Composable
fun MemoriseMindIcon(
    modifier: Modifier = Modifier,
    size: Dp = 26.dp,
    tint: Color = SadaqahColors.ForestGreen
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        drawCircle(
            color = tint,
            radius = w * 0.30f,
            center = Offset(w * 0.48f, h * 0.44f)
        )
        val neck = Path().apply {
            moveTo(w * 0.34f, h * 0.64f)
            lineTo(w * 0.62f, h * 0.64f)
            lineTo(w * 0.66f, h * 0.86f)
            lineTo(w * 0.30f, h * 0.86f)
            close()
        }
        drawPath(neck, color = tint)
        drawCircle(color = SadaqahColors.WarmIvory, radius = w * 0.08f, center = Offset(w * 0.44f, h * 0.38f))
        drawCircle(color = SadaqahColors.MutedGold, radius = w * 0.06f, center = Offset(w * 0.56f, h * 0.48f))
    }
}

@Composable
fun QuizRosetteIcon(
    modifier: Modifier = Modifier,
    size: Dp = 26.dp,
    tint: Color = SadaqahColors.ForestGreen
) {
    Canvas(modifier = modifier.size(size)) {
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val r = this.size.minDimension * 0.43f
        val inner = r * 0.72f
        val path = Path()
        for (i in 0 until 16) {
            val angle = (i * PI / 8.0)
            val rad = if (i % 2 == 0) r else inner
            val x = cx + (cos(angle) * rad).toFloat()
            val y = cy + (sin(angle) * rad).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        drawPath(path, color = tint)
        drawArc(
            color = SadaqahColors.WarmIvory,
            startAngle = 190f,
            sweepAngle = 210f,
            useCenter = false,
            topLeft = Offset(cx - r * 0.25f, cy - r * 0.35f),
            size = Size(r * 0.50f, r * 0.42f),
            style = Stroke(width = r * 0.14f, cap = StrokeCap.Round)
        )
        drawCircle(
            color = SadaqahColors.MutedGold,
            radius = r * 0.09f,
            center = Offset(cx, cy + r * 0.30f)
        )
    }
}

@Composable
fun HomeArchitectureIcon(
    modifier: Modifier = Modifier,
    size: Dp = 22.dp,
    tint: Color
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.50f, h * 0.14f)
            lineTo(w * 0.88f, h * 0.48f)
            lineTo(w * 0.76f, h * 0.48f)
            lineTo(w * 0.76f, h * 0.86f)
            lineTo(w * 0.58f, h * 0.86f)
            lineTo(w * 0.58f, h * 0.62f)
            lineTo(w * 0.42f, h * 0.62f)
            lineTo(w * 0.42f, h * 0.86f)
            lineTo(w * 0.24f, h * 0.86f)
            lineTo(w * 0.24f, h * 0.48f)
            lineTo(w * 0.12f, h * 0.48f)
            close()
        }
        drawPath(path, color = tint)
    }
}

@Composable
fun ProgressDomeIcon(
    modifier: Modifier = Modifier,
    size: Dp = 22.dp,
    tint: Color
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        drawRoundRect(tint, Offset(w * 0.16f, h * 0.56f), Size(w * 0.16f, h * 0.28f), CornerRadius(w * 0.04f))
        drawRoundRect(tint, Offset(w * 0.42f, h * 0.36f), Size(w * 0.16f, h * 0.48f), CornerRadius(w * 0.04f))
        drawRoundRect(tint, Offset(w * 0.68f, h * 0.20f), Size(w * 0.16f, h * 0.64f), CornerRadius(w * 0.04f))
    }
}

@Composable
fun MoreDotsIcon(
    modifier: Modifier = Modifier,
    size: Dp = 22.dp,
    tint: Color
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val r = w * 0.10f
        drawCircle(tint, r, Offset(w * 0.24f, h * 0.32f))
        drawCircle(tint, r, Offset(w * 0.52f, h * 0.32f))
        drawCircle(tint, r, Offset(w * 0.80f, h * 0.32f))
        drawCircle(tint, r, Offset(w * 0.24f, h * 0.68f))
        drawCircle(tint, r, Offset(w * 0.52f, h * 0.68f))
        drawCircle(tint, r, Offset(w * 0.80f, h * 0.68f))
    }
}

@Composable
fun AcademicStudiesIcon(
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    tint: Color = SadaqahColors.ForestGreen,
    accent: Color = SadaqahColors.MutedGold
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        // Scholarly pointed arch framing an open manuscript & astrolabe star
        val arch = Path().apply {
            moveTo(w * 0.50f, h * 0.08f)
            cubicTo(w * 0.72f, h * 0.18f, w * 0.86f, h * 0.34f, w * 0.86f, h * 0.52f)
            lineTo(w * 0.86f, h * 0.88f)
            lineTo(w * 0.14f, h * 0.88f)
            lineTo(w * 0.14f, h * 0.52f)
            cubicTo(w * 0.14f, h * 0.34f, w * 0.28f, h * 0.18f, w * 0.50f, h * 0.08f)
            close()
        }
        drawPath(arch, color = tint)
        drawCircle(color = accent, radius = w * 0.11f, center = Offset(w * 0.50f, h * 0.36f))
        // Open book pages inside lower arch
        val leftPage = Path().apply {
            moveTo(w * 0.26f, h * 0.58f)
            quadraticTo(w * 0.38f, h * 0.54f, w * 0.49f, h * 0.61f)
            lineTo(w * 0.49f, h * 0.78f)
            quadraticTo(w * 0.38f, h * 0.73f, w * 0.26f, h * 0.77f)
            close()
        }
        val rightPage = Path().apply {
            moveTo(w * 0.74f, h * 0.58f)
            quadraticTo(w * 0.62f, h * 0.54f, w * 0.51f, h * 0.61f)
            lineTo(w * 0.51f, h * 0.78f)
            quadraticTo(w * 0.62f, h * 0.73f, w * 0.74f, h * 0.77f)
            close()
        }
        drawPath(leftPage, color = SadaqahColors.WarmIvory)
        drawPath(rightPage, color = SadaqahColors.WarmIvory.copy(alpha = 0.88f))
    }
}

@Composable
fun DatabaseStackIcon(
    modifier: Modifier = Modifier,
    size: Dp = 26.dp,
    tint: Color = SadaqahColors.ForestGreen,
    accent: Color = SadaqahColors.MutedGold
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val rx = w * 0.14f
        val ry = h * 0.10f
        drawRoundRect(tint, Offset(w * 0.14f, h * 0.16f), Size(w * 0.72f, h * 0.19f), CornerRadius(rx, ry))
        drawRoundRect(tint.copy(alpha = 0.85f), Offset(w * 0.14f, h * 0.41f), Size(w * 0.72f, h * 0.19f), CornerRadius(rx, ry))
        drawRoundRect(tint.copy(alpha = 0.72f), Offset(w * 0.14f, h * 0.66f), Size(w * 0.72f, h * 0.19f), CornerRadius(rx, ry))
        drawCircle(accent, radius = w * 0.055f, center = Offset(w * 0.28f, h * 0.255f))
        drawCircle(accent, radius = w * 0.055f, center = Offset(w * 0.28f, h * 0.505f))
        drawCircle(accent, radius = w * 0.055f, center = Offset(w * 0.28f, h * 0.755f))
        drawLine(SadaqahColors.WarmIvory, Offset(w * 0.42f, h * 0.255f), Offset(w * 0.74f, h * 0.255f), strokeWidth = h * 0.04f, cap = StrokeCap.Round)
        drawLine(SadaqahColors.WarmIvory, Offset(w * 0.42f, h * 0.505f), Offset(w * 0.74f, h * 0.505f), strokeWidth = h * 0.04f, cap = StrokeCap.Round)
        drawLine(SadaqahColors.WarmIvory, Offset(w * 0.42f, h * 0.755f), Offset(w * 0.74f, h * 0.755f), strokeWidth = h * 0.04f, cap = StrokeCap.Round)
    }
}

@Composable
fun SanadChainIcon(
    modifier: Modifier = Modifier,
    size: Dp = 26.dp,
    tint: Color = SadaqahColors.ForestGreen,
    accent: Color = SadaqahColors.MutedGold
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w * 0.50f
        drawLine(accent, Offset(cx, h * 0.24f), Offset(cx, h * 0.76f), strokeWidth = w * 0.08f, cap = StrokeCap.Round)
        drawRoundRect(tint, Offset(w * 0.22f, h * 0.10f), Size(w * 0.56f, h * 0.18f), CornerRadius(w * 0.07f))
        drawRoundRect(tint.copy(alpha = 0.82f), Offset(w * 0.22f, h * 0.41f), Size(w * 0.56f, h * 0.18f), CornerRadius(w * 0.07f))
        drawRoundRect(tint.copy(alpha = 0.68f), Offset(w * 0.22f, h * 0.72f), Size(w * 0.56f, h * 0.18f), CornerRadius(w * 0.07f))
    }
}

