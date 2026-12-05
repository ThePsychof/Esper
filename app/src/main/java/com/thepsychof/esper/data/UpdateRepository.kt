package com.thepsychof.esper.data

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import android.util.Log
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.MalformedURLException
import java.net.URI
import java.net.URL
import java.security.MessageDigest

internal data class UpdateRelease(
    val version: UpdateVersion,
    val downloadUrl: String,
    val sha256: String,
    val sizeBytes: Long,
) {
    fun toJson(): String = JSONObject()
        .put("version", version.toString())
        .put("downloadUrl", downloadUrl)
        .put("sha256", sha256)
        .put("sizeBytes", sizeBytes)
        .toString()

    companion object {
        fun fromJson(json: String): UpdateRelease {
            val value = JSONObject(json)
            val version = UpdateVersion.parse(value.getString("version"))
                ?: throw JSONException("Cached update version is invalid.")
            val url = value.getString("downloadUrl")
            val digest = value.getString("sha256")
            val size = value.getLong("sizeBytes")
            if (!digest.matches(Regex("^[a-f0-9]{64}$")) || size <= 0 ||
                !isExpectedReleaseAssetUrl(url, version)
            ) {
                throw JSONException("Cached update metadata is invalid.")
            }
            return UpdateRelease(version, url, digest, size)
        }
    }
}

internal interface UpdateRepository {
    fun cachedUpdate(installedVersionName: String, installedVersionCode: Int): UpdateRelease?
    suspend fun latestUpdate(installedVersionName: String, installedVersionCode: Int): UpdateRelease?
    suspend fun download(release: UpdateRelease, onProgress: (Int) -> Unit): File
}

internal class GithubUpdateRepository(context: Context) : UpdateRepository {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    override fun cachedUpdate(
        installedVersionName: String,
        installedVersionCode: Int,
    ): UpdateRelease? {
        val installed = UpdateVersion.installed(installedVersionName, installedVersionCode)
            ?: return null
        val cachedJson = preferences.getString(CACHED_RELEASE_KEY, null) ?: return null
        return try {
            UpdateRelease.fromJson(cachedJson).takeIf { it.version > installed }
        } catch (error: JSONException) {
            Log.w(TAG, "Discarding invalid cached update metadata.", error)
            preferences.edit().remove(CACHED_RELEASE_KEY).apply()
            null
        }
    }

