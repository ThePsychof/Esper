package com.thepsychof.esper.data

import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryRepositoryTest {
    @Test
    fun folderRemovalTargetsOnlyItsFilesAndKeepsMetadataSharedWithOtherFolders() {
        val files = listOf(
            mediaFile(id = 1, folderId = 10, name = "same-name.mkv"),
            mediaFile(id = 2, folderId = 20, name = "same-name.mkv"),
            mediaFile(id = 3, folderId = 10, name = "another-season.mkv"),
            mediaFile(id = 4, folderId = 10, name = "other-show.mkv"),
        )
        val episodes = listOf(
            episode(fileId = 1, showId = 100, seasonId = 1000),
            episode(fileId = 2, showId = 100, seasonId = 1000),
            episode(fileId = 3, showId = 100, seasonId = 1001),
            episode(fileId = 4, showId = 200, seasonId = 2000),
        )

        val plan = planFolderRemoval(folderId = 10, mediaFiles = files, episodes = episodes)

        assertEquals(setOf(1L, 3L, 4L), plan.mediaFileIds)
        assertEquals(setOf(1001L, 2000L), plan.orphanSeasonIds)
        assertEquals(setOf(200L), plan.orphanTvShowIds)
    }

    private fun mediaFile(id: Long, folderId: Long, name: String) = MediaFile(
        id = id,
        folderId = folderId,
        contentUri = "content://media/$id",
        displayName = name,
        mimeType = "video/x-matroska",
        sizeBytes = 1,
        lastModified = 1,
        lastSeenScanId = "scan",
    )

    private fun episode(fileId: Long, showId: Long, seasonId: Long) = Episode(
        tvShowId = showId,
        seasonId = seasonId,
        mediaFileId = fileId,
        episodeNumber = 1,
    )
}
