package com.thepsychof.esper.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal class BulkDeleteConfirmation(
    private val onConfirm: (Set<String>) -> Unit,
) {
    var pendingEventIds: Set<String>? by mutableStateOf(null)
        private set

    fun request(eventIds: Set<String>) {
        pendingEventIds = eventIds.toSet().takeIf { it.isNotEmpty() }
    }

    fun cancel() {
        pendingEventIds = null
    }

    fun confirm() {
        val eventIds = pendingEventIds ?: return
        pendingEventIds = null
        onConfirm(eventIds)
    }
}
