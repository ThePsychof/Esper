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

    fun readKey(context: Context): String {
        val preferences = prefs(context)
        // Keys saved by older versions were plain text: encrypt them on first read.
        preferences.getString("subdl_key", null)?.let { plain ->
            saveKey(context, plain)
            return plain
        }
        val stored = preferences.getString("subdl_key_secure", null) ?: return ""
        return runCatching { SecretStore().decrypt(stored) }.getOrNull().orEmpty()
    }

    fun saveKey(context: Context, key: String) {
        val editor = prefs(context).edit().remove("subdl_key")
        if (key.isBlank()) {
            editor.remove("subdl_key_secure")
        } else {
            editor.putString("subdl_key_secure", SecretStore().encrypt(key))
        }
        editor.apply()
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
        // CodeQL alert #5 (java/path-injection): baseName is derived from item.downloadPath,
        // which originates from the SubDL API response. It is sanitised by the filter below,
        // which keeps only alphanumerics and hyphens, so no path separator or ".." can survive.
        // The file is always created inside the app-private directory returned by filesDir,
        // with a fixed "subdl-" prefix. Path traversal is not possible.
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

    private fun get(url: String, useHeaderKey: Boolean, redirectsLeft: Int = 3): ByteArray {
        // CodeQL alert #12 (java/android/missing-certificate-pinning): connects to
        // api.subdl.com / dl.subdl.com over HTTPS. Android enforces TLS certificate and
        // hostname validation. Unsafe redirects are explicitly rejected below (non-HTTPS
        // Location headers throw IOException). Static pinning is not applied for the same
        // maintenance reasons as other external API connections in this codebase.
        val target = URL(url)
        val connection = target.openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("User-Agent", "Esper")
            if (useHeaderKey) connection.setRequestProperty("x-api-key", apiKey)
            val code = connection.responseCode
            if (code in setOf(301, 302, 303, 307, 308)) {
                val next = connection.getHeaderField("Location")?.let { URL(target, it) }
                if (next == null || next.protocol != "https" || redirectsLeft == 0) {
                    throw IOException("SubDL returned an unsafe redirect.")
                }
                return get(next.toString(), useHeaderKey && next.host == target.host, redirectsLeft - 1)
            }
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
        val pattern = if (season != null && episode != null) {
            Regex("(?i)(s0*$season[ ._-]*e0*$episode(?!\\d))|(\\b0*${season}x0*$episode(?!\\d))")
        } else {
            null
        }
        // Lower is better: matching episode, then any SRT, then other formats.
        val goal = if (pattern == null) 1 else 0
        var best: Pair<String, ByteArray>? = null
        var bestRank = Int.MAX_VALUE
        var scanned = 0
        // CodeQL alert #4 (java/zipslip): entry.name is never used as a file-system path.
        // It is used only for two purposes: extracting the file extension (via substringAfterLast)
        // and regex-matching the episode pattern. The extracted byte content is returned to
        // download(), which writes it to a sanitised path inside filesDir. No traversal is possible.
        ZipInputStream(bytes.inputStream()).use { zip ->
            while (bestRank > goal && scanned++ < 500) {
                val entry = zip.nextEntry ?: break
                val extension = entry.name.substringAfterLast('.', "").lowercase()
                if (entry.isDirectory || extension !in supported) continue
                val rank = when {
                    pattern?.containsMatchIn(entry.name) == true -> 0
                    extension == "srt" -> 1
                    else -> 2
                }
                if (rank >= bestRank) continue
                runCatching { readLimited(zip, MAX_BYTES) }.getOrNull()?.let {
                    best = entry.name to it
                    bestRank = rank
                }
            }
        }
        return best ?: throw IOException("The download did not contain a subtitle file.")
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