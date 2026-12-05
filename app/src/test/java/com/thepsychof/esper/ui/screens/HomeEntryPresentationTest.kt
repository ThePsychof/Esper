package com.thepsychof.esper.ui.screens

import com.thepsychof.esper.data.BrowseEntry
import com.thepsychof.esper.data.Episode
import com.thepsychof.esper.data.MediaFile
import com.thepsychof.esper.data.Movie
import com.thepsychof.esper.data.Season
import com.thepsychof.esper.data.TvShow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class HomeEntryPresentationTest {
    @Test
    fun episodeEntryUsesEpisodeTitleCoordinatesArtworkAndPlaybackTarget() {
        val file = mediaFile(42)
        val episode = Episode(
            tvShowId = 7,
            seasonId = 3,
            mediaFileId = file.id,
            episodeNumber = 5,
            title = "The episode title",
            stillPath = "/episode-still.jpg",
        )
        val entry = BrowseEntry(
            file = file,
            movie = null,
            episode = episode,
            show = TvShow(id = 7, title = "The series", normalizedTitle = "the series"),
            season = Season(id = 3, tvShowId = 7, seasonNumber = 2),
            status = null,
        )

        assertEquals("The episode title", homeEntryTitle(entry))
        assertEquals("The series · S02 E05", homeEntrySubtitle(entry))
        assertEquals("The series", homeEntryArtwork(entry).title)
        assertNotNull(homeEntryArtwork(entry).metadataUrl)
        assertEquals(episode.episodeNumber, homeEntryArtwork(entry).episodeNumber)

        var playedFile: MediaFile? = null
        var openedDetailsId: Long? = null
        openHomeBrowseEntry(
            entry,
            onPlay = { playedFile = it },
            onOpenDetails = { openedDetailsId = it },
        )
        assertEquals(file, playedFile)
        assertEquals(null, openedDetailsId)
    }

    @Test
    fun movieEntryKeepsMoviePresentationAndDetailsNavigation() {
        val file = mediaFile(12)
        val entry = BrowseEntry(
            file = file,
            movie = Movie(
                mediaFileId = file.id,
                title = "Movie title",
                year = 2024,
                posterPath = "/movie-poster.jpg",
            ),
            episode = null,
            show = null,
            season = null,
            status = null,
        )

        assertEquals("Movie title", homeEntryTitle(entry))
        assertEquals("2024", homeEntrySubtitle(entry))
        assertNotNull(homeEntryArtwork(entry).metadataUrl)

        var openedDetailsId: Long? = null
        openHomeBrowseEntry(entry, onPlay = {}, onOpenDetails = { openedDetailsId = it })
        assertEquals(file.id, openedDetailsId)
    }

    @Test
    fun episodeWithoutMetadataDoesNotFallBackToTheShowTitle() {
        val file = mediaFile(77)
        val entry = BrowseEntry(
            file = file,
            movie = null,
            episode = Episode(
                tvShowId = 7,
                mediaFileId = file.id,
                episodeNumber = 5,
            ),
            show = TvShow(id = 7, title = "The series", normalizedTitle = "the series"),
            season = null,
            status = null,
        )

        assertEquals("Episode 05", homeEntryTitle(entry))
        assertEquals("The series · S?? E05", homeEntrySubtitle(entry))
    }

    private fun mediaFile(id: Long) = MediaFile(
        id = id,
        folderId = 1,
        contentUri = "content://media/$id",
        displayName = "video-$id.mp4",
        mimeType = "video/mp4",
        sizeBytes = 1,
        lastModified = 1,
        lastSeenScanId = "scan",
    )
}
