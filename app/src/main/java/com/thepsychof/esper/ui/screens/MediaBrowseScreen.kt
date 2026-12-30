package com.thepsychof.esper.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.thepsychof.esper.data.BrowseEntry
import com.thepsychof.esper.data.ContinueWatchingItem
import com.thepsychof.esper.data.localEpisodesByShow
import com.thepsychof.esper.data.preferPhoneCopies
import com.thepsychof.esper.data.MediaFile
import com.thepsychof.esper.data.WatchState
import com.thepsychof.esper.data.episodeIdentifier
import com.thepsychof.esper.data.episodeNumbers
import com.thepsychof.esper.data.seasonEpisodeIdentifier
import com.thepsychof.esper.ui.AppRefreshViewModel
import com.thepsychof.esper.ui.BrowseViewModel
import com.thepsychof.esper.ui.PlaybackStatusViewModel
import com.thepsychof.esper.ui.QuickSyncViewModel
import com.thepsychof.esper.ui.components.ContentHeading
import com.thepsychof.esper.ui.components.EmptyCinemaState
import com.thepsychof.esper.ui.components.EsperDropdownMenu
import com.thepsychof.esper.ui.components.EsperGlyph
import com.thepsychof.esper.ui.components.EsperIcon
import com.thepsychof.esper.ui.components.HeroBanner
import com.thepsychof.esper.ui.components.IconAction
import com.thepsychof.esper.ui.components.SearchHeader
import androidx.compose.foundation.layout.Spacer
import com.thepsychof.esper.ui.components.MediaDeleteRequests
import com.thepsychof.esper.ui.components.NeonPullToRefreshBox
import com.thepsychof.esper.ui.components.PosterCard
import com.thepsychof.esper.ui.components.ArtworkRequest
import com.thepsychof.esper.ui.components.ArtworkRequests
import com.thepsychof.esper.ui.components.TitleCardLayout
import com.thepsychof.esper.ui.theme.EsperColors
import com.thepsychof.esper.ui.theme.EsperGlass
import com.thepsychof.esper.ui.theme.esperGlass
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton

enum class BrowseSection { HOME, MOVIES, SHOWS, UNKNOWN }

internal val LocalBottomBarSpace = androidx.compose.runtime.compositionLocalOf { 74.dp }

/** Height of the floating cyberpunk top bar; legacy keeps content below its bar. */
internal val TopBarSpace: androidx.compose.ui.unit.Dp
    get() = if (com.thepsychof.esper.ui.theme.EsperThemeStore.legacy) 0.dp else 68.dp

private enum class MovieSort(val label: String) {
    RECENTLY_ADDED("Recently added"),
    TITLE("Title"),
    YEAR("Release year"),
}

