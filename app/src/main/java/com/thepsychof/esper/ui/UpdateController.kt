package com.thepsychof.esper.ui

import com.thepsychof.esper.data.UpdateRelease
import com.thepsychof.esper.data.UpdateRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

internal enum class UpdateStage {
    CHECKING,
    NONE,
    AVAILABLE,
    DOWNLOADING,
    DOWNLOAD_FAILED,
    READY,
}

internal data class UpdateUiState(
    val stage: UpdateStage = UpdateStage.CHECKING,
    val release: UpdateRelease? = null,
    val progress: Int? = null,
    val downloadedFile: File? = null,
    val error: String? = null,
)

internal enum class UpdateInstallResult {
    STARTED,
    PERMISSION_REQUIRED,
}

internal class UpdateController(
    private val scope: CoroutineScope,
    private val repository: UpdateRepository,
    private val install: (File) -> UpdateInstallResult,
    private val installedVersionName: String,
    private val installedVersionCode: Int,
    cachedRelease: UpdateRelease? = null,
    private val onCheckFailure: (Exception) -> Unit = {},
) {
    private val _state = MutableStateFlow(
        if (cachedRelease == null) {
            UpdateUiState()
        } else {
            UpdateUiState(stage = UpdateStage.AVAILABLE, release = cachedRelease)
        },
    )
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()
    private val checking = AtomicBoolean(false)

    fun checkForUpdates() {
        if (_state.value.stage in setOf(UpdateStage.DOWNLOADING, UpdateStage.READY)) return
        if (!checking.compareAndSet(false, true)) return
        scope.launch {
            try {
                val release = repository.latestUpdate(installedVersionName, installedVersionCode)
                _state.update { current ->
                    if (current.stage in setOf(UpdateStage.DOWNLOADING, UpdateStage.READY)) {
                        current
                    } else if (release == null) {
                        UpdateUiState(stage = UpdateStage.NONE)
                    } else {
                        UpdateUiState(stage = UpdateStage.AVAILABLE, release = release)
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                onCheckFailure(error)
                if (_state.value.stage == UpdateStage.CHECKING) {
                    _state.update { it.copy(stage = UpdateStage.NONE) }
                }
            } finally {
                checking.set(false)
            }
        }
    }

    fun onUpdateClick() {
        while (true) {
            val current = _state.value
            when (current.stage) {
                UpdateStage.AVAILABLE, UpdateStage.DOWNLOAD_FAILED -> {
                    val release = current.release ?: return
                    val downloading = current.copy(
                        stage = UpdateStage.DOWNLOADING,
                        progress = 0,
                        downloadedFile = null,
                        error = null,
                    )
                    if (_state.compareAndSet(current, downloading)) {
                        download(release)
                        return
                    }
                }
                UpdateStage.READY -> {
                    val file = current.downloadedFile ?: return
                    try {
                        if (install(file) == UpdateInstallResult.PERMISSION_REQUIRED) {
                            _state.update {
                                it.copy(error = "Allow Esper to install apps in Android settings, then tap the update icon again.")
                            }
                        }
                    } catch (error: Exception) {
                        _state.update { it.copy(error = error.message ?: "Could not start the Android installer.") }
                    }
                    return
                }
                else -> return
            }
        }
    }

    fun consumeError() {
        _state.update { it.copy(error = null) }
    }

    private fun download(release: UpdateRelease) {
        scope.launch {
            try {
                val file = repository.download(release) { progress ->
                    _state.update { current ->
                        if (current.stage == UpdateStage.DOWNLOADING) {
                            current.copy(progress = progress.coerceIn(0, 100))
                        } else {
                            current
                        }
                    }
                }
                _state.update { current ->
                    if (current.stage == UpdateStage.DOWNLOADING) {
                        current.copy(stage = UpdateStage.READY, progress = 100, downloadedFile = file)
                    } else {
                        current
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.update { current ->
                    if (current.stage == UpdateStage.DOWNLOADING) {
                        current.copy(
                            stage = UpdateStage.DOWNLOAD_FAILED,
                            progress = null,
                            downloadedFile = null,
                            error = error.message ?: "Could not download the update. Tap to retry.",
                        )
                    } else {
                        current
                    }
                }
            }
        }
    }
}
