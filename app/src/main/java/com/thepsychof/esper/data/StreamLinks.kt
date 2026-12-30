package com.thepsychof.esper.data

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/** Saved links live in one hidden folder, so no database migration is needed. */
internal const val STREAM_LINKS_FOLDER_URI = "esper://links"

fun isStreamLink(uri: String): Boolean =
    uri.startsWith("http://", ignoreCase = true) || uri.startsWith("https://", ignoreCase = true)

object StreamLinks {
    private val videoExtensions = setOf(
        "mp4", "mkv", "avi", "mov", "wmv", "flv", "webm", "m4v",
        "ts", "m2ts", "mpg", "mpeg", "ogv", "3gp", "m3u8", "mpd",
    )
    private val separators = Regex("""\s+|[,;|]+(?=https?://)""", RegexOption.IGNORE_CASE)

    /** Every http(s) link in pasted text, in order, without duplicates. */
    fun extract(text: String): List<String> = text.split(separators)
        .map { it.trim('<', '>', '"', '\'', ',', ';', '|') }
        .filter { isStreamLink(it) && !Uri.parse(it).host.isNullOrBlank() }
        .distinct()

    fun name(link: String): String {
        val uri = Uri.parse(link)
        val candidates = listOfNotNull(
            query(uri, "filename"),
            query(uri, "file"),
            query(uri, "name"),
            uri.lastPathSegment,
        )
        val raw = candidates.firstOrNull { it.extension() in videoExtensions }
            ?: uri.lastPathSegment?.takeIf(String::isNotBlank)
            ?: uri.host.orEmpty()
        return withExtension(raw.substringAfterLast('/'))
    }

    /** When the link says it stops working, in epoch milliseconds. Null when it doesn't say. */
    fun expiresAt(link: String): Long? = runCatching {
        val uri = Uri.parse(link)
        val parameters = uri.queryParameterNames.associate { it.lowercase() to uri.getQueryParameter(it).orEmpty() }

        listOf("x-amz", "x-goog").forEach { prefix ->
            val start = parameters["$prefix-date"]?.let { date(it, "yyyyMMdd'T'HHmmss'Z'") }
            val life = parameters["$prefix-expires"]?.toLongOrNull()
            if (start != null && life != null) return@runCatching start + life * 1000
        }
        listOf("expires", "expire", "exp", "expiry").forEach { key ->
            parameters[key]?.let(::epoch)?.let { return@runCatching it }
        }
        // Azure signed links.
        parameters["se"]?.let { value ->
            val time = date(value, "yyyy-MM-dd'T'HH:mm:ss'Z'")
                ?: date(value, "yyyy-MM-dd'T'HH:mm'Z'")
                ?: date(value, "yyyy-MM-dd")
            if (time != null) return@runCatching time
        }
        // Akamai tokens keep exp= inside another parameter.
        parameters.values.forEach { value ->
            Regex("""(?:^|~)exp=(\d+)""").find(value)?.groupValues?.get(1)?.let(::epoch)
                ?.let { return@runCatching it }
        }
        parameters.values.firstNotNullOfOrNull(::jwtExpiry)
    }.getOrNull()

    fun isExpired(link: String): Boolean =
        isStreamLink(link) && expiresAt(link)?.let { it <= System.currentTimeMillis() } == true

    /** A short label such as "3d left", or null when the link carries no time. */
    fun expiryLabel(link: String): String? {
        val left = (expiresAt(link) ?: return null) - System.currentTimeMillis()
        val minutes = left / 60_000
        return when {
            left <= 0 -> "expired"
            minutes < 60 -> "${minutes.coerceAtLeast(1)}m left"
            minutes < 48 * 60 -> "${minutes / 60}h left"
            else -> "${minutes / (24 * 60)}d left"
        }
    }

    /** Adds the links to the library and returns how many are new. */
    suspend fun add(context: Context, links: List<String>): Int = withContext(Dispatchers.IO) {
        val database = EsperDatabase.getInstance(context.applicationContext)
        val named = links.distinct().map { link ->
            var name = name(link)
            // A link made of random characters: ask the server what the file is called.
            if (FilenameParser.parse(name).kind == MediaKind.UNKNOWN) {
                serverName(link)?.let { name = it }
            }
            link to name
        }
        val addedIds = database.withTransaction {
            val folders = database.selectedFolderDao()
            val folderId = folders.findByTreeUri(STREAM_LINKS_FOLDER_URI)?.id
                ?: folders.insert(
                    SelectedFolder(
                        treeUri = STREAM_LINKS_FOLDER_URI,
                        displayName = "Links",
                        addedAt = System.currentTimeMillis(),
                    ),
                )
            val files = database.mediaFileDao()
            val saved = files.getForFolder(folderId).associateBy { it.contentUri }
            val scanId = UUID.randomUUID().toString()
            named.mapNotNull { (link, name) ->
                val old = saved[link]
                when {
                    old == null -> files.insert(
                        MediaFile(
                            folderId = folderId,
                            contentUri = link,
                            displayName = name,
                            mimeType = null,
                            sizeBytes = 0,
                            lastModified = System.currentTimeMillis(),
                            lastSeenScanId = scanId,
                        ),
                    )
                    // Removed earlier and pasted again: bring the same title back.
                    !old.isAvailable -> {
                        files.upsertAll(listOf(old.copy(isAvailable = true, lastSeenScanId = scanId)))
                        old.id
                    }
                    else -> null
                }
            }
        }
        val browser = BrowseRepository(database)
        addedIds.forEach { browser.identifyFileFromFilename(it) }
        addedIds.size
    }

