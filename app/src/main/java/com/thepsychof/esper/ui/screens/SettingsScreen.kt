package com.thepsychof.esper.ui.screens

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.thepsychof.esper.R
import com.thepsychof.esper.data.SubDlSettings
import com.thepsychof.esper.ui.SettingsViewModel
import com.thepsychof.esper.ui.SyncSettingsViewModel
import com.thepsychof.esper.ui.components.EsperGlyph
import com.thepsychof.esper.ui.components.EsperIcon
import com.thepsychof.esper.ui.theme.EsperColors
import com.thepsychof.esper.ui.theme.esperGlass
import com.thepsychof.esper.ui.theme.EsperThemeStore

private const val DONATION_BTC_ADDRESS = "bc1q8fxtf2a892rsn0jr94zlev7wttfs9mqcp6kan9"

@Composable
fun SettingsScreen(
    onOpenLibrary: () -> Unit = {},
    onOpenSync: () -> Unit = {},
    providerCallback: Uri? = null,
    onProviderCallbackHandled: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = viewModel(),
    syncViewModel: SyncSettingsViewModel = viewModel(),
) {
    val context = LocalContext.current
    val versionName = remember {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }
    val message by viewModel.message.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val exportPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        if (uri != null) viewModel.exportDiary(uri)
    }
    var openSection by rememberSaveable { mutableStateOf<String?>(null) }
    fun toggle(id: String) {
        openSection = if (openSection == id) null else id
    }
    LaunchedEffect(providerCallback) {
        if (providerCallback != null) {
            openSection = "sync"
            syncViewModel.handleProviderCallback(providerCallback)
            onProviderCallbackHandled()
        }
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = TopBarSpace, bottom = LocalBottomBarSpace.current),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            "Settings",
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(top = 20.dp),
        )
        Text("Neon Cinema · Dark · Local-first", color = EsperColors.Muted)
        error?.let { StatusMessage(it, isError = true) }
        message?.let { StatusMessage(it, isError = false) }

        SettingsSection(
            glyph = EsperGlyph.SETTINGS,
            title = "Theme",
            summary = if (EsperThemeStore.legacy) "Legacy" else "Cyberpunk",
            expanded = openSection == "theme",
            onToggle = { toggle("theme") },
        ) {
            listOf("Cyberpunk" to false, "Legacy" to true).forEach { (name, legacy) ->
                ActionRow(
                    icon = {
                        if (EsperThemeStore.legacy == legacy) {
                            EsperIcon(EsperGlyph.CHECK, "Selected", Modifier.size(20.dp), EsperColors.Cyan)
                        } else {
                            Spacer(Modifier.size(20.dp))
                        }
                    },
                    label = name,
                    onClick = { EsperThemeStore.set(context, legacy) },
                )
            }
        }

        SettingsSection(
            glyph = EsperGlyph.LIBRARY,
            title = "Library",
            summary = "Selected folders only",
            expanded = openSection == "library",
            onToggle = { toggle("library") },
        ) {
            BodyText("Esper scans only folders you pick. Your files are never moved.")
            ActionRow(
                icon = { RowGlyph(EsperGlyph.LIBRARY) },
                label = "Open Library",
                onClick = onOpenLibrary,
            )
        }

        SettingsSection(
            glyph = EsperGlyph.MOVIE,
            title = "Playback",
            summary = "Speed, seek, gestures",
            expanded = openSection == "playback",
            onToggle = { toggle("playback") },
        ) {
            BodyText("Resume position is saved on this device.")
            BodyText("Speed, seek step, gestures and more: open any video, then ⋮ → Player settings.")
        }

        SettingsSection(
            glyph = EsperGlyph.CAPTIONS,
            title = "Subtitles & audio",
            summary = "Chosen in the player",
            expanded = openSection == "subtitles",
            onToggle = { toggle("subtitles") },
        ) {
            BodyText("Esper remembers your audio language and any subtitle file you add. For online subtitle search, add your SubDL key under API keys.")
        }


        SettingsSection(
            glyph = EsperGlyph.SYNC,
            title = "Sync",
            summary = "Trakt · FlickList · Simkl · Letterboxd",
            expanded = openSection == "sync",
            onToggle = { toggle("sync") },
        ) {
            SyncProvidersSection(syncViewModel)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .esperGlass(RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    painter = painterResource(R.drawable.letterboxd_logo),
                    contentDescription = null,
                    modifier = Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)),
                    contentScale = ContentScale.Fit,
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    "Letterboxd",
                    color = EsperColors.Text,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { exportPicker.launch("esper-letterboxd-diary.csv") }) {
                    Text("Export")
                }
            }
            ActionRow(
                icon = { RowGlyph(EsperGlyph.SYNC) },
                label = "Open Sync",
                onClick = onOpenSync,
            )
        }

        SettingsSection(
            glyph = EsperGlyph.LOCK,
            title = "API keys",
            summary = "TMDB · SubDL",
            expanded = openSection == "apikeys",
            onToggle = { toggle("apikeys") },
        ) {
            Text("TMDB", style = MaterialTheme.typography.titleSmall, color = EsperColors.Text)
            BodyText("Movies and shows use Esper's shared TMDB app. No key or account needed. TMDB provides no playback.")
            Text("SubDL", style = MaterialTheme.typography.titleSmall, color = EsperColors.Text)
            SubDlKeyEditor()
        }

        SettingsSection(
            glyph = EsperGlyph.SETTINGS,
            title = "About Esper",
            summary = "Version $versionName",
            expanded = openSection == "about",
            onToggle = { toggle("about") },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(R.drawable.esper_brand_logo),
                    contentDescription = "Esper logo",
                    modifier = Modifier.size(44.dp),
                    contentScale = ContentScale.Fit,
                )
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Esper", style = MaterialTheme.typography.titleSmall, color = EsperColors.Text)
                    Text(
                        "Version $versionName",
                        style = MaterialTheme.typography.labelMedium,
                        color = EsperColors.Muted,
                    )
                }
            }
            BodyText("Your library and history stay on this device.")

            Text(
                "Support Esper · Bitcoin only",
                style = MaterialTheme.typography.titleSmall,
                color = EsperColors.Text,
                modifier = Modifier.padding(top = 4.dp),
            )
            SelectionContainer {
                Text(
                    DONATION_BTC_ADDRESS,
                    style = MaterialTheme.typography.bodySmall,
                    color = EsperColors.Muted,
                )
            }
            ActionRow(
                icon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_donate),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = Color(0xFFF7931A),
                    )
                },
                label = "Donate with Bitcoin",
                onClick = {
                    try {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("bitcoin:$DONATION_BTC_ADDRESS")),
                        )
                    } catch (_: ActivityNotFoundException) {
                        copyDonationAddress(context)
                    }
                },
            )
            ActionRow(
                icon = {
                    Text("₿", style = MaterialTheme.typography.titleMedium, color = Color(0xFFF7931A))
                },
                label = "Copy address",
                onClick = { copyDonationAddress(context) },
            )

            Row(
                Modifier.padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF24292F))
                        .clickable { openLink(context, "https://github.com/ThePsychof/Esper") }
                        .semantics { contentDescription = "Esper on GitHub" },
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_github),
                        contentDescription = null,
                        modifier = Modifier.size(26.dp),
                    )
                }
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable { openLink(context, "https://www.reddit.com/r/EsperApp") }
                        .semantics { contentDescription = "Esper on Reddit" },
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_reddit),
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                    )
                }
            }

            Row(
                Modifier.padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    painter = painterResource(R.drawable.tmdb_logo),
                    contentDescription = "TMDB logo",
                    modifier = Modifier.size(width = 62.dp, height = 28.dp),
                    contentScale = ContentScale.Fit,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    "This product uses the TMDB API but is not endorsed or certified by TMDB.",
                    style = MaterialTheme.typography.labelSmall,
                    color = EsperColors.Muted,
                    modifier = Modifier.weight(1f),
                )
            }
        }


        Text(
            "Optional services run only when you start them.",
            modifier = Modifier.padding(top = 2.dp, bottom = 24.dp),
            style = MaterialTheme.typography.labelSmall,
            color = EsperColors.Muted,
        )
    }
}

