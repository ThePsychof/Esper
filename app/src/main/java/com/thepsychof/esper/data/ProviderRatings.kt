package com.thepsychof.esper.data

import android.content.Context
import android.content.SharedPreferences
import com.thepsychof.esper.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

enum class RatingKind { MOVIE, SHOW, EPISODE }

/** One rating in the neutral shape every provider receives. rating 0 = remove. */
data class RatingItem(
    val key: String,
    val kind: RatingKind,
    val title: String,
    val tmdbId: Int?,
    val imdbId: String?,
    val season: Int?,
    val episode: Int?,
    val rating: Int,
)

/** What was last sent to each provider account. Trakt keeps using TraktRatings.syncedRating. */
object ProviderRatingStore {
    private const val PREFS = "esper_provider_ratings"
    private var prefs: SharedPreferences? = null

    @Synchronized
    fun ensure(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        }
    }

    @Synchronized
    fun synced(scope: String, key: String): Int = prefs?.getInt("$scope|$key", 0) ?: 0

    @Synchronized
    fun markSynced(scope: String, key: String, rating: Int) {
        val store = prefs ?: return
        if (rating == 0) store.edit().remove("$scope|$key").apply()
        else store.edit().putInt("$scope|$key", rating).apply()
    }
}

internal object RatingItemBuilder {
    suspend fun build(database: EsperDatabase, keys: Set<String>): Map<String, RatingItem> {
        val moviesByFile = database.movieDao().getAll().associateBy { it.mediaFileId }
        val episodesByFile = database.episodeDao().getAll().associateBy { it.mediaFileId }
        val shows = database.tvShowDao().getAll()
        val showsById = shows.associateBy { it.id }
        val seasonsById = database.seasonDao().getAll().associateBy { it.id }
        val out = HashMap<String, RatingItem>()
        for (key in keys) {
            val parts = key.split(':')
            when (parts.firstOrNull()) {
                "movie" -> {
                    val movie = parts.getOrNull(1)?.toLongOrNull()?.let(moviesByFile::get) ?: continue
                    val ids = movie.traktIdentifiers()
                    if (ids.tmdbId == null && ids.imdbId == null) continue
                    out[key] = RatingItem(key, RatingKind.MOVIE, movie.title, ids.tmdbId, ids.imdbId, null, null, 0)
                }
                "show" -> {
                    val show = shows.firstOrNull { "${it.id}" == parts.getOrNull(1) } ?: continue
                    val tmdb = show.tmdbId?.takeIf { it > 0 } ?: continue
                    out[key] = RatingItem(key, RatingKind.SHOW, show.title, tmdb, null, null, null, 0)
                }
                "episode" -> {
                    val number = parts.getOrNull(2)?.toIntOrNull()?.takeIf { it > 0 } ?: continue
                    val episode = parts.getOrNull(1)?.toLongOrNull()?.let(episodesByFile::get) ?: continue
                    val show = showsById[episode.tvShowId] ?: continue
                    val tmdb = show.tmdbId?.takeIf { it > 0 } ?: continue
                    val season = episode.seasonId?.let { seasonsById[it]?.seasonNumber }
                        ?.takeIf { it >= 0 } ?: continue
                    out[key] = RatingItem(key, RatingKind.EPISODE, show.title, tmdb, null, season, number, 0)
                }
            }
        }
        return out
    }
}

/** Sends ratings to every enabled provider on its own, so one failure never blocks another. */
object ProviderRatingSync {
    suspend fun pushAll(
        context: Context,
        database: EsperDatabase,
        providers: SyncProviders,
        enabled: List<SyncProvider>,
        keys: Set<String>,
    ): String? {
        if (keys.isEmpty() || enabled.isEmpty()) return null
        TraktRatings.ensure(context)
        ProviderRatingStore.ensure(context)
        val notes = mutableListOf<String>()

        if (enabled.any { it.id == providers.trakt.id }) {
            val token = try {
                providers.traktOAuth.validAccessToken()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                null
            }
            if (token != null) {
                try {
                    TraktRatingSync.push(context, database, BuildConfig.TRAKT_CLIENT_ID, token, keys)
                        .describe()?.let { notes += "Trakt · $it" }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    notes += "Trakt · ratings failed."
                }
            }
        }

        val others = enabled.filter { it.id != providers.trakt.id }
        if (others.isNotEmpty()) {
            val built = RatingItemBuilder.build(database, keys)
            val ratings = TraktRatings.all.value
            for (provider in others) {
                try {
                    pushFor(provider, keys, built, ratings)?.let { notes += it }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: ProviderAuthException) {
                    notes += "${provider.name} · ${error.message}"
                } catch (error: Exception) {
                    notes += "${provider.name} · ratings failed: ${error.message?.take(120) ?: "network error"}"
                }
            }
        }
        return notes.takeIf { it.isNotEmpty() }?.joinToString(" | ")
    }

    private suspend fun pushFor(
        provider: SyncProvider,
        keys: Set<String>,
        built: Map<String, RatingItem>,
        ratings: Map<String, RatingEntry>,
    ): String? {
        val account = provider.accountId()
            ?: throw ProviderAuthException(provider.name, "Connect ${provider.name} before syncing.")
        val scope = "${provider.id}:$account"

        var sent = 0
        var removed = 0
        var failed = 0
        var needIds = 0
        var unsupported = 0
        var stopped: String? = null
        var firstError: String? = null
        val todo = mutableListOf<RatingItem>()
        for (key in keys) {
            val rating = ratings[key]?.rating ?: 0
            // Add-only: a cleared rating (0) is never sent, so nothing is ever removed on a provider.
            if (rating == 0) continue
            if (rating == ProviderRatingStore.synced(scope, key)) continue
            val item = built[key]
            when {
                item == null -> needIds++
                !provider.supportsRating(item.kind) -> unsupported++
                else -> todo += item.copy(rating = rating)
            }
        }

        val chunks = todo.chunked(minOf(provider.maxBatch, 100))
        for ((index, chunk) in chunks.withIndex()) {
            val results = provider.pushRatings(chunk)
            check(results.size == chunk.size) { "${provider.name} returned an incomplete rating result." }
            chunk.zip(results).forEach { (item, result) ->
                when (result) {
                    ItemResult.Synced, ItemResult.AlreadyThere -> {
                        ProviderRatingStore.markSynced(scope, item.key, item.rating)
                        if (item.rating == 0) removed++ else sent++
                    }
                    is ItemResult.Rejected -> {
                        failed++
                        if (firstError == null) firstError = result.reason
                    }
                    is ItemResult.RetryLater -> stopped = result.reason
                }
            }
            if (stopped != null) break
            if (index < chunks.lastIndex) delay(provider.minIntervalMs)
        }

        val parts = buildList {
            val done = sent + removed
            if (done > 0) add("$done rating${if (done == 1) "" else "s"} sent")
            if (failed > 0) add("$failed failed${firstError?.let { " ($it)" } ?: ""}")
            if (needIds > 0) add("$needIds need TMDB IDs")
            if (unsupported > 0) add("$unsupported episode rating${if (unsupported == 1) "" else "s"} not supported")
            stopped?.let { add("stopped: $it") }
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ", prefix = "${provider.name} · ")
    }
}