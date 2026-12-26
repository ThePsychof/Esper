package com.thepsychof.esper.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thepsychof.esper.data.TmdbCandidate
import com.thepsychof.esper.data.WatchTimestamp
import com.thepsychof.esper.ui.UnidentifiedRow
import com.thepsychof.esper.ui.UnidentifiedViewModel
import com.thepsychof.esper.ui.components.ArtworkImage
import com.thepsychof.esper.ui.components.ArtworkRequests
import com.thepsychof.esper.ui.components.EsperGlyph
import com.thepsychof.esper.ui.components.IconAction
import com.thepsychof.esper.ui.theme.EsperColors
import com.thepsychof.esper.ui.theme.esperGlass
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun UnidentifiedScreen(
    viewModel: UnidentifiedViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<UnidentifiedRow?>(null) }
    var addingId by remember { mutableStateOf<UnidentifiedRow?>(null) }
    var deleting by remember { mutableStateOf<UnidentifiedRow?>(null) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 18.dp + TopBarSpace, bottom = 24.dp + LocalBottomBarSpace.current),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconAction(EsperGlyph.BACK, "Back to Sync", {
                    viewModel.consumeFeedback()
                    onBack()
                })
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text("Unidentified", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "${rows.size} title${if (rows.size == 1) "" else "s"} need a match",
                        style = MaterialTheme.typography.labelMedium,
                        color = EsperColors.Muted,
                    )
                }
            }
        }
        item {
            Text(
                "These watches have no TMDB match yet, so they can't sync. Retry, edit the title, " +
                    "or add the TMDB ID. They keep working even after the video is deleted from your phone.",
                style = MaterialTheme.typography.bodySmall,
                color = EsperColors.Muted,
            )
        }
        error?.let { item { Text(it, color = EsperColors.Error, style = MaterialTheme.typography.bodyMedium) } }
        message?.let { item { Text(it, color = EsperColors.Cyan, style = MaterialTheme.typography.bodyMedium) } }
        items(rows, key = { it.key }) { row ->
            UnidentifiedRowCard(
                row = row,
                busy = row.key in busy,
                onRetry = { viewModel.retry(row) },
                onEdit = { editing = row },
                onAddId = { addingId = row },
                onDelete = { deleting = row },
            )
        }
    }

    editing?.let { row ->
        UnidentifiedEditDialog(row, viewModel) { editing = null }
    }
    addingId?.let { row ->
        UnidentifiedIdDialog(row, viewModel) { addingId = null }
    }
    deleting?.let { row ->
        PlayerDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Remove this watch?") },
            text = {
                Text(
                    if (row.pending != null) {
                        "\"${row.title}\" will be removed. It was never added to your history."
                    } else {
                        "This removes only this viewing from local history. It does not touch your sync services."
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(row)
                    deleting = null
                }) { Text("Remove", color = EsperColors.Error) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UnidentifiedRowCard(
    row: UnidentifiedRow,
    busy: Boolean,
    onRetry: () -> Unit,
    onEdit: () -> Unit,
    onAddId: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().esperGlass(RoundedCornerShape(16.dp)),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent, contentColor = EsperColors.Text),
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            ArtworkImage(
                request = ArtworkRequests.local(row.title),
                contentDescription = "${row.title} artwork",
                modifier = Modifier.width(62.dp).height(92.dp).clip(RoundedCornerShape(10.dp)),
            )
            Column(
                Modifier.weight(1f).padding(start = 12.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    row.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                row.subtitle?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = EsperColors.Muted)
                }
                Text(
                    row.watchedAtUtcMs?.let(WatchTimestamp::formatLocal) ?: "Watch time required",
                    style = MaterialTheme.typography.labelSmall,
                    color = EsperColors.Muted,
                )
                Text(
                    when {
                        row.pending?.source == "party" -> "Watch party · not identified"
                        row.pending != null -> "Stream · not identified"
                        else -> "Library · not identified"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = EsperColors.Violet,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    if (busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.padding(8.dp).size(24.dp),
                            color = EsperColors.Cyan,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        IconAction(EsperGlyph.REFRESH, "Retry identification", onRetry)
                        IconAction(EsperGlyph.EDIT, "Edit title", onEdit, tint = EsperColors.Muted)
                        TextButton(onClick = onAddId) { Text("TMDB ID") }
                        IconAction(EsperGlyph.TRASH, "Remove", onDelete, tint = EsperColors.Error)
                    }
                }
            }
        }
    }
}

