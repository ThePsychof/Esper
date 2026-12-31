package com.thepsychof.esper.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Checkbox
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Spacer
import androidx.activity.compose.BackHandler
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.thepsychof.esper.data.BrowseRepository
import com.thepsychof.esper.data.DatabaseProvider
import com.thepsychof.esper.data.matchTmdbCandidate
import kotlinx.coroutines.launch
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.thepsychof.esper.data.BrowseEntry
import com.thepsychof.esper.data.episodeIdentifier
import com.thepsychof.esper.data.episodeNumbers
import com.thepsychof.esper.data.isNasUri
import com.thepsychof.esper.data.preferPhoneCopies
import com.thepsychof.esper.data.MediaFile
import com.thepsychof.esper.data.WatchState
import com.thepsychof.esper.ui.BrowseViewModel
import com.thepsychof.esper.ui.QuickSyncViewModel
import com.thepsychof.esper.data.TraktRatings
import com.thepsychof.esper.ui.components.ArtworkImage
import com.thepsychof.esper.ui.components.ArtworkRequests
import com.thepsychof.esper.ui.components.TitleCardLayout
import com.thepsychof.esper.ui.components.ContentHeading
import com.thepsychof.esper.ui.components.EmptyCinemaState
import com.thepsychof.esper.ui.components.EsperGlyph
import com.thepsychof.esper.ui.components.EsperIcon
import com.thepsychof.esper.ui.components.MediaDeleteRequests
import com.thepsychof.esper.ui.components.RatingButton
import com.thepsychof.esper.ui.theme.EsperColors
import com.thepsychof.esper.ui.theme.EsperGlass
import com.thepsychof.esper.ui.theme.esperGlass
import com.thepsychof.esper.ui.components.EsperDropdownMenu
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer

