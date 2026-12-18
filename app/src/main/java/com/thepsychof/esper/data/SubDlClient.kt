package com.thepsychof.esper.data

import android.content.Context
import android.net.Uri
import androidx.media3.common.MimeTypes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.zip.ZipInputStream

data class OnlineSubtitle(val release: String, val language: String, val downloadPath: String)

data class DownloadedSubtitle(val uri: String, val mimeType: String)

object SubDlSettings {
    val languages = listOf(
        "EN" to "English",
        "FA" to "Persian",
        "AR" to "Arabic",
        "TR" to "Turkish",
        "ES" to "Spanish",
        "FR" to "French",
        "DE" to "German",
        "IT" to "Italian",
        "RU" to "Russian",
        "BR_PT" to "Portuguese (BR)",
        "ID" to "Indonesian",
        "NL" to "Dutch",
        "PL" to "Polish",
        "KO" to "Korean",
        "JA" to "Japanese",
        "HI" to "Hindi",
    )

    private fun prefs(context: Context) =
        context.getSharedPreferences("subtitle_provider", Context.MODE_PRIVATE)

    fun readKey(context: Context): String = prefs(context).getString("subdl_key", "").orEmpty()

    fun saveKey(context: Context, key: String) {
        prefs(context).edit().putString("subdl_key", key).apply()
    }

    fun readLanguage(context: Context): String = prefs(context).getString("language", "EN") ?: "EN"

    fun saveLanguage(context: Context, language: String) {
        prefs(context).edit().putString("language", language).apply()
    }
}

class SubDlClient(private val apiKey: String) {

    suspend fun search(
        query: String,
        season: Int?,
        episode: Int?,
        language: String,
    ): List<OnlineSubtitle> = withContext(Dispatchers.IO) {
        val params = StringBuilder()
            .append("api_key=").append(enc(apiKey))
            .append("&film_name=").append(enc(query))
            .append("&languages=").append(enc(language))
            .append("&subs_per_page=30")
        if (season != null && episode != null) {
            params.append("&type=tv&season_number=").append(season)
                .append("&episode_number=").append(episode)
        } else {
            params.append("&type=movie")
        }
        val root = JSONObject(String(get("$API/subtitles?$params", useHeaderKey = false), Charsets.UTF_8))
        if (!root.optBoolean("status", true)) {
            val error = root.optString("error").trim()
            throw IOException(error.ifBlank { "SubDL could not run this search." })
        }
        val array = root.optJSONArray("subtitles") ?: return@withContext emptyList()
        buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val path = item.firstString("url") ?: continue
                add(
                    OnlineSubtitle(
                        release = item.firstString("release_name", "name") ?: "Subtitle",
                        language = item.firstString("lang", "language") ?: language,
                        downloadPath = path,
                    ),
                )
            }
        }
    }

    suspend fun download(
        context: Context,
        item: OnlineSubtitle,
        season: Int?,
        episode: Int?,
        mediaFileId: Long? = null,
    ): DownloadedSubtitle = withContext(Dispatchers.IO) {
        if (!item.downloadPath.startsWith("/subtitle/")) {
            throw IOException("SubDL returned an unexpected download link.")
        }
        val bytes = get(DOWNLOAD_BASE + item.downloadPath, useHeaderKey = true)
        val (name, content) = pickSubtitle(bytes, season, episode)
        val extension = name.substringAfterLast('.', "srt").lowercase()
        val directory = File(context.filesDir, "online_subtitles").apply { mkdirs() }
        val baseName = item.downloadPath.substringAfterLast('/').substringBeforeLast('.')
            .filter { it.isLetterOrDigit() || it == '-' }
            .ifBlank { System.currentTimeMillis().toString() }
        val file = File(
            directory,
            "subdl-${if (mediaFileId != null) "$mediaFileId-" else ""}$baseName.$extension",
        )
        file.writeBytes(content)
        DownloadedSubtitle(
            uri = Uri.fromFile(file).toString(),
            mimeType = when (extension) {
                "vtt" -> MimeTypes.TEXT_VTT
                "ass", "ssa" -> MimeTypes.TEXT_SSA
                else -> MimeTypes.APPLICATION_SUBRIP
            },
        )
    }

    private fun get(url: String, useHeaderKey: Boolean): ByteArray {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("User-Agent", "Esper")
            if (useHeaderKey) connection.setRequestProperty("x-api-key", apiKey)
            val code = connection.responseCode
            if (code == 401 || code == 403) {
                throw IOException("SubDL rejected the API key. Check it and try again.")
            }
            if (code == 429) {
                throw IOException("SubDL limit reached. Try again later.")
            }
            if (code !in 200..299) throw IOException("SubDL returned error $code.")
            return connection.inputStream.use { readLimited(it, MAX_BYTES) }
        } finally {
            connection.disconnect()
        }
    }

    private fun pickSubtitle(bytes: ByteArray, season: Int?, episode: Int?): Pair<String, ByteArray> {
        val isZip = bytes.size > 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()
        if (!isZip) return "subtitle.srt" to bytes
        val supported = setOf("srt", "vtt", "ass", "ssa")
        val entries = mutableListOf<Pair<String, ByteArray>>()
        ZipInputStream(bytes.inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val extension = entry.name.substringAfterLast('.', "").lowercase()
                if (entry.isDirectory || extension !in supported) continue
                runCatching { readLimited(zip, MAX_BYTES) }.getOrNull()?.let { entries += entry.name to it }
            }
        }
        if (entries.isEmpty()) throw IOException("The download did not contain a subtitle file.")
        val pattern = if (season != null && episode != null) {
            Regex("(?i)(s0*$season[ ._-]*e0*$episode(?!\\d))|(\\b0*${season}x0*$episode(?!\\d))")
        } else {
            null
        }
        return pattern?.let { regex -> entries.firstOrNull { regex.containsMatchIn(it.first) } }
            ?: entries.firstOrNull { it.first.lowercase().endsWith(".srt") }
            ?: entries.first()
    }

    private fun readLimited(input: InputStream, limit: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (output.size() + read > limit) throw IOException("The download is too large.")
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private fun JSONObject.firstString(vararg keys: String): String? =
        keys.firstNotNullOfOrNull { key ->
            opt(key)?.takeIf { it != JSONObject.NULL }?.toString()?.trim()?.takeIf(String::isNotEmpty)
        }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    private companion object {
        const val API = "https://api.subdl.com/api/v1"
        const val DOWNLOAD_BASE = "https://dl.subdl.com"
        const val MAX_BYTES = 10 * 1024 * 1024
    }
}