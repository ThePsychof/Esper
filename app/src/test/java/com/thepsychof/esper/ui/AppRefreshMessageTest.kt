package com.thepsychof.esper.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppRefreshMessageTest {
    @Test
    fun consumingOldScanResultDoesNotStopAnActiveScan() {
        val state = AppRefreshUiState(
            running = true,
            stage = "Scanning library",
            message = "Scanned 2 folders.",
        )

        val consumed = state.withoutResultMessage()

        assertTrue(consumed.running)
        assertEquals("Scanning library", consumed.stage)
        assertNull(consumed.message)
    }
}
