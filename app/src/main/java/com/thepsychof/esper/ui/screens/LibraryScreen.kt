package com.thepsychof.esper.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.LaunchedEffect
import com.thepsychof.esper.data.NasStatus
import androidx.compose.ui.draw.alpha
import com.thepsychof.esper.data.BrowseEntry
import com.thepsychof.esper.data.EsperDatabase
import com.thepsychof.esper.data.NasLibrary
import com.thepsychof.esper.data.isNasUri
import com.thepsychof.esper.data.isStreamLink
import kotlinx.coroutines.flow.map
import com.thepsychof.esper.data.FilenameParser
import com.thepsychof.esper.data.ManualMediaIdentification
import com.thepsychof.esper.data.MediaFile
import com.thepsychof.esper.data.MediaKind
import com.thepsychof.esper.data.MetadataReviewItem
import com.thepsychof.esper.data.SelectedFolder
import com.thepsychof.esper.data.TmdbCandidate
import com.thepsychof.esper.data.episodeNumbers
import com.thepsychof.esper.data.seasonEpisodeIdentifier
import com.thepsychof.esper.ui.AppRefreshViewModel
import com.thepsychof.esper.ui.LibraryViewModel
import com.thepsychof.esper.ui.MetadataIdentificationUiState
import com.thepsychof.esper.ui.components.ContentHeading
import com.thepsychof.esper.ui.components.IconAction
import com.thepsychof.esper.ui.components.EsperGlyph
import com.thepsychof.esper.ui.components.EsperIcon
import com.thepsychof.esper.ui.components.EmptyCinemaState
import com.thepsychof.esper.ui.components.NeonPullToRefreshBox
import com.thepsychof.esper.ui.theme.EsperColors
import com.thepsychof.esper.ui.theme.esperGlass
import androidx.compose.ui.graphics.Color

