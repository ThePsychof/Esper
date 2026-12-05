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

class LibraryRepository(
    private val context: Context,
    private val database: EsperDatabase,
) {
    val folders: Flow<List<SelectedFolder>> = database.selectedFolderDao().observeAll()
    val mediaFiles: Flow<List<MediaFile>> = database.mediaFileDao().observeAvailable()
    private val scanner = SafFolderScanner(context.applicationContext, database)
    private val browser = BrowseRepository(database)

    suspend fun addFolder(uri: Uri, grantedFlags: Int): Long =
        withContext(Dispatchers.IO) { scanner.addSelectedFolder(uri, grantedFlags) }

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

    suspend fun removeFolder(folderId: Long) {
        database.withTransaction { database.selectedFolderDao().delete(folderId) }
        TmdbArtworkCache.get(context).pruneOrphans()
    }

    private companion object {
        val scanMutex = Mutex()
    }
}
