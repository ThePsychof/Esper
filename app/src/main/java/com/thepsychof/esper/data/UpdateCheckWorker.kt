package com.thepsychof.esper.data

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.core.content.pm.PackageInfoCompat
import com.thepsychof.esper.BuildConfig
import kotlinx.coroutines.CancellationException
import java.io.IOException
import java.util.concurrent.TimeUnit

internal class UpdateCheckWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {
    override suspend fun doWork(): Result {
        return try {
            val packageInfo = applicationContext.packageManager.getPackageInfo(applicationContext.packageName, 0)
            GithubUpdateRepository(applicationContext).latestUpdate(
                packageInfo.versionName ?: BuildConfig.VERSION_NAME,
                PackageInfoCompat.getLongVersionCode(packageInfo).toInt(),
            )
            Result.success()
        } catch (error: CancellationException) {
            throw error
        } catch (error: IOException) {
            Log.w(TAG, "Background update check failed; WorkManager will retry.", error)
            Result.retry()
        } catch (error: Exception) {
            Log.w(TAG, "Background update check failed; WorkManager will retry.", error)
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "EsperUpdater"
        private const val WORK_NAME = "esper_periodic_update_check"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(12, TimeUnit.HOURS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }
}
