package com.thepsychof.esper.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.thepsychof.esper.data.PlaybackQueueItem
import com.thepsychof.esper.data.PlayerSettings
import com.thepsychof.esper.ui.components.ArtworkImage
import com.thepsychof.esper.ui.components.ArtworkRequest
import com.thepsychof.esper.ui.components.ArtworkRequests
import com.thepsychof.esper.ui.components.EsperGlyph
import com.thepsychof.esper.ui.components.EsperIcon
import com.thepsychof.esper.ui.theme.EsperColors
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlayerSettingsPanel(
    settings: PlayerSettings,
    onUpdate: ((PlayerSettings) -> PlayerSettings) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingsSection("Playback")
        SettingsChoiceRow(
            "Default speed",
            playbackSpeeds.map { it to "${it}×" },
            settings.defaultSpeed,
        ) { speed -> onUpdate { it.copy(defaultSpeed = speed) } }
        SettingsChoiceRow(
            "Double-tap seek",
            listOf(5, 10, 15, 30).map { it to "${it}s" },
            settings.doubleTapSeekSeconds,
        ) { seconds -> onUpdate { it.copy(doubleTapSeekSeconds = seconds) } }
        SettingsChoiceRow(
            "Auto-hide controls",
            listOf(2, 3, 5, 10).map { it to "${it}s" },
            settings.autoHideSeconds,
        ) { seconds -> onUpdate { it.copy(autoHideSeconds = seconds) } }
        SettingsChoiceRow(
            "Default screen fit",
            ScreenFitMode.entries.map { it.key to it.label },
            settings.defaultFitMode,
        ) { key -> onUpdate { it.copy(defaultFitMode = key) } }
        SettingsChoiceRow(
            "Orientation",
            listOf("system" to "Auto", "portrait" to "Portrait", "landscape" to "Landscape"),
            settings.orientationMode,
        ) { orientation -> onUpdate { it.copy(orientationMode = orientation) } }
        SettingsToggleRow("Brightness gestures", settings.brightnessGesturesEnabled) { enabled ->
            onUpdate { it.copy(brightnessGesturesEnabled = enabled) }
        }
        SettingsToggleRow("Volume gestures", settings.volumeGesturesEnabled) { enabled ->
            onUpdate { it.copy(volumeGesturesEnabled = enabled) }
        }

        SettingsSection("Subtitles")
        Text("Font size · ${settings.subtitleFontSizeSp.roundToInt()} sp", color = EsperColors.Muted)
        Slider(
            value = settings.subtitleFontSizeSp,
            onValueChange = { size -> onUpdate { it.copy(subtitleFontSizeSp = size) } },
            valueRange = 14f..42f,
            colors = playerSliderColors(),
        )
        SettingsChoiceRow(
            "Font family",
            listOf(
                "default" to "Default",
                "sans_serif" to "Sans",
                "serif" to "Serif",
                "monospace" to "Mono",
            ),
            settings.subtitleFontFamily,
        ) { family -> onUpdate { it.copy(subtitleFontFamily = family) } }
        SettingsChoiceRow(
            "Text color",
            listOf(
                "white" to "White",
                "yellow" to "Yellow",
                "cyan" to "Cyan",
                "red" to "Red",
                "green" to "Green",
            ),
            settings.subtitleTextColor,
        ) { color -> onUpdate { it.copy(subtitleTextColor = color) } }
        SettingsChoiceRow(
            "Background color",
            listOf(
                "black" to "Black",
                "charcoal" to "Charcoal",
                "navy" to "Navy",
                "purple" to "Purple",
            ),
            settings.subtitleBackgroundColor,
        ) { color -> onUpdate { it.copy(subtitleBackgroundColor = color) } }
        Text(
            "Background opacity · ${(settings.subtitleBackgroundOpacity * 100).roundToInt()}%",
            color = EsperColors.Muted,
        )
        Slider(
            value = settings.subtitleBackgroundOpacity,
            onValueChange = { value -> onUpdate { it.copy(subtitleBackgroundOpacity = value) } },
            valueRange = 0f..1f,
            colors = playerSliderColors(),
        )
        Text("Text outline · ${settings.subtitleOutlineWidthDp.roundToInt()} dp", color = EsperColors.Muted)
        Slider(
            value = settings.subtitleOutlineWidthDp,
            onValueChange = { width -> onUpdate { it.copy(subtitleOutlineWidthDp = width) } },
            valueRange = 0f..4f,
            colors = playerSliderColors(),
        )
        SettingsChoiceRow(
            "Outline color",
            listOf("black" to "Black", "white" to "White", "yellow" to "Yellow"),
            settings.subtitleOutlineColor,
        ) { color -> onUpdate { it.copy(subtitleOutlineColor = color) } }
        SettingsToggleRow("Text shadow", settings.subtitleShadowEnabled) { enabled ->
            onUpdate { it.copy(subtitleShadowEnabled = enabled) }
        }
        Text(
            "Vertical position · ${(settings.subtitleVerticalPosition * 100).roundToInt()}%",
            color = EsperColors.Muted,
        )
        Slider(
            value = settings.subtitleVerticalPosition,
            onValueChange = { value -> onUpdate { it.copy(subtitleVerticalPosition = value) } },
            valueRange = 0.05f..0.45f,
            colors = playerSliderColors(),
        )
        SettingsToggleRow("Enable subtitles by default", settings.subtitlesEnabledByDefault) { enabled ->
            onUpdate { it.copy(subtitlesEnabledByDefault = enabled) }
        }
        Text(
            "Subtitle timing is stored per title when a supported external SRT or WebVTT track is selected.",
            color = EsperColors.Muted,
            style = MaterialTheme.typography.bodySmall,
        )

        SettingsSection("Episodes")
        SettingsToggleRow("Automatically play next episode", settings.autoPlayNextEpisode) { enabled ->
            onUpdate { it.copy(autoPlayNextEpisode = enabled) }
        }
        SettingsChoiceRow(
            "Next episode countdown",
            listOf(3, 5, 8, 10, 15, 20).map { it to "${it}s" },
            settings.nextEpisodeCountdownSeconds,
        ) { seconds -> onUpdate { it.copy(nextEpisodeCountdownSeconds = seconds) } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> SettingsChoiceRow(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = EsperColors.Muted)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            options.forEach { (value, label) ->
                FilterChip(
                    selected = selected == value,
                    onClick = { onSelect(value) },
                    label = { Text(label) },
                )
            }
        }
    }
}

