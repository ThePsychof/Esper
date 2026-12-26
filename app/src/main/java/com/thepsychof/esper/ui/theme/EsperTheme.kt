package com.thepsychof.esper.ui.theme

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Shapes
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object EsperThemeStore {
    var legacy by mutableStateOf(false)
        private set

    private fun prefs(context: Context) =
        context.getSharedPreferences("esper_theme", Context.MODE_PRIVATE)

    fun load(context: Context): Boolean {
        legacy = prefs(context).getBoolean("legacy", false)
        return true
    }

    fun set(context: Context, useLegacy: Boolean) {
        legacy = useLegacy
        prefs(context).edit().putBoolean("legacy", useLegacy).apply()
    }
}

private val old: Boolean get() = EsperThemeStore.legacy

object EsperColors {
    val Background: Color get() = if (old) Color(0xFF08090F) else Color(0xFF07040F)
    val BackgroundElevated: Color get() = if (old) Color(0xFF101321) else Color(0xFF0E0A1D)
    val Surface: Color get() = if (old) Color(0xFF171B2B) else Color(0xFF130D26)
    val SurfaceHigh: Color get() = if (old) Color(0xFF20263A) else Color(0xFF1D1438)
    val Cyan: Color get() = if (old) Color(0xFF00E5FF) else Color(0xFF00F0FF)
    val Violet: Color get() = if (old) Color(0xFF8B5CF6) else Color(0xFF9B4DFF)
    val Magenta: Color get() = if (old) Color(0xFFF000FF) else Color(0xFFFF2BD6)
    val Text: Color get() = if (old) Color(0xFFF5F7FF) else Color(0xFFEAF6FF)
    val Muted: Color get() = if (old) Color(0xFFA0A6B8) else Color(0xFF8F8BB8)
    val Error: Color get() = if (old) Color(0xFFFF647C) else Color(0xFFFF5470)
    val Warning = Color(0xFFFFC857)
    val WarningOnLight = Color(0xFF8A5700)
}

/** Cyberpunk cuts two opposite corners; legacy is rounded. */
val EsperHudShape: CornerBasedShape
    get() = if (old) RoundedCornerShape(16.dp) else CutCornerShape(topStart = 16.dp, bottomEnd = 16.dp)

object EsperGlass {
    val Fill: Brush
        get() = if (old) {
            SolidColor(EsperColors.SurfaceHigh.copy(alpha = 0.5f))
        } else {
            Brush.verticalGradient(listOf(Color(0xB31A1038), Color(0xD90B0718)))
        }

    val Edge: Brush
        get() = if (old) {
            SolidColor(Color.Transparent)
        } else {
            Brush.linearGradient(
                0f to EsperColors.Cyan.copy(alpha = 0.75f),
                0.25f to EsperColors.Cyan.copy(alpha = 0.08f),
                0.75f to EsperColors.Magenta.copy(alpha = 0.08f),
                1f to EsperColors.Magenta.copy(alpha = 0.75f),
            )
        }

    val Accent: Brush
        get() = if (old) {
            SolidColor(EsperColors.Cyan)
        } else {
            Brush.horizontalGradient(listOf(EsperColors.Magenta, EsperColors.Cyan))
        }

    val Menu: Color get() = if (old) EsperColors.Surface else Color(0xFA100A22)
    val NavFill: Color get() = if (old) EsperColors.BackgroundElevated else EsperColors.SurfaceHigh
    val Hairline: Color get() = if (old) Color.Transparent else EsperColors.Text.copy(alpha = 0.12f)

    val PlayerFill: Brush
        get() = if (old) {
            SolidColor(Color.Black.copy(alpha = 0.75f))
        } else {
            Brush.verticalGradient(listOf(Color(0xB3222B4A), Color(0xCC0B1020)))
        }

    val PanelFill: Brush
        get() = if (old) {
            SolidColor(EsperColors.Surface)
        } else {
            Brush.verticalGradient(listOf(Color(0xF01B2342), Color(0xF50C1123)))
        }

    val TrackStart: Color get() = if (old) EsperColors.Cyan else EsperColors.Violet
    val MeterEnd: Color get() = if (old) EsperColors.Cyan else EsperColors.Violet
    val ThumbGlow: Color get() = if (old) Color.Transparent else EsperColors.Cyan.copy(alpha = 0.28f)

