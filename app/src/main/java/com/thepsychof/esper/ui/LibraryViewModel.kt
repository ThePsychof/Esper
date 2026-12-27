package com.thepsychof.esper.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.thepsychof.esper.data.DatabaseProvider
import com.thepsychof.esper.data.BrowseRepository
import com.thepsychof.esper.data.FileMetadataIdentificationResult
import com.thepsychof.esper.data.LibraryRepository
import com.thepsychof.esper.data.ManualMediaIdentification
import com.thepsychof.esper.data.MediaFile
import com.thepsychof.esper.data.MetadataRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class LibraryIdentificationFeedback(
    val message: String? = null,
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
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val mediaFiles = repository.mediaFiles
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val entries = browseRepository.observeEntries()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    private val _identificationOperations = MutableStateFlow<Set<Long>>(emptySet())
    val identificationOperations: StateFlow<Set<Long>> = _identificationOperations.asStateFlow()
    private val _identificationFeedback = MutableStateFlow<Map<Long, LibraryIdentificationFeedback>>(emptyMap())
    val identificationFeedback: StateFlow<Map<Long, LibraryIdentificationFeedback>> =
        _identificationFeedback.asStateFlow()
    private val operationMutex = Mutex()

    fun addFolder(uri: Uri, flags: Int) = viewModelScope.launch {
        runOperation {
            val folderId = repository.addFolder(uri, flags)
            val result = repository.scan(folderId)
            "Scanned folder; ${result.changedCount} added or changed; " +
                "${result.removedCount} no longer available."
        }
    }

    fun removeFolder(folderId: Long) = viewModelScope.launch {
        runOperation {
            val result = repository.removeFolder(folderId)
            when {
                !result.removed -> "This folder was already removed from Esper."
                result.permissionReleaseFailed ->
                    "Folder removed from Esper, but Android folder access could not be revoked. " +
                        "No media files were deleted."
                else -> "Folder removed from Esper. No media files were deleted."
            }
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    fun retryIdentification(mediaFileId: Long) = viewModelScope.launch {
        if (mediaFileId in _identificationOperations.value) return@launch
        _identificationOperations.value += mediaFileId
        _identificationFeedback.update { it - mediaFileId }
        _error.value = null
        _message.value = null
        try {
            browseRepository.identifyFileFromFilename(mediaFileId)
            val resultMessage = when (metadataRepository.retryFileIdentification(mediaFileId)) {
                FileMetadataIdentificationResult.IDENTIFIED ->
                    "Identification and metadata refreshed for this file."
                FileMetadataIdentificationResult.NO_CONFIDENT_MATCH ->
                    "No confident metadata match was found. You can edit the identification manually."
                FileMetadataIdentificationResult.NOT_CLASSIFIED ->
                    "This filename could not be identified. Edit its identification manually."
            }
            _message.value = resultMessage
            _identificationFeedback.update { it + (mediaFileId to LibraryIdentificationFeedback(message = resultMessage)) }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            val detail = error.message ?: "Could not retry identification for this file."
            _error.value = detail
            _identificationFeedback.update { it + (mediaFileId to LibraryIdentificationFeedback(error = detail)) }
        } finally {
            _identificationOperations.value -= mediaFileId
        }
    }

    fun saveManualIdentification(mediaFileId: Long, identification: ManualMediaIdentification) =
        viewModelScope.launch {
            if (mediaFileId in _identificationOperations.value) return@launch
            _identificationOperations.value += mediaFileId
            _identificationFeedback.update { it - mediaFileId }
            _error.value = null
            _message.value = null
            var saved = false
            try {
                browseRepository.saveManualIdentification(mediaFileId, identification)
                saved = true
                val resultMessage = when (metadataRepository.retryFileIdentification(mediaFileId)) {
                    FileMetadataIdentificationResult.IDENTIFIED ->
                        "Manual identification saved and metadata updated."
                    FileMetadataIdentificationResult.NO_CONFIDENT_MATCH ->
                        "Manual identification saved. No confident metadata match was found."
                    FileMetadataIdentificationResult.NOT_CLASSIFIED ->
                        "Manual identification saved as unclassified."
                }
                _message.value = resultMessage
                _identificationFeedback.update {
                        it + (mediaFileId to LibraryIdentificationFeedback(message = resultMessage))
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                val detail = error.message ?: "an unexpected error occurred"
                val feedback = if (saved) {
                    "Manual identification was saved, but metadata could not be refreshed: $detail"
                } else {
                    detail
                }
                _error.value = feedback
                _identificationFeedback.update {
                        it + (mediaFileId to LibraryIdentificationFeedback(error = feedback))
                }
            } finally {
                _identificationOperations.value -= mediaFileId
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

}
