package com.thepsychof.esper.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** rating and syncedRating are 0..10 (0 = no rating). Pending when they differ. */
data class RatingEntry(val rating: Int, val syncedRating: Int) {
    val pending: Boolean get() = rating != syncedRating
}

/** Local rating store. Ratings are sent to Trakt on sync, never automatically. */
object TraktRatings {
    private const val PREFS = "esper_trakt_ratings"
    private var prefs: SharedPreferences? = null
    private val _all = MutableStateFlow<Map<String, RatingEntry>>(emptyMap())
    val all: StateFlow<Map<String, RatingEntry>> = _all.asStateFlow()

    val labels = listOf(
        "Weak Sauce", "Terrible", "Bad", "Poor", "Meh",
        "Fair", "Good", "Great", "Superb", "Totally Ninja!",
    )

    fun movieKey(mediaFileId: Any) = "movie:$mediaFileId"
    fun episodeKey(mediaFileId: Any, episodeNumber: Int) = "episode:$mediaFileId:$episodeNumber"
    fun showKey(showId: Any) = "show:$showId"

    @Synchronized
    fun ensure(context: Context) {
        if (prefs != null) return
        val store = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = store
        _all.value = store.all.mapNotNull { (key, value) ->
            val parts = (value as? String)?.split(',') ?: return@mapNotNull null
            val rating = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 10) ?: return@mapNotNull null
            val synced = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 10) ?: 0
            key to RatingEntry(rating, synced)
        }.toMap()
    }

    @Synchronized
    fun set(key: String, rating: Int) = update(key) { it.copy(rating = rating.coerceIn(0, 10)) }

    @Synchronized
    fun markSynced(key: String, syncedRating: Int) = update(key) { it.copy(syncedRating = syncedRating) }

    private fun update(key: String, change: (RatingEntry) -> RatingEntry) {
        val store = prefs ?: return
        val next = change(_all.value[key] ?: RatingEntry(0, 0))
        val map = _all.value.toMutableMap()
        if (next.rating == 0 && next.syncedRating == 0) {
            map.remove(key)
            store.edit().remove(key).apply()
        } else {
            map[key] = next
            store.edit().putString(key, "${next.rating},${next.syncedRating}").apply()
        }
        _all.value = map
    }
}