@Composable
fun MediaBrowseScreen(
    section: BrowseSection,
    appRefreshViewModel: AppRefreshViewModel,
    onPlay: (MediaFile) -> Unit,
    onOpenVideo: (() -> Unit)? = null,
    onOpenDetails: (Long) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: BrowseViewModel = viewModel(),
) {
    val allEntries by viewModel.entries.collectAsStateWithLifecycle()
    val entries = remember(allEntries) { allEntries.preferPhoneCopies() }
    rememberOfflineNas()
    val candidates by viewModel.candidates.collectAsStateWithLifecycle()
    val loadingKey by viewModel.loadingKey.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val refreshState by appRefreshViewModel.state.collectAsStateWithLifecycle()
    val movies = entries.filter { it.movie != null }
    val showEpisodes = entries.filter { it.show != null && it.episode != null }
    val shows = showEpisodes.distinctBy { it.show?.id }
    val unknown = entries.filter { it.isUnknown }.sortedByDescending { it.file.addedAt }

    when (section) {
        BrowseSection.HOME -> HomeCinemaScreen(
            allEntries = allEntries,
            entries = entries,
            unknown = unknown,
            error = error ?: refreshState.error,
            refreshing = refreshState.running,
            onRefresh = appRefreshViewModel::refresh,
            tmdbUnreachable = refreshState.tmdbUnreachable,
            onPlay = onPlay,
            onOpenVideo = onOpenVideo,
            onOpenDetails = onOpenDetails,
        )
        BrowseSection.MOVIES -> MovieBrowseScreen(
            entries = movies,
            onOpenDetails = onOpenDetails,
            viewModel = viewModel,
            refreshing = refreshState.running,
            refreshError = refreshState.error,
            onRefresh = appRefreshViewModel::refresh,
            tmdbUnreachable = refreshState.tmdbUnreachable,
        )
        BrowseSection.SHOWS -> ShowBrowseScreen(
            entries = showEpisodes,
            onOpenDetails = onOpenDetails,
            viewModel = viewModel,
            refreshing = refreshState.running,
            refreshError = refreshState.error,
            onRefresh = appRefreshViewModel::refresh,
            tmdbUnreachable = refreshState.tmdbUnreachable,
        )
        BrowseSection.UNKNOWN -> UnknownBrowseScreen(
            entries = unknown,
            onPlay = onPlay,
            onSearch = viewModel::search,
            onChoose = viewModel::choose,
            candidates = candidates,
            loadingKey = loadingKey,
            error = error ?: refreshState.error,
            refreshing = refreshState.running,
            onRefresh = appRefreshViewModel::refresh,
            tmdbUnreachable = refreshState.tmdbUnreachable,
        )
    }
}

