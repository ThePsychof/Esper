package com.thepsychof.esper.ui.screens

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.thepsychof.esper.data.TraktMovieSyncItem
import com.thepsychof.esper.data.TraktMovieSyncState
import com.thepsychof.esper.data.traktIdentifiers
import com.thepsychof.esper.ui.SyncViewModel
import com.thepsychof.esper.ui.components.ArtworkImage
import com.thepsychof.esper.ui.components.ArtworkRequests
import com.thepsychof.esper.ui.components.EsperGlyph
import com.thepsychof.esper.ui.components.EsperIcon
import com.thepsychof.esper.ui.theme.EsperColors
import java.text.DateFormat
import java.util.Date

@Composable
fun SyncScreen(
    authorizationCallback: Uri?,
    onAuthorizationCallbackHandled: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SyncViewModel = viewModel(),
) {
    val overview by viewModel.overview.collectAsStateWithLifecycle()
    val selectedMovieIds by viewModel.selectedMovieIds.collectAsStateWithLifecycle()
    val connected by viewModel.connected.collectAsStateWithLifecycle()
    val username by viewModel.username.collectAsStateWithLifecycle()
    val connecting by viewModel.connecting.collectAsStateWithLifecycle()
    val syncing by viewModel.syncing.collectAsStateWithLifecycle()
    val processed by viewModel.processed.collectAsStateWithLifecycle()
    val total by viewModel.total.collectAsStateWithLifecycle()
    val currentTitle by viewModel.currentTitle.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    LaunchedEffect(authorizationCallback) {
        authorizationCallback?.let {
            viewModel.handleAuthorizationCallback(it)
            onAuthorizationCallbackHandled()
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 18.dp,
            bottom = 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Sync", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Your local watch history stays in control. Sync runs only when you start it.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = EsperColors.Muted,
                )
            }
        }
        item {
            TraktAccountCard(
                connected = connected,
                username = username,
                connecting = connecting,
                callbackReady = viewModel.callbackReady,
                callbackIssue = viewModel.callbackIssue,
                onConnect = viewModel::connect,
                onDisconnect = viewModel::disconnect,
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SyncStatCard("SYNCED", overview.syncedCount, Modifier.weight(1f), EsperColors.Cyan)
                SyncStatCard("PENDING", overview.pendingCount, Modifier.weight(1f), EsperColors.Violet)
                SyncStatCard("FAILED", overview.failedCount, Modifier.weight(1f), EsperColors.Error)
            }
        }
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = EsperColors.Surface),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                "Completed movies",
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "Select completed movies with a TMDB, IMDb, or Trakt ID.",
                                style = MaterialTheme.typography.bodySmall,
                                color = EsperColors.Muted,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Button(
                            onClick = viewModel::syncMovies,
                            enabled = connected && selectedMovieIds.isNotEmpty() && !syncing && !connecting,
                            colors = ButtonDefaults.buttonColors(containerColor = EsperColors.Cyan),
                        ) {
                            if (syncing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(17.dp),
                                    color = EsperColors.Background,
                                    strokeWidth = 2.dp,
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(if (syncing) "Syncing" else "Sync", color = EsperColors.Background)
                        }
                    }
                    if (syncing) {
                        LinearProgressIndicator(
                            progress = { if (total == 0) 0f else processed.toFloat() / total },
                            modifier = Modifier.fillMaxWidth(),
                            color = EsperColors.Cyan,
                            trackColor = EsperColors.BackgroundElevated,
                        )
                        Text(
                            if (total == 0) "Preparing completed movies…"
                            else "$processed of $total processed${currentTitle?.let { " · $it" } ?: ""}",
                            style = MaterialTheme.typography.bodySmall,
                            color = EsperColors.Muted,
                        )
                    }
                    Text(
                        "Last sync · ${overview.lastSyncAt?.let {
                            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it))
                        } ?: "Never"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = EsperColors.Muted,
                    )
                    val selectableCount = overview.movies.count {
                        (it.state == TraktMovieSyncState.PENDING || it.state == TraktMovieSyncState.FAILED) &&
                            it.movie.traktIdentifiers().isNotEmpty
                    }
                    if (selectableCount > 0) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${selectedMovieIds.size} selected",
                                style = MaterialTheme.typography.labelMedium,
                                color = EsperColors.Muted,
                            )
                            OutlinedButton(
                                onClick = { viewModel.selectAllMovies(selectedMovieIds.size != selectableCount) },
                                enabled = !syncing,
                            ) {
                                Text(
                                    if (selectedMovieIds.size == selectableCount) "Deselect all" else "Select all",
                                )
                            }
                        }
                    }
                    if (overview.needsIdentificationCount > 0) {
                        Text(
                            "${overview.needsIdentificationCount} completed " +
                                "movie${if (overview.needsIdentificationCount == 1) "" else "s"} need a valid movie ID.",
                            style = MaterialTheme.typography.bodySmall,
                            color = EsperColors.Violet,
                        )
                    }
                    error?.let { Text(it, color = EsperColors.Error, style = MaterialTheme.typography.bodySmall) }
                    message?.let { Text(it, color = EsperColors.Cyan, style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
        if (overview.movies.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = EsperColors.BackgroundElevated),
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("No completed movies yet", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Movies marked finished in your local library will appear here. Unwatched items, " +
                                "active playback, and TV episodes are not included.",
                            style = MaterialTheme.typography.bodySmall,
                            color = EsperColors.Muted,
                        )
                    }
                }
            }
        } else {
            items(overview.movies, key = { "trakt-movie-${it.movie.mediaFileId}" }) { item ->
                TraktMovieRow(
                    item = item,
                    selected = item.movie.mediaFileId in selectedMovieIds,
                    onSelectedChange = { viewModel.setMovieSelected(item.movie.mediaFileId, it) },
                )
            }
        }
    }
}

