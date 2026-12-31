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

private fun JSONObject.optText(name: String): String? =
    optString(name).takeIf { it.isNotBlank() && it != "null" }

private fun String?.withoutNullText(): String? = takeUnless { it == "null" }

data class TmdbCandidate(
    val id: Int,
    val title: String,
    val year: Int?,
    val overview: String?,
    val posterPath: String?,
    val backdropPath: String?,
    val releaseDate: String?,
)

data class TmdbEpisodeMetadata(
    val title: String?,
    val stillPath: String?,
)

internal fun parseTmdbEpisodeMetadata(body: String): Map<Int, TmdbEpisodeMetadata> {
    val episodes = JSONObject(body).optJSONArray("episodes") ?: return emptyMap()
    return buildMap {
        for (index in 0 until episodes.length()) {
            val episode = episodes.optJSONObject(index) ?: continue
            val number = episode.optInt("episode_number").takeIf { it > 0 } ?: continue
            val title = episode.optText("name")
            val stillPath = episode.optText("still_path")
            if (title != null || stillPath != null) {
                put(number, TmdbEpisodeMetadata(title, stillPath))
            }
        }
    }
}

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

data class MetadataRefreshProgress(
    val processed: Int,
    val total: Int,
    val currentTitle: String?,
)

data class MetadataRefreshResult(
    val processed: Int,
    val total: Int,
    val refreshed: Int,
    val failedRequests: Int,
    val firstFailure: String?,
)

enum class FileMetadataIdentificationResult {
    IDENTIFIED,
    NO_CONFIDENT_MATCH,
    NOT_CLASSIFIED,
}

internal data class TmdbCandidateMatch(
    val candidate: TmdbCandidate?,
    val ambiguous: Boolean,
)

