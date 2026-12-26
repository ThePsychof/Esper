package com.thepsychof.esper.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.thepsychof.esper.ui.theme.EsperColors
import kotlin.random.Random
import kotlinx.coroutines.delay

/** Cyberpunk update icon: chevrons that fill with progress, inside a closing reticle. */
@Composable
fun GlitchDownloadIcon(
    label: String,
    progress: Float,
    downloading: Boolean,
    ready: Boolean,
    failed: Boolean,
) {
    var shift by remember { mutableFloatStateOf(0f) }
    val fill by animateFloatAsState(
        if (downloading) progress.coerceIn(0f, 1f) else 1f,
        tween(300),
        label = "downloadFill",
    )
    // 0 = brackets wide open, 1 = locked around the arrow
    val lock by animateFloatAsState(
        when {
            downloading -> progress.coerceIn(0f, 1f)
            ready -> 1f
            else -> 0f
        },
        tween(300),
        label = "reticleLock",
    )

    LaunchedEffect(downloading, ready, failed) {
        suspend fun burst(strength: Float, frames: Int) {
            repeat(frames) { frame ->
                val side = if (frame % 2 == 0) 1f else -1f
                shift = side * strength * (0.4f + Random.nextFloat() * 0.6f)
                delay(45)
            }
            shift = 0f
        }
        shift = 0f
        when {
            downloading -> while (true) {
                delay(450)
                burst(strength = 1f, frames = 4)
            }
            ready -> burst(strength = 1.8f, frames = 8)
            failed -> burst(strength = 1.4f, frames = 3)
        }
    }

    val color = when {
        failed -> EsperColors.Error
        downloading || ready -> EsperColors.Cyan
        else -> EsperColors.Muted
    }
    val ghostCyan = EsperColors.Cyan.copy(alpha = 0.7f)
    val ghostMagenta = EsperColors.Magenta.copy(alpha = 0.7f)
    val dim = EsperColors.Muted.copy(alpha = 0.35f)

    Canvas(
        Modifier
            .size(30.dp)
            .semantics { contentDescription = label },
    ) {
        reticle(color, lock, shift)

        val side = 18.dp.toPx()
        val start = (size.width - side) / 2
        translate(start, start) {
            if (shift != 0f) {
                val split = shift * 2.5.dp.toPx()
                translate(left = -split) { chevrons(ghostCyan, side) }
                translate(left = split) { chevrons(ghostMagenta, side) }
            }
            if (downloading) chevrons(dim, side)

            // filled part, with the lower half torn sideways during a burst
            val top = side * (1f - fill)
            val middle = side * 0.5f
            clipRect(-side, top, side * 2, maxOf(top, middle)) {
                chevrons(color, side)
            }
            clipRect(-side, maxOf(top, middle), side * 2, side * 2) {
                translate(left = shift * 1.5.dp.toPx()) { chevrons(color, side) }
            }
        }
    }
}

/** Two chevrons dropping onto a base line. */
private fun DrawScope.chevrons(color: Color, side: Float) {
    val stroke = Stroke(2.dp.toPx(), cap = StrokeCap.Square, join = StrokeJoin.Miter)
    val path = Path().apply {
        moveTo(side * 0.2f, side * 0.08f)
        lineTo(side * 0.5f, side * 0.36f)
        lineTo(side * 0.8f, side * 0.08f)
        moveTo(side * 0.2f, side * 0.41f)
        lineTo(side * 0.5f, side * 0.69f)
        lineTo(side * 0.8f, side * 0.41f)
    }
    drawPath(path, color, style = stroke)
    drawLine(
        color,
        Offset(side * 0.16f, side * 0.92f),
        Offset(side * 0.84f, side * 0.92f),
        2.dp.toPx(),
    )
}

/** Four corner brackets that close in as [lock] goes from 0 to 1. */
private fun DrawScope.reticle(color: Color, lock: Float, shift: Float) {
    val inset = 3.dp.toPx() * lock + 1.dp.toPx()
    val arm = 4.5.dp.toPx()
    val stroke = 1.25.dp.toPx()
    val jolt = shift * 1.dp.toPx()
    val left = inset + jolt
    val right = size.width - inset + jolt
    val top = inset
    val bottom = size.height - inset

    fun corner(x: Float, y: Float, dx: Float, dy: Float) {
        drawLine(color, Offset(x, y), Offset(x + dx, y), stroke)
        drawLine(color, Offset(x, y), Offset(x, y + dy), stroke)
    }
    corner(left, top, arm, arm)
    corner(right, top, -arm, arm)
    corner(left, bottom, arm, -arm)
    corner(right, bottom, -arm, -arm)
}