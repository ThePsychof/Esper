package com.thepsychof.esper.data

import android.net.Uri
import androidx.room.withTransaction
import com.thepsychof.esper.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.Normalizer
import java.util.Locale

data class TmdbCandidate(
    val id: Int,
    val title: String,
    val year: Int?,
    val overview: String?,
    val posterPath: String?,
    val backdropPath: String?,
    val releaseDate: String?,
)

data class MetadataReviewItem(
    val key: String,
    val localId: Long,
    val kind: MediaKind,
    val title: String,
    val year: Int?,
    val candidates: List<TmdbCandidate>,
)

data class MetadataIdentificationProgress(
    val processed: Int,
    val total: Int,
    val identified: Int,
    val ambiguous: Int,
    val failedRequests: Int,
    val currentTitle: String?,
)

data class MetadataIdentificationResult(
    val processed: Int,
    val total: Int,
    val identified: Int,
    val ambiguous: Int,
    val failedRequests: Int,
    val reviewItems: List<MetadataReviewItem>,
    val firstFailure: String?,
)

internal data class TmdbCandidateMatch(
    val candidate: TmdbCandidate?,
    val ambiguous: Boolean,
)

internal fun matchTmdbCandidate(
    title: String,
    year: Int?,
    candidates: List<TmdbCandidate>,
): TmdbCandidateMatch {
    if (candidates.isEmpty()) return TmdbCandidateMatch(candidate = null, ambiguous = false)

    val normalizedTitle = normalizeMatchTitle(title)
    val exactMatches = candidates.filter {
        normalizedTitle.isNotEmpty() && normalizeMatchTitle(it.title) == normalizedTitle
    }
    val yearMatches = year?.let { expectedYear ->
        exactMatches.filter { it.year == expectedYear }
    }.orEmpty()

    if (yearMatches.size == 1) return TmdbCandidateMatch(yearMatches.single(), ambiguous = false)
    if (yearMatches.size > 1) return TmdbCandidateMatch(candidate = null, ambiguous = true)
    if (exactMatches.size == 1) {
        val candidate = exactMatches.single()
        if (year == null || candidate.year == null || candidate.year == year) {
            return TmdbCandidateMatch(candidate, ambiguous = false)
        }
    }
    return TmdbCandidateMatch(candidate = null, ambiguous = true)
}