@Composable
internal fun SettingsToggleRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, modifier = Modifier.weight(1f), color = EsperColors.Text)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
internal fun SettingsSection(title: String) {
    Text(
        title.uppercase(),
        color = EsperColors.Cyan,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlaybackQueueContent(
    queue: List<PlaybackQueueItem>,
    isTvEpisode: Boolean,
    currentMediaFileId: Long?,
    onSelect: (PlaybackQueueItem) -> Unit,
) {
    val seasons = remember(queue) { queue.mapNotNull { it.seasonNumber }.distinct().sorted() }
    var selectedSeason by remember(queue) { mutableStateOf<Int?>(null) }
    val visibleItems = remember(queue, selectedSeason) {
        if (selectedSeason == null) queue else queue.filter { it.seasonNumber == selectedSeason }
    }

    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(max = 680.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            if (isTvEpisode) "Episodes" else "Playback queue",
            style = MaterialTheme.typography.titleLarge,
            color = EsperColors.Text,
        )
        if (isTvEpisode && seasons.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = selectedSeason == null,
                    onClick = { selectedSeason = null },
                    label = { Text("All seasons") },
                )
                seasons.forEach { season ->
                    FilterChip(
                        selected = selectedSeason == season,
                        onClick = { selectedSeason = season },
                        label = { Text("Season $season") },
                    )
                }
            }
        }
        if (visibleItems.isEmpty()) {
            Text("No playable items are available.", color = EsperColors.Muted)
        } else {
            LazyColumn(
                Modifier.fillMaxWidth().heightIn(max = 540.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(visibleItems, key = { it.mediaFile.id }) { item ->
                    PlaybackQueueRow(
                        item = item,
                        selected = item.mediaFile.id == currentMediaFileId,
                        onClick = { onSelect(item) },
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
internal fun PlaybackQueueRow(
    item: PlaybackQueueItem,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val artwork: ArtworkRequest = when {
        item.episode != null -> ArtworkRequests.episode(item.episode, item.show?.title ?: item.title)
        item.movie != null -> ArtworkRequests.moviePoster(item.movie)
        else -> ArtworkRequests.local(item.title)
    }
    val statusText = when {
        item.status?.isWatched == true -> "Watched"
        (item.status?.positionMs ?: 0L) > 0L ->
            "In progress · ${formatTime(item.status?.positionMs ?: 0L)}"
        else -> "Not started"
    }
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) EsperColors.Cyan.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ArtworkImage(
                request = artwork,
                contentDescription = "${item.title} artwork",
                modifier = Modifier.size(width = 72.dp, height = 52.dp),
            )
            Column(
                Modifier.weight(1f).padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    item.title,
                    color = if (selected) EsperColors.Cyan else EsperColors.Text,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                item.subtitle?.let {
                    Text(it, color = EsperColors.Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                }
                Text(statusText, color = EsperColors.Muted, style = MaterialTheme.typography.labelSmall)
            }
            if (selected) {
                EsperIcon(EsperGlyph.PLAY, "Now playing", Modifier.size(20.dp), EsperColors.Cyan)
            } else if (item.status?.isWatched == true) {
                EsperIcon(EsperGlyph.CHECK, "Watched", Modifier.size(20.dp), EsperColors.Cyan)
            }
        }
        val progress = item.status?.takeIf { !it.isWatched && it.durationMs > 0 }
            ?.let { (it.positionMs.toFloat() / it.durationMs).coerceIn(0f, 1f) }
        progress?.let {
            LinearProgressIndicator(
                progress = { it },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                color = EsperColors.Cyan,
                trackColor = EsperColors.SurfaceHigh,
            )
        }
    }
}

@Composable
internal fun playerSliderColors() = SliderDefaults.colors(
    thumbColor = EsperColors.Cyan,
    activeTrackColor = EsperColors.Cyan,
    inactiveTrackColor = EsperColors.Text.copy(alpha = 0.25f),
)