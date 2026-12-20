package com.thepsychof.esper.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.thepsychof.esper.data.DatabaseProvider
import com.thepsychof.esper.data.FileMetadataIdentificationResult
import com.thepsychof.esper.data.HttpTmdbClient
import com.thepsychof.esper.data.MediaKind
import com.thepsychof.esper.data.MetadataRepository
import com.thepsychof.esper.data.NetworkWatchSelection
import com.thepsychof.esper.data.PendingWatch
import com.thepsychof.esper.data.PlaybackRepository
import com.thepsychof.esper.data.TmdbCandidate
import com.thepsychof.esper.data.TmdbReachability
import com.thepsychof.esper.data.TraktEventSyncState
import com.thepsychof.esper.data.TraktSyncRepository
import com.thepsychof.esper.data.TraktWatchEventItem
import com.thepsychof.esper.data.matchTmdbCandidate
import com.thepsychof.esper.data.traktIdentifiers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException

data class UnidentifiedRow(
    val key: String,
    val title: String,
    val subtitle: String?,
    val watchedAtUtcMs: Long?,
    val isMovie: Boolean,
    val pending: PendingWatch?,
    val library: TraktWatchEventItem?,
)

class UnidentifiedViewModel(application: Application) : AndroidViewModel(application) {
    private val database = DatabaseProvider.get(application)
    private val metadata = MetadataRepository(database)
    private val tmdb = HttpTmdbClient()
    private val playback = PlaybackRepository(database)
    private val sync = TraktSyncRepository(database)

