package com.thepsychof.esper.ui

import com.thepsychof.esper.data.NoCompatibleUpdateApkException
import com.thepsychof.esper.data.UpdateDownloadManager
import com.thepsychof.esper.data.UpdateDownloadSnapshot
import com.thepsychof.esper.data.UpdateRelease
import com.thepsychof.esper.data.UpdateRepository
import com.thepsychof.esper.data.UpdateVersion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

class UpdateControllerTest {
    @Test
    fun availableUpdateMovesThroughDownloadToReadyAndInstallerStarts(): Unit = runBlocking {
        val repository = FakeUpdateRepository()
        val downloads = FakeUpdateDownloadManager()
        val installRequests = AtomicInteger()
        val scope = testScope()
        try {
            val controller = controller(scope, repository, downloads) {
                installRequests.incrementAndGet()
                UpdateInstallResult.STARTED
            }

            controller.checkForUpdates()
            withTimeout(2_000) { controller.state.first { it.stage == UpdateStage.AVAILABLE } }
            controller.onUpdateClick()
            withTimeout(2_000) { controller.state.first { it.stage == UpdateStage.DOWNLOADING } }
            downloads.complete(repository.downloadedFile)
            withTimeout(2_000) { controller.state.first { it.stage == UpdateStage.READY } }
            controller.onUpdateClick()

            assertEquals(1, installRequests.get())
            assertEquals(1, downloads.enqueueRequests.get())
        } finally {
            scope.cancel()
            repository.downloadedFile.delete()
        }
    }

    @Test
    fun failedDownloadCanBeRetriedWithoutLosingProgress(): Unit = runBlocking {
        val repository = FakeUpdateRepository()
        val downloads = FakeUpdateDownloadManager()
        val scope = testScope()
        try {
            val controller = controller(scope, repository, downloads)
            controller.checkForUpdates()
            withTimeout(2_000) { controller.state.first { it.stage == UpdateStage.AVAILABLE } }

            controller.onUpdateClick()
            downloads.fail(progress = 50, message = "Network unavailable.")
            withTimeout(2_000) { controller.state.first { it.stage == UpdateStage.DOWNLOAD_FAILED } }

            repository.partialProgress = 50
            controller.onUpdateClick()
            withTimeout(2_000) {
                controller.state.first { it.stage == UpdateStage.DOWNLOADING && it.progress == 50 }
            }
            downloads.complete(repository.downloadedFile)
            withTimeout(2_000) { controller.state.first { it.stage == UpdateStage.READY } }

            assertEquals(2, downloads.enqueueRequests.get())
        } finally {
            scope.cancel()
            repository.downloadedFile.delete()
        }
    }

    @Test
    fun duplicateClicksDoNotEnqueueAnotherDownload(): Unit = runBlocking {
        val repository = FakeUpdateRepository()
        val downloads = FakeUpdateDownloadManager()
        val scope = testScope()
        try {
            val controller = controller(scope, repository, downloads)
            controller.checkForUpdates()
            withTimeout(2_000) { controller.state.first { it.stage == UpdateStage.AVAILABLE } }

            controller.onUpdateClick()
            controller.onUpdateClick()

            assertEquals(UpdateStage.DOWNLOADING, controller.state.value.stage)
            assertEquals(1, downloads.enqueueRequests.get())
        } finally {
            scope.cancel()
            repository.downloadedFile.delete()
        }
    }

    @Test
    fun cachedAvailabilityIsClearedWhenTheFreshCheckFails(): Unit = runBlocking {
        val repository = FakeUpdateRepository().apply { failNextCheck = true }
        val downloads = FakeUpdateDownloadManager()
        val scope = testScope()
        try {
            val controller = controller(scope, repository, downloads, cachedRelease = repository.release)

            controller.checkForUpdates()
            withTimeout(2_000) { controller.state.first { it.stage == UpdateStage.NONE } }
        } finally {
            scope.cancel()
            repository.downloadedFile.delete()
        }
    }

    @Test
    fun noCompatibleApkErrorIsExposedToTheExistingUpdateSnackbar(): Unit = runBlocking {
        val repository = FakeUpdateRepository().apply {
            nextCheckError = NoCompatibleUpdateApkException(
                "This release does not provide an APK compatible with this device's supported ABIs.",
            )
        }
        val downloads = FakeUpdateDownloadManager()
        val scope = testScope()
        try {
            val controller = controller(scope, repository, downloads)

            controller.checkForUpdates()

            val state = withTimeout(2_000) {
                controller.state.first { it.error != null }
            }
            assertEquals(UpdateStage.NONE, state.stage)
            assertEquals(
                "This release does not provide an APK compatible with this device's supported ABIs.",
                state.error,
            )
        } finally {
            scope.cancel()
            repository.downloadedFile.delete()
        }
    }

    @Test
    fun cachedAvailabilityIsClearedWhenNoNewerReleaseExists(): Unit = runBlocking {
        val repository = FakeUpdateRepository().apply { latestRelease = null }
        val downloads = FakeUpdateDownloadManager()
        val scope = testScope()
        try {
            val controller = controller(scope, repository, downloads, cachedRelease = repository.release)

            controller.checkForUpdates()
            withTimeout(2_000) { controller.state.first { it.stage == UpdateStage.NONE } }
        } finally {
            scope.cancel()
            repository.downloadedFile.delete()
        }
    }

