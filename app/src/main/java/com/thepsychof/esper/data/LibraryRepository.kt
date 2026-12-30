package com.thepsychof.esper.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

internal data class FolderRemovalPlan(
    val mediaFileIds: Set<Long>,
    val orphanSeasonIds: Set<Long>,
    val orphanTvShowIds: Set<Long>,
)

internal fun planFolderRemoval(
    folderId: Long,
    mediaFiles: List<MediaFile>,
    episodes: List<Episode>,
): FolderRemovalPlan {
    val mediaFileIds = mediaFiles.asSequence()
        .filter { it.folderId == folderId }
        .mapTo(hashSetOf()) { it.id }
    val removedEpisodes = episodes.filter { it.mediaFileId in mediaFileIds }
    val remainingEpisodes = episodes.filterNot { it.mediaFileId in mediaFileIds }
    val remainingSeasonIds = remainingEpisodes.mapNotNullTo(hashSetOf()) { it.seasonId }
    val remainingShowIds = remainingEpisodes.mapTo(hashSetOf()) { it.tvShowId }
    return FolderRemovalPlan(
        mediaFileIds = mediaFileIds,
        orphanSeasonIds = removedEpisodes.mapNotNull { it.seasonId }
            .filterNot { it in remainingSeasonIds }
            .toSet(),
        orphanTvShowIds = removedEpisodes.map { it.tvShowId }
            .filterNot { it in remainingShowIds }
            .toSet(),
    )
}

enum class MediaDeletionResult { DELETED, NOT_FOUND, FAILED }

data class FolderRemovalResult(
    val removed: Boolean,
    val permissionReleaseFailed: Boolean = false,
)

