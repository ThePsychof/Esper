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
    val synced: Int,
    val skipped: Int,
    val failed: Int,
    val firstError: String? = null,
)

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
            imdbId = ids.optString("imdb").trim().takeIf { it.matches(Regex("tt\\d+")) },
            traktId = ids.optString("trakt").toIntOrNull()?.takeIf { it > 0 },
        )
    }
}

fun Movie.traktIdentifiers(): TraktMovieIds = TraktMovieIds(
    tmdbId = tmdbId?.takeIf { it > 0 },
    imdbId = imdbId?.trim()?.takeIf { it.matches(Regex("tt\\d+")) },
    traktId = traktId?.takeIf { it > 0 },
)

data class TraktHistoryItem(
    val localId: Long,
    val title: String,
    val ids: TraktMovieIds,
    val watchedAt: String,
)

object TraktPayload {
    fun forItem(item: TraktHistoryItem): String {
        require(item.ids.isNotEmpty) { "A Trakt, IMDb, or TMDB movie ID is required." }
        val itemObject = JSONObject()
            .put("ids", item.ids.toJson())
            .put("watched_at", item.watchedAt)
        return JSONObject().put("movies", JSONArray().put(itemObject)).toString()
    }
}

object SyncRecordRules {
    fun shouldSkip(record: SyncRecord?): Boolean = record?.state == "succeeded"
}

class TraktApiUnauthorizedException :
    IllegalStateException("Trakt rejected the account token.")

