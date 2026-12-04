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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.thepsychof.esper.data.FilenameParser
import com.thepsychof.esper.data.MediaFile
import com.thepsychof.esper.data.MediaKind
import com.thepsychof.esper.data.MetadataReviewItem
import com.thepsychof.esper.data.SelectedFolder
import com.thepsychof.esper.data.TmdbCandidate
import com.thepsychof.esper.ui.LibraryViewModel
import com.thepsychof.esper.ui.MetadataIdentificationUiState
import com.thepsychof.esper.ui.components.ContentHeading
import com.thepsychof.esper.ui.components.EmptyCinemaState
import com.thepsychof.esper.ui.components.NeonPullToRefreshBox
import com.thepsychof.esper.ui.theme.EsperColors

@Composable
@OptIn(ExperimentalLayoutApi::class)
fun LibraryScreen(
    onPlay: (MediaFile) -> Unit,
    onOpenUnknown: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = viewModel(),
) {
    val context = LocalContext.current
    val folders by viewModel.folders.collectAsStateWithLifecycle(initialValue = emptyList())
    val files by viewModel.mediaFiles.collectAsStateWithLifecycle(initialValue = emptyList())
    val loading by viewModel.loading.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val metadataState by viewModel.metadataIdentification.collectAsStateWithLifecycle()
    val identifiedCount = files.count {
        FilenameParser.parse(it.displayName).kind != MediaKind.UNKNOWN
    }
    val unknownCount = files.size - identifiedCount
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
        isRefreshing = loading,
        onRefresh = viewModel::refreshAll,
        modifier = modifier.fillMaxSize(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 20.dp),
        ) {
            item {
                Text("Library", style = MaterialTheme.typography.headlineMedium)
            }
            item {
                Text(
                    "Your files stay yours. Pull down to scan selected locations.",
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
                    Button(onClick = { folderPicker.launch(null) }) { Text("Add media folder") }
                    if (unknownCount > 0) {
                        OutlinedButton(onClick = onOpenUnknown) { Text("Review $unknownCount unknown") }
                    }
                    Button(
                        onClick = viewModel::identifyMetadata,
                        enabled = !loading && !metadataState.running,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = EsperColors.Surface),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        ) {
                            if (metadataState.running) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = EsperColors.Cyan,
                                    strokeWidth = 2.dp,
                                )
                            }
                            Text("🔄️ MetaData", color = EsperColors.Cyan)
                        }
                    }
                }
            }
            error?.let { errorMessage ->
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
                    Text(
                        statusMessage,
                        color = EsperColors.Cyan,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
            }
            item {
                MetadataIdentificationCard(metadataState)
            }
            items(metadataState.reviewItems, key = { "metadata-review-${it.key}" }) { item ->
                MetadataReviewRow(
                    item = item,
                    busy = metadataState.reviewingKey != null,
                    onChoose = { candidate -> viewModel.identifyReviewItem(item, candidate) },
                )
            }
            item {
                ContentHeading("Selected locations", trailing = "${folders.size} folders")
            }
            if (folders.isEmpty() && !loading) {
                item {
                    EmptyCinemaState(
                        title = "Start with a folder",
                        description = "Choose one or more local folders. Esper scans only the locations you select.",
                    )
                }
            }
            items(folders, key = { "folder-${it.id}" }) { folder ->
                FolderRow(folder)
            }
            item { ContentHeading("Local files", trailing = "${files.size} available") }
            if (files.isEmpty() && folders.isNotEmpty() && !loading) {
                item {
                    EmptyCinemaState(
                        title = "Nothing indexed yet",
                        description = "Pull down to scan your selected locations for supported local videos.",
                    )
                }
            }
            items(files, key = { "media-${it.id}" }) { file ->
                val parsed = FilenameParser.parse(file.displayName)
                Card(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp).clickable { onPlay(file) },
                    colors = CardDefaults.cardColors(containerColor = EsperColors.Surface),
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(file.displayName, style = MaterialTheme.typography.titleSmall, color = EsperColors.Text)
                            Text(
                                file.mimeType ?: "Local video",
                                style = MaterialTheme.typography.labelSmall,
                                color = EsperColors.Muted,
                            )
                        }
                        Text(
                            if (parsed.kind == MediaKind.UNKNOWN) "Needs match" else "Identified",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (parsed.kind == MediaKind.UNKNOWN) EsperColors.Violet else EsperColors.Cyan,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
            }
            item { androidx.compose.foundation.layout.Spacer(Modifier.padding(bottom = 20.dp)) }
        }
    }
}

@Composable
private fun MetadataIdentificationCard(state: MetadataIdentificationUiState) {
    if (!state.running && !state.complete && state.error == null) return
    Card(
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        colors = CardDefaults.cardColors(containerColor = EsperColors.Surface),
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
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        color = EsperColors.Surface,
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
private fun FolderRow(folder: SelectedFolder) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        colors = CardDefaults.cardColors(containerColor = EsperColors.Surface),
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
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = EsperColors.Surface),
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
