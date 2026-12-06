package com.thepsychof.esper.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ManualMediaIdentificationTest {
    @Test
    fun episodeEditsPreserveDistinctCombinedEpisodeNumbers() {
        val result = ManualMediaIdentification(
            kind = MediaKind.TV_EPISODE,
            title = "  Example Show ",
            seasonNumber = 2,
            episodeNumber = 3,
            additionalEpisodeNumbers = listOf(4, 4, 3),
        ).validated()

        assertEquals("Example Show", result.title)
        assertEquals(listOf(4), result.additionalEpisodeNumbers)
    }

    @Test
    fun movieEditsTrimTitleAndDiscardEpisodeFields() {
        val result = ManualMediaIdentification(
            kind = MediaKind.MOVIE,
            title = "  Example Movie ",
            year = 2024,
            seasonNumber = 2,
            episodeNumber = 3,
            additionalEpisodeNumbers = listOf(4),
        ).validated()

        assertEquals("Example Movie", result.title)
        assertEquals(null, result.seasonNumber)
        assertEquals(null, result.episodeNumber)
        assertTrue(result.additionalEpisodeNumbers.isEmpty())
    }

    @Test
    fun episodeEditsRejectInvalidAdditionalNumbers() {
        val result = runCatching {
            ManualMediaIdentification(
                kind = MediaKind.TV_EPISODE,
                title = "Example Show",
                seasonNumber = 2,
                episodeNumber = 3,
                additionalEpisodeNumbers = listOf(0),
            ).validated()
        }

        assertTrue(result.isFailure)
    }
}