@Composable
private fun HomeCinemaScreen(
    allEntries: List<BrowseEntry>,
    entries: List<BrowseEntry>,
    unknown: List<BrowseEntry>,
    error: String?,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    tmdbUnreachable: Boolean = false,
    onPlay: (MediaFile) -> Unit,
    onOpenVideo: (() -> Unit)?,
    onOpenDetails: (Long) -> Unit,
) {
    val continueViewModel: PlaybackStatusViewModel = viewModel()
    val continueItems by continueViewModel.continueWatching.collectAsStateWithLifecycle()
    val continueStoryEntry = remember(entries, continueItems) {
        homeContinueStoryEntry(entries, continueItems)
    }
    val featured = continueStoryEntry
        ?: entries.firstOrNull { it.movie?.backdropPath != null || it.show?.backdropPath != null }
        ?: entries.firstOrNull()
    val recent = entries.sortedByDescending { it.file.addedAt }.take(12)
    val watched = entries.filter { it.status?.isWatched == true }.sortedByDescending { it.status?.updatedAt }.take(12)
    val movies = entries.filter { it.movie != null }
    val shows = entries.filter { it.show != null }.distinctBy { it.show?.id }
    val episodesByShow = remember(entries) { localEpisodesByShow(entries) }

    NeonPullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = onRefresh,
        warning = tmdbUnreachable,
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp + TopBarSpace, bottom = 28.dp + LocalBottomBarSpace.current),
        ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        "Your cinema",
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (onOpenVideo != null) {
                    OutlinedButton(
                        onClick = onOpenVideo,
                        border = BorderStroke(1.dp, EsperGlass.Edge),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = EsperColors.SurfaceHigh.copy(alpha = 0.6f),
                        ),
                    ) {
                        EsperIcon(
                            EsperGlyph.ADD,
                            "Open video",
                            Modifier.size(18.dp),
                            MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
        if (error != null) {
            item { ErrorBanner(error) }
        }
        if (featured != null) {
            item {
                val title = featured.movie?.title ?: featured.show?.title ?: featured.file.displayName
                val detail = featured.movie?.overview ?: featured.show?.overview
                    ?: "A title from your local library. Add TMDB metadata to see more details."
                val artwork = when {
                    featured.movie != null -> ArtworkRequests.movieBackdrop(featured.movie)
                    featured.show != null -> ArtworkRequests.showBackdrop(featured.show, featured.file.id)
                    else -> ArtworkRequests.local(title, TitleCardLayout.LANDSCAPE)
                }
                Box(
                    Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    HeroBanner(
                        artwork = artwork,
                        eyebrow = when {
                            continueStoryEntry != null -> ""
                            featured.movie?.year != null -> "Movie · ${featured.movie.year}"
                            featured.show?.firstAirDate != null -> "Series · ${featured.show.firstAirDate.take(4)}"
                            else -> "From your library"
                        },
                        title = title,
                        description = detail,
                        onPlay = { onPlay(featured.file) },
                        onDetails = { onOpenDetails(featured.file.id) },
                        modifier = Modifier.widthIn(max = 1000.dp).fillMaxWidth(),
                    )
                }
            }
        } else {
            item {
                EmptyCinemaState(
                    title = "Your next favorite is already yours",
                    description = "Choose a folder in Library to build your private cinema.",
                    action = onOpenVideo?.let {
                        @Composable { OutlinedButton(onClick = it) { Text("Open a video") } }
                    },
                )
            }
        }
        if (continueItems.isNotEmpty()) {
            item { ContentHeading("Continue watching", trailing = "${continueItems.size} in progress") }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(continueItems.take(12), key = { "continue-${it.mediaFile.id}" }) { item ->
                        val entry = allEntries.firstOrNull { it.file.id == item.mediaFile.id }
                        val minutes = item.status.positionMs / 60_000
                        PosterCard(
                            menu = if (entry != null) {
                                { dismiss -> EntryActionMenu(entry, onOpenDetails, dismiss, onPlay = onPlay) }
                            } else null,
                            title = entry?.let(::homeEntryTitle)
                                ?: item.mediaFile.displayName.substringBeforeLast('.'),
                            subtitle = entry?.let { "${homeEntrySubtitle(it)} · $minutes min in" }
                                ?: "$minutes min in",
                            artwork = entry?.let(::homeEntryArtwork)
                                ?: ArtworkRequests.local(item.mediaFile.displayName.substringBeforeLast('.')),
                            watched = false,
                            modifier = Modifier.nasTagged(listOf(item.mediaFile)),
                            progress = if (item.status.durationMs > 0) {
                                item.status.positionMs.toFloat() / item.status.durationMs
                            } else null,
                            onClick = { onPlay(item.mediaFile) },
                        )
                    }
                }
            }
        }
        if (recent.isNotEmpty()) {
            item { ContentHeading("Recently added", trailing = "Your local library") }
            item { HomeMediaRow(recent, onOpenDetails, onPlay) }
        }
        if (movies.isNotEmpty()) {
            item { ContentHeading("Your movies", trailing = "${movies.size} titles") }
            item { MediaRow(movies, onOpenDetails) }
        }
        if (shows.isNotEmpty()) {
            item { ContentHeading("Your TV shows", trailing = "${shows.size} shows") }
            item { HomeShowRow(shows, episodesByShow, onOpenDetails) }
        }
        if (watched.isNotEmpty()) {
            item { ContentHeading("Recently watched") }
            item { HomeMediaRow(watched, onOpenDetails, onPlay) }
        }
        if (unknown.isNotEmpty()) {
            item { ContentHeading("Needs identification", trailing = "${unknown.size} files") }
            item { MediaRow(unknown.take(8), onOpenDetails) }
        }
        item {
            Text(
                "Only titles in your local library are shown. Metadata and artwork are provided by TMDB.",
                style = MaterialTheme.typography.labelSmall,
                color = EsperColors.Muted,
                modifier = Modifier.padding(top = 24.dp),
            )
        }
    }
}
}

