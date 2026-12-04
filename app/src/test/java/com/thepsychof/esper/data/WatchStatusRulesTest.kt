package com.thepsychof.esper.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchStatusRulesTest {
    @Test
    fun noneRemovesStatusAndMissingStatusIsNone() {
        assertNull(WatchStatusRules.create(WatchState.NONE, 1, 100, 1_000, 10))
        assertEquals(WatchState.NONE, WatchStatusRules.state(null))
    }

    @Test
    fun activeKeepsResumePositionAndClampsNegativeValues() {
        val status = WatchStatusRules.create(WatchState.ACTIVE, 7, -5, -2, 10)!!
        assertEquals(0L, status.positionMs)
        assertEquals(0L, status.durationMs)
        assertFalse(status.isWatched)
        assertEquals(WatchState.ACTIVE, WatchStatusRules.state(status))
    }

    @Test
    fun finishedMarksWatchedAtEndAndKeepsExistingRowId() {
        val status = WatchStatusRules.create(WatchState.FINISHED, 7, 100, 900, 10, existingId = 12)!!
        assertEquals(12L, status.id)
        assertEquals(900L, status.positionMs)
        assertTrue(status.isWatched)
        assertEquals(WatchState.FINISHED, WatchStatusRules.state(status))
    }
}
