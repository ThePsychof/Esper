package com.thepsychof.esper.data

import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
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

data class ManualMediaIdentification(
    val kind: MediaKind,
    val title: String,
    val year: Int? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val additionalEpisodeNumbers: List<Int> = emptyList(),
)

internal fun ManualMediaIdentification.validated(): ManualMediaIdentification {
    val normalizedTitle = title.trim()
    return when (kind) {
        MediaKind.MOVIE -> {
            require(normalizedTitle.isNotEmpty()) { "Enter a movie title." }
            require(year == null || year > 0) { "Enter a valid release year." }
            copy(
                title = normalizedTitle,
                seasonNumber = null,
                episodeNumber = null,
                additionalEpisodeNumbers = emptyList(),
            )
        }
        MediaKind.TV_EPISODE -> {
            require(normalizedTitle.isNotEmpty()) { "Enter a TV show title." }
            require(seasonNumber != null && seasonNumber >= 0) { "Enter a valid season number." }
            require(episodeNumber != null && episodeNumber > 0) { "Enter a valid episode number." }
            require(additionalEpisodeNumbers.all { it > 0 }) { "Enter valid additional episode numbers." }
            copy(
                title = normalizedTitle,
                year = null,
                additionalEpisodeNumbers = additionalEpisodeNumbers
                    .filter { it != episodeNumber }
                    .distinct(),
            )
        }
        MediaKind.UNKNOWN -> copy(
            title = normalizedTitle,
            year = null,
            seasonNumber = null,
            episodeNumber = null,
            additionalEpisodeNumbers = emptyList(),
        )
    }
}

internal fun localEpisodesByShow(entries: List<BrowseEntry>): Map<Long, List<BrowseEntry>> =
    entries.mapNotNull { entry ->
        if (entry.episode == null || !entry.file.isAvailable) null
        else entry.show?.id?.let { it to entry }
    }.groupBy({ it.first }, { it.second })

/** NAS files whose title is already covered by a phone file or an older NAS file. */
internal fun redundantNasIds(
    files: List<MediaFile>,
    movies: List<Movie>,
    episodes: List<Episode>,
): Set<Long> {
    val keys = HashMap<Long, String>()
    movies.forEach { keys[it.mediaFileId] = "m:" + (it.tmdbId ?: "${it.title.lowercase()}|${it.year}") }
    episodes.forEach { keys[it.mediaFileId] = "e:${it.tvShowId}|${it.seasonId}|${it.episodeNumber}" }
    return files.filter { it.id in keys }
        .groupBy { keys.getValue(it.id) }
        .values
        .flatMapTo(hashSetOf()) { copies ->
            val keep = copies.minWith(
                compareBy<MediaFile>({ isNasUri(it.contentUri) }, { it.addedAt }, { it.id }),
            )
            copies.filter { it.id != keep.id && isNasUri(it.contentUri) }.map { it.id }
        }
}

internal fun List<BrowseEntry>.preferPhoneCopies(): List<BrowseEntry> {
    val hidden = redundantNasIds(map { it.file }, mapNotNull { it.movie }, mapNotNull { it.episode })
    return if (hidden.isEmpty()) this else filterNot { it.file.id in hidden }
}