@Composable
private fun HomeShowRow(
    shows: List<BrowseEntry>,
    episodesByShow: Map<Long, List<BrowseEntry>>,
    onOpenDetails: (Long) -> Unit,
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        items(shows, key = { "home-show-row-${it.file.id}" }) { entry ->
            val show = entry.show!!
            val showEpisodes = episodesByShow[show.id].orEmpty()
            val watched = showEpisodes.count { it.status?.isWatched == true }
            PosterCard(
                menu = { dismiss -> EntryActionMenu(entry, onOpenDetails, dismiss, showLevel = true) },
                title = show.title,
                subtitle = homeShowEpisodeSubtitle(showEpisodes),
                modifier = Modifier.nasTagged(showEpisodes.map { it.file }),
                artwork = ArtworkRequests.showPoster(show, entry.file.id),
                watched = showEpisodes.isNotEmpty() && watched == showEpisodes.size,
                progress = if (showEpisodes.isEmpty()) null else watched.toFloat() / showEpisodes.size,
                onClick = { onOpenDetails(entry.file.id) },
            )
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun MovieBrowseScreen(
    entries: List<BrowseEntry>,
    onOpenDetails: (Long) -> Unit,
    viewModel: BrowseViewModel,
    refreshing: Boolean,
    refreshError: String?,
    onRefresh: () -> Unit,
    tmdbUnreachable: Boolean = false,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf(MovieSort.RECENTLY_ADDED) }
    var sortMenu by remember { mutableStateOf(false) }
    var selectedYear by rememberSaveable { mutableStateOf<Int?>(null) }
    var yearMenu by remember { mutableStateOf(false) }
    val years = entries.mapNotNull { it.movie?.year }.distinct().sortedDescending()
    val filtered = entries.filter { entry ->
        val movie = entry.movie!!
        (query.isBlank() || movie.title.contains(query, ignoreCase = true)) &&
            (selectedYear == null || movie.year == selectedYear)
    }.let { list ->
        when (sort) {
            MovieSort.RECENTLY_ADDED -> list.sortedByDescending { it.file.addedAt }
            MovieSort.TITLE -> list.sortedBy { it.movie?.title?.lowercase() }
            MovieSort.YEAR -> list.sortedByDescending { it.movie?.year ?: 0 }
        }
    }
    NeonPullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = onRefresh,
        warning = tmdbUnreachable,
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 142.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp + TopBarSpace, bottom = 24.dp + LocalBottomBarSpace.current),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            refreshError?.let { message ->
                item(span = { GridItemSpan(maxLineSpan) }) { ErrorBanner(message) }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                SearchHeader("Movies", entries.size, query, { query = it }, "Search your movies")
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box {
                        IconAction(EsperGlyph.SORT, "Sort: ${sort.label}", { sortMenu = true })
                        EsperDropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                            MovieSort.values().forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option.label) },
                                    trailingIcon = if (sort == option) {
                                        { EsperIcon(EsperGlyph.CHECK, "Selected", Modifier.size(18.dp), EsperColors.Cyan) }
                                    } else null,
                                    onClick = { sort = option; sortMenu = false },
                                )
                            }
                        }
                    }
                    if (years.isNotEmpty()) {
                        Box {
                            IconAction(
                                EsperGlyph.CALENDAR,
                                "Filter by year",
                                { yearMenu = true },
                                badge = selectedYear?.toString(),
                            )
                            EsperDropdownMenu(expanded = yearMenu, onDismissRequest = { yearMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("All years") },
                                    onClick = { selectedYear = null; yearMenu = false },
                                )
                                years.forEach { year ->
                                    DropdownMenuItem(
                                        text = { Text(year.toString()) },
                                        onClick = { selectedYear = year; yearMenu = false },
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    BulkWatchStatusActions(
                        onMarkAllWatched = { viewModel.setMovieStatus(WatchState.FINISHED) },
                        onClearStatuses = { viewModel.setMovieStatus(WatchState.NONE) },
                    )
                }
            }
            if (filtered.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyCinemaState(
                        title = if (entries.isEmpty()) "No movies yet" else "No matches",
                        description = if (entries.isEmpty()) {
                            "Scan a folder in Library. Files are grouped into movies when their names include a confident title and year."
                        } else "Try another title or year filter.",
                    )
                }
            } else {
                items(filtered, key = { "movie-grid-${it.file.id}" }) { entry ->
                    val movie = entry.movie!!
                    PosterCard(
                        menu = { dismiss -> EntryActionMenu(entry, onOpenDetails, dismiss) },
                        title = movie.title,
                        subtitle = movie.year?.toString() ?: entry.statusLabel(),
                        artwork = ArtworkRequests.moviePoster(movie),
                        watched = entry.status?.isWatched == true,
                        progress = entry.status?.takeIf { !it.isWatched && it.positionMs > 0 }?.let {
                            if (it.durationMs > 0) it.positionMs.toFloat() / it.durationMs else 0.06f
                        },
                        onClick = { onOpenDetails(entry.file.id) },
                        modifier = Modifier.fillMaxWidth().nasTagged(listOf(entry.file)),
                    )
                }
            }
        }
    }
}

