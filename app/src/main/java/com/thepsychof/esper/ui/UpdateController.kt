package com.thepsychof.esper.ui

import com.thepsychof.esper.data.NoCompatibleUpdateApkException
import com.thepsychof.esper.data.UpdateDownloadManager
import com.thepsychof.esper.data.UpdateDownloadSnapshot
import com.thepsychof.esper.data.UpdateRelease
import com.thepsychof.esper.data.UpdateRepository
import com.thepsychof.esper.data.UpdateVersion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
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
    private val downloadManager: UpdateDownloadManager,
    private val install: (File) -> UpdateInstallResult,
    private val installedVersion: () -> Pair<String, Int>,
    cachedRelease: UpdateRelease? = null,
    private val onCheckFailure: (Exception) -> Unit = {},
) {
    private val initialFile = cachedRelease?.let(repository::completedDownload)
    private val _state = MutableStateFlow(
        if (cachedRelease == null) {
            UpdateUiState()
        } else if (initialFile != null) {
            UpdateUiState(
                stage = UpdateStage.READY,
                release = cachedRelease,
                progress = 100,
                downloadedFile = initialFile,
            )
        } else {
            UpdateUiState(stage = UpdateStage.AVAILABLE, release = cachedRelease)
        },
    )
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()
    private val checking = AtomicBoolean(false)
    private var downloadObserver: Job? = null
    private var observedRelease: UpdateRelease? = null

    init {
        cachedRelease?.let(::observeDownload)
    }

    fun checkForUpdates() {
        if (!checking.compareAndSet(false, true)) return
        scope.launch {
            var installedAtCheck: Pair<String, Int>? = null
            try {
                val (versionName, versionCode) = installedVersion().also { installedAtCheck = it }
                val release = repository.latestUpdate(versionName, versionCode)
                val current = _state.value
                if (current.stage == UpdateStage.DOWNLOADING) {
                    return@launch
                }
                if (release == null) {
                    stopObservingDownload()
                    _state.value = UpdateUiState(stage = UpdateStage.NONE)
                    return@launch
                }
                val completedFile = repository.completedDownload(release)
                _state.value = when {
                    current.release == release && current.stage == UpdateStage.READY &&
                        current.downloadedFile?.isFile == true -> current
                    current.release == release && current.stage == UpdateStage.DOWNLOAD_FAILED -> current
                    completedFile != null -> UpdateUiState(
                        stage = UpdateStage.READY,
                        release = release,
                        progress = 100,
                        downloadedFile = completedFile,
                    )
                    else -> UpdateUiState(stage = UpdateStage.AVAILABLE, release = release)
                }
                observeDownload(release)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                onCheckFailure(error)
                val updateError = error.takeIf { it is NoCompatibleUpdateApkException }?.message
                val current = _state.value
                val installed = installedAtCheck?.let { (versionName, versionCode) ->
                    UpdateVersion.installed(versionName, versionCode)?.let { it to versionCode }
                }
                val stillNewerThanInstalled = installed != null &&
                    current.release?.version?.isNewerThan(installed.first, installed.second) == true
                val retainActiveDownload = current.stage == UpdateStage.DOWNLOADING
                val retainValidCompletedDownload = stillNewerThanInstalled &&
                    current.stage in setOf(UpdateStage.READY, UpdateStage.DOWNLOAD_FAILED)
                if (!retainActiveDownload && !retainValidCompletedDownload) {
                    stopObservingDownload()
                    _state.value = UpdateUiState(stage = UpdateStage.NONE, error = updateError)
                } else if (updateError != null) {
                    _state.update { it.copy(error = updateError) }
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
                        progress = repository.partialDownloadProgress(release),
                        downloadedFile = null,
                        error = null,
                    )
                    if (_state.compareAndSet(current, downloading)) {
                        observeDownload(release)
                        try {
                            downloadManager.enqueue(release)
                        } catch (error: Exception) {
                            _state.update {
                                it.copy(
                                    stage = UpdateStage.DOWNLOAD_FAILED,
                                    error = error.message ?: "Could not start the update download.",
                                )
                            }
                        }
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

    private fun observeDownload(release: UpdateRelease) {
        if (observedRelease == release && downloadObserver?.isActive == true) return
        downloadObserver?.cancel()
        observedRelease = release
        downloadObserver = scope.launch {
            downloadManager.observe(release).collect { snapshot ->
                if (snapshot == null) {
                    val file = repository.completedDownload(release) ?: return@collect
                    _state.update { current ->
                        if (current.release == release) {
                            current.copy(
                                stage = UpdateStage.READY,
                                progress = 100,
                                downloadedFile = file,
                                error = null,
                            )
                        } else {
                            current
                        }
                    }
                    return@collect
                }
                val partialProgress = repository.partialDownloadProgress(release)
                val progress = maxOf(snapshot.progress, partialProgress).coerceIn(0, 100)
                if (snapshot.state == UpdateDownloadSnapshot.State.SUCCEEDED) {
                    val file = snapshot.file?.takeIf(File::isFile)
                        ?: repository.completedDownload(release)
                    if (file != null) {
                        _state.update { current ->
                            if (current.release == release && current.stage == UpdateStage.DOWNLOADING) {
                                current.copy(progress = 100)
                            } else {
                                current
                            }
                        }
                        delay(PROGRESS_COMPLETION_DISPLAY_MS)
                    }
                }
                _state.update { current ->
                    if (current.release != release) return@update current
                    when (snapshot.state) {
                        UpdateDownloadSnapshot.State.ENQUEUED,
                        UpdateDownloadSnapshot.State.RUNNING -> current.copy(
                            stage = UpdateStage.DOWNLOADING,
                            progress = progress,
                            downloadedFile = null,
                            error = null,
                        )
                        UpdateDownloadSnapshot.State.SUCCEEDED -> {
                            val file = snapshot.file?.takeIf(File::isFile)
                                ?: repository.completedDownload(release)
                            if (file != null) {
                                current.copy(
                                    stage = UpdateStage.READY,
                                    progress = 100,
                                    downloadedFile = file,
                                    error = null,
                                )
                            } else {
                                current.copy(
                                    stage = UpdateStage.DOWNLOAD_FAILED,
                                    progress = progress,
                                    error = "The completed update file is missing. Tap to retry.",
                                )
                            }
                        }
                        UpdateDownloadSnapshot.State.FAILED,
                        UpdateDownloadSnapshot.State.CANCELLED -> current.copy(
                            stage = UpdateStage.DOWNLOAD_FAILED,
                            progress = progress,
                            downloadedFile = null,
                            error = snapshot.error ?: "The update download stopped. Tap to resume.",
                        )
                    }
                }
            }
        }
    }

    private fun stopObservingDownload() {
        downloadObserver?.cancel()
        downloadObserver = null
        observedRelease = null
    }

    private companion object {
        const val PROGRESS_COMPLETION_DISPLAY_MS = 350L
    }
}