    private val dead = MutableStateFlow(emptySet<String>())
    private var deadLoaded = false

    private fun preferences(context: Context) =
        context.applicationContext.getSharedPreferences("stream_links", Context.MODE_PRIVATE)

    /** Links the server has refused. Kept across restarts. */
    @Synchronized
    fun deadLinks(context: Context): StateFlow<Set<String>> {
        if (!deadLoaded) {
            dead.value = preferences(context).getStringSet("dead", emptySet()).orEmpty().toSet()
            deadLoaded = true
        }
        return dead.asStateFlow()
    }

    @Synchronized
    fun setDead(context: Context, link: String, isDead: Boolean) {
        val current = deadLinks(context).value
        if ((link in current) == isDead) return
        val updated = if (isDead) current + link else current - link
        dead.value = updated
        preferences(context).edit().putStringSet("dead", updated).apply()
    }

    /** The new link's name, when it looks like a different episode or movie. */
    fun mismatch(currentName: String, newLink: String): String? {
        val newName = name(newLink)
        val old = FilenameParser.parse(currentName)
        val new = FilenameParser.parse(newName)
        if (old.kind == MediaKind.UNKNOWN || new.kind == MediaKind.UNKNOWN) return null
        val same = old.kind == new.kind && if (old.kind == MediaKind.TV_EPISODE) {
            old.season == new.season && old.episode == new.episode
        } else {
            old.title.equals(new.title, ignoreCase = true) && old.year == new.year
        }
        return newName.takeUnless { same }
    }

    /**
     * Swaps the link and keeps the title, its progress and its history.
     * Returns false when another title already uses this link.
     */
    suspend fun update(context: Context, fileId: Long, link: String): Boolean = withContext(Dispatchers.IO) {
        val files = EsperDatabase.getInstance(context.applicationContext).mediaFileDao()
        val file = files.findById(fileId) ?: return@withContext false
        if (file.contentUri != link) {
            val saved = runCatching { files.upsertAll(listOf(file.copy(contentUri = link))) }
            if (saved.isFailure || files.findById(fileId)?.contentUri != link) return@withContext false
            // The chosen subtitle file is remembered by link, so move it across.
            val memory = context.applicationContext
                .getSharedPreferences("player_memory", Context.MODE_PRIVATE)
            memory.getString("subtitle:${file.contentUri}", null)?.let { subtitle ->
                memory.edit()
                    .putString("subtitle:$link", subtitle)
                    .remove("subtitle:${file.contentUri}")
                    .apply()
            }
            setDead(context, file.contentUri, false)
        }
        setDead(context, link, false)
        true
    }

    internal fun serverName(link: String): String? = runCatching {
        val connection = URL(link).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 4_000
            connection.readTimeout = 4_000
            // HEAD returns headers only, so none of the video is ever downloaded.
            connection.requestMethod = "HEAD"
            connection.responseCode
            val header = connection.getHeaderField("Content-Disposition") ?: return@runCatching null
            val encoded = Regex("""(?i)filename\*\s*=\s*[\w-]+''([^;]+)""").find(header)?.groupValues?.get(1)
            val plain = Regex("""(?i)filename\s*=\s*"?([^";]+)""").find(header)?.groupValues?.get(1)
            (encoded?.let(Uri::decode) ?: plain)
                ?.substringAfterLast('/')
                ?.trim()
                ?.takeIf(String::isNotEmpty)
                ?.let(::withExtension)
        } finally {
            connection.disconnect()
        }
    }.getOrNull()

    private fun String.extension(): String = substringAfterLast('.', "").lowercase()

    /** The filename parser drops whatever follows the last dot, so there must be an extension. */
    private fun withExtension(name: String): String =
        if (name.extension() in videoExtensions) name else "$name.mp4"

    private fun query(uri: Uri, key: String): String? =
        runCatching { uri.getQueryParameter(key) }.getOrNull()?.takeIf(String::isNotBlank)

    /** Accepts seconds or milliseconds, and ignores numbers that can't be a date. */
    private fun epoch(value: String): Long? {
        val number = value.toLongOrNull() ?: return null
        return when (number) {
            in 1_500_000_000L..4_100_000_000L -> number * 1000
            in 1_500_000_000_000L..4_100_000_000_000L -> number
            else -> null
        }
    }

    private fun date(value: String, pattern: String): Long? = runCatching {
        SimpleDateFormat(pattern, Locale.US)
            .apply { timeZone = TimeZone.getTimeZone("UTC") }
            .parse(value)?.time
    }.getOrNull()

    private fun jwtExpiry(value: String): Long? {
        val parts = value.split('.')
        if (parts.size != 3 || !parts[0].startsWith("eyJ")) return null
        return runCatching {
            val payload = String(Base64.decode(parts[1], Base64.URL_SAFE or Base64.NO_PADDING))
            Regex(""""exp"\s*:\s*(\d+)""").find(payload)?.groupValues?.get(1)?.let(::epoch)
        }.getOrNull()
    }
}