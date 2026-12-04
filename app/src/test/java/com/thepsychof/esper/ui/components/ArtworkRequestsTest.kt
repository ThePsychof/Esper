package com.thepsychof.esper.ui.components

import com.thepsychof.esper.data.Episode
import com.thepsychof.esper.data.Movie
import com.thepsychof.esper.data.TvShow
import org.junit.Assert.assertEquals
import org.junit.Test

class ArtworkRequestsTest {
    @Test
    fun moviePosterKeepsMetadataPriorityAndUsesPortraitTitleCardFallback() {
        val request = ArtworkRequests.moviePoster(
            Movie(mediaFileId = 3, title = "Arrival", posterPath = "/arrival.jpg"),
        )

        assertEquals("https://image.tmdb.org/t/p/w500/arrival.jpg", request.metadataUrl)
        assertEquals("Arrival", request.title)
        assertEquals(TitleCardLayout.PORTRAIT, request.layout)
        assertEquals(null, request.episodeNumber)
    }

    @Test
    fun showBackdropUsesLandscapeTitleCardWhenMetadataIsMissing() {
        val request = ArtworkRequests.showBackdrop(
            TvShow(title = "The Expanse", normalizedTitle = "the expanse"),
            mediaFileId = 34,
        )

        assertEquals(null, request.metadataUrl)
        assertEquals("The Expanse", request.title)
        assertEquals(TitleCardLayout.LANDSCAPE, request.layout)
        assertEquals(34L, request.mediaFileId)
    }

    @Test
    fun episodeArtworkUsesItsOwnStillAndEpisodeIdentifier() {
        val episode = Episode(
            tvShowId = 5,
            mediaFileId = 21,
            episodeNumber = 2,
            stillPath = "/episode-2.jpg",
        )
        val request = ArtworkRequests.episode(episode, "The Expanse")

        assertEquals("https://image.tmdb.org/t/p/w500/episode-2.jpg", request.metadataUrl)
        assertEquals("The Expanse", request.title)
        assertEquals(TitleCardLayout.LANDSCAPE, request.layout)
        assertEquals(2, request.episodeNumber)
    }
}