@Composable
private fun ShowBrowseScreen(
    entries: List<BrowseEntry>,
    onOpenDetails: (Long) -> Unit,
    viewModel: BrowseViewModel,
    refreshing: Boolean,
    refreshError: String?,
    onRefresh: () -> Unit,
    tmdbUnreachable: Boolean = false,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val episodesByShow = remember(entries) { localEpisodesByShow(entries) }
    val shows = remember(episodesByShow) { episodesByShow.values.mapNotNull { it.firstOrNull() } }
    val filtered = shows.filter { it.show?.title?.contains(query, ignoreCase = true) == true }
    NeonPullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = onRefresh,
        warning = tmdbUnreachable,
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 142.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp + TopBarSpace, bottom = 24.dp + LocalBottomBarSpace.current),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            refreshError?.let { message ->
                item(span = { GridItemSpan(maxLineSpan) }) { ErrorBanner(message) }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                SearchHeader("TV Shows", shows.size, query, { query = it }, "Search your shows")
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    BulkWatchStatusActions(
                        onMarkAllWatched = { viewModel.setAllEpisodeStatus(WatchState.FINISHED) },
                        onClearStatuses = { viewModel.setAllEpisodeStatus(WatchState.NONE) },
                    )
                }
            }
            if (filtered.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyCinemaState(
                        title = if (entries.isEmpty()) "No shows yet" else "No matches",
                        description = if (entries.isEmpty()) {
                            "Scan your folders to find episodes named with a season and episode marker, like S01E01."
                        } else "Try another show title.",
                    )
                }
            } else {
                items(filtered, key = { "show-grid-${it.show!!.id}" }) { entry ->
                    val show = entry.show!!
                    val showEpisodes = episodesByShow[show.id].orEmpty()
                    val watched = showEpisodes.count { it.status?.isWatched == true }
                    PosterCard(
                        menu = { dismiss -> EntryActionMenu(entry, onOpenDetails, dismiss, showLevel = true) },
                title = show.title,
                        subtitle = "$watched / ${showEpisodes.size} episodes watched",
                        artwork = ArtworkRequests.showPoster(show, entry.file.id),
                        watched = showEpisodes.isNotEmpty() && watched == showEpisodes.size,
                        progress = if (showEpisodes.isEmpty()) null else watched.toFloat() / showEpisodes.size,
                        onClick = { onOpenDetails(entry.file.id) },
                        modifier = Modifier.fillMaxWidth().nasTagged(showEpisodes.map { it.file }),
                    )
                }
            }
        }
    }
}