class BrowseRepository(private val database: EsperDatabase) {
    /** Marking watched uses one copy per title; clearing reaches every copy. */
    private suspend fun primaryAvailableIds(state: WatchState): Set<Long> {
        val files = database.mediaFileDao().getAvailable()
        val ids = files.mapTo(hashSetOf()) { it.id }
        if (state != WatchState.NONE) {
            ids.removeAll(
                redundantNasIds(files, database.movieDao().getAll(), database.episodeDao().getAll()),
            )
        }
        return ids
    }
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
        for (file in database.mediaFileDao().getAvailable()) identifyFromFilename(file)
    }

    suspend fun identifyFileFromFilename(mediaFileId: Long) = database.withTransaction {
        val file = database.mediaFileDao().findById(mediaFileId)
            ?: throw IllegalArgumentException("Media file no longer exists.")
        require(file.isAvailable) { "Media file is no longer available." }
        identifyFromFilename(file, force = true)
    }

    suspend fun saveManualIdentification(mediaFileId: Long, identification: ManualMediaIdentification) {
        val validated = identification.validated()
        database.withTransaction {
            val file = database.mediaFileDao().findById(mediaFileId)
                ?: throw IllegalArgumentException("Media file no longer exists.")
            require(file.isAvailable) { "Media file is no longer available." }
            val title = validated.title
            when (validated.kind) {
                MediaKind.MOVIE -> {
                    database.episodeDao().findByMediaFileId(mediaFileId)?.let {
                        database.episodeDao().delete(it.id)
                    }
                    val movieDao = database.movieDao()
                    val existing = movieDao.findByMediaFileId(mediaFileId)
                    val unchanged = existing?.let {
                        it.title == title && it.year == validated.year
                    } == true
                    movieDao.upsert(
                        Movie(
                            id = existing?.id ?: 0,
                            mediaFileId = mediaFileId,
                            title = title,
                            year = validated.year,
                            parseConfidence = 1f,
                            tmdbId = existing?.tmdbId.takeIf { unchanged },
                            overview = existing?.overview.takeIf { unchanged },
                            posterPath = existing?.posterPath.takeIf { unchanged },
                            backdropPath = existing?.backdropPath.takeIf { unchanged },
                            releaseDate = existing?.releaseDate.takeIf { unchanged },
                            metadataUpdatedAt = existing?.metadataUpdatedAt.takeIf { unchanged },
                            imdbId = existing?.imdbId.takeIf { unchanged },
                            traktId = existing?.traktId.takeIf { unchanged },
                        ),
                    )
                }
                MediaKind.TV_EPISODE -> {
                    val seasonNumber = requireNotNull(validated.seasonNumber)
                    val episodeNumber = requireNotNull(validated.episodeNumber)
                    database.movieDao().findByMediaFileId(mediaFileId)?.let {
                        database.movieDao().delete(it.id)
                    }
                    val showDao = database.tvShowDao()
                    val normalizedTitle = title.trim().lowercase(Locale.ROOT)
                    val titleKey = title.lowercase(Locale.ROOT).filter(Char::isLetterOrDigit)
                    val showId = showDao.getAll()
                        .filter {
                            it.normalizedTitle == normalizedTitle ||
                                (titleKey.isNotEmpty() &&
                                    it.title.lowercase(Locale.ROOT).filter(Char::isLetterOrDigit) == titleKey)
                        }
                        .maxByOrNull { if (it.tmdbId != null) 1 else 0 }
                        ?.id
                        ?: showDao.insert(TvShow(title = title, normalizedTitle = normalizedTitle))
                    val seasonDao = database.seasonDao()
                    val seasonId = seasonDao.upsert(Season(tvShowId = showId, seasonNumber = seasonNumber))
                    val existing = database.episodeDao().findByMediaFileId(mediaFileId)
                    val sameEpisode = existing?.let {
                        it.tvShowId == showId && it.seasonId == seasonId && it.episodeNumber == episodeNumber
                    } == true
                    database.episodeDao().upsert(
                        Episode(
                            id = existing?.id ?: 0,
                            tvShowId = showId,
                            seasonId = seasonId,
                            mediaFileId = mediaFileId,
                            episodeNumber = episodeNumber,
                            title = existing?.title.takeIf { sameEpisode },
                            parseConfidence = 1f,
                            stillPath = existing?.stillPath.takeIf { sameEpisode },
                            additionalEpisodeNumbers = validated.additionalEpisodeNumbers
                                .takeIf { it.isNotEmpty() }
                                ?.joinToString(","),
                        ),
                    )
                }
                MediaKind.UNKNOWN -> {
                    database.movieDao().findByMediaFileId(mediaFileId)?.let {
                        database.movieDao().delete(it.id)
                    }
                    database.episodeDao().findByMediaFileId(mediaFileId)?.let {
                        database.episodeDao().delete(it.id)
                    }
                }
            }
            database.mediaFileDao().upsertAll(listOf(file.copy(identificationLocked = true)))
        }
        if (validated.kind != MediaKind.UNKNOWN) {
            try {
                withTimeoutOrNull(8_000) {
                    MetadataRepository(database).retryFileIdentification(mediaFileId)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // Offline: the name is saved and the next library identification matches it.
            }
        }
    }

    private suspend fun identifyFromFilename(file: MediaFile, force: Boolean = false) {
        if (file.identificationLocked) return
        val movies = database.movieDao()
        val episodes = database.episodeDao()
        val shows = database.tvShowDao()
        val seasons = database.seasonDao()
        val existingMovie = movies.findByMediaFileId(file.id)
        val existingEpisode = episodes.findByMediaFileId(file.id)
        val parsed = FilenameParser.parse(file.displayName)
        if (parsed.kind == MediaKind.UNKNOWN) return
        if (!force && existingMovie != null) return
        if (force) {
            when (parsed.kind) {
                MediaKind.MOVIE -> existingEpisode?.let { episodes.delete(it.id) }
                MediaKind.TV_EPISODE -> existingMovie?.let { movies.delete(it.id) }
                MediaKind.UNKNOWN -> return
            }
        }
        when (parsed.kind) {
            MediaKind.MOVIE -> {
                val sameIdentity = existingMovie?.let {
                    it.title == parsed.title && it.year == parsed.year
                } == true
                movies.upsert(
                    Movie(
                        id = existingMovie?.id ?: 0,
                        mediaFileId = file.id,
                        title = parsed.title.orEmpty(),
                        year = parsed.year,
                        parseConfidence = parsed.confidence,
                        tmdbId = existingMovie?.tmdbId.takeIf { sameIdentity },
                        overview = existingMovie?.overview.takeIf { sameIdentity },
                        posterPath = existingMovie?.posterPath.takeIf { sameIdentity },
                        backdropPath = existingMovie?.backdropPath.takeIf { sameIdentity },
                        releaseDate = existingMovie?.releaseDate.takeIf { sameIdentity },
                        metadataUpdatedAt = existingMovie?.metadataUpdatedAt.takeIf { sameIdentity },
                        imdbId = existingMovie?.imdbId.takeIf { sameIdentity },
                        traktId = existingMovie?.traktId.takeIf { sameIdentity },
                    ),
                )
            }
            MediaKind.TV_EPISODE -> {
                if (existingEpisode != null) {
                    if (force) {
                        val title = parsed.title.orEmpty()
                        val normalizedTitle = title.trim().lowercase(Locale.ROOT)
                        val showId = shows.findByNormalizedTitle(normalizedTitle)?.id
                            ?: shows.insert(TvShow(title = title, normalizedTitle = normalizedTitle))
                        val seasonNumber = parsed.season ?: return
                        val seasonId = seasons.upsert(Season(tvShowId = showId, seasonNumber = seasonNumber))
                        val episodeNumber = parsed.episode ?: return
                        val sameIdentity = existingEpisode.tvShowId == showId &&
                            existingEpisode.seasonId == seasonId &&
                            existingEpisode.episodeNumber == episodeNumber
                        episodes.upsert(
                            existingEpisode.copy(
                                tvShowId = showId,
                                seasonId = seasonId,
                                episodeNumber = episodeNumber,
                                title = existingEpisode.title.takeIf { sameIdentity },
                                stillPath = existingEpisode.stillPath.takeIf { sameIdentity },
                                parseConfidence = parsed.confidence,
                                additionalEpisodeNumbers = parsed.additionalEpisodes
                                    .takeIf { it.isNotEmpty() }
                                    ?.joinToString(","),
                            ),
                        )
                        return
                    }
                    episodes.upsert(
                        existingEpisode.copy(
                            additionalEpisodeNumbers = parsed.additionalEpisodes
                                .takeIf { it.isNotEmpty() }
                                ?.joinToString(","),
                        ),
                    )
                    return
                }
                val title = parsed.title.orEmpty()
                val normalizedTitle = title.trim().lowercase(Locale.ROOT)
                val showId = if (force) {
                    shows.findByNormalizedTitle(normalizedTitle)?.id
                        ?: shows.insert(TvShow(title = title, normalizedTitle = normalizedTitle))
                } else {
                    shows.findByNormalizedTitle(normalizedTitle)?.id
                        ?: shows.insert(TvShow(title = title, normalizedTitle = normalizedTitle))
                }
                val seasonNumber = parsed.season ?: return
                val seasonId = seasons.upsert(Season(tvShowId = showId, seasonNumber = seasonNumber))
                episodes.upsert(
                    Episode(
                        tvShowId = showId,
                        seasonId = seasonId,
                        mediaFileId = file.id,
                        episodeNumber = parsed.episode ?: return,
                        parseConfidence = parsed.confidence,
                        additionalEpisodeNumbers = parsed.additionalEpisodes
                            .takeIf { it.isNotEmpty() }
                            ?.joinToString(","),
                    ),
                )
            }
            MediaKind.UNKNOWN -> Unit
        }
    }

    suspend fun clearMatch(entry: BrowseEntry) = database.withTransaction {
        val parsed = FilenameParser.parse(entry.file.displayName)
        entry.movie?.let { movie ->
            database.movieDao().update(
                movie.copy(
                    title = parsed.title ?: movie.title,
                    year = parsed.year,
                    tmdbId = null,
                    overview = null,
                    posterPath = null,
                    backdropPath = null,
                    releaseDate = null,
                    metadataUpdatedAt = null,
                    imdbId = null,
                    traktId = null,
                ),
            )
        }
        entry.show?.let { show ->
            database.tvShowDao().update(
                show.copy(
                    title = parsed.title ?: show.title,
                    tmdbId = null,
                    overview = null,
                    posterPath = null,
                    backdropPath = null,
                    firstAirDate = null,
                    metadataUpdatedAt = null,
                ),
            )
            database.episodeDao().getForShow(show.id).forEach { episode ->
                database.episodeDao().update(episode.copy(title = null, stillPath = null))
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
        val availableIds = primaryAvailableIds(state)
        setFileStates(database.movieDao().getAll().map { it.mediaFileId }.filter(availableIds::contains), state)
    }

    suspend fun setAllEpisodes(state: WatchState) {
        val availableIds = primaryAvailableIds(state)
        setFileStates(database.episodeDao().getAll().map { it.mediaFileId }.filter(availableIds::contains), state)
    }

    suspend fun setShowState(showId: Long, state: WatchState) {
        val availableIds = primaryAvailableIds(state)
        setFileStates(
            database.episodeDao().getForShow(showId).map { it.mediaFileId }.filter(availableIds::contains),
            state,
        )
    }

    suspend fun setSeasonState(seasonId: Long, state: WatchState) {
        val availableIds = primaryAvailableIds(state)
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
