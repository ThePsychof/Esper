package com.thepsychof.esper.ui

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class BulkWatchEventDeletionTest {
    @Test
    fun deletesOneOrAllSelectedEvents() = runBlocking {
        val deletedEventIds = mutableSetOf<String>()

        val singleResult = performBulkWatchEventDeletion(setOf("event-1")) {
            deletedEventIds += it
            true
        }
        val multipleResult = performBulkWatchEventDeletion(setOf("event-2", "event-3")) {
            deletedEventIds += it
            true
        }

        assertEquals(setOf("event-1"), singleResult.deletedEventIds)
        assertEquals(setOf("event-2", "event-3"), multipleResult.deletedEventIds)
        assertEquals(setOf("event-1", "event-2", "event-3"), deletedEventIds)
    }

    @Test
    fun deletesEverySelectedEventAndReportsMissingOrFailedEvents() = runBlocking {
        val attempted = mutableListOf<String>()

        val result = performBulkWatchEventDeletion(setOf("event-1", "event-2", "event-3")) { eventId ->
            attempted += eventId
            when (eventId) {
                "event-2" -> false
                "event-3" -> throw IllegalStateException("Database unavailable.")
                else -> true
            }
        }

        assertEquals(setOf("event-1", "event-2", "event-3"), attempted.toSet())
        assertEquals(setOf("event-1"), result.deletedEventIds)
        assertEquals(setOf("event-2"), result.missingEventIds)
        assertEquals(mapOf("event-3" to "Database unavailable."), result.failedEvents)
        assertEquals(setOf("event-3"), retainUndeletedSelection(attempted.toSet(), result))
    }

    @Test
    fun emptySelectionDoesNotIssueDeleteRequests() = runBlocking {
        var requests = 0

        val result = performBulkWatchEventDeletion(emptySet()) {
            requests++
            true
        }

        assertEquals(0, requests)
        assertEquals(emptySet<String>(), result.deletedEventIds)
    }
}
