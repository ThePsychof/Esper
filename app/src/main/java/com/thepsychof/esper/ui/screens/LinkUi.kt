package com.thepsychof.esper.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thepsychof.esper.data.EsperDatabase
import com.thepsychof.esper.data.MediaFile
import com.thepsychof.esper.data.StreamLinks
import com.thepsychof.esper.data.isStreamLink
import com.thepsychof.esper.ui.components.EsperGlyph
import com.thepsychof.esper.ui.components.EsperIcon
import com.thepsychof.esper.ui.theme.EsperColors
import kotlinx.coroutines.launch

/** Menus ask here; the app shell shows the dialog. */
internal object LinkUpdateRequests {
    @Volatile
    var handler: (Long) -> Unit = {}
}

private fun DrawScope.drawLink(origin: Offset, side: Float) {
    rotate(-45f, origin + Offset(side / 2, side / 2)) {
        listOf(0f, side * 0.42f).forEach { left ->
            drawRoundRect(
                EsperColors.Cyan,
                origin + Offset(left, side * 0.32f),
                Size(side * 0.58f, side * 0.36f),
                CornerRadius(side * 0.18f),
                style = Stroke(side * 0.09f, cap = StrokeCap.Round),
            )
        }
    }
}

@Composable
internal fun LinkIcon(modifier: Modifier = Modifier) {
    Canvas(modifier.size(18.dp).semantics { contentDescription = "Saved link" }) {
        drawLink(Offset.Zero, size.width)
    }
}

/** Adds the link icon, and turns the item gray when none of its links work anymore. */
@Composable
internal fun Modifier.linkTagged(files: List<MediaFile>): Modifier {
    val context = LocalContext.current
    val flow = remember { StreamLinks.deadLinks(context) }
    val dead by flow.collectAsStateWithLifecycle()
    if (files.none { isStreamLink(it.contentUri) }) return this
    val gone = files.all { StreamLinks.isExpired(it.contentUri) || it.contentUri in dead }
    return alpha(if (gone) 0.45f else 1f).drawWithContent {
        if (gone) {
            drawIntoCanvas { canvas ->
                val gray = Paint().apply {
                    colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
                }
                canvas.saveLayer(size.toRect(), gray)
                drawContent()
                canvas.restore()
            }
        } else {
            drawContent()
        }
        val side = 18.dp.toPx()
        drawRoundRect(
            Color.Black.copy(alpha = 0.6f),
            Offset(4.dp.toPx(), 4.dp.toPx()),
            Size(side + 8.dp.toPx(), side + 8.dp.toPx()),
            CornerRadius(6.dp.toPx()),
        )
        drawLink(Offset(8.dp.toPx(), 8.dp.toPx()), side)
    }
}

/** Shows only for saved links. */
@Composable
internal fun UpdateLinkMenuItem(file: MediaFile, dismiss: () -> Unit) {
    if (!isStreamLink(file.contentUri)) return
    DropdownMenuItem(
        text = { Text("Update link") },
        leadingIcon = { EsperIcon(EsperGlyph.EDIT, null, Modifier.size(20.dp), EsperColors.Cyan) },
        onClick = {
            dismiss()
            LinkUpdateRequests.handler(file.id)
        },
    )
}

/** [onTry] is set when the user tapped a gray title and may still want to play it. */
@Composable
internal fun UpdateLinkDialog(fileId: Long, onTry: (() -> Unit)?, onDismiss: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var text by remember(fileId) { mutableStateOf("") }
    var taken by remember(fileId) { mutableStateOf(false) }
    val file by produceState<MediaFile?>(null, fileId) {
        value = EsperDatabase.getInstance(context).mediaFileDao().findById(fileId)
    }
    val link = StreamLinks.extract(text).singleOrNull()
    val other = link?.let { new -> file?.let { StreamLinks.mismatch(it.displayName, new) } }
    PlayerDialog(
        onDismissRequest = onDismiss,
        title = { Text("Update link") },
        text = {
            Column {
                Text(file?.displayName.orEmpty(), maxLines = 2)
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        taken = false
                    },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    maxLines = 4,
                    label = { Text("New link") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
                val warning = when {
                    taken -> "Another title already uses this link."
                    other != null -> "This looks like a different video: $other"
                    else -> null
                }
                if (warning != null) {
                    Text(warning, color = EsperColors.Error, modifier = Modifier.padding(top = 8.dp))
                }
            }
        },
        confirmButton = {
            if (onTry != null) {
                TextButton(onClick = onTry) { Text("Try anyway") }
            }
            TextButton(
                enabled = link != null,
                onClick = {
                    link?.let {
                        scope.launch {
                            if (StreamLinks.update(context, fileId, it)) onDismiss() else taken = true
                        }
                    }
                },
            ) { Text(if (other != null) "Update anyway" else "Update") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}