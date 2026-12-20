package com.thepsychof.esper.ui.screens

import android.app.Activity
import android.content.Context
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thepsychof.esper.party.PartySession
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.lifecycle.viewmodel.compose.viewModel
import com.thepsychof.esper.data.MediaFile
import com.thepsychof.esper.ui.BrowseViewModel
import com.thepsychof.esper.ui.components.EsperGlyph
import com.thepsychof.esper.ui.components.EsperIcon
import com.thepsychof.esper.ui.theme.EsperColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip

@Composable
fun WatchPartyScreen(
    onChooseVideo: () -> Unit,
    modifier: Modifier = Modifier,
    onPlayFile: ((MediaFile) -> Unit)? = null,
) {
    val context = LocalContext.current.applicationContext
    val prefs = remember { context.getSharedPreferences("watch_party", Context.MODE_PRIVATE) }
    val state by PartySession.state.collectAsStateWithLifecycle()
    val rooms by PartySession.rooms.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf(prefs.getString("name", null) ?: Build.MODEL) }
    var roomName by rememberSaveable { mutableStateOf("Movie night") }
    var code by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    var addressError by remember { mutableStateOf<String?>(null) }
    var joinTarget by remember { mutableStateOf<PartySession.Room?>(null) }
    var showPicker by remember { mutableStateOf(false) }
    val inRoom = state.role != PartySession.Role.NONE
    val displayName = name.trim().ifBlank { Build.MODEL }

    DisposableEffect(inRoom) {
        if (!inRoom) PartySession.startDiscovery(context)
        onDispose { PartySession.stopDiscovery() }
    }

    Surface(modifier.fillMaxSize(), color = EsperColors.Background, contentColor = EsperColors.Text) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Watch party", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                "Everyone plays their own copy of the movie. Esper keeps the timeline in sync " +
                    "over your Wi-Fi, with no server.",
                color = EsperColors.Muted,
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it.take(24)
                    prefs.edit().putString("name", name).apply()
                },
                singleLine = true,
                label = { Text("Your name") },
                enabled = !inRoom,
                modifier = Modifier.fillMaxWidth(),
            )

            state.error?.let { Text(it, color = EsperColors.Error) }

            if (inRoom) {
                Text(state.roomName, style = MaterialTheme.typography.titleMedium)
                if (state.connecting) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(Modifier.size(20.dp), color = EsperColors.Cyan, strokeWidth = 2.dp)
                        Text("Connecting…", color = EsperColors.Muted)
                    }
                } else if (state.role == PartySession.Role.HOST) {
                    Text("Room code", color = EsperColors.Muted, style = MaterialTheme.typography.labelMedium)
                    Text(
                        state.code,
                        color = EsperColors.Cyan,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 6.sp,
                    )
                    Text(
                        "Friends on the same Wi-Fi will see this room. Manual address: ${state.address}",
                        color = EsperColors.Muted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        "Only you control play, pause and seek. The party ends when you leave.",
                        color = EsperColors.Muted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    Text(
                        "Connected. The host controls play, pause and seek.",
                        color = EsperColors.Muted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (state.members.isNotEmpty()) {
                    Text("Watching (${state.members.size})", style = MaterialTheme.typography.titleSmall)
                    state.members.forEach {
                        Text(if (it.isHost) "${it.name} · host" else it.name, color = EsperColors.Muted)
                    }
                }
                Button(
                    onClick = { if (onPlayFile != null) showPicker = true else onChooseVideo() },
                    enabled = !state.connecting,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EsperColors.Cyan,
                        contentColor = EsperColors.Background,
                    ),
                ) { Text("Choose my video") }
                TextButton(onClick = PartySession::leave) { Text("Leave party", color = EsperColors.Error) }
            } else {
                Text("Host a party", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = roomName,
                    onValueChange = { roomName = it.take(30) },
                    singleLine = true,
                    label = { Text("Room name") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        PartySession.startHost(context, roomName.trim().ifBlank { "Movie night" }, displayName)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EsperColors.Cyan,
                        contentColor = EsperColors.Background,
                    ),
                ) { Text("Start room") }

                Text("Join a party", style = MaterialTheme.typography.titleMedium)
                if (rooms.isEmpty()) {
                    Text("Looking for rooms on this Wi-Fi…", color = EsperColors.Muted)
                }
                rooms.forEach { room ->
                    TextButton(
                        onClick = {
                            code = ""
                            joinTarget = room
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(room.name) }
                }
                OutlinedTextField(
                    value = address,
                    onValueChange = {
                        address = it.trim()
                        addressError = null
                    },
                    singleLine = true,
                    label = { Text("Or enter the host address") },
                    placeholder = { Text("192.168.1.20:4567") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                addressError?.let { Text(it, color = EsperColors.Error, style = MaterialTheme.typography.bodySmall) }
                TextButton(
                    onClick = {
                        val parts = address.split(":")
                        val port = parts.getOrNull(1)?.toIntOrNull()
                        if (parts.size != 2 || parts[0].isBlank() || port == null || port !in 1..65535) {
                            addressError = "Use the format 192.168.1.20:4567"
                        } else {
                            code = ""
                            joinTarget = PartySession.Room(address, parts[0], port)
                        }
                    },
                    enabled = address.isNotBlank(),
                ) { Text("Join by address") }
            }
        }
    }

    joinTarget?.let { room ->
        PlayerDialog(
            onDismissRequest = { joinTarget = null },
            containerColor = EsperColors.Surface,
            titleContentColor = EsperColors.Text,
            textContentColor = EsperColors.Text,
            title = { Text("Join ${room.name}") },
            text = {
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.uppercase().filter(Char::isLetterOrDigit).take(6) },
                    singleLine = true,
                    label = { Text("Room code") },
                )
            },
            confirmButton = {
                TextButton(
                    enabled = code.length == 6,
                    onClick = {
                        joinTarget = null
                        PartySession.join(context, room.host, room.port, code, displayName)
                    },
                ) { Text("Join") }
            },
            dismissButton = { TextButton(onClick = { joinTarget = null }) { Text("Cancel") } },
        )
    }

    if (showPicker && onPlayFile != null) {
        LibraryVideoPickerDialog(
            onDismiss = { showPicker = false },
            onPickLibrary = { file ->
                showPicker = false
                onPlayFile(file)
            },
            onPickOutside = {
                showPicker = false
                onChooseVideo()
            },
        )
    }
}

