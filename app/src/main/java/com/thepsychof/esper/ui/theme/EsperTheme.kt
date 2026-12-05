package com.thepsychof.esper.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

object EsperColors {
    val Background = Color(0xFF08090F)
    val BackgroundElevated = Color(0xFF101321)
    val Surface = Color(0xFF171B2B)
    val SurfaceHigh = Color(0xFF20263A)
    val Cyan = Color(0xFF00E5FF)
    val Violet = Color(0xFF8B5CF6)
    val Magenta = Color(0xFFF000FF)
    val Text = Color(0xFFF5F7FF)
    val Muted = Color(0xFFA0A6B8)
    val Error = Color(0xFFFF647C)
    val Warning = Color(0xFFFFC857)
    val WarningOnLight = Color(0xFF8A5700)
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
    error = EsperColors.Error,
    onError = EsperColors.Background,
)

@Composable
fun EsperTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = EsperColorScheme,
        shapes = Shapes(
            extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
            small = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
            medium = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
            large = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
            extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
        ),
        content = content,
    )
}
