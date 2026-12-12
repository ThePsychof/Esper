package com.thepsychof.esper.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription as contentDescriptionProperty
import androidx.compose.ui.semantics.semantics

enum class EsperGlyph {
    HOME,
    MOVIE,
    TV,
    LIBRARY,
    SETTINGS,
    MENU,
    DOWNLOAD,
    TRASH,
    SYNC,
    REFRESH,
    ADD,
    SEARCH,
    EDIT,
    PLAY,
    PAUSE,
    BACK,
    CHECK,
    ERROR,
    WARNING,
    INFO,
    CLOSE,
    EXPAND,
    COLLAPSE,
    FULLSCREEN,
    EXIT_FULLSCREEN,
    REWIND,
    FORWARD,
    PREVIOUS,
    NEXT,
    QUEUE,
    SCREENSHOT,
    LOCK,
    UNLOCK,
    MORE,
    BRIGHTNESS,
    VOLUME,
    SORT,
    CALENDAR,
    DONE_ALL,
    CLEAR_ALL,
    FOLDER_ADD,
    CAPTIONS,
    PIP,
}

@Composable
fun EsperIcon(
    glyph: EsperGlyph,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color,
) {
    Canvas(
        modifier.semantics {
            if (contentDescription != null) contentDescriptionProperty = contentDescription
        },
    ) {
        val w = size.width
        val h = size.height
        val strokeWidth = (size.minDimension * 0.085f).coerceAtLeast(1.6f)
        val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) {
            drawLine(tint, Offset(w * x1, h * y1), Offset(w * x2, h * y2), strokeWidth, StrokeCap.Round)
        }
        when (glyph) {
            EsperGlyph.HOME -> {
                val roof = Path().apply {
                    moveTo(w * 0.14f, h * 0.48f)
                    lineTo(w * 0.5f, h * 0.16f)
                    lineTo(w * 0.86f, h * 0.48f)
                }
                drawPath(roof, tint, style = stroke)
                drawRoundRect(tint, Offset(w * 0.23f, h * 0.44f), Size(w * 0.54f, h * 0.43f), style = stroke)
                line(0.45f, 0.87f, 0.45f, 0.63f)
                line(0.55f, 0.87f, 0.55f, 0.63f)
            }
            EsperGlyph.MOVIE -> {
                drawRoundRect(tint, Offset(w * 0.16f, h * 0.2f), Size(w * 0.68f, h * 0.62f), style = stroke)
                line(0.16f, 0.38f, 0.84f, 0.38f)
                line(0.16f, 0.64f, 0.84f, 0.64f)
                line(0.32f, 0.2f, 0.32f, 0.38f)
                line(0.68f, 0.2f, 0.68f, 0.38f)
                line(0.32f, 0.64f, 0.32f, 0.82f)
                line(0.68f, 0.64f, 0.68f, 0.82f)
            }
            EsperGlyph.TV -> {
                drawRoundRect(tint, Offset(w * 0.13f, h * 0.25f), Size(w * 0.74f, h * 0.52f), style = stroke)
                line(0.38f, 0.15f, 0.5f, 0.25f)
                line(0.62f, 0.15f, 0.5f, 0.25f)
                line(0.38f, 0.88f, 0.62f, 0.88f)
            }
            EsperGlyph.LIBRARY -> {
                drawRoundRect(tint, Offset(w * 0.14f, h * 0.16f), Size(w * 0.72f, h * 0.7f), style = stroke)
                line(0.36f, 0.16f, 0.36f, 0.86f)
                line(0.14f, 0.38f, 0.86f, 0.38f)
                line(0.14f, 0.63f, 0.86f, 0.63f)
            }
            EsperGlyph.SETTINGS -> {
                drawCircle(tint, radius = w * 0.3f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
                drawCircle(tint, radius = w * 0.085f, center = Offset(w * 0.5f, h * 0.5f))
                for (i in 0 until 8) {
                    val angle = Math.PI * i / 4
                    val x1 = 0.5f + kotlin.math.cos(angle).toFloat() * 0.34f
                    val y1 = 0.5f + kotlin.math.sin(angle).toFloat() * 0.34f
                    val x2 = 0.5f + kotlin.math.cos(angle).toFloat() * 0.44f
                    val y2 = 0.5f + kotlin.math.sin(angle).toFloat() * 0.44f
                    line(x1, y1, x2, y2)
                }
            }
            EsperGlyph.MENU -> {
                line(0.18f, 0.27f, 0.82f, 0.27f)
                line(0.18f, 0.5f, 0.82f, 0.5f)
                line(0.18f, 0.73f, 0.82f, 0.73f)
            }
            EsperGlyph.DOWNLOAD -> {
                line(0.5f, 0.14f, 0.5f, 0.62f)
                line(0.5f, 0.62f, 0.28f, 0.4f)
                line(0.5f, 0.62f, 0.72f, 0.4f)
                line(0.2f, 0.72f, 0.2f, 0.84f)
                line(0.2f, 0.84f, 0.8f, 0.84f)
                line(0.8f, 0.84f, 0.8f, 0.72f)
            }
            EsperGlyph.TRASH -> {
                drawRoundRect(tint, Offset(w * 0.25f, h * 0.31f), Size(w * 0.5f, h * 0.55f), style = stroke)
                line(0.18f, 0.25f, 0.82f, 0.25f)
                line(0.39f, 0.17f, 0.61f, 0.17f)
                line(0.42f, 0.43f, 0.42f, 0.72f)
                line(0.58f, 0.43f, 0.58f, 0.72f)
            }
            EsperGlyph.SYNC -> {
                line(0.75f, 0.3f, 0.64f, 0.18f)
                line(0.75f, 0.3f, 0.61f, 0.37f)
                line(0.73f, 0.3f, 0.37f, 0.3f)
                line(0.27f, 0.7f, 0.39f, 0.82f)
                line(0.27f, 0.7f, 0.41f, 0.63f)
                line(0.27f, 0.7f, 0.63f, 0.7f)
                line(0.75f, 0.3f, 0.75f, 0.5f)
                line(0.25f, 0.5f, 0.25f, 0.7f)
            }
            EsperGlyph.REFRESH -> {
                val arc = Path().apply {
                    moveTo(w * 0.77f, h * 0.36f)
                    cubicTo(w * 0.69f, h * 0.2f, w * 0.48f, h * 0.13f, w * 0.31f, h * 0.24f)
                    cubicTo(w * 0.12f, h * 0.36f, w * 0.12f, h * 0.64f, w * 0.31f, h * 0.76f)
                    cubicTo(w * 0.48f, h * 0.87f, w * 0.69f, h * 0.8f, w * 0.77f, h * 0.64f)
                }
                drawPath(arc, tint, style = stroke)
                line(0.77f, 0.17f, 0.77f, 0.38f)
                line(0.77f, 0.38f, 0.57f, 0.36f)
            }
            EsperGlyph.ADD -> {
                line(0.5f, 0.2f, 0.5f, 0.8f)
                line(0.2f, 0.5f, 0.8f, 0.5f)
            }
            EsperGlyph.SEARCH -> {
                drawCircle(tint, radius = w * 0.28f, center = Offset(w * 0.43f, h * 0.42f), style = stroke)
                line(0.63f, 0.63f, 0.86f, 0.86f)
            }
            EsperGlyph.EDIT -> {
                val pencil = Path().apply {
                    moveTo(w * 0.25f, h * 0.7f)
                    lineTo(w * 0.68f, h * 0.27f)
                    lineTo(w * 0.82f, h * 0.41f)
                    lineTo(w * 0.39f, h * 0.84f)
                    close()
                }
                drawPath(pencil, tint, style = stroke)
                line(0.2f, 0.82f, 0.38f, 0.8f)
            }
            EsperGlyph.PLAY -> {
                val triangle = Path().apply {
                    moveTo(w * 0.34f, h * 0.2f)
                    lineTo(w * 0.77f, h * 0.5f)
                    lineTo(w * 0.34f, h * 0.8f)
                    close()
                }
                drawPath(triangle, tint)
            }
            EsperGlyph.PAUSE -> {
                drawRoundRect(tint, Offset(w * 0.28f, h * 0.2f), Size(w * 0.15f, h * 0.6f))
                drawRoundRect(tint, Offset(w * 0.57f, h * 0.2f), Size(w * 0.15f, h * 0.6f))
            }
            EsperGlyph.BACK -> {
                line(0.8f, 0.5f, 0.24f, 0.5f)
                line(0.24f, 0.5f, 0.48f, 0.25f)
                line(0.24f, 0.5f, 0.48f, 0.75f)
            }
            EsperGlyph.CHECK -> {
                line(0.2f, 0.52f, 0.42f, 0.73f)
                line(0.42f, 0.73f, 0.82f, 0.27f)
            }
            EsperGlyph.ERROR -> {
                drawCircle(tint, radius = w * 0.34f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
                line(0.5f, 0.3f, 0.5f, 0.57f)
                drawCircle(tint, radius = w * 0.04f, center = Offset(w * 0.5f, h * 0.72f))
            }
            EsperGlyph.WARNING -> {
                val triangle = Path().apply {
                    moveTo(w * 0.5f, h * 0.14f)
                    lineTo(w * 0.9f, h * 0.82f)
                    lineTo(w * 0.1f, h * 0.82f)
                    close()
                }
                drawPath(triangle, tint, style = stroke)
                line(0.5f, 0.38f, 0.5f, 0.6f)
                drawCircle(tint, radius = w * 0.04f, center = Offset(w * 0.5f, h * 0.72f))
            }
            EsperGlyph.INFO -> {
                drawCircle(tint, radius = w * 0.36f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
                drawCircle(tint, radius = w * 0.04f, center = Offset(w * 0.5f, h * 0.31f))
                line(0.5f, 0.44f, 0.5f, 0.7f)
            }
            EsperGlyph.CLOSE -> {
                line(0.25f, 0.25f, 0.75f, 0.75f)
                line(0.75f, 0.25f, 0.25f, 0.75f)
            }
            EsperGlyph.EXPAND -> {
                line(0.18f, 0.42f, 0.18f, 0.18f)
                line(0.18f, 0.18f, 0.42f, 0.18f)
                line(0.58f, 0.18f, 0.82f, 0.18f)
                line(0.82f, 0.18f, 0.82f, 0.42f)
                line(0.18f, 0.58f, 0.18f, 0.82f)
                line(0.18f, 0.82f, 0.42f, 0.82f)
                line(0.58f, 0.82f, 0.82f, 0.82f)
                line(0.82f, 0.82f, 0.82f, 0.58f)
            }
            EsperGlyph.COLLAPSE -> {
                line(0.22f, 0.38f, 0.5f, 0.66f)
                line(0.5f, 0.66f, 0.78f, 0.38f)
            }
            EsperGlyph.FULLSCREEN -> {
                line(0.16f, 0.38f, 0.16f, 0.16f)
                line(0.16f, 0.16f, 0.38f, 0.16f)
                line(0.62f, 0.16f, 0.84f, 0.16f)
                line(0.84f, 0.16f, 0.84f, 0.38f)
                line(0.16f, 0.62f, 0.16f, 0.84f)
                line(0.16f, 0.84f, 0.38f, 0.84f)
                line(0.62f, 0.84f, 0.84f, 0.84f)
                line(0.84f, 0.84f, 0.84f, 0.62f)
            }
            EsperGlyph.EXIT_FULLSCREEN -> {
                line(0.18f, 0.38f, 0.38f, 0.38f)
                line(0.38f, 0.38f, 0.38f, 0.18f)
                line(0.62f, 0.18f, 0.62f, 0.38f)
                line(0.62f, 0.38f, 0.82f, 0.38f)
                line(0.18f, 0.62f, 0.38f, 0.62f)
                line(0.38f, 0.62f, 0.38f, 0.82f)
                line(0.62f, 0.82f, 0.62f, 0.62f)
                line(0.62f, 0.62f, 0.82f, 0.62f)
            }
            EsperGlyph.REWIND -> {
                line(0.46f, 0.24f, 0.2f, 0.5f)
                line(0.2f, 0.5f, 0.46f, 0.76f)
                line(0.78f, 0.24f, 0.52f, 0.5f)
                line(0.52f, 0.5f, 0.78f, 0.76f)
            }
            EsperGlyph.FORWARD -> {
                line(0.22f, 0.24f, 0.48f, 0.5f)
                line(0.48f, 0.5f, 0.22f, 0.76f)
                line(0.54f, 0.24f, 0.8f, 0.5f)
                line(0.8f, 0.5f, 0.54f, 0.76f)
            }
            EsperGlyph.PREVIOUS -> {
                line(0.26f, 0.2f, 0.26f, 0.8f)
                line(0.76f, 0.22f, 0.4f, 0.5f)
                line(0.4f, 0.5f, 0.76f, 0.78f)
            }
            EsperGlyph.NEXT -> {
                line(0.74f, 0.2f, 0.74f, 0.8f)
                line(0.24f, 0.22f, 0.6f, 0.5f)
                line(0.6f, 0.5f, 0.24f, 0.78f)
            }
            EsperGlyph.QUEUE -> {
                drawRoundRect(tint, Offset(w * 0.16f, h * 0.2f), Size(w * 0.13f, h * 0.13f), style = stroke)
                drawRoundRect(tint, Offset(w * 0.16f, h * 0.45f), Size(w * 0.13f, h * 0.13f), style = stroke)
                drawRoundRect(tint, Offset(w * 0.16f, h * 0.7f), Size(w * 0.13f, h * 0.13f), style = stroke)
                line(0.4f, 0.27f, 0.84f, 0.27f)
                line(0.4f, 0.52f, 0.84f, 0.52f)
                line(0.4f, 0.77f, 0.84f, 0.77f)
            }
            EsperGlyph.SCREENSHOT -> {
                drawRoundRect(tint, Offset(w * 0.12f, h * 0.3f), Size(w * 0.76f, h * 0.55f), style = stroke)
                drawRoundRect(tint, Offset(w * 0.3f, h * 0.18f), Size(w * 0.26f, h * 0.16f))
                drawCircle(tint, radius = w * 0.19f, center = Offset(w * 0.5f, h * 0.57f), style = stroke)
                drawCircle(tint, radius = w * 0.045f, center = Offset(w * 0.5f, h * 0.57f))
            }
            EsperGlyph.LOCK -> {
                drawRoundRect(tint, Offset(w * 0.2f, h * 0.43f), Size(w * 0.6f, h * 0.43f), style = stroke)
                val arch = Path().apply {
                    moveTo(w * 0.32f, h * 0.43f)
                    lineTo(w * 0.32f, h * 0.32f)
                    cubicTo(w * 0.32f, h * 0.08f, w * 0.68f, h * 0.08f, w * 0.68f, h * 0.32f)
                    lineTo(w * 0.68f, h * 0.43f)
                }
                drawPath(arch, tint, style = stroke)
                line(0.5f, 0.57f, 0.5f, 0.7f)
            }
            EsperGlyph.UNLOCK -> {
                drawRoundRect(tint, Offset(w * 0.2f, h * 0.43f), Size(w * 0.6f, h * 0.43f), style = stroke)
                val arch = Path().apply {
                    moveTo(w * 0.32f, h * 0.43f)
                    lineTo(w * 0.32f, h * 0.32f)
                    cubicTo(w * 0.32f, h * 0.08f, w * 0.68f, h * 0.08f, w * 0.68f, h * 0.32f)
                }
                drawPath(arch, tint, style = stroke)
                line(0.5f, 0.57f, 0.5f, 0.7f)
            }
            EsperGlyph.MORE -> {
                drawCircle(tint, radius = w * 0.07f, center = Offset(w * 0.5f, h * 0.24f))
                drawCircle(tint, radius = w * 0.07f, center = Offset(w * 0.5f, h * 0.5f))
                drawCircle(tint, radius = w * 0.07f, center = Offset(w * 0.5f, h * 0.76f))
            }
            EsperGlyph.BRIGHTNESS -> {
                drawCircle(tint, radius = w * 0.2f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
                for (i in 0 until 8) {
                    val angle = Math.PI * i / 4
                    val x1 = 0.5f + kotlin.math.cos(angle).toFloat() * 0.32f
                    val y1 = 0.5f + kotlin.math.sin(angle).toFloat() * 0.32f
                    val x2 = 0.5f + kotlin.math.cos(angle).toFloat() * 0.44f
                    val y2 = 0.5f + kotlin.math.sin(angle).toFloat() * 0.44f
                    line(x1, y1, x2, y2)
                }
            }
            EsperGlyph.SORT -> {
                line(0.18f, 0.28f, 0.82f, 0.28f)
                line(0.28f, 0.5f, 0.72f, 0.5f)
                line(0.4f, 0.72f, 0.6f, 0.72f)
            }
            EsperGlyph.CALENDAR -> {
                drawRoundRect(tint, Offset(w * 0.16f, h * 0.22f), Size(w * 0.68f, h * 0.62f), style = stroke)
                line(0.16f, 0.42f, 0.84f, 0.42f)
                line(0.34f, 0.14f, 0.34f, 0.28f)
                line(0.66f, 0.14f, 0.66f, 0.28f)
            }
            EsperGlyph.DONE_ALL -> {
                line(0.08f, 0.52f, 0.28f, 0.72f)
                line(0.28f, 0.72f, 0.62f, 0.3f)
                line(0.46f, 0.66f, 0.52f, 0.72f)
                line(0.52f, 0.72f, 0.92f, 0.28f)
            }
            EsperGlyph.CLEAR_ALL -> {
                drawCircle(tint, radius = w * 0.34f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
                line(0.26f, 0.74f, 0.74f, 0.26f)
            }
            EsperGlyph.FOLDER_ADD -> {
                val folder = Path().apply {
                    moveTo(w * 0.12f, h * 0.22f)
                    lineTo(w * 0.4f, h * 0.22f)
                    lineTo(w * 0.5f, h * 0.34f)
                    lineTo(w * 0.88f, h * 0.34f)
                    lineTo(w * 0.88f, h * 0.8f)
                    lineTo(w * 0.12f, h * 0.8f)
                    close()
                }
                drawPath(folder, tint, style = stroke)
                line(0.5f, 0.45f, 0.5f, 0.69f)
                line(0.38f, 0.57f, 0.62f, 0.57f)
            }
            EsperGlyph.CAPTIONS -> {
                drawRoundRect(tint, Offset(w * 0.08f, h * 0.2f), Size(w * 0.84f, h * 0.6f), style = stroke)
                line(0.42f, 0.4f, 0.26f, 0.4f)
                line(0.26f, 0.4f, 0.26f, 0.6f)
                line(0.26f, 0.6f, 0.42f, 0.6f)
                line(0.74f, 0.4f, 0.58f, 0.4f)
                line(0.58f, 0.4f, 0.58f, 0.6f)
                line(0.58f, 0.6f, 0.74f, 0.6f)
            }
            EsperGlyph.PIP -> {
                drawRoundRect(tint, Offset(w * 0.08f, h * 0.18f), Size(w * 0.84f, h * 0.64f), style = stroke)
                drawRoundRect(tint, Offset(w * 0.48f, h * 0.48f), Size(w * 0.34f, h * 0.24f))
            }
            EsperGlyph.VOLUME -> {
                val speaker = Path().apply {
                    moveTo(w * 0.16f, h * 0.4f)
                    lineTo(w * 0.34f, h * 0.4f)
                    lineTo(w * 0.55f, h * 0.22f)
                    lineTo(w * 0.55f, h * 0.78f)
                    lineTo(w * 0.34f, h * 0.6f)
                    lineTo(w * 0.16f, h * 0.6f)
                    close()
                }
                drawPath(speaker, tint)
                val outerArc = Path().apply {
                    moveTo(w * 0.65f, h * 0.32f)
                    cubicTo(w * 0.83f, h * 0.42f, w * 0.83f, h * 0.58f, w * 0.65f, h * 0.68f)
                }
                drawPath(outerArc, tint, style = stroke)
                line(0.7f, 0.42f, 0.77f, 0.5f)
                line(0.77f, 0.5f, 0.7f, 0.58f)
            }
        }
    }
}