@Composable
@OptIn(ExperimentalLayoutApi::class)
fun LibraryScreen(
    onPlay: (MediaFile) -> Unit,
    appRefreshViewModel: AppRefreshViewModel,
    onOpenUnknown: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = viewModel(),
) {
    val context = LocalContext.current
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val files by viewModel.mediaFiles.collectAsStateWithLifecycle()
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    val identificationOperations by viewModel.identificationOperations.collectAsStateWithLifecycle()
    val identificationFeedback by viewModel.identificationFeedback.collectAsStateWithLifecycle()
    val loading by viewModel.loading.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val refreshState by appRefreshViewModel.state.collectAsStateWithLifecycle()
    val metadataState by appRefreshViewModel.metadataIdentification.collectAsStateWithLifecycle()
    val entriesByFileId = remember(entries) { entries.associateBy { it.file.id } }
    val identifiedCount = remember(entries, files) {
        val identified = entries.filterNot { it.isUnknown }.mapTo(hashSetOf()) { it.file.id }
        files.count { it.id in identified }
    }
    val unknownCount = files.size - identifiedCount
    var editingFile by remember { mutableStateOf<MediaFile?>(null) }
    var pendingFolderRemoval by remember { mutableStateOf<SelectedFolder?>(null) }
    val nasFolderFlow = remember {
        EsperDatabase.getInstance(context).selectedFolderDao().observeAll()
            .map { list -> list.filter { isNasUri(it.treeUri) } }
    }
    val nasFolders by nasFolderFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val offlineNas = rememberOfflineNas()
    LaunchedEffect(nasFolders, refreshState.running) { NasStatus.check(context.applicationContext) }
    val nasScans by NasLibrary.scans.collectAsStateWithLifecycle()
    var renamingNas by remember { mutableStateOf<SelectedFolder?>(null) }
    var openNasId by remember { mutableStateOf<Long?>(null) }
    var addingNas by remember { mutableStateOf(false) }
    val openNas = nasFolders.firstOrNull { it.id == openNasId }
    val shownFiles = remember(files, openNas?.id) {
        if (openNas != null) files.filter { it.folderId == openNas.id } else files
    }
    val nasNames = remember(nasFolders) { nasFolders.associate { it.id to it.displayName } }
    val fileCounts = remember(files) { files.groupingBy { it.folderId }.eachCount() }
    val editingTarget = editingFile?.let { file ->
        file to entriesByFileId[file.id]
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val read = context.checkUriPermission(
                uri,
                android.os.Process.myPid(),
                android.os.Process.myUid(),
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            val write = context.checkUriPermission(
                uri,
                android.os.Process.myPid(),
                android.os.Process.myUid(),
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            val flags = (if (read) Intent.FLAG_GRANT_READ_URI_PERMISSION else 0) or
                (if (write) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)
            viewModel.addFolder(uri, flags)
        }
    }

    NeonPullToRefreshBox(
        isRefreshing = refreshState.running,
        onRefresh = appRefreshViewModel::refresh,
        warning = refreshState.tmdbUnreachable,
        modifier = modifier.fillMaxSize(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp + TopBarSpace, bottom = 20.dp + LocalBottomBarSpace.current),
        ) {
            item {
                Text("Library", style = MaterialTheme.typography.headlineMedium)
            }
            item {
                Text(
                    "Your files stay yours. Pull down to refresh your library and metadata.",
                    modifier = Modifier.padding(top = 5.dp, bottom = 18.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = EsperColors.Muted,
                )
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("VIDEOS", files.size.toString(), Modifier.weight(1f))
                    StatCard("CLASSIFIED", identifiedCount.toString(), Modifier.weight(1f))
                    StatCard("TO REVIEW", unknownCount.toString(), Modifier.weight(1f))
                }
            }
            item {
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconAction(
                        EsperGlyph.FOLDER_ADD,
                        "Add media folder",
                        { folderPicker.launch(null) },
                        enabled = !loading && !refreshState.running,
                    )
                    if (unknownCount > 0) {
                        IconAction(
                            EsperGlyph.WARNING,
                            "Review $unknownCount unknown",
                            onOpenUnknown,
                            tint = EsperColors.Violet,
                            badge = "$unknownCount",
                        )
                    }
                }
            }
            (refreshState.error ?: error)?.let { errorMessage ->
                item {
                    Text(
                        errorMessage,
                        color = EsperColors.Error,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
            }
            message?.let { statusMessage ->
                item {
                    Text(statusMessage, color = EsperColors.Cyan, modifier = Modifier.padding(vertical = 8.dp))
                }
            }
            item {
                MetadataIdentificationCard(metadataState)
            }
            items(metadataState.reviewItems, key = { "metadata-review-${it.key}" }) { item ->
                MetadataReviewRow(
                    item = item,
                    busy = metadataState.reviewingKey != null,
                    onChoose = { candidate -> appRefreshViewModel.identifyReviewItem(item, candidate) },
                )
            }
            item {
                ContentHeading("Phone folders", trailing = "${folders.size} folders")
            }
            if (folders.isEmpty() && nasFolders.isEmpty() && !loading) {
                item {
                    EmptyCinemaState(
                        title = "Start with a folder",
                        description = "Choose one or more local folders. Esper scans only the locations you select.",
                    )
                }
            }
            items(folders, key = { "folder-${it.id}" }) { folder ->
                FolderRow(folder, enabled = !loading && !refreshState.running) {
                    pendingFolderRemoval = folder
                }
            }
            item {
                ContentHeading("Network drives", trailing = "${nasFolders.size} NAS")
            }
            items(nasFolders, key = { "nas-${it.id}" }) { folder ->
                NasCard(
                    folder = folder,
                    fileCount = fileCounts[folder.id] ?: 0,
                    offline = folder.id in offlineNas,
                    selected = openNasId == folder.id,
                    scan = nasScans[folder.id],
                    enabled = !loading && !refreshState.running,
                    onOpen = { openNasId = if (openNasId == folder.id) null else folder.id },
                    onRename = { renamingNas = folder },
                    onRescan = { NasLibrary.rescan(context, folder.id, appRefreshViewModel::refresh) },
                    onRemove = { pendingFolderRemoval = folder },
                )
            }
            item {
                TextButton(onClick = { addingNas = true }) { Text("+ Add NAS") }
            }
            item {
                ContentHeading(
                    openNas?.let { "Files on ${it.displayName}" } ?: "Files",
                    trailing = "${shownFiles.size} available",
                )
            }
            if (openNas != null) {
                item {
                    TextButton(onClick = { openNasId = null }) { Text("Show all files") }
                }
            }
            if (files.isEmpty() && (folders.isNotEmpty() || nasFolders.isNotEmpty()) && !loading) {
                item {
                    EmptyCinemaState(
                        title = "Nothing indexed yet",
                        description = "Pull down to scan your selected locations for supported local videos.",
                    )
                }
            }
            items(shownFiles, key = { "media-${it.id}" }) { file ->
                val entry = entriesByFileId[file.id]
                val busy = file.id in identificationOperations
                val feedback = identificationFeedback[file.id]
                Card(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)
                        .alpha(if (file.folderId in offlineNas) 0.45f else 1f)
                        .esperGlass(MaterialTheme.shapes.medium)
                        .clickable {
                            viewModel.clearMessage()
                            onPlay(file)
                        },
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent, contentColor = EsperColors.Text),
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    file.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = EsperColors.Text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    listOfNotNull(
                                        nasNames[file.folderId],
                                        entry?.identificationLabel() ?: file.mimeType ?: "Local video",
                                    ).joinToString(" · "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (entry?.isUnknown == false) EsperColors.Cyan else EsperColors.Muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                if (isNasUri(file.contentUri)) NasIcon(Modifier.padding(end = 4.dp))
                                if (isStreamLink(file.contentUri)) LinkIcon(Modifier.padding(end = 4.dp))
                                if (busy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.padding(horizontal = 8.dp).size(18.dp),
                                        color = EsperColors.Cyan,
                                        strokeWidth = 2.dp,
                                    )
                                } else {
                                    IconButton(
                                        onClick = { viewModel.retryIdentification(file.id) },
                                        modifier = Modifier
                                            .size(40.dp)
                                            .semantics {
                                                contentDescription = "Retry identification for ${file.displayName}"
                                            },
                                    ) {
                                        EsperIcon(
                                            EsperGlyph.REFRESH,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                            tint = EsperColors.Cyan,
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { editingFile = file },
                                    enabled = !busy,
                                    modifier = Modifier
                                        .size(40.dp)
                                        .semantics {
                                            contentDescription = "Edit identification for ${file.displayName}"
                                        },
                                ) {
                                    EsperIcon(
                                        EsperGlyph.EDIT,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                        tint = EsperColors.Muted,
                                    )
                                }
                                EsperIcon(
                                    if (entry?.isUnknown == false) EsperGlyph.CHECK else EsperGlyph.WARNING,
                                    contentDescription = if (entry?.isUnknown == false) "Identified" else "Needs match",
                                    modifier = Modifier.padding(start = 4.dp).size(18.dp),
                                    tint = if (entry?.isUnknown == false) EsperColors.Cyan else EsperColors.Violet,
                                )
                            }
                        }
                        (feedback?.error ?: feedback?.message)?.let { status ->
                            Text(
                                status,
                                modifier = Modifier.padding(top = 6.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (feedback?.error != null) EsperColors.Error else EsperColors.Cyan,
                            )
                        }
                    }
                }
            }
            item { androidx.compose.foundation.layout.Spacer(Modifier.padding(bottom = 20.dp)) }
        }
        editingTarget?.let { (file, entry) ->
            ManualIdentificationDialog(
                file = file,
                entry = entry,
                onDismiss = { editingFile = null },
                onSave = { identification ->
                    viewModel.saveManualIdentification(file.id, identification)
                    editingFile = null
                },
            )
        }
        if (addingNas) {
            AddNasDialog(
                saved = nasFolders,
                onDismiss = { addingNas = false },
                onAdded = appRefreshViewModel::refresh,
            )
        }
        renamingNas?.let { folder ->
            RenameNasDialog(folder) { renamingNas = null }
        }
        pendingFolderRemoval?.let { folder ->
            PlayerDialog(
                onDismissRequest = { pendingFolderRemoval = null },
                title = { Text("Remove folder from Esper?") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Remove ${folder.displayName} and its indexed media from this library?")
                        Text(
                            if (isNasUri(folder.treeUri)) {
                                "Nothing on the NAS is deleted."
                            } else {
                                "This will not delete the folder or any media files from your device."
                            },
                            color = EsperColors.Muted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            viewModel.removeFolder(folder.id)
                            pendingFolderRemoval = null
                        },
                        enabled = !loading && !refreshState.running,
                    ) { Text("Remove folder") }
                },
                dismissButton = {
                    TextButton(onClick = { pendingFolderRemoval = null }) { Text("Cancel") }
                },
            )
        }
    }
}

