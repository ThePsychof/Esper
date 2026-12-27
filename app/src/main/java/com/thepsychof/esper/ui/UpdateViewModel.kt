package com.thepsychof.esper.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.thepsychof.esper.BuildConfig
import com.thepsychof.esper.data.GithubUpdateRepository
import com.thepsychof.esper.data.UpdateCheckWorker
import com.thepsychof.esper.data.WorkManagerUpdateDownloadManager
import kotlinx.coroutines.flow.StateFlow
import java.io.File

internal class UpdateViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = GithubUpdateRepository(application)
    private val currentInstalledVersion = installedVersion()
    private val controller = UpdateController(
        scope = viewModelScope,
        repository = repository,
        downloadManager = WorkManagerUpdateDownloadManager(application),
        install = ::installUpdate,
        installedVersion = ::installedVersion,
        cachedRelease = repository.cachedUpdate(
            currentInstalledVersion.first,
            currentInstalledVersion.second,
        ),
        onCheckFailure = { android.util.Log.w(TAG, "Update check failed.", it) },
    )

    val state: StateFlow<UpdateUiState> = controller.state

    init {
        UpdateCheckWorker.schedule(application)
    }

    fun checkForUpdates() = controller.checkForUpdates()

    fun onUpdateClick() = controller.onUpdateClick()

    fun consumeError() = controller.consumeError()

    private fun installedVersion(): Pair<String, Int> {
        val packageInfo = getApplication<Application>().packageManager.getPackageInfo(
            getApplication<Application>().packageName,
            0,
        )
        return (packageInfo.versionName ?: BuildConfig.VERSION_NAME) to
            PackageInfoCompat.getLongVersionCode(packageInfo).toInt()
    }

    private fun installUpdate(file: File): UpdateInstallResult {
        val context = getApplication<Application>()
        if (!context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}"),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return UpdateInstallResult.PERMISSION_REQUIRED
        }
        // CodeQL alert #7 (java/android/arbitrary-apk-installation): apkUri is produced by
        // FileProvider.getUriForFile, not Uri.fromFile. The APK is sourced from the app-private
        // filesDir/updates/ directory declared in update_paths.xml. FLAG_GRANT_READ_URI_PERMISSION
        // is set so the installer gets scoped read access. This matches the recommended pattern.
        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.updateprovider",
            file,
        )
        context.startActivity(
            Intent(Intent.ACTION_INSTALL_PACKAGE)
                .setDataAndType(apkUri, APK_MIME_TYPE)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        return UpdateInstallResult.STARTED
    }

    private companion object {
        const val TAG = "EsperUpdater"
        const val APK_MIME_TYPE = "application/vnd.android.package-archive"
    }
}
