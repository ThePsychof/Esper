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
import com.thepsychof.esper.ui.theme.EsperGlass
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.SolidColor
import kotlin.math.roundToInt
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect

@Composable
internal fun PlayerSettingsPanel(
    settings: PlayerSettings,
    onUpdate: ((PlayerSettings) -> PlayerSettings) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SettingsSection("Playback")
        PanelCard {
            SettingsChoiceRow(
                "Starting speed",
                playbackSpeeds.map { it to "${speedText(it)}×" },
                settings.defaultSpeed,
            ) { speed -> onUpdate { it.copy(defaultSpeed = speed) } }
            SettingsChoiceRow(
                "Double-tap seek",
                listOf(5, 10, 15, 30).map { it to "${it}s" },
                settings.doubleTapSeekSeconds,
            ) { seconds -> onUpdate { it.copy(doubleTapSeekSeconds = seconds) } }
            SettingsChoiceRow(
                "Hide controls after",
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
        }

        SettingsSection("Gestures")
        PanelCard {
            SettingsToggleRow("Brightness swipe (left side)", settings.brightnessGesturesEnabled) { enabled ->
                onUpdate { it.copy(brightnessGesturesEnabled = enabled) }
            }
            SettingsToggleRow("Volume swipe (right side)", settings.volumeGesturesEnabled) { enabled ->
                onUpdate { it.copy(volumeGesturesEnabled = enabled) }
            }
        }

        SettingsSection("Episodes")
        PanelCard {
            SettingsToggleRow("Play the next episode automatically", settings.autoPlayNextEpisode) { enabled ->
                onUpdate { it.copy(autoPlayNextEpisode = enabled) }
            }
            SettingsChoiceRow(
                "Countdown before it starts",
                listOf(3, 5, 8, 10, 15, 20).map { it to "${it}s" },
                settings.nextEpisodeCountdownSeconds,
            ) { seconds -> onUpdate { it.copy(nextEpisodeCountdownSeconds = seconds) } }
        }

        Text(
            "Subtitle style, size and timing are in the subtitles panel (CC button).",
            color = EsperColors.Muted,
            style = MaterialTheme.typography.bodySmall,
        )
    }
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
    var selectedSeason by remember(queue) {
        mutableStateOf(
            if (isTvEpisode) queue.firstOrNull { it.mediaFile.id == currentMediaFileId }?.seasonNumber else null,
        )
    }
    val visibleItems = remember(queue, selectedSeason) {
        if (selectedSeason == null) queue else queue.filter { it.seasonNumber == selectedSeason }
    }
    val listState = rememberLazyListState()
    LaunchedEffect(visibleItems) {
        val index = visibleItems.indexOfFirst { it.mediaFile.id == currentMediaFileId }
        if (index > 0) listState.scrollToItem(index - 1)
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (isTvEpisode && seasons.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PillChoice("All", selectedSeason == null) { selectedSeason = null }
                seasons.forEach { season ->
                    PillChoice("Season $season", selectedSeason == season) { selectedSeason = season }
                }
            }
        }
        if (visibleItems.isEmpty()) {
            Text("No playable items are available.", color = EsperColors.Muted)
        } else {
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f, fill = false),
                state = listState,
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
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (selected) SolidColor(EsperColors.Cyan.copy(alpha = 0.14f))
                else EsperGlass.Fill,
            )
            .border(
                1.dp,
                if (selected) SolidColor(EsperColors.Cyan.copy(alpha = 0.55f)) else EsperGlass.Edge,
                RoundedCornerShape(16.dp),
            )
            .clickable(onClick = onClick)
            .padding(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ArtworkImage(
                request = artwork,
                contentDescription = "${item.title} artwork",
                modifier = Modifier.size(width = 72.dp, height = 52.dp).clip(RoundedCornerShape(10.dp)),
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
                Text(
                    statusText,
                    color = if (selected) EsperColors.Cyan.copy(alpha = 0.8f) else EsperColors.Muted,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            if (selected) {
                EsperIcon(EsperGlyph.PLAY, "Now playing", Modifier.size(20.dp), EsperColors.Cyan)
            } else if (item.status?.isWatched == true) {
                EsperIcon(EsperGlyph.CHECK, "Watched", Modifier.size(20.dp), EsperColors.Muted)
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