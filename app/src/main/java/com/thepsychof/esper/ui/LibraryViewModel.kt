package com.thepsychof.esper.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.thepsychof.esper.data.BrowseRepository
import com.thepsychof.esper.data.DatabaseProvider
import com.thepsychof.esper.data.LibraryRepository
import com.thepsychof.esper.data.MediaFile
import com.thepsychof.esper.data.MediaKind
import com.thepsychof.esper.data.MetadataIdentificationProgress
import com.thepsychof.esper.data.MetadataIdentificationResult
import com.thepsychof.esper.data.MetadataRepository
import com.thepsychof.esper.data.MetadataReviewItem
import com.thepsychof.esper.data.TmdbCandidate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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

class LibraryViewModel(application: Application) : AndroidViewModel(application) {
    private val database = DatabaseProvider.get(application)
    private val repository = LibraryRepository(
        application.applicationContext,
        database,
    )
    private val browseRepository = BrowseRepository(database)
    private val metadataRepository = MetadataRepository(database)
    val folders = repository.folders
    val mediaFiles = repository.mediaFiles
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    private val operationMutex = Mutex()
    private val _metadataIdentification = MutableStateFlow(MetadataIdentificationUiState())
    val metadataIdentification: StateFlow<MetadataIdentificationUiState> =
        _metadataIdentification.asStateFlow()

    fun addFolder(uri: Uri, flags: Int) = viewModelScope.launch {
        runOperation {
            val folderId = repository.addFolder(uri, flags)
            val result = repository.scan(folderId)
            "Scanned folder; ${result.changedCount} added or changed; " +
                "${result.removedCount} no longer available."
        }
    }

    fun refreshAll() = viewModelScope.launch {
        runOperation {
            val results = repository.scanAll()
            if (results.isEmpty()) {
                "No selected folders to scan."
            } else {
                "Scanned ${results.size} folders; ${results.sumOf { it.changedCount }} added or changed; " +
                    "${results.sumOf { it.removedCount }} no longer available."
            }
        }
    }

    fun identifyMetadata() = viewModelScope.launch {
        operationMutex.withLock {
            if (_metadataIdentification.value.running) return@withLock
            _metadataIdentification.value = MetadataIdentificationUiState(running = true)
            try {
                browseRepository.identifyFromFilename()
                val result = metadataRepository.identifyPendingLibrary { progress ->
                    _metadataIdentification.value = progress.toUiState()
                }
                _metadataIdentification.value = result.toUiState()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _metadataIdentification.value = _metadataIdentification.value.copy(
                    running = false,
                    complete = false,
                    error = error.message ?: "Metadata identification failed.",
                )
            }
        }
    }

    fun identifyReviewItem(item: MetadataReviewItem, candidate: TmdbCandidate) =
        viewModelScope.launch {
            operationMutex.withLock {
                val current = _metadataIdentification.value
                if (current.reviewingKey != null) return@withLock
                _metadataIdentification.value = current.copy(reviewingKey = item.key, error = null)
                try {
                    if (metadataRepository.identifyReviewItem(item, candidate)) {
                        val latest = _metadataIdentification.value
                        _metadataIdentification.value = latest.copy(
                            identified = latest.identified + 1,
                            ambiguous = (latest.ambiguous - 1).coerceAtLeast(0),
                            reviewItems = latest.reviewItems.filterNot { it.key == item.key },
                        )
                        var artworkFailure: String? = null
                        if (item.kind == MediaKind.TV_EPISODE) {
                            try {
                                metadataRepository.refreshEpisodeStills(item.localId)
                            } catch (error: CancellationException) {
                                throw error
                            } catch (error: Exception) {
                                artworkFailure = error.message ?: "Could not load episode artwork."
                            }
                        }
                        val result = _metadataIdentification.value
                        _metadataIdentification.value = result.copy(
                            failedRequests = result.failedRequests + if (artworkFailure == null) 0 else 1,
                            error = artworkFailure,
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
                    _metadataIdentification.value = _metadataIdentification.value.copy(reviewingKey = null)
                }
            }
        }

    private suspend fun runOperation(operation: suspend () -> String) {
        operationMutex.withLock {
            _loading.value = true
            _error.value = null
            _message.value = null
            try {
                _message.value = operation()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _error.value = error.message ?: "Could not refresh the library."
            } finally {
                _loading.value = false
            }
        }
    }

    fun clearMessages() {
        _error.value = null
        _message.value = null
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
}
