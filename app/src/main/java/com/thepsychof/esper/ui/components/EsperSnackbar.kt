package com.thepsychof.esper.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.IconButton
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.thepsychof.esper.ui.theme.EsperColors

internal enum class EsperNotificationType {
    SUCCESS,
    ERROR,
    WARNING,
    INFORMATION,
}

internal enum class EsperNotificationAccent {
    PRIMARY,
    ERROR,
    WARNING,
    SECONDARY,
}

internal data class EsperNotificationPresentation(
    val glyph: EsperGlyph,
    val accent: EsperNotificationAccent,
)

internal fun notificationPresentation(type: EsperNotificationType): EsperNotificationPresentation =
    when (type) {
        EsperNotificationType.SUCCESS -> EsperNotificationPresentation(
            EsperGlyph.CHECK,
            EsperNotificationAccent.PRIMARY,
        )
        EsperNotificationType.ERROR -> EsperNotificationPresentation(
            EsperGlyph.ERROR,
            EsperNotificationAccent.ERROR,
        )
        EsperNotificationType.WARNING -> EsperNotificationPresentation(
            EsperGlyph.WARNING,
            EsperNotificationAccent.WARNING,
        )
        EsperNotificationType.INFORMATION -> EsperNotificationPresentation(
            EsperGlyph.INFO,
            EsperNotificationAccent.SECONDARY,
        )
    }

internal suspend fun SnackbarHostState.showEsperSnackbar(
    message: String,
    type: EsperNotificationType = EsperNotificationType.INFORMATION,
): SnackbarResult = showSnackbar(EsperSnackbarVisuals(message, type))

@Composable
internal fun EsperSnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    SnackbarHost(hostState = hostState, modifier = modifier) { data ->
        EsperSnackbar(data)
    }
}

@Composable
private fun EsperSnackbar(data: SnackbarData) {
    val type = (data.visuals as? EsperSnackbarVisuals)?.type ?: EsperNotificationType.INFORMATION
    val presentation = notificationPresentation(type)
    val accent = notificationAccent(presentation.accent)

    Surface(
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shadowElevation = 8.dp,
        tonalElevation = 3.dp,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.26f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .background(accent.copy(alpha = 0.14f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                EsperIcon(
                    glyph = presentation.glyph,
                    contentDescription = "${type.name.lowercase().replaceFirstChar(Char::uppercase)} notification",
                    modifier = Modifier.size(20.dp),
                    tint = accent,
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = data.visuals.message,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
            data.visuals.actionLabel?.let { label ->
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = data::performAction) {
                    Text(label, color = accent)
                }
            }
            if (data.visuals.withDismissAction) {
                Spacer(Modifier.width(4.dp))
                IconButton(onClick = data::dismiss) {
                    EsperIcon(
                        glyph = EsperGlyph.CLOSE,
                        contentDescription = "Dismiss notification",
                        modifier = Modifier.size(20.dp),
                        tint = accent,
                    )
                }
            }
        }
    }
}

@Composable
private fun notificationAccent(accent: EsperNotificationAccent): Color =
    when (accent) {
        EsperNotificationAccent.PRIMARY -> MaterialTheme.colorScheme.primary
        EsperNotificationAccent.ERROR -> MaterialTheme.colorScheme.error
        EsperNotificationAccent.WARNING -> if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) {
            EsperColors.Warning
        } else {
            EsperColors.WarningOnLight
        }
        EsperNotificationAccent.SECONDARY -> MaterialTheme.colorScheme.secondary
    }

private data class EsperSnackbarVisuals(
    override val message: String,
    val type: EsperNotificationType,
    override val actionLabel: String? = null,
    override val withDismissAction: Boolean = false,
    override val duration: SnackbarDuration = SnackbarDuration.Short,
) : SnackbarVisuals
