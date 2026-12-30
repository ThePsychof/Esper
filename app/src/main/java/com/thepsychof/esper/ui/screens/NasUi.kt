package com.thepsychof.esper.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thepsychof.esper.data.MediaFile
import com.thepsychof.esper.data.NasStatus
import com.thepsychof.esper.data.isNasUri
import com.thepsychof.esper.data.NasCredentials
import com.thepsychof.esper.data.NasFound
import com.thepsychof.esper.data.NasProtocol
import com.thepsychof.esper.data.NasScan
import com.thepsychof.esper.data.NasTrust
import com.thepsychof.esper.data.credentialHost
import com.thepsychof.esper.data.discoverNas
import com.thepsychof.esper.data.nasErrorMessage
import com.thepsychof.esper.data.shareKey
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.text.style.TextOverflow
import com.thepsychof.esper.data.NasLibrary
import com.thepsychof.esper.data.SelectedFolder
import com.thepsychof.esper.ui.theme.EsperColors
import com.thepsychof.esper.ui.theme.esperGlass
import com.thepsychof.esper.ui.components.EsperDropdownMenu
import androidx.compose.foundation.border
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Two stacked drive bays. */
private fun DrawScope.drawNas(origin: Offset, side: Float) {
    val bay = Size(side, side * 0.4f)
    listOf(side * 0.05f, side * 0.55f).forEach { top ->
        val corner = origin + Offset(0f, top)
        drawRoundRect(
            EsperColors.Violet,
            corner,
            bay,
            CornerRadius(side * 0.12f),
            style = Stroke(side * 0.09f),
        )
        drawCircle(EsperColors.Violet, side * 0.07f, corner + Offset(side * 0.24f, bay.height / 2))
    }
}

@Composable
internal fun NasIcon(modifier: Modifier = Modifier) {
    Canvas(modifier.size(18.dp).semantics { contentDescription = "On NAS" }) {
        drawNas(Offset.Zero, size.width)
    }
}

/** Current offline NAS folders, rechecked whenever the screen comes back. */
@Composable
internal fun rememberOfflineNas(): Set<Long> {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { scope.launch { NasStatus.check(context) } }
    val offline by NasStatus.offline.collectAsStateWithLifecycle()
    return offline
}

/** Adds the NAS icon, and dims the item when none of its files can be reached. */
@Composable
internal fun Modifier.nasTagged(files: List<MediaFile>): Modifier {
    val offline by NasStatus.offline.collectAsStateWithLifecycle()
    if (files.none { isNasUri(it.contentUri) }) return linkTagged(files)
    val dimmed = files.all { isNasUri(it.contentUri) && it.folderId in offline }
    return alpha(if (dimmed) 0.45f else 1f).drawWithContent {
        drawContent()
        val side = 18.dp.toPx()
        drawRoundRect(
            Color.Black.copy(alpha = 0.6f),
            Offset(4.dp.toPx(), 4.dp.toPx()),
            Size(side + 8.dp.toPx(), side + 8.dp.toPx()),
            CornerRadius(6.dp.toPx()),
        )
        drawNas(Offset(8.dp.toPx(), 8.dp.toPx()), side)
    }
}

private fun address(folder: SelectedFolder): String {
    val uri = Uri.parse(folder.treeUri)
    val protocol = NasProtocol.of(uri.scheme) ?: return folder.treeUri
    val path = if (protocol == NasProtocol.DLNA) "" else uri.path.orEmpty()
    return "${protocol.label} · ${uri.authority}$path"
}