@Composable
private fun UnidentifiedEditDialog(
    row: UnidentifiedRow,
    viewModel: UnidentifiedViewModel,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val pending = row.pending
    var title by remember { mutableStateOf(row.title) }
    var isMovie by remember { mutableStateOf(row.isMovie) }
    var yearText by remember { mutableStateOf(pending?.year?.toString().orEmpty()) }
    var seasonText by remember { mutableStateOf(pending?.seasonNumber?.toString().orEmpty()) }
    var episodeText by remember { mutableStateOf(pending?.episodeNumber?.toString().orEmpty()) }
    var results by remember { mutableStateOf<List<TmdbCandidate>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val year = yearText.toIntOrNull()
    val season = seasonText.toIntOrNull()?.takeIf { it >= 0 }
    val episode = episodeText.toIntOrNull()?.takeIf { it > 0 }
    val episodeOk = isMovie || (season != null && episode != null)

    fun search() {
        if (title.isBlank() || searching) return
        searching = true
        error = null
        scope.launch {
            try {
                results = viewModel.searchCandidates(title.trim(), year, isMovie)
                val match = com.thepsychof.esper.data
                    .matchTmdbCandidate(title.trim(), year, results).candidate
                if (match != null && episodeOk) {
                    viewModel.choose(row, match, season, episode, isMovie)
                    onDismiss()
                } else if (results.isEmpty()) {
                    error = "No matches found. Try a different title."
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                results = emptyList()
                error = failure.message ?: "The search failed."
            } finally {
                searching = false
            }
        }
    }

    PlayerDialog(
        onDismissRequest = onDismiss,
        containerColor = EsperColors.Surface,
        titleContentColor = EsperColors.Text,
        textContentColor = EsperColors.Text,
        title = { Text("Edit title") },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (pending != null) {
                    SettingsChoiceRow(
                        title = "Type",
                        options = listOf("movie" to "Movie", "tv" to "TV show"),
                        selected = if (isMovie) "movie" else "tv",
                        onSelect = { type ->
                            isMovie = type == "movie"
                            results = emptyList()
                            error = null
                        },
                    )
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    singleLine = true,
                    label = { Text("Title") },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = yearText,
                    onValueChange = { yearText = it.filter(Char::isDigit).take(4) },
                    singleLine = true,
                    label = { Text("Year (optional)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (pending != null && !isMovie) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = seasonText,
                            onValueChange = { seasonText = it.filter(Char::isDigit).take(3) },
                            singleLine = true,
                            label = { Text("Season") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = episodeText,
                            onValueChange = { episodeText = it.filter(Char::isDigit).take(4) },
                            singleLine = true,
                            label = { Text("Episode") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                TextButton(onClick = { search() }, enabled = !searching && title.isNotBlank()) {
                    Text(if (searching) "Searching…" else "Find match")
                }
                error?.let {
                    Text(it, color = EsperColors.Error, style = MaterialTheme.typography.bodySmall)
                }
                results.take(6).forEach { candidate ->
                    TrackChoice(
                        label = candidate.year?.let { "${candidate.title} ($it)" } ?: candidate.title,
                        selected = false,
                        onClick = {
                            if (!episodeOk) {
                                error = "Enter the season and episode first."
                            } else {
                                viewModel.choose(row, candidate, season, episode, isMovie)
                                onDismiss()
                            }
                        },
                        details = candidate.overview?.take(90),
                    )
                }
            }
        },
        confirmButton = {
            if (pending != null) {
                TextButton(
                    enabled = title.isNotBlank(),
                    onClick = {
                        viewModel.savePendingEdit(row, title.trim(), isMovie, year, season, episode)
                        onDismiss()
                    },
                ) { Text("Save") }
            } else {
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        },
        dismissButton = {
            if (pending != null) TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun UnidentifiedIdDialog(
    row: UnidentifiedRow,
    viewModel: UnidentifiedViewModel,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var idText by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<TmdbCandidate?>(null) }
    var checking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val id = idText.toIntOrNull()?.takeIf { it > 0 }
    val pending = row.pending
    val needsEpisode = pending != null && !pending.isMovie &&
        (pending.seasonNumber == null || pending.episodeNumber == null)
    val kindLabel = if (row.isMovie) "movie" else "show"

    PlayerDialog(
        onDismissRequest = onDismiss,
        containerColor = EsperColors.Surface,
        titleContentColor = EsperColors.Text,
        textContentColor = EsperColors.Text,
        title = { Text("Add TMDB ID") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Enter the TMDB ID of the $kindLabel. It is the number in the title's address on " +
                        "themoviedb.org, for example /movie/603.",
                    color = EsperColors.Muted,
                    style = MaterialTheme.typography.bodySmall,
                )
                if (needsEpisode) {
                    Text(
                        "Add the season and episode with Edit first.",
                        color = EsperColors.Violet,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                OutlinedTextField(
                    value = idText,
                    onValueChange = {
                        idText = it.filter(Char::isDigit).take(9)
                        found = null
                        error = null
                    },
                    singleLine = true,
                    label = { Text("TMDB ID") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    enabled = id != null && !checking,
                    onClick = {
                        val lookupId = id ?: return@TextButton
                        checking = true
                        error = null
                        found = null
                        scope.launch {
                            try {
                                val result = viewModel.lookupTmdbId(lookupId, row.isMovie)
                                if (result == null) error = "No $kindLabel found with that ID." else found = result
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (failure: Exception) {
                                error = failure.message ?: "The lookup failed."
                            } finally {
                                checking = false
                            }
                        }
                    },
                ) { Text(if (checking) "Looking up…" else "Look up") }
                found?.let { candidate ->
                    Text(
                        candidate.year?.let { "${candidate.title} ($it)" } ?: candidate.title,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    candidate.overview?.take(160)?.let {
                        Text(it, color = EsperColors.Muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
                error?.let {
                    Text(it, color = EsperColors.Error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = found != null && !needsEpisode,
                onClick = {
                    found?.let { candidate ->
                        viewModel.choose(row, candidate, null, null, row.isMovie)
                        onDismiss()
                    }
                },
            ) { Text("Use this title") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}