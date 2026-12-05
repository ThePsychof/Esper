package com.thepsychof.esper.ui

import kotlinx.coroutines.CancellationException

internal data class BulkWatchEventDeletionResult(
    val deletedEventIds: Set<String>,
    val missingEventIds: Set<String>,
    val failedEvents: Map<String, String>,
)

internal suspend fun performBulkWatchEventDeletion(
    eventIds: Set<String>,
    deleteEvent: suspend (String) -> Boolean,
): BulkWatchEventDeletionResult {
    val deleted = linkedSetOf<String>()
    val missing = linkedSetOf<String>()
    val failed = linkedMapOf<String, String>()

    eventIds.forEach { eventId ->
        try {
            if (deleteEvent(eventId)) deleted += eventId else missing += eventId
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            failed[eventId] = error.message ?: "Deletion failed."
        }
    }

    return BulkWatchEventDeletionResult(deleted, missing, failed)
}

internal fun retainUndeletedSelection(
    selectedEventIds: Set<String>,
    result: BulkWatchEventDeletionResult,
): Set<String> = selectedEventIds - result.deletedEventIds - result.missingEventIds
