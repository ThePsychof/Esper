package com.thepsychof.esper.ui

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.thepsychof.esper.data.DatabaseProvider
import com.thepsychof.esper.data.LibraryRepository
import com.thepsychof.esper.data.MediaKind
import com.thepsychof.esper.data.MetadataIdentificationProgress
import com.thepsychof.esper.data.MetadataIdentificationResult
import com.thepsychof.esper.data.MetadataRepository
import com.thepsychof.esper.data.MetadataReviewItem
import com.thepsychof.esper.data.TmdbCandidate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class MetadataIdentificationUiState(
    val running: Boolean = false,
    val complete: Boolean = false,
    val processed: Int = 0,
    val total: Int = 0,
    val identified: Int = 0,
    val ambiguous: Int = 0,
    val failedRequests: Int = 0,
    val currentTitle: String? = null,
    val reviewItems: List<MetadataReviewItem> = emptyList(),
    val reviewingKey: String? = null,
    val error: String? = null,
)

data class AppRefreshUiState(
    val running: Boolean = false,
    val stage: String? = null,
    val processed: Int = 0,
    val total: Int = 0,
    val currentTitle: String? = null,
    val error: String? = null,
    val message: String? = null,
)

internal fun AppRefreshUiState.withoutResultMessage(): AppRefreshUiState = copy(message = null)

class AppRefreshViewModel(application: Application) : AndroidViewModel(application) {
    private val database = DatabaseProvider.get(application)
    private val libraryRepository = LibraryRepository(application.applicationContext, database)
    private val metadataRepository = MetadataRepository(database)
    private val operationMutex = Mutex()
    private val _state = MutableStateFlow(AppRefreshUiState())
    val state: StateFlow<AppRefreshUiState> = _state.asStateFlow()
    private val _metadataIdentification = MutableStateFlow(MetadataIdentificationUiState())
    val metadataIdentification: StateFlow<MetadataIdentificationUiState> =
        _metadataIdentification.asStateFlow()

    fun consumeMessage() {
        _state.update { it.withoutResultMessage() }
    }

    fun refresh() = viewModelScope.launch {
        if (!operationMutex.tryLock()) return@launch
        _state.value = AppRefreshUiState(running = true, stage = "Scanning library")
        _metadataIdentification.value = MetadataIdentificationUiState()
        try {
            val scanResults = libraryRepository.scanAll()
            val scanSummary = if (scanResults.isEmpty()) {
                "No selected folders to scan."
            } else {
                "Scanned ${scanResults.size} folders; " +
                    "${scanResults.sumOf { it.changedCount }} added or changed; " +
                    "${scanResults.sumOf { it.removedCount }} no longer available."
            }

            _state.value = _state.value.copy(stage = "Identifying metadata")
            var lastIdentificationProgressAt = 0L
            val identification = withContext(Dispatchers.IO) {
                metadataRepository.identifyPendingLibrary { progress ->
                    val now = SystemClock.elapsedRealtime()
                    if (progress.processed == 0 || progress.processed == progress.total ||
                        now - lastIdentificationProgressAt >= PROGRESS_UPDATE_INTERVAL_MS
                    ) {
                        _metadataIdentification.value = progress.toUiState()
                        _state.value = _state.value.copy(
                            processed = progress.processed,
                            total = progress.total,
                            currentTitle = progress.currentTitle,
                        )
                        lastIdentificationProgressAt = now
                    }
                }
            }
            _metadataIdentification.value = identification.toUiState()

            _state.value = _state.value.copy(
                stage = "Refreshing TMDB metadata",
                processed = 0,
                total = 0,
                currentTitle = null,
            )
            var lastMetadataProgressAt = 0L
            val metadataRefresh = withContext(Dispatchers.IO) {
                metadataRepository.refreshStaleLibraryMetadata { progress ->
                    val now = SystemClock.elapsedRealtime()
                    if (progress.processed == 0 || progress.processed == progress.total ||
                        now - lastMetadataProgressAt >= PROGRESS_UPDATE_INTERVAL_MS
                    ) {
                        _state.value = _state.value.copy(
                            processed = progress.processed,
                            total = progress.total,
                            currentTitle = progress.currentTitle,
                        )
                        lastMetadataProgressAt = now
                    }
                }
            }
            val failure = identification.firstFailure ?: metadataRefresh.firstFailure
            _state.value = _state.value.copy(
                running = false,
                stage = null,
                processed = metadataRefresh.processed,
                total = metadataRefresh.total,
                currentTitle = null,
                error = failure,
                message = buildString {
                    append(scanSummary)
                    if (identification.identified > 0) {
                        append(" ${identification.identified} new TMDB matches.")
                    }
                    if (metadataRefresh.total > 0) {
                        append(" Refreshed ${metadataRefresh.refreshed} of ")
                        append(metadataRefresh.total)
                        append(" stale TMDB entries.")
                    }
                },
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            _state.value = _state.value.copy(
                running = false,
                stage = null,
                currentTitle = null,
                error = error.message ?: "Could not refresh app data.",
            )
        } finally {
            if (_state.value.running) {
                _state.value = _state.value.copy(running = false, stage = null)
            }
            operationMutex.unlock()
        }
    }

    fun identifyReviewItem(item: MetadataReviewItem, candidate: TmdbCandidate) =
        viewModelScope.launch {
            operationMutex.withLock {
                val current = _metadataIdentification.value
                if (_state.value.running || current.reviewingKey != null) return@withLock
                _metadataIdentification.value = current.copy(reviewingKey = item.key, error = null)
                try {
                    if (metadataRepository.identifyReviewItem(item, candidate)) {
                        val latest = _metadataIdentification.value
                        _metadataIdentification.value = latest.copy(
                            identified = latest.identified + 1,
                            ambiguous = (latest.ambiguous - 1).coerceAtLeast(0),
                            reviewItems = latest.reviewItems.filterNot { it.key == item.key },
                        )
                        var episodeMetadataFailure: String? = null
                        if (item.kind == MediaKind.TV_EPISODE) {
                            try {
                                metadataRepository.refreshEpisodeMetadata(item.localId)
                            } catch (error: CancellationException) {
                                throw error
                            } catch (error: Exception) {
                                episodeMetadataFailure = error.message ?: "Could not load episode details."
                            }
                        }
                        val result = _metadataIdentification.value
                        _metadataIdentification.value = result.copy(
                            failedRequests = result.failedRequests + if (episodeMetadataFailure == null) 0 else 1,
                            error = episodeMetadataFailure,
                        )
                    } else {
                        _metadataIdentification.value = _metadataIdentification.value.copy(
                            error = "This item was already identified and was left unchanged.",
                        )
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    _metadataIdentification.value = _metadataIdentification.value.copy(
                        error = error.message ?: "Could not apply this metadata match.",
                    )
                } finally {
                    _metadataIdentification.value =
                        _metadataIdentification.value.copy(reviewingKey = null)
                }
            }
        }

    private fun MetadataIdentificationProgress.toUiState() = MetadataIdentificationUiState(
        running = true,
        processed = processed,
        total = total,
        identified = identified,
        ambiguous = ambiguous,
        failedRequests = failedRequests,
        currentTitle = currentTitle,
    )

    private fun MetadataIdentificationResult.toUiState() = MetadataIdentificationUiState(
        complete = true,
        processed = processed,
        total = total,
        identified = identified,
        ambiguous = ambiguous,
        failedRequests = failedRequests,
        reviewItems = reviewItems,
        error = firstFailure,
    )

    private companion object {
        const val PROGRESS_UPDATE_INTERVAL_MS = 250L
    }
}