@Composable
internal fun NasCard(
    folder: SelectedFolder,
    fileCount: Int,
    offline: Boolean,
    selected: Boolean,
    scan: NasScan?,
    enabled: Boolean,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onRescan: () -> Unit,
    onRemove: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
            .then(
                if (selected) {
                    Modifier.border(1.dp, EsperColors.Violet, MaterialTheme.shapes.medium)
                } else {
                    Modifier
                },
            )
            .esperGlass(MaterialTheme.shapes.medium)
            .clickable(onClick = onOpen),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent, contentColor = EsperColors.Text),
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NasIcon(Modifier.padding(end = 12.dp).alpha(if (offline) 0.4f else 1f))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.padding(end = 6.dp).size(8.dp).background(
                            if (offline) EsperColors.Muted else EsperColors.Cyan,
                            CircleShape,
                        ),
                    )
                    Text(
                        folder.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    address(folder),
                    style = MaterialTheme.typography.labelSmall,
                    color = EsperColors.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    when {
                        offline -> "Offline · $fileCount videos"
                        scan is NasScan.Running -> "Scanning… ${scan.found} videos found"
                        scan is NasScan.Failed -> scan.message
                        else -> "$fileCount videos" + (
                            folder.lastScannedAt?.let {
                                " · " + java.text.DateFormat.getDateTimeInstance(
                                    java.text.DateFormat.SHORT,
                                    java.text.DateFormat.SHORT,
                                ).format(it)
                            } ?: " · Not scanned yet"
                            )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (!offline && scan is NasScan.Failed) EsperColors.Error else EsperColors.Muted,
                )
                if (!offline && scan is NasScan.Running) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp, end = 8.dp),
                        color = EsperColors.Cyan,
                        trackColor = EsperColors.Background,
                    )
                }
            }
            Box {
                TextButton(
                    onClick = { menu = true },
                    modifier = Modifier.semantics { contentDescription = "Options for ${folder.displayName}" },
                ) { Text("⋮", style = MaterialTheme.typography.titleLarge) }
                EsperDropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; onRename() })
                    DropdownMenuItem(
                        text = { Text("Rescan") },
                        enabled = enabled && !offline && scan !is NasScan.Running,
                        onClick = { menu = false; onRescan() },
                    )
                    DropdownMenuItem(
                        text = { Text("Remove") },
                        enabled = enabled,
                        onClick = { menu = false; onRemove() },
                    )
                }
            }
        }
    }
}

@Composable
internal fun RenameNasDialog(folder: SelectedFolder, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var name by remember(folder.id) { mutableStateOf(folder.displayName) }
    PlayerDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename NAS") },
        text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }) },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    NasLibrary.rename(context, folder.id, name.trim())
                    onDismiss()
                },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