@Composable
@OptIn(ExperimentalLayoutApi::class)
fun MediaDetailsScreen(
    mediaFileId: Long,
    onPlay: (MediaFile) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BrowseViewModel = viewModel(),
) {
    val allEntries by viewModel.entries.collectAsStateWithLifecycle()
    val entries = remember(allEntries) { allEntries.preferPhoneCopies() }
    val offlineNas = rememberOfflineNas()
    val candidates by viewModel.candidates.collectAsStateWithLifecycle()
    val loadingKey by viewModel.loadingKey.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    var siblingIds by rememberSaveable(mediaFileId) { mutableStateOf(ArrayList<Long>()) }
    var lastEntry by remember(mediaFileId) { mutableStateOf<BrowseEntry?>(null) }
    val currentEntry = entries.firstOrNull { it.file.id == mediaFileId }
        ?: allEntries.firstOrNull { it.file.id == mediaFileId }
        ?: entries.firstOrNull { it.file.id in siblingIds }
    SideEffect {
        if (currentEntry != null) {
            lastEntry = currentEntry
            currentEntry.show?.let { currentShow ->
                siblingIds = ArrayList(
                    entries.filter { it.show?.id == currentShow.id }.map { it.file.id },
                )
            }
        }
    }
    val entry = currentEntry ?: lastEntry
    val deleted = currentEntry == null
    if (entry == null) {
        Column(modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            OutlinedButton(onClick = onBack) {
                EsperIcon(EsperGlyph.BACK, null, Modifier.size(18.dp), EsperColors.Text)
                Text("Back")
            }
            EmptyCinemaState(
                title = "This item is unavailable",
                description = "The file may have been removed from its selected folder.",
            )
        }
        return
    }

    val show = entry.show
    val showEntries = entries.filter { show != null && it.show?.id == show.id }
    val orderedEpisodes = showEntries.sortedWith(
        compareBy({ it.season?.seasonNumber ?: Int.MAX_VALUE }, { it.episode?.episodeNumber ?: Int.MAX_VALUE }),
    )
    val allEpisodesWatched = orderedEpisodes.isNotEmpty() && orderedEpisodes.all { it.status?.isWatched == true }
    val playTarget: BrowseEntry = if (show == null) {
        entry
    } else {
        val inProgress = orderedEpisodes
            .filter { it.status?.isWatched != true && (it.status?.positionMs ?: 0L) > 0L }
            .maxByOrNull { it.status?.updatedAt ?: 0L }
        val lastWatchedIndex = orderedEpisodes.indexOfLast { it.status?.isWatched == true }
        val afterLastWatched = if (lastWatchedIndex >= 0) {
            orderedEpisodes.drop(lastWatchedIndex + 1).firstOrNull { it.status?.isWatched != true }
        } else {
            null
        }
        inProgress ?: afterLastWatched ?: orderedEpisodes.firstOrNull() ?: entry
    }
    val hasProgress = if (show == null) {
        (entry.status?.positionMs ?: 0L) > 0L && entry.status?.isWatched != true
    } else {
        !allEpisodesWatched && orderedEpisodes.any {
            it.status?.isWatched == true || (it.status?.positionMs ?: 0L) > 0L
        }
    }
    val playLabel = if (hasProgress) "Continue" else "Play"
    val title = entry.movie?.title ?: show?.title ?: entry.file.displayName.substringBeforeLast('.')
    val year = entry.movie?.year?.toString() ?: show?.firstAirDate?.take(4)
    val description = entry.movie?.overview ?: show?.overview
        ?: "This item is part of your local library. Use Library's MT action to identify its metadata."
    val backdrop = when {
        entry.movie != null -> ArtworkRequests.movieBackdrop(entry.movie)
        show != null -> ArtworkRequests.showBackdrop(show, entry.file.id)
        else -> ArtworkRequests.local(title, TitleCardLayout.LANDSCAPE)
    }
    val poster = when {
        entry.movie != null -> ArtworkRequests.moviePoster(entry.movie)
        show != null -> ArtworkRequests.showPoster(show, entry.file.id)
        else -> ArtworkRequests.local(title)
    }
    val detailsArtworkHeight = (LocalConfiguration.current.screenHeightDp.dp * 0.42f)
        .coerceIn(220.dp, 330.dp)
    val metadataKey = when {
        entry.movie != null -> "movie:${entry.movie.id}"
        show != null -> "show:${show.id}"
        else -> "file:${entry.file.id}"
    }
    val canManuallyMatch = !deleted && when {
        entry.movie != null -> entry.movie.tmdbId == null
        show != null -> show.tmdbId == null
        else -> false
    }
    var manualMetadataTitle by remember(entry.file.id, title) { mutableStateOf(title) }
    var menuOpen by remember { mutableStateOf(false) }
    val quickSync: QuickSyncViewModel = viewModel()
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var searchRequested by remember(entry.file.id) { mutableStateOf(false) }
    var rematching by remember(entry.file.id) { mutableStateOf(false) }

    LaunchedEffect(candidates[metadataKey], loadingKey) {
        val results = candidates[metadataKey]
        if (!searchRequested || loadingKey == metadataKey || results == null) return@LaunchedEffect
        searchRequested = false
        if (rematching || error != null) return@LaunchedEffect
        matchTmdbCandidate(manualMetadataTitle, entry.movie?.year, results).candidate
            ?.let { viewModel.choose(entry, it) }
    }

    var selection by rememberSaveable(mediaFileId) { mutableStateOf(ArrayList<Long>()) }
    val selectedEpisodes = orderedEpisodes.filter { it.file.id in selection }
    val selectedIds = selectedEpisodes.map { it.file.id }.toSet()
    val selecting = selectedIds.isNotEmpty()
    fun toggle(id: Long) {
        selection = ArrayList(if (id in selection) selection - id else selection + id)
    }
    fun clearSelection() {
        selection = ArrayList()
    }
    BackHandler(enabled = selecting) { clearSelection() }

    Box(modifier.fillMaxSize()) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            bottom = LocalBottomBarSpace.current + if (selecting) 130.dp else 0.dp,
        ),
    ) {
        item {
            Box(Modifier.fillMaxWidth().height(detailsArtworkHeight)) {
                ArtworkImage(
                    request = backdrop,
                    contentDescription = "$title backdrop",
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                Brush.verticalGradient(0.35f to Color.Black, 1f to Color.Transparent),
                                blendMode = BlendMode.DstIn,
                            )
                        },
                )
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            0f to EsperColors.Background.copy(alpha = 0.02f),
                            0.44f to EsperColors.Background.copy(alpha = 0.4f),
                            1f to Color.Transparent,
                        ),
                    ),
                )
                OutlinedButton(
                    onClick = onBack,
                    modifier = Modifier.align(Alignment.TopStart).padding(18.dp),
                    border = BorderStroke(1.dp, EsperGlass.Edge),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = EsperColors.Background.copy(alpha = 0.6f),
                    ),
                ) {
                    EsperIcon(EsperGlyph.BACK, null, Modifier.size(18.dp), EsperColors.Text)
                    Text("Back")
                }
                if (!deleted) Box(Modifier.align(Alignment.TopEnd).padding(14.dp)) {
                    IconButton(
                        onClick = { menuOpen = true },
                        modifier = Modifier
                            .esperGlass(CircleShape)
                            .semantics { contentDescription = "More options" },
                    ) {
                        Text("⋮", color = EsperColors.Text, fontSize = 24.sp)
                    }
                    EsperDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        val watched = entry.status?.isWatched == true
                        DropdownMenuItem(
                            text = {
                                Text(
                                    when {
                                        show != null && watched -> "Episode unwatched"
                                        show != null -> "Episode watched"
                                        watched -> "Unwatched"
                                        else -> "Watched"
                                    },
                                )
                            },
                            leadingIcon = {
                                EsperIcon(
                                    if (watched) EsperGlyph.CLEAR_ALL else EsperGlyph.DONE_ALL,
                                    null,
                                    Modifier.size(20.dp),
                                    if (watched) EsperColors.Muted else EsperColors.Cyan,
                                )
                            },
                            onClick = {
                                menuOpen = false
                                viewModel.setFileStatus(
                                    entry.file.id,
                                    if (watched) WatchState.NONE else WatchState.FINISHED,
                                )
                            },
                        )
                        if (show != null) {
                            DropdownMenuItem(
                                text = { Text("Show watched") },
                                leadingIcon = { EsperIcon(EsperGlyph.DONE_ALL, null, Modifier.size(20.dp), EsperColors.Cyan) },
                                onClick = {
                                    menuOpen = false
                                    viewModel.setShowStatus(show.id, WatchState.FINISHED)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Show unwatched") },
                                leadingIcon = { EsperIcon(EsperGlyph.CLEAR_ALL, null, Modifier.size(20.dp), EsperColors.Muted) },
                                onClick = {
                                    menuOpen = false
                                    viewModel.setShowStatus(show.id, WatchState.NONE)
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(if (show != null) "Sync show" else "Sync") },
                            leadingIcon = { EsperIcon(EsperGlyph.SYNC, null, Modifier.size(20.dp), EsperColors.Violet) },
                            onClick = {
                                menuOpen = false
                                if (show != null) {
                                    quickSync.syncFiles(
                                        allEntries.filter { it.show?.id == show.id }.map { it.file.id }.toSet(),
                                        includeShows = true,
                                    )
                                } else {
                                    quickSync.syncFiles(setOf(entry.file.id), includeShows = false)
                                }
                            },
                        )
                        if (entry.movie?.tmdbId != null || show?.tmdbId != null) {
                            DropdownMenuItem(
                                text = { Text("Wrong match?") },
                                leadingIcon = { EsperIcon(EsperGlyph.REFRESH, null, Modifier.size(20.dp), EsperColors.Muted) },
                                onClick = {
                                    menuOpen = false
                                    rematching = true
                                    scope.launch {
                                        BrowseRepository(DatabaseProvider.get(context)).clearMatch(entry)
                                    }
                                },
                            )
                        }
                        if (show != null) {
                            DropdownMenuItem(
                                text = { Text("Delete show", color = EsperColors.Error) },
                                leadingIcon = { EsperIcon(EsperGlyph.TRASH, null, Modifier.size(20.dp), EsperColors.Error) },
                                onClick = {
                                    menuOpen = false
                                    MediaDeleteRequests.showHandler(
                                        allEntries.filter { it.show?.id == show.id }.map { it.file.id },
                                        title,
                                    )
                                },
                            )
                        }
                        UpdateLinkMenuItem(entry.file) { menuOpen = false }
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (show != null) "Delete episode" else "Delete",
                                    color = EsperColors.Error,
                                )
                            },
                            leadingIcon = { EsperIcon(EsperGlyph.TRASH, null, Modifier.size(20.dp), EsperColors.Error) },
                            onClick = {
                                menuOpen = false
                                MediaDeleteRequests.handler(entry.file.id, entry.file.displayName)
                            },
                        )
                    }
                }
                Column(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        if (show != null) "SERIES FROM YOUR LIBRARY" else "FROM YOUR LIBRARY",
                        style = MaterialTheme.typography.labelMedium,
                        color = EsperColors.Cyan,
                    )
                    Text(title, style = MaterialTheme.typography.headlineLarge, color = EsperColors.Text)
                    Text(
                        listOfNotNull(year, entry.movie?.let { "Movie" }, show?.let { "${showEntries.size} episodes" })
                            .joinToString("  ·  "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = EsperColors.Muted,
                    )
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ArtworkImage(
                        poster,
                        "$title poster",
                        Modifier
                            .size(width = 92.dp, height = 136.dp)
                            .nasTagged(listOf(playTarget.file))
                            .border(1.dp, EsperGlass.Edge, RoundedCornerShape(16.dp)),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(title, style = MaterialTheme.typography.titleLarge)
                        Text(
                            listOfNotNull(year, entry.movie?.let { "Movie" }, show?.let { "TV series" })
                                .joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = EsperColors.Muted,
                        )
                    }
                }
                Text(description, style = MaterialTheme.typography.bodyLarge, color = EsperColors.Text)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(onClick = { onPlay(playTarget.file) }, enabled = !deleted) {
                        EsperIcon(EsperGlyph.PLAY, null, Modifier.size(18.dp), EsperColors.Background)
                        Text(playLabel)
                    }
                    val ratingKey = when {
                        show != null -> TraktRatings.showKey(show.id)
                        entry.movie != null -> TraktRatings.movieKey(entry.file.id)
                        else -> null
                    }
                    if (ratingKey != null) RatingButton(ratingKey, title)
                }
                if (canManuallyMatch) {
                    OutlinedTextField(
                        value = manualMetadataTitle,
                        onValueChange = { manualMetadataTitle = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Manual metadata title") },
                        singleLine = true,
                    )
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (canManuallyMatch) {
                        OutlinedButton(
                            onClick = {
                                searchRequested = true
                                viewModel.search(entry, manualMetadataTitle)
                            },
                            enabled = loadingKey != metadataKey && manualMetadataTitle.isNotBlank(),
                        ) {
                            if (loadingKey == metadataKey) CircularProgressIndicator(Modifier.size(16.dp))
                            else Text("Search TMDB")
                        }
                    }
                }
                if (canManuallyMatch) {
                    error?.let {
                        Text(it, color = EsperColors.Error, style = MaterialTheme.typography.bodySmall)
                    }
                    candidates[metadataKey].orEmpty().forEach { candidate ->
                        OutlinedButton(
                            onClick = { viewModel.choose(entry, candidate) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                "Use ${candidate.title}${candidate.year?.let { " ($it)" }.orEmpty()}",
                                maxLines = 1,
                            )
                        }
                    }
                    if (candidates.containsKey(metadataKey) && candidates[metadataKey].isNullOrEmpty()) {
                        Text(
                            "No matches. Edit the title and try again.",
                            color = EsperColors.Muted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                Text(
                    when {
                        deleted -> "Deleted from your phone"
                        isNasUri(playTarget.file.contentUri) && playTarget.file.folderId in offlineNas ->
                            "NAS offline"
                        entry.status?.isWatched == true -> "Finished"
                        entry.status != null -> "Continue watching · ${entry.status.positionMs / 60_000} min"
                        else -> "Not started"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (entry.status?.isWatched == true) EsperColors.Cyan else EsperColors.Muted,
                )
            }
        }
        if (show != null) {
            item {
                ContentHeading(
                    "Episodes",
                    modifier = Modifier.padding(horizontal = 20.dp),
                    trailing = "${showEntries.count { it.status?.isWatched == true }} / ${showEntries.size} watched",
                )
            }
            showEntries.groupBy { it.season?.seasonNumber }.toSortedMap(compareBy { it ?: Int.MAX_VALUE })
                .forEach { (seasonNumber, episodes) ->
                    val seasonId = episodes.firstNotNullOfOrNull { it.season?.id }
                    item(key = "season-header-$seasonNumber") {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                buildString {
                                    append(if (seasonNumber == null) "Season unknown" else "Season $seasonNumber")
                                    append(" · ")
                                    append(episodes.size)
                                    append(if (episodes.size == 1) " episode" else " episodes")
                                },
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (seasonId != null) {
                                var seasonMenu by remember { mutableStateOf(false) }
                                Box {
                                    IconButton(
                                        onClick = { seasonMenu = true },
                                        modifier = Modifier.semantics { contentDescription = "Season options" },
                                    ) {
                                        Text("⋮", color = EsperColors.Muted, fontSize = 22.sp)
                                    }
                                    EsperDropdownMenu(expanded = seasonMenu, onDismissRequest = { seasonMenu = false }) {
                                        DropdownMenuItem(
                                            text = { Text("Select") },
                                            leadingIcon = { EsperIcon(EsperGlyph.DONE_ALL, null, Modifier.size(20.dp), EsperColors.Violet) },
                                            onClick = {
                                                seasonMenu = false
                                                selection = ArrayList((selection + episodes.map { it.file.id }).distinct())
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Watched") },
                                            leadingIcon = { EsperIcon(EsperGlyph.DONE_ALL, null, Modifier.size(20.dp), EsperColors.Cyan) },
                                            onClick = {
                                                seasonMenu = false
                                                viewModel.setSeasonStatus(seasonId, WatchState.FINISHED)
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Unwatched") },
                                            leadingIcon = { EsperIcon(EsperGlyph.CLEAR_ALL, null, Modifier.size(20.dp), EsperColors.Muted) },
                                            onClick = {
                                                seasonMenu = false
                                                viewModel.setSeasonStatus(seasonId, WatchState.NONE)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    items(episodes.sortedBy { it.episode?.episodeNumber }, key = { "episode-${it.file.id}" }) { episode ->
                        EpisodeDetailRow(
                            episode,
                            onPlay,
                            viewModel,
                            selecting = selecting,
                            selected = episode.file.id in selectedIds,
                            onToggle = { toggle(episode.file.id) },
                        )
                    }
                }
        }
    }
    if (selecting) {
        val bulkSync: QuickSyncViewModel = viewModel()
        fun setSelectedStatus(state: WatchState) {
            selectedEpisodes.forEach { item ->
                item.episode?.let { viewModel.setEpisodeStatus(it.id, state) }
            }
            clearSelection()
        }
        Surface(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, bottom = LocalBottomBarSpace.current + 8.dp),
            color = EsperColors.Background,
            contentColor = EsperColors.Text,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, EsperGlass.Edge),
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${selectedIds.size} selected", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { selection = ArrayList(orderedEpisodes.map { it.file.id }) }) {
                        Text("All")
                    }
                    TextButton(onClick = { clearSelection() }) { Text("Cancel") }
                }
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { setSelectedStatus(WatchState.FINISHED) }) { Text("Watched") }
                    TextButton(onClick = { setSelectedStatus(WatchState.NONE) }) { Text("Unwatched") }
                    TextButton(
                        onClick = {
                            bulkSync.syncFiles(selectedIds, includeShows = false)
                            clearSelection()
                        },
                    ) { Text("Sync") }
                    TextButton(
                        onClick = {
                            MediaDeleteRequests.showHandler(
                                selectedIds.toList(),
                                title,
                            )
                        },
                    ) { Text("Delete", color = EsperColors.Error) }
                }
            }
        }
    }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EpisodeDetailRow(
    entry: BrowseEntry,
    onPlay: (MediaFile) -> Unit,
    viewModel: BrowseViewModel,
    selecting: Boolean,
    selected: Boolean,
    onToggle: () -> Unit,
) {
    val episode = entry.episode
    var menuOpen by remember { mutableStateOf(false) }
    val quickSync: QuickSyncViewModel = viewModel()
    val watched = entry.status?.isWatched == true
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 5.dp)
            .nasTagged(listOf(entry.file))
            .esperGlass(RoundedCornerShape(14.dp))
            .then(
                if (selected) Modifier.border(1.5.dp, EsperColors.Cyan, RoundedCornerShape(14.dp))
                else Modifier,
            )
            .combinedClickable(
                onClick = { if (selecting) onToggle() else onPlay(entry.file) },
                onLongClick = { if (selecting) onToggle() else menuOpen = true },
            ),
        color = Color.Transparent,
        contentColor = EsperColors.Text,
        shape = RoundedCornerShape(14.dp),
    ) {
        Row(
            Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkImage(
                ArtworkRequests.episode(
                    episode,
                    entry.show?.title ?: entry.file.displayName.substringBeforeLast('.'),
                ),
                "Episode thumbnail",
                Modifier.size(width = 112.dp, height = 68.dp),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "${episode?.let {
                        if (it.episodeNumbers().size > 1) {
                            episodeIdentifier(it.episodeNumber, it.episodeNumbers().drop(1))
                        } else {
                            "E${it.episodeNumber}"
                        }
                    } ?: "E?"} · ${episode?.title ?: entry.file.displayName}",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                )
                Text(
                    if (entry.status?.isWatched == true) "Watched" else "Not watched",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (entry.status?.isWatched == true) EsperColors.Cyan else EsperColors.Muted,
                )
            }
            if (selecting) {
                Checkbox(checked = selected, onCheckedChange = { onToggle() })
            } else Box {
                IconButton(
                    onClick = { menuOpen = true },
                    modifier = Modifier.semantics { contentDescription = "Episode options" },
                ) {
                    Text("⋮", color = EsperColors.Muted, fontSize = 22.sp)
                }
                EsperDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Select") },
                        leadingIcon = { EsperIcon(EsperGlyph.DONE_ALL, null, Modifier.size(20.dp), EsperColors.Violet) },
                        onClick = {
                            menuOpen = false
                            onToggle()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(if (watched) "Unwatched" else "Watched") },
                        leadingIcon = {
                            EsperIcon(
                                if (watched) EsperGlyph.CLEAR_ALL else EsperGlyph.DONE_ALL,
                                null,
                                Modifier.size(20.dp),
                                if (watched) EsperColors.Muted else EsperColors.Cyan,
                            )
                        },
                        enabled = episode != null,
                        onClick = {
                            menuOpen = false
                            episode?.let {
                                viewModel.setEpisodeStatus(
                                    it.id,
                                    if (watched) WatchState.NONE else WatchState.FINISHED,
                                )
                            }
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Sync") },
                        leadingIcon = { EsperIcon(EsperGlyph.SYNC, null, Modifier.size(20.dp), EsperColors.Violet) },
                        onClick = {
                            menuOpen = false
                            quickSync.syncFiles(setOf(entry.file.id), includeShows = false)
                        },
                    )
                    UpdateLinkMenuItem(entry.file) { menuOpen = false }
                    DropdownMenuItem(
                        text = { Text("Delete", color = EsperColors.Error) },
                        leadingIcon = { EsperIcon(EsperGlyph.TRASH, null, Modifier.size(20.dp), EsperColors.Error) },
                        onClick = {
                            menuOpen = false
                            MediaDeleteRequests.handler(entry.file.id, entry.file.displayName)
                        },
                    )
                }
            }
        }
    }
}