private fun BrowseEntry.identificationLabel(): String = when {
    movie != null -> buildString {
        append("Movie · ")
        append(movie.title)
        movie.year?.let { append(" ($it)") }
    }
    episode != null -> buildString {
        append(show?.title ?: "TV show")
        append(" · ")
        append(
            seasonEpisodeIdentifier(
                season?.seasonNumber,
                episode.episodeNumber,
                episode.episodeNumbers().drop(1),
            ),
        )
    }
    else -> "Needs match"
}

@Composable
private fun ManualIdentificationDialog(
    file: MediaFile,
    entry: BrowseEntry?,
    onDismiss: () -> Unit,
    onSave: (ManualMediaIdentification) -> Unit,
) {
    val parsed = remember(file.id) { FilenameParser.parse(file.displayName) }
    val initialKind = when {
        entry?.movie != null -> MediaKind.MOVIE
        entry?.episode != null -> MediaKind.TV_EPISODE
        parsed.kind != MediaKind.UNKNOWN -> parsed.kind
        else -> MediaKind.UNKNOWN
    }
    var kind by remember(file.id, initialKind) { mutableStateOf(initialKind) }
    var title by remember(file.id, entry?.movie?.title, entry?.show?.title) {
        mutableStateOf(entry?.movie?.title ?: entry?.show?.title ?: parsed.title.orEmpty())
    }
    var year by remember(file.id, entry?.movie?.year, parsed.year) {
        mutableStateOf((entry?.movie?.year ?: parsed.year)?.toString().orEmpty())
    }
    var season by remember(file.id, entry?.season?.seasonNumber, parsed.season) {
        mutableStateOf((entry?.season?.seasonNumber ?: parsed.season)?.toString().orEmpty())
    }
    var episode by remember(file.id, entry?.episode?.episodeNumber, parsed.episode) {
        mutableStateOf((entry?.episode?.episodeNumber ?: parsed.episode)?.toString().orEmpty())
    }
    var additionalEpisodes by remember(file.id, entry?.episode?.additionalEpisodeNumbers, parsed.additionalEpisodes) {
        mutableStateOf(
            (entry?.episode?.episodeNumbers()?.drop(1) ?: parsed.additionalEpisodes)
                .joinToString(", "),
        )
    }
    val parsedYear = year.toIntOrNull()
    val parsedSeason = season.toIntOrNull()
    val parsedEpisode = episode.toIntOrNull()
    val extraTokens = additionalEpisodes.split(Regex("[, &]+")).filter(String::isNotBlank)
    val parsedExtras = extraTokens.map(String::toIntOrNull)
    val valid = when (kind) {
        MediaKind.MOVIE -> title.isNotBlank() &&
            (year.isBlank() || parsedYear != null && parsedYear > 0)
        MediaKind.TV_EPISODE -> title.isNotBlank() &&
            parsedSeason != null && parsedSeason >= 0 &&
            parsedEpisode != null && parsedEpisode > 0 &&
            parsedExtras.all { it != null && it > 0 }
        MediaKind.UNKNOWN -> true
    }

    PlayerDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit identification") },
        text = {
            Column(
                Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(file.displayName, style = MaterialTheme.typography.bodySmall, color = EsperColors.Muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        MediaKind.MOVIE to "Movie",
                        MediaKind.TV_EPISODE to "TV episode",
                        MediaKind.UNKNOWN to "Unclassified",
                    ).forEach { (value, label) ->
                        FilterChip(
                            selected = kind == value,
                            onClick = { kind = value },
                            label = { Text(label) },
                        )
                    }
                }
                if (kind != MediaKind.UNKNOWN) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text(if (kind == MediaKind.MOVIE) "Movie title" else "Show title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (kind == MediaKind.MOVIE) {
                    OutlinedTextField(
                        value = year,
                        onValueChange = { year = it },
                        label = { Text("Release year (optional)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (kind == MediaKind.TV_EPISODE) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = season,
                            onValueChange = { season = it },
                            label = { Text("Season") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = episode,
                            onValueChange = { episode = it },
                            label = { Text("Episode") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    OutlinedTextField(
                        value = additionalEpisodes,
                        onValueChange = { additionalEpisodes = it },
                        label = { Text("Additional episodes (optional)") },
                        supportingText = { Text("Separate combined episode numbers with commas.") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (!valid) {
                    Text(
                        "Enter a title and valid season, episode, and year values.",
                        color = EsperColors.Error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        ManualMediaIdentification(
                            kind = kind,
                            title = title.trim(),
                            year = parsedYear,
                            seasonNumber = parsedSeason,
                            episodeNumber = parsedEpisode,
                            additionalEpisodeNumbers = parsedExtras.filterNotNull(),
                        ),
                    )
                },
                enabled = valid,
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun MetadataIdentificationCard(state: MetadataIdentificationUiState) {
    if (!state.running && !state.complete && state.error == null) return
    Card(
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).esperGlass(MaterialTheme.shapes.medium),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent, contentColor = EsperColors.Text),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                if (state.running) "Identifying local metadata" else "Metadata identification",
                style = MaterialTheme.typography.titleMedium,
                color = EsperColors.Text,
            )
            if (state.running) {
                LinearProgressIndicator(
                    progress = {
                        if (state.total == 0) 0f else state.processed.toFloat() / state.total
                    },
                    modifier = Modifier.fillMaxWidth(),
                    color = EsperColors.Cyan,
                    trackColor = EsperColors.Background,
                )
                Text(
                    "${state.processed} of ${state.total} processed · ${state.identified} identified",
                    style = MaterialTheme.typography.bodySmall,
                    color = EsperColors.Muted,
                )
                state.currentTitle?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = EsperColors.Text)
                }
            } else if (state.complete) {
                Text(
                    if (state.total == 0) {
                        "No unmatched movies or TV shows to identify."
                    } else {
                        "${state.identified} identified · " +
                            "${(state.total - state.identified).coerceAtLeast(0)} still unidentified"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = EsperColors.Text,
                )
                if (state.total > 0) {
                    Text(
                        "${state.ambiguous} ambiguous · ${state.failedRequests} failed requests",
                        style = MaterialTheme.typography.bodySmall,
                        color = EsperColors.Muted,
                    )
                    Text(
                        "Only unmatched, filename-recognized movies and TV shows are searched. Unsuccessful matches remain local.",
                        style = MaterialTheme.typography.bodySmall,
                        color = EsperColors.Muted,
                    )
                }
            }
            state.error?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = EsperColors.Error)
            }
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun MetadataReviewRow(
    item: MetadataReviewItem,
    busy: Boolean,
    onChoose: (TmdbCandidate) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).esperGlass(MaterialTheme.shapes.medium),
        color = Color.Transparent,
        contentColor = EsperColors.Text,
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                if (item.kind == MediaKind.MOVIE) "Movie · Manual review" else "TV show · Manual review",
                style = MaterialTheme.typography.labelMedium,
                color = EsperColors.Violet,
            )
            Text(
                item.title + (item.year?.let { " ($it)" } ?: ""),
                style = MaterialTheme.typography.titleSmall,
                color = EsperColors.Text,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                item.candidates.forEach { candidate ->
                    OutlinedButton(
                        onClick = { onChoose(candidate) },
                        enabled = !busy,
                    ) {
                        Text(
                            "Use ${candidate.title}${candidate.year?.let { " ($it)" } ?: ""}",
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderRow(folder: SelectedFolder, enabled: Boolean, onRemove: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp).esperGlass(MaterialTheme.shapes.medium),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent, contentColor = EsperColors.Text),
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(folder.displayName, style = MaterialTheme.typography.titleSmall)
                Text(
                    folder.lastScannedAt?.let { "Scanned ${java.text.DateFormat.getDateTimeInstance().format(it)}" }
                        ?: "Not scanned yet",
                    style = MaterialTheme.typography.bodySmall,
                    color = EsperColors.Muted,
                )
            }
            IconButton(
                onClick = onRemove,
                enabled = enabled,
                modifier = Modifier.semantics {
                    contentDescription = "Remove ${folder.displayName} from Esper"
                },
            ) {
                EsperIcon(
                    EsperGlyph.TRASH,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = EsperColors.Muted,
                )
            }
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.esperGlass(MaterialTheme.shapes.medium),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent, contentColor = EsperColors.Text),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge, color = EsperColors.Cyan)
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