@Composable
private fun SettingsSection(
    glyph: EsperGlyph,
    title: String,
    summary: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().animateContentSize().esperGlass(RoundedCornerShape(18.dp)),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent, contentColor = EsperColors.Text),
        shape = RoundedCornerShape(18.dp),
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(40.dp).clip(CircleShape)
                        .background(EsperColors.Cyan.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    EsperIcon(glyph, null, Modifier.size(22.dp), EsperColors.Cyan)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, color = EsperColors.Text)
                    Text(summary, style = MaterialTheme.typography.labelMedium, color = EsperColors.Muted)
                }
                EsperIcon(
                    glyph = if (expanded) EsperGlyph.COLLAPSE else EsperGlyph.EXPAND,
                    contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                    modifier = Modifier.size(22.dp),
                    tint = EsperColors.Muted,
                )
            }
            if (expanded) {
                Column(
                    Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        Modifier.fillMaxWidth().height(1.dp),
                        color = EsperColors.Cyan.copy(alpha = 0.18f),
                    ) {}
                    content()
                }
            }
        }
    }
}

@Composable
private fun ActionRow(
    icon: @Composable () -> Unit,
    label: String,
    onClick: () -> Unit,
    description: String = label,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .esperGlass(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .semantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { icon() }
        Spacer(Modifier.width(12.dp))
        Text(label, color = EsperColors.Text, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun RowGlyph(glyph: EsperGlyph) {
    EsperIcon(glyph, null, Modifier.size(20.dp), EsperColors.Cyan)
}

@Composable
private fun BodyText(text: String) {
    Text(text, color = EsperColors.Muted, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun SubDlKeyEditor() {
    val context = LocalContext.current
    var savedKey by remember { mutableStateOf(SubDlSettings.readKey(context)) }
    var keyInput by rememberSaveable { mutableStateOf(savedKey) }
    var showKey by remember { mutableStateOf(false) }
    BodyText(
        "Esper uses SubDL for online subtitle search. Create a free account on subdl.com, open the API " +
            "page of your account, copy your API key and paste it here. The key stays on this phone, " +
            "and the free limits apply to you alone.",
    )
    TextButton(
        onClick = {
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://subdl.com/panel/api"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        },
    ) { Text("Open subdl.com") }
    OutlinedTextField(
        value = keyInput,
        onValueChange = { keyInput = it },
        singleLine = true,
        label = { Text("SubDL API key") },
        modifier = Modifier.fillMaxWidth(),
        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            TextButton(onClick = { showKey = !showKey }) { Text(if (showKey) "Hide" else "Show") }
        },
    )
    Row {
        TextButton(
            enabled = keyInput.isNotBlank() && keyInput.trim() != savedKey,
            onClick = {
                val key = keyInput.trim()
                SubDlSettings.saveKey(context, key)
                savedKey = key
            },
        ) { Text("Save key") }
        if (savedKey.isNotBlank()) {
            TextButton(
                onClick = {
                    SubDlSettings.saveKey(context, "")
                    savedKey = ""
                    keyInput = ""
                },
            ) { Text("Remove key") }
        }
    }
    if (savedKey.isNotBlank()) {
        BodyText("A SubDL key is saved on this phone. Editing it here updates subtitle search too.")
    }
}

private fun openLink(context: Context, url: String) {
    try {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No app can open this link", Toast.LENGTH_SHORT).show()
    }
}

private fun copyDonationAddress(context: Context) {
    context.getSystemService(ClipboardManager::class.java)
        .setPrimaryClip(ClipData.newPlainText("Bitcoin address", DONATION_BTC_ADDRESS))
    // Android 13+ shows its own clipboard confirmation.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(context, "Bitcoin address copied", Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun SyncProvidersSection(vm: SyncSettingsViewModel) {
    val context = LocalContext.current
    val rows by vm.rows.collectAsStateWithLifecycle()
    val code by vm.flickListCode.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val openUri by vm.openUri.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    var disconnectId by remember { mutableStateOf<String?>(null) }

    disconnectId?.let { id ->
        val name = rows.firstOrNull { it.id == id }?.name ?: "this service"
        PlayerDialog(
            onDismissRequest = { disconnectId = null },
            title = { Text("Disconnect $name?") },
            text = { Text("You'll need to sign in again to sync with it. Your local history stays.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.disconnect(id)
                    disconnectId = null
                }) { Text("Disconnect", color = EsperColors.Error) }
            },
            dismissButton = { TextButton(onClick = { disconnectId = null }) { Text("Cancel") } },
        )
    }

    LaunchedEffect(openUri) {
        openUri?.let {
            openLink(context, it.toString())
            vm.consumeOpenUri()
        }
    }

    BodyText(
        "Turn on one or more services. Sync sends your selected viewings and ratings to every service " +
            "that is on. It only adds data: nothing on a service is removed, and nothing syncs by itself.",
    )
    error?.let { StatusMessage(it, isError = true) }
    message?.let { StatusMessage(it, isError = false) }

    rows.forEach { row ->
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .esperGlass(RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val logo = when (row.id) {
                    "trakt" -> R.drawable.trakt_logo
                    "flicklist" -> R.drawable.flicklist_logo
                    "simkl" -> R.drawable.simkl_logo
                    else -> null
                }
                if (logo != null) {
                    Image(
                        painter = painterResource(logo),
                        contentDescription = null,
                        modifier = Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)),
                        contentScale = ContentScale.Fit,
                    )
                    Spacer(Modifier.width(12.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(row.name, color = EsperColors.Text, style = MaterialTheme.typography.titleSmall)
                    Text(
                        when {
                            row.connected && row.username != null -> "Connected as ${row.username}"
                            row.connected -> "Connected"
                            else -> "Not connected"
                        },
                        color = EsperColors.Muted,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                Switch(
                    checked = row.enabled && row.connected,
                    enabled = row.connected,
                    onCheckedChange = { vm.setEnabled(row.id, it) },
                )
            }
            when (row.id) {
                "trakt" -> if (row.connected) {
                    TextButton(onClick = { disconnectId = row.id }) { Text("Disconnect") }
                } else {
                    TextButton(
                        enabled = busy == null,
                        onClick = { vm.connectTrakt() },
                    ) { Text(if (busy == "trakt") "Connecting…" else "Connect Trakt") }
                }
                "flicklist" -> {
                    val pending = code
                    if (pending != null) {
                        BodyText("Open ${pending.verificationUri} and enter this code:")
                        SelectionContainer {
                            Text(
                                pending.userCode,
                                style = MaterialTheme.typography.headlineSmall,
                                color = EsperColors.Cyan,
                            )
                        }
                        Row {
                            TextButton(onClick = { openLink(context, pending.verificationUri) }) {
                                Text("Open FlickList")
                            }
                            TextButton(onClick = { vm.cancelFlickList() }) { Text("Cancel") }
                        }
                    } else if (row.connected) {
                        TextButton(onClick = { disconnectId = row.id }) { Text("Disconnect") }
                    } else {
                        TextButton(
                            enabled = busy == null,
                            onClick = { vm.connectFlickList() },
                        ) { Text("Connect FlickList") }
                    }
                }
                "simkl" -> {
                    if (row.connected) {
                        TextButton(onClick = { disconnectId = row.id }) { Text("Disconnect") }
                    } else {
                        TextButton(
                            enabled = busy == null,
                            onClick = { vm.connectSimkl() },
                        ) { Text(if (busy == "simkl") "Connecting…" else "Connect Simkl") }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusMessage(message: String, isError: Boolean) {
    Text(
        message,
        color = if (isError) EsperColors.Error else EsperColors.Cyan,
        style = MaterialTheme.typography.bodyMedium,
    )
}