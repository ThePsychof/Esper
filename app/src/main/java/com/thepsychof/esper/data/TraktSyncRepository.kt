package com.thepsychof.esper.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

enum class TraktEventSyncState {
    PENDING,
    SYNCED,
    FAILED,
    NEEDS_IDENTIFICATION,
    NEEDS_TIMESTAMP;

    val canSelectForSync: Boolean
        get() = this == PENDING || this == SYNCED || this == FAILED
}

typealias TraktMovieSyncState = TraktEventSyncState

object TraktMovieSyncRules {
    fun state(
        record: SyncRecord?,
        hasIdentifier: Boolean,
        hasTimestamp: Boolean = true,
    ): TraktEventSyncState {
        if (!hasTimestamp) return TraktEventSyncState.NEEDS_TIMESTAMP
        if (!hasIdentifier) return TraktEventSyncState.NEEDS_IDENTIFICATION
        if (record?.state == "succeeded") return TraktEventSyncState.SYNCED
        return if (record?.state == "failed") {
            TraktEventSyncState.FAILED
        } else {
            TraktEventSyncState.PENDING
        }
    }
}

object TraktMovieCompletionRules {
    fun timestamp(status: PlaybackStatus?, now: Long): Long? =
        status?.takeIf { it.isWatched && it.updatedAt in 1..now }?.updatedAt
}

data class TraktWatchEventItem(
    val event: WatchEvent,
    val title: String,
    val subtitle: String?,
    val movie: Movie?,
    val episode: Episode?,
    val show: TvShow?,
    val state: TraktEventSyncState,
    val partial: Boolean = false,
    val flags: List<ProviderFlag> = emptyList(),
)

data class TraktSyncOverview(
    val events: List<TraktWatchEventItem>,
    val lastSyncAt: Long?,
    val enabledProviderNames: List<String> = emptyList(),
) {
    val partialCount: Int get() = events.count { it.partial }
    val syncedCount: Int get() = events.count { it.state == TraktEventSyncState.SYNCED }
    val pendingCount: Int get() = events.count { it.state == TraktEventSyncState.PENDING }
    val failedCount: Int get() = events.count { it.state == TraktEventSyncState.FAILED }
    val needsIdentificationCount: Int
        get() = events.count { it.state == TraktEventSyncState.NEEDS_IDENTIFICATION }
    val needsTimestampCount: Int
        get() = events.count { it.state == TraktEventSyncState.NEEDS_TIMESTAMP }
}

class TraktSyncRepository(
    private val database: EsperDatabase,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private data class MediaSnapshot(
        val movies: List<Movie>,
        val shows: List<TvShow>,
        val seasons: List<Season>,
        val episodes: List<Episode>,
    )

    fun observeWatchEvents(): Flow<TraktSyncOverview> {
        val media = combine(
            database.movieDao().observeAll(),
            database.tvShowDao().observeAll(),
            database.seasonDao().observeAll(),
            database.episodeDao().observeAll(),
        ) { movies, shows, seasons, episodes ->
            MediaSnapshot(movies, shows, seasons, episodes)
        }
        return combine(
            database.watchEventDao().observeAll(),
            media,
            database.syncRecordDao().observeAll(),
            database.preferenceDao().observeAll(),
        ) { events, snapshot, records, preferences ->
            val moviesByFile = snapshot.movies.associateBy { it.mediaFileId }
            val episodesByFile = snapshot.episodes.associateBy { it.mediaFileId }
            val showsById = snapshot.shows.associateBy { it.id }
            val seasonsById = snapshot.seasons.associateBy { it.id }
            val enabled = AggregateSyncRules.enabled(preferences)
            val recordsByEvent = records
                .filter { it.entityType == TraktHistorySync.WATCH_EVENT_ENTITY }
                .groupBy { it.entityId }
            val currentTime = now()
            val items = events.map { event ->
                val episode = episodesByFile[event.mediaFileId]
                val show = episode?.let { showsById[it.tvShowId] }
                val movie = if (episode == null) moviesByFile[event.mediaFileId] else null
                val seasonNumber = episode?.seasonId?.let { seasonsById[it]?.seasonNumber }
                val title = when {
                    movie != null -> movie.title
                    show != null -> show.title
                    else -> "Unavailable media · ${event.mediaFileId}"
                }
                val eventEpisodeNumber = episode?.let { event.episodeNumberOr(it.episodeNumber) }
                val subtitle = when {
                    movie != null -> movie.year?.toString()
                    episode != null && eventEpisodeNumber != null -> buildString {
                        if (seasonNumber != null) {
                            append("S")
                            append(seasonNumber.toString().padStart(2, '0'))
                        }
                        append("E")
                        append(eventEpisodeNumber.toString().padStart(2, '0'))
                        episode.title?.takeIf {
                            it.isNotBlank() && eventEpisodeNumber == episode.episodeNumber
                        }?.let {
                            append(" · ")
                            append(it)
                        }
                    }
                    else -> null
                }
                val hasIdentifier = when {
                    movie != null -> movie.traktIdentifiers().let { it.tmdbId != null || it.imdbId != null }
                    episode != null -> show?.tmdbId?.let { it > 0 } == true &&
                        seasonNumber != null && seasonNumber >= 0 && (eventEpisodeNumber ?: 0) > 0
                    else -> false
                }
                val flags = AggregateSyncRules.flagsFor(
                    event.eventId,
                    enabled,
                    recordsByEvent[event.eventId].orEmpty(),
                )
                val aggregate = AggregateSyncRules.state(
                    flags,
                    hasIdentifier,
                    event.watchedAtUtcMs?.let { it in 1..currentTime } == true,
                )
                TraktWatchEventItem(
                    event = event,
                    title = title,
                    subtitle = subtitle,
                    movie = movie,
                    episode = episode,
                    show = show,
                    state = when (aggregate) {
                        ViewingSyncState.PENDING, ViewingSyncState.PARTIAL -> TraktEventSyncState.PENDING
                        ViewingSyncState.SYNCED -> TraktEventSyncState.SYNCED
                        ViewingSyncState.FAILED -> TraktEventSyncState.FAILED
                        ViewingSyncState.NEEDS_IDENTIFICATION -> TraktEventSyncState.NEEDS_IDENTIFICATION
                        ViewingSyncState.NEEDS_TIMESTAMP -> TraktEventSyncState.NEEDS_TIMESTAMP
                    },
                    partial = aggregate == ViewingSyncState.PARTIAL,
                    flags = flags,
                )
            }
            TraktSyncOverview(
                events = items.sortedByDescending {
                    it.event.watchedAtUtcMs ?: it.event.createdAt
                },
                lastSyncAt = enabled.mapNotNull { provider ->
                    preferences.firstOrNull {
                        it.key == SyncKeys.lastSync(provider.info.id, provider.accountId)
                    }?.value?.toLongOrNull()
                }.maxOrNull(),
                enabledProviderNames = enabled.map { it.info.name },
            )
        }
    }

    suspend fun deleteWatchEvent(eventId: String): Boolean = database.withTransaction {
        val deleted = database.watchEventDao().delete(eventId)
        if (deleted == 0) return@withTransaction false
        database.syncRecordDao().deleteForEntity(TraktHistorySync.WATCH_EVENT_ENTITY, eventId)
        true
    }
}
