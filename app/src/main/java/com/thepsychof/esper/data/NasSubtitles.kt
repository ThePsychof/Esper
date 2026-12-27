package com.thepsychof.esper.data

import android.content.Context
import android.net.Uri
import androidx.media3.common.MimeTypes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class NasSubtitle(val file: File, val mimeType: String, val label: String)

private val subtitleTypes = mapOf(
    "srt" to MimeTypes.APPLICATION_SUBRIP,
    "vtt" to MimeTypes.TEXT_VTT,
    "ass" to MimeTypes.TEXT_SSA,
    "ssa" to MimeTypes.TEXT_SSA,
    "ttml" to MimeTypes.APPLICATION_TTML,
)
private val subtitleFolders = setOf("subs", "subtitles", "sub")
private val videoTypes = setOf(
    "mp4", "mkv", "avi", "mov", "wmv", "flv", "webm", "m4v", "ts", "m2ts", "mpg", "mpeg", "ogv", "3gp",
)
private const val MAX_BYTES = 10L * 1024 * 1024

private fun extension(name: String) = name.substringAfterLast('.', "").lowercase()

/** Copies the subtitle files that belong to a NAS video into the app's cache. */
suspend fun fetchNasSubtitles(context: Context, videoLink: String): List<NasSubtitle> =
    withContext(Dispatchers.IO) {
        val video = Uri.parse(videoLink)
        val protocol = NasProtocol.of(video.scheme)
        val videoName = video.lastPathSegment
        if (!isNasUri(videoLink) || protocol == NasProtocol.DLNA || videoName == null) {
            return@withContext emptyList()
        }
        val base = videoName.substringBeforeLast('.')
        val found = mutableListOf<NasSubtitle>()
        val expired = System.currentTimeMillis() - 24 * 60 * 60 * 1_000L
        context.cacheDir.listFiles()
            ?.filter { it.name.startsWith("subtitle-") && it.lastModified() < expired }
            ?.forEach { it.delete() }
        runCatching {
            openRemoteFs(context, video).use { fs ->
                val folder = video.pathSegments.dropLast(1)
                val items = fs.list(folder)
                // With one video in the folder, every subtitle there belongs to it.
                val onlyVideo = items.count {
                    !it.isDirectory && extension(it.name) in videoTypes &&
                        !it.name.contains("sample", ignoreCase = true)
                } <= 1

                val candidates = items.map { folder to it }.toMutableList()
                items.filter { it.isDirectory && it.name.lowercase() in subtitleFolders }.forEach { subs ->
                    val path = folder + subs.key
                    runCatching {
                        fs.list(path).forEach { item ->
                            candidates += path to item
                            // TV releases often use Subs/<episode name>/2_English.srt
                            if (item.isDirectory && item.name.equals(base, ignoreCase = true)) {
                                val inner = path + item.key
                                fs.list(inner).forEach { candidates += inner to it }
                            }
                        }
                    }
                }

                candidates.filter { (path, item) ->
                    if (item.isDirectory || extension(item.name) !in subtitleTypes) return@filter false
                    val name = item.name.substringBeforeLast('.')
                    // "Movie 1" must not take the subtitles of "Movie 12".
                    val matches = name.startsWith(base, ignoreCase = true) &&
                        name.drop(base.length).firstOrNull()?.isLetterOrDigit() != true
                    onlyVideo || matches || path.last().equals(base, ignoreCase = true)
                }.take(12).forEach { (path, item) ->
                    runCatching {
                        val link = Uri.Builder().scheme(video.scheme)
                            .encodedAuthority(video.encodedAuthority)
                            .apply { (path + item.key).forEach { appendPath(it) } }
                            .build()
                        fs.open(link).use { reader ->
                            if (reader.size !in 1..MAX_BYTES) return@use
                            val data = ByteArray(reader.size.toInt())
                            var filled = 0
                            while (filled < data.size) {
                                val count = reader.read(filled.toLong(), data, filled, data.size - filled)
                                if (count <= 0) break
                                filled += count
                            }
                            if (filled < data.size) return@use
                            val file = File(
                                context.cacheDir,
                                "subtitle-${UUID.randomUUID()}.${extension(item.name)}",
                            )
                            file.writeBytes(data)
                            val name = item.name.substringBeforeLast('.')
                            val suffix = if (name.startsWith(base, ignoreCase = true)) {
                                name.drop(base.length).trim('.', ' ', '_', '-')
                            } else {
                                name
                            }
                            val label = "NAS · ${suffix.ifEmpty { extension(item.name).uppercase() }}"
                            // Labels identify tracks, so they must differ.
                            val copies = found.count { it.label == label || it.label.startsWith("$label (") }
                            found += NasSubtitle(
                                file,
                                subtitleTypes.getValue(extension(item.name)),
                                if (copies == 0) label else "$label (${copies + 1})",
                            )
                        }
                    }
                }
            }
        }
        found
    }