@Composable
private fun BulkWatchStatusActions(
    onMarkAllWatched: () -> Unit,
    onClearStatuses: () -> Unit,
) {
    var pending by remember { mutableStateOf<Boolean?>(null) }
    pending?.let { markWatched ->
        PlayerDialog(
            onDismissRequest = { pending = null },
            title = {
                Text(if (markWatched) "Mark everything as watched?" else "Clear every watch status?")
            },
            text = { Text("This changes every title in this list.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (markWatched) onMarkAllWatched() else onClearStatuses()
                        pending = null
                    },
                ) { Text("Confirm") }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Cancel") } },
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        IconAction(EsperGlyph.DONE_ALL, "Mark all watched", { pending = true })
        IconAction(EsperGlyph.CLEAR_ALL, "Clear statuses", { pending = false }, tint = EsperColors.Muted)
    }
}

@Composable
private fun UnknownBrowseScreen(
    entries: List<BrowseEntry>,
    onPlay: (MediaFile) -> Unit,
    onSearch: (BrowseEntry) -> Unit,
    onChoose: (BrowseEntry, com.thepsychof.esper.data.TmdbCandidate) -> Unit,
    candidates: Map<String, List<com.thepsychof.esper.data.TmdbCandidate>>,
    loadingKey: String?,
    error: String?,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    tmdbUnreachable: Boolean = false,
) {
    NeonPullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = onRefresh,
        warning = tmdbUnreachable,
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp + TopBarSpace, bottom = 20.dp + LocalBottomBarSpace.current),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
        item {
            Text("Unidentified", style = MaterialTheme.typography.headlineMedium)
            Text("Local files that need a title match", color = EsperColors.Muted, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
        }
        if (error != null) item { ErrorBanner(error) }
        if (entries.isEmpty()) {
            item {
                EmptyCinemaState(
                    title = "All caught up",
                    description = "Files without a confident match will stay here until you identify them.",
                )
                }
            }
        items(entries, key = { "unknown-${it.file.id}" }) { entry ->
            Surface(
                modifier = Modifier.esperGlass(RoundedCornerShape(18.dp)),
                shape = RoundedCornerShape(18.dp),
                color = Color.Transparent,
                contentColor = EsperColors.Text,
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(entry.file.displayName, style = MaterialTheme.typography.titleMedium)
                    Text(entry.file.mimeType ?: "Local video", color = EsperColors.Muted)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IconAction(EsperGlyph.PLAY, "Play", { onPlay(entry.file) })
                        if (loadingKey == "file:${entry.file.id}") {
                            CircularProgressIndicator(Modifier.size(28.dp))
                        } else {
                            IconAction(EsperGlyph.SEARCH, "Find movie match", { onSearch(entry) })
                        }
                    }
                    val key = "file:${entry.file.id}"
                    candidates[key].orEmpty().forEach { candidate ->
                        OutlinedButton(
                            onClick = { onChoose(entry, candidate) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Match · ${candidate.title}${candidate.year?.let { " ($it)" }.orEmpty()}")
                        }
                    }
                    if (candidates.containsKey(key) && candidates[key].isNullOrEmpty()) {
                        Text("No matches found.", color = EsperColors.Muted)
                    }
                }
            }
        }
    }
}
}

@Composable
private fun MediaRow(
    entries: List<BrowseEntry>,
    onOpenDetails: (Long) -> Unit,
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        items(entries, key = { "media-row-${it.file.id}" }) { entry ->
            PosterCard(
                menu = { dismiss -> EntryActionMenu(entry, onOpenDetails, dismiss) },
                title = entry.movie?.title ?: entry.show?.title ?: entry.file.displayName.substringBeforeLast('.'),
                subtitle = entry.movie?.year?.toString() ?: entry.statusLabel(),
                artwork = entry.posterArtwork(),
                modifier = Modifier.nasTagged(listOf(entry.file)),
                watched = entry.status?.isWatched == true,
                progress = entry.status?.takeIf { !it.isWatched && it.positionMs > 0 }?.let {
                    if (it.durationMs > 0) it.positionMs.toFloat() / it.durationMs else 0.06f
                },
                onClick = { onOpenDetails(entry.file.id) },
            )
        }
    }
}

@Composable
private fun HomeMediaRow(
    entries: List<BrowseEntry>,
    onOpenDetails: (Long) -> Unit,
    onPlay: (MediaFile) -> Unit,
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        items(entries, key = { "home-media-row-${it.file.id}" }) { entry ->
            PosterCard(
                menu = { dismiss -> EntryActionMenu(entry, onOpenDetails, dismiss, onPlay = onPlay) },
                title = homeEntryTitle(entry),
                subtitle = homeEntrySubtitle(entry),
                artwork = homeEntryArtwork(entry),
                modifier = Modifier.nasTagged(listOf(entry.file)),
                watched = entry.status?.isWatched == true,
                progress = entry.status?.takeIf { !it.isWatched && it.positionMs > 0 }?.let {
                    if (it.durationMs > 0) it.positionMs.toFloat() / it.durationMs else 0.06f
                },
                onClick = { openHomeBrowseEntry(entry, onPlay, onOpenDetails) },
                accessibilityLabel = entry.episode?.let {
                    "Play ${homeEntryTitle(entry)} from ${entry.show?.title ?: "TV show"}"
                },
            )
        }
    }
}


