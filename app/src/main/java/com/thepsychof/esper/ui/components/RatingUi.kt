package com.thepsychof.esper.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thepsychof.esper.data.TraktRatings
import com.thepsychof.esper.ui.screens.PlayerDialog
import com.thepsychof.esper.ui.theme.EsperColors
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Small star icon that opens a 5-star (half steps = Trakt's 1-10) rating dialog. */
@Composable
fun RatingButton(ratingKey: String, title: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    remember { TraktRatings.ensure(context) }
    val all by TraktRatings.all.collectAsStateWithLifecycle()
    val entry = all[ratingKey]
    val rating = entry?.rating ?: 0
    var open by remember { mutableStateOf(false) }

    Row(
        modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(50))
            .background(EsperColors.SurfaceHigh)
            .clickable { open = true }
            .semantics {
                contentDescription =
                    if (rating > 0) "$title rated $rating out of 10" else "Rate $title"
            }
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(18.dp)) {
            drawStar(Offset.Zero, size.minDimension, if (rating > 0) 1f else 0f)
        }
        if (rating > 0) {
            Text(
                "$rating",
                modifier = Modifier.padding(start = 6.dp),
                style = MaterialTheme.typography.labelMedium,
                color = if (entry?.pending == true) EsperColors.Violet else EsperColors.Cyan,
            )
        }
    }
    if (open) {
        PlayerDialog(
            onDismissRequest = { open = false },
            containerColor = EsperColors.Surface,
            title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(
                    Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StarRatingBar(value = rating, onChange = { TraktRatings.set(ratingKey, it) })
                    Text(
                        if (rating > 0) "$rating · ${TraktRatings.labels[rating - 1]}"
                        else "Tap or swipe to rate",
                        style = MaterialTheme.typography.labelLarge,
                        color = EsperColors.Text,
                    )
                    Text(
                        "Sent to Trakt when you sync.",
                        style = MaterialTheme.typography.labelSmall,
                        color = EsperColors.Muted,
                    )
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Done") } },
            dismissButton = {
                if (rating > 0) {
                    TextButton(onClick = { TraktRatings.set(ratingKey, 0) }) {
                        Text("Clear", color = EsperColors.Error)
                    }
                }
            },
        )
    }
}

/**
 * 5 stars, value 0..10. Tap: left half = half star, tap the same value to clear.
 * Swipe: slide across the stars to set the value, slide past the left edge to clear.
 */
@Composable
fun StarRatingBar(
    value: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    starSize: Dp = 30.dp,
    gap: Dp = 6.dp,
) {
    val latestValue by rememberUpdatedState(value)
    val latestOnChange by rememberUpdatedState(onChange)
    val haptic = LocalHapticFeedback.current
    Canvas(
        modifier
            .size(width = starSize * 5 + gap * 4, height = starSize)
            .pointerInput(Unit) {
                val starPx = starSize.toPx()
                val step = starPx + gap.toPx()
                fun valueAt(x: Float): Int {
                    if (x < 0f) return 0
                    val star = (x / step).toInt().coerceIn(0, 4)
                    val half = if (x - star * step < starPx / 2f) 1 else 2
                    return (star * 2 + half).coerceIn(1, 10)
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val start = valueAt(down.position.x)
                    var dragging = false
                    var current = -1
                    drag(down.id) { change ->
                        if (!dragging && abs(change.position.x - down.position.x) > viewConfiguration.touchSlop) {
                            dragging = true
                        }
                        if (dragging) {
                            val next = valueAt(change.position.x)
                            if (next != current) {
                                current = next
                                latestOnChange(next)
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                        change.consume()
                    }
                    if (!dragging) latestOnChange(if (start == latestValue) 0 else start)
                }
            },
    ) {
        val starPx = starSize.toPx()
        val step = starPx + gap.toPx()
        for (i in 0 until 5) {
            val fill = when {
                value >= (i + 1) * 2 -> 1f
                value == (i + 1) * 2 - 1 -> 0.5f
                else -> 0f
            }
            drawStar(Offset(i * step, 0f), starPx, fill)
        }
    }
}

private fun DrawScope.drawStar(origin: Offset, d: Float, fill: Float) {
    val round = d * 0.1f
    val outer = d / 2f - round / 2f
    val inner = outer * 0.5f
    val cx = origin.x + d / 2f
    val cy = origin.y + d / 2f + d * 0.02f
    val path = Path().apply {
        for (k in 0 until 10) {
            val radius = if (k % 2 == 0) outer else inner
            val angle = Math.toRadians(-90.0 + k * 36.0)
            val x = cx + (radius * cos(angle)).toFloat()
            val y = cy + (radius * sin(angle)).toFloat()
            if (k == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
    val soft = Stroke(width = round, join = StrokeJoin.Round)
    val track = EsperColors.Muted.copy(alpha = 0.28f)
    drawPath(path, track)
    drawPath(path, track, style = soft)
    if (fill > 0f) {
        clipRect(origin.x, origin.y, origin.x + d * fill, origin.y + d) {
            drawPath(path, EsperColors.Cyan)
            drawPath(path, EsperColors.Cyan, style = soft)
        }
    }
}