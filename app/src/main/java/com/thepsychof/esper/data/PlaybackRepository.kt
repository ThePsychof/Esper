package com.thepsychof.esper.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import androidx.room.withTransaction
import java.util.UUID

data class ContinueWatchingItem(
    val mediaFile: MediaFile,
    val status: PlaybackStatus,
)

data class EpisodePlaybackInfo(
    val showTitle: String,
    val episodeTitle: String?,
    val seasonNumber: Int?,
    val episodeNumber: Int,
    val additionalEpisodeNumbers: List<Int> = emptyList(),
)

data class PlaybackQueueItem(
    val mediaFile: MediaFile,
    val title: String,
    val subtitle: String? = null,
    val seasonNumber: Int? = null,
    val movie: Movie? = null,
    val episode: Episode? = null,
    val show: TvShow? = null,
    val status: PlaybackStatus? = null,
)

internal const val NETWORK_STREAM_FOLDER_URI = "esper://network-streams"

data class NetworkWatchSelection(
    val candidate: TmdbCandidate,
    val isMovie: Boolean,
    val seasonNumber: Int = 0,
    val episodeNumber: Int = 0,
)

class PlaybackRepository(private val database: EsperDatabase) {
    fun observeContinueWatching(): Flow<List<ContinueWatchingItem>> =
        combine(
            database.mediaFileDao().observeAvailable(),
            database.playbackStatusDao().observeAll(),
        ) { files, statuses ->
            val filesById = files.associateBy { it.id }
            statuses.mapNotNull { status ->
                val file = filesById[status.mediaFileId]
                if (!status.isWatched && status.positionMs > 0 &&
                    (status.durationMs <= 0 || status.positionMs < status.durationMs) && file != null
                ) {
                    ContinueWatchingItem(file, status)
                } else {
                    null
                }
            }.sortedByDescending { it.status.updatedAt }
        }

    suspend fun status(mediaFileId: Long): PlaybackStatus? =
        database.playbackStatusDao().findByMediaFileId(mediaFileId)

    suspend fun nextEpisode(mediaFileId: Long): MediaFile? {
        val episode = database.episodeDao().findNextAvailable(mediaFileId) ?: return null
        return database.mediaFileDao().findById(episode.mediaFileId)?.takeIf { it.isAvailable }
    }

    suspend fun previousEpisode(mediaFileId: Long): MediaFile? {
        val current = database.episodeDao().findByMediaFileId(mediaFileId) ?: return null
        val seasonNumbers = database.seasonDao().getAll().associate { it.id to it.seasonNumber }
        val availableFiles = database.mediaFileDao().getAvailable().associateBy { it.id }
        return database.episodeDao().getForShow(current.tvShowId)
            .asSequence()
            .filter { it.mediaFileId != mediaFileId && it.mediaFileId in availableFiles }
            .sortedWith(compareBy({ seasonNumbers[it.seasonId] ?: 0 }, { it.episodeNumber }))
            .lastOrNull { episode ->
                val currentSeason = seasonNumbers[current.seasonId] ?: 0
                val episodeSeason = seasonNumbers[episode.seasonId] ?: 0
                episodeSeason < currentSeason ||
                    (episodeSeason == currentSeason && episode.episodeNumber < current.episodeNumber)
            }
            ?.let { availableFiles[it.mediaFileId] }
    }

    suspend fun playbackQueue(mediaFileId: Long): List<PlaybackQueueItem> {
        val currentFile = database.mediaFileDao().findById(mediaFileId)
            ?.takeIf { it.isAvailable } ?: return emptyList()
        val files = database.mediaFileDao().getAvailable().associateBy { it.id }
        val statuses = database.playbackStatusDao().getAll().associateBy { it.mediaFileId }
        val currentEpisode = database.episodeDao().findByMediaFileId(mediaFileId)

        if (currentEpisode != null) {
            val show = database.tvShowDao().findById(currentEpisode.tvShowId)
                ?: return emptyList()
            val seasons = database.seasonDao().getForShow(show.id).associateBy { it.id }
            return database.episodeDao().getForShow(show.id)
                .asSequence()
                .mapNotNull { episode ->
                    val file = files[episode.mediaFileId] ?: return@mapNotNull null
                    val seasonNumber = episode.seasonId?.let { seasons[it]?.seasonNumber }
                    PlaybackQueueItem(
                        mediaFile = file,
                        title = show.title,
                        seasonNumber = seasonNumber,
                        subtitle = buildString {
                            append(
                                seasonEpisodeIdentifier(
                                    seasonNumber,
                                    episode.episodeNumber,
                                    episode.episodeNumbers().drop(1),
                                ),
                            )
                            episode.title?.takeIf(String::isNotBlank)?.let {
                                append(" · ")
                                append(it)
                            }
                        },
                        episode = episode,
                        show = show,
                        status = statuses[episode.mediaFileId],
                    )
                }
                .sortedWith(
                    compareBy(
                        { it.episode?.seasonId?.let { id -> seasons[id]?.seasonNumber } ?: 0 },
                        { it.episode?.episodeNumber ?: 0 },
                    ),
                )
                .toList()
        }

        val currentMovie = database.movieDao().findByMediaFileId(mediaFileId)
            ?: return listOf(
                PlaybackQueueItem(
                    mediaFile = currentFile,
                    title = currentFile.displayName.substringBeforeLast('.'),
                ),
            )
        return database.movieDao().getAll()
            .asSequence()
            .filter { it.mediaFileId == mediaFileId || files[it.mediaFileId]?.folderId == currentFile.folderId }
            .mapNotNull { movie ->
                val file = files[movie.mediaFileId] ?: return@mapNotNull null
                PlaybackQueueItem(
                    mediaFile = file,
                    title = movie.title,
                    subtitle = movie.year?.toString(),
                    movie = movie,
                    status = statuses[movie.mediaFileId],
                )
            }
            .sortedBy { it.title.lowercase() }
            .toList()
            .ifEmpty {
                listOf(
                    PlaybackQueueItem(
                        mediaFile = currentFile,
                        title = currentMovie.title,
                        subtitle = currentMovie.year?.toString(),
                        movie = currentMovie,
                        status = statuses[mediaFileId],
                    ),
                )
            }
    }

