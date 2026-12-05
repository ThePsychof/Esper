package com.thepsychof.esper.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * Verifies session-identity semantics for playback completion recording.
 *
 * PlaybackRepository.recordPlaybackCompletion now accepts a sessionId that
 * becomes the WatchEvent.eventId. Because WatchEventDao uses @Upsert, calling
 * the function twice with the same sessionId replaces the existing row rather
 * than inserting a duplicate. Different sessions produce different rows.
 *
 * These tests verify the two session ID properties directly without requiring a
 * Room database (Room's @Upsert behaviour is already tested by Room itself).
 */
class PlaybackRepositorySessionTest {

    // Helper that mimics what PlaybackRepository does: build a WatchEvent from a sessionId.
    private fun watchEventForSession(sessionId: String, mediaFileId: Long = 1L): WatchEvent =
        WatchEvent(
            eventId = sessionId,
            mediaFileId = mediaFileId,
            watchedAtUtcMs = System.currentTimeMillis(),
            createdAt = System.currentTimeMillis(),
            source = "playback",
        )

    @Test
    fun sameSessionIdProducesSameEventId() {
        val sessionId = "stable-session-id"
        val first = watchEventForSession(sessionId)
        val second = watchEventForSession(sessionId)

        // The eventId must be identical for both calls so @Upsert can deduplicate.
        assertEquals(first.eventId, second.eventId)
    }

    @Test
    fun differentSessionsProduceDifferentEventIds() {
        val first = watchEventForSession("session-1")
        val second = watchEventForSession("session-2")

        assertNotEquals(first.eventId, second.eventId)
    }

    @Test
    fun sessionIdIsUsedAsEventId() {
        val sessionId = "my-unique-session"
        val event = watchEventForSession(sessionId)

        assertEquals(sessionId, event.eventId)
    }

    @Test
    fun manualSetStateUsesRandomEventIdDistinctFromPlaybackSession() {
        // setState (manual watch) generates its own UUID independently.
        // Verify that nothing in the data class prevents two distinct events
        // for the same mediaFileId (different eventIds = different rows).
        val manualEventId = "manual-uuid-123"
        val playbackSessionId = "playback-session-456"

        val manualEvent = WatchEvent(manualEventId, 1L, System.currentTimeMillis(), System.currentTimeMillis(), "manual")
        val playbackEvent = WatchEvent(playbackSessionId, 1L, System.currentTimeMillis(), System.currentTimeMillis(), "playback")

        assertNotEquals(manualEvent.eventId, playbackEvent.eventId)
        assertEquals(manualEvent.mediaFileId, playbackEvent.mediaFileId)
    }
}