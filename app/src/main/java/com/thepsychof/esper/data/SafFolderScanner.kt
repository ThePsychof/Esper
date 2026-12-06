package com.thepsychof.esper.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.room.withTransaction
import java.util.UUID

class SafFolderScanner(
    private val context: Context,
    private val database: EsperDatabase,
) {
    private data class FileSignature(
        val sizeBytes: Long,
        val lastModified: Long,
        val mimeType: String,
    )

    private val resolver = context.contentResolver

    /**
     * Call with the result of ACTION_OPEN_DOCUMENT_TREE. Only the grants actually
     * provided by the picker are persisted; folder paths are never exported.
     */
    suspend fun addSelectedFolder(treeUri: Uri, grantedFlags: Int): Long {
        require(grantedFlags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0) {
            "A persisted read grant is required to scan a folder"
        }
        val persistedFlags = grantedFlags and
            (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        resolver.takePersistableUriPermission(treeUri, persistedFlags)
        val folderDao = database.selectedFolderDao()
        val uri = treeUri.toString()
        val displayName = DocumentFile.fromTreeUri(context, treeUri)?.name ?: "Media folder"
        val existing = folderDao.findByTreeUri(uri)
        if (existing != null) {
            folderDao.updateDisplayName(existing.id, displayName)
            return existing.id
        }
        return folderDao.insert(
            SelectedFolder(
                treeUri = uri,
                displayName = displayName,
                addedAt = System.currentTimeMillis(),
            ),
        )
    }

    /**
     * Walks a granted tree, refreshes indexed metadata, and marks previously indexed
     * media unavailable only after the entire tree has been read successfully.
     */
    suspend fun scan(folderId: Long): ScanResult {
        val folder = database.selectedFolderDao().findById(folderId)
            ?: throw IllegalArgumentException("Selected folder does not exist")
        val root = DocumentFile.fromTreeUri(context, Uri.parse(folder.treeUri))
            ?: throw IllegalStateException("Folder permission is no longer available")
        check(root.isDirectory) { "Selected SAF URI is not a directory" }

        val existingByUri = database.mediaFileDao().getForFolder(folderId).associateBy { it.contentUri }
        val scanId = UUID.randomUUID().toString()
        val scannedAt = System.currentTimeMillis()
        val scannedDocuments = mutableListOf<DocumentFile>()
        walk(root) { document ->
            if (document.isFile && isSupportedMedia(document.name)) scannedDocuments += document
        }
        val scannedUris = scannedDocuments.mapTo(hashSetOf()) { it.uri.toString() }
        val oldFilesBySignature = existingByUri.values
            .filter { it.isAvailable && it.contentUri !in scannedUris && !stillExists(it.contentUri) }
            .mapNotNull { mediaFile -> fileSignature(mediaFile)?.let { it to mediaFile } }
            .groupBy({ it.first }, { it.second })
            .filterValues { it.size == 1 }
        val scannedSignatureCounts = scannedDocuments.mapNotNull(::fileSignature)
            .groupingBy { it }
            .eachCount()
        val discovered = mutableListOf<MediaFile>()
        scannedDocuments.forEach { document ->
            val uri = document.uri.toString()
            val mimeType = resolver.getType(document.uri)
            val sizeBytes = document.length()
            val lastModified = document.lastModified()
            val signature = fileSignature(sizeBytes, lastModified, mimeType)
            val old = existingByUri[uri] ?: signature
                ?.takeIf { scannedSignatureCounts[it] == 1 }
                ?.let { oldFilesBySignature[it]?.singleOrNull() }
            val displayName = document.name ?: old?.displayName ?: uri.substringAfterLast('/')
            discovered += MediaFile(
                id = old?.id ?: 0,
                folderId = folderId,
                contentUri = uri,
                displayName = displayName,
                mimeType = mimeType,
                sizeBytes = sizeBytes,
                lastModified = lastModified,
                lastSeenScanId = scanId,
                isAvailable = true,
                addedAt = old?.addedAt ?: scannedAt,
                identificationLocked = old?.identificationLocked ?: false,
            )
        }

        val changedCount = discovered.count { file ->
            val old = existingByUri[file.contentUri]
            old == null || !old.isAvailable || old.displayName != file.displayName ||
                old.mimeType != file.mimeType || old.sizeBytes != file.sizeBytes ||
                old.lastModified != file.lastModified
        }
        val result = database.withTransaction {
            // Room upserts by primary key, so all known URIs retain their row IDs.
            database.mediaFileDao().upsertAll(discovered)
            val removed = database.mediaFileDao().markNotSeenInScan(folderId, scanId)
            database.selectedFolderDao().updateLastScannedAt(folderId, scannedAt)
            ScanResult(discovered.size, changedCount, removed, scannedAt)
        }
        TmdbArtworkCache.get(context).removeForMediaFiles(
            database.mediaFileDao().getUnavailableIdsForFolder(folderId),
        )
        return result
    }

    private fun walk(directory: DocumentFile, onDocument: (DocumentFile) -> Unit) {
        for (child in directory.listFiles()) {
            onDocument(child)
            if (child.isDirectory) walk(child, onDocument)
        }
    }

    private fun stillExists(contentUri: String): Boolean {
        return try {
            DocumentFile.fromSingleUri(context, Uri.parse(contentUri))?.exists() ?: true
        } catch (_: SecurityException) {
            true
        }
    }

    private fun fileSignature(document: DocumentFile): FileSignature? =
        fileSignature(document.length(), document.lastModified(), resolver.getType(document.uri))

    private fun fileSignature(mediaFile: MediaFile): FileSignature? =
        fileSignature(mediaFile.sizeBytes, mediaFile.lastModified, mediaFile.mimeType)

    private fun fileSignature(sizeBytes: Long, lastModified: Long, mimeType: String?): FileSignature? {
        if (sizeBytes <= 0 || lastModified <= 0 || mimeType.isNullOrBlank()) return null
        return FileSignature(sizeBytes, lastModified, mimeType)
    }

    private fun isSupportedMedia(name: String?): Boolean {
        val extension = name?.substringAfterLast('.', "")?.lowercase() ?: return false
        return extension in setOf("mp4", "mkv", "webm", "avi", "mov", "m4v", "mpg", "mpeg", "ts")
    }
}

data class ScanResult(
    val indexedCount: Int,
    val changedCount: Int,
    val removedCount: Int,
    val scannedAt: Long,
)
