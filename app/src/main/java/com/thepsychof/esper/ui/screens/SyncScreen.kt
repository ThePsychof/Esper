package com.thepsychof.esper.ui.screens

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.res.painterResource
import com.thepsychof.esper.R
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.thepsychof.esper.data.TraktEventSyncState
import com.thepsychof.esper.data.TraktRatings
import com.thepsychof.esper.ui.components.RatingButton
import com.thepsychof.esper.data.TraktWatchEventItem
import com.thepsychof.esper.data.WatchTimestamp
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import com.thepsychof.esper.ui.SyncErrorsViewModel
import com.thepsychof.esper.ui.SyncErrorRow
import com.thepsychof.esper.ui.SyncViewModel
import com.thepsychof.esper.ui.UnidentifiedViewModel
import com.thepsychof.esper.ui.components.IconAction
import com.thepsychof.esper.ui.components.ArtworkImage
import com.thepsychof.esper.ui.components.ArtworkRequests
import com.thepsychof.esper.ui.components.EsperGlyph
import com.thepsychof.esper.ui.components.EsperIcon
import com.thepsychof.esper.ui.theme.EsperColors
import com.thepsychof.esper.ui.theme.esperGlass
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Color
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

@Composable
fun SyncScreen(
    authorizationCallback: Uri?,
    onAuthorizationCallbackHandled: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SyncViewModel = viewModel(),
) {
    val overview by viewModel.overview.collectAsStateWithLifecycle()
    val selectedEventIds by viewModel.selectedEventIds.collectAsStateWithLifecycle()
    val deletingEventId by viewModel.deletingEventId.collectAsStateWithLifecycle()
    val bulkDeleting by viewModel.bulkDeleting.collectAsStateWithLifecycle()
    val connected by viewModel.connected.collectAsStateWithLifecycle()
    val username by viewModel.username.collectAsStateWithLifecycle()
    val connecting by viewModel.connecting.collectAsStateWithLifecycle()
    val handledAuthorizationCallback by viewModel.handledAuthorizationCallback.collectAsStateWithLifecycle()
    val syncing by viewModel.syncing.collectAsStateWithLifecycle()
    val processed by viewModel.processed.collectAsStateWithLifecycle()
    val total by viewModel.total.collectAsStateWithLifecycle()
    val currentTitle by viewModel.currentTitle.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var pendingDeletion by remember { mutableStateOf<TraktWatchEventItem?>(null) }
    val unidentifiedViewModel =
        androidx.lifecycle.viewmodel.compose.viewModel<UnidentifiedViewModel>()
    val unidentifiedRows by unidentifiedViewModel.rows.collectAsStateWithLifecycle()
    var showUnidentified by rememberSaveable { mutableStateOf(false) }
    val errorsViewModel = androidx.lifecycle.viewmodel.compose.viewModel<SyncErrorsViewModel>()
    val errorRows by errorsViewModel.rows.collectAsStateWithLifecycle()
    var showErrors by rememberSaveable { mutableStateOf(false) }
    val movedToUnidentified = remember(unidentifiedRows) {
        unidentifiedRows.mapNotNull { it.library?.event?.eventId }.toSet()
    }
    val visibleEvents = remember(overview, movedToUnidentified) {
        overview.events.filterNot { it.event.eventId in movedToUnidentified }
    }
    LaunchedEffect(unidentifiedRows.isEmpty()) {
        if (unidentifiedRows.isEmpty()) showUnidentified = false
    }
    val bulkDeleteConfirmation = remember(viewModel) {
        BulkDeleteConfirmation(viewModel::deleteSelectedWatchEvents)
    }

    LaunchedEffect(authorizationCallback) {
        authorizationCallback?.let {
            viewModel.handleAuthorizationCallback(it)
        }
    }

    LaunchedEffect(authorizationCallback, handledAuthorizationCallback) {
        if (authorizationCallback != null &&
            handledAuthorizationCallback == authorizationCallback.toString()
        ) {
            onAuthorizationCallbackHandled()
        }
    }

    // If the user opened the browser for OAuth but returned without completing
    // authentication, reset the connecting state so the Connect button is usable again.
    val lifecycleOwner = LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner, viewModel, authorizationCallback) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && authorizationCallback == null) {
                viewModel.resetConnecting()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (showErrors) {
        BackHandler { showErrors = false }
        SyncErrorsScreen(
            rows = errorRows,
            titles = overview.events.associate { it.event.eventId to it.title },
            onBack = { showErrors = false },
            onRetry = { ids ->
                if (!syncing && !bulkDeleting) {
                    viewModel.selectAllEvents(false)
                    ids.forEach { viewModel.setEventSelected(it, true) }
                    viewModel.syncSelectedEvents()
                    showErrors = false
                }
            },
            modifier = modifier,
        )
        return
    }

    if (showUnidentified) {
        BackHandler { showUnidentified = false }
        UnidentifiedScreen(
            viewModel = unidentifiedViewModel,
            onBack = { showUnidentified = false },
            modifier = modifier,
        )
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 18.dp + TopBarSpace,
            bottom = 24.dp + LocalBottomBarSpace.current,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Sync", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "Your local watch history stays in control. Sync runs only when you start it.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = EsperColors.Muted,
                    )
                }
                if (unidentifiedRows.isNotEmpty()) {
                    IconAction(
                        EsperGlyph.WARNING,
                        "Unidentified titles",
                        { showUnidentified = true },
                        tint = EsperColors.Violet,
                        badge = "${unidentifiedRows.size}",
                    )
                }
            }
        }
        item {
            SyncTargetsPanel(overview.enabledProviderNames, overview.partialCount)
        }
        item {
            fun isSelected(state: TraktEventSyncState): Boolean {
                val ids = visibleEvents
                    .filter { it.state == state }
                    .map { it.event.eventId }
                    .toSet()
                return ids.isNotEmpty() && ids == selectedEventIds
            }
            fun toggleSelection(state: TraktEventSyncState) {
                if (syncing || bulkDeleting) return
                val ids = visibleEvents
                    .filter { it.state == state }
                    .map { it.event.eventId }
                    .toSet()
                val alreadySelected = ids == selectedEventIds
                viewModel.selectAllEvents(false)
                if (!alreadySelected) {
                    ids.forEach { viewModel.setEventSelected(it, true) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SyncStatCard(
                    "SYNCED",
                    overview.syncedCount,
                    Modifier.weight(1f),
                    EsperColors.Cyan,
                    onClick = { toggleSelection(TraktEventSyncState.SYNCED) },
                    selected = isSelected(TraktEventSyncState.SYNCED),
                )
                SyncStatCard(
                    "PENDING",
                    overview.pendingCount,
                    Modifier.weight(1f),
                    EsperColors.Violet,
                    onClick = { toggleSelection(TraktEventSyncState.PENDING) },
                    selected = isSelected(TraktEventSyncState.PENDING),
                )
                SyncStatCard(
                    "FAILED",
                    maxOf(overview.failedCount, errorRows.map { it.eventId }.distinct().size),
                    Modifier.weight(1f),
                    EsperColors.Error,
                    onClick = { showErrors = true },
                )
            }
        }
        item {
            Card(
                modifier = Modifier.fillMaxWidth().esperGlass(MaterialTheme.shapes.medium),
                colors = CardDefaults.cardColors(containerColor = Color.Transparent, contentColor = EsperColors.Text),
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
                                "Watch events",
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "Select individual movie or episode viewings. Each event keeps its own date and sync status.",
                                style = MaterialTheme.typography.bodySmall,
                                color = EsperColors.Muted,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (selectedEventIds.isNotEmpty() || bulkDeleting) {
                                IconButton(
                                    onClick = { bulkDeleteConfirmation.request(selectedEventIds) },
                                    enabled = !syncing && !bulkDeleting && deletingEventId == null,
                                ) {
                                    if (bulkDeleting) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(19.dp),
                                            color = EsperColors.Error,
                                            strokeWidth = 2.dp,
                                        )
                                    } else {
                                        EsperIcon(
                                            EsperGlyph.TRASH,
                                            "Delete ${selectedEventIds.size} selected viewings",
                                            Modifier.size(21.dp),
                                            EsperColors.Error,
                                        )
                                    }
                                }
                            }
                            Button(
                                onClick = viewModel::syncSelectedEvents,
                                enabled = overview.enabledProviderNames.isNotEmpty() && selectedEventIds.isNotEmpty() &&
                                    !syncing && !connecting && deletingEventId == null && !bulkDeleting,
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
                                Text(
                                    when {
                                        syncing -> "Syncing"
                                        selectedEventIds.isNotEmpty() -> "Sync (${selectedEventIds.size})"
                                        else -> "Sync"
                                    },
                                    color = EsperColors.Background,
                                )
                            }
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
                            if (total == 0) "Preparing watch events…"
                            else "$processed of $total processed${currentTitle?.let { " · $it" } ?: ""}",
                            style = MaterialTheme.typography.bodySmall,
                            color = EsperColors.Muted,
                        )
                    }
                    Text(
                        "Last sync · ${overview.lastSyncAt?.let(WatchTimestamp::formatLocal) ?: "Never"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = EsperColors.Muted,
                    )
                    val selectableCount = overview.events.count {
                        it.state.canSelectForSync
                    }
                    if (selectableCount > 0) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${selectedEventIds.size} selected",
                                style = MaterialTheme.typography.labelMedium,
                                color = EsperColors.Muted,
                            )
                            OutlinedButton(
                                onClick = { viewModel.selectAllEvents(selectedEventIds.size != selectableCount) },
                                enabled = !syncing && !bulkDeleting,
                            ) {
                                Text(
                                    if (selectedEventIds.size == selectableCount) "Deselect all" else "Select all",
                                )
                            }
                        }
                    }
                    if (overview.needsIdentificationCount > 0) {
                        Text(
                            "${overview.needsIdentificationCount} event${if (overview.needsIdentificationCount == 1) "" else "s"} " +
                                "need valid movie or show identifiers. Fix them from the Unidentified page (top right).",
                            style = MaterialTheme.typography.bodySmall,
                            color = EsperColors.Violet,
                        )
                    }
                    if (overview.needsTimestampCount > 0) {
                        Text(
                            "${overview.needsTimestampCount} event${if (overview.needsTimestampCount == 1) "" else "s"} " +
                                "need a valid watch date and time before syncing.",
                            style = MaterialTheme.typography.bodySmall,
                            color = EsperColors.Violet,
                        )
                    }
                    error?.let { Text(it, color = EsperColors.Error, style = MaterialTheme.typography.bodySmall) }
                    message?.let { Text(it, color = EsperColors.Cyan, style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
        if (overview.events.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth().esperGlass(MaterialTheme.shapes.medium),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent, contentColor = EsperColors.Text),
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("No watch events yet", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Events are recorded when playback completes or when you explicitly mark an item watched. " +
                                "Movies and each TV episode appear as separate viewings.",
                            style = MaterialTheme.typography.bodySmall,
                            color = EsperColors.Muted,
                        )
                    }
                }
            }
        } else {
            items(visibleEvents, key = { it.event.eventId }) { item ->
                TraktWatchEventRow(
                    item = item,
                    selected = item.event.eventId in selectedEventIds,
                    onSelectedChange = { viewModel.setEventSelected(item.event.eventId, it) },
                    deleteEnabled = !syncing && deletingEventId == null && !bulkDeleting,
                    onDelete = { pendingDeletion = item },
                    onEditTime = {
                        showWatchTimePicker(context, item.event.watchedAtUtcMs) { watchedAtUtcMs ->
                            viewModel.updateWatchEventTimestamp(item.event.eventId, watchedAtUtcMs)
                        }
                    },
                )
            }
        }

    }

    pendingDeletion?.let { item ->
        PlayerDialog(
            onDismissRequest = { pendingDeletion = null },
            title = { Text("Delete completed viewing?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(item.title, fontWeight = FontWeight.SemiBold)
                    item.subtitle?.let {
                        Text(it, color = EsperColors.Muted)
                    }
                    Text(
                        item.event.watchedAtUtcMs?.let {
                            "Watched · ${WatchTimestamp.formatLocal(it)}"
                        } ?: "Watch time not set",
                        color = EsperColors.Muted,
                    )
                    Text("This removes only this viewing from local history.")
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeletion = null
                        viewModel.deleteWatchEvent(item.event.eventId)
                    },
                ) {
                    Text("Delete", color = EsperColors.Error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeletion = null }) {
                    Text("Cancel")
                }
            },
        )
    }
    bulkDeleteConfirmation.pendingEventIds?.let { eventIds ->
        val count = eventIds.size
        PlayerDialog(
            onDismissRequest = bulkDeleteConfirmation::cancel,
            title = { Text("Delete selected viewings?") },
            text = {
                Text(
                    "Delete $count selected viewing${if (count == 1) "" else "s"} from local history? " +
                        "This does not remove anything from your sync services.",
                )
            },
            confirmButton = {
                TextButton(onClick = bulkDeleteConfirmation::confirm) {
                    Text("Delete", color = EsperColors.Error)
                }
            },
            dismissButton = {
                TextButton(onClick = bulkDeleteConfirmation::cancel) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun SyncTargetsPanel(providers: Collection<String>, partialCount: Int) {
    Column(
        Modifier
            .fillMaxWidth()
            .esperGlass(RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (providers.isEmpty()) {
            Text(
                "No service is on. Connect and turn one on in Settings → Sync.",
                style = MaterialTheme.typography.bodyMedium,
                color = EsperColors.Violet,
            )
        } else {
            Text(
                "Sends to:",
                style = MaterialTheme.typography.labelMedium,
                color = EsperColors.Cyan,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                providers.forEach { name -> SyncTargetChip(name) }
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Color.White.copy(alpha = 0.10f)),
        )
        Text(
            "Add-only: Sync never changes or removes anything on a service.",
            style = MaterialTheme.typography.bodySmall,
            color = EsperColors.Muted,
        )
        if (partialCount > 0) {
            Text(
                "$partialCount viewing${if (partialCount == 1) "" else "s"} " +
                    "partly synced. Select and sync again to finish.",
                style = MaterialTheme.typography.bodySmall,
                color = EsperColors.Violet,
            )
        }
    }
}

@Composable
private fun SyncTargetChip(name: String) {
    val logo = when (name.lowercase().filter { it.isLetter() }) {
        "trakt" -> R.drawable.trakt_logo
        "flicklist" -> R.drawable.flicklist_logo
        "simkl" -> R.drawable.simkl_logo
        else -> null
    }
    Row(
        Modifier
            .esperGlass(RoundedCornerShape(50))
            .padding(start = 8.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (logo != null) {
            Image(
                painter = painterResource(logo),
                contentDescription = null,
                modifier = Modifier.size(24.dp).clip(RoundedCornerShape(7.dp)),
            )
            Spacer(Modifier.width(8.dp))
        } else {
            Spacer(Modifier.width(6.dp).height(24.dp))
        }
        Text(name, style = MaterialTheme.typography.labelLarge, color = EsperColors.Text)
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
                Image(
                    painter = painterResource(R.drawable.trakt_logo),
                    contentDescription = null,
                    modifier = Modifier.size(36.dp),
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
                if (callbackIssue != null) {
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
@OptIn(ExperimentalLayoutApi::class)
private fun TraktWatchEventRow(
    item: TraktWatchEventItem,
    selected: Boolean,
    deleteEnabled: Boolean,
    onSelectedChange: (Boolean) -> Unit,
    onDelete: () -> Unit,
    onEditTime: () -> Unit,
) {
    val canSelect = item.state.canSelectForSync
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (selected) {
                    Modifier.border(1.dp, EsperColors.Cyan, RoundedCornerShape(16.dp))
                } else {
                    Modifier
                },
            )
            .esperGlass(RoundedCornerShape(16.dp))
            .clickable(enabled = canSelect) { onSelectedChange(!selected) },
        colors = CardDefaults.cardColors(containerColor = Color.Transparent, contentColor = EsperColors.Text),
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkImage(
                request = when {
                    item.episode != null -> ArtworkRequests.episode(item.episode, item.show?.title ?: item.title)
                    item.movie != null -> ArtworkRequests.moviePoster(item.movie)
                    else -> ArtworkRequests.local(item.title)
                },
                contentDescription = "${item.title} artwork",
                modifier = Modifier.width(62.dp).height(92.dp).clip(RoundedCornerShape(10.dp)),
            )
            Column(
                Modifier.weight(1f).padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                item.subtitle?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = EsperColors.Muted)
                }
                Text(
                    item.event.watchedAtUtcMs?.let(WatchTimestamp::formatLocal) ?: "Watch time required",
                    style = MaterialTheme.typography.labelSmall,
                    color = EsperColors.Muted,
                )
                Text(
                    if (item.partial && item.state == TraktEventSyncState.PENDING) {
                        "Partly synced · sync again to finish"
                    } else {
                        "Sync · ${item.state.label}"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = item.state.color,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    IconAction(
                        EsperGlyph.EDIT,
                        if (item.event.watchedAtUtcMs == null) "Set watch time" else "Edit watch time",
                        onEditTime,
                        enabled = item.state != TraktEventSyncState.SYNCED,
                    )
                    IconAction(
                        EsperGlyph.TRASH,
                        "Delete viewing",
                        onDelete,
                        tint = EsperColors.Error,
                        enabled = deleteEnabled,
                    )
                    val ratingKey = when {
                        item.episode != null -> TraktRatings.episodeKey(
                            item.event.mediaFileId,
                            item.event.episodeNumber ?: item.episode.episodeNumber,
                        )
                        item.movie != null -> TraktRatings.movieKey(item.event.mediaFileId)
                        else -> null
                    }
                    if (ratingKey != null) RatingButton(ratingKey, item.title)
                }
            }
            if (canSelect) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = onSelectedChange,
                )
            } else if (item.state == TraktEventSyncState.SYNCED) {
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
    onClick: (() -> Unit)? = null,
    selected: Boolean = false,
) {
    Card(
        modifier = modifier
            .then(if (selected) Modifier.border(2.dp, color, RoundedCornerShape(16.dp)) else Modifier)
            .esperGlass(RoundedCornerShape(16.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent, contentColor = EsperColors.Text),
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

@Composable
private fun SyncErrorsScreen(
    rows: List<SyncErrorRow>,
    titles: Map<String, String>,
    onBack: () -> Unit,
    onRetry: (Set<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp + TopBarSpace, bottom = 20.dp + LocalBottomBarSpace.current),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onBack) { Text("Back") }
                Text("Sync errors", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Retry sends these viewings again right away. " +
                        "Services that already have a viewing are skipped.",
                    style = MaterialTheme.typography.bodySmall,
                    color = EsperColors.Muted,
                )
            }
        }
        if (rows.isEmpty()) {
            item { Text("No errors.", color = EsperColors.Muted) }
        }
        rows.groupBy { it.provider }.forEach { (provider, list) ->
            item(key = "header:$provider") {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(provider, style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { onRetry(list.map { it.eventId }.toSet()) }) {
                        Text("Retry (${list.size})")
                    }
                }
            }
            items(list, key = { "${it.provider}:${it.eventId}" }) { row ->
                Card(
                    modifier = Modifier.fillMaxWidth().esperGlass(MaterialTheme.shapes.medium),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent, contentColor = EsperColors.Text),
                ) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(titles[row.eventId] ?: "Viewing", style = MaterialTheme.typography.bodyLarge)
                        Text(row.message, style = MaterialTheme.typography.bodySmall, color = EsperColors.Error)
                    }
                }
            }
        }
    }
}

private val TraktEventSyncState.label: String
    get() = when (this) {
        TraktEventSyncState.PENDING -> "Pending"
        TraktEventSyncState.SYNCED -> "Synced"
        TraktEventSyncState.FAILED -> "Failed · retry available"
        TraktEventSyncState.NEEDS_IDENTIFICATION -> "Needs identification"
        TraktEventSyncState.NEEDS_TIMESTAMP -> "Needs watch time"
    }

private val TraktEventSyncState.color
    get() = when (this) {
        TraktEventSyncState.PENDING -> EsperColors.Violet
        TraktEventSyncState.SYNCED -> EsperColors.Cyan
        TraktEventSyncState.FAILED -> EsperColors.Error
        TraktEventSyncState.NEEDS_IDENTIFICATION,
        TraktEventSyncState.NEEDS_TIMESTAMP -> EsperColors.Muted
    }

private fun showWatchTimePicker(
    context: Context,
    currentUtcMs: Long?,
    onSelected: (Long) -> Unit,
) {
    val zoneId = ZoneId.systemDefault()
    val initial = currentUtcMs?.let {
        Instant.ofEpochMilli(it).atZone(zoneId).toLocalDateTime()
    } ?: LocalDateTime.now(zoneId)
    DatePickerDialog(
        context,
        { _, year, month, dayOfMonth ->
            TimePickerDialog(
                context,
                { _, hourOfDay, minute ->
                    val localDateTime = LocalDateTime.of(
                        year,
                        month + 1,
                        dayOfMonth,
                        hourOfDay,
                        minute,
                    )
                    onSelected(WatchTimestamp.fromLocalDateTime(localDateTime, zoneId))
                },
                initial.hour,
                initial.minute,
                android.text.format.DateFormat.is24HourFormat(context),
            ).show()
        },
        initial.year,
        initial.monthValue - 1,
        initial.dayOfMonth,
    ).apply {
        datePicker.maxDate = System.currentTimeMillis()
    }.show()
}
