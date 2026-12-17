package com.thepsychof.esper.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thepsychof.esper.data.TraktRatings
import com.thepsychof.esper.ui.theme.EsperColors
import kotlin.math.cos
import kotlin.math.sin

/** Star icon that opens a 5-star (half steps = Trakt's 1-10) rating dialog. */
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
        Canvas(Modifier.size(20.dp)) { drawStar(if (rating > 0) 1f else 0f) }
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
        AlertDialog(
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
                        else "Tap a star · left half for a half star",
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

/** 5 stars, value 0..10. Tapping the left half of a star gives a half star; tapping the same value clears it. */
@Composable
fun StarRatingBar(
    value: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    starSize: Dp = 42.dp,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (star in 1..5) {
            val fill = when {
                value >= star * 2 -> 1f
                value == star * 2 - 1 -> 0.5f
                else -> 0f
            }
            Canvas(
                Modifier.size(starSize).pointerInput(value, star) {
                    detectTapGestures { offset ->
                        val picked = if (offset.x < size.width / 2f) star * 2 - 1 else star * 2
                        onChange(if (picked == value) 0 else picked)
                    }
                },
            ) { drawStar(fill) }
        }
    }
}

private fun DrawScope.drawStar(fill: Float) {
    val outer = minOf(size.width, size.height) / 2f * 0.95f
    val inner = outer * 0.42f
    val center = Offset(size.width / 2f, size.height / 2f)
    val path = Path().apply {
        for (k in 0 until 10) {
            val radius = if (k % 2 == 0) outer else inner
            val angle = Math.toRadians(-90.0 + k * 36.0)
            val x = center.x + (radius * cos(angle)).toFloat()
            val y = center.y + (radius * sin(angle)).toFloat()
            if (k == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
    drawPath(path, EsperColors.Muted.copy(alpha = 0.18f))
    if (fill > 0f) {
        clipRect(left = 0f, top = 0f, right = size.width * fill, bottom = size.height) {
            drawPath(path, EsperColors.Cyan)
        }
    }
    drawPath(
        path,
        EsperColors.Cyan.copy(alpha = if (fill > 0f) 0.9f else 0.5f),
        style = Stroke(width = 1.5.dp.toPx()),
    )
}