internal fun automaticIdentificationFileIds(files: List<MediaFile>): Set<Long> =
    files.filterNot { it.identificationLocked }.mapTo(hashSetOf()) { it.id }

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
    val only = candidates.singleOrNull()
    if (only != null && (year == null || only.year == null || only.year == year)) {
        return TmdbCandidateMatch(only, ambiguous = false)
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
    suspend fun details(tmdbId: Int, kind: MediaKind): TmdbCandidate? = null
    suspend fun episodeMetadata(showId: Int, seasonNumber: Int): Map<Int, TmdbEpisodeMetadata> = emptyMap()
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
        val results = requestJson(url).optJSONArray("results") ?: return@withContext emptyList()
        (0 until results.length()).mapNotNull { index ->
            results.optJSONObject(index)?.toCandidate(kind)
        }
    }

    override suspend fun details(tmdbId: Int, kind: MediaKind): TmdbCandidate? = withContext(Dispatchers.IO) {
        requireApiKey()
        require(kind != MediaKind.UNKNOWN) { "Choose movie or TV before refreshing metadata." }
        val endpoint = if (kind == MediaKind.MOVIE) "movie" else "tv"
        val url = Uri.parse("https://api.themoviedb.org/3")
            .buildUpon()
            .appendPath(endpoint)
            .appendPath(tmdbId.toString())
            .appendQueryParameter("api_key", apiKey)
            .appendQueryParameter("language", Locale.getDefault().toLanguageTag())
            .build()
        requestJson(url).toCandidate(kind)
    }

    override suspend fun episodeMetadata(
        showId: Int,
        seasonNumber: Int,
    ): Map<Int, TmdbEpisodeMetadata> = withContext(Dispatchers.IO) {
        requireApiKey()
        val url = Uri.parse("https://api.themoviedb.org/3/tv")
            .buildUpon()
            .appendPath(showId.toString())
            .appendPath("season")
            .appendPath(seasonNumber.toString())
            .appendQueryParameter("api_key", apiKey)
            .appendQueryParameter("language", Locale.getDefault().toLanguageTag())
            .build()
        parseTmdbEpisodeMetadata(requestJson(url).toString())
    }

    private fun requireApiKey() {
        require(apiKey.isNotBlank()) { "TMDB is not configured in this build." }
    }

    private fun requestJson(url: Uri): JSONObject {
        // CodeQL alert #9 (java/android/missing-certificate-pinning): this connects to
        // api.themoviedb.org over HTTPS. Android enforces TLS certificate and hostname
        // validation. Static cert pinning is not applied: rotating TMDB's certificate would
        // break all installed versions of the app that have not yet updated.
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
            return JSONObject(body)
        } finally {
            connection.disconnect()
        }
    }

    private fun JSONObject.toCandidate(kind: MediaKind): TmdbCandidate? {
        val date = optText(if (kind == MediaKind.MOVIE) "release_date" else "first_air_date")
        return TmdbCandidate(
            id = optInt("id").takeIf { it > 0 } ?: return null,
            title = optString(if (kind == MediaKind.MOVIE) "title" else "name"),
            year = date?.take(4)?.toIntOrNull(),
            overview = optText("overview"),
            posterPath = optText("poster_path"),
            backdropPath = optText("backdrop_path"),
            releaseDate = date,
        )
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

    suspend fun retryFileIdentification(mediaFileId: Long): FileMetadataIdentificationResult {
        val movie = database.movieDao().findByMediaFileId(mediaFileId)
        if (movie != null) {
            val tmdbId = movie.tmdbId
            if (tmdbId != null) {
                val candidate = tmdbRequestMutex.withLock {
                    limitedRequest { client.details(tmdbId, MediaKind.MOVIE) }
                } ?: return FileMetadataIdentificationResult.NO_CONFIDENT_MATCH
                database.movieDao().update(
                    movie.copy(
                        overview = candidate.overview ?: movie.overview,
                        posterPath = candidate.posterPath ?: movie.posterPath,
                        backdropPath = candidate.backdropPath ?: movie.backdropPath,
                        releaseDate = candidate.releaseDate ?: movie.releaseDate,
                        metadataUpdatedAt = now(),
                    ),
                )
                return FileMetadataIdentificationResult.IDENTIFIED
            }
            val match = matchTmdbCandidate(movie.title, movie.year, search(movie.title, movie.year, MediaKind.MOVIE))
            val candidate = match.candidate ?: return FileMetadataIdentificationResult.NO_CONFIDENT_MATCH
            return if (identifyUnmatchedMovie(movie.id, candidate)) {
                FileMetadataIdentificationResult.IDENTIFIED
            } else {
                FileMetadataIdentificationResult.NO_CONFIDENT_MATCH
            }
        }

        val episode = database.episodeDao().findByMediaFileId(mediaFileId)
            ?: return FileMetadataIdentificationResult.NOT_CLASSIFIED
        val show = database.tvShowDao().findById(episode.tvShowId)
            ?: return FileMetadataIdentificationResult.NOT_CLASSIFIED
        val tmdbId = show.tmdbId
        if (tmdbId != null) {
            val candidate = tmdbRequestMutex.withLock {
                limitedRequest { client.details(tmdbId, MediaKind.TV_EPISODE) }
            } ?: return FileMetadataIdentificationResult.NO_CONFIDENT_MATCH
            database.tvShowDao().update(
                show.copy(
                    overview = candidate.overview ?: show.overview,
                    posterPath = candidate.posterPath ?: show.posterPath,
                    backdropPath = candidate.backdropPath ?: show.backdropPath,
                    firstAirDate = candidate.releaseDate ?: show.firstAirDate,
                    metadataUpdatedAt = now(),
                ),
            )
        } else {
            val year = show.firstAirDate?.take(4)?.toIntOrNull()
            val match = matchTmdbCandidate(show.title, year, search(show.title, year, MediaKind.TV_EPISODE))
            val candidate = match.candidate ?: return FileMetadataIdentificationResult.NO_CONFIDENT_MATCH
            database.tvShowDao().update(
                show.copy(
                    title = candidate.title,
                    tmdbId = candidate.id,
                    overview = candidate.overview,
                    posterPath = candidate.posterPath,
                    backdropPath = candidate.backdropPath,
                    firstAirDate = candidate.releaseDate,
                    metadataUpdatedAt = now(),
                ),
            )
        }
        mergeDuplicateShows()
        refreshEpisodeMetadataForFile(mediaFileId)
        return FileMetadataIdentificationResult.IDENTIFIED
    }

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
                    title = candidate.title,
                    year = candidate.year ?: movie.year,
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
                    title = candidate.title,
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
        removeStoredNullText()
        val availableFiles = database.mediaFileDao().getAvailable()
        val automaticFileIds = availableFiles.mapTo(hashSetOf()) { it.id }
        val pendingMovies = database.movieDao().getAll()
            .filter { it.tmdbId == null && it.mediaFileId in automaticFileIds }
            .map { PendingLookup(it.id, MediaKind.MOVIE, it.title, it.year) }

        val availableEpisodes = database.episodeDao().getAll()
            .filter { it.mediaFileId in automaticFileIds }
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
        val episodeMetadataCache = mutableMapOf<Pair<Int, Int>, Map<Int, TmdbEpisodeMetadata>>()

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
                                refreshEpisodeMetadata(lookup.localId, episodeMetadataCache)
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

        mergeDuplicateShows()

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

    suspend fun refreshStaleLibraryMetadata(
        onProgress: (MetadataRefreshProgress) -> Unit,
    ): MetadataRefreshResult {
        data class RefreshTarget(
            val kind: MediaKind,
            val tmdbId: Int,
            val title: String,
            val movies: List<Movie> = emptyList(),
            val shows: List<TvShow> = emptyList(),
        )

        removeStoredNullText()
        val availableFileIds = database.mediaFileDao().getAvailable().mapTo(hashSetOf()) { it.id }
        val staleMovies = database.movieDao().getAll()
            .filter { it.tmdbId != null && it.mediaFileId in availableFileIds }
            .groupBy { it.tmdbId!! }
            .mapNotNull { (tmdbId, movies) ->
                if (movies.none { it.metadataUpdatedAt.isStale() }) return@mapNotNull null
                RefreshTarget(MediaKind.MOVIE, tmdbId, movies.first().title, movies = movies)
            }

        val availableEpisodesByShow = database.episodeDao().getAll()
            .filter { it.mediaFileId in availableFileIds }
            .groupBy { it.tvShowId }
        val availableShowIds = availableEpisodesByShow.keys
        val staleShows = database.tvShowDao().getAll()
            .filter { it.tmdbId != null && it.id in availableShowIds }
            .groupBy { it.tmdbId!! }
            .mapNotNull { (tmdbId, shows) ->
                val metadataMissing = shows.any { show ->
                    availableEpisodesByShow[show.id].orEmpty().any { it.title.isNullOrBlank() }
                }
                if (!metadataMissing && shows.none { it.metadataUpdatedAt.isStale() }) return@mapNotNull null
                RefreshTarget(MediaKind.TV_EPISODE, tmdbId, shows.first().title, shows = shows)
            }

        val targets = staleMovies + staleShows
        var processed = 0
        var refreshed = 0
        var failedRequests = 0
        var firstFailure: String? = null
        val episodeMetadataCache = mutableMapOf<Pair<Int, Int>, Map<Int, TmdbEpisodeMetadata>>()

        fun report(currentTitle: String?) {
            onProgress(MetadataRefreshProgress(processed, targets.size, currentTitle))
        }

        report(targets.firstOrNull()?.title)
        targets.forEach { target ->
            try {
                val candidate = tmdbRequestMutex.withLock {
                    limitedRequest { client.details(target.tmdbId, target.kind) }
                }
                when (target.kind) {
                    MediaKind.MOVIE -> target.movies.forEach { movie ->
                        database.movieDao().update(
                            movie.copy(
                                overview = candidate?.overview ?: movie.overview,
                                posterPath = candidate?.posterPath ?: movie.posterPath,
                                backdropPath = candidate?.backdropPath ?: movie.backdropPath,
                                releaseDate = candidate?.releaseDate ?: movie.releaseDate,
                                metadataUpdatedAt = now(),
                            ),
                        )
                    }
                    MediaKind.TV_EPISODE -> target.shows.forEach { show ->
                        database.tvShowDao().update(
                            show.copy(
                                overview = candidate?.overview ?: show.overview,
                                posterPath = candidate?.posterPath ?: show.posterPath,
                                backdropPath = candidate?.backdropPath ?: show.backdropPath,
                                firstAirDate = candidate?.releaseDate ?: show.firstAirDate,
                                metadataUpdatedAt = now(),
                            ),
                        )
                        try {
                            refreshEpisodeMetadata(show.id, episodeMetadataCache)
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Exception) {
                            failedRequests++
                            if (firstFailure == null) {
                                firstFailure = error.message ?: "Could not refresh episode artwork."
                            }
                        }
                    }
                    MediaKind.UNKNOWN -> Unit
                }
                refreshed++
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                failedRequests++
                if (firstFailure == null) {
                    firstFailure = error.message ?: "Could not refresh TMDB metadata."
                }
            }
            processed++
            report(targets.getOrNull(processed)?.title)
        }

        return MetadataRefreshResult(processed, targets.size, refreshed, failedRequests, firstFailure)
    }

    suspend fun identifyReviewItem(item: MetadataReviewItem, candidate: TmdbCandidate): Boolean =
        when (item.kind) {
            MediaKind.MOVIE -> identifyUnmatchedMovie(item.localId, candidate)
            MediaKind.TV_EPISODE -> identifyUnmatchedShow(item.localId, candidate)
            MediaKind.UNKNOWN -> false
        }

    suspend fun refreshEpisodeMetadata(showId: Long) {
        refreshEpisodeMetadata(showId, null)
    }

    private suspend fun refreshEpisodeMetadataForFile(mediaFileId: Long) {
        val episodeDao = database.episodeDao()
        val episode = episodeDao.findByMediaFileId(mediaFileId) ?: return
        val season = episode.seasonId?.let { database.seasonDao().findById(it) } ?: return
        val show = database.tvShowDao().findById(episode.tvShowId) ?: return
        val tmdbId = show.tmdbId ?: return
        val metadata = tmdbRequestMutex.withLock {
            limitedRequest { client.episodeMetadata(tmdbId, season.seasonNumber) }
        }[episode.episodeNumber] ?: return
        val title = metadata.title ?: episode.title
        val stillPath = metadata.stillPath ?: episode.stillPath
        if (episode.title != title || episode.stillPath != stillPath) {
            episodeDao.update(episode.copy(title = title, stillPath = stillPath))
        }
    }

    private suspend fun refreshEpisodeMetadata(
        showId: Long,
        cache: MutableMap<Pair<Int, Int>, Map<Int, TmdbEpisodeMetadata>>?,
    ) {
        val show = database.tvShowDao().findById(showId) ?: return
        val tmdbId = show.tmdbId ?: return
        val seasons = database.seasonDao().getForShow(showId)
        seasons.forEach { season ->
            val cacheKey = tmdbId to season.seasonNumber
            val metadataByEpisode = cache?.get(cacheKey) ?: tmdbRequestMutex.withLock {
                limitedRequest { client.episodeMetadata(tmdbId, season.seasonNumber) }
            }.also { cache?.put(cacheKey, it) }
            database.episodeDao().getForSeason(season.id).forEach { episode ->
                val metadata = metadataByEpisode[episode.episodeNumber] ?: return@forEach
                val title = metadata.title ?: episode.title
                val stillPath = metadata.stillPath ?: episode.stillPath
                if (episode.title != title || episode.stillPath != stillPath) {
                    database.episodeDao().update(episode.copy(title = title, stillPath = stillPath))
                }
            }
        }
    }

    /** Different filename spellings can create several rows for one TMDB show. */
    private suspend fun mergeDuplicateShows() = database.withTransaction {
        val showDao = database.tvShowDao()
        val seasonDao = database.seasonDao()
        val episodeDao = database.episodeDao()
        showDao.getAll()
            .filter { it.tmdbId != null }
            .groupBy { it.tmdbId }
            .values
            .filter { it.size > 1 }
            .forEach { copies ->
                val counts = copies.associate { it.id to episodeDao.getForShow(it.id).size }
                val keep = copies.maxByOrNull { counts.getValue(it.id) } ?: return@forEach
                copies.filter { it.id != keep.id }.forEach { duplicate ->
                    val seasonNumbers = seasonDao.getForShow(duplicate.id)
                        .associate { it.id to it.seasonNumber }
                    episodeDao.getForShow(duplicate.id).forEach { episode ->
                        val seasonId = seasonNumbers[episode.seasonId]?.let {
                            seasonDao.upsert(Season(tvShowId = keep.id, seasonNumber = it))
                        }
                        episodeDao.update(episode.copy(tvShowId = keep.id, seasonId = seasonId))
                    }
                    showDao.delete(duplicate.id)
                }
            }
    }

    private suspend fun removeStoredNullText() = database.withTransaction {
        database.movieDao().getAll().forEach { movie ->
            val clean = movie.copy(
                overview = movie.overview.withoutNullText(),
                posterPath = movie.posterPath.withoutNullText(),
                backdropPath = movie.backdropPath.withoutNullText(),
                releaseDate = movie.releaseDate.withoutNullText(),
            )
            if (clean != movie) database.movieDao().update(clean)
        }
        database.tvShowDao().getAll().forEach { show ->
            val clean = show.copy(
                overview = show.overview.withoutNullText(),
                posterPath = show.posterPath.withoutNullText(),
                backdropPath = show.backdropPath.withoutNullText(),
                firstAirDate = show.firstAirDate.withoutNullText(),
            )
            if (clean != show) database.tvShowDao().update(clean)
        }
        database.episodeDao().getAll().forEach { episode ->
            val clean = episode.copy(
                title = episode.title.withoutNullText(),
                stillPath = episode.stillPath.withoutNullText(),
            )
            if (clean != episode) database.episodeDao().update(clean)
        }
    }

    private fun Long?.isStale(): Boolean =
        this == null || now() - this >= cacheLifetimeMs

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
                overview = item.optText("overview"),
                posterPath = item.optText("poster"),
                backdropPath = item.optText("backdrop"),
                releaseDate = item.optText("date"),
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
        } catch (error: java.io.IOException) {
            if (error is java.net.SocketTimeoutException ||
                error is java.net.ConnectException ||
                error is java.net.UnknownHostException
            ) {
                TmdbReachability.markUnreachable(TmdbReachability.API_HOST)
            }
            throw error
        } finally {
            lastTmdbRequestNanos = System.nanoTime()
        }
    }

    private companion object {
        val tmdbRequestMutex = Mutex()
        var lastTmdbRequestNanos: Long = 0
        const val minimumRequestIntervalNanos = 100_000_000L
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