class LibraryRepository(
    private val context: Context,
    private val database: EsperDatabase,
) {
    val folders: Flow<List<SelectedFolder>> = database.selectedFolderDao().observeAll()
        .map { list ->
            list.filterNot {
                it.treeUri == NETWORK_STREAM_FOLDER_URI || it.treeUri == STREAM_LINKS_FOLDER_URI ||
                    isNasUri(it.treeUri)
            }
        }
    val mediaFiles: Flow<List<MediaFile>> = database.mediaFileDao().observeAvailable()
    private val scanner = SafFolderScanner(context.applicationContext, database)
    private val browser = BrowseRepository(database)

    suspend fun addFolder(uri: Uri, grantedFlags: Int): Long =
        withContext(Dispatchers.IO) {
            scanMutex.withLock { scanner.addSelectedFolder(uri, grantedFlags) }
        }

    suspend fun scan(folderId: Long): ScanResult = withContext(Dispatchers.IO) {
        scanMutex.withLock {
            scanner.scan(folderId).also { browser.identifyFromFilename() }
        }
    }

    suspend fun scanAll(): List<ScanResult> = withContext(Dispatchers.IO) {
        scanMutex.withLock {
            val results = database.selectedFolderDao().getAll()
                .filterNot {
                    it.treeUri == NETWORK_STREAM_FOLDER_URI || it.treeUri == STREAM_LINKS_FOLDER_URI
                }
                .mapNotNull { folder ->
                    if (isNasUri(folder.treeUri)) {
                        // An offline NAS keeps its index and must not fail the whole refresh.
                        try {
                            NasLibrary.index(context.applicationContext, database, folder)
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            android.util.Log.w("EsperNas", "NAS scan failed", e)
                        }
                        null
                    } else {
                        scanner.scan(folder.id)
                    }
                }
            browser.identifyFromFilename()
            results
        }
    }

    suspend fun scanNas(folderId: Long) = withContext(Dispatchers.IO) {
        scanMutex.withLock {
            val folder = database.selectedFolderDao().findById(folderId) ?: return@withLock
            NasLibrary.index(context.applicationContext, database, folder)
            browser.identifyFromFilename()
        }
    }

    suspend fun removeFolder(folderId: Long): FolderRemovalResult = withContext(Dispatchers.IO) {
        scanMutex.withLock {
            val folders = database.selectedFolderDao()
            val folder = folders.findById(folderId)
                ?: return@withLock FolderRemovalResult(removed = false)
            val removedFiles = database.mediaFileDao().getForFolder(folderId)
            val plan = database.withTransaction {
                val cleanup = planFolderRemoval(
                    folderId = folderId,
                    mediaFiles = removedFiles,
                    episodes = database.episodeDao().getAll(),
                )
                folders.delete(folderId)
                cleanup.mediaFileIds.forEach { database.playbackStatusDao().deleteForMedia(it) }
                cleanup.orphanSeasonIds.forEach { database.seasonDao().delete(it) }
                cleanup.orphanTvShowIds.forEach { database.tvShowDao().delete(it) }
                cleanup
            }
            val permissionReleaseFailed = releasePersistedPermissionIfUnused(folder.treeUri)
            TmdbArtworkCache.get(context).removeForMediaFiles(plan.mediaFileIds)
            removeDownloadedSubtitles(removedFiles)
            FolderRemovalResult(removed = true, permissionReleaseFailed = permissionReleaseFailed)
        }
    }

    suspend fun deleteMediaFiles(mediaFileIds: List<Long>): MediaDeletionResult {
        var failed = false
        mediaFileIds.forEach { id ->
            if (deleteMediaFile(id) == MediaDeletionResult.FAILED) failed = true
        }
        return if (failed) MediaDeletionResult.FAILED else MediaDeletionResult.DELETED
    }

    suspend fun deleteMediaFile(mediaFileId: Long): MediaDeletionResult = withContext(Dispatchers.IO) {
        scanMutex.withLock {
            val file = database.mediaFileDao().findById(mediaFileId)
                ?: return@withLock MediaDeletionResult.NOT_FOUND
            if (isNasUri(file.contentUri) || isStreamLink(file.contentUri)) {
                // Only the phone forgets it. The file on the server is never touched.
                database.withTransaction {
                    database.mediaFileDao().hide(mediaFileId)
                    database.playbackStatusDao().deleteForMedia(mediaFileId)
                }
                TmdbArtworkCache.get(context).removeForMediaFiles(setOf(mediaFileId))
                removeDownloadedSubtitles(listOf(file))
                return@withLock MediaDeletionResult.DELETED
            }
            val document = DocumentFile.fromSingleUri(context, Uri.parse(file.contentUri))
            val exists = try {
                document?.exists() ?: false
            } catch (_: SecurityException) {
                true
            }
            if (exists && document != null) {
                val deleted = try {
                    document.delete()
                } catch (_: SecurityException) {
                    false
                }
                if (!deleted && document.exists()) return@withLock MediaDeletionResult.FAILED
            }
            database.withTransaction {
                database.mediaFileDao().markUnavailable(mediaFileId)
                database.playbackStatusDao().deleteForMedia(mediaFileId)
            }
            removeDownloadedSubtitles(listOf(file))
            MediaDeletionResult.DELETED
        }
    }

    /**
     * Drops every trace of downloaded subtitles that belonged to the removed media files:
     * the saved selection and delay preferences, the files tagged with the media id, and
     * any leftover download in the online subtitle folder nothing points at anymore.
     */
    private fun removeDownloadedSubtitles(files: List<MediaFile>) {
        if (files.isEmpty()) return
        val appContext = context.applicationContext
        val memory = appContext.getSharedPreferences("player_memory", Context.MODE_PRIVATE)
        val memoryEditor = memory.edit()
        val settingsEditor = appContext
            .getSharedPreferences("esper_player_settings", Context.MODE_PRIVATE)
            .edit()
        val subtitleDirectory = File(appContext.filesDir, "online_subtitles")
        val downloads = subtitleDirectory.listFiles().orEmpty()
            .filter { it.name.startsWith("subdl-") }
            .groupBy { it.name.removePrefix("subdl-").substringBefore('-') }
        files.forEach { file ->
            memoryEditor.remove("subtitle:${file.contentUri}")
            settingsEditor.remove("subtitle_delay_media_${file.id}")
            subtitleDelayPreferenceKey(null, file.contentUri)?.let(settingsEditor::remove)
            downloads[file.id.toString()]?.forEach { it.delete() }
        }
        memoryEditor.apply()
        settingsEditor.apply()
        deleteUnreferencedOnlineSubtitles(memory, subtitleDirectory)
    }

    private fun deleteUnreferencedOnlineSubtitles(memory: android.content.SharedPreferences, directory: File) {
        val referenced = memory.all.values
            .asSequence()
            .filterIsInstance<String>()
            .mapNotNull { value -> value.split('\n').firstOrNull() }
            .mapNotNull { savedUri -> runCatching { Uri.parse(savedUri).path }.getOrNull() }
            .toSet()
        directory.listFiles()?.forEach { file ->
            if (file.absolutePath !in referenced) file.delete()
        }
    }

    private suspend fun releasePersistedPermissionIfUnused(treeUri: String): Boolean {
        if (database.selectedFolderDao().findByTreeUri(treeUri) != null) return false
        val uri = Uri.parse(treeUri)
        return try {
            val permission = context.contentResolver.persistedUriPermissions
                .firstOrNull { it.uri == uri }
                ?: return false
            val flags = (if (permission.isReadPermission) Intent.FLAG_GRANT_READ_URI_PERMISSION else 0) or
                (if (permission.isWritePermission) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)
            if (flags != 0) context.contentResolver.releasePersistableUriPermission(uri, flags)
            false
        } catch (_: SecurityException) {
            true
        }
    }

    private companion object {
        val scanMutex = Mutex()
    }
}
