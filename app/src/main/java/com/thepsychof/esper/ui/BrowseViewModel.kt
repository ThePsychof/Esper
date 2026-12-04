package com.thepsychof.esper.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.thepsychof.esper.data.BrowseEntry
import com.thepsychof.esper.data.BrowseRepository
import com.thepsychof.esper.data.DatabaseProvider
import com.thepsychof.esper.data.MediaKind
import com.thepsychof.esper.data.MetadataRepository
import com.thepsychof.esper.data.FilenameParser
import com.thepsychof.esper.data.TmdbCandidate
import com.thepsychof.esper.data.WatchState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex

class BrowseViewModel(application: Application) : AndroidViewModel(application) {
    private val database = DatabaseProvider.get(application)
    private val repository = BrowseRepository(database)
    private val metadata = MetadataRepository(database)
    val entries: StateFlow<List<BrowseEntry>> = repository.observeEntries().stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyList(),
    )
    private val _candidates = MutableStateFlow<Map<String, List<TmdbCandidate>>>(emptyMap())
    val candidates = _candidates.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()
    private val _loadingKey = MutableStateFlow<String?>(null)
    val loadingKey = _loadingKey.asStateFlow()
    private val refreshMutex = Mutex()
    private val _refreshing = MutableStateFlow(false)
    val refreshing = _refreshing.asStateFlow()
    private val _refreshError = MutableStateFlow<String?>(null)
    val refreshError = _refreshError.asStateFlow()

    init {
        viewModelScope.launch { repository.identifyFromFilename() }
    }

    fun refresh() = viewModelScope.launch {
        if (!refreshMutex.tryLock()) return@launch
        _refreshing.value = true
        _refreshError.value = null
        try {
            repository.identifyFromFilename()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            _refreshError.value = error.message ?: "Could not refresh local media."
        } finally {
            _refreshing.value = false
            refreshMutex.unlock()
        }
    }

    fun search(entry: BrowseEntry) = search(entry, null)

    fun search(entry: BrowseEntry, queryOverride: String?) = viewModelScope.launch {
        val isMovie = entry.movie != null
        val isShow = entry.show != null
        val parsed = FilenameParser.parse(entry.file.displayName)
        val key = when {
            isMovie -> "movie:${entry.movie!!.id}"
            isShow -> "show:${entry.show!!.id}"
            else -> "file:${entry.file.id}"
        }
        val title = queryOverride?.trim() ?: when {
            isMovie -> entry.movie!!.title
            isShow -> entry.show!!.title
            else -> parsed.title ?: entry.file.displayName.substringBeforeLast('.')
        }
        val year = if (isMovie) entry.movie!!.year else parsed.year
        val kind = if (isShow) MediaKind.TV_EPISODE else MediaKind.MOVIE
        _error.value = null
        _loadingKey.value = key
        _candidates.value = _candidates.value - key
        runCatching {
            metadata.search(
                title,
                year,
                kind,
            )
        }.onSuccess { _candidates.value = _candidates.value + (key to it) }
            .onFailure { _error.value = it.message ?: "Metadata lookup failed." }
        _loadingKey.value = null
    }

    fun choose(entry: BrowseEntry, candidate: TmdbCandidate) = viewModelScope.launch {
        if (entry.movie != null) metadata.identifyMovie(entry.movie.id, candidate)
        else if (entry.show != null) {
            metadata.identifyShow(entry.show.id, candidate)
            try {
                metadata.refreshEpisodeStills(entry.show.id)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _error.value = "Show matched, but episode artwork could not be loaded: " +
                    (error.message ?: "TMDB request failed.")
            }
        }
        else metadata.identifyUnknownMovie(entry.file.id, candidate)
        val key = when {
            entry.movie != null -> "movie:${entry.movie.id}"
            entry.show != null -> "show:${entry.show.id}"
            else -> "file:${entry.file.id}"
        }
        _candidates.value = _candidates.value - key
    }

    fun setMovieStatus(state: WatchState) = viewModelScope.launch { repository.setAllMovies(state) }

    fun setAllEpisodeStatus(state: WatchState) = viewModelScope.launch { repository.setAllEpisodes(state) }

    fun setShowStatus(showId: Long, state: WatchState) =
        viewModelScope.launch { repository.setShowState(showId, state) }

    fun setEpisodeStatus(episodeId: Long, state: WatchState) =
        viewModelScope.launch { repository.setEpisodeState(episodeId, state) }

    fun setSeasonStatus(seasonId: Long, state: WatchState) =
        viewModelScope.launch { repository.setSeasonState(seasonId, state) }

    fun setFileStatus(fileId: Long, state: WatchState) =
        viewModelScope.launch { repository.setFileStates(listOf(fileId), state) }

    fun setFileStatuses(fileIds: Collection<Long>, state: WatchState) =
        viewModelScope.launch { repository.setFileStates(fileIds, state) }

    fun clearError() { _error.value = null }

}
