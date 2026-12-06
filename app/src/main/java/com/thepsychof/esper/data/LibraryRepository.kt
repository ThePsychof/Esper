package com.thepsychof.esper.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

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

data class FolderRemovalResult(
    val removed: Boolean,
    val permissionReleaseFailed: Boolean = false,
)

class LibraryRepository(
    private val context: Context,
    private val database: EsperDatabase,
) {
    val folders: Flow<List<SelectedFolder>> = database.selectedFolderDao().observeAll()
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
            val results = database.selectedFolderDao().getAll().map { folder ->
                scanner.scan(folder.id)
            }
            browser.identifyFromFilename()
            results
        }
    }

    suspend fun removeFolder(folderId: Long): FolderRemovalResult = withContext(Dispatchers.IO) {
        scanMutex.withLock {
            val folders = database.selectedFolderDao()
            val folder = folders.findById(folderId)
                ?: return@withLock FolderRemovalResult(removed = false)
            val plan = database.withTransaction {
                val cleanup = planFolderRemoval(
                    folderId = folderId,
                    mediaFiles = database.mediaFileDao().getForFolder(folderId),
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
            FolderRemovalResult(removed = true, permissionReleaseFailed = permissionReleaseFailed)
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