    suspend fun episodeInfo(mediaFileId: Long): EpisodePlaybackInfo? {
        val episode = database.episodeDao().findByMediaFileId(mediaFileId) ?: return null
        val show = database.tvShowDao().findById(episode.tvShowId) ?: return null
        val seasonNumber = episode.seasonId?.let { database.seasonDao().findById(it)?.seasonNumber }
        return EpisodePlaybackInfo(
            showTitle = show.title,
            episodeTitle = episode.title,
            seasonNumber = seasonNumber,
            episodeNumber = episode.episodeNumber,
            additionalEpisodeNumbers = episode.episodeNumbers().drop(1),
        )
    }

    suspend fun mediaTitle(mediaFileId: Long): String? {
        database.movieDao().findByMediaFileId(mediaFileId)?.title?.takeIf(String::isNotBlank)?.let {
            return it
        }

        val episode = database.episodeDao().findByMediaFileId(mediaFileId)
        if (episode != null) {
            database.tvShowDao().findById(episode.tvShowId)?.title?.takeIf(String::isNotBlank)?.let {
                return it
            }
        }
        return database.mediaFileDao().findById(mediaFileId)
            ?.displayName
            ?.substringBeforeLast('.')
            ?.takeIf(String::isNotBlank)
    }

    suspend fun recordNetworkWatch(selection: NetworkWatchSelection, watchedAtMs: Long) {
        val now = System.currentTimeMillis()
        val watchedAt = watchedAtMs.coerceIn(1L, now)
        val candidate = selection.candidate
        database.withTransaction {
            val folders = database.selectedFolderDao()
            val folderId = folders.findByTreeUri(NETWORK_STREAM_FOLDER_URI)?.id
                ?: folders.insert(
                    SelectedFolder(
                        treeUri = NETWORK_STREAM_FOLDER_URI,
                        displayName = "Network streams",
                        addedAt = now,
                    ),
                )
            val eventId = UUID.randomUUID().toString()
            val displayName = if (selection.isMovie) {
                candidate.title
            } else {
                "%s S%02dE%02d".format(candidate.title, selection.seasonNumber, selection.episodeNumber)
            }
            val mediaFileId = database.mediaFileDao().insert(
                MediaFile(
                    folderId = folderId,
                    contentUri = "esper-stream://$eventId",
                    displayName = displayName,
                    mimeType = null,
                    sizeBytes = 0,
                    lastModified = watchedAt,
                    lastSeenScanId = "network-stream",
                    isAvailable = false,
                    addedAt = now,
                    identificationLocked = true,
                ),
            )
            if (selection.isMovie) {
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
                        metadataUpdatedAt = now,
                    ),
                )
            } else {
                val showId = database.tvShowDao().upsert(
                    TvShow(
                        title = candidate.title,
                        normalizedTitle = "network-stream-tmdb-${candidate.id}",
                        tmdbId = candidate.id,
                        overview = candidate.overview,
                        posterPath = candidate.posterPath,
                        backdropPath = candidate.backdropPath,
                        firstAirDate = candidate.releaseDate,
                        metadataUpdatedAt = now,
                    ),
                )
                val seasonId = database.seasonDao().upsert(
                    Season(tvShowId = showId, seasonNumber = selection.seasonNumber),
                )
                database.episodeDao().insert(
                    Episode(
                        tvShowId = showId,
                        seasonId = seasonId,
                        mediaFileId = mediaFileId,
                        episodeNumber = selection.episodeNumber,
                        parseConfidence = 1f,
                    ),
                )
            }
            database.watchEventDao().upsert(
                WatchEvent(
                    eventId = eventId,
                    mediaFileId = mediaFileId,
                    watchedAtUtcMs = watchedAt,
                    createdAt = now,
                    source = "network",
                    episodeNumber = if (selection.isMovie) null else selection.episodeNumber,
                ),
            )
        }
    }

    suspend fun recordPendingWatch(
        title: String,
        isMovie: Boolean,
        year: Int?,
        seasonNumber: Int?,
        episodeNumber: Int?,
        watchedAtMs: Long,
        source: String,
    ) {
        val now = System.currentTimeMillis()
        val watchedAt = watchedAtMs.coerceIn(1L, now)
        val clean = title.trim().ifBlank { return }
        val id = UUID.nameUUIDFromBytes(
            "${clean.lowercase()}|$isMovie|$seasonNumber|$episodeNumber|$watchedAt".toByteArray(),
        ).toString()
        database.pendingWatchDao().insert(
            PendingWatch(
                id = id,
                title = clean,
                isMovie = isMovie,
                year = year,
                seasonNumber = seasonNumber,
                episodeNumber = episodeNumber,
                watchedAtUtcMs = watchedAt,
                createdAt = now,
                source = source,
            ),
        )
    }

    suspend fun mediaFile(mediaFileId: Long): MediaFile? =
        database.mediaFileDao().findById(mediaFileId)

    suspend fun saveProgress(mediaFileId: Long, positionMs: Long, durationMs: Long) {
        val dao = database.playbackStatusDao()
        val old = dao.findByMediaFileId(mediaFileId)
        if (old?.isWatched == true) return
        val status = WatchStatusRules.create(
            WatchState.ACTIVE,
            mediaFileId,
            positionMs,
            durationMs,
            System.currentTimeMillis(),
            old?.id ?: 0,
        ) ?: return
        dao.upsert(status)
    }

    suspend fun setState(
        mediaFileId: Long,
        state: WatchState,
        positionMs: Long = 0,
        durationMs: Long = 0,
    ) {
        val dao = database.playbackStatusDao()
        database.withTransaction {
            val old = dao.findByMediaFileId(mediaFileId)
            if (state == WatchState.NONE) {
                dao.deleteForMedia(mediaFileId)
                return@withTransaction
            }
            val now = System.currentTimeMillis()
            val status = WatchStatusRules.create(
                state,
                mediaFileId,
                positionMs,
                durationMs,
                now,
                old?.id ?: 0,
            ) ?: return@withTransaction
            dao.upsert(status)
            if (state == WatchState.FINISHED && old?.isWatched != true) {
                database.watchEventDao().upsert(
                    WatchEvent(
                        eventId = UUID.randomUUID().toString(),
                        mediaFileId = mediaFileId,
                        watchedAtUtcMs = now,
                        createdAt = now,
                        source = "manual",
                    ),
                )
            }
        }
    }

    suspend fun recordPlaybackEpisode(
        mediaFileId: Long,
        episodeNumber: Int,
        sessionId: String,
    ) {
        val eventId = playbackEpisodeEventId(sessionId, episodeNumber)
        val eventDao = database.watchEventDao()
        if (eventDao.find(eventId) != null) return
        val now = System.currentTimeMillis()
        eventDao.upsert(
            WatchEvent(
                eventId = eventId,
                mediaFileId = mediaFileId,
                watchedAtUtcMs = now,
                createdAt = now,
                source = "playback",
                episodeNumber = episodeNumber,
            ),
        )
    }

    suspend fun recordPlaybackCompletion(
        mediaFileId: Long,
        durationMs: Long,
        sessionId: String,
        episodeNumbers: List<Int> = emptyList(),
    ) {
        val now = System.currentTimeMillis()
        val statusDao = database.playbackStatusDao()
        database.withTransaction {
            val old = statusDao.findByMediaFileId(mediaFileId)
            val duration = durationMs.coerceAtLeast(0)
            val completedStatus = WatchStatusRules.create(
                WatchState.FINISHED,
                mediaFileId,
                duration,
                duration,
                now,
                old?.id ?: 0,
            )
            if (completedStatus != null) statusDao.upsert(completedStatus)
            val eventDao = database.watchEventDao()
            val combinedEpisodes = episodeNumbers.distinct()
            if (combinedEpisodes.size > 1) {
                combinedEpisodes.forEach { episodeNumber ->
                    val eventId = playbackEpisodeEventId(sessionId, episodeNumber)
                    if (eventDao.find(eventId) == null) {
                        eventDao.upsert(
                            WatchEvent(
                                eventId = eventId,
                                mediaFileId = mediaFileId,
                                watchedAtUtcMs = now,
                                createdAt = now,
                                source = "playback",
                                episodeNumber = episodeNumber,
                            ),
                        )
                    }
                }
            } else {
                eventDao.upsert(
                    WatchEvent(
                        eventId = sessionId,
                        mediaFileId = mediaFileId,
                        watchedAtUtcMs = now,
                        createdAt = now,
                        source = "playback",
                    ),
                )
            }
        }
    }
}

internal fun playbackEpisodeEventId(sessionId: String, episodeNumber: Int): String =
    "$sessionId:episode:$episodeNumber"
