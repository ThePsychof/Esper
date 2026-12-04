package com.thepsychof.esper.data

import org.junit.Assert.assertEquals
import org.junit.Test

class BrowseRepositoryTest {
    @Test
    fun localEpisodeGroupsKeepEverySeasonAndExcludeUnavailableFiles() {
        val episodes = listOf(
            episodeEntry(fileId = 1, showId = 10, seasonNumber = 1, episodeNumber = 1),
            episodeEntry(fileId = 2, showId = 10, seasonNumber = 2, episodeNumber = 3),
            episodeEntry(fileId = 3, showId = 20, seasonNumber = 1, episodeNumber = 1),
            episodeEntry(fileId = 4, showId = 10, seasonNumber = 2, episodeNumber = 4, available = false),
        )

        val grouped = localEpisodesByShow(episodes)

        assertEquals(2, grouped[10L]?.size)
        assertEquals(listOf(1, 2), grouped[10L]?.map { it.season?.seasonNumber })
        assertEquals(1, grouped[20L]?.size)
    }

    private fun episodeEntry(
        fileId: Long,
        showId: Long,
        seasonNumber: Int,
        episodeNumber: Int,
        available: Boolean = true,
    ): BrowseEntry {
        val show = TvShow(id = showId, title = "Show $showId", normalizedTitle = "show-$showId")
        val season = Season(id = seasonNumber.toLong(), tvShowId = showId, seasonNumber = seasonNumber)
        val file = MediaFile(
            id = fileId,
            folderId = 1,
            contentUri = "content://media/$fileId",
            displayName = "Show.S${seasonNumber}E$episodeNumber.mkv",
            mimeType = "video/x-matroska",
            sizeBytes = 1,
            lastModified = 1,
            lastSeenScanId = "scan",
            isAvailable = available,
        )
        val episode = Episode(
            tvShowId = showId,
            seasonId = season.id,
            mediaFileId = fileId,
            episodeNumber = episodeNumber,
        )
        return BrowseEntry(file, null, episode, show, season, null)
    }
}
