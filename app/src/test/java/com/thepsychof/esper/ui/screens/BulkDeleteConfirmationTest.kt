package com.thepsychof.esper.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BulkDeleteConfirmationTest {
    @Test
    fun cancelDoesNotRequestDeletion() {
        val deletedEventIds = mutableListOf<Set<String>>()
        val confirmation = BulkDeleteConfirmation { deletedEventIds.add(it) }
        confirmation.request(setOf("event-1", "event-2"))

        confirmation.cancel()
        confirmation.confirm()

        assertEquals(emptyList<Set<String>>(), deletedEventIds)
        assertNull(confirmation.pendingEventIds)
    }

    @Test
    fun confirmationDeletesTheCapturedSelectionOnlyOnce() {
        val deletedEventIds = mutableListOf<Set<String>>()
        val confirmation = BulkDeleteConfirmation { deletedEventIds.add(it) }
        confirmation.request(setOf("event-1", "event-2"))

        confirmation.confirm()
        confirmation.confirm()

        assertEquals(listOf(setOf("event-1", "event-2")), deletedEventIds)
        assertNull(confirmation.pendingEventIds)
    }
}