private fun normalizeMatchTitle(value: String): String =
    Normalizer.normalize(value, Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .lowercase(Locale.ROOT)
        .filter(Char::isLetterOrDigit)

interface TmdbClient {
    suspend fun search(query: String, year: Int?, kind: MediaKind): List<TmdbCandidate>
    suspend fun episodeStills(showId: Int, seasonNumber: Int): Map<Int, String> = emptyMap()
}

class HttpTmdbClient(
    private val apiKey: String = BuildConfig.TMDB_API_KEY,
) : TmdbClient {
    override suspend fun search(
        query: String,
        year: Int?,
        kind: MediaKind,
    ): List<TmdbCandidate> = withContext(Dispatchers.IO) {
        requireApiKey()
        val endpoint = when (kind) {
            MediaKind.MOVIE -> "movie"
            MediaKind.TV_EPISODE -> "tv"
            MediaKind.UNKNOWN -> throw IllegalArgumentException("Choose movie or TV before searching")
        }
        val url = Uri.parse("https://api.themoviedb.org/3/search/$endpoint")
            .buildUpon()
            .appendQueryParameter("query", query)
            .appendQueryParameter("api_key", apiKey)
            .appendQueryParameter("language", Locale.getDefault().toLanguageTag())
            .apply {
                if (kind == MediaKind.MOVIE && year != null) appendQueryParameter("year", year.toString())
                if (kind == MediaKind.TV_EPISODE && year != null) appendQueryParameter("first_air_date_year", year.toString())
            }
            .build()
        val connection = URL(url.toString()).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.instanceFollowRedirects = false
            connection.requestMethod = "GET"
            connection.setRequestProperty("Accept", "application/json")
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status == 429 || status >= 500) {
                throw java.io.IOException("TMDB request failed (HTTP $status).")
            }
            check(status in 200..299) {
                when (status) {
                    401 -> "TMDB rejected Esper's API credentials for this build."
                    else -> "TMDB request failed (HTTP $status)."
                }
            }
            val results = JSONObject(body).optJSONArray("results") ?: return@withContext emptyList()
            (0 until results.length()).mapNotNull { index ->
                val item = results.optJSONObject(index) ?: return@mapNotNull null
                val date = item.optString(if (kind == MediaKind.MOVIE) "release_date" else "first_air_date")
                    .takeIf(String::isNotBlank)
                TmdbCandidate(
                    id = item.optInt("id").takeIf { it > 0 } ?: return@mapNotNull null,
                    title = item.optString(if (kind == MediaKind.MOVIE) "title" else "name"),
                    year = date?.take(4)?.toIntOrNull(),
                    overview = item.optString("overview").takeIf(String::isNotBlank),
                    posterPath = item.optString("poster_path").takeIf(String::isNotBlank),
                    backdropPath = item.optString("backdrop_path").takeIf(String::isNotBlank),
                    releaseDate = date,
                )
            }
        } finally {
            connection.disconnect()
        }
    }

    override suspend fun episodeStills(
        showId: Int,
        seasonNumber: Int,
    ): Map<Int, String> = withContext(Dispatchers.IO) {
        requireApiKey()
        val url = Uri.parse("https://api.themoviedb.org/3/tv")
            .buildUpon()
            .appendPath(showId.toString())
            .appendPath("season")
            .appendPath(seasonNumber.toString())
            .appendQueryParameter("api_key", apiKey)
            .appendQueryParameter("language", Locale.getDefault().toLanguageTag())
            .build()
        val connection = URL(url.toString()).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.requestMethod = "GET"
            connection.setRequestProperty("Accept", "application/json")
            val status = connection.responseCode
            if (status !in 200..299) {
                throw java.io.IOException("TMDB episode artwork request failed (HTTP $status).")
            }
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val episodes = JSONObject(body).optJSONArray("episodes") ?: return@withContext emptyMap()
            buildMap {
                for (index in 0 until episodes.length()) {
                    val episode = episodes.optJSONObject(index) ?: continue
                    val number = episode.optInt("episode_number").takeIf { it > 0 } ?: continue
                    val stillPath = episode.optString("still_path").takeIf(String::isNotBlank) ?: continue
                    put(number, stillPath)
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun requireApiKey() {
        require(apiKey.isNotBlank()) { "TMDB is not configured in this build." }
    }
}

class MetadataRepository(
    private val database: EsperDatabase,
    private val client: TmdbClient = HttpTmdbClient(),
    private val now: () -> Long = System::currentTimeMillis,
) {
    private data class PendingLookup(
        val localId: Long,
        val kind: MediaKind,
        val title: String,
        val year: Int?,
    )

    private val cacheLifetimeMs = 30L * 24 * 60 * 60 * 1000

    suspend fun search(query: String, year: Int?, kind: MediaKind): List<TmdbCandidate> {
        require(query.isNotBlank()) { "Enter a title to identify." }
        val key = searchCacheKey(query, year, kind)
        val cacheDao = database.metadataCacheDao()
        val cached = cacheDao.get(key)
        if (isFresh(cached)) return decodeCandidates(cached!!.value)

        return tmdbRequestMutex.withLock {
            val latestCache = cacheDao.get(key)
            if (isFresh(latestCache)) return@withLock decodeCandidates(latestCache!!.value)
            val candidates = try {
                limitedRequest { client.search(query.trim(), year, kind) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: java.io.IOException) {
                if (latestCache != null) return@withLock decodeCandidates(latestCache.value)
                throw error
            }
            cacheDao.upsert(
                MetadataCache(cacheKey = key, value = encodeCandidates(candidates), updatedAt = now()),
            )
            candidates
        }
    }

    suspend fun identifyMovie(movieId: Long, candidate: TmdbCandidate) {
        identifyUnmatchedMovie(movieId, candidate)
    }

    suspend fun identifyUnmatchedMovie(movieId: Long, candidate: TmdbCandidate): Boolean =
        database.withTransaction {
            val dao = database.movieDao()
            val movie = dao.findById(movieId) ?: return@withTransaction false
            if (movie.tmdbId != null) return@withTransaction false
            dao.update(
                movie.copy(
                    tmdbId = candidate.id,
                    overview = candidate.overview,
                    posterPath = candidate.posterPath,
                    backdropPath = candidate.backdropPath,
                    releaseDate = candidate.releaseDate,
                    metadataUpdatedAt = now(),
                ),
            )
            true
    }

    suspend fun identifyUnknownMovie(mediaFileId: Long, candidate: TmdbCandidate) {
        database.movieDao().insert(
            Movie(
                mediaFileId = mediaFileId,
                title = candidate.title,
                year = candidate.year,
                parseConfidence = 1f,
                tmdbId = candidate.id,
                overview = candidate.overview,
                posterPath = candidate.posterPath,
                backdropPath = candidate.backdropPath,
                releaseDate = candidate.releaseDate,
                metadataUpdatedAt = now(),
            ),
        )
    }

    suspend fun identifyShow(showId: Long, candidate: TmdbCandidate) {
        identifyUnmatchedShow(showId, candidate)
    }

    suspend fun identifyUnmatchedShow(showId: Long, candidate: TmdbCandidate): Boolean =
        database.withTransaction {
            val dao = database.tvShowDao()
            val show = dao.findById(showId) ?: return@withTransaction false
            if (show.tmdbId != null) return@withTransaction false
            database.episodeDao().getForShow(showId).forEach { episode ->
                if (episode.stillPath != null) {
                    database.episodeDao().update(episode.copy(stillPath = null))
                }
            }
            dao.update(
                show.copy(
                    tmdbId = candidate.id,
                    overview = candidate.overview,
                    posterPath = candidate.posterPath,
                    backdropPath = candidate.backdropPath,
                    firstAirDate = candidate.releaseDate,
                    metadataUpdatedAt = now(),
                ),
            )
            true
    }

    suspend fun identifyPendingLibrary(
        onProgress: (MetadataIdentificationProgress) -> Unit,
    ): MetadataIdentificationResult {
        val availableFileIds = database.mediaFileDao().getAvailable().mapTo(hashSetOf()) { it.id }
        val pendingMovies = database.movieDao().getAll()
            .filter { it.tmdbId == null && it.mediaFileId in availableFileIds }
            .map { PendingLookup(it.id, MediaKind.MOVIE, it.title, it.year) }

        val availableEpisodes = database.episodeDao().getAll()
            .filter { it.mediaFileId in availableFileIds }
        val showsWithAvailableEpisodes = availableEpisodes.mapTo(hashSetOf()) { it.tvShowId }
        val pendingShows = database.tvShowDao().getAll()
            .filter { it.tmdbId == null && it.id in showsWithAvailableEpisodes }
            .map {
                PendingLookup(
                    localId = it.id,
                    kind = MediaKind.TV_EPISODE,
                    title = it.title,
                    year = it.firstAirDate?.take(4)?.toIntOrNull(),
                )
            }
        val pending = pendingMovies + pendingShows
        val reviews = mutableListOf<MetadataReviewItem>()
        val candidatesByQuery = mutableMapOf<String, List<TmdbCandidate>>()
        val failedQueries = mutableSetOf<String>()
        var processed = 0
        var identified = 0
        var ambiguous = 0
        var failedRequests = 0
        var firstFailure: String? = null

        fun report(currentTitle: String?) {
            onProgress(
                MetadataIdentificationProgress(
                    processed = processed,
                    total = pending.size,
                    identified = identified,
                    ambiguous = ambiguous,
                    failedRequests = failedRequests,
                    currentTitle = currentTitle,
                ),
            )
        }

        report(pending.firstOrNull()?.title)
        pending.forEach { lookup ->
            val queryKey = searchCacheKey(lookup.title, lookup.year, lookup.kind)
            if (queryKey !in failedQueries) {
                try {
                    val candidates = if (queryKey in candidatesByQuery) {
                        candidatesByQuery.getValue(queryKey)
                    } else {
                        search(lookup.title, lookup.year, lookup.kind).also {
                            candidatesByQuery[queryKey] = it
                        }
                    }
                    val match = matchTmdbCandidate(lookup.title, lookup.year, candidates)
                    val applied = match.candidate?.let { candidate ->
                        when (lookup.kind) {
                            MediaKind.MOVIE -> identifyUnmatchedMovie(lookup.localId, candidate)
                            MediaKind.TV_EPISODE -> identifyUnmatchedShow(lookup.localId, candidate)
                            MediaKind.UNKNOWN -> false
                        }
                    } == true
                    if (applied) {
                        identified++
                        if (lookup.kind == MediaKind.TV_EPISODE) {
                            try {
                                refreshEpisodeStills(lookup.localId)
                            } catch (error: CancellationException) {
                                throw error
                            } catch (error: Exception) {
                                failedRequests++
                                if (firstFailure == null) {
                                    firstFailure = error.message ?: "Could not load episode artwork."
                                }
                            }
                        }
                    } else if (match.ambiguous) {
                        ambiguous++
                        reviews += MetadataReviewItem(
                            key = "${lookup.kind.name.lowercase(Locale.ROOT)}:${lookup.localId}",
                            localId = lookup.localId,
                            kind = lookup.kind,
                            title = lookup.title,
                            year = lookup.year,
                            candidates = candidates.take(5),
                        )
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    failedRequests++
                    failedQueries += queryKey
                    if (firstFailure == null) firstFailure = error.message ?: "TMDB identification failed."
                }
            }
            processed++
            report(pending.getOrNull(processed)?.title)
        }

        return MetadataIdentificationResult(
            processed = processed,
            total = pending.size,
            identified = identified,
            ambiguous = ambiguous,
            failedRequests = failedRequests,
            reviewItems = reviews,
            firstFailure = firstFailure,
        )
    }

    suspend fun identifyReviewItem(item: MetadataReviewItem, candidate: TmdbCandidate): Boolean =
        when (item.kind) {
            MediaKind.MOVIE -> identifyUnmatchedMovie(item.localId, candidate)
            MediaKind.TV_EPISODE -> identifyUnmatchedShow(item.localId, candidate)
            MediaKind.UNKNOWN -> false
        }

    suspend fun refreshEpisodeStills(showId: Long) {
        val show = database.tvShowDao().findById(showId) ?: return
        val tmdbId = show.tmdbId ?: return
        val seasons = database.seasonDao().getForShow(showId)
        seasons.forEach { season ->
            val stills = tmdbRequestMutex.withLock {
                limitedRequest { client.episodeStills(tmdbId, season.seasonNumber) }
            }
            database.episodeDao().getForSeason(season.id).forEach { episode ->
                val stillPath = stills[episode.episodeNumber] ?: return@forEach
                if (episode.stillPath != stillPath) {
                    database.episodeDao().update(episode.copy(stillPath = stillPath))
                }
            }
        }
    }

    private fun encodeCandidates(items: List<TmdbCandidate>): String =
        JSONObject().put("results", org.json.JSONArray().apply {
            items.forEach { item ->
                put(
                    JSONObject()
                        .put("id", item.id)
                        .put("title", item.title)
                        .put("year", item.year ?: JSONObject.NULL)
                        .put("overview", item.overview ?: JSONObject.NULL)
                        .put("poster", item.posterPath ?: JSONObject.NULL)
                        .put("backdrop", item.backdropPath ?: JSONObject.NULL)
                        .put("date", item.releaseDate ?: JSONObject.NULL),
                )
            }
        }).toString()

    private fun decodeCandidates(value: String): List<TmdbCandidate> {
        val results = JSONObject(value).optJSONArray("results") ?: return emptyList()
        return (0 until results.length()).mapNotNull { index ->
            val item = results.optJSONObject(index) ?: return@mapNotNull null
            TmdbCandidate(
                id = item.optInt("id"),
                title = item.optString("title"),
                year = item.optInt("year").takeIf { it > 0 },
                overview = item.optString("overview").takeIf(String::isNotBlank),
                posterPath = item.optString("poster").takeIf(String::isNotBlank),
                backdropPath = item.optString("backdrop").takeIf(String::isNotBlank),
                releaseDate = item.optString("date").takeIf(String::isNotBlank),
            )
        }
    }

    private fun isFresh(cache: MetadataCache?): Boolean =
        cache != null && now() - cache.updatedAt < cacheLifetimeMs

    private fun searchCacheKey(query: String, year: Int?, kind: MediaKind): String =
        "tmdb:${kind.name}:${query.trim().lowercase(Locale.ROOT)}:${year ?: ""}:" +
            Locale.getDefault().toLanguageTag()

    private suspend fun <T> limitedRequest(request: suspend () -> T): T {
        val remainingNanos = minimumRequestIntervalNanos - (System.nanoTime() - lastTmdbRequestNanos)
        if (remainingNanos > 0) delay((remainingNanos + 999_999L) / 1_000_000L)
        return try {
            request()
        } finally {
            lastTmdbRequestNanos = System.nanoTime()
        }
    }

    private companion object {
        val tmdbRequestMutex = Mutex()
        var lastTmdbRequestNanos: Long = 0
        const val minimumRequestIntervalNanos = 250_000_000L
    }
}

fun TmdbCandidate.posterUrl(size: String = "w500"): String? =
    posterPath?.let { "https://image.tmdb.org/t/p/$size$it" }

fun TmdbCandidate.backdropUrl(size: String = "w780"): String? =
    backdropPath?.let { "https://image.tmdb.org/t/p/$size$it" }

fun Movie.posterUrl(size: String = "w500"): String? =
    posterPath?.let { "https://image.tmdb.org/t/p/$size$it" }

fun TvShow.posterUrl(size: String = "w500"): String? =
    posterPath?.let { "https://image.tmdb.org/t/p/$size$it" }

fun Movie.backdropUrl(size: String = "w780"): String? =
    backdropPath?.let { "https://image.tmdb.org/t/p/$size$it" }

fun TvShow.backdropUrl(size: String = "w780"): String? =
    backdropPath?.let { "https://image.tmdb.org/t/p/$size$it" }

fun Episode.stillUrl(size: String = "w500"): String? =
    stillPath?.let { "https://image.tmdb.org/t/p/$size$it" }