data class RatingPushResult(
    val sent: Int = 0,
    val removed: Int = 0,
    val failed: Int = 0,
    val skipped: Int = 0,
    val firstError: String? = null,
) {
    fun describe(): String? {
        val parts = buildList {
            val done = sent + removed
            if (done > 0) add("$done rating${if (done == 1) "" else "s"} sent")
            if (failed > 0) add("$failed rating${if (failed == 1) "" else "s"} failed")
            if (skipped > 0) add("$skipped rating${if (skipped == 1) "" else "s"} need Trakt IDs")
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }
}

object TraktRatingSync {

    /** Rating keys that belong to these watch events (episode, its show, or movie). */
    suspend fun keysForEvents(database: EsperDatabase, eventIds: Set<String>): Set<String> {
        val events = database.watchEventDao().getAll().filter { it.eventId in eventIds }
        val episodesByFile = database.episodeDao().getAll().associateBy { it.mediaFileId }
        return buildSet {
            for (event in events) {
                val episode = episodesByFile[event.mediaFileId]
                if (episode != null) {
                    add(TraktRatings.episodeKey(event.mediaFileId, event.episodeNumberOr(episode.episodeNumber)))
                    add(TraktRatings.showKey(episode.tvShowId))
                } else {
                    add(TraktRatings.movieKey(event.mediaFileId))
                }
            }
        }
    }

    /** Rating keys for these media files. Shows are included only for show-level shortcuts. */
    suspend fun keysForFiles(
        database: EsperDatabase,
        fileIds: Set<Long>,
        includeShows: Boolean,
    ): Set<String> {
        val episodesByFile = database.episodeDao().getAll().associateBy { it.mediaFileId }
        return buildSet {
            for (id in fileIds) {
                val episode = episodesByFile[id]
                if (episode != null) {
                    add(TraktRatings.episodeKey(id, episode.episodeNumber))
                    if (includeShows) add(TraktRatings.showKey(episode.tvShowId))
                } else {
                    add(TraktRatings.movieKey(id))
                }
            }
        }
    }

    /** Sends every pending rating among [keys] to Trakt, one request each. */
    suspend fun push(
        context: Context,
        database: EsperDatabase,
        clientId: String,
        accessToken: String,
        keys: Set<String>,
    ): RatingPushResult {
        TraktRatings.ensure(context)
        // Add-only: a cleared rating (0) is never sent, so nothing is ever removed on Trakt.
        val pending = TraktRatings.all.value.filter { (key, entry) ->
            key in keys && entry.pending && entry.rating > 0
        }
        if (pending.isEmpty()) return RatingPushResult()

        val moviesByFile = database.movieDao().getAll().associateBy { it.mediaFileId }
        val episodesByFile = database.episodeDao().getAll().associateBy { it.mediaFileId }
        val shows = database.tvShowDao().getAll()
        val showsById = shows.associateBy { it.id }
        val seasonsById = database.seasonDao().getAll().associateBy { it.id }

        fun withRating(obj: JSONObject, rating: Int): JSONObject =
            if (rating > 0) obj.put("rating", rating) else obj

        fun bodyFor(key: String, rating: Int): String? {
            val parts = key.split(':')
            when (parts.firstOrNull()) {
                "movie" -> {
                    val fileId = parts.getOrNull(1)?.toLongOrNull() ?: return null
                    val ids = moviesByFile[fileId]?.traktIdentifiers() ?: return null
                    if (!ids.isNotEmpty) return null
                    val movie = withRating(JSONObject().put("ids", ids.toJson()), rating)
                    return JSONObject().put("movies", JSONArray().put(movie)).toString()
                }
                "show" -> {
                    val show = shows.firstOrNull { "${it.id}" == parts.getOrNull(1) } ?: return null
                    val ids = show.traktIdentifiers()
                    if (!ids.isNotEmpty) return null
                    val node = withRating(JSONObject().put("ids", ids.toJson()), rating)
                    return JSONObject().put("shows", JSONArray().put(node)).toString()
                }
                "episode" -> {
                    val fileId = parts.getOrNull(1)?.toLongOrNull() ?: return null
                    val number = parts.getOrNull(2)?.toIntOrNull()?.takeIf { it > 0 } ?: return null
                    val episode = episodesByFile[fileId] ?: return null
                    val show = showsById[episode.tvShowId] ?: return null
                    val season = episode.seasonId?.let { seasonsById[it]?.seasonNumber }
                        ?.takeIf { it >= 0 } ?: return null
                    val ids = show.traktIdentifiers()
                    if (!ids.isNotEmpty) return null
                    val episodeNode = withRating(JSONObject().put("number", number), rating)
                    val seasonNode = JSONObject()
                        .put("number", season)
                        .put("episodes", JSONArray().put(episodeNode))
                    val showNode = JSONObject()
                        .put("ids", ids.toJson())
                        .put("seasons", JSONArray().put(seasonNode))
                    return JSONObject().put("shows", JSONArray().put(showNode)).toString()
                }
            }
            return null
        }

        var sent = 0
        var removed = 0
        var failed = 0
        var skipped = 0
        var firstError: String? = null
        for ((key, entry) in pending) {
            val body = bodyFor(key, entry.rating)
            if (body == null) {
                skipped++
                continue
            }
            try {
                post(
                    clientId,
                    accessToken,
                    if (entry.rating == 0) "sync/ratings/remove" else "sync/ratings",
                    body,
                )
                TraktRatings.markSynced(key, entry.rating)
                if (entry.rating == 0) removed++ else sent++
            } catch (error: CancellationException) {
                throw error
            } catch (error: TraktApiUnauthorizedException) {
                throw error
            } catch (error: Exception) {
                failed++
                if (firstError == null) firstError = error.message?.take(160)
            }
            delay(250)
        }
        return RatingPushResult(sent, removed, failed, skipped, firstError)
    }

    private suspend fun post(clientId: String, accessToken: String, path: String, body: String) =
        withContext(Dispatchers.IO) {
            // CodeQL alert #16 (java/android/missing-certificate-pinning): connects to
            // api.trakt.tv over HTTPS. Same reasoning as other Trakt connections.
            val connection = URL("https://api.trakt.tv/$path").openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 15_000
                connection.readTimeout = 20_000
                connection.instanceFollowRedirects = false
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Accept", "application/json")
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setRequestProperty("User-Agent", "Esper-Android")
                connection.setRequestProperty("trakt-api-version", "2")
                connection.setRequestProperty("trakt-api-key", clientId)
                connection.setRequestProperty("Authorization", "Bearer $accessToken")
                connection.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body) }
                val status = connection.responseCode
                val text = if (status in 200..299) {
                    connection.inputStream.bufferedReader().use { it.readText() }
                } else {
                    connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                }
                if (status == 401) throw TraktApiUnauthorizedException()
                if (status !in 200..299) throw IOException("Trakt request failed (HTTP $status).")
                val notFound = runCatching { JSONObject(text).optJSONObject("not_found") }.getOrNull()
                if (notFound != null) {
                    val names = notFound.keys()
                    while (names.hasNext()) {
                        val found = notFound.optJSONArray(names.next())
                        if (found != null && found.length() > 0) {
                            throw IllegalStateException("Trakt could not match this title. Check its identifiers.")
                        }
                    }
                }
            } finally {
                connection.disconnect()
            }
        }
}