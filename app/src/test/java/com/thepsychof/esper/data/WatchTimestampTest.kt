package com.thepsychof.esper.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class WatchTimestampTest {
    @Test
    fun traktTimestampPreservesUtcMilliseconds() {
        val epochMillis = java.time.Instant.parse("2021-01-01T02:30:45.250Z").toEpochMilli()

        assertEquals("2021-01-01T02:30:45.250Z", WatchTimestamp.toTraktUtc(epochMillis))
        assertEquals(
            "2021-01-01T02:30:45.250Z",
            WatchTimestamp.normalizeTraktUtc("2021-01-01T04:30:45.250+02:00"),
        )
    }

    @Test
    fun repeatWatchesWithinOneMinuteKeepDistinctRemoteMatchKeys() {
        val earlier = historyItem("2021-01-01T02:30:01.000Z")
        val later = historyItem("2021-01-01T02:30:45.000Z")

        assertNotEquals(earlier.remoteMatchKeys(), later.remoteMatchKeys())
    }

    private fun historyItem(watchedAt: String) = TraktHistoryItem(
        localId = 12,
        title = "Repeated watch",
        ids = TraktMovieIds(tmdbId = 789),
        watchedAt = watchedAt,
    )
}
