package com.thepsychof.esper.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object EsperColors {
    val Background = Color(0xFF07040F)
    val BackgroundElevated = Color(0xFF0E0A1D)
    val Surface = Color(0xFF130D26)
    val SurfaceHigh = Color(0xFF1D1438)
    val Cyan = Color(0xFF00F0FF)
    val Violet = Color(0xFF9B4DFF)
    val Magenta = Color(0xFFFF2BD6)
    val Text = Color(0xFFEAF6FF)
    val Muted = Color(0xFF8F8BB8)
    val Error = Color(0xFFFF5470)
    val Warning = Color(0xFFFFC857)
    val WarningOnLight = Color(0xFF8A5700)
}

/** The HUD signature: two opposite corners cut. */
val EsperHudShape = CutCornerShape(topStart = 16.dp, bottomEnd = 16.dp)

object EsperGlass {
    val Fill: Brush = Brush.verticalGradient(
        listOf(Color(0xB31A1038), Color(0xD90B0718)),
    )

    /** Neon at two corners, nearly invisible between them. */
    val Edge: Brush = Brush.linearGradient(
        0f to EsperColors.Cyan.copy(alpha = 0.75f),
        0.25f to EsperColors.Cyan.copy(alpha = 0.08f),
        0.75f to EsperColors.Magenta.copy(alpha = 0.08f),
        1f to EsperColors.Magenta.copy(alpha = 0.75f),
    )
    val Accent: Brush = Brush.horizontalGradient(
        listOf(EsperColors.Magenta, EsperColors.Cyan),
    )
    val Menu = Color(0xFA100A22)
}

/** A HUD panel. The shape argument is ignored so every panel matches. */
@Suppress("UNUSED_PARAMETER")
fun Modifier.esperGlass(shape: Shape = EsperHudShape): Modifier =
    clip(EsperHudShape)
        .background(EsperGlass.Fill)
        .border(1.dp, EsperGlass.Edge, EsperHudShape)

/** Synthwave backdrop: a neon horizon over a perspective grid. */
fun Modifier.esperBackdrop(): Modifier = drawWithCache {
    val w = size.width
    val h = size.height

    val base = Brush.verticalGradient(
        0f to Color(0xFF0B0719),
        0.5f to EsperColors.Background,
        1f to Color(0xFF0D0518),
        startY = 0f,
        endY = h,
    )

    fun glow(color: Color, alpha: Float, x: Float, y: Float, radius: Float) =
        Brush.radialGradient(
            0f to color.copy(alpha = alpha),
            0.5f to color.copy(alpha = alpha * 0.35f),
            1f to Color.Transparent,
            center = Offset(x, y),
            radius = radius,
        )

    val cyan = glow(EsperColors.Cyan, 0.09f, 0f, 0f, w * 0.9f)
    val violet = glow(EsperColors.Violet, 0.12f, w, h * 0.3f, w * 0.95f)
    val magenta = glow(EsperColors.Magenta, 0.14f, w * 0.5f, h * 1.08f, w * 1.1f)

    onDrawBehind {
        drawRect(base)
        drawRect(cyan)
        drawRect(violet)
        drawRect(magenta)
    }
}

private val EsperColorScheme = darkColorScheme(
    primary = EsperColors.Cyan,
    onPrimary = EsperColors.Background,
    secondary = EsperColors.Violet,
    onSecondary = EsperColors.Text,
    tertiary = EsperColors.Magenta,
    background = EsperColors.Background,
    onBackground = EsperColors.Text,
    surface = EsperColors.Surface,
    onSurface = EsperColors.Text,
    surfaceVariant = EsperColors.SurfaceHigh,
    onSurfaceVariant = EsperColors.Muted,
    surfaceContainerLowest = EsperColors.Background,
    surfaceContainerLow = EsperColors.BackgroundElevated,
    surfaceContainer = EsperColors.Surface,
    surfaceContainerHigh = EsperColors.Surface,
    surfaceContainerHighest = EsperColors.SurfaceHigh,
    outline = Color(0xFF4B2F7A),
    outlineVariant = Color(0xFF2A1B47),
    error = EsperColors.Error,
    onError = EsperColors.Background,
)

private val EsperTypography = Typography().run {
    val hud = FontFamily.Monospace
    copy(
        headlineLarge = headlineLarge.copy(fontFamily = hud),
        headlineMedium = headlineMedium.copy(fontFamily = hud),
        headlineSmall = headlineSmall.copy(fontFamily = hud),
        titleLarge = titleLarge.copy(fontFamily = hud),
        titleMedium = titleMedium.copy(fontFamily = hud),
        labelMedium = labelMedium.copy(fontFamily = hud, letterSpacing = 1.sp),
        labelSmall = labelSmall.copy(fontFamily = hud),
    )
}

@Composable
fun EsperTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = EsperColorScheme,
        typography = EsperTypography,
        shapes = Shapes(
            extraSmall = CutCornerShape(topStart = 6.dp, bottomEnd = 6.dp),
            small = CutCornerShape(topStart = 8.dp, bottomEnd = 8.dp),
            medium = CutCornerShape(topStart = 12.dp, bottomEnd = 12.dp),
            large = EsperHudShape,
            extraLarge = CutCornerShape(topStart = 22.dp, bottomEnd = 22.dp),
        ),
        content = content,
    )
}