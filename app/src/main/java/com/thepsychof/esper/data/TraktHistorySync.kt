package com.thepsychof.esper.data

import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.util.Locale

data class TraktSyncSummary(
    val added: Int,
    val updated: Int,
    val existing: Int,
    val skipped: Int,
    val failed: Int,
    val firstError: String? = null,
    val failedEventIds: Set<String> = emptySet(),
)

enum class TraktHistoryWriteResult {
    ADDED,
    UPDATED,
    EXISTING,
}

data class TraktMovieIds(
    val tmdbId: Int? = null,
    val imdbId: String? = null,
    val traktId: Int? = null,
) {
    val isNotEmpty: Boolean
        get() = tmdbId != null || imdbId != null || traktId != null

    fun matchKeys(): Set<String> = buildSet {
        tmdbId?.let { add("tmdb:$it") }
        imdbId?.let { add("imdb:${it.lowercase(Locale.ROOT)}") }
        traktId?.let { add("trakt:$it") }
    }

    fun toJson(): JSONObject = JSONObject().apply {
        tmdbId?.let { put("tmdb", it) }
        imdbId?.let { put("imdb", it) }
        traktId?.let { put("trakt", it) }
    }

    companion object {
        fun fromJson(ids: JSONObject): TraktMovieIds = TraktMovieIds(
            tmdbId = ids.optString("tmdb").toIntOrNull()?.takeIf { it > 0 },
            imdbId = ids.optString("imdb").trim()
                .takeIf { it.matches(Regex("(?i)tt\\d+")) }?.lowercase(Locale.ROOT),
            traktId = ids.optString("trakt").toIntOrNull()?.takeIf { it > 0 },
        )
    }
}

fun Movie.traktIdentifiers(): TraktMovieIds = TraktMovieIds(
    tmdbId = tmdbId?.takeIf { it > 0 },
    imdbId = imdbId?.trim()?.takeIf { it.matches(Regex("(?i)tt\\d+")) }?.lowercase(Locale.ROOT),
    traktId = traktId?.takeIf { it > 0 },
)

fun TvShow.traktIdentifiers(): TraktMovieIds = TraktMovieIds(
    tmdbId = tmdbId?.takeIf { it > 0 },
)

data class TraktEpisodeCoordinates(
    val seasonNumber: Int,
    val episodeNumber: Int,
)

internal fun WatchEvent.episodeNumberOr(defaultEpisodeNumber: Int): Int =
    episodeNumber ?: defaultEpisodeNumber

data class TraktHistoryItem(
    val localId: Long,
    val title: String,
    val ids: TraktMovieIds,
    val watchedAt: String,
    val eventId: String = localId.toString(),
    val episode: TraktEpisodeCoordinates? = null,
) {
    fun remoteMatchKeys(): Set<String> {
        val timestamp = WatchTimestamp.normalizeTraktUtc(watchedAt)
        val kind = if (episode == null) "movie" else "episode"
        return ids.matchKeys().mapTo(mutableSetOf()) { id ->
            if (episode == null) {
                "$kind|$id|$timestamp"
            } else {
                "$kind|$id|${episode.seasonNumber}|${episode.episodeNumber}|$timestamp"
            }
        }
    }
}

object TraktPayload {
    fun forItem(item: TraktHistoryItem): String {
        require(item.ids.isNotEmpty) {
            if (item.episode == null) "A Trakt, IMDb, or TMDB movie ID is required."
            else "A Trakt, IMDb, or TMDB show ID is required."
        }
        val watchedAt = WatchTimestamp.normalizeTraktUtc(item.watchedAt)
        if (item.episode == null) {
            val movie = JSONObject()
                .put("ids", item.ids.toJson())
                .put("watched_at", watchedAt)
            return JSONObject().put("movies", JSONArray().put(movie)).toString()
        }

        require(item.episode.seasonNumber >= 0 && item.episode.episodeNumber > 0) {
            "A valid season and episode number are required."
        }
        val episode = JSONObject()
            .put("number", item.episode.episodeNumber)
            .put("watched_at", watchedAt)
        val season = JSONObject()
            .put("number", item.episode.seasonNumber)
            .put("episodes", JSONArray().put(episode))
        val show = JSONObject()
            .put("ids", item.ids.toJson())
            .put("seasons", JSONArray().put(season))
        return JSONObject().put("shows", JSONArray().put(show)).toString()
    }
}