@Composable
private fun ErrorBanner(message: String) {
    Surface(
        color = EsperColors.Error.copy(alpha = 0.12f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(message, color = EsperColors.Error, modifier = Modifier.padding(14.dp))
    }
}

private fun BrowseEntry.statusLabel(): String = when {
    status?.isWatched == true -> "Watched"
    status != null -> "Continue watching"
    else -> "Not watched"
}

internal fun homeEntryTitle(entry: BrowseEntry): String = when {
    entry.episode != null -> entry.episode.title?.takeIf(String::isNotBlank)
        ?: "Episode ${entry.episode.episodeNumber.toString().padStart(2, '0')}"
    entry.movie != null -> entry.movie.title
    entry.show != null -> entry.show.title
    else -> entry.file.displayName.substringBeforeLast('.')
}

internal fun homeEntrySubtitle(entry: BrowseEntry): String = when {
    entry.episode != null -> {
        val extras = entry.episode.episodeNumbers().drop(1)
        val coordinate = if (extras.isNotEmpty()) {
            seasonEpisodeIdentifier(entry.season?.seasonNumber, entry.episode.episodeNumber, extras)
        } else {
            "S${entry.season?.seasonNumber?.toString()?.padStart(2, '0') ?: "??"} " +
                episodeIdentifier(entry.episode.episodeNumber)
        }
        "${entry.show?.title ?: "TV show"} · $coordinate"
    }
    entry.movie != null -> entry.movie.year?.toString() ?: entry.statusLabel()
    else -> entry.statusLabel()
}

internal fun homeEntryArtwork(entry: BrowseEntry): ArtworkRequest = when {
    entry.episode != null -> ArtworkRequests.episode(
        entry.episode,
        entry.show?.title ?: homeEntryTitle(entry),
    )
    entry.movie != null -> ArtworkRequests.moviePoster(entry.movie)
    entry.show != null -> ArtworkRequests.showPoster(entry.show, entry.file.id)
    else -> ArtworkRequests.local(entry.file.displayName.substringBeforeLast('.'))
}

internal fun homeShowEpisodeSubtitle(showEpisodes: List<BrowseEntry>): String =
    if (showEpisodes.isEmpty()) {
        "Episode count unavailable"
    } else {
        val watched = showEpisodes.count { it.status?.isWatched == true }
        "$watched / ${showEpisodes.size} episodes watched"
    }

internal fun homeContinueStoryEntry(
    entries: List<BrowseEntry>,
    continueItems: List<ContinueWatchingItem>,
): BrowseEntry? {
    val entriesByFileId = entries.associateBy { it.file.id }
    val activeItems = continueItems.mapNotNull { item ->
        entriesByFileId[item.mediaFile.id]?.let { it to item.status.updatedAt }
    }
    val completedNextItems = localEpisodesByShow(entries).values.mapNotNull { episodes ->
        val latestCompleted = episodes
            .filter { it.status?.isWatched == true }
            .maxByOrNull { it.status?.updatedAt ?: 0L }
            ?: return@mapNotNull null
        val latestEpisode = latestCompleted.episode ?: return@mapNotNull null
        val latestSeason = latestCompleted.season?.seasonNumber.orZero()
        val next = episodes
            .sortedWith(compareBy({ it.season?.seasonNumber.orZero() }, { it.episode?.episodeNumber ?: 0 }))
            .firstOrNull { entry ->
                val episode = entry.episode ?: return@firstOrNull false
                val season = entry.season?.seasonNumber.orZero()
                (season > latestSeason ||
                    season == latestSeason && episode.episodeNumber > latestEpisode.episodeNumber) &&
                    entry.status?.isWatched != true
            }
        next?.let { it to (latestCompleted.status?.updatedAt ?: 0L) }
    }
    return (activeItems + completedNextItems).maxByOrNull { it.second }?.first
}

private fun Int?.orZero(): Int = this ?: 0

internal fun openHomeBrowseEntry(
    entry: BrowseEntry,
    onPlay: (MediaFile) -> Unit,
    onOpenDetails: (Long) -> Unit,
) {
    if (entry.episode != null) onPlay(entry.file) else onOpenDetails(entry.file.id)
}

private fun BrowseEntry.posterArtwork(): ArtworkRequest = when {
    movie != null -> ArtworkRequests.moviePoster(movie)
    show != null -> ArtworkRequests.showPoster(show, file.id)
    else -> ArtworkRequests.local(file.displayName.substringBeforeLast('.'))
}


@Composable
private fun EntryActionMenu(
    entry: BrowseEntry,
    onOpenDetails: (Long) -> Unit,
    dismiss: () -> Unit,
    onPlay: ((MediaFile) -> Unit)? = null,
    showLevel: Boolean = false,
) {
    val viewModel: BrowseViewModel = viewModel()
    val watched = entry.status?.isWatched == true
    val show = entry.show
    if (onPlay != null && !showLevel) {
        DropdownMenuItem(
            text = { Text("Play") },
            leadingIcon = { EsperIcon(EsperGlyph.PLAY, null, Modifier.size(20.dp), EsperColors.Cyan) },
            onClick = {
                dismiss()
                onPlay(entry.file)
            },
        )
    }
    if (onPlay != null) {
        DropdownMenuItem(
            text = { Text("Details") },
            leadingIcon = { EsperIcon(EsperGlyph.INFO, null, Modifier.size(20.dp), EsperColors.Cyan) },
            onClick = {
                dismiss()
                onOpenDetails(entry.file.id)
            },
        )
    }
    if (show != null && showLevel) {
        DropdownMenuItem(
            text = { Text("All watched") },
            leadingIcon = { EsperIcon(EsperGlyph.DONE_ALL, null, Modifier.size(20.dp), EsperColors.Cyan) },
            onClick = {
                dismiss()
                viewModel.setShowStatus(show.id, WatchState.FINISHED)
            },
        )
        DropdownMenuItem(
            text = { Text("All unwatched") },
            leadingIcon = { EsperIcon(EsperGlyph.CLEAR_ALL, null, Modifier.size(20.dp), EsperColors.Muted) },
            onClick = {
                dismiss()
                viewModel.setShowStatus(show.id, WatchState.NONE)
            },
        )
    } else {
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
            onClick = {
                dismiss()
                viewModel.setFileStatus(
                    entry.file.id,
                    if (watched) WatchState.NONE else WatchState.FINISHED,
                )
            },
        )
    }
    val quickSync: QuickSyncViewModel = viewModel()
    DropdownMenuItem(
        text = { Text(if (showLevel) "Sync show" else "Sync") },
        leadingIcon = { EsperIcon(EsperGlyph.SYNC, null, Modifier.size(20.dp), EsperColors.Violet) },
        onClick = {
            dismiss()
            if (showLevel && show != null) {
                quickSync.syncFiles(
                    viewModel.entries.value.filter { it.show?.id == show.id }.map { it.file.id }.toSet(),
                    includeShows = true,
                )
            } else {
                quickSync.syncFiles(setOf(entry.file.id), includeShows = false)
            }
        },
    )
    if (!showLevel) {
        UpdateLinkMenuItem(entry.file) { dismiss() }
        DropdownMenuItem(
            text = { Text("Delete", color = EsperColors.Error) },
            leadingIcon = { EsperIcon(EsperGlyph.TRASH, null, Modifier.size(20.dp), EsperColors.Error) },
            onClick = {
                dismiss()
                MediaDeleteRequests.handler(entry.file.id, entry.file.displayName)
            },
        )
    }
}