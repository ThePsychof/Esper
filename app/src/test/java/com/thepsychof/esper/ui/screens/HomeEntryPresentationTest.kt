package com.thepsychof.esper.ui.screens

import com.thepsychof.esper.data.BrowseEntry
import com.thepsychof.esper.data.Episode
import com.thepsychof.esper.data.MediaFile
import com.thepsychof.esper.data.Movie
import com.thepsychof.esper.data.PlaybackStatus
import com.thepsychof.esper.data.Season
import com.thepsychof.esper.data.TvShow
import com.thepsychof.esper.data.localEpisodesByShow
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

    @Test
    fun homeShowCountsUseLocalEpisodesAndUpdateWithWatchStatusChanges() {
        val entries = listOf(
            showEpisodeEntry(fileId = 1, watched = true),
            showEpisodeEntry(fileId = 2, watched = false),
        )
        val groupedEpisodes = localEpisodesByShow(entries)[9L].orEmpty()

        assertEquals("1 / 2 episodes watched", homeShowEpisodeSubtitle(groupedEpisodes))

        val unwatched = entries.map { entry ->
            if (entry.file.id == 1L) {
                entry.copy(status = PlaybackStatus(mediaFileId = 1, isWatched = false, updatedAt = 2))
            } else {
                entry
            }
        }
        assertEquals(
            "0 / 2 episodes watched",
            homeShowEpisodeSubtitle(localEpisodesByShow(unwatched)[9L].orEmpty()),
        )

        val synchronized = unwatched.map { entry ->
            entry.copy(status = PlaybackStatus(mediaFileId = entry.file.id, isWatched = true, updatedAt = 3))
        }
        assertEquals(
            "2 / 2 episodes watched",
            homeShowEpisodeSubtitle(localEpisodesByShow(synchronized)[9L].orEmpty()),
        )
    }

    @Test
    fun homeShowCountHandlesMissingEpisodeData() {
        assertEquals("Episode count unavailable", homeShowEpisodeSubtitle(emptyList()))
    }

    private fun showEpisodeEntry(fileId: Long, watched: Boolean): BrowseEntry {
        val file = mediaFile(fileId)
        val show = TvShow(id = 9, title = "The series", normalizedTitle = "the series")
        return BrowseEntry(
            file = file,
            movie = null,
            episode = Episode(tvShowId = show.id, mediaFileId = file.id, episodeNumber = fileId.toInt()),
            show = show,
            season = null,
            status = PlaybackStatus(mediaFileId = file.id, isWatched = watched, updatedAt = 1),
        )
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
