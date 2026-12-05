package com.thepsychof.esper.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.util.Locale
import java.util.UUID

data class BrowseEntry(
    val file: MediaFile,
    val movie: Movie?,
    val episode: Episode?,
    val show: TvShow?,
    val season: Season?,
    val status: PlaybackStatus?,
) {
    val isUnknown: Boolean get() = movie == null && episode == null
}

internal fun localEpisodesByShow(entries: List<BrowseEntry>): Map<Long, List<BrowseEntry>> =
    entries.mapNotNull { entry ->
        if (entry.episode == null || !entry.file.isAvailable) null
        else entry.show?.id?.let { it to entry }
    }.groupBy({ it.first }, { it.second })

class BrowseRepository(private val database: EsperDatabase) {
    private data class Snapshot(
        val files: List<MediaFile>,
        val movies: List<Movie>,
        val shows: List<TvShow>,
        val seasons: List<Season>,
        val episodes: List<Episode>,
    )

    fun observeEntries(): Flow<List<BrowseEntry>> {
        val snapshot = combine(
            database.mediaFileDao().observeAvailable(),
            database.movieDao().observeAll(),
            database.tvShowDao().observeAll(),
            database.seasonDao().observeAll(),
            database.episodeDao().observeAll(),
        ) { files, movies, shows, seasons, episodes ->
            Snapshot(files, movies, shows, seasons, episodes)
        }
        return combine(snapshot, database.playbackStatusDao().observeAll()) { current, statuses ->
            val moviesByFile = current.movies.associateBy { it.mediaFileId }
            val episodesByFile = current.episodes.associateBy { it.mediaFileId }
            val showsById = current.shows.associateBy { it.id }
            val seasonsById = current.seasons.associateBy { it.id }
            val statusesByFile = statuses.associateBy { it.mediaFileId }
            current.files.map { file ->
                val episode = episodesByFile[file.id]
                BrowseEntry(
                    file,
                    moviesByFile[file.id],
                    episode,
                    episode?.let { showsById[it.tvShowId] },
                    episode?.seasonId?.let(seasonsById::get),
                    statusesByFile[file.id],
                )
            }
        }
    }

    suspend fun identifyFromFilename() = database.withTransaction {
        val movies = database.movieDao()
        val episodes = database.episodeDao()
        val shows = database.tvShowDao()
        val seasons = database.seasonDao()
        database.mediaFileDao().getAvailable().forEach { file ->
            if (movies.findByMediaFileId(file.id) != null || episodes.findByMediaFileId(file.id) != null) return@forEach
            val parsed = FilenameParser.parse(file.displayName)
            when (parsed.kind) {
                MediaKind.MOVIE -> movies.upsert(
                    Movie(
                        mediaFileId = file.id,
                        title = parsed.title.orEmpty(),
                        year = parsed.year,
                        parseConfidence = parsed.confidence,
                    ),
                )
                MediaKind.TV_EPISODE -> {
                    val title = parsed.title.orEmpty()
                    val showId = shows.upsert(
                        TvShow(title = title, normalizedTitle = title.trim().lowercase(Locale.ROOT)),
                    )
                    val seasonNumber = parsed.season ?: return@forEach
                    val seasonId = seasons.upsert(Season(tvShowId = showId, seasonNumber = seasonNumber))
                    episodes.upsert(
                        Episode(
                            tvShowId = showId,
                            seasonId = seasonId,
                            mediaFileId = file.id,
                            episodeNumber = parsed.episode ?: return@forEach,
                            parseConfidence = parsed.confidence,
                        ),
                    )
                }
                MediaKind.UNKNOWN -> Unit
            }
        }
    }

    suspend fun setFileStates(mediaFileIds: Collection<Long>, state: WatchState) {
        val statuses = database.playbackStatusDao()
        database.withTransaction {
            mediaFileIds.distinct().forEach { fileId ->
                val old = statuses.findByMediaFileId(fileId)
                if (state == WatchState.NONE) {
                    statuses.deleteForMedia(fileId)
                } else {
                    val now = System.currentTimeMillis()
                    val status = WatchStatusRules.create(
                        state,
                        fileId,
                        old?.positionMs ?: 0,
                        old?.durationMs ?: 0,
                        now,
                        old?.id ?: 0,
                    )
                    if (status != null) statuses.upsert(status)
                    if (state == WatchState.FINISHED && old?.isWatched != true) {
                        database.watchEventDao().upsert(
                            WatchEvent(
                                eventId = UUID.randomUUID().toString(),
                                mediaFileId = fileId,
                                watchedAtUtcMs = now,
                                createdAt = now,
                                source = "manual",
                            ),
                        )
                    }
                }
            }
        }
    }

    suspend fun setAllMovies(state: WatchState) {
        val availableIds = database.mediaFileDao().getAvailable().mapTo(hashSetOf()) { it.id }
        setFileStates(database.movieDao().getAll().map { it.mediaFileId }.filter(availableIds::contains), state)
    }

    suspend fun setAllEpisodes(state: WatchState) {
        val availableIds = database.mediaFileDao().getAvailable().mapTo(hashSetOf()) { it.id }
        setFileStates(database.episodeDao().getAll().map { it.mediaFileId }.filter(availableIds::contains), state)
    }

    suspend fun setShowState(showId: Long, state: WatchState) {
        val availableIds = database.mediaFileDao().getAvailable().mapTo(hashSetOf()) { it.id }
        setFileStates(
            database.episodeDao().getForShow(showId).map { it.mediaFileId }.filter(availableIds::contains),
            state,
        )
    }

    suspend fun setSeasonState(seasonId: Long, state: WatchState) {
        val availableIds = database.mediaFileDao().getAvailable().mapTo(hashSetOf()) { it.id }
        setFileStates(
            database.episodeDao().getForSeason(seasonId).map { it.mediaFileId }.filter(availableIds::contains),
            state,
        )
    }

    suspend fun setEpisodeState(episodeId: Long, state: WatchState) {
        val episode = database.episodeDao().findById(episodeId) ?: return
        setFileStates(listOf(episode.mediaFileId), state)
    }
}
