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
import com.thepsychof.esper.ui.theme.EsperGlass
import com.thepsychof.esper.ui.theme.esperGlass
import androidx.compose.foundation.border
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import android.view.ViewGroup
import android.view.WindowManager
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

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

    Surface(modifier.fillMaxSize(), color = Color.Transparent, contentColor = EsperColors.Text) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).padding(top = TopBarSpace, bottom = LocalBottomBarSpace.current),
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
                        modifier = Modifier
                            .esperGlass(RoundedCornerShape(16.dp))
                            .padding(horizontal = 18.dp, vertical = 8.dp),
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
                        modifier = Modifier.fillMaxWidth().esperGlass(RoundedCornerShape(16.dp)),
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
                    onValueChange = {
                        code = it.uppercase().filter(Char::isLetterOrDigit).take(PartySession.CODE_LENGTH)
                    },
                    singleLine = true,
                    label = { Text("Room code") },
                )
            },
            confirmButton = {
                TextButton(
                    enabled = code.length == PartySession.CODE_LENGTH,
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
                        .esperGlass(RoundedCornerShape(12.dp))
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
                                .esperGlass(RoundedCornerShape(12.dp))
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
            Modifier.fillMaxSize().padding(top = 112.dp, start = 20.dp, end = 20.dp),
            contentAlignment = Alignment.TopStart,
        ) {
            PartyLine(notice.name, notice.text, Modifier.widthIn(max = 360.dp))
        }
    }
}

private val partyShadow = Shadow(color = Color.Black, offset = Offset(0f, 1f), blurRadius = 8f)

@Composable
private fun PartyLine(name: String, text: String, modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.bodyMedium.copy(shadow = partyShadow)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(name, color = EsperColors.Cyan, style = style, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(
            text,
            color = Color.White,
            style = style,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

@Suppress("UNUSED_PARAMETER")
@Composable
internal fun PartyChatDialog(activity: Activity?, onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        PartyChatBar(onDismiss)
    }
}

@Composable
private fun PartyChatBar(onDismiss: () -> Unit) {
    val state by PartySession.state.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf("") }
    val messages = state.chat.takeLast(30).asReversed()
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val view = LocalView.current

    LaunchedEffect(Unit) {
        (view.parent as? DialogWindowProvider)?.window?.let { window ->
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            window.setDimAmount(0f)
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            WindowCompat.getInsetsController(window, view).apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            }
        }
        delay(150)
        focus.requestFocus()
        keyboard?.show()
    }

    fun send() {
        if (text.isBlank()) return
        PartySession.sendChat(text)
        text = ""
        keyboard?.hide()
        onDismiss()
    }

    Box(
        Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .safeDrawingPadding()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        contentAlignment = Alignment.BottomStart,
    ) {
        Column(Modifier.widthIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LazyColumn(
                Modifier.fillMaxWidth().heightIn(max = 72.dp),
                reverseLayout = true,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(messages) { message -> PartyLine(message.name, message.text) }
            }
            if (text.isEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("😂", "😮", "😢", "👏", "❤️", "🔥").forEach { emoji ->
                        Box(
                            Modifier
                                .size(36.dp)
                                .playerGlass(CircleShape)
                                .clickable { PartySession.sendReaction(emoji) },
                            contentAlignment = Alignment.Center,
                        ) { Text(emoji, fontSize = 20.sp) }
                    }
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .playerGlass(RoundedCornerShape(50))
                    .padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicTextField(
                    value = text,
                    onValueChange = { text = it.take(500) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = Color.White),
                    cursorBrush = SolidColor(EsperColors.Cyan),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { send() }),
                    modifier = Modifier.weight(1f).focusRequester(focus),
                    decorationBox = { field ->
                        Box {
                            if (text.isEmpty()) Text("Message", color = Color.White.copy(alpha = 0.5f))
                            field()
                        }
                    },
                )
                TextButton(enabled = text.isNotBlank(), onClick = { send() }) { Text("Send") }
            }
        }
    }
}