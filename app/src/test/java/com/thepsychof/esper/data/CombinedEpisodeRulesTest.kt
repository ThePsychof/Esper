package com.thepsychof.esper.data

import org.junit.Assert.assertEquals
import org.junit.Test

class CombinedEpisodeRulesTest {
    @Test
    fun singleEpisodeHasNoBoundaryAndKeepsItsProgressUnwatchedUntilCompletion() {
        assertEquals(emptyList<Long>(), CombinedEpisodeRules.estimatedBoundaryPositions(1_000, 1))
        assertEquals(emptyList<Int>(), CombinedEpisodeRules.episodeNumbersReached(900, 1_000, listOf(3)))
        assertEquals(null, CombinedEpisodeRules.finalEpisode(listOf(3)))
    }

    @Test
    fun combinedEpisodesUseEstimatedMidpointAndOnlyCompletePriorEpisodesAtBoundary() {
        val episodes = listOf(3, 4)

        assertEquals(listOf(500L), CombinedEpisodeRules.estimatedBoundaryPositions(1_000, episodes.size))
        assertEquals(emptyList<Int>(), CombinedEpisodeRules.episodeNumbersReached(499, 1_000, episodes))
        assertEquals(listOf(3), CombinedEpisodeRules.episodeNumbersReached(500, 1_000, episodes))
        assertEquals(listOf(3), CombinedEpisodeRules.episodeNumbersReached(1_000, 1_000, episodes))
        assertEquals(4, CombinedEpisodeRules.finalEpisode(episodes))
    }

    @Test
    fun threeCombinedEpisodesUseEvenlyEstimatedBoundaries() {
        assertEquals(
            listOf(333L, 667L),
            CombinedEpisodeRules.estimatedBoundaryPositions(1_000, 3),
        )
        assertEquals(
            listOf(3, 4),
            CombinedEpisodeRules.episodeNumbersReached(800, 1_000, listOf(3, 4, 5)),
        )
    }

    @Test
    fun episodeCoordinateAndEventIdentityRemainIndependentPerCombinedEpisode() {
        val event = WatchEvent(
            eventId = playbackEpisodeEventId("session", 4),
            mediaFileId = 12,
            watchedAtUtcMs = 1_000,
            createdAt = 1_000,
            source = "playback",
            episodeNumber = 4,
        )

        assertEquals(4, event.episodeNumberOr(defaultEpisodeNumber = 3))
        assertEquals(3, WatchEvent("legacy", 12, 1_000, 1_000, "playback")
            .episodeNumberOr(defaultEpisodeNumber = 3))
        assertEquals("session:episode:4", event.eventId)
        assertEquals("session:episode:3", playbackEpisodeEventId("session", 3))
    }

    @Test
    fun additionalEpisodeNumbersAreStoredAsAnOrderedDistinctList() {
        val episode = Episode(
            tvShowId = 1,
            mediaFileId = 2,
            episodeNumber = 3,
            additionalEpisodeNumbers = "4,3,5,0,invalid",
        )

        assertEquals(listOf(3, 4, 5), episode.episodeNumbers())
        assertEquals("E3&4&5", episodeIdentifier(3, episode.episodeNumbers().drop(1)))
        assertEquals("E03", episodeIdentifier(3))
        assertEquals("S2E3E4", seasonEpisodeIdentifier(2, 3, listOf(4)))
        assertEquals("S02E03", seasonEpisodeIdentifier(2, 3))
    }
}