data class TraktRemoteHistoryEvent(val matchKeys: Set<String>)

object SyncRecordRules {
    fun shouldSkip(record: SyncRecord?): Boolean = record?.state == "succeeded"
}

internal fun consumeRemoteMatch(
    remoteHistory: MutableList<TraktRemoteHistoryEvent>,
    item: TraktHistoryItem,
): Boolean {
    val matchingIndex = remoteHistory.indexOfFirst { remote ->
        remote.matchKeys.any(item.remoteMatchKeys()::contains)
    }
    if (matchingIndex < 0) return false
    remoteHistory.removeAt(matchingIndex)
    return true
}

class TraktApiUnauthorizedException :
    IllegalStateException("Trakt rejected the account token.")

class TraktHistorySync(
    private val database: EsperDatabase,
    private val request: suspend (clientId: String, accessToken: String, body: String) ->
        TraktHistoryWriteResult = ::sendRequest,
    private val existingHistory: (suspend (clientId: String, accessToken: String) -> List<TraktRemoteHistoryEvent>)? =
        null,
    private val onProgress: suspend (processed: Int, total: Int, title: String?) -> Unit = { _, _, _ -> },
) {
    suspend fun sync(
        clientId: String,
        accessToken: String,
        accountId: String,
        selectedEventIds: Set<String>,
    ): TraktSyncSummary = syncMutex.withLock {
        syncLocked(clientId, accessToken, accountId, selectedEventIds)
    }

    private suspend fun syncLocked(
        clientId: String,
        accessToken: String,
        accountId: String,
        selectedEventIds: Set<String>,
    ): TraktSyncSummary {
        require(clientId.isNotBlank()) { "Trakt is not configured in this build." }
        require(accessToken.isNotBlank()) { "Connect your Trakt account before syncing." }
        require(accountId.isNotBlank()) { "Could not verify the connected Trakt account." }
        require(selectedEventIds.isNotEmpty()) { "Select at least one eligible watch event to sync." }

        val selected = database.watchEventDao().getAll().filter { it.eventId in selectedEventIds }
        val items = eligibleItems(selected)
        val ineligibleCount = selectedEventIds.size - items.size
        val records = database.syncRecordDao()
        val operation = operationForAccount(accountId)
        val priorRecords = items.associate { item ->
            item.eventId to records.find(WATCH_EVENT_ENTITY, item.eventId, operation)
        }
        val remoteHistory = if (items.isNotEmpty()) {
            onProgress(0, selectedEventIds.size, "Checking Trakt history…")
            val times = items.map { Instant.parse(it.watchedAt) }
            val history = existingHistory?.invoke(clientId.trim(), accessToken.trim())
                ?: loadHistoryEvents(
                    clientId.trim(),
                    accessToken.trim(),
                    times.min().minusSeconds(86_400).toString(),
                    times.max().plusSeconds(86_400).toString(),
                )
            history.toMutableList()
        } else {
            mutableListOf()
        }

        var added = 0
        var updated = 0
        var existing = 0
        var skipped = ineligibleCount
        var failed = 0
        var firstError: String? = null
        val failedEventIds = mutableSetOf<String>()
        onProgress(ineligibleCount, selectedEventIds.size, null)
        for ((index, item) in items.withIndex()) {
            onProgress(ineligibleCount + index, selectedEventIds.size, item.title)
            val previous = priorRecords[item.eventId]
            val now = System.currentTimeMillis()
            if (consumeRemoteMatch(remoteHistory, item)) {
                records.upsert(
                    SyncRecord(
                        id = previous?.id ?: 0,
                        entityType = WATCH_EVENT_ENTITY,
                        entityId = item.eventId,
                        operation = operation,
                        state = "succeeded",
                        createdAt = previous?.createdAt ?: now,
                        completedAt = previous?.completedAt ?: now,
                    ),
                )
                existing++
            } else {
                records.upsert(
                    SyncRecord(
                        id = previous?.id ?: 0,
                        entityType = WATCH_EVENT_ENTITY,
                        entityId = item.eventId,
                        operation = operation,
                        state = "pending",
                        createdAt = previous?.createdAt ?: now,
                    ),
                )
                try {
                    val writeResult = request(
                        clientId.trim(),
                        accessToken.trim(),
                        TraktPayload.forItem(item),
                    )
                    val attemptRecord = checkNotNull(
                        records.find(WATCH_EVENT_ENTITY, item.eventId, operation),
                    )
                    records.upsert(
                        attemptRecord.copy(
                            state = "succeeded",
                            completedAt = System.currentTimeMillis(),
                        ),
                    )
                    when (writeResult) {
                        TraktHistoryWriteResult.ADDED -> added++
                        TraktHistoryWriteResult.UPDATED -> updated++
                        TraktHistoryWriteResult.EXISTING -> existing++
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: TraktApiUnauthorizedException) {
                    markFailed(records.find(WATCH_EVENT_ENTITY, item.eventId, operation))
                    throw error
                } catch (error: Exception) {
                    markFailed(records.find(WATCH_EVENT_ENTITY, item.eventId, operation))
                    failed++
                    failedEventIds += item.eventId
                    if (firstError == null) {
                        firstError = error.message?.take(200) ?: "Network request failed."
                    }
                }
            }
            onProgress(ineligibleCount + index + 1, selectedEventIds.size, null)
            if (index < items.lastIndex) delay(250)
        }

        val completedAt = System.currentTimeMillis()
        database.preferenceDao().upsert(
            Preference(
                lastSyncPreferenceKey(accountId),
                completedAt.toString(),
                completedAt,
            ),
        )
        return TraktSyncSummary(added, updated, existing, skipped, failed, firstError, failedEventIds)
    }

    /** Sends prepared viewings and returns one result per item. The caller saves the flags. */
    suspend fun push(
        clientId: String,
        accessToken: String,
        items: List<TraktHistoryItem>,
    ): List<ItemResult> = syncMutex.withLock {
        if (items.isEmpty()) return@withLock emptyList()
        val times = items.map { Instant.parse(it.watchedAt) }
        val remote = (
            existingHistory?.invoke(clientId.trim(), accessToken.trim())
                ?: loadHistoryEvents(
                    clientId.trim(),
                    accessToken.trim(),
                    times.min().minusSeconds(86_400).toString(),
                    times.max().plusSeconds(86_400).toString(),
                )
            ).toMutableList()
        val results = mutableListOf<ItemResult>()
        for ((index, item) in items.withIndex()) {
            if (consumeRemoteMatch(remote, item)) {
                results += ItemResult.AlreadyThere
                continue
            }
            try {
                val written = request(clientId.trim(), accessToken.trim(), TraktPayload.forItem(item))
                results += if (written == TraktHistoryWriteResult.EXISTING) {
                    ItemResult.AlreadyThere
                } else {
                    ItemResult.Synced
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: TraktApiUnauthorizedException) {
                throw error
            } catch (error: IOException) {
                val reason = error.message?.take(200) ?: "Trakt is unavailable."
                repeat(items.size - index) { results += ItemResult.RetryLater(60_000L, reason) }
                break
            } catch (error: Exception) {
                results += ItemResult.Rejected(error.message?.take(200) ?: "Trakt rejected this viewing.")
            }
            if (index < items.lastIndex) delay(250)
        }
        results
    }

    private suspend fun markFailed(record: SyncRecord?) {
        if (record != null) {
            database.syncRecordDao().upsert(record.copy(state = "failed", completedAt = null))
        }
    }

    private suspend fun eligibleItems(events: List<WatchEvent>): List<TraktHistoryItem> {
        val moviesByFile = database.movieDao().getAll().associateBy { it.mediaFileId }
        val episodesByFile = database.episodeDao().getAll().associateBy { it.mediaFileId }
        val showsById = database.tvShowDao().getAll().associateBy { it.id }
        val seasonsById = database.seasonDao().getAll().associateBy { it.id }
        val now = System.currentTimeMillis()

        return events.mapNotNull { event ->
            val watchedAt = event.watchedAtUtcMs?.takeIf { it in 1..now } ?: return@mapNotNull null
            val episode = episodesByFile[event.mediaFileId]
            if (episode != null) {
                val show = showsById[episode.tvShowId] ?: return@mapNotNull null
                val seasonNumber = episode.seasonId?.let { seasonsById[it]?.seasonNumber }
                    ?.takeIf { it >= 0 } ?: return@mapNotNull null
                val episodeNumber = event.episodeNumberOr(episode.episodeNumber)
                val ids = show.traktIdentifiers()
                if (!ids.isNotEmpty || episodeNumber <= 0) return@mapNotNull null
                TraktHistoryItem(
                    localId = event.mediaFileId,
                    title = show.title,
                    ids = ids,
                    watchedAt = WatchTimestamp.toTraktUtc(watchedAt),
                    eventId = event.eventId,
                    episode = TraktEpisodeCoordinates(seasonNumber, episodeNumber),
                )
            } else {
                val movie = moviesByFile[event.mediaFileId] ?: return@mapNotNull null
                val ids = movie.traktIdentifiers()
                if (!ids.isNotEmpty) return@mapNotNull null
                TraktHistoryItem(
                    localId = event.mediaFileId,
                    title = movie.title,
                    ids = ids,
                    watchedAt = WatchTimestamp.toTraktUtc(watchedAt),
                    eventId = event.eventId,
                )
            }
        }
    }

    companion object {
        const val TRAKT_OPERATION = "trakt-history-verified"
        const val WATCH_EVENT_ENTITY = "watch_event"
        private const val HISTORY_PAGE_SIZE = 100
        private const val MAX_HISTORY_PAGES = 1_000
        private val syncMutex = Mutex()

        fun operationForAccount(accountId: String): String = "$TRAKT_OPERATION:$accountId"

        fun lastSyncPreferenceKey(accountId: String): String =
            "${IntegrationSettingsRepository.TRAKT_LAST_SYNC_PREFIX}$accountId"

        private suspend fun sendRequest(
            clientId: String,
            accessToken: String,
            body: String,
        ): TraktHistoryWriteResult =
            withContext(Dispatchers.IO) {
                // CodeQL alert #15 (java/android/missing-certificate-pinning): connects to
                // api.trakt.tv over HTTPS. Android enforces TLS certificate and hostname
                // validation. Static cert pinning is not applied for the same reasons as
                // other Trakt connections: a cert rotation would break installed app versions.
                val connection = URL("https://api.trakt.tv/sync/history").openConnection() as HttpURLConnection
                try {
                    configureApiRequest(connection, clientId, accessToken)
                    connection.requestMethod = "POST"
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json")
                    connection.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body) }
                    val response = readApiResponse(connection)
                    val payload = JSONObject(body)
                    val mediaType = if (payload.has("movies")) "movies" else "episodes"
                    parseHistoryWriteResponse(response, mediaType)
                } finally {
                    connection.disconnect()
                }
            }

        private suspend fun loadHistoryEvents(
            clientId: String,
            accessToken: String,
            startAt: String,
            endAt: String,
        ): List<TraktRemoteHistoryEvent> = withContext(Dispatchers.IO) {
            buildList {
                addAll(loadHistoryKind(clientId, accessToken, "movies", startAt, endAt))
                addAll(loadHistoryKind(clientId, accessToken, "episodes", startAt, endAt))
            }
        }

        private fun loadHistoryKind(
            clientId: String,
            accessToken: String,
            kind: String,
            startAt: String,
            endAt: String,
        ): List<TraktRemoteHistoryEvent> {
            val events = mutableListOf<TraktRemoteHistoryEvent>()
            var page = 1
            while (page <= MAX_HISTORY_PAGES) {
                val uri = Uri.parse("https://api.trakt.tv/users/me/history/$kind")
                    .buildUpon()
                    .appendQueryParameter("limit", HISTORY_PAGE_SIZE.toString())
                    .appendQueryParameter("page", page.toString())
                    .appendQueryParameter("start_at", startAt)
                    .appendQueryParameter("end_at", endAt)
                    .build()
                // CodeQL alert #17 (java/android/missing-certificate-pinning): connects to
                // api.trakt.tv over HTTPS. Same reasoning as other Trakt connections.
                val connection = URL(uri.toString()).openConnection() as HttpURLConnection
                val historyPage = try {
                    configureApiRequest(connection, clientId, accessToken)
                    connection.requestMethod = "GET"
                    readApiArrayResponse(connection)
                } finally {
                    connection.disconnect()
                }
                for (index in 0 until historyPage.items.length()) {
                    val entry = historyPage.items.optJSONObject(index)
                        ?: throw IOException("Trakt returned an invalid history item.")
                    val watchedAt = entry.optString("watched_at").takeIf(String::isNotBlank)
                        ?: throw IOException("Trakt returned a history item without a watch timestamp.")
                    val timestamp = try {
                        WatchTimestamp.normalizeTraktUtc(watchedAt)
                    } catch (_: java.time.format.DateTimeParseException) {
                        throw IOException("Trakt returned an invalid watch timestamp.")
                    }
                    val keys = if (kind == "movies") {
                        val ids = TraktMovieIds.fromJson(
                            entry.getJSONObject("movie").getJSONObject("ids"),
                        )
                        if (!ids.isNotEmpty) {
                            throw IOException("Trakt returned a movie history item without recognized IDs.")
                        }
                        ids.matchKeys().mapTo(mutableSetOf()) { "movie|$it|$timestamp" }
                    } else {
                        val episode = entry.getJSONObject("episode")
                        val showIds = TraktMovieIds.fromJson(
                            entry.getJSONObject("show").getJSONObject("ids"),
                        )
                        if (!showIds.isNotEmpty) {
                            throw IOException("Trakt returned an episode history item without recognized show IDs.")
                        }
                        val seasonNumber = episode.optInt("season", -1)
                        val episodeNumber = episode.optInt("number", -1)
                        if (seasonNumber < 0 || episodeNumber <= 0) {
                            throw IOException("Trakt returned an episode history item with invalid coordinates.")
                        }
                        showIds.matchKeys().mapTo(mutableSetOf()) {
                            "episode|$it|$seasonNumber|$episodeNumber|$timestamp"
                        }
                    }
                    events += TraktRemoteHistoryEvent(keys)
                }
                if (historyPage.pageCount != null && page >= historyPage.pageCount) return events
                if (historyPage.pageCount == null && historyPage.items.length() < HISTORY_PAGE_SIZE) return events
                page++
            }
            throw IOException("Trakt history is larger than Esper can safely check for duplicates.")
        }

        private fun configureApiRequest(connection: HttpURLConnection, clientId: String, accessToken: String) {
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("User-Agent", "Esper-Android")
            connection.setRequestProperty("trakt-api-version", "2")
            connection.setRequestProperty("trakt-api-key", clientId)
            connection.setRequestProperty("Authorization", "Bearer $accessToken")
        }

        private fun readApiResponse(connection: HttpURLConnection): JSONObject {
            val status = connection.responseCode
            val responseBody = if (status in 200..299) {
                connection.inputStream.bufferedReader().use { it.readText() }
            } else {
                connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            }
            if (status !in 200..299) {
                throwApiError(status, responseBody)
            }
            if (responseBody.isBlank()) {
                throw IllegalStateException("Trakt returned an empty history response.")
            }
            return try {
                JSONObject(responseBody)
            } catch (_: org.json.JSONException) {
                throw IllegalStateException("Trakt returned an invalid history response.")
            }
        }

        private fun readApiArrayResponse(connection: HttpURLConnection): HistoryPage {
            val status = connection.responseCode
            if (status !in 200..299) {
                val responseBody = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throwApiError(status, responseBody)
            }
            val items = JSONArray(connection.inputStream.bufferedReader().use { it.readText() })
            return HistoryPage(
                items = items,
                pageCount = connection.getHeaderField("X-Pagination-Page-Count")?.toIntOrNull(),
            )
        }

        private fun throwApiError(status: Int, responseBody: String): Nothing {
            if (status == 401) throw TraktApiUnauthorizedException()
            val detail = runCatching {
                JSONObject(responseBody).let { body ->
                    sequenceOf("error_description", "message", "error")
                        .mapNotNull { key ->
                            body.optString(key).takeIf { it.isNotBlank() && it != "null" }
                        }
                        .firstOrNull()
                }
            }.getOrNull()?.take(160)?.let { ": $it" }.orEmpty()
            val message = "Trakt request failed (HTTP $status)$detail."
            if (status == 429 || status >= 500) throw IOException(message)
            throw IllegalStateException(message)
        }
    }
}