@Composable
private fun TraktAccountCard(
    connected: Boolean,
    username: String?,
    connecting: Boolean,
    callbackReady: Boolean,
    callbackIssue: String?,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = EsperColors.Surface),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "trakt",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Black,
                    color = EsperColors.Magenta,
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Trakt", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (connected) "Connected${username?.let { " · @$it" } ?: ""} "
                        else "Not connected",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (connected) EsperColors.Cyan else EsperColors.Muted,
                    )
                }
                if (connected) EsperIcon(EsperGlyph.CHECK, "Connected", Modifier.size(22.dp), EsperColors.Cyan)
            }
            if (connected) {
                OutlinedButton(
                    onClick = onDisconnect,
                    enabled = !connecting,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Disconnect Trakt")
                }
            } else {
                Button(
                    onClick = onConnect,
                    enabled = callbackReady && !connecting,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = EsperColors.Cyan),
                ) {
                    if (connecting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(17.dp),
                            color = EsperColors.Background,
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(if (connecting) "Waiting for Trakt" else "Connect Trakt", color = EsperColors.Background)
                }
                if (!callbackReady && callbackIssue != null) {
                    Text(
                        callbackIssue,
                        style = MaterialTheme.typography.bodySmall,
                        color = EsperColors.Violet,
                    )
                }
            }
        }
    }
}

@Composable
private fun TraktMovieRow(
    item: TraktMovieSyncItem,
    selected: Boolean,
    onSelectedChange: (Boolean) -> Unit,
) {
    val canSelect = (item.state == TraktMovieSyncState.PENDING || item.state == TraktMovieSyncState.FAILED) &&
        item.movie.traktIdentifiers().isNotEmpty
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = EsperColors.Surface),
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkImage(
                request = ArtworkRequests.moviePoster(item.movie),
                contentDescription = "${item.movie.title} poster",
                modifier = Modifier.width(62.dp).height(92.dp).clip(RoundedCornerShape(10.dp)),
            )
            Column(
                Modifier.weight(1f).padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    item.movie.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                item.movie.year?.let {
                    Text(it.toString(), style = MaterialTheme.typography.bodySmall, color = EsperColors.Muted)
                }
                Text("Local status · Completed", style = MaterialTheme.typography.labelSmall, color = EsperColors.Muted)
                Text(
                    "Trakt · ${item.state.label}",
                    style = MaterialTheme.typography.labelMedium,
                    color = item.state.color,
                )
            }
            if (canSelect) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = onSelectedChange,
                )
            } else if (item.state == TraktMovieSyncState.SYNCED) {
                Box(Modifier.padding(end = 4.dp), contentAlignment = Alignment.Center) {
                    EsperIcon(EsperGlyph.CHECK, "Synced", Modifier.size(20.dp), EsperColors.Cyan)
                }
            }
        }
    }
}

@Composable
private fun SyncStatCard(
    label: String,
    value: Int,
    modifier: Modifier,
    color: androidx.compose.ui.graphics.Color,
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = EsperColors.Surface),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(value.toString(), style = MaterialTheme.typography.titleLarge, color = color)
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = EsperColors.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private val TraktMovieSyncState.label: String
    get() = when (this) {
        TraktMovieSyncState.PENDING -> "Pending"
        TraktMovieSyncState.SYNCED -> "Synced"
        TraktMovieSyncState.FAILED -> "Failed · retry available"
        TraktMovieSyncState.NEEDS_IDENTIFICATION -> "Needs identification"
    }

private val TraktMovieSyncState.color
    get() = when (this) {
        TraktMovieSyncState.PENDING -> EsperColors.Violet
        TraktMovieSyncState.SYNCED -> EsperColors.Cyan
        TraktMovieSyncState.FAILED -> EsperColors.Error
        TraktMovieSyncState.NEEDS_IDENTIFICATION -> EsperColors.Muted
    }
