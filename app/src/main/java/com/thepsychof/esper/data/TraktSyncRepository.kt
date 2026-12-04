package com.thepsychof.esper.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

enum class TraktMovieSyncState {
    PENDING,
    SYNCED,
    FAILED,
    NEEDS_IDENTIFICATION,
}

object TraktMovieSyncRules {
    fun state(record: SyncRecord?, hasIdentifier: Boolean): TraktMovieSyncState {
        if (record?.state == "succeeded") return TraktMovieSyncState.SYNCED
        if (!hasIdentifier) return TraktMovieSyncState.NEEDS_IDENTIFICATION
        return if (record?.state == "failed") {
            TraktMovieSyncState.FAILED
        } else {
            TraktMovieSyncState.PENDING
        }
    }
}

object TraktMovieCompletionRules {
    fun timestamp(status: PlaybackStatus?, now: Long): Long? =
        status?.takeIf { it.isWatched && it.updatedAt in 1..now }?.updatedAt
}

data class TraktMovieSyncItem(
    val movie: Movie,
    val watchedAt: Long,
    val state: TraktMovieSyncState,
)

data class TraktSyncOverview(
    val movies: List<TraktMovieSyncItem>,
    val lastSyncAt: Long?,
) {
    val syncedCount: Int get() = movies.count { it.state == TraktMovieSyncState.SYNCED }
    val pendingCount: Int get() = movies.count { it.state == TraktMovieSyncState.PENDING }
    val failedCount: Int get() = movies.count { it.state == TraktMovieSyncState.FAILED }
    val needsIdentificationCount: Int
        get() = movies.count { it.state == TraktMovieSyncState.NEEDS_IDENTIFICATION }
}

class TraktSyncRepository(
    private val database: EsperDatabase,
    private val now: () -> Long = System::currentTimeMillis,
) {
    fun observeCompletedMovies(): Flow<TraktSyncOverview> =
        combine(
            database.movieDao().observeAll(),
            database.playbackStatusDao().observeAll(),
            database.episodeDao().observeAll(),
            database.syncRecordDao().observeAll(),
            database.preferenceDao().observeAll(),
        ) { movies, statuses, episodes, records, preferences ->
            val watchedByFile = statuses.associateBy { it.mediaFileId }
            val episodeFileIds = episodes.mapTo(hashSetOf(), Episode::mediaFileId)
            val accountId = preferences.firstOrNull {
                it.key == IntegrationSettingsRepository.TRAKT_ACCOUNT_ID
            }?.value
            val operation = accountId?.let(TraktHistorySync::operationForAccount)
            val traktRecords = records
                .filter { it.operation == operation && it.entityType == "movie" }
                .associateBy { it.entityId }
            val items = movies.mapNotNull { movie ->
                if (movie.mediaFileId in episodeFileIds) return@mapNotNull null
                val watched = watchedByFile[movie.mediaFileId] ?: return@mapNotNull null
                val watchedAt = TraktMovieCompletionRules.timestamp(watched, now())
                    ?: return@mapNotNull null
                val record = traktRecords[movie.mediaFileId.toString()]
                TraktMovieSyncItem(
                    movie = movie,
                    watchedAt = watchedAt,
                    state = TraktMovieSyncRules.state(record, movie.traktIdentifiers().isNotEmpty),
                )
            }
            TraktSyncOverview(
                movies = items.sortedBy { it.movie.title.lowercase() },
                lastSyncAt = accountId?.let { currentAccount ->
                    preferences.firstOrNull {
                        it.key == TraktHistorySync.lastSyncPreferenceKey(currentAccount)
                    }?.value?.toLongOrNull()
                },
            )
        }
}