class TraktHistorySync(
    private val database: EsperDatabase,
    private val request: suspend (clientId: String, accessToken: String, body: String) -> Unit = ::sendRequest,
    private val existingHistory: suspend (clientId: String, accessToken: String) -> Set<String> = ::loadHistoryKeys,
    private val onProgress: suspend (processed: Int, total: Int, title: String?) -> Unit = { _, _, _ -> },
) {
    suspend fun sync(
        clientId: String,
        accessToken: String,
        accountId: String,
        selectedMediaFileIds: Set<Long>,
    ): TraktSyncSummary = syncMutex.withLock {
        syncLocked(clientId, accessToken, accountId, selectedMediaFileIds)
    }

    private suspend fun syncLocked(
        clientId: String,
        accessToken: String,
        accountId: String,
        selectedMediaFileIds: Set<Long>,
    ): TraktSyncSummary {
        require(clientId.isNotBlank()) { "Trakt is not configured in this build." }
        require(accessToken.isNotBlank()) { "Connect your Trakt account before syncing." }
        require(accountId.isNotBlank()) { "Could not verify the connected Trakt account." }
        require(selectedMediaFileIds.isNotEmpty()) { "Select at least one completed movie to sync." }

        val eligible = eligibleItems(selectedMediaFileIds)
        val records = database.syncRecordDao()
        val operation = operationForAccount(accountId)
        val priorRecords = eligible.associate { item ->
            item.localId.toString() to records.find("movie", item.localId.toString(), operation)
        }
        val needsRemoteCheck = eligible.any { item ->
            !SyncRecordRules.shouldSkip(priorRecords[item.localId.toString()])
        }
        val remoteHistory = if (needsRemoteCheck) {
            existingHistory(clientId.trim(), accessToken.trim()).toMutableSet()
        } else {
            mutableSetOf()
        }

        var synced = 0
        var skipped = 0
        var failed = 0
        var firstError: String? = null
        for ((index, item) in eligible.withIndex()) {
            onProgress(index, eligible.size, item.title)
            val entityType = "movie"
            val entityId = item.localId.toString()
            val previous = priorRecords[entityId]
            if (SyncRecordRules.shouldSkip(previous)) {
                skipped++
                onProgress(index + 1, eligible.size, null)
                continue
            }

            val now = System.currentTimeMillis()
            val pendingRecord = SyncRecord(
                id = previous?.id ?: 0,
                entityType = entityType,
                entityId = entityId,
                operation = operation,
                state = "pending",
                createdAt = previous?.createdAt ?: now,
            )
            records.upsert(pendingRecord)
            if (item.ids.matchKeys().any(remoteHistory::contains)) {
                records.upsert(
                    pendingRecord.copy(state = "succeeded", completedAt = now),
                )
                remoteHistory.addAll(item.ids.matchKeys())
                skipped++
            } else {
                try {
                    request(clientId.trim(), accessToken.trim(), TraktPayload.forItem(item))
                    val attemptRecord = checkNotNull(records.find(entityType, entityId, operation))
                    records.upsert(attemptRecord.copy(state = "succeeded", completedAt = System.currentTimeMillis()))
                    remoteHistory.addAll(item.ids.matchKeys())
                    synced++
                } catch (error: CancellationException) {
                    throw error
                } catch (error: TraktApiUnauthorizedException) {
                    markFailed(records.find(entityType, entityId, operation))
                    throw error
                } catch (error: Exception) {
                    markFailed(records.find(entityType, entityId, operation))
                    failed++
                    if (firstError == null) firstError = error.message?.take(200) ?: "Network request failed."
                }
            }
            onProgress(index + 1, eligible.size, null)
            if (index < eligible.lastIndex) delay(250)
        }

        val completedAt = System.currentTimeMillis()
        database.preferenceDao().upsert(
            Preference(
                lastSyncPreferenceKey(accountId),
                completedAt.toString(),
                completedAt,
            ),
        )
        return TraktSyncSummary(synced, skipped, failed, firstError)
    }

    private suspend fun markFailed(record: SyncRecord?) {
        if (record != null) database.syncRecordDao().upsert(record.copy(state = "failed", completedAt = null))
    }

    private suspend fun eligibleItems(selectedMediaFileIds: Set<Long>): List<TraktHistoryItem> {
        val watchedByFile = database.playbackStatusDao().getAll().associateBy { it.mediaFileId }
        val episodeFileIds = database.episodeDao().getAll().mapTo(hashSetOf(), Episode::mediaFileId)
        val now = System.currentTimeMillis()
        return database.movieDao().getAll().mapNotNull { movie ->
            if (movie.mediaFileId !in selectedMediaFileIds || movie.mediaFileId in episodeFileIds) {
                return@mapNotNull null
            }
            val watched = watchedByFile[movie.mediaFileId] ?: return@mapNotNull null
            val watchedAt = TraktMovieCompletionRules.timestamp(watched, now) ?: return@mapNotNull null
            val ids = movie.traktIdentifiers()
            if (!ids.isNotEmpty) return@mapNotNull null
            TraktHistoryItem(
                localId = movie.mediaFileId,
                title = movie.title,
                ids = ids,
                watchedAt = Instant.ofEpochMilli(watchedAt).toString(),
            )
        }
    }

    companion object {
        const val TRAKT_OPERATION = "trakt-history"
        private const val HISTORY_PAGE_SIZE = 1_000
        private const val MAX_HISTORY_PAGES = 1_000
        private val syncMutex = Mutex()

        fun operationForAccount(accountId: String): String = "$TRAKT_OPERATION:$accountId"

        fun lastSyncPreferenceKey(accountId: String): String =
            "${IntegrationSettingsRepository.TRAKT_LAST_SYNC_PREFIX}$accountId"

        private suspend fun sendRequest(clientId: String, accessToken: String, body: String) =
            withContext(Dispatchers.IO) {
                val connection = URL("https://api.trakt.tv/sync/history").openConnection() as HttpURLConnection
                try {
                    configureApiRequest(connection, clientId, accessToken)
                    connection.requestMethod = "POST"
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json")
                    connection.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body) }
                    val response = readApiResponse(connection)
                    val notFound = response.optJSONObject("not_found")
                        ?.optJSONArray("movies")
                        ?.length()
                        ?: 0
                    if (notFound > 0) {
                        throw IllegalStateException("Trakt could not match this movie. Review its identifiers.")
                    }
                    val added = response.optJSONObject("added")?.optInt("movies", 0) ?: 0
                    val updated = response.optJSONObject("updated")?.optInt("movies", 0) ?: 0
                    val existing = response.optJSONObject("existing")?.optInt("movies", 0) ?: 0
                    if (added + updated + existing == 0) {
                        throw IllegalStateException("Trakt did not confirm this movie was added to history.")
                    }
                } finally {
                    connection.disconnect()
                }
            }

        private suspend fun loadHistoryKeys(clientId: String, accessToken: String): Set<String> =
            withContext(Dispatchers.IO) {
                val keys = mutableSetOf<String>()
                var page = 1
                while (page <= MAX_HISTORY_PAGES) {
                    val uri = Uri.parse("https://api.trakt.tv/sync/history/movies")
                        .buildUpon()
                        .appendQueryParameter("limit", HISTORY_PAGE_SIZE.toString())
                        .appendQueryParameter("page", page.toString())
                        .build()
                    val connection = URL(uri.toString()).openConnection() as HttpURLConnection
                    val historyPage = try {
                        configureApiRequest(connection, clientId, accessToken)
                        connection.requestMethod = "GET"
                        readApiArrayResponse(connection)
                    } finally {
                        connection.disconnect()
                    }
                    for (index in 0 until historyPage.items.length()) {
                        val movie = historyPage.items.optJSONObject(index)?.optJSONObject("movie") ?: continue
                        val ids = movie.optJSONObject("ids") ?: continue
                        keys.addAll(TraktMovieIds.fromJson(ids).matchKeys())
                    }
                    if (historyPage.pageCount != null && page >= historyPage.pageCount) return@withContext keys
                    if (historyPage.pageCount == null && historyPage.items.length() < HISTORY_PAGE_SIZE) {
                        return@withContext keys
                    }
                    page++
                }
                throw IOException("Trakt history is larger than Esper can safely check for duplicates.")
            }

        private fun configureApiRequest(connection: HttpURLConnection, clientId: String, accessToken: String) {
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("trakt-api-version", "2")
            connection.setRequestProperty("trakt-api-key", clientId)
            connection.setRequestProperty("Authorization", "Bearer $accessToken")
        }

        private fun readApiResponse(connection: HttpURLConnection): JSONObject {
            val status = connection.responseCode
            if (status !in 200..299) {
                connection.errorStream?.close()
                throwApiError(status)
            }
            return JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        }

        private fun readApiArrayResponse(connection: HttpURLConnection): HistoryPage {
            val status = connection.responseCode
            if (status !in 200..299) {
                connection.errorStream?.close()
                throwApiError(status)
            }
            val items = JSONArray(connection.inputStream.bufferedReader().use { it.readText() })
            return HistoryPage(
                items = items,
                pageCount = connection.getHeaderField("X-Pagination-Page-Count")?.toIntOrNull(),
            )
        }

        private fun throwApiError(status: Int): Nothing {
            if (status == 401) throw TraktApiUnauthorizedException()
            if (status == 429 || status >= 500) throw IOException("Trakt request failed (HTTP $status).")
            throw IllegalStateException("Trakt request failed (HTTP $status).")
        }
    }
}

private data class HistoryPage(
    val items: JSONArray,
    val pageCount: Int?,
)