internal fun parseHistoryWriteResponse(
    response: JSONObject,
    mediaType: String,
): TraktHistoryWriteResult {
    require(mediaType == "movies" || mediaType == "episodes")

    val notFound = response.optJSONObject("not_found")
        ?: throw IllegalStateException("Trakt returned no not-found details for the history request.")
    val notFoundTypes = if (mediaType == "movies") {
        listOf("movies")
    } else {
        listOf("shows", "seasons", "episodes")
    }
    val unresolved = notFoundTypes.firstOrNull { key ->
        val value = notFound.opt(key) ?: return@firstOrNull false
        val items = value as? JSONArray
            ?: throw IllegalStateException("Trakt returned invalid not-found details for $key.")
        items.length() > 0
    }
    if (unresolved != null) {
        throw IllegalStateException(
            if (mediaType == "movies") {
                "Trakt could not match this movie. Review its identifiers."
            } else {
                "Trakt could not match this show, season, or episode. Review its identifiers."
            },
        )
    }

    fun count(group: String, optional: Boolean = false): Int {
        val result = response.optJSONObject(group)
        if (result == null && optional) return 0
        val value = result?.opt(mediaType) as? Number
            ?: throw IllegalStateException("Trakt returned an incomplete $group history result.")
        val count = value.toInt()
        if (count < 0 || count.toDouble() != value.toDouble()) {
            throw IllegalStateException("Trakt returned an invalid $group history count.")
        }
        return count
    }

    val added = count("added")
    val updated = count("updated")
    val existing = count("existing", optional = true)
    if (added + updated + existing != 1) {
        throw IllegalStateException("Trakt did not confirm this history entry was added or already present.")
    }
    return when {
        added == 1 -> TraktHistoryWriteResult.ADDED
        updated == 1 -> TraktHistoryWriteResult.UPDATED
        else -> TraktHistoryWriteResult.EXISTING
    }
}

private data class HistoryPage(
    val items: JSONArray,
    val pageCount: Int?,
)