    @Test
    fun activeDownloadProgressIsRestoredFromPersistentWorkState(): Unit = runBlocking {
        val repository = FakeUpdateRepository()
        val downloads = FakeUpdateDownloadManager().apply {
            set(
                UpdateDownloadSnapshot(
                    state = UpdateDownloadSnapshot.State.RUNNING,
                    progress = 42,
                ),
            )
        }
        val scope = testScope()
        try {
            val controller = controller(scope, repository, downloads, cachedRelease = repository.release)

            withTimeout(2_000) {
                controller.state.first { it.stage == UpdateStage.DOWNLOADING && it.progress == 42 }
            }
        } finally {
            scope.cancel()
            repository.downloadedFile.delete()
        }
    }

    @Test
    fun readyStateIsRecheckedAndRemovedAfterTheUpdateIsInstalled(): Unit = runBlocking {
        val repository = FakeUpdateRepository().apply {
            latestRelease = null
            completedFile = downloadedFile
        }
        val downloads = FakeUpdateDownloadManager()
        val scope = testScope()
        try {
            val controller = controller(scope, repository, downloads, cachedRelease = repository.release)
            assertEquals(UpdateStage.READY, controller.state.value.stage)

            controller.checkForUpdates()

            withTimeout(2_000) { controller.state.first { it.stage == UpdateStage.NONE } }
        } finally {
            scope.cancel()
            repository.downloadedFile.delete()
        }
    }

    @Test
    fun completedUpdateIsClearedIfInstalledVersionChangesDuringFailedCheck(): Unit = runBlocking {
        val repository = FakeUpdateRepository().apply {
            completedFile = downloadedFile
            failNextCheck = true
        }
        val downloads = FakeUpdateDownloadManager()
        val scope = testScope()
        try {
            var installedVersion = "0.8.0" to 16_000
            val controller = controller(
                scope = scope,
                repository = repository,
                downloads = downloads,
                cachedRelease = repository.release,
                installedVersion = { installedVersion },
            )
            installedVersion = "0.8.1" to 16_002

            controller.checkForUpdates()

            withTimeout(2_000) { controller.state.first { it.stage == UpdateStage.NONE } }
        } finally {
            scope.cancel()
            repository.downloadedFile.delete()
        }
    }

    private fun controller(
        scope: CoroutineScope,
        repository: FakeUpdateRepository,
        downloads: FakeUpdateDownloadManager,
        cachedRelease: UpdateRelease? = null,
        installedVersion: () -> Pair<String, Int> = { "0.8.0" to 16_000 },
        install: (File) -> UpdateInstallResult = { UpdateInstallResult.STARTED },
    ) = UpdateController(
        scope = scope,
        repository = repository,
        downloadManager = downloads,
        install = install,
        installedVersion = installedVersion,
        cachedRelease = cachedRelease,
    )

    private fun testScope() = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private class FakeUpdateRepository : UpdateRepository {
        val release = UpdateRelease(
            version = UpdateVersion(0, 8, 1),
            downloadUrl = "https://github.com/ThePsychof/Esper/releases/download/v0.8.1/Esper-v0.8.1.apk",
            sha256 = "a".repeat(64),
            sizeBytes = 1024,
        )
        val downloadedFile = File.createTempFile("esper-update-test", ".apk")
        var latestRelease: UpdateRelease? = release
        var completedFile: File? = null
        var partialProgress = 0
        var failNextCheck = false
        var nextCheckError: Exception? = null

        override fun cachedUpdate(installedVersionName: String, installedVersionCode: Int): UpdateRelease? = null

        override suspend fun latestUpdate(
            installedVersionName: String,
            installedVersionCode: Int,
        ): UpdateRelease? {
            nextCheckError?.let {
                nextCheckError = null
                throw it
            }
            if (failNextCheck) {
                failNextCheck = false
                throw IOException("Network unavailable.")
            }
            return latestRelease
        }

        override fun completedDownload(release: UpdateRelease): File? = completedFile

        override fun partialDownloadProgress(release: UpdateRelease): Int = partialProgress
    }

    private class FakeUpdateDownloadManager : UpdateDownloadManager {
        private val status = MutableStateFlow<UpdateDownloadSnapshot?>(null)
        val enqueueRequests = AtomicInteger()

        override fun observe(release: UpdateRelease): Flow<UpdateDownloadSnapshot?> = status

        override fun enqueue(release: UpdateRelease) {
            enqueueRequests.incrementAndGet()
            set(
                UpdateDownloadSnapshot(
                    state = UpdateDownloadSnapshot.State.RUNNING,
                    progress = status.value?.progress ?: 0,
                ),
            )
        }

        fun set(snapshot: UpdateDownloadSnapshot) {
            status.value = snapshot
        }

        fun fail(progress: Int, message: String) {
            set(
                UpdateDownloadSnapshot(
                    state = UpdateDownloadSnapshot.State.FAILED,
                    progress = progress,
                    error = message,
                ),
            )
        }

        fun complete(file: File) {
            set(
                UpdateDownloadSnapshot(
                    state = UpdateDownloadSnapshot.State.SUCCEEDED,
                    progress = 100,
                    file = file,
                ),
            )
        }
    }
}
