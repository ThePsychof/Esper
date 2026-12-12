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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.thepsychof.esper.R
import com.thepsychof.esper.ui.SettingsViewModel
import com.thepsychof.esper.ui.components.EsperGlyph
import com.thepsychof.esper.ui.components.EsperIcon
import com.thepsychof.esper.ui.theme.EsperColors

private const val DONATION_BTC_ADDRESS = "bc1q8fxtf2a892rsn0jr94zlev7wttfs9mqcp6kan9"

@Composable
fun SettingsScreen(
    onOpenLibrary: () -> Unit = {},
    onOpenSync: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = viewModel(),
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

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 20.dp))
        Text("Your experience. Your data. Your call.", color = EsperColors.Muted)
        error?.let { StatusMessage(it, isError = true) }
        message?.let { StatusMessage(it, isError = false) }

        SettingsGroup("Appearance", "Neon Cinema · Dark", initiallyExpanded = true) {
            Text(
                "Esper uses a near-black canvas, electric cyan highlights, and restrained violet accents. " +
                    "Appearance is intentionally fixed in this build; no inactive theme controls are shown.",
                color = EsperColors.Muted,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        SettingsGroup("Library & scanning", "Selected folders · local-only") {
            Text(
                "Esper scans only folders you selected with Android's document picker. Original files are never moved. " +
                    "Scanning and folder management are available in your Library.",
                color = EsperColors.Muted,
                style = MaterialTheme.typography.bodyMedium,
            )
            OutlinedButton(onClick = onOpenLibrary) { Text("Open Library") }
        }
        SettingsGroup("Playback", "Media3 · resume position") {
            Text(
                "Playback position is saved locally. Seeking, playback speed, and resume controls are available in the player.",
                color = EsperColors.Muted,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        SettingsGroup("Subtitles & audio", "Track controls in player") {
            Text(
                "Audio and subtitle tracks can be chosen in the player. Esper remembers your language choice " +
                    "and any subtitle file you add. Subtitle files are not found automatically yet.",
                color = EsperColors.Muted,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        SettingsGroup("Metadata · TMDB", "Shared Esper application") {
            Text(
                "Movies and TV shows use Esper's shared TMDB application for metadata, posters, and backdrops. " +
                    "No personal API key or TMDB user account is required. TMDB does not provide playback.",
                color = EsperColors.Muted,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        SettingsGroup("Trakt synchronization", "Connect from Sync · OAuth with PKCE") {
            Text(
                "Esper uses its shared public Trakt application. Connect your own Trakt account from Sync; " +
                    "authentication uses PKCE and credentials are encrypted on this device.",
                color = EsperColors.Muted,
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                "Only the movie and episode viewings you select are submitted, and synchronization never runs automatically. " +
                    "If Android cannot open the authorization callback directly, tap Return to Esper in your browser.",
                color = EsperColors.Muted,
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedButton(onClick = onOpenSync) { Text("Open Sync") }
        }
        SettingsGroup("Letterboxd diary", "Local export · no direct sync") {
            Text(
                "A public official write endpoint could not be verified. Esper does not scrape or upload to Letterboxd. " +
                    "Export a local diary CSV to review and adapt yourself; it is not guaranteed to match a native import format.",
                color = EsperColors.Muted,
                style = MaterialTheme.typography.bodyMedium,
            )
            OutlinedButton(
                onClick = { exportPicker.launch("esper-letterboxd-diary.csv") },
                modifier = Modifier.semantics { contentDescription = "Export completed movie diary as CSV" },
            ) { Text("Export movie diary CSV") }
        }
        SettingsGroup("About Esper", "Local-first · private by design") {
            Image(
                painter = painterResource(R.drawable.esper_brand_logo),
                contentDescription = "Esper logo",
                modifier = Modifier.size(56.dp),
                contentScale = ContentScale.Fit,
            )
            Text("Esper keeps your library and playback history on this device.", color = EsperColors.Muted)
            Text(
                "Version $versionName",
                style = MaterialTheme.typography.labelMedium,
                color = EsperColors.Text,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("₿", style = MaterialTheme.typography.titleLarge, color = Color(0xFFF7931A))
                Text(
                    "Support Esper · Bitcoin only",
                    style = MaterialTheme.typography.titleSmall,
                    color = EsperColors.Text,
                )
            }
            SelectionContainer {
                Text(
                    DONATION_BTC_ADDRESS,
                    style = MaterialTheme.typography.bodySmall,
                    color = EsperColors.Muted,
                )
            }
            OutlinedButton(
                onClick = {
                    try {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("bitcoin:$DONATION_BTC_ADDRESS")),
                        )
                    } catch (_: ActivityNotFoundException) {
                        copyDonationAddress(context)
                    }
                },
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_donate),
                    contentDescription = null,
                    modifier = Modifier.padding(end = 8.dp).size(18.dp),
                    tint = EsperColors.Cyan,
                )
                Text("Donate with Bitcoin")
            }
            OutlinedButton(onClick = { copyDonationAddress(context) }) { Text("Copy address") }
            Image(
                painter = painterResource(R.drawable.tmdb_logo),
                contentDescription = "TMDB logo",
                modifier = Modifier.size(width = 75.dp, height = 32.dp),
                contentScale = ContentScale.Fit,
            )
            Text(
                "This product uses the TMDB API but is not endorsed or certified by TMDB.",
                style = MaterialTheme.typography.bodySmall,
                color = EsperColors.Muted,
            )
        }
        Text(
            "Optional services are used only for the actions you initiate.",
            modifier = Modifier.padding(top = 4.dp, bottom = 24.dp),
            style = MaterialTheme.typography.labelSmall,
            color = EsperColors.Muted,
        )
    }
}

@Composable
private fun SettingsGroup(
    title: String,
    summary: String,
    initiallyExpanded: Boolean = false,
    content: @Composable () -> Unit,
) {
    var expanded by remember(title) { mutableStateOf(initiallyExpanded) }
    Card(
        modifier = Modifier.fillMaxWidth().animateContentSize(),
        colors = CardDefaults.cardColors(containerColor = EsperColors.Surface),
        shape = RoundedCornerShape(18.dp),
    ) {
        Column {
            Column(
                Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(16.dp),
            ) {
                androidx.compose.foundation.layout.Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleMedium, color = EsperColors.Text)
                        Text(summary, style = MaterialTheme.typography.labelMedium, color = EsperColors.Muted)
                    }
                    EsperIcon(
                        glyph = if (expanded) EsperGlyph.COLLAPSE else EsperGlyph.EXPAND,
                        contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                        modifier = Modifier.size(22.dp),
                        tint = EsperColors.Cyan,
                    )
                }
            }
            if (expanded) {
                Column(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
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

private fun copyDonationAddress(context: Context) {
    context.getSystemService(ClipboardManager::class.java)
        .setPrimaryClip(ClipData.newPlainText("Bitcoin address", DONATION_BTC_ADDRESS))
    // Android 13+ shows its own clipboard confirmation.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(context, "Bitcoin address copied", Toast.LENGTH_SHORT).show()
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