internal fun AddNasDialog(saved: List<SelectedFolder>, onDismiss: () -> Unit, onAdded: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var protocol by remember { mutableStateOf(NasProtocol.SMB) }
    var host by remember { mutableStateOf("") }
    var start by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var description by remember { mutableStateOf<String?>(null) }
    var serverName by remember { mutableStateOf<String?>(null) }
    // Each step is (key used in the link, name shown). Null until connected.
    var path by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var rootDepth by remember { mutableStateOf(0) }
    var folders by remember { mutableStateOf(emptyList<Pair<String, String>>()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val discovered = remember { mutableStateListOf<NasFound>() }
    var searching by remember { mutableStateOf(true) }
    var search by remember { mutableStateOf(0) }

    LaunchedEffect(search) {
        searching = true
        discovered.clear()
        try {
            discoverNas(context.applicationContext).collect { found ->
                if (discovered.none { it.protocol == found.protocol && it.host == found.host }) {
                    discovered.add(found)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("EsperNas", "Discovery failed", e)
        }
        searching = false
    }

    // Manual DLNA addresses may include the description path.
    val typed = host.trim().substringAfter("://").trimEnd('/', '\\').trimStart('/', '\\')
    val authority = typed.substringBefore('/')
    val dlna = protocol == NasProtocol.DLNA
    val manualDescription = typed.substringAfter('/', "").takeIf(String::isNotEmpty)?.let { "/$it" }
    val deviceDescription = if (dlna) description ?: manualDescription else null

    fun open(target: List<Pair<String, String>>, login: Pair<String, String>?, first: Boolean) {
        busy = true
        error = null
        scope.launch {
            try {
                val uri = NasLibrary.folderUri(protocol, authority, target.map { it.first }, deviceDescription)
                // Connecting by hand accepts the server's current key or certificate.
                if (first) NasTrust(context).forget(uri.host.orEmpty())
                folders = NasLibrary.subfolders(context, uri, login).map { it.key to it.name }
                // Saved only after it worked, so a typo never replaces a good login.
                login?.let {
                    NasCredentials(context).save(credentialHost(uri), shareKey(uri), it.first, it.second)
                }
                if (first) rootDepth = target.size
                path = target
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = nasErrorMessage(e)
            }
            busy = false
        }
    }

    fun connect() {
        val clean = start.trim().trim('/', '\\')
        val parts = when (protocol) {
            NasProtocol.DLNA -> emptyList()
            // An NFS export is one unit, even when it has slashes.
            NasProtocol.NFS -> listOf(clean)
            else -> clean.split('/', '\\').filter(String::isNotBlank)
        }
        val login = if (!dlna && user.isNotBlank()) user.trim() to password else null
        open(parts.map { it to it }, login, true)
    }

    val needsPath = protocol == NasProtocol.SMB || protocol == NasProtocol.NFS
    val ready = authority.isNotBlank() && (!needsPath || start.trim().trim('/', '\\').isNotBlank())

    PlayerDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (path == null) "Add NAS" else "Choose a folder") },
        text = {
            Column(
                Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val current = path
                if (current == null) {
                    Text(
                        if (searching) "Searching your network…" else "Found on your network",
                        style = MaterialTheme.typography.labelMedium,
                        color = EsperColors.Cyan,
                    )
                    discovered.forEach { found ->
                        Column(
                            Modifier.fillMaxWidth().clickable {
                                protocol = found.protocol
                                host = found.host
                                start = found.path
                                description = found.description
                                serverName = found.name
                                error = null
                            }.padding(vertical = 6.dp),
                        ) {
                            Text(found.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${found.protocol.label} · ${found.host}",
                                style = MaterialTheme.typography.labelSmall,
                                color = EsperColors.Muted,
                            )
                        }
                    }
                    if (!searching) {
                        TextButton(onClick = { search++ }) { Text("Search again") }
                    }
                    val known = saved.mapNotNull { folder ->
                        val uri = Uri.parse(folder.treeUri)
                        NasProtocol.of(uri.scheme)?.takeIf { it != NasProtocol.DLNA }
                            ?.let { it to uri.encodedAuthority.orEmpty() }
                    }.distinct()
                    if (known.isNotEmpty()) {
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            known.forEach { (kind, name) ->
                                FilterChip(
                                    selected = protocol == kind && authority == name,
                                    onClick = { protocol = kind; host = name },
                                    label = { Text("$name (${kind.label})") },
                                )
                            }
                        }
                    }
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        NasProtocol.entries.forEach { kind ->
                            FilterChip(
                                selected = protocol == kind,
                                onClick = { protocol = kind; error = null },
                                label = { Text(kind.label) },
                            )
                        }
                    }
                    OutlinedTextField(
                        host,
                        { host = it; description = null; serverName = null },
                        singleLine = true,
                        label = { Text(if (dlna) "Address (pick above)" else "Address (192.168.1.10)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    )
                    if (!dlna) {
                        OutlinedTextField(
                            start, { start = it }, singleLine = true,
                            label = { Text(protocol.pathHint) },
                        )
                        OutlinedTextField(
                            user, { user = it }, singleLine = true,
                            label = { Text(if (protocol == NasProtocol.NFS) "User ID (optional)" else "User") },
                        )
                    }
                    if (!dlna && protocol != NasProtocol.NFS) {
                        OutlinedTextField(
                            password, { password = it }, singleLine = true,
                            label = { Text("Password") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        )
                    }
                    Text(
                        when (protocol) {
                            NasProtocol.FTP, NasProtocol.DAV ->
                                "Not encrypted: the password can be read by others on this network."
                            NasProtocol.NFS -> "NFSv3 only. The export needs the 'insecure' option."
                            NasProtocol.DLNA -> "Pick your media server from the list above."
                            else -> "Leave user empty to reuse a saved login."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = EsperColors.Muted,
                    )
                } else {
                    Text(
                        current.joinToString(" / ") { it.second }.ifEmpty { serverName ?: authority },
                        color = EsperColors.Muted,
                    )
                    if (current.size > rootDepth) {
                        TextButton(enabled = !busy, onClick = { open(current.dropLast(1), null, false) }) {
                            Text("Up")
                        }
                    }
                    folders.forEach { folder ->
                        Text(
                            folder.second,
                            Modifier.fillMaxWidth()
                                .clickable(enabled = !busy) { open(current + folder, null, false) }
                                .padding(vertical = 10.dp),
                        )
                    }
                }
                if (busy) Text("Connecting…", color = EsperColors.Cyan)
                error?.let { Text(it, color = EsperColors.Error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && ready,
                onClick = {
                    val current = path
                    if (current == null) {
                        connect()
                    } else {
                        val label = current.lastOrNull()?.second ?: serverName ?: authority
                        NasLibrary.add(
                            context,
                            NasLibrary.folderUri(protocol, authority, current.map { it.first }, deviceDescription),
                            "$label · ${serverName ?: authority}",
                            onAdded,
                        )
                        onDismiss()
                    }
                },
            ) { Text(if (path == null) "Connect" else "Add this folder") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}