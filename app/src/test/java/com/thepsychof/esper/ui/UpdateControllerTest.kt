package com.thepsychof.esper.ui

import com.thepsychof.esper.data.UpdateRelease
import com.thepsychof.esper.data.UpdateRepository
import com.thepsychof.esper.data.UpdateVersion
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
    fun availableUpdateMovesThroughDownloadToReadyAndInstallerStarts() = runBlocking {
        val repository = FakeUpdateRepository()
        val installRequests = AtomicInteger()
        val scope = testScope()
        try {
            val controller = controller(scope, repository) {
                installRequests.incrementAndGet()
                UpdateInstallResult.STARTED
            }

            controller.checkForUpdates()
            withTimeout(2_000) { controller.state.first { it.stage == UpdateStage.AVAILABLE } }
            controller.onUpdateClick()
            withTimeout(2_000) { controller.state.first { it.stage == UpdateStage.READY } }
            controller.onUpdateClick()

            assertEquals(1, installRequests.get())
        } finally {
            scope.cancel()
            repository.downloadedFile.delete()
        }
    }

    @Test
    fun failedDownloadCanBeRetried() = runBlocking {
        val repository = FakeUpdateRepository().apply { failNextDownload = true }
        val scope = testScope()
        try {
            val controller = controller(scope, repository)
            controller.checkForUpdates()
            withTimeout(2_000) { controller.state.first { it.stage == UpdateStage.AVAILABLE } }

            controller.onUpdateClick()
            withTimeout(2_000) { controller.state.first { it.stage == UpdateStage.DOWNLOAD_FAILED } }
            controller.onUpdateClick()
            withTimeout(2_000) { controller.state.first { it.stage == UpdateStage.READY } }

            assertEquals(2, repository.downloadRequests.get())
        } finally {
            scope.cancel()
            repository.downloadedFile.delete()
        }
    }

    @Test
    fun duplicateClicksDoNotStartAnotherDownload(): Unit = runBlocking {
        val repository = FakeUpdateRepository()
        val downloadGate = CompletableDeferred<File>()
        repository.downloadGate = downloadGate
        val scope = testScope()
        try {
            val controller = controller(scope, repository)
            controller.checkForUpdates()
            withTimeout(2_000) { controller.state.first { it.stage == UpdateStage.AVAILABLE } }

            controller.onUpdateClick()
            withTimeout(2_000) { repository.downloadStarted.await() }
            controller.onUpdateClick()

            assertEquals(UpdateStage.DOWNLOADING, controller.state.value.stage)
            assertEquals(1, repository.downloadRequests.get())
            downloadGate.complete(repository.downloadedFile)
            withTimeout(2_000) { controller.state.first { it.stage == UpdateStage.READY } }
        } finally {
            scope.cancel()
            repository.downloadedFile.delete()
        }
    }

    private fun controller(
        scope: CoroutineScope,
        repository: FakeUpdateRepository,
        install: (File) -> UpdateInstallResult = { UpdateInstallResult.STARTED },
    ) = UpdateController(
        scope = scope,
        repository = repository,
        install = install,
        installedVersionName = "0.8.0",
        installedVersionCode = 8_000,
    )

    private fun testScope() = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private class FakeUpdateRepository : UpdateRepository {
        private val release = UpdateRelease(
            version = UpdateVersion(0, 8, 1),
            downloadUrl = "https://github.com/ThePsychof/Esper/releases/download/v0.8.1/Esper-v0.8.1.apk",
            sha256 = "a".repeat(64),
            sizeBytes = 1024,
        )
        val downloadedFile = File.createTempFile("esper-update-test", ".apk")
        val downloadRequests = AtomicInteger()
        val downloadStarted = CompletableDeferred<Unit>()
        var failNextDownload = false
        var downloadGate: CompletableDeferred<File>? = null

        override fun cachedUpdate(installedVersionName: String, installedVersionCode: Int): UpdateRelease? = null

        override suspend fun latestUpdate(
            installedVersionName: String,
            installedVersionCode: Int,
        ): UpdateRelease = release

        override suspend fun download(release: UpdateRelease, onProgress: (Int) -> Unit): File {
            downloadRequests.incrementAndGet()
            downloadStarted.complete(Unit)
            onProgress(50)
            if (failNextDownload) {
                failNextDownload = false
                throw IOException("Network unavailable.")
            }
            return downloadGate?.await() ?: downloadedFile
        }
    }
}
