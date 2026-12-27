package com.thepsychof.esper.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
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

    private data class ScannedDocument(
        val uri: Uri,
        val name: String,
        val mimeType: String?,
        val sizeBytes: Long,
        val lastModified: Long,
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
        val treeUri = Uri.parse(folder.treeUri)
        val root = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw IllegalStateException("Folder permission is no longer available")
        check(root.isDirectory) { "Selected SAF URI is not a directory" }

        val existingByUri = database.mediaFileDao().getForFolder(folderId).associateBy { it.contentUri }
        val scanId = UUID.randomUUID().toString()
        val scannedAt = System.currentTimeMillis()
        val scannedDocuments = listMedia(treeUri)
        val scannedUris = scannedDocuments.mapTo(hashSetOf()) { it.uri.toString() }
        val oldFilesBySignature = existingByUri.values
            .filter { it.isAvailable && it.contentUri !in scannedUris && !stillExists(it.contentUri) }
            .mapNotNull { mediaFile -> fileSignature(mediaFile)?.let { it to mediaFile } }
            .groupBy({ it.first }, { it.second })
            .filterValues { it.size == 1 }
        val scannedSignatureCounts = scannedDocuments
            .mapNotNull { fileSignature(it.sizeBytes, it.lastModified, it.mimeType) }
            .groupingBy { it }
            .eachCount()
        val discovered = scannedDocuments.map { document ->
            val uri = document.uri.toString()
            val signature = fileSignature(document.sizeBytes, document.lastModified, document.mimeType)
            val old = existingByUri[uri] ?: signature
                ?.takeIf { scannedSignatureCounts[it] == 1 }
                ?.let { oldFilesBySignature[it]?.singleOrNull() }
            MediaFile(
                id = old?.id ?: 0,
                folderId = folderId,
                contentUri = uri,
                displayName = document.name,
                mimeType = document.mimeType,
                sizeBytes = document.sizeBytes,
                lastModified = document.lastModified,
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

    /** One query per directory instead of several per file. */
    private fun listMedia(treeUri: Uri): List<ScannedDocument> {
        val found = mutableListOf<ScannedDocument>()
        val pending = ArrayDeque<String>()
        pending.add(DocumentsContract.getTreeDocumentId(treeUri))
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        while (pending.isNotEmpty()) {
            val parentId = pending.removeFirst()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
            val cursor = resolver.query(childrenUri, projection, null, null, null)
                ?: throw IllegalStateException("Could not read the folder. Its access may have been revoked.")
            cursor.use {
                while (it.moveToNext()) {
                    val documentId = it.getString(0) ?: continue
                    val name = it.getString(1) ?: continue
                    val mimeType = it.getString(2)
                    if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                        pending.add(documentId)
                    } else if (isSupportedMedia(name)) {
                        found += ScannedDocument(
                            uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId),
                            name = name,
                            mimeType = mimeType,
                            sizeBytes = if (it.isNull(3)) 0L else it.getLong(3),
                            lastModified = if (it.isNull(4)) 0L else it.getLong(4),
                        )
                    }
                }
            }
        }
        return found
    }

    private fun stillExists(contentUri: String): Boolean {
        return try {
            DocumentFile.fromSingleUri(context, Uri.parse(contentUri))?.exists() ?: true
        } catch (_: SecurityException) {
            true
        }
    }

    private fun fileSignature(mediaFile: MediaFile): FileSignature? =
        fileSignature(mediaFile.sizeBytes, mediaFile.lastModified, mediaFile.mimeType)

    private fun fileSignature(sizeBytes: Long, lastModified: Long, mimeType: String?): FileSignature? {
        if (sizeBytes <= 0 || lastModified <= 0 || mimeType.isNullOrBlank()) return null
        return FileSignature(sizeBytes, lastModified, mimeType)
    }

    private fun isSupportedMedia(name: String?): Boolean {
        val extension = name?.substringAfterLast('.', "")?.lowercase() ?: return false
        return extension in MEDIA_EXTENSIONS
    }

    private companion object {
        val MEDIA_EXTENSIONS = setOf(
            "mp4", "mkv", "webm", "avi", "mov", "m4v", "mpg", "mpeg", "ts",
            "m2ts", "mts", "vob", "wmv", "flv", "3gp", "ogv", "divx", "rmvb", "asf",
        )
    }
}

data class ScanResult(
    val indexedCount: Int,
    val changedCount: Int,
    val removedCount: Int,
    val scannedAt: Long,
)