    val MarkerWidth get() = if (old) 0.dp else 4.dp
    val MarkerGap get() = if (old) 0.dp else 10.dp
    val BadgeShape: Shape get() = if (old) RoundedCornerShape(50) else CutCornerShape(6.dp)
    val BadgeEdge: Color get() = if (old) Color.Transparent else EsperColors.Cyan.copy(alpha = 0.6f)
    val FieldShape: Shape get() = if (old) RoundedCornerShape(50) else EsperHudShape
}

@Composable
fun esperFieldColors(): TextFieldColors =
    if (old) {
        OutlinedTextFieldDefaults.colors()
    } else {
        OutlinedTextFieldDefaults.colors(
            focusedBorderColor = EsperColors.Cyan,
            unfocusedBorderColor = EsperColors.Violet.copy(alpha = 0.6f),
            cursorColor = EsperColors.Magenta,
        )
    }

/** A panel. Cyberpunk ignores the shape so every panel matches. */
fun Modifier.esperGlass(
    shape: Shape = EsperHudShape,
    legacyFill: Color =
        if (shape == RoundedCornerShape(12.dp) || shape == RoundedCornerShape(50)) {
            EsperColors.SurfaceHigh
        } else {
            EsperColors.Surface
        },
): Modifier =
    if (old) {
        clip(shape).background(legacyFill)
    } else {
        clip(EsperHudShape)
            .background(EsperGlass.Fill)
            .border(1.dp, EsperGlass.Edge, EsperHudShape)
    }

/** A floating HUD header in cyberpunk; the plain bar in legacy. */
fun Modifier.esperTopBar(): Modifier =
    if (old) {
        padding(horizontal = 16.dp)
    } else {
        padding(horizontal = 10.dp, vertical = 6.dp)
            .clip(EsperHudShape)
            .background(
                Brush.horizontalGradient(
                    listOf(Color(0xFF1D1438), Color(0xFF130D26), Color(0xFF200F36)),
                ),
            )
            .border(1.dp, EsperGlass.Edge, EsperHudShape)
            .drawWithContent {
                drawContent()
                val top = 1.5.dp.toPx()
                val bottom = size.height - 1.5.dp.toPx()
                val thick = 3.dp.toPx()
                drawLine(
                    EsperColors.Cyan,
                    Offset(24.dp.toPx(), bottom),
                    Offset(88.dp.toPx(), bottom),
                    thick,
                )
                drawLine(
                    EsperColors.Magenta,
                    Offset(size.width - 88.dp.toPx(), top),
                    Offset(size.width - 24.dp.toPx(), top),
                    thick,
                )
                for (i in 0..2) {
                    val x = 96.dp.toPx() + i * 7.dp.toPx()
                    drawLine(
                        EsperColors.Magenta,
                        Offset(x, size.height - 1.dp.toPx()),
                        Offset(x + 4.dp.toPx(), size.height - 6.dp.toPx()),
                        2.dp.toPx(),
                    )
                }
            }
            .padding(horizontal = 12.dp)
    }

fun Modifier.esperBackdrop(): Modifier =
    if (old) {
        background(EsperColors.Background)
    } else {
        drawWithCache {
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
    }

private val EsperColorScheme get() = darkColorScheme(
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
    val context = LocalContext.current
    remember { EsperThemeStore.load(context) }

    val scheme = if (old) {
        val plain = darkColorScheme()
        EsperColorScheme.copy(
            surfaceContainerLowest = plain.surfaceContainerLowest,
            surfaceContainerLow = plain.surfaceContainerLow,
            surfaceContainer = plain.surfaceContainer,
            surfaceContainerHigh = plain.surfaceContainerHigh,
            surfaceContainerHighest = plain.surfaceContainerHighest,
            outline = plain.outline,
            outlineVariant = plain.outlineVariant,
        )
    } else {
        EsperColorScheme
    }

    val shapes = if (old) {
        Shapes(
            extraSmall = RoundedCornerShape(8.dp),
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(18.dp),
            large = RoundedCornerShape(24.dp),
            extraLarge = RoundedCornerShape(28.dp),
        )
    } else {
        Shapes(
            extraSmall = CutCornerShape(topStart = 6.dp, bottomEnd = 6.dp),
            small = CutCornerShape(topStart = 8.dp, bottomEnd = 8.dp),
            medium = CutCornerShape(topStart = 12.dp, bottomEnd = 12.dp),
            large = EsperHudShape,
            extraLarge = CutCornerShape(topStart = 22.dp, bottomEnd = 22.dp),
        )
    }

    MaterialTheme(
        colorScheme = scheme,
        typography = if (old) Typography() else EsperTypography,
        shapes = shapes,
        content = content,
    )
}