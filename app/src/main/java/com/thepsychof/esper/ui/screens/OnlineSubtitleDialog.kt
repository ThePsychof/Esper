package com.thepsychof.esper.ui.screens

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.thepsychof.esper.data.OnlineSubtitle
import com.thepsychof.esper.data.SubDlClient
import com.thepsychof.esper.data.SubDlSettings
import com.thepsychof.esper.ui.theme.EsperColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun OnlineSubtitleDialog(
    initialQuery: String,
    season: Int?,
    episode: Int?,
    activity: Activity?,
    mediaFileId: Long? = null,
    onSubtitleReady: (uri: String, mimeType: String, label: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var apiKey by remember { mutableStateOf(SubDlSettings.readKey(context)) }
    var keyInput by remember { mutableStateOf("") }
    var editingKey by remember { mutableStateOf(apiKey.isBlank()) }
    var query by remember { mutableStateOf(initialQuery) }
    var language by remember { mutableStateOf(SubDlSettings.readLanguage(context)) }
    var results by remember { mutableStateOf<List<OnlineSubtitle>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val languageLabel = SubDlSettings.languages.firstOrNull { it.first == language }?.second ?: language

    fun search() {
        if (query.isBlank() || busy) return
        busy = true
        message = null
        results = emptyList()
        scope.launch {
            try {
                results = SubDlClient(apiKey).search(query.trim(), season, episode, language)
                if (results.isEmpty()) {
                    message = "No subtitles found. Try another title or language."
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                message = error.message ?: "The search failed."
            } finally {
                busy = false
            }
        }
    }

    fun download(item: OnlineSubtitle) {
        if (busy) return
        busy = true
        message = null
        scope.launch {
            try {
                val saved = SubDlClient(apiKey).download(context, item, season, episode, mediaFileId)
                onSubtitleReady(saved.uri, saved.mimeType, "$languageLabel · ${item.release.take(60)}")
                onDismiss()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                message = error.message ?: "The download failed."
            } finally {
                busy = false
            }
        }
    }

    PlayerDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = {
            ApplyPlayerDialogSystemBars(true, activity)
            Text("Find subtitles online")
        },
        containerColor = EsperColors.Surface,
        titleContentColor = EsperColors.Text,
        textContentColor = EsperColors.Text,
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (editingKey) {
                    Text(
                        "Esper uses SubDL for subtitles. Create a free account on subdl.com, open the API " +
                            "page of your account, copy your API key and paste it here. The key stays on " +
                            "this phone, and the free limits apply to you alone.",
                        color = EsperColors.Muted,
                        style = MaterialTheme.typography.bodySmall,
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
                    )
                    TextButton(
                        enabled = keyInput.isNotBlank(),
                        onClick = {
                            val key = keyInput.trim()
                            SubDlSettings.saveKey(context, key)
                            apiKey = key
                            keyInput = ""
                            editingKey = false
                        },
                    ) { Text("Save key") }
                } else {
                    SettingsChoiceRow(
                        title = "Language",
                        options = SubDlSettings.languages,
                        selected = language,
                        onSelect = {
                            language = it
                            SubDlSettings.saveLanguage(context, it)
                            results = emptyList()
                            message = null
                        },
                    )
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        label = { Text("Title") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(onClick = { search() }, enabled = !busy) {
                        Text(if (busy) "Please wait…" else "Search")
                    }
                    if (busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = EsperColors.Cyan,
                            strokeWidth = 2.dp,
                        )
                    }
                    message?.let {
                        Text(it, color = EsperColors.Error, style = MaterialTheme.typography.bodySmall)
                    }
                    results.forEach { item ->
                        TrackChoice(
                            label = item.release,
                            selected = false,
                            onClick = { download(item) },
                            details = item.language,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text("Close") }
        },
        dismissButton = {
            if (!editingKey) {
                TextButton(enabled = !busy, onClick = { editingKey = true }) { Text("Change key") }
            }
        },
    )
}