package com.thepsychof.esper.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File

internal data class UpdateDownloadSnapshot(
    val state: State,
    val progress: Int,
    val file: File? = null,
    val error: String? = null,
) {
    enum class State {
        ENQUEUED,
        RUNNING,
        SUCCEEDED,
        FAILED,
        CANCELLED,
    }
}

internal interface UpdateDownloadManager {
    fun observe(release: UpdateRelease): Flow<UpdateDownloadSnapshot?>
    fun enqueue(release: UpdateRelease)
}

internal class WorkManagerUpdateDownloadManager(context: Context) : UpdateDownloadManager {
    private val workManager = WorkManager.getInstance(context.applicationContext)

    override fun observe(release: UpdateRelease): Flow<UpdateDownloadSnapshot?> =
        workManager.getWorkInfosForUniqueWorkFlow(workName(release)).map { workInfos ->
            (workInfos.firstOrNull { !it.state.isFinished } ?: workInfos.lastOrNull())?.let { workInfo ->
                val state = when (workInfo.state) {
                    WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED ->
                        UpdateDownloadSnapshot.State.ENQUEUED
                    WorkInfo.State.RUNNING -> UpdateDownloadSnapshot.State.RUNNING
                    WorkInfo.State.SUCCEEDED -> UpdateDownloadSnapshot.State.SUCCEEDED
                    WorkInfo.State.FAILED -> UpdateDownloadSnapshot.State.FAILED
                    WorkInfo.State.CANCELLED -> UpdateDownloadSnapshot.State.CANCELLED
                }
                UpdateDownloadSnapshot(
                    state = state,
                    progress = workInfo.progress.getInt(KEY_PROGRESS, 0).coerceIn(0, 100),
                    file = workInfo.outputData.getString(KEY_FILE)?.let(::File),
                    error = workInfo.outputData.getString(KEY_ERROR),
                )
            }
        }

    override fun enqueue(release: UpdateRelease) {
        val request = OneTimeWorkRequestBuilder<UpdateDownloadWorker>()
            .setInputData(workDataOf(UpdateDownloadWorker.KEY_RELEASE to release.toJson()))
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .build()
        workManager.enqueueUniqueWork(workName(release), ExistingWorkPolicy.REPLACE, request)
    }

    private fun workName(release: UpdateRelease): String {
        val universalApkName = "Esper-v${release.version}.apk"
        return if (release.assetName == universalApkName) {
            "esper_update_download_${release.version}"
        } else {
            "esper_update_download_${release.version}_${release.assetName}"
        }
    }
}

internal class UpdateDownloadWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {
    override suspend fun doWork(): Result {
        return try {
            val releaseJson = inputData.getString(KEY_RELEASE)
                ?: return Result.failure(workDataOf(KEY_ERROR to "Update metadata is missing."))
            val release = UpdateRelease.fromJson(releaseJson)
            setForeground(foregroundInfo(0))
            var lastReportedProgress = -1
            val file = GithubUpdateRepository(applicationContext).download(release) { progress ->
                if (progress != lastReportedProgress) {
                    lastReportedProgress = progress
                    setProgressAsync(workDataOf(KEY_PROGRESS to progress)).get()
                    setForegroundAsync(foregroundInfo(progress)).get()
                }
            }
            Result.success(
                workDataOf(
                    KEY_FILE to file.absolutePath,
                    KEY_PROGRESS to 100,
                ),
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Result.failure(
                workDataOf(KEY_ERROR to (error.message ?: "Could not download the update.")),
            )
        }
    }

    private fun foregroundInfo(progress: Int): ForegroundInfo {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    NOTIFICATION_CHANNEL,
                    "App updates",
                    NotificationManager.IMPORTANCE_LOW,
                ),
            )
        }
        val notification = NotificationCompat.Builder(applicationContext, NOTIFICATION_CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Downloading Esper update")
            .setContentText("Download continues in the background.")
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setProgress(100, progress.coerceIn(0, 100), false)
            .build()
        return ForegroundInfo(
            NOTIFICATION_ID,
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else {
                0
            },
        )
    }

    internal companion object {
        const val KEY_RELEASE = "release"
    }
}

private const val KEY_PROGRESS = "progress"
private const val KEY_FILE = "file"
private const val KEY_ERROR = "error"
private const val NOTIFICATION_CHANNEL = "esper_updates"
private const val NOTIFICATION_ID = 8042