    val rows: StateFlow<List<UnidentifiedRow>> = combine(
        database.pendingWatchDao().observeAll(),
        sync.observeWatchEvents(),
    ) { pending, overview ->
        val pendingRows = pending.map { p ->
            UnidentifiedRow(
                key = "pending:${p.id}",
                title = p.title,
                subtitle = pendingSubtitle(p),
                watchedAtUtcMs = p.watchedAtUtcMs,
                isMovie = p.isMovie,
                pending = p,
                library = null,
            )
        }
        val libraryRows = overview.events.filter { it.isUnidentifiedLibrary() }.map { item ->
            UnidentifiedRow(
                key = "event:${item.event.eventId}",
                title = item.title,
                subtitle = item.subtitle,
                watchedAtUtcMs = item.event.watchedAtUtcMs,
                isMovie = item.episode == null,
                pending = null,
                library = item,
            )
        }
        pendingRows + libraryRows
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _busy = MutableStateFlow<Set<String>>(emptySet())
    val busy: StateFlow<Set<String>> = _busy.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    fun consumeFeedback() {
        _message.value = null
        _error.value = null
    }

    private fun kindOf(isMovie: Boolean) = if (isMovie) MediaKind.MOVIE else MediaKind.TV_EPISODE

    private fun launchFor(row: UnidentifiedRow, needsTmdb: Boolean, block: suspend () -> String) {
        if (row.key in _busy.value) return
        _busy.update { it + row.key }
        _error.value = null
        _message.value = null
        viewModelScope.launch {
            try {
                if (needsTmdb && !TmdbReachability.pingNow(TmdbReachability.API_HOST)) {
                    throw IOException(UNREACHABLE)
                }
                _message.value = block()
            } catch (error: CancellationException) {
                throw error
            } catch (error: IOException) {
                _error.value = UNREACHABLE
            } catch (error: Exception) {
                _error.value = error.message ?: "Something went wrong."
            } finally {
                _busy.update { it - row.key }
            }
        }
    }

    fun retry(row: UnidentifiedRow) = launchFor(row, needsTmdb = true) {
        val pending = row.pending
        if (pending != null) {
            if (!pending.isMovie && (pending.seasonNumber == null || pending.episodeNumber == null)) {
                error("Add the season and episode with Edit first.")
            }
            val candidates = metadata.search(pending.title, pending.year, kindOf(pending.isMovie))
            val match = matchTmdbCandidate(pending.title, pending.year, candidates).candidate
                ?: error("No confident match for \"${pending.title}\". Try Edit or add a TMDB ID.")
            resolvePending(pending, match)
            "\"${match.title}\" identified."
        } else {
            val item = checkNotNull(row.library)
            when (metadata.retryFileIdentification(item.event.mediaFileId)) {
                FileMetadataIdentificationResult.IDENTIFIED -> "\"${row.title}\" identified."
                FileMetadataIdentificationResult.NO_CONFIDENT_MATCH ->
                    error("No confident match. Try Edit or add a TMDB ID.")
                FileMetadataIdentificationResult.NOT_CLASSIFIED ->
                    error("This title isn't classified as a movie or show.")
            }
        }
    }

    fun choose(
        row: UnidentifiedRow,
        candidate: TmdbCandidate,
        seasonNumber: Int?,
        episodeNumber: Int?,
        asMovie: Boolean,
    ) = launchFor(row, needsTmdb = false) {
        val pending = row.pending
        if (pending != null) {
            val updated = pending.copy(
                isMovie = asMovie,
                seasonNumber = seasonNumber ?: pending.seasonNumber,
                episodeNumber = episodeNumber ?: pending.episodeNumber,
            )
            if (!updated.isMovie && (updated.seasonNumber == null || updated.episodeNumber == null)) {
                error("Add the season and episode with Edit first.")
            }
            resolvePending(updated, candidate)
        } else {
            applyToLibrary(checkNotNull(row.library), candidate)
        }
        "\"${candidate.title}\" identified."
    }

    fun savePendingEdit(
        row: UnidentifiedRow,
        title: String,
        isMovie: Boolean,
        year: Int?,
        seasonNumber: Int?,
        episodeNumber: Int?,
    ) = launchFor(row, needsTmdb = false) {
        val pending = row.pending ?: error("Only saved watches can be edited this way.")
        database.pendingWatchDao().update(
            pending.copy(
                title = title,
                isMovie = isMovie,
                year = year,
                seasonNumber = if (isMovie) null else seasonNumber,
                episodeNumber = if (isMovie) null else episodeNumber,
            ),
        )
        "Saved."
    }

    fun delete(row: UnidentifiedRow) = launchFor(row, needsTmdb = false) {
        val pending = row.pending
        if (pending != null) {
            database.pendingWatchDao().delete(pending.id)
        } else {
            sync.deleteWatchEvent(checkNotNull(row.library).event.eventId)
        }
        "Removed."
    }

    suspend fun searchCandidates(query: String, year: Int?, isMovie: Boolean): List<TmdbCandidate> {
        if (!TmdbReachability.pingNow(TmdbReachability.API_HOST)) throw IOException(UNREACHABLE)
        return metadata.search(query, year, kindOf(isMovie))
    }

    suspend fun lookupTmdbId(id: Int, isMovie: Boolean): TmdbCandidate? {
        if (!TmdbReachability.pingNow(TmdbReachability.API_HOST)) throw IOException(UNREACHABLE)
        return try {
            tmdb.details(id, kindOf(isMovie))
        } catch (error: IllegalStateException) {
            null
        }
    }

    private suspend fun resolvePending(pending: PendingWatch, candidate: TmdbCandidate) {
        database.withTransaction {
            playback.recordNetworkWatch(
                NetworkWatchSelection(
                    candidate = candidate,
                    isMovie = pending.isMovie,
                    seasonNumber = pending.seasonNumber ?: 0,
                    episodeNumber = pending.episodeNumber ?: 0,
                ),
                pending.watchedAtUtcMs,
            )
            database.pendingWatchDao().delete(pending.id)
        }
    }

    private suspend fun applyToLibrary(item: TraktWatchEventItem, candidate: TmdbCandidate) {
        val movie = item.movie
        val show = item.show
        when {
            movie != null -> {
                if (!metadata.identifyUnmatchedMovie(movie.id, candidate)) {
                    error("This title was already identified.")
                }
            }
            show != null -> {
                if (!metadata.identifyUnmatchedShow(show.id, candidate)) {
                    error("This show was already identified.")
                }
                try {
                    metadata.refreshEpisodeMetadata(show.id)
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    // Episode details can load on the next refresh.
                }
            }
            else -> error("This viewing's media is no longer available.")
        }
    }

    private fun pendingSubtitle(pending: PendingWatch): String? = when {
        pending.isMovie -> pending.year?.toString()
        pending.seasonNumber != null && pending.episodeNumber != null ->
            "S%02dE%02d".format(pending.seasonNumber, pending.episodeNumber)
        else -> "Season and episode needed"
    }

    private fun TraktWatchEventItem.isUnidentifiedLibrary(): Boolean =
        state == TraktEventSyncState.NEEDS_IDENTIFICATION && (
            (movie != null && !movie.traktIdentifiers().isNotEmpty) ||
                (episode != null && show != null && show.tmdbId == null)
            )

    private companion object {
        const val UNREACHABLE = "TMDB isn't reachable right now. Check your connection or VPN and try again."
    }
}