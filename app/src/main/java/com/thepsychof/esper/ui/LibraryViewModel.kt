package com.thepsychof.esper.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.thepsychof.esper.data.DatabaseProvider
import com.thepsychof.esper.data.LibraryRepository
import com.thepsychof.esper.data.MediaFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class LibraryViewModel(application: Application) : AndroidViewModel(application) {
    private val database = DatabaseProvider.get(application)
    private val repository = LibraryRepository(
        application.applicationContext,
        database,
    )
    val folders = repository.folders
    val mediaFiles = repository.mediaFiles
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    private val operationMutex = Mutex()

    fun addFolder(uri: Uri, flags: Int) = viewModelScope.launch {
        runOperation {
            val folderId = repository.addFolder(uri, flags)
            val result = repository.scan(folderId)
            "Scanned folder; ${result.changedCount} added or changed; " +
                "${result.removedCount} no longer available."
        }
    }

    fun clearMessage() {
        _message.value = null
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