    override suspend fun latestUpdate(
        installedVersionName: String,
        installedVersionCode: Int,
    ): UpdateRelease? = withContext(Dispatchers.IO) {
        val installed = UpdateVersion.installed(installedVersionName, installedVersionCode)
            ?: throw IOException("Esper's installed version is not a supported release version.")
        val connection = URL_API.openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = NETWORK_TIMEOUT_MS
            connection.readTimeout = NETWORK_TIMEOUT_MS
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("User-Agent", "Esper-Android-Updater")
            if (connection.responseCode !in 200..299) {
                throw IOException("GitHub update check failed (HTTP ${connection.responseCode}).")
            }
            val json = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val release = parseLatestRelease(json, installed)
            preferences.edit().apply {
                if (release == null) remove(CACHED_RELEASE_KEY)
                else putString(CACHED_RELEASE_KEY, release.toJson())
            }.apply()
            release
        } finally {
            connection.disconnect()
        }
    }

    override suspend fun download(release: UpdateRelease, onProgress: (Int) -> Unit): File =
        withContext(Dispatchers.IO) {
            val outputDirectory = File(appContext.filesDir, UPDATE_DIRECTORY)
            if (!outputDirectory.exists() && !outputDirectory.mkdirs()) {
                throw IOException("Could not create the update download directory.")
            }
            val apkFile = File(outputDirectory, "Esper-v${release.version}.apk")
            val partialFile = File(outputDirectory, "${apkFile.name}.part")
            if (partialFile.exists() && !partialFile.delete()) {
                throw IOException("Could not clear the incomplete update download.")
            }

            val connection = URI(release.downloadUrl).toURL().openConnection() as HttpURLConnection
            try {
                connection.requestMethod = "GET"
                connection.connectTimeout = NETWORK_TIMEOUT_MS
                connection.readTimeout = NETWORK_TIMEOUT_MS
                connection.setRequestProperty("User-Agent", "Esper-Android-Updater")
                if (connection.responseCode !in 200..299) {
                    throw IOException("Update download failed (HTTP ${connection.responseCode}).")
                }

                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L
                connection.inputStream.use { input ->
                    FileOutputStream(partialFile).use { output ->
                        val buffer = ByteArray(BUFFER_SIZE)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            downloaded += count
                            if (downloaded > release.sizeBytes) {
                                throw IOException("The update download exceeded its expected size.")
                            }
                            digest.update(buffer, 0, count)
                            output.write(buffer, 0, count)
                            onProgress(((downloaded * 100) / release.sizeBytes).toInt())
                        }
                    }
                }
                if (downloaded != release.sizeBytes) {
                    throw IOException("The update download was incomplete.")
                }
                val expectedDigest = release.sha256.hexToBytes()
                if (!MessageDigest.isEqual(expectedDigest, digest.digest())) {
                    throw IOException("The update download failed its SHA-256 integrity check.")
                }
                verifyApk(apkFile = partialFile, release = release)
                if (apkFile.exists() && !apkFile.delete()) {
                    throw IOException("Could not replace the previous update download.")
                }
                if (!partialFile.renameTo(apkFile)) {
                    throw IOException("Could not finalize the update download.")
                }
                apkFile
            } catch (error: Exception) {
                partialFile.delete()
                throw error
            } finally {
                connection.disconnect()
            }
        }

    private fun verifyApk(apkFile: File, release: UpdateRelease) {
        val packageManager = appContext.packageManager
        val archiveInfo = packageManager.getPackageArchiveInfo(
            apkFile.absolutePath,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                @Suppress("DEPRECATION")
                PackageManager.GET_SIGNATURES
            },
        ) ?: throw IOException("The downloaded file is not a valid Android APK.")
        if (archiveInfo.packageName != appContext.packageName) {
            throw IOException("The downloaded APK is not Esper.")
        }
        val installedInfo = packageManager.getPackageInfo(appContext.packageName, 0)
        val archiveVersionCode = PackageInfoCompat.getLongVersionCode(archiveInfo)
        val installedVersionCode = PackageInfoCompat.getLongVersionCode(installedInfo)
        if (archiveInfo.versionName != release.version.toString() ||
            archiveVersionCode != release.version.versionCode().toLong() ||
            archiveVersionCode <= installedVersionCode
        ) {
            throw IOException("The downloaded APK is not compatible with this installed version.")
        }

        val signatures = archiveSignatures(archiveInfo)
        if (signatures.size != 1 || !signatures.single().hasExpectedCertificate()) {
            throw IOException("The downloaded APK is not signed with Esper's trusted release certificate.")
        }
    }

    @Suppress("DEPRECATION")
    private fun archiveSignatures(info: PackageInfo): Array<Signature> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners ?: emptyArray()
        } else {
            info.signatures ?: emptyArray()
        }

    private fun Signature.hasExpectedCertificate(): Boolean {
        val actual = MessageDigest.getInstance("SHA-256").digest(toByteArray())
        return MessageDigest.isEqual(TRUSTED_CERTIFICATE_SHA256, actual)
    }

    private companion object {
        const val TAG = "EsperUpdater"
        const val PREFERENCES_NAME = "update_check"
        const val CACHED_RELEASE_KEY = "latest_release"
        const val UPDATE_DIRECTORY = "updates"
        const val NETWORK_TIMEOUT_MS = 20_000
        const val BUFFER_SIZE = 32 * 1024
        val URL_API = URI("https://api.github.com/repos/ThePsychof/Esper/releases/latest").toURL()
        val TRUSTED_CERTIFICATE_SHA256 = "2873613dd0e99bd27ed08aa25f2aa9914b5b5cc9b686a27027464dfc7bf94f36"
            .hexToBytes()

    }
}

private fun String.hexToBytes(): ByteArray =
    chunked(2).map { it.toInt(16).toByte() }.toByteArray()

internal fun parseLatestRelease(json: String, installed: UpdateVersion): UpdateRelease? {
    val response = JSONObject(json)
    if (response.optBoolean("draft", true) || response.optBoolean("prerelease", true)) return null
    val tag = response.getString("tag_name")
    val version = UpdateVersion.fromTag(tag)
        ?: throw IOException("The latest GitHub release has an invalid version tag.")
    if (version <= installed) return null

    val expectedAssetName = "Esper-$tag.apk"
    val assets = response.optJSONArray("assets") ?: JSONArray()
    val asset = (0 until assets.length())
        .map { assets.getJSONObject(it) }
        .firstOrNull { it.optString("name") == expectedAssetName }
        ?: throw IOException("The latest GitHub release does not contain $expectedAssetName.")
    val downloadUrl = asset.getString("browser_download_url")
    if (!isExpectedReleaseAssetUrl(downloadUrl, version)) {
        throw IOException("The latest GitHub release contains an unexpected APK URL.")
    }
    val digest = asset.getString("digest")
    if (!digest.matches(Regex("^sha256:[a-f0-9]{64}$"))) {
        throw IOException("The latest GitHub release does not provide a valid APK SHA-256 digest.")
    }
    val size = asset.getLong("size")
    if (size <= 0) throw IOException("The latest GitHub release reports an invalid APK size.")
    return UpdateRelease(version, downloadUrl, digest.removePrefix("sha256:"), size)
}

private fun isExpectedReleaseAssetUrl(downloadUrl: String, version: UpdateVersion): Boolean {
    val url = try {
        URL(downloadUrl)
    } catch (error: MalformedURLException) {
        return false
    }
    val tag = "v$version"
    return url.protocol == "https" &&
        url.host == "github.com" &&
        url.path == "/ThePsychof/Esper/releases/download/$tag/Esper-$tag.apk" &&
        url.query == null &&
        url.ref == null
}