@Composable
private fun LibraryVideoPickerDialog(
    onDismiss: () -> Unit,
    onPickLibrary: (MediaFile) -> Unit,
    onPickOutside: () -> Unit,
) {
    val browseViewModel: BrowseViewModel = viewModel()
    val entries by browseViewModel.entries.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    val identified = remember(entries, query) {
        entries
            .filterNot { it.isUnknown }
            .filter { query.isBlank() || homeEntryTitle(it).contains(query, ignoreCase = true) ||
                homeEntrySubtitle(it).contains(query, ignoreCase = true) }
            .sortedBy { homeEntryTitle(it).lowercase() }
    }
    PlayerDialog(
        onDismissRequest = onDismiss,
        containerColor = EsperColors.Surface,
        titleContentColor = EsperColors.Text,
        textContentColor = EsperColors.Text,
        title = { Text("Choose your video") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    label = { Text("Search your library") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(EsperColors.SurfaceHigh)
                        .clickable(onClick = onPickOutside)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    EsperIcon(EsperGlyph.ADD, null, Modifier.size(20.dp), EsperColors.Cyan)
                    Text("Pick a file from your phone", color = EsperColors.Text)
                }
                if (identified.isEmpty()) {
                    Text(
                        "No identified titles found.",
                        color = EsperColors.Muted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                LazyColumn(
                    Modifier.fillMaxWidth().heightIn(max = 340.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(identified, key = { "party-pick-${it.file.id}" }) { entry ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(EsperColors.SurfaceHigh.copy(alpha = 0.5f))
                                .clickable { onPickLibrary(entry.file) }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Text(
                                homeEntryTitle(entry),
                                color = EsperColors.Text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                homeEntrySubtitle(entry),
                                color = EsperColors.Muted,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Shows the latest chat message or reaction for a few seconds over the video. */
@Composable
internal fun PartyToastOverlay() {
    var current by remember { mutableStateOf<PartySession.Notice?>(null) }
    LaunchedEffect(Unit) {
        PartySession.notices.collectLatest { notice ->
            current = notice
            delay(3_500)
            current = null
        }
    }
    current?.let { notice ->
        Box(
            Modifier.fillMaxSize().padding(top = 72.dp, start = 16.dp, end = 16.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            Surface(
                color = Color.Black.copy(alpha = 0.78f),
                shape = RoundedCornerShape(50),
                border = androidx.compose.foundation.BorderStroke(1.dp, EsperColors.Cyan.copy(alpha = 0.35f)),
            ) {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(notice.name, color = EsperColors.Cyan, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(
                        notice.text,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }
        }
    }
}

@Composable
internal fun PartyChatDialog(activity: Activity?, onDismiss: () -> Unit) {
    val state by PartySession.state.collectAsStateWithLifecycle()
    var text by remember { mutableStateOf("") }
    val messages = state.chat.takeLast(30)
    val scroll = rememberScrollState()
    LaunchedEffect(messages.size) { scroll.animateScrollTo(scroll.maxValue) }
    PlayerPanel(
        title = state.roomName,
        subtitle = "${state.members.size} watching",
        activity = activity,
        scrollable = false,
        onDismiss = onDismiss,
        footer = {
            Column(
                Modifier.padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    listOf("😂", "😮", "😢", "👏", "❤️", "🔥").forEach { emoji ->
                        Box(
                            Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(EsperColors.SurfaceHigh)
                                .clickable { PartySession.sendReaction(emoji) },
                            contentAlignment = Alignment.Center,
                        ) { Text(emoji, fontSize = 22.sp) }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it.take(500) },
                        singleLine = true,
                        placeholder = { Text("Message") },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        enabled = text.isNotBlank(),
                        onClick = {
                            PartySession.sendChat(text)
                            text = ""
                        },
                    ) { Text("Send") }
                }
            }
        },
    ) {
        Column(
            Modifier.weight(1f, fill = false).heightIn(min = 96.dp).verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (messages.isEmpty()) {
                Text("No messages yet. Send a reaction or say hi.", color = EsperColors.Muted)
            }
            messages.forEach { message ->
                Column(
                    Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(EsperColors.SurfaceHigh.copy(alpha = 0.6f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        message.name,
                        color = EsperColors.Cyan,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(message.text, color = EsperColors.Text)
                }
            }
        }
    }
}