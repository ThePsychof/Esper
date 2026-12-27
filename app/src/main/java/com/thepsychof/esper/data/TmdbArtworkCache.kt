package com.thepsychof.esper.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import android.util.LruCache
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

class TmdbArtworkCache private constructor(
    context: Context,
    private val database: EsperDatabase,
) {
    private val appContext = context.applicationContext
    private val cacheDirectory = File(appContext.filesDir, CACHE_DIRECTORY)
    private val bitmapCache = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 6).coerceIn(24L * 1024 * 1024, 96L * 1024 * 1024).toInt(),
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val attachedLinks = ConcurrentHashMap.newKeySet<String>()

    private class LocalResult(val handled: Boolean, val bitmap: Bitmap?)

    suspend fun load(mediaFileId: Long, imageUrl: String): Bitmap? =
        withContext(Dispatchers.IO) {
            val imageKey = imageKey(imageUrl)
            val linkKey = "$mediaFileId:$imageKey"
            if (linkKey in attachedLinks) {
                bitmapCache.get(imageKey)?.let { return@withContext it }
            }
            keyLocks.computeIfAbsent(imageKey) { Mutex() }.withLock {
                loadSerialized(mediaFileId, imageUrl, imageKey, linkKey)
            }
        }

    private suspend fun loadSerialized(
        mediaFileId: Long,
        imageUrl: String,
        imageKey: String,
        linkKey: String,
    ): Bitmap? {
        val local = loadLocal(mediaFileId, imageKey, linkKey)
        if (local.handled) return local.bitmap

        if (isRecentlyFailed(imageKey)) return null
        if (!TmdbReachability.isReachable(TmdbReachability.IMAGE_HOST)) return null

        val bytes = try {
            downloadSlots.withPermit { HttpTmdbImageClient.download(imageUrl) }
        } catch (error: IOException) {
            failedImageKeys[imageKey] = SystemClock.elapsedRealtime()
            Log.w(TAG, "Could not download TMDB artwork.", error)
            return null
        }
        val bitmap = decodeArtwork(bytes)
        if (bitmap == null) {
            failedImageKeys[imageKey] = SystemClock.elapsedRealtime()
            Log.w(TAG, "TMDB returned an unreadable artwork image.")
            return null
        }
        return imageMutex.withLock { persistDownloadedLocked(mediaFileId, imageKey, linkKey, bytes, bitmap) }
    }

    private suspend fun loadLocal(
        mediaFileId: Long,
        imageKey: String,
        linkKey: String,
    ): LocalResult {
        if (!isAvailable(mediaFileId)) return LocalResult(true, null)

        val imageFile = imageFile(imageKey)
        val cached = bitmapCache.get(imageKey)
        // Decoding stays outside the global lock so posters load in parallel.
        val bitmap = cached ?: if (imageFile.isFile) decodeArtwork(imageFile) else null
        if (bitmap == null && !imageFile.isFile) return LocalResult(false, null)

        return imageMutex.withLock {
            if (bitmap == null) {
                removeCorruptLocked(imageFile, imageKey)
            } else if (!attachToMedia(mediaFileId, imageKey)) {
                LocalResult(true, null)
            } else {
                attachedLinks += linkKey
                if (cached != null && !imageFile.isFile) writeBitmap(imageFile, imageKey, bitmap)
                bitmapCache.put(imageKey, bitmap)
                LocalResult(true, bitmap)
            }
        }
    }

    private suspend fun removeCorruptLocked(imageFile: File, imageKey: String): LocalResult {
        if (!imageFile.delete() && imageFile.exists()) {
            Log.w(TAG, "Could not remove a corrupt cached TMDB image.")
            failedImageKeys[imageKey] = SystemClock.elapsedRealtime()
            return LocalResult(true, null)
        }
        database.tmdbArtworkReferenceDao().deleteForImage(imageKey)
        attachedLinks.removeAll { it.endsWith(":$imageKey") }
        return LocalResult(false, null)
    }

    private fun decodeArtwork(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        return BitmapFactory.decodeFile(file.absolutePath, sampledOptions(bounds.outWidth))
            ?.also { it.prepareToDraw() }
    }

    private fun decodeArtwork(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, sampledOptions(bounds.outWidth))
            ?.also { it.prepareToDraw() }
    }

    private fun sampledOptions(width: Int): BitmapFactory.Options {
        var sample = 1
        while (width / sample > 1280) sample *= 2
        return BitmapFactory.Options().apply { inSampleSize = sample }
    }

    private suspend fun persistDownloadedLocked(
        mediaFileId: Long,
        imageKey: String,
        linkKey: String,
        bytes: ByteArray,
        bitmap: Bitmap,
    ): Bitmap? {
        try {
            writeBytes(imageFile(imageKey), imageKey, bytes)
            if (!attachToMedia(mediaFileId, imageKey)) {
                removeIfUnreferenced(imageKey)
                bitmap.recycle()
                return null
            }
        } catch (error: IOException) {
            bitmap.recycle()
            throw error
        }
        attachedLinks += linkKey
        failedImageKeys.remove(imageKey)
        bitmapCache.put(imageKey, bitmap)
        return bitmap
    }

    suspend fun removeForMediaFiles(mediaFileIds: Collection<Long>) {
        if (mediaFileIds.isEmpty()) return
        withContext(Dispatchers.IO) {
            imageMutex.withLock {
                database.withTransaction {
                    database.tmdbArtworkReferenceDao().deleteForMediaFiles(mediaFileIds.toList())
                }
                val prefixes = mediaFileIds.map { "$it:" }
                attachedLinks.removeAll { link -> prefixes.any { link.startsWith(it) } }
                pruneOrphansLocked()
            }
        }
    }

    suspend fun pruneOrphans() = withContext(Dispatchers.IO) {
        imageMutex.withLock { pruneOrphansLocked() }
    }

    private fun isRecentlyFailed(imageKey: String): Boolean {
        val failedAt = failedImageKeys[imageKey] ?: return false
        if (SystemClock.elapsedRealtime() - failedAt > FAILURE_RETRY_MS) {
            failedImageKeys.remove(imageKey)
            return false
        }
        return true
    }

    private suspend fun isAvailable(mediaFileId: Long): Boolean =
        database.mediaFileDao().findById(mediaFileId)?.isAvailable == true

    private suspend fun attachToMedia(mediaFileId: Long, imageKey: String): Boolean =
        database.withTransaction {
            val mediaFile = database.mediaFileDao().findById(mediaFileId) ?: return@withTransaction false
            if (!mediaFile.isAvailable) return@withTransaction false
            database.tmdbArtworkReferenceDao().insert(TmdbArtworkReference(mediaFileId, imageKey))
            true
        }

    private suspend fun removeIfUnreferenced(imageKey: String) {
        if (database.tmdbArtworkReferenceDao().getReferencedImageKeys().contains(imageKey)) return
        val imageFile = imageFile(imageKey)
        if (imageFile.exists() && !imageFile.delete()) {
            throw IOException("Could not remove an unlinked TMDB artwork image.")
        }
        bitmapCache.remove(imageKey)
        attachedLinks.removeAll { it.endsWith(":$imageKey") }
    }

    private suspend fun pruneOrphansLocked() {
        if (!cacheDirectory.isDirectory) return
        val referenced = database.tmdbArtworkReferenceDao().getReferencedImageKeys().toHashSet()
        cacheDirectory.listFiles()?.forEach { file ->
            val imageKey = file.name.removeSuffix(IMAGE_SUFFIX)
            if (file.name.endsWith(IMAGE_SUFFIX) && imageKey.matches(IMAGE_KEY_PATTERN) &&
                imageKey !in referenced
            ) {
                if (!file.delete() && file.exists()) {
                    throw IOException("Could not remove an unlinked TMDB artwork image.")
                }
                bitmapCache.remove(imageKey)
                attachedLinks.removeAll { it.endsWith(":$imageKey") }
            } else if (file.name.endsWith(TEMP_SUFFIX) &&
                file.name.removeSuffix(TEMP_SUFFIX).matches(IMAGE_KEY_PATTERN)
            ) {
                if (!file.delete() && file.exists()) {
                    throw IOException("Could not remove an incomplete TMDB artwork download.")
                }
            }
        }
    }

    private fun imageFile(imageKey: String): File = File(cacheDirectory, "$imageKey$IMAGE_SUFFIX")

    private fun writeBytes(file: File, imageKey: String, bytes: ByteArray) {
        ensureCacheDirectory()
        val temporaryFile = File(cacheDirectory, "$imageKey$TEMP_SUFFIX")
        temporaryFile.outputStream().use { it.write(bytes) }
        if (!temporaryFile.renameTo(file)) {
            temporaryFile.delete()
            throw IOException("Could not persist TMDB artwork.")
        }
    }

    private fun writeBitmap(file: File, imageKey: String, bitmap: Bitmap) {
        ensureCacheDirectory()
        val temporaryFile = File(cacheDirectory, "$imageKey$TEMP_SUFFIX")
        temporaryFile.outputStream().use { output ->
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                throw IOException("Could not persist TMDB artwork.")
            }
        }
        if (!temporaryFile.renameTo(file)) {
            temporaryFile.delete()
            throw IOException("Could not persist TMDB artwork.")
        }
    }

    private fun ensureCacheDirectory() {
        if (!cacheDirectory.isDirectory && !cacheDirectory.mkdirs() && !cacheDirectory.isDirectory) {
            throw IOException("Could not create the TMDB artwork cache.")
        }
    }

    private fun imageKey(imageUrl: String): String {
        val uri = Uri.parse(imageUrl)
        require(uri.scheme == "https" && uri.host == TMDB_IMAGE_HOST) {
            "Only TMDB image URLs can be cached."
        }
        return MessageDigest.getInstance("SHA-256")
            .digest(imageUrl.toByteArray(Charsets.UTF_8))
            .joinToString("") { byte -> "%02x".format(byte) }
    }

    companion object {
        private const val TAG = "EsperTmdbArtwork"
        private const val CACHE_DIRECTORY = "artwork/tmdb-images"
        private const val TMDB_IMAGE_HOST = "image.tmdb.org"
        private const val IMAGE_SUFFIX = ".img"
        private const val TEMP_SUFFIX = ".part"
        private const val FAILURE_RETRY_MS = 120_000L
        private val IMAGE_KEY_PATTERN = Regex("[a-f0-9]{64}")
        private val imageMutex = Mutex()
        private val keyLocks = ConcurrentHashMap<String, Mutex>()
        private val downloadSlots = Semaphore(6)
        private val failedImageKeys = ConcurrentHashMap<String, Long>()

        @Volatile
        private var instance: TmdbArtworkCache? = null

        fun get(context: Context): TmdbArtworkCache =
            instance ?: synchronized(this) {
                instance ?: TmdbArtworkCache(
                    context.applicationContext,
                    DatabaseProvider.get(context.applicationContext),
                ).also { instance = it }
            }
    }
}

private object HttpTmdbImageClient {
    private const val MAX_IMAGE_BYTES = 40 * 1024 * 1024

    fun download(imageUrl: String): ByteArray {
        val connection = URL(imageUrl).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 5_000
            connection.readTimeout = 8_000
            connection.instanceFollowRedirects = false
            connection.requestMethod = "GET"
            connection.setRequestProperty("Accept", "image/*")
            val status = connection.responseCode
            if (status !in 200..299) {
                connection.errorStream?.close()
                throw IOException("TMDB image request failed (HTTP $status).")
            }
            val bytes = ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > MAX_IMAGE_BYTES) {
                        throw IOException("TMDB artwork image is larger than Esper can cache.")
                    }
                    bytes.write(buffer, 0, count)
                }
            }
            return bytes.toByteArray()
        } catch (error: IOException) {
            if (error is SocketTimeoutException || error is ConnectException || error is UnknownHostException) {
                TmdbReachability.markUnreachable(TmdbReachability.IMAGE_HOST)
            }
            throw error
        } finally {
            connection.disconnect()
        }
    